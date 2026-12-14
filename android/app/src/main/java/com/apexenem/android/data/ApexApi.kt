package com.apexenem.android.data

import com.apexenem.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

private val JSON = "application/json; charset=utf-8".toMediaType()

object ApexApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val supabaseUrl get() = BuildConfig.SUPABASE_URL
    private val supabaseKey get() = BuildConfig.SUPABASE_ANON_KEY
    val isConfigured: Boolean get() = supabaseUrl.isNotBlank() && supabaseKey.isNotBlank()

    @Serializable
    data class AuthSession(
        val access_token: String,
        val refresh_token: String,
        val expires_in: Long,
        val expires_at: Long? = null,
        val token_type: String = "bearer",
        val user: JsonElement? = null,
    )

    @Serializable
    data class AuthError(val error: String? = null, val error_description: String? = null, val msg: String? = null, val message: String? = null)

    sealed class Result<out T> {
        data class Ok<T>(val value: T) : Result<T>()
        data class Err(val message: String, val code: Int = 0) : Result<Nothing>()
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun signIn(email: String, password: String, captchaToken: String? = null): Result<AuthSession> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext Result.Err("Supabase nao configurado (local.properties)")
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
            if (!captchaToken.isNullOrBlank()) {
                put("gotrue_meta_security", buildJsonObject { put("captcha_token", captchaToken) })
            }
        }.toString().toRequestBody(JSON)

        val req = Request.Builder()
            .url("$supabaseUrl/auth/v1/token?grant_type=password")
            .addHeader("apikey", supabaseKey)
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    Result.Ok(json.decodeFromString(AuthSession.serializer(), text))
                } else {
                    val err = runCatching { json.decodeFromString(AuthError.serializer(), text) }.getOrNull()
                    val msg = err?.error_description ?: err?.msg ?: err?.message ?: err?.error ?: when (resp.code) {
                        400 -> "E-mail ou senha incorretos."
                        422 -> "Dados inválidos."
                        else -> "Falha ao entrar (${resp.code})."
                    }
                    Result.Err(msg, resp.code)
                }
            }
        }.getOrElse { Result.Err(it.message ?: "Erro de rede") }
    }

    suspend fun signUp(email: String, password: String, name: String, captchaToken: String? = null): Result<AuthSession> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext Result.Err("Supabase nao configurado (local.properties)")
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
            put("data", buildJsonObject { put("name", name) })
            if (!captchaToken.isNullOrBlank()) {
                put("gotrue_meta_security", buildJsonObject { put("captcha_token", captchaToken) })
            }
        }.toString().toRequestBody(JSON)

        val req = Request.Builder()
            .url("$supabaseUrl/auth/v1/signup")
            .addHeader("apikey", supabaseKey)
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    // Signup pode retornar session direta, ou apenas user (caso precise confirmacao de email).
                    val obj = json.parseToJsonElement(text).jsonObject
                    if (obj.containsKey("access_token")) {
                        Result.Ok(json.decodeFromString(AuthSession.serializer(), text))
                    } else {
                        Result.Err("Verifique seu e-mail para confirmar a conta.", 200)
                    }
                } else {
                    val err = runCatching { json.decodeFromString(AuthError.serializer(), text) }.getOrNull()
                    Result.Err(err?.msg ?: err?.message ?: "Falha no cadastro (${resp.code}).", resp.code)
                }
            }
        }.getOrElse { Result.Err(it.message ?: "Erro de rede") }
    }

    suspend fun signOut(accessToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext Result.Ok(Unit)
        val req = Request.Builder()
            .url("$supabaseUrl/auth/v1/logout?scope=local")
            .addHeader("apikey", supabaseKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .post("".toRequestBody(JSON))
            .build()
        runCatching { client.newCall(req).execute().close(); Result.Ok(Unit) }
            .getOrElse { Result.Err(it.message ?: "Erro") }
    }

    /** Email do usuario a partir do token JWT (sem validacao de assinatura — soh leitura). */
    fun userEmailFromToken(accessToken: String): String? {
        return runCatching {
            val parts = accessToken.split(".")
            if (parts.size < 2) return null
            val payload = android.util.Base64.decode(parts[1], android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
            val obj = json.parseToJsonElement(String(payload)).jsonObject
            obj["email"]?.jsonPrimitive?.content
        }.getOrNull()
    }

    fun userNameFromToken(accessToken: String): String? {
        return runCatching {
            val parts = accessToken.split(".")
            if (parts.size < 2) return null
            val payload = android.util.Base64.decode(parts[1], android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
            val obj = json.parseToJsonElement(String(payload)).jsonObject
            val meta = obj["user_metadata"]?.jsonObject
            meta?.get("name")?.jsonPrimitive?.content ?: meta?.get("full_name")?.jsonPrimitive?.content
        }.getOrNull()
    }
}
