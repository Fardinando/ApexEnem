package com.apexenem.android.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** XP e ofensiva, iguais a App.tsx/gamification.ts do web. */
object Gamification {
    const val XP_ESSAY = 50
    fun xpForSimulado(score: Int) = when { score == 100 -> 200; score >= 80 -> 80; else -> 30 }

    suspend fun awardXp(xp: Int) = runCatching {
        val uid = Backend.userId() ?: return@runCatching
        val cur = Backend.sbSelect("profiles", "id=eq.$uid&select=total_xp").firstOrNull().int("total_xp") ?: 0
        Backend.sbPatch("profiles", "id=eq.$uid", buildJsonObject { put("total_xp", cur + xp) })
        Backend.apiPost("/api/salas/track", buildJsonObject { put("kind", "xp"); put("value", xp) })
    }

    /** Ao abrir o app: dia seguido soma ofensiva, mais de um dia zera para 1. */
    suspend fun touchStreak() = runCatching {
        val uid = Backend.userId() ?: return@runCatching
        val p = Backend.sbSelect("profiles", "id=eq.$uid&select=streak,longest_streak,last_login_date").firstOrNull() ?: return@runCatching
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val today = fmt.format(java.util.Date())
        val last = p.str("last_login_date")?.take(10)
        if (last == today) return@runCatching
        val yesterday = fmt.format(java.util.Date(System.currentTimeMillis() - 86_400_000L))
        val streak = if (last == yesterday) (p.int("streak") ?: 0) + 1 else 1
        Backend.sbPatch("profiles", "id=eq.$uid", buildJsonObject {
            put("streak", streak); put("longest_streak", maxOf(streak, p.int("longest_streak") ?: 0)); put("last_login_date", today)
        })
    }
}
