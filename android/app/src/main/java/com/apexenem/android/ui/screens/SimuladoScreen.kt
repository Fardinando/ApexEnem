package com.apexenem.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.apexenem.android.data.Backend
import com.apexenem.android.data.arr
import com.apexenem.android.data.str
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ApexMono
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

data class SimQ(
    val id: String, val statement: String, val image: String?,
    val options: List<Triple<String, String, String?>>, val correct: String, val area: String? = null,
)

private const val MIN_Q = 3
private const val MAX_Q = 15
private const val SEC_PER_Q = 180
private val SUBJECT_OPTIONS = listOf("Recomendado", "Matemática", "Natureza", "Humanas", "Linguagens", "Geral")
private val SUBJECT_LABELS = mapOf(
    "Linguagens" to "Linguagens e Códigos", "Humanas" to "Ciências Humanas", "Natureza" to "Ciências da Natureza",
    "Matemática" to "Matemática", "Geral" to "Geral (Todas as Áreas)", "Recomendado" to "Recomendado (Baseado no seu desempenho)",
)
private val GREEN_GRAD = Brush.horizontalGradient(listOf(Color(0xFF21C55D), Color(0xFF04A753)))

/** Clone de SimuladosView.tsx (layout mobile do site). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimuladoScreen() {
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf("Recomendado") }
    var count by rememberSaveable { mutableIntStateOf(5) }
    var loading by remember { mutableStateOf(false) }
    var loadErr by remember { mutableStateOf<String?>(null) }
    var recommended by remember { mutableStateOf("Matemática") }
    var questions by remember { mutableStateOf<List<SimQ>>(emptyList()) }
    var subject by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(false) }
    var idx by remember { mutableIntStateOf(0) }
    val answers = remember { mutableStateMapOf<Int, String>() }
    var timeLeft by remember { mutableIntStateOf(0) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var score by remember { mutableStateOf<Int?>(null) }
    var avgTime by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showFinish by remember { mutableStateOf(false) }
    var showCancel by remember { mutableStateOf(false) }
    // Anti-batota (mesma regra do SimuladosView.tsx): 3 alertas encerram a prova
    var warnings by remember { mutableIntStateOf(0) }
    val reasons = remember { mutableStateListOf<String>() }
    var showWarning by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    var warnTick by remember { mutableIntStateOf(0) }
    fun warn(reason: String) {
        if (!active || showBlocked) return
        warnings++
        if (reason !in reasons) reasons.add(reason)
        showWarning = true; warnTick++
        if (warnings >= BLOCK_THRESHOLD) showBlocked = true
    }
    LaunchedEffect(warnTick) { if (showWarning) { delay(8000); showWarning = false } }
    AntiCheat(active && !showBlocked, onLeave = { warn("Saiu do app durante a prova") },
        onReturn = { secs -> if (reasons.isNotEmpty() && secs > 0) { val r = "Voltou após ${secs}s fora da prova"; reasons.remove(r); reasons.add(r) } },
        onFocusLost = { warn("Abriu outra janela por cima da prova (notificações, janela flutuante ou tela dividida)") })

    // Recomendado = área com pior nota TRI (com respostas); senão Matemática (igual ao padrão do site)
    LaunchedEffect(Unit) {
        runCatching { com.apexenem.android.data.Tri.profile() }.getOrNull()
            ?.filter { it.value.first != null }?.minByOrNull { it.value.first!! }?.let { recommended = it.key }
    }

    fun save(pct: Int) {
        if (saved || saving) return
        saving = true
        scope.launch {
            // Se não gravar, o botão "Salvar Resultado" continua ali para tentar de novo.
            if (runCatching { saveSimulado(pct, subject) }.isSuccess) {
                saved = true
                com.apexenem.android.data.Tri.save(
                    questions.indices.filter { answers[it] != null }.map { Triple(questions[it].id, answers[it]!! to questions[it].correct, questions[it].area ?: subject) }
                        .filter { it.third in com.apexenem.android.data.Tri.SUBJECTS },
                    "simulado", com.apexenem.android.data.Tri.SIMULADO,
                )
                com.apexenem.android.data.Gamification.awardXp(com.apexenem.android.data.Gamification.xpForSimulado(pct))
            }
            saving = false
        }
    }

    fun finish() {
        val correct = questions.indices.count { answers[it] == questions[it].correct }
        val pct = if (questions.isEmpty()) 0 else Math.round(correct * 100f / questions.size)
        avgTime = (((System.currentTimeMillis() - startedAt) / 1000) / questions.size.coerceAtLeast(1)).toInt()
        score = pct; active = false; showFinish = false
        save(pct)
    }

    LaunchedEffect(active) {
        while (active && timeLeft > 0) { delay(1000); timeLeft-- }
        if (active && timeLeft <= 0) finish()
    }
    BackHandler(enabled = active) { showCancel = true }

    WebPage {
        WebHeader("Simulados ENEM Cronometrados", "Questões reais do ENEM via enem.dev com cronômetro proporcional e gestão ativa de tempo.")

        when {
            active -> {
                if (showWarning) CheatBanner(reasons.lastOrNull(), warnings)
                ActiveExam(
                questions, idx, answers, subject, timeLeft,
                onSelect = { answers[idx] = it }, onGo = { idx = it },
                onFinish = { showFinish = true }, onCancel = { showCancel = true },
            ) }
            score != null -> ResultCard(questions, answers, subject, score!!, avgTime, saved, onSave = { save(score!!) }) {
                score = null; questions = emptyList(); answers.clear()
            }
            else -> WebCard(padding = 24.dp, gap = 24.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Configurar Novo Simulado", fontSize = 18.sp, fontWeight = FontWeight.Black, color = W.title, textAlign = TextAlign.Center)
                    Text("Escolha a área e a quantidade de questões para iniciar o cronômetro", fontSize = 12.sp, color = W.faint, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp)); HorizontalDivider(color = W.border)
                }
                loadErr?.let {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) Color(0x4D450A0A) else Color(0xFFFEF2F2))
                        .border(1.dp, if (ApexColors.isDarkNow) Color(0x66991B1B) else Color(0xFFFECACA), RoundedCornerShape(12.dp)).padding(12.dp)) {
                        Icon(Icons.Outlined.WarningAmber, null, tint = Color(0xFFDC2626), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                        Text(it, fontSize = 12.sp, color = if (ApexColors.isDarkNow) Color(0xFFF87171) else Color(0xFFDC2626))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WebLabel("Área do Conhecimento")
                    var open by remember { mutableStateOf(false) }
                    Box {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp))
                            .clickable { open = true }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(SUBJECT_LABELS[selected]!!, fontSize = 14.sp, color = W.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = W.faint, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(open, { open = false }) {
                            SUBJECT_OPTIONS.forEach { o -> DropdownMenuItem({ Text(SUBJECT_LABELS[o]!!, fontSize = 14.sp) }, { selected = o; open = false }) }
                        }
                    }
                    if (selected == "Recomendado") Text(buildAnnotatedString {
                        append("⚡ Recomendamos "); pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(SUBJECT_LABELS[recommended]); pop()
                        append(" com base nas suas respostas incorretas.")
                    }, fontSize = 11.sp, color = if (ApexColors.isDarkNow) Color(0xFF60A5FA) else Color(0xFF3B82F6), modifier = Modifier.padding(top = 4.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WebLabel("Quantidade de Questões", Modifier.weight(1f))
                        Text("$count", fontSize = 14.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = W.link,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (ApexColors.isDarkNow) Color(0x66172554) else Color(0xFFEFF6FF)).padding(horizontal = 10.dp, vertical = 2.dp))
                    }
                    Slider(count.toFloat(), { count = it.toInt() }, valueRange = MIN_Q.toFloat()..MAX_Q.toFloat(), steps = MAX_Q - MIN_Q - 1,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFF3B82F6), activeTrackColor = Color(0xFF3B82F6),
                            inactiveTrackColor = if (ApexColors.isDarkNow) Color(0xFF334155) else Color(0xFFE2E8F0),
                            activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                        thumb = { Box(Modifier.size(18.dp).clip(CircleShape).background(Color(0xFF3B82F6))) },
                        track = { st -> Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(8.dp)).background(if (ApexColors.isDarkNow) Color(0xFF334155) else Color(0xFFE2E8F0))) {
                            Box(Modifier.fillMaxWidth((st.value - st.valueRange.start) / (st.valueRange.endInclusive - st.valueRange.start)).fillMaxHeight().background(Color(0xFF3B82F6))) } })
                    Row {
                        Text("$MIN_Q questões", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, modifier = Modifier.weight(1f))
                        Text("${count * SEC_PER_Q / 60} min de prova", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                        Text("$MAX_Q questões", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp)).padding(16.dp)) {
                    Icon(Icons.Outlined.Schedule, null, tint = W.blue, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Regras do Simulado ApexEnem:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = W.body)
                        listOf("O tempo médio por questão do ENEM é de 3 minutos.", "Cronômetro proporcional ao número de questões (${count * 3} min total).",
                            "Você pode avançar ou retroceder livremente entre as questões.", "Resultado com estatísticas detalhadas e gabarito ao final.").forEach {
                            Row { Text("•", fontSize = 12.sp, color = Color(0xFF777587)); Spacer(Modifier.width(8.dp)); Text(it, fontSize = 12.sp, color = Color(0xFF777587), lineHeight = 17.sp) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) Color(0x33451A03) else Color(0xFFFFFBEB))
                    .border(1.dp, if (ApexColors.isDarkNow) Color(0x4D92400E) else Color(0x80FDE68A), RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Icon(Icons.Outlined.Shield, null, tint = if (ApexColors.isDarkNow) Color(0xCCFBBF24) else Color(0xFFB45309), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                    Text("Sistema anti-batota ativo: sair do app durante o simulado será registrado.", fontSize = 11.sp, color = if (ApexColors.isDarkNow) Color(0xCCFBBF24) else Color(0xFFB45309), lineHeight = 16.sp)
                }
                Row(Modifier.fillMaxWidth().alpha(if (loading) 0.5f else 1f).clip(RoundedCornerShape(12.dp)).background(GREEN_GRAD)
                    .clickable(enabled = !loading) {
                        loading = true; loadErr = null
                        val subj = if (selected == "Recomendado") recommended else selected
                        scope.launch {
                            try {
                                val qs = fetchQuestions(subj, count)
                                if (qs.isEmpty()) throw Exception("Nenhuma questão encontrada para este filtro.")
                                questions = qs; subject = subj; answers.clear(); idx = 0; timeLeft = qs.size * SEC_PER_Q
                                startedAt = System.currentTimeMillis(); saved = false; score = null; active = true
                                warnings = 0; reasons.clear(); showWarning = false; showBlocked = false
                            } catch (e: Exception) { loadErr = e.message ?: "Não foi possível carregar questões do ENEM. Verifique sua conexão e tente novamente." }
                            loading = false
                        }
                    }.padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    else Icon(Icons.Outlined.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (loading) "CARREGANDO QUESTÕES DO ENEM..." else "INICIAR SIMULADO", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = 0.6.sp)
                }
            }
        }
    }

    if (showFinish) {
        val blank = questions.size - answers.size
        ConfirmDialog(Icons.Outlined.WarningAmber, Color(0xFFF59E0B), if (ApexColors.isDarkNow) Color(0x66451A03) else Color(0xFFFFFBEB), "Finalizar Simulado?",
            if (blank > 0) "Atenção: Você ainda possui $blank questão(ões) em branco! Deseja realmente concluir o simulado?"
            else "Excelente! Todas as questões foram respondidas. Pronto para ver seu resultado?",
            "Voltar à Prova", "Sim, Finalizar!", Color(0xFF16A34A), { showFinish = false }) { finish() }
    }
    if (showBlocked) BlockedDialog(warnings, reasons) {
        showBlocked = false; active = false; questions = emptyList(); answers.clear(); reasons.clear(); warnings = 0
    }
    if (showCancel) ConfirmDialog(Icons.Outlined.Close, Color(0xFFEF4444), if (ApexColors.isDarkNow) Color(0x66450A0A) else Color(0xFFFEF2F2), "Abandonar Simulado?",
        "Seu tempo e progresso serão completamente perdidos. Esta ação não pode ser desfeita.", "Continuar Prova", "Abandonar", Color(0xFFDC2626),
        { showCancel = false }) { showCancel = false; active = false; questions = emptyList(); answers.clear() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveExam(
    qs: List<SimQ>, idx: Int, answers: Map<Int, String>, subject: String, timeLeft: Int,
    onSelect: (String) -> Unit, onGo: (Int) -> Unit, onFinish: () -> Unit, onCancel: () -> Unit,
) {
    val q = qs[idx]
    val answered = answers.size
    val blank = qs.size - answered
    WebCard(padding = 24.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Text("QUESTÃO ${idx + 1} DE ${qs.size}", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = W.faint, modifier = Modifier.weight(1f))
                Text((SUBJECT_LABELS[subject] ?: subject).uppercase(), fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = W.faint)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                qs.indices.forEach { i -> NavDot(i, i == idx, answers[i] != null, 28) { onGo(i) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(50)).background(W.track)) {
                    Box(Modifier.fillMaxWidth(answered / qs.size.toFloat()).fillMaxHeight().clip(RoundedCornerShape(50)).background(Color(0xFF3B82F6)))
                }
                Spacer(Modifier.width(8.dp))
                Text("$answered/${qs.size}", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint)
            }
        }
        HorizontalDivider(color = W.border)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RichText(q.statement, 14.sp, W.title, 23.sp, extraImage = q.image)
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            q.options.forEach { (letter, text, img) ->
                val sel = answers[idx] == letter
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (sel) (if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color(0xFFEFF6FF)) else (if (ApexColors.isDarkNow) Color(0x730F172A) else Color(0xFFF8FAFC)))
                        .border(1.dp, if (sel) Color(0xFF3B82F6) else W.border, RoundedCornerShape(12.dp)).clickable { onSelect(letter) }.padding(14.dp),
                ) {
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(if (sel) W.blue else (if (ApexColors.isDarkNow) Color(0xCC0F172A) else Color(0xFFF1F5F9))),
                        contentAlignment = Alignment.Center) {
                        Text(letter, fontSize = 12.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = if (sel) Color.White else (if (ApexColors.isDarkNow) Color(0xFF94A3B8) else Color(0xFF475569)))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.padding(top = 2.dp)) {
                        RichText(text, 12.sp, if (sel) (if (ApexColors.isDarkNow) Color(0xFF93C5FD) else Color(0xFF1E3A8A)) else (if (ApexColors.isDarkNow) Color(0xFFCBD5E1) else Color(0xFF334155)),
                            19.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, extraImage = img)
                    }
                }
            }
        }
        HorizontalDivider(color = W.border)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.alpha(if (idx == 0) 0.3f else 1f).clip(RoundedCornerShape(12.dp)).border(1.dp, W.border, RoundedCornerShape(12.dp))
                .clickable(enabled = idx > 0) { onGo(idx - 1) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text("Anterior", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
            }
            Spacer(Modifier.weight(1f))
            if (blank > 0) { Text("$blank em branco", fontSize = 10.sp, fontFamily = ApexMono, color = if (ApexColors.isDarkNow) Color(0xFFFBBF24) else Color(0xFFF59E0B)); Spacer(Modifier.width(8.dp)) }
            if (idx < qs.size - 1) Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color(0xFFEFF6FF))
                .clickable { onGo(idx + 1) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Próxima", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.link); Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = W.link, modifier = Modifier.size(16.dp))
            } else Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFDC2626)).clickable(onClick = onFinish).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Flag, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text("Finalizar Simulado", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }

    // Cronômetro
    WebCard(padding = 24.dp, gap = 16.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Schedule, null, tint = W.blue, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text("CRONÔMETRO", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.ExtraBold, color = W.faint, letterSpacing = 0.6.sp)
            }
            Text("%02d:%02d".format(timeLeft / 60, timeLeft % 60), fontSize = 36.sp, fontFamily = ApexMono, fontWeight = FontWeight.ExtraBold,
                color = when { timeLeft < 120 -> if (ApexColors.isDarkNow) Color(0xFFF87171) else Color(0xFFDC2626); timeLeft < 300 -> if (ApexColors.isDarkNow) Color(0xFFFBBF24) else Color(0xFFD97706); else -> if (ApexColors.isDarkNow) Color(0xFFF3EFFC) else Color(0xFF1B1B24) })
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Gerencie sua velocidade para concluir todas as ${qs.size} questões!", fontSize = 12.sp, color = W.faint, textAlign = TextAlign.Center, lineHeight = 19.sp)
                Text("${timeLeft / 60}min restantes · $answered/${qs.size} respondidas", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint)
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(GREEN_GRAD).clickable(onClick = onFinish).padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text("Entregar Prova", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Text("Cancelar Teste", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp))
                    .clickable(onClick = onCancel).padding(vertical = 10.dp))
        }
    }
    WebCard(padding = 16.dp, gap = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.TrackChanges, null, tint = W.faint, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
            Text("NAVEGAÇÃO RÁPIDA", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = W.faint)
        }
        qs.indices.chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { i ->
                    val cur = i == idx; val ans = answers[i] != null
                    Box(Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(6.dp)).background(dotBg(cur, ans)).clickable { onGo(i) }, contentAlignment = Alignment.Center) {
                        Text("${i + 1}", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = dotFg(cur, ans))
                    }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun dotBg(cur: Boolean, ans: Boolean) = when {
    cur -> Color(0xFF2563EB); ans -> if (ApexColors.isDarkNow) Color(0x66172554) else Color(0xFFDBEAFE); else -> if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color(0xFFF1F5F9)
}
private fun dotFg(cur: Boolean, ans: Boolean) = when {
    cur -> Color.White; ans -> if (ApexColors.isDarkNow) Color(0xFF60A5FA) else Color(0xFF1D4ED8); else -> if (ApexColors.isDarkNow) Color(0xFF475569) else Color(0xFF94A3B8)
}

@Composable
private fun NavDot(i: Int, cur: Boolean, ans: Boolean, size: Int, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)).background(dotBg(cur, ans)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("${i + 1}", fontSize = 12.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = dotFg(cur, ans))
    }
}

@Composable
private fun ResultCard(qs: List<SimQ>, answers: Map<Int, String>, subject: String, pct: Int, avg: Int, saved: Boolean, onSave: () -> Unit, onRestart: () -> Unit) {
    val scope = rememberCoroutineScope()
    var showGab by remember { mutableStateOf(false) }
    var expl by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loadingExpl by remember { mutableStateOf(false) }
    var explErr by remember { mutableStateOf<String?>(null) }
    WebCard(padding = 24.dp, gap = 32.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.clip(CircleShape).background(if (ApexColors.isDarkNow) Color(0x73172554) else Color(0xFFEFF6FF)).padding(16.dp)) {
                Icon(Icons.Outlined.WorkspacePremium, null, tint = if (ApexColors.isDarkNow) Color(0xFF34D399) else W.blue, modifier = Modifier.size(40.dp))
            }
            Text("Simulado Concluído!", fontSize = 24.sp, fontWeight = FontWeight.Black, color = W.title)
            Text(buildAnnotatedString {
                append("Exame em "); pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(SUBJECT_LABELS[subject] ?: subject); pop()
                append(" com ${qs.size} questões reais do ENEM.")
            }, fontSize = 12.sp, color = W.faint, textAlign = TextAlign.Center, lineHeight = 19.sp)
            Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                StatBox("$pct%", "TAXA DE ACERTO", when { pct >= 70 -> if (ApexColors.isDarkNow) Color(0xFF4ADE80) else Color(0xFF16A34A); pct >= 50 -> if (ApexColors.isDarkNow) Color(0xFFFBBF24) else Color(0xFFD97706); else -> if (ApexColors.isDarkNow) Color(0xFFF87171) else Color(0xFFDC2626) }, false)
                StatBox("${avg}s", "TEMPO MÉDIO/QUESTÃO", if (ApexColors.isDarkNow) Color(0xFFD1D5DB) else Color(0xFF334155), true)
            }
            HorizontalDivider(color = W.border)
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Gabarito e Resolução", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title, modifier = Modifier.weight(1f))
                WebOutlineButton(if (showGab) "Esconder Gabarito" else "Ver Gabarito Detalhado", color = W.link) {
                    showGab = !showGab
                }
            }
            // Explicações custam moedas: só quando o aluno pede. O simulado tem no máximo 15 questões, um pedido cobre todas.
            val missing = qs.filter { it.id !in expl }
            if (showGab && missing.isNotEmpty()) WebPrimaryButton(if (loadingExpl) "Gerando explicações…" else "Explicar ${missing.size} questões com IA (3 moedas)",
                enabled = !loadingExpl, uppercase = false) {
                loadingExpl = true; explErr = null
                scope.launch {
                    try { expl = expl + fetchExplanations(missing) } catch (e: Exception) { explErr = e.message ?: "Não foi possível gerar as explicações agora." }
                    loadingExpl = false
                    com.apexenem.android.data.Wallet.refresh()
                }
            }
            explErr?.let { Text(it, fontSize = 12.sp, color = W.red) }
            if (showGab) qs.forEachIndexed { i, q ->
                val ok = answers[i] == q.correct
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) Color(0x0DF8FAFC) else Color(0x80F8FAFC))
                    .border(1.dp, if (ok) (if (ApexColors.isDarkNow) Color(0x4D052E16) else Color(0xFFBBF7D0)) else (if (ApexColors.isDarkNow) Color(0x4D450A0A) else Color(0xFFFEE2E2)), RoundedCornerShape(12.dp))
                    .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WebBadge("QUESTÃO ${i + 1}", W.blue, if (ApexColors.isDarkNow) Color(0x66172554) else Color(0xFFEFF6FF))
                        Spacer(Modifier.weight(1f))
                        Text(if (ok) "Acertou ✓" else "Sua: ${answers[i] ?: "—"} | Correto: ${q.correct}", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            color = if (ok) Color(0xFF16A34A) else Color(0xFFEF4444))
                    }
                    RichText(q.statement, 12.sp, if (ApexColors.isDarkNow) Color(0xFFE2E8F0) else Color(0xFF1E293B), 19.sp, fontStyle = FontStyle.Italic, extraImage = q.image)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color.White)
                        .border(1.dp, W.border, RoundedCornerShape(8.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.MenuBook, null, tint = W.blue, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
                            Text("Resposta Correta: ${q.correct}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = W.body)
                        }
                        expl[q.id]?.let { Text(it, fontSize = 11.sp, lineHeight = 17.sp, color = W.body) }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.clip(RoundedCornerShape(12.dp))
                .background(if (saved) (if (ApexColors.isDarkNow) Color(0x33052E16) else Color(0xFFF0FDF4)) else W.blue)
                .then(if (saved) Modifier.border(1.dp, if (ApexColors.isDarkNow) Color(0x66166534) else Color(0xFFBBF7D0), RoundedCornerShape(12.dp)) else Modifier)
                .clickable(enabled = !saved, onClick = onSave).padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val c = if (saved) (if (ApexColors.isDarkNow) Color(0xFF4ADE80) else Color(0xFF16A34A)) else Color.White
                Icon(if (saved) Icons.Outlined.Check else Icons.Outlined.Save, null, tint = c, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text(if (saved) "Resultado Salvo ✓" else "Salvar Resultado", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c)
            }
            Row(Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, W.border, RoundedCornerShape(12.dp)).clickable(onClick = onRestart)
                .padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.RestartAlt, null, tint = Color(0xFF64748B), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text("Fazer Outro Simulado", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
            }
        }
    }
}

@Composable
private fun StatBox(value: String, label: String, color: Color, mono: Boolean) {
    Column(Modifier.widthIn(min = 170.dp).clip(RoundedCornerShape(24.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(24.dp)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = if (mono) 30.sp else 36.sp, fontWeight = FontWeight.Black, fontFamily = if (mono) ApexMono else null, color = color)
        Text(label, fontSize = 12.sp, fontFamily = ApexMono, color = W.faint, letterSpacing = 0.6.sp, modifier = Modifier.padding(top = if (mono) 10.dp else 4.dp))
    }
}

@Composable
private fun ConfirmDialog(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, iconBg: Color, title: String, text: String,
                          cancel: String, confirm: String, confirmColor: Color, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(W.card).border(1.dp, W.border, RoundedCornerShape(24.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(Modifier.clip(RoundedCornerShape(16.dp)).background(iconBg).padding(14.dp)) { Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp)) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = if (ApexColors.isDarkNow) Color.White else Color(0xFF0F172A))
                Text(text, fontSize = 12.sp, color = W.muted, textAlign = TextAlign.Center, lineHeight = 19.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(cancel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).border(1.dp, W.border, RoundedCornerShape(12.dp)).clickable(onClick = onDismiss).padding(vertical = 10.dp))
                Text(confirm, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(confirmColor).clickable(onClick = onConfirm).padding(vertical = 10.dp))
            }
        }
    }
}

private suspend fun fetchQuestions(subject: String, count: Int): List<SimQ> {
    val r = Backend.apiGet("/api/enem-questions?subject=${java.net.URLEncoder.encode(subject, "UTF-8")}&count=$count", authed = false)
    r.str("error")?.let { if (r.arr("questions").isEmpty()) throw Exception(it) }
    return r.arr("questions").map { q ->
        SimQ(
            id = q.str("id") ?: "", statement = q.str("statement") ?: "", image = q.str("image"),
            options = q.arr("options").map { o -> Triple(o.str("letter") ?: "?", o.str("text") ?: "", o.str("image")) },
            correct = q.str("correctAnswer") ?: "", area = q.str("area"),
        )
    }
}

/** POST /api/simulado-explanation (igual ao gabarito do site). */
private suspend fun fetchExplanations(qs: List<SimQ>): Map<String, String> {
    val body = buildJsonObject {
        put("questions", JsonArray(qs.map { q ->
            buildJsonObject {
                put("id", q.id); put("statement", q.statement); put("correctAnswer", q.correct)
                put("options", JsonArray(q.options.map { (l, t, _) -> buildJsonObject { put("letter", l); put("text", t) } }))
            }
        }))
    }
    val r = Backend.resolveAiTask(Backend.apiPost("/api/simulado-explanation", body))
    val obj = if (r is JsonPrimitive) Backend.json.parseToJsonElement(r.content) else r
    val ex = (obj as? JsonObject)?.get("explanations") as? JsonObject ?: return emptyMap()
    return ex.mapValues { (it.value as? JsonPrimitive)?.content ?: "" }
}

/** Igual App.tsx handleSaveSimulado: simulado_history + activity_logs. */
private suspend fun saveSimulado(scorePercent: Int, subject: String) {
    val uid = Backend.userId() ?: return
    val date = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR")).format(java.util.Date())
    Backend.sbInsert("simulado_history", buildJsonObject {
        put("user_id", uid); put("scorePercent", scorePercent); put("date", date); put("subject", subject)
    })
    runCatching { Backend.sbInsert("activity_logs", buildJsonObject {
        put("id", "act-${System.currentTimeMillis()}"); put("user_id", uid); put("type", "simulado")
        put("title", "Simulado Finalizado"); put("description", "Matéria: $subject. Acerto: $scorePercent%.")
        put("timeAgo", "Agora mesmo"); put("date", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date()))
    }, upsertOn = "id") }
}

private const val BLOCK_THRESHOLD = 3

/**
 * Detecta saída da prova: app em segundo plano (Home, trocar de app, bloquear tela) e perda de foco
 * (abrir a barra de notificações, janela flutuante, tela dividida). Durante a prova também bloqueia
 * print e gravação de tela, o equivalente do app ao bloqueio de copiar do site.
 */
@Composable
private fun AntiCheat(enabled: Boolean, onLeave: () -> Unit, onReturn: (Int) -> Unit, onFocusLost: () -> Unit) {
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    val view = androidx.compose.ui.platform.LocalView.current
    val leave by rememberUpdatedState(onLeave); val back by rememberUpdatedState(onReturn); val lost by rememberUpdatedState(onFocusLost)
    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose { }
        val window = (view.context as? android.app.Activity)?.window
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        var hiddenAt = 0L
        var focusLostAt = 0L
        var pendingFocus: Runnable? = null
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    pendingFocus?.let { view.removeCallbacks(it) }; pendingFocus = null
                    hiddenAt = System.currentTimeMillis(); leave()
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> if (hiddenAt > 0) {
                    back(((System.currentTimeMillis() - hiddenAt) / 1000).toInt()); hiddenAt = 0
                }
                else -> {}
            }
        }
        // Perda de foco sem sair do app conta como 1 alerta; se o app for para segundo plano logo depois, conta só a saída
        val focus = android.view.ViewTreeObserver.OnWindowFocusChangeListener { has ->
            if (!has && hiddenAt == 0L) {
                focusLostAt = System.currentTimeMillis()
                pendingFocus = Runnable { pendingFocus = null; if (hiddenAt == 0L) lost() }.also { view.postDelayed(it, 1200) }
            } else if (has) { pendingFocus?.let { view.removeCallbacks(it) }; pendingFocus = null
                if (focusLostAt > 0 && System.currentTimeMillis() - focusLostAt < 1200) { focusLostAt = 0 }
            }
        }
        owner.lifecycle.addObserver(obs)
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
            pendingFocus?.let { view.removeCallbacks(it) }
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

@Composable
private fun CheatBanner(reason: String?, count: Int) {
    val d = ApexColors.isDarkNow
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (d) Color(0x4D451A03) else Color(0xFFFFFBEB))
        .border(1.dp, if (d) Color(0x6692400E) else Color(0xFFFDE68A), RoundedCornerShape(12.dp)).padding(12.dp)) {
        Icon(Icons.Outlined.Report, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Comportamento suspeito detectado!", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (d) Color(0xFFFCD34D) else Color(0xFFB45309))
            Text((reason ?: "Atividade fora da prova detectada") + if (count > 1) " ($count/$BLOCK_THRESHOLD alertas)" else "",
                fontSize = 10.sp, color = if (d) Color(0x99FBBF24) else Color(0xB3D97706))
            if (count >= BLOCK_THRESHOLD - 1) Text("Próxima violação encerrará o simulado automaticamente.", fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = if (d) Color(0xFFFCD34D) else Color(0xFFB45309))
            Text("Acha que isso é um erro? Fale com suporte@apexenem.com.br", fontSize = 10.sp, color = if (d) Color(0x66FBBF24) else Color(0x80F59E0B))
        }
    }
}

@Composable
private fun BlockedDialog(count: Int, reasons: List<String>, onDismiss: () -> Unit) {
    val d = ApexColors.isDarkNow
    Dialog(onDismissRequest = {}, properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (d) Color(0xFF1E293B) else Color.White)
            .border(1.dp, if (d) Color(0x667F1D1D) else Color(0xFFFECACA), RoundedCornerShape(24.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (d) Color(0x66450A0A) else Color(0xFFFEF2F2)).padding(14.dp)) {
                    Icon(Icons.Outlined.GppBad, null, tint = Color(0xFFEF4444), modifier = Modifier.size(28.dp))
                }
                Text("Simulado Bloqueado", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = if (d) Color(0xFFF87171) else Color(0xFFB91C1C))
                Text(buildAnnotatedString { append("O sistema anti-roubo detectou "); pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append("$count violações"); pop(); append(" de integridade durante a prova.") },
                    fontSize = 12.sp, color = W.muted, textAlign = TextAlign.Center)
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (d) Color(0x33450A0A) else Color(0xFFFEF2F2))
                .border(1.dp, if (d) Color(0x4D7F1D1D) else Color(0xFFFECACA), RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("MOTIVOS DA DETECÇÃO:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (d) Color(0xFFFCA5A5) else Color(0xFFB91C1C))
                reasons.forEach { r ->
                    Row { Box(Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(Color(0xFFF87171))); Spacer(Modifier.width(8.dp))
                        Text(r, fontSize = 12.sp, color = if (d) Color(0xFFF87171) else Color(0xFFDC2626)) }
                }
            }
            Text("Para garantir a integridade do simulado, esta sessão foi encerrada automaticamente.\nTente novamente e mantenha o app aberto durante toda a prova.",
                fontSize = 11.sp, color = W.faint, textAlign = TextAlign.Center, lineHeight = 16.sp, modifier = Modifier.fillMaxWidth())
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFDC2626)).clickable(onClick = onDismiss).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                Text("Entendido", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}
