package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private val Q_AREAS = listOf("Matemática", "Humanas", "Natureza", "Linguagens")

/** Questões IA (PerguntasView.tsx): banco noturno via /api/questions; se vazio, IA gera e faz polling em lote. */
@Composable
fun PerguntasScreen() {
    var area by rememberSaveable { mutableStateOf(Q_AREAS[0]) }
    var questions by remember { mutableStateOf<List<McQuestion>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var acertos by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Questões IA", "Questões inéditas no estilo ENEM geradas por IA")
        AreaChips(Q_AREAS, area) { area = it }
        PrimaryButton(if (loading) "GERANDO QUESTÕES…" else "GERAR QUESTÕES DE ${area.uppercase()}", loading = loading) {
            err = null; loading = true; questions = emptyList(); acertos = 0
            scope.launch {
                try {
                    fetchAiQuestions(area) { questions = questions + it }
                    if (questions.isEmpty()) err = "A IA não retornou questões. Tente novamente."
                } catch (e: Exception) { err = e.message }
                loading = false
                Wallet.refresh()
            }
        }
        ErrorText(err)
        if (questions.isNotEmpty()) Text("Acertos: $acertos de ${questions.size}", fontSize = 12.sp, color = ApexColors.Slate500)
        questions.forEachIndexed { i, q ->
            McQuestionCard(i + 1, q, onChoice = { chosen ->
                if (chosen == q.correct) acertos++
                scope.launch { Tri.save(listOf(Triple("ai-${q.statement.hashCode()}", ('A' + chosen).toString() to ('A' + q.correct).toString(), area)), "pergunta-ia", Tri.AI) }
            })
        }
        if (questions.isNotEmpty()) Text("Questões geradas por IA — simulação, podem conter imprecisões.", fontSize = 10.sp, color = ApexColors.Slate400)
        Spacer(Modifier.height(16.dp))
    }
}

internal fun parseMc(q: JsonElement): McQuestion? {
    val opts = q.arr("options").map { o -> if (o is JsonPrimitive) o.content else (o.str("text") ?: "") }
    if (opts.size < 2) return null
    val ca = q.str("correctAnswer")
    val correct = q.int("correctIndex") ?: ca?.firstOrNull()?.let { it.uppercaseChar() - 'A' } ?: 0
    return McQuestion(q.str("statement") ?: return null, opts, correct.coerceIn(0, opts.size - 1), q.str("explanation") ?: q.str("feedback") ?: "", q.str("topic"))
}

private suspend fun fetchAiQuestions(area: String, onBatch: (List<McQuestion>) -> Unit) {
    val r = Backend.apiPost("/api/questions", buildJsonObject { put("area", area); put("hardSubjects", JsonArray(emptyList())) })
    val direct = r.arr("questions").mapNotNull(::parseMc)
    if (direct.isNotEmpty()) { onBatch(direct); return }
    val curas = r.arr("curas").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    if (curas.isEmpty()) throw Exception(r.str("error") ?: "Não foi possível iniciar a geração.")
    val seen = mutableSetOf<String>()
    val deadline = System.currentTimeMillis() + 180_000
    while (System.currentTimeMillis() < deadline && seen.size < curas.size) {
        delay(2500)
        val results = runCatching { Backend.apiGet("/api/questions/status-batch?curas=${curas.joinToString(",")}") as JsonArray }.getOrNull() ?: continue
        results.forEach { res ->
            val cura = res.str("cura") ?: return@forEach
            when (res.str("status")) {
                "done" -> if (seen.add(cura)) onBatch(res.arr("result").mapNotNull(::parseMc))
                "error" -> seen.add(cura)
            }
        }
    }
}
