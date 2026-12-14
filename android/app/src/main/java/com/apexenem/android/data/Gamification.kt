package com.apexenem.android.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** XP e ofensiva, iguais a App.tsx/gamification.ts do web. */
object Gamification {
    const val XP_ESSAY = 50
    fun xpForSimulado(score: Int) = when { score == 100 -> 200; score >= 80 -> 80; else -> 30 }

    suspend fun awardXp(xp: Int) = runCatching {
        recordActivity()
        val uid = Backend.userId() ?: return@runCatching
        val cur = Backend.sbSelect("profiles", "id=eq.$uid&select=total_xp").firstOrNull().int("total_xp") ?: 0
        Backend.sbPatch("profiles", "id=eq.$uid", buildJsonObject { put("total_xp", cur + xp) })
        Backend.apiPost("/api/salas/track", buildJsonObject { put("kind", "xp"); put("value", xp) })
    }

    private val dayFmt get() = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    fun today(): String = dayFmt.format(java.util.Date())
    fun yesterday(): String = dayFmt.format(java.util.Date(System.currentTimeMillis() - 86_400_000L))
    private var recordedDay: String? = null

    /**
     * Ofensiva conta so com uma acao de estudo (responder questao, corrigir redacao, simulado, videoaula, aula),
     * nao por abrir o app. Dia seguido soma; mais de um dia sem acao recomeca em 1.
     * profiles.last_login_date guarda o ultimo dia com acao.
     */
    suspend fun recordActivity() = runCatching {
        if (recordedDay == today()) return@runCatching
        val uid = Backend.userId() ?: return@runCatching
        val p = Backend.sbSelect("profiles", "id=eq.$uid&select=streak,longest_streak,last_login_date").firstOrNull() ?: return@runCatching
        val today = today()
        val last = p.str("last_login_date")?.take(10)
        // Conta nova nasce com last_login_date = hoje e ofensiva 0: o primeiro estudo vale 1.
        if (last == today && (p.int("streak") ?: 0) > 0) { recordedDay = today; return@runCatching }
        val streak = if (last == yesterday()) (p.int("streak") ?: 0) + 1 else 1
        Backend.sbPatch("profiles", "id=eq.$uid", buildJsonObject {
            put("streak", streak); put("longest_streak", maxOf(streak, p.int("longest_streak") ?: 0)); put("last_login_date", today)
        })
        recordedDay = today
    }

    /** Ofensiva que vale hoje: se o ultimo dia com acao foi antes de ontem, ela ja quebrou. */
    fun effectiveStreak(p: kotlinx.serialization.json.JsonElement?): Int {
        val last = p.str("last_login_date")?.take(10)
        return if (last == today() || last == yesterday()) p.int("streak") ?: 0 else 0
    }
}
