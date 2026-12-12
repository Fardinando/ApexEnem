package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.data.Backend
import com.apexenem.android.data.arr
import com.apexenem.android.data.str
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val Emerald500 = Color(0xFF10B981)
private val Emerald600 = Color(0xFF059669)
private val Amber500 = Color(0xFFF59E0B)
private val Red500 = Color(0xFFEF4444)
private val Red600 = Color(0xFFDC2626)

data class SimQ(
    val id: String, val statement: String, val image: String?,
    val options: List<Triple<String, String, String?>>, val correct: String,
)

private enum class Phase { Config, Loading, Active, Result }

@Composable
fun SimuladoScreen() {
    var phase by remember { mutableStateOf(Phase.Config) }
    var subject by rememberSaveable { mutableStateOf("Geral") }
    var count by rememberSaveable { mutableStateOf(10) }
    var questions by remember { mutableStateOf<List<SimQ>>(emptyList()) }
    var currentIdx by remember { mutableStateOf(0) }
    val answered = remember { mutableStateMapOf<Int, String>() }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var scorePercent by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    fun finish() {
        val correct = questions.indices.count { answered[it] == questions[it].correct }
        scorePercent = if (questions.isEmpty()) 0 else Math.round(correct * 100f / questions.size)
        phase = Phase.Result
        scope.launch {
            runCatching { saveSimulado(scorePercent, subject) }
            // TRI: so com materia definida (no "Geral" a API nao informa a area de cada questao)
            if (subject in com.apexenem.android.data.Tri.SUBJECTS) com.apexenem.android.data.Tri.save(
                questions.indices.filter { answered[it] != null }.map { Triple(questions[it].id, answered[it]!! to questions[it].correct, subject) },
                "simulado", com.apexenem.android.data.Tri.SIMULADO,
            )
            com.apexenem.android.data.Gamification.awardXp(com.apexenem.android.data.Gamification.xpForSimulado(scorePercent))
        }
    }

    when (phase) {
        Phase.Config, Phase.Loading -> SimuladoConfig(
            subject = subject, count = count, loading = phase == Phase.Loading, errorMsg = errorMsg,
            onSubject = { subject = it }, onCount = { count = it },
            onStart = {
                errorMsg = null; phase = Phase.Loading
                scope.launch {
                    try {
                        val qs = fetchQuestions(subject, count)
                        if (qs.isEmpty()) throw Exception("Nenhuma questão encontrada para este filtro.")
                        questions = qs; answered.clear(); currentIdx = 0; phase = Phase.Active
                    } catch (e: Exception) {
                        errorMsg = e.message ?: "Não foi possível carregar questões."; phase = Phase.Config
                    }
                }
            },
        )
        Phase.Active -> SimuladoActive(
            question = questions[currentIdx], subject = subject,
            currentIdx = currentIdx,
            total = questions.size,
            answered = answered,
            selected = answered[currentIdx],
            onSelect = { letter -> answered[currentIdx] = letter },
            onPrev = { if (currentIdx > 0) currentIdx-- },
            onNext = { if (currentIdx < questions.size - 1) currentIdx++ },
            onGoTo = { currentIdx = it },
            onFinish = { finish() },
        )
        Phase.Result -> SimuladoResult(questions, answered, scorePercent, subject) { phase = Phase.Config }
    }
}

private suspend fun fetchQuestions(subject: String, count: Int): List<SimQ> {
    val r = Backend.apiGet("/api/enem-questions?subject=${java.net.URLEncoder.encode(subject, "UTF-8")}&count=$count", authed = false)
    r.str("error")?.let { if (r.arr("questions").isEmpty()) throw Exception(it) }
    return r.arr("questions").map { q ->
        SimQ(
            id = q.str("id") ?: "",
            statement = q.str("statement") ?: "",
            image = q.str("image"),
            options = q.arr("options").map { o -> Triple(o.str("letter") ?: "?", o.str("text") ?: "", o.str("image")) },
            correct = q.str("correctAnswer") ?: "",
        )
    }
}

/** Igual App.tsx handleSaveSimulado: simulado_history + activity_logs. */
private suspend fun saveSimulado(scorePercent: Int, subject: String) {
    val uid = Backend.userId() ?: return
    val date = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR")).format(java.util.Date())
    Backend.sbInsert("simulado_history", buildJsonObject {
        put("user_id", uid); put("scorePercent", scorePercent); put("date", date); put("subject", subject)
    })
    Backend.sbInsert("activity_logs", buildJsonObject {
        put("id", "act-${System.currentTimeMillis()}"); put("user_id", uid); put("type", "simulado")
        put("title", "Simulado Finalizado"); put("description", "Matéria: $subject. Acerto: $scorePercent%.")
        put("timeAgo", "Agora mesmo"); put("date", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date()))
    }, upsertOn = "id")
}

@Composable
private fun SimuladoResult(questions: List<SimQ>, answered: Map<Int, String>, score: Int, subject: String, onRestart: () -> Unit) {
    val color = when { score >= 70 -> Emerald600; score >= 40 -> Amber500; else -> Red600 }
    Column(
        Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("RESULTADO · ${subject.uppercase()}", fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate500)
                Text("$score%", fontSize = 52.sp, fontWeight = FontWeight.Black, color = color)
                val ok = questions.indices.count { answered[it] == questions[it].correct }
                Text("$ok de ${questions.size} acertos", fontSize = 12.sp, color = ApexColors.Slate500)
            }
        }
        questions.forEachIndexed { i, q ->
            val mine = answered[i]
            val right = mine == q.correct
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ApexColors.Card)
                    .border(1.dp, if (right) Emerald500 else Red500.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", fontWeight = FontWeight.Black, color = ApexColors.Slate600, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                Text(q.statement.lineSequence().firstOrNull().orEmpty(), fontSize = 11.sp, color = ApexColors.Slate800, maxLines = 2, modifier = Modifier.weight(1f))
                Text("${mine ?: "—"} / ${q.correct}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (right) Emerald600 else Red600, fontFamily = com.apexenem.android.ui.theme.ApexMono)
            }
        }
        Button(onClick = onRestart, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ApexColors.Blue600)) {
            Text("NOVO SIMULADO", fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SimuladoConfig(
    subject: String, count: Int, loading: Boolean, errorMsg: String?,
    onSubject: (String) -> Unit, onCount: (Int) -> Unit, onStart: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(ApexColors.Slate50)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text("Novo Simulado", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            Text("Monte sua prova e comece o cronômetro", fontSize = 11.sp, color = ApexColors.Slate500)
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("ÁREA DE CONHECIMENTO", fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate500)
                val areas = listOf(
                    Triple("Geral", "EN", ApexColors.Slate600),
                    Triple("Recomendado", "IA", Color(0xFF6366F1)),
                    Triple("Matemática", "MT", ApexColors.Blue600),
                    Triple("Humanas", "CH", Color(0xFFA855F7)),
                    Triple("Natureza", "CN", Emerald500),
                    Triple("Linguagens", "LC", Amber500),
                )
                areas.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (name, code, color) ->
                            val sel = subject == name || (name == "Recomendado" && subject == "Geral" && false)
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) color.copy(alpha = 0.08f) else ApexColors.Slate50)
                                    .border(if (sel) 2.dp else 1.dp, if (sel) color else ApexColors.Slate200, RoundedCornerShape(12.dp))
                                    .clickable { onSubject(if (name == "Recomendado") "Geral" else name) }
                                    .padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(color.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(code, color = color, fontWeight = FontWeight.Black, fontSize = 13.sp)
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text("NÚMERO DE QUESTÕES", fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate500)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(5, 10, 15, 20, 45).forEach { n ->
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (n == count) ApexColors.Blue600 else ApexColors.Slate50)
                                .border(1.dp, if (n == count) ApexColors.Blue600 else ApexColors.Slate200, RoundedCornerShape(10.dp))
                                .clickable { onCount(n) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(n.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (n == count) Color.White else ApexColors.Slate600)
                        }
                    }
                }

                errorMsg?.let { Text(it, color = Red600, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                Text("Questões oficiais do ENEM (2020–2023) · 3 min por questão", fontSize = 10.sp, color = ApexColors.Slate400)
                // Aviso antibatota (amber)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFEF3C7))
                        .border(1.dp, Color(0xFFFCD34D), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Shield, null, tint = Color(0xFFB45309), modifier = Modifier.size(16.dp))
                    Text(
                        "Sistema anti-batota ativo: trocar de aba ou copiar/colar durante o simulado será registrado.",
                        fontSize = 10.sp, color = Color(0xFFB45309), lineHeight = 14.sp,
                    )
                }

                // Botão iniciar (gradient green)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF21C55D), Color(0xFF04A753))))
                        .clickable(enabled = !loading) { onStart() }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(if (loading) "CARREGANDO QUESTÕES DO ENEM…" else "INICIAR SIMULADO", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SimuladoActive(
    question: SimQ, subject: String,
    currentIdx: Int, total: Int,
    answered: Map<Int, String>, selected: String?,
    onSelect: (String) -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onGoTo: (Int) -> Unit, onFinish: () -> Unit,
) {
    val timeLeft = remember { mutableStateOf(total * 3 * 60) }
    LaunchedEffect(Unit) {
        while (timeLeft.value > 0) {
            kotlinx.coroutines.delay(1000)
            timeLeft.value -= 1
        }
        onFinish() // tempo esgotado: finaliza como no web
    }
    val m = timeLeft.value / 60
    val s = timeLeft.value % 60
    val timerColor = when {
        timeLeft.value < 120 -> Red500
        timeLeft.value < 300 -> Amber500
        else -> ApexColors.Slate800
    }
    val answeredCount = answered.size

    Column(
        Modifier
            .fillMaxSize()
            .background(ApexColors.Slate50)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Timer card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Timer, null, tint = ApexColors.Blue600, modifier = Modifier.size(16.dp))
                    Text("CRONÔMETRO", fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate500)
                }
                Text(
                    "%02d:%02d".format(m, s),
                    fontSize = 44.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = timerColor,
                )
                Text("${m}min restantes · $answeredCount/$total respondidas", fontSize = 10.sp, color = ApexColors.Slate400, fontFamily = com.apexenem.android.ui.theme.ApexMono)
            }
        }

        // Question card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("QUESTÃO ${currentIdx + 1} DE $total", fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400)
                    Text(subject.uppercase(), fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400)
                }
                // Nav dots
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    (0 until total).forEach { i ->
                        val isCurrent = i == currentIdx
                        val isAnswered = answered.containsKey(i)
                        val bg = when {
                            isCurrent -> ApexColors.Blue600
                            isAnswered -> ApexColors.Blue600.copy(alpha = 0.15f)
                            else -> ApexColors.Slate100
                        }
                        val fg = when {
                            isCurrent -> Color.White
                            isAnswered -> ApexColors.Blue600
                            else -> ApexColors.Slate400
                        }
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bg)
                                .clickable { onGoTo(i) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text((i + 1).toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = fg, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                        }
                    }
                }
                // Progress
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(ApexColors.Slate100)) {
                        Box(Modifier.fillMaxWidth(answeredCount.toFloat() / total).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(ApexColors.Blue600))
                    }
                    Text("$answeredCount/$total", fontSize = 10.sp, color = ApexColors.Slate400, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                }
                Divider(color = ApexColors.Slate200)
                // Enunciado
                Text(question.statement, fontSize = 13.sp, color = ApexColors.Slate800, lineHeight = 19.sp)
                question.image?.let {
                    coil.compose.AsyncImage(model = it, contentDescription = null, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)))
                }

                question.options.forEach { (letter, text, optImage) ->
                    val isSel = selected == letter
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSel) ApexColors.Blue600.copy(alpha = 0.08f) else ApexColors.Slate50)
                            .border(1.dp, if (isSel) ApexColors.Blue600 else ApexColors.Slate200, RoundedCornerShape(12.dp))
                            .clickable { onSelect(letter) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (isSel) ApexColors.Blue600 else ApexColors.Slate100),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(letter, fontSize = 12.sp, fontWeight = FontWeight.Black, color = if (isSel) Color.White else ApexColors.Slate600, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                        }
                        Column(Modifier.weight(1f)) {
                            if (text.isNotBlank()) Text(text, fontSize = 12.sp, color = ApexColors.Slate800, lineHeight = 17.sp)
                            optImage?.let { coil.compose.AsyncImage(model = it, contentDescription = null, modifier = Modifier.fillMaxWidth()) }
                        }
                    }
                }

                // Nav footer
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onPrev,
                        enabled = currentIdx > 0,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
                    ) {
                        Icon(Icons.Outlined.ArrowBack, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Anterior", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (currentIdx < total - 1) {
                        Button(
                            onClick = onNext,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = ApexColors.Blue600.copy(alpha = 0.10f), contentColor = ApexColors.Blue600),
                        ) {
                            Text("Próxima", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Outlined.ArrowForward, null, modifier = Modifier.size(14.dp))
                        }
                    } else {
                        Button(
                            onClick = onFinish,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Red600, contentColor = Color.White),
                        ) {
                            Icon(Icons.Outlined.Flag, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Finalizar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

