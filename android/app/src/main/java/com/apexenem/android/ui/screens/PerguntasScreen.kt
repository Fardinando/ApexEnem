package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.apexenem.android.ui.theme.ApexMono
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

private val Q_AREAS = listOf(
    Triple("Matemática", "Matemática e suas Tecnologias", "📐"), Triple("Natureza", "Ciências da Natureza", "🧬"),
    Triple("Humanas", "Ciências Humanas", "⚖️"), Triple("Linguagens", "Linguagens e Códigos", "✍️"),
)

/** Clone de PerguntasView.tsx: banco noturno via /api/questions; se vazio, IA gera e faz polling em lote. */
@Composable
fun PerguntasScreen() {
    var area by rememberSaveable { mutableStateOf(Q_AREAS[0].first) }
    var questions by remember { mutableStateOf<List<McQuestion>>(emptyList()) }
    val answers = remember { mutableStateMapOf<Int, Int>() }
    var revealed by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val d = ApexColors.isDarkNow

    WebPage {
        WebHeader("Questões Mágicas da IA", "A inteligência artificial gera inéditas questões contextualizadas no exato estilo do ENEM, focadas na área onde você precisa de maior treino.")
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("SELECIONE A ÁREA DE CONHECIMENTO", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = ApexMono, color = W.faint, letterSpacing = 0.6.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Q_AREAS.forEach { (v, label, emoji) ->
                    val sel = area == v
                    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (sel) W.blue else W.card)
                        .border(1.dp, if (sel) W.blue else W.border, RoundedCornerShape(12.dp)).clickable { area = v }
                        .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(emoji, fontSize = 12.sp); Spacer(Modifier.width(8.dp))
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else (if (d) Color(0xFFCBD5E1) else Color(0xFF334155)))
                    }
                }
            }
        }
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(W.blue).clickable(enabled = !loading) {
            err = null; loading = true; questions = emptyList(); answers.clear(); revealed = 1
            scope.launch {
                try {
                    fetchAiQuestions(area) { questions = questions + it }
                    if (questions.isEmpty()) err = "A IA não retornou questões. Tente novamente."
                } catch (e: Exception) { err = e.message }
                loading = false
                Wallet.refresh()
            }
        }.padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(Icons.Filled.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(if (loading) "CONJURANDO QUESTÕES SOB MEDIDA..." else "GERAR QUESTÕES MÁGICAS COM IA", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = 0.6.sp)
        }
        when {
            loading && questions.isEmpty() -> Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = W.blue)
                Text("A IA está preparando suas questões...", fontSize = 13.sp, color = W.muted)
            }
            err != null -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (d) Color(0x33450A0A) else Color(0xCCFEF2F2))
                .border(2.dp, if (d) Color(0xFF991B1B) else Color(0xFFFCA5A5), RoundedCornerShape(24.dp)).padding(horizontal = 24.dp, vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Close, null, tint = Color(0xFFEF4444), modifier = Modifier.size(32.dp))
                Text("Erro ao gerar questões", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = if (d) Color(0xFFF87171) else Color(0xFFB91C1C))
                Text(err!!, fontSize = 12.sp, color = if (d) Color(0xFFFCA5A5) else Color(0xFFDC2626), textAlign = TextAlign.Center, lineHeight = 19.sp)
            }
            questions.isEmpty() -> WebEmptyState(Icons.Outlined.HelpOutline, "Nenhum treino iniciado",
                "Escolha a área acima e clique em Gerar Questões Mágicas para que o motor de correlação da IA estruture um conjunto de perguntas ENEM personalizadas para você.", minHeight = 0.dp)
            else -> questions.take(revealed).forEachIndexed { idx, q ->
                QuestionCard(idx, q, questions.size, area, answers[idx], isLast = idx == revealed - 1, canNext = revealed < questions.size,
                    onAnswer = { c ->
                        answers[idx] = c
                        scope.launch { com.apexenem.android.data.Gamification.recordActivity() }
                        scope.launch { Tri.save(listOf(Triple("ai-${q.statement.hashCode()}", ('A' + c).toString() to ('A' + q.correct).toString(), area)), "pergunta-ia", Tri.AI) }
                    }, onNext = { revealed++ })
            }
        }
        if (questions.isNotEmpty()) Text("Questões geradas por IA — simulação, podem conter imprecisões.", fontSize = 10.sp, color = W.faint)
    }
}

@Composable
private fun QuestionCard(idx: Int, q: McQuestion, total: Int, area: String, answer: Int?, isLast: Boolean, canNext: Boolean, onAnswer: (Int) -> Unit, onNext: () -> Unit) {
    val d = ApexColors.isDarkNow
    val answered = answer != null
    WebCard(padding = 24.dp) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WebBadge("QUESTÃO ${idx + 1} DE $total", W.link, if (d) Color(0x66172554) else Color(0xFFEFF6FF))
                Spacer(Modifier.width(8.dp))
                WebBadge(area, if (d) Color(0xFFC084FC) else Color(0xFF7E22CE), if (d) Color(0x663B0764) else Color(0xFFFAF5FF))
                Spacer(Modifier.weight(1f))
                if (answered) Text(if (answer == q.correct) "Gabaritou! ✓" else "Errou! ✗", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = if (answer == q.correct) Color(0xFF04A753) else Color(0xFFDC2626))
            }
            Spacer(Modifier.height(12.dp)); HorizontalDivider(color = W.border)
        }
        RichText(q.statement, 14.sp, W.title, 23.sp)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            q.options.forEachIndexed { i, text ->
                val letter = ('A' + i).toString()
                val correct = i == q.correct; val sel = answer == i
                val (bg, bd, fg) = when {
                    !answered -> Triple(if (d) Color(0x990F172A) else Color(0xFFF8FAFC), W.border, if (d) Color(0xFFE2E8F0) else Color(0xFF334155))
                    correct -> Triple(if (d) Color(0x33052E16) else Color(0xCCF0FDF4), Color(0xFF04A753), if (d) Color(0xFF86EFAC) else Color(0xFF005338))
                    sel -> Triple(Color(0x1AFEE2E2), Color(0xFFEF4444), Color(0xFFB91C1C))
                    else -> Triple(Color.Transparent, if (d) Color(0x331E293B) else Color(0xFFF1F5F9), Color(0xFF94A3B8))
                }
                Row(Modifier.fillMaxWidth().alpha(if (answered && !correct && !sel) 0.6f else 1f).clip(RoundedCornerShape(12.dp)).background(bg)
                    .border(1.dp, bd, RoundedCornerShape(12.dp)).clickable(enabled = !answered) { onAnswer(i) }.padding(14.dp)) {
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(when {
                        answered && correct -> Color(0xFF16A34A); answered && sel -> Color(0xFFEF4444); answered -> Color(0xFFE2E8F0)
                        else -> if (d) Color(0xFF0F172A) else Color(0xFFF1F5F9) }), contentAlignment = Alignment.Center) {
                        Text(letter, fontSize = 12.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold,
                            color = if (answered && (correct || sel)) Color.White else if (answered) Color(0xFF64748B) else (if (d) Color(0xFFCBD5E1) else Color(0xFF334155)))
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.padding(top = 2.dp)) { RichText(text, 12.sp, fg, 19.sp, fontWeight = if (answered && (correct || sel)) FontWeight.Medium else null) }
                }
            }
        }
        if (answered) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MenuBook, null, tint = W.link, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text("Explicação do Professor (gabarito ${'A' + q.correct})", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.link)
            }
            Text(q.explanation.ifBlank { "Explicação não disponível." }, fontSize = 12.sp, color = if (d) Color(0xFFCBD5E1) else Color(0xFF64748B), lineHeight = 19.sp)
            if (isLast && canNext) {
                HorizontalDivider(color = if (d) Color(0xFF334155) else Color(0xFFE2E8F0))
                Text("Próxima Questão →", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.blue).clickable(onClick = onNext).padding(vertical = 10.dp))
            }
            if (isLast) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                repeat(total) { i -> Box(Modifier.size(8.dp).clip(CircleShape).background(if (i <= idx) W.blue else (if (d) Color(0xFF334155) else Color(0xFFE2E8F0)))) }
            }
        }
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
