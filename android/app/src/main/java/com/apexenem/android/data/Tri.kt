package com.apexenem.android.data

import kotlinx.serialization.json.*
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Nota TRI (modelo 3PL + estimativa EAP) — porte fiel de src/lib/tri.ts e tri-params.ts. */
object Tri {
    data class Params(val a: Double, val b: Double, val c: Double)
    val SIMULADO = Params(1.2, 0.3, 0.18)
    val AI = Params(1.0, 0.0, 0.20)
    val SUBJECTS = listOf("Matemática", "Natureza", "Humanas", "Linguagens")

    private fun prob(t: Double, p: Params) = p.c + (1 - p.c) / (1 + exp((-p.a * (t - p.b)).coerceIn(-500.0, 500.0)))

    fun thetaEAP(rs: List<Pair<Boolean, Params>>): Double {
        if (rs.isEmpty()) return 0.0
        var ws = 0.0; var w = 0.0
        for (i in 0 until 40) {
            val t = -4 + i * (8.0 / 39)
            var ll = 0.0
            rs.forEach { (ok, p) -> val pr = prob(t, p).coerceIn(1e-10, 1 - 1e-10); ll += if (ok) ln(pr) else ln(1 - pr) }
            val post = exp(ll) * exp(-0.5 * t * t) / sqrt(2 * Math.PI)
            ws += t * post; w += post
        }
        return if (w < 1e-20) 0.0 else (ws / w).coerceIn(-4.0, 4.0)
    }

    fun score(theta: Double) = Math.round(500 + theta * 100).toInt()
    fun label(s: Int) = when { s < 350 -> "Iniciante"; s < 450 -> "Básico"; s < 550 -> "Intermediário"; s < 650 -> "Avançado"; s < 750 -> "Muito Avançado"; else -> "Excelente" }

    /** subject -> (nota TRI ou null se < 3 respostas, total de respostas). */
    suspend fun profile(): Map<String, Pair<Int?, Int>> {
        val uid = Backend.userId() ?: return emptyMap()
        val rows = runCatching { Backend.sbSelect("question_responses", "user_id=eq.$uid&select=subject,is_correct,item_params") }.getOrElse { JsonArray(emptyList()) }
        return SUBJECTS.associateWith { sub ->
            val rs = rows.filter { it.str("subject") == sub }.map { r ->
                val ip = (r as JsonObject)["item_params"]
                val p = Params(ip.dbl("a") ?: 1.0, ip.dbl("b") ?: 0.0, ip.dbl("c") ?: 0.2)
                (r["is_correct"]?.jsonPrimitive?.booleanOrNull == true) to p
            }
            (if (rs.size < 3) null else score(thetaEAP(rs))) to rs.size
        }
    }

    /** Salva respostas (question_responses) — igual saveQuestionResponses do web. */
    suspend fun save(items: List<Triple<String, Pair<String, String>, String>>, source: String, params: Params) = runCatching {
        // items: (questionId, (selected, correct), subject)
        val uid = Backend.userId() ?: return@runCatching
        if (items.isEmpty()) return@runCatching
        Backend.sbInsert("question_responses", JsonArray(items.mapIndexed { i, (qid, ans, sub) ->
            buildJsonObject {
                put("id", "q-${System.currentTimeMillis().toString(36)}-$i-${(Math.random() * 1e6).toInt()}")
                put("user_id", uid); put("question_id", qid)
                put("selected_answer", ans.first); put("correct_answer", ans.second); put("is_correct", ans.first == ans.second)
                put("subject", sub); put("source", source)
                put("item_params", buildJsonObject { put("a", params.a); put("b", params.b); put("c", params.c) })
            }
        }))
    }
}

fun JsonElement?.dbl(key: String): Double? = (this as? JsonObject)?.get(key)?.let { (it as? JsonPrimitive)?.doubleOrNull }
