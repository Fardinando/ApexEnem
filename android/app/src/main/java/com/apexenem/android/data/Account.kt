package com.apexenem.android.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Calendar
import java.util.Locale

/** O que falta antes de abrir a conta (mesmas travas do App.tsx do site). */
sealed interface AccountState {
    data object Loading : AccountState
    data object Ready : AccountState
    data object MissingBirthdate : AccountState
    data class Mfa(val factorId: String) : AccountState
    data class Failed(val message: String) : AccountState
}

object Account {
    const val CONSENT_VERSION = "2026-10-26-eca-digital"

    var state by mutableStateOf<AccountState>(AccountState.Loading)
        private set

    /** Só é adulto quando a data de nascimento confirma. Na dúvida, os anúncios seguem as regras de menor. */
    var isAdult = false
        private set

    private lateinit var prefs: SharedPreferences
    fun init(ctx: Context) { prefs = ctx.applicationContext.getSharedPreferences("apex_account", Context.MODE_PRIVATE) }

    fun reset() { state = AccountState.Loading; isAdult = false; prefs.edit().clear().apply() }

    /** Quem já passou pela conferência neste aparelho entra direto; ela roda de novo por trás. */
    suspend fun check() {
        val uid = Backend.userId() ?: return
        val known = prefs.getString("uid", null) == uid
        if (known) { isAdult = prefs.getBoolean("adult", false); state = AccountState.Ready } else state = AccountState.Loading
        try {
            val user = Backend.authUser()
            val factor = user.arr("factors").firstOrNull { it.str("status") == "verified" }?.str("id")
            if (factor != null && Backend.accessToken()?.let { Backend.jwtClaim(it, "aal") } != "aal2") {
                state = AccountState.Mfa(factor); return
            }
            val p = Backend.sbSelect("profiles", "id=eq.$uid&select=birthdate,is_minor,parent_email").firstOrNull()
                ?: throw Exception("Perfil não encontrado. Tente de novo.")
            val age = p.str("birthdate")?.let(::ageFromIso)
            if (age == null) { state = AccountState.MissingBirthdate; return }
            isAdult = age >= 18
            prefs.edit().putString("uid", uid).putBoolean("adult", isAdult).apply()
            state = AccountState.Ready
            val noticeSent = ((user as? JsonObject)?.get("app_metadata") as? JsonObject)?.get("parent_notice_sent_at")
            if (!isAdult && p.str("parent_email") != null && (noticeSent == null || noticeSent is JsonNull)) {
                // O servidor envia uma única vez por conta.
                runCatching { Backend.apiPost("/api/send-parental-notice", buildJsonObject { put("student_id", uid) }) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!known) state = AccountState.Failed(e.message ?: "Sem conexão.")
        }
    }

    /** Código do app autenticador. A sessão nova (aal2) é gravada e a conferência roda de novo. */
    suspend fun verifyMfa(factorId: String, code: String) {
        Backend.mfaVerify(factorId, code)
        check()
    }

    suspend fun completeProfile(birthIso: String, parentEmail: String?) {
        val uid = Backend.userId() ?: throw Exception("Sessão expirada. Entre novamente.")
        Backend.sbPatch("profiles", "id=eq.$uid", buildJsonObject {
            put("birthdate", birthIso); put("consent_version", CONSENT_VERSION)
            if (parentEmail != null) { put("parent_email", parentEmail); put("parent_consent_at", nowIso()) }
        })
        check()
    }

    fun nowIso(): String = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
}

/** "31/12/2008" (ou só os dígitos) -> "2008-12-31"; null se a data não existe. */
fun birthToIso(text: String): String? {
    val n = text.filter(Char::isDigit)
    if (n.length != 8) return null
    val d = n.substring(0, 2).toInt(); val m = n.substring(2, 4).toInt(); val y = n.substring(4).toInt()
    return runCatching {
        Calendar.getInstance().apply { isLenient = false; clear(); set(y, m - 1, d); time }
        String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
    }.getOrNull()
}

fun ageFromIso(iso: String, today: Calendar = Calendar.getInstance()): Int? {
    val (y, m, d) = iso.take(10).split("-").mapNotNull(String::toIntOrNull).takeIf { it.size == 3 } ?: return null
    val month = today.get(Calendar.MONTH) + 1
    val hadBirthday = month > m || (month == m && today.get(Calendar.DAY_OF_MONTH) >= d)
    return today.get(Calendar.YEAR) - y - if (hadBirthday) 0 else 1
}

/** Regras de idade do cadastro do site. Devolve a mensagem de erro, ou null se está tudo certo. */
fun birthError(birth: String, email: String, parentEmail: String, consent: Boolean): String? {
    val age = birthToIso(birth)?.let { ageFromIso(it) }
    val parent = parentEmail.trim()
    return when {
        age == null || age < 0 || age > 120 -> "Informe uma data de nascimento válida (dia/mês/ano)."
        age < 13 -> "O ApexEnem é destinado a estudantes a partir dos 13 anos."
        age >= 18 -> null
        !Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(parent) -> "Para menores de 18 anos é obrigatório informar o e-mail de um responsável legal."
        parent.equals(email.trim(), true) -> "O e-mail do responsável deve ser diferente do seu."
        !consent -> "É necessário confirmar que um responsável autorizou o cadastro."
        else -> null
    }
}
