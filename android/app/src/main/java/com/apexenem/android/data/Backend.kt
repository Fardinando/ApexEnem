package com.apexenem.android.data

import android.content.Context
import com.apexenem.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Camada de dados real do app, espelhando o que o web faz:
 *  - API do ApexEnem (apexenem.com.br/api/...) com Bearer do Supabase (igual authFetch.ts)
 *  - Supabase PostgREST direto (igual src/lib/supabase.ts), protegido por RLS
 *  - Renovacao automatica do access token via refresh_token quando a API devolve 401
 *  - Polling de tarefas de IA (/api/ai-task/:cura), igual RedacaoView/SimuladosView
 */
object Backend {
    private val JSON_MT = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()
    val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }

    private lateinit var store: SessionStore
    private val refreshLock = Mutex()

    fun init(ctx: Context) {
        if (!::store.isInitialized) store = SessionStore(ctx.applicationContext)
    }

    class ApiException(message: String, val code: Int = 0) : Exception(message)

    /** Sempre com www: apexenem.com.br redireciona (308) e o OkHttp descarta o token ao trocar de host. */
    val apiBase: String get() = BuildConfig.API_URL.trimEnd('/').replace("://apexenem.com.br", "://www.apexenem.com.br")
    private val sbUrl get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val sbKey get() = BuildConfig.SUPABASE_ANON_KEY

    suspend fun userId(): String? = store.current().accessToken?.let { jwtClaim(it, "sub") }
    suspend fun accessToken(): String? = store.current().accessToken

    // ---------------------------------------------------------------- core

    private suspend fun execute(build: (token: String?) -> Request, authed: Boolean): String = withContext(Dispatchers.IO) {
        val token = if (authed) store.current().accessToken else null
        var (code, body) = run(build(token))
        if (code == 401 && authed && refreshSession(token)) {
            val retry = run(build(store.current().accessToken))
            code = retry.first; body = retry.second
        }
        if (code == 402) Wallet.gateOpen = true
        if (code !in 200..299) throw ApiException(errorMessage(body, code), code)
        body
    }

    private fun run(req: Request): Pair<Int, String> =
        http.newCall(req).execute().use { it.code to (it.body?.string().orEmpty()) }

    private fun errorMessage(body: String, code: Int): String {
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val msg = listOf("error", "message", "msg", "error_description")
            .firstNotNullOfOrNull { k -> obj?.get(k)?.let { (it as? JsonPrimitive)?.contentOrNull } }
        return msg ?: when (code) {
            401 -> "Sessão expirada. Entre novamente."
            402 -> "Moedas insuficientes."
            429 -> "Muitas requisições. Aguarde um pouco."
            in 500..599 -> "Servidor indisponível ($code). Tente novamente."
            else -> "Falha na requisição ($code)."
        }
    }

    /** Renova a sessao uma unica vez mesmo com varias chamadas concorrentes. */
    /**
     * Renova a sessao uma unica vez mesmo com varias chamadas concorrentes.
     * NonCancellable: o Supabase troca o refresh token a cada uso. Se a tela que pediu a renovacao fechar
     * no meio e a resposta nao for gravada, o token velho fica invalido e a pessoa cai para o login.
     */
    private suspend fun refreshSession(staleToken: String?): Boolean = withContext(NonCancellable + Dispatchers.IO) { refreshLock.withLock {
        val cur = store.current()
        if (cur.accessToken != null && cur.accessToken != staleToken) return@withLock true // outra chamada ja renovou
        val refresh = cur.refreshToken ?: return@withLock false
        val req = Request.Builder()
            .url("$sbUrl/auth/v1/token?grant_type=refresh_token")
            .addHeader("apikey", sbKey)
            .post(buildJsonObject { put("refresh_token", refresh) }.toString().toRequestBody(JSON_MT))
            .build()
        // Falha de rede: mantem a sessao e tenta de novo depois
        val (code, body) = runCatching { run(req) }.getOrElse { return@withLock false }
        if (code !in 200..299) {
            android.util.Log.w("Backend", "refresh recusado ($code): ${body.take(200)}")
            if (code == 400 || code == 401) store.clear() // refresh invalido -> volta pro login
            return@withLock false
        }
        val session = runCatching { ApexApi.json.decodeFromString(ApexApi.AuthSession.serializer(), body) }.getOrNull()
            ?: return@withLock false
        store.save(session)
        true
    } }

    /** Renova antes de vencer (abertura do app e tarefa em segundo plano), para nao depender de um 401 no meio do uso. */
    suspend fun ensureFresh() {
        val t = store.current().accessToken ?: return
        val exp = jwtClaim(t, "exp")?.toLongOrNull() ?: return
        if (exp - System.currentTimeMillis() / 1000 < 600) refreshSession(t)
    }

    // ---------------------------------------------------------------- API ApexEnem

    suspend fun apiGet(path: String, authed: Boolean = true): JsonElement =
        json.parseToJsonElement(execute({ t -> apiReq(path, t).get().build() }, authed))

    suspend fun apiPost(path: String, body: JsonElement, authed: Boolean = true): JsonElement =
        json.parseToJsonElement(execute({ t -> apiReq(path, t).post(body.toString().toRequestBody(JSON_MT)).build() }, authed))

    suspend fun apiDelete(path: String) {
        execute({ t -> apiReq(path, t).delete().build() }, true)
    }

    private fun apiReq(path: String, token: String?) = Request.Builder().url("$apiBase$path").apply {
        if (token != null) addHeader("Authorization", "Bearer $token")
    }

    /**
     * Se a resposta vier como {pending:true, cura:"..."}, faz polling em /api/ai-task/:cura
     * a cada 2.5s (mesmo intervalo do web) ate status=done. Devolve o objeto final.
     */
    suspend fun resolveAiTask(first: JsonElement, maxAttempts: Int = 96,
                              timeoutMessage: String = "A IA está demorando mais que o normal. Tente novamente em alguns minutos."): JsonElement {
        val obj = first as? JsonObject ?: return first
        val pending = obj["pending"]?.jsonPrimitive?.booleanOrNull == true
        val cura = obj["cura"]?.jsonPrimitive?.contentOrNull
        if (!pending || cura == null) return first
        repeat(maxAttempts) {
            delay(2500)
            val poll = runCatching { apiGet("/api/ai-task/$cura") as JsonObject }.getOrNull() ?: return@repeat
            when (poll["status"]?.jsonPrimitive?.contentOrNull) {
                "done" -> {
                    val r = poll["result"] ?: return JsonObject(emptyMap())
                    if (r is JsonPrimitive && r.isString) {
                        return runCatching { json.parseToJsonElement(r.content) }
                            .getOrElse { buildJsonObject { put("generalFeedback", r.content) } }
                    }
                    return r
                }
                "error" -> throw ApiException(poll["error"]?.jsonPrimitive?.contentOrNull ?: "Falha na geração por IA")
            }
        }
        throw ApiException(timeoutMessage)
    }

    // ---------------------------------------------------------------- Supabase REST (RLS)

    suspend fun sbSelect(table: String, query: String): JsonArray =
        json.parseToJsonElement(execute({ t -> sbReq("$table?$query", t).get().build() }, true)).jsonArray

    suspend fun sbInsert(table: String, row: JsonElement, upsertOn: String? = null) {
        val q = if (upsertOn != null) "?on_conflict=$upsertOn" else ""
        execute({ t ->
            sbReq("$table$q", t)
                .addHeader("Prefer", if (upsertOn != null) "resolution=merge-duplicates,return=minimal" else "return=minimal")
                .post(row.toString().toRequestBody(JSON_MT)).build()
        }, true)
    }

    suspend fun sbPatch(table: String, filter: String, row: JsonElement) {
        execute({ t ->
            sbReq("$table?$filter", t).addHeader("Prefer", "return=minimal")
                .patch(row.toString().toRequestBody(JSON_MT)).build()
        }, true)
    }

    suspend fun sbDelete(table: String, filter: String) {
        execute({ t -> sbReq("$table?$filter", t).delete().build() }, true)
    }

    /** PUT /auth/v1/user (ex.: trocar senha). */
    suspend fun authUpdate(body: JsonElement) {
        execute({ t ->
            Request.Builder().url("$sbUrl/auth/v1/user").addHeader("apikey", sbKey).addHeader("Authorization", "Bearer ${t ?: sbKey}")
                .put(body.toString().toRequestBody(JSON_MT)).build()
        }, true)
    }

    /** GET /auth/v1/user (traz os fatores de 2FA da conta). */
    suspend fun authUser(): JsonElement = json.parseToJsonElement(execute({ t ->
        Request.Builder().url("$sbUrl/auth/v1/user").addHeader("apikey", sbKey).addHeader("Authorization", "Bearer ${t ?: sbKey}").get().build()
    }, true))

    /** Desafio + verificação do 2FA (TOTP). Grava a sessão nova, já em nível aal2. */
    suspend fun mfaVerify(factorId: String, code: String) {
        suspend fun post(step: String, body: JsonElement) = execute({ t ->
            Request.Builder().url("$sbUrl/auth/v1/factors/$factorId/$step").addHeader("apikey", sbKey)
                .addHeader("Authorization", "Bearer ${t ?: sbKey}").post(body.toString().toRequestBody(JSON_MT)).build()
        }, true)
        val challenge = json.parseToJsonElement(post("challenge", JsonObject(emptyMap()))).str("id") ?: throw ApiException("Não foi possível iniciar a verificação.")
        val body = try {
            post("verify", buildJsonObject { put("challenge_id", challenge); put("code", code) })
        } catch (e: ApiException) {
            throw if (e.code in 400..422) ApiException("Código inválido. Tente de novo.", e.code) else e
        }
        store.save(ApexApi.json.decodeFromString(ApexApi.AuthSession.serializer(), body))
    }

    /** Upload no Supabase Storage (bucket avatars) e devolve a URL publica. */
    suspend fun storageUpload(bucket: String, path: String, bytes: ByteArray, contentType: String): String {
        execute({ t ->
            Request.Builder().url("$sbUrl/storage/v1/object/$bucket/$path").addHeader("apikey", sbKey)
                .addHeader("Authorization", "Bearer ${t ?: sbKey}").addHeader("x-upsert", "true").addHeader("cache-control", "3600")
                .post(bytes.toRequestBody(contentType.toMediaType())).build()
        }, true)
        return "$sbUrl/storage/v1/object/public/$bucket/$path"
    }

    /** GET cru (texto) na API — usado no export LGPD. */
    suspend fun apiGetText(path: String): String = execute({ t -> apiReq(path, t).get().build() }, true)

    private fun sbReq(pathAndQuery: String, token: String?) = Request.Builder()
        .url("$sbUrl/rest/v1/$pathAndQuery")
        .addHeader("apikey", sbKey)
        .addHeader("Authorization", "Bearer ${token ?: sbKey}")

    // ---------------------------------------------------------------- util

    fun jwtClaim(token: String, claim: String): String? = runCatching {
        val payload = android.util.Base64.decode(token.split(".")[1], android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        json.parseToJsonElement(String(payload)).jsonObject[claim]?.jsonPrimitive?.contentOrNull
    }.getOrNull()
}

// helpers de leitura tolerante
fun JsonElement?.str(key: String): String? = (this as? JsonObject)?.get(key)?.let { (it as? JsonPrimitive)?.contentOrNull }
fun JsonElement?.int(key: String): Int? = (this as? JsonObject)?.get(key)?.let { (it as? JsonPrimitive)?.let { p -> p.intOrNull ?: p.doubleOrNull?.toInt() } }
fun JsonElement?.arr(key: String): JsonArray = ((this as? JsonObject)?.get(key) as? JsonArray) ?: JsonArray(emptyList())
