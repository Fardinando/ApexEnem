package com.apexenem.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.data.Backend
import com.apexenem.android.data.arr
import com.apexenem.android.data.int
import com.apexenem.android.data.str
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ApexMono
import com.apexenem.android.ui.theme.Inter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

data class Comp(val n: Int, val nome: String, val nota: Int, val feedback: String, val desc: String = "")
data class Correction(
    val title: String, val score: Int, val feedback: String, val comps: List<Comp>, val date: String,
    val strengths: List<String> = emptyList(), val weaknesses: List<String> = emptyList(), val id: String = "",
)

private val LOADING_STEPS = listOf(
    "Enviando texto para o corretor…", "Analisando norma culta (C1)…", "Verificando compreensão do tema (C2)…",
    "Avaliando argumentação (C3)…", "Checando coesão (C4)…", "Examinando proposta de intervenção (C5)…", "Calculando nota final…",
)

/** Clone de RedacaoView.tsx (layout mobile do site). */
@Composable
fun RedacaoScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf<android.net.Uri?>(null) }
    var loading by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf<List<Correction>>(emptyList()) }
    var activeId by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableIntStateOf(0) }
    var pickHistory by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) photo = it }

    var historyLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { history = loadCorrections() }; historyLoaded = true; if (activeId == null) activeId = history.firstOrNull()?.id }
    LaunchedEffect(loading) { step = 0; while (loading) { delay(2600); step = (step + 1) % LOADING_STEPS.size } }
    val active = history.firstOrNull { it.id == activeId }

    fun send() {
        if (tab == 0 && text.trim().length < 200) { error = "Sua redação está muito curta. Escreva pelo menos 8 linhas (cerca de 200 caracteres)."; return }
        if (tab == 1 && photo == null) { error = "Selecione uma foto legível da sua redação."; return }
        error = null; loading = true
        scope.launch {
            try {
                val img = if (tab == 1) encodeImage(ctx, photo!!) ?: throw Exception("Não foi possível ler a imagem.") else null
                val c = correctEssay(title.trim().ifBlank { "Redação Sem Título" }, if (tab == 0) text else null, img)
                history = listOf(c) + history; activeId = c.id; open = 0
            } catch (e: Exception) { error = e.message ?: "Falha na correção. Tente novamente." }
            loading = false
        }
    }

    WebPage {
        WebHeader("Corretor de Redação por IA", "Envie sua redação digitada ou uma foto legível e receba uma nota de 0 a 1000 com revisão das 5 competências do ENEM.",
            trailing = if (history.isEmpty()) null else { {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Histórico:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = W.faint)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        Text(active?.let { "${it.title} (${it.score} pts)" } ?: "", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = W.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.card).border(1.dp, W.borderStrong, RoundedCornerShape(12.dp))
                                .clickable { pickHistory = true }.padding(horizontal = 12.dp, vertical = 6.dp))
                        DropdownMenu(pickHistory, { pickHistory = false }) {
                            history.forEach { h -> DropdownMenuItem({ Text("${h.title} (${h.score} pts)", fontSize = 12.sp) }, { activeId = h.id; pickHistory = false }) }
                        }
                    }
                }
            } })

        // Nova Submissão
        WebCard {
            WebCardTitle(Icons.Outlined.Description, "Nova Submissão", "IA")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WebLabel("Título do Tema da Redação")
                WebInput(title, { title = it }, "Ex e.g. O Estigma Associado às Doenças Mentais na Sociedade")
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WebLabel("Formato de Envio")
                WebSegmented(listOf("Digitar Redação", "Mandar Foto"), tab, { tab = it }, icons = listOf(Icons.Outlined.TableChart, Icons.Outlined.FileUpload))
            }
            if (tab == 0) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val words = Math.round(text.length / 5.5).toInt()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Conteúdo do Texto", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.title, modifier = Modifier.weight(1f))
                    Text("${text.length} chars · ~$words palavras", fontSize = 11.sp, color = W.faint)
                }
                if (text.isNotEmpty()) {
                    Row {
                        Text("$words palavras", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, modifier = Modifier.weight(1f))
                        Text(if (words >= 250) "✓ Tamanho ideal" else "Meta: ~300 palavras", fontSize = 10.sp, fontFamily = ApexMono,
                            color = if (words >= 250) W.green else W.faint, fontWeight = if (words >= 250) FontWeight.Bold else FontWeight.Normal)
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(ApexColors.Slate100)) {
                        Box(Modifier.fillMaxWidth((words / 300f).coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50))
                            .background(if (words >= 300) W.green else if (words >= 250) Color(0xFF3B82F6) else W.amber))
                    }
                }
                LinedPaper(text) { text = it }
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WebLabel("Fotografia do Manuscrito")
                if (photo == null) Column(
                    Modifier.fillMaxWidth().heightIn(min = 220.dp).clip(RoundedCornerShape(24.dp)).background(W.field)
                        .webDashed(if (ApexColors.isDarkNow) Color(0xFF1E293B) else Color(0xFFCBD5E1)).clickable { picker.launch("image/*") }.padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.clip(CircleShape).background(if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color(0xFFEFF6FF)).padding(12.dp)) {
                        Icon(Icons.Outlined.FileUpload, null, tint = W.blue, modifier = Modifier.size(24.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Toque para escolher uma foto legível", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title, textAlign = TextAlign.Center)
                    Text("Selecione da galeria do celular", fontSize = 12.sp, color = W.faint, modifier = Modifier.padding(top = 4.dp))
                    Text("SUPORTA PNG, JPG, JPEG ATÉ 10MB", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, modifier = Modifier.padding(top = 12.dp))
                } else Box(Modifier.fillMaxWidth().height(192.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, W.border, RoundedCornerShape(12.dp)).background(Color(0xFFF1F5F9))) {
                    coil.compose.AsyncImage(photo, "Preview da manuscrita", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                    Box(Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.Center) {
                        Text("Foto carregada com sucesso!", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(W.blue).padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                    Box(Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).clickable { photo = null }.padding(6.dp)) {
                        Icon(Icons.Outlined.Close, "Remover arquivo", tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                }
            }
            WebPrimaryButton(if (loading) "Solicitando Inteligência Artificial..." else "Corrigir com IA Gratuita", Icons.Outlined.AutoAwesome, enabled = !loading) { send() }
        }

        // Painel de resultado
        when {
            loading -> WebCard(Modifier.heightIn(min = 440.dp), padding = 48.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.fillMaxSize(), color = W.link, trackColor = ApexColors.Slate100, strokeWidth = 4.dp)
                        Text("🎓", fontSize = 12.sp)
                    }
                    Text("A IA está corrigindo sua redação...", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = W.title, textAlign = TextAlign.Center)
                    Text("Isso pode demorar de 8 a 20 segundos. Dez modelos de IA estão analisando seu texto simultaneamente.", fontSize = 12.sp, color = W.faint, textAlign = TextAlign.Center, lineHeight = 19.sp)
                    Text("🚀 Status atual: ${LOADING_STEPS[step]}", fontSize = 10.sp, fontFamily = ApexMono, color = W.link,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp)).padding(14.dp))
                }
            }
            error != null -> WebCard(Modifier.heightIn(min = 440.dp), padding = 32.dp, borderColor = if (ApexColors.isDarkNow) Color(0x667F1D1D) else Color(0xFFFECACA)) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.clip(CircleShape).background(if (ApexColors.isDarkNow) Color(0x66450A0A) else Color(0xFFFEE2E2)).padding(12.dp)) {
                        Icon(Icons.Outlined.ErrorOutline, null, tint = if (ApexColors.isDarkNow) Color(0xFFF87171) else W.red, modifier = Modifier.size(32.dp))
                    }
                    Text("Erro na Correção", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = W.title)
                    Text(error!!, fontSize = 12.sp, color = W.body, textAlign = TextAlign.Center, lineHeight = 19.sp)
                    WebOutlineButton("Fechar") { error = null }
                }
            }
            active == null && !historyLoaded -> WebCard(padding = 24.dp, gap = 14.dp) {
                com.apexenem.android.ui.components.ShimmerBox(Modifier.fillMaxWidth(0.5f).height(22.dp))
                com.apexenem.android.ui.components.ShimmerBox(Modifier.size(112.dp), 56.dp)
                repeat(5) { com.apexenem.android.ui.components.ShimmerBox(Modifier.fillMaxWidth().height(56.dp)) }
            }
            active == null -> WebEmptyState(Icons.Outlined.HelpOutline, "Aguardando Redação",
                "Insira o seu título, digite ou envie uma foto do texto manuscrito no painel esquerdo para que a inteligência artificial faça a análise gramatical.")
            else -> CorrectionView(active, history, open) { open = if (open == it) -1 else it }
        }
        Text("A nota é uma simulação feita por IA e pode diferir da correção oficial do ENEM.", fontSize = 10.sp, color = W.faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** Folha pautada com numeração de linhas (igual ao textarea do site). */
@Composable
private fun LinedPaper(value: String, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, W.border, RoundedCornerShape(12.dp))
        .background(if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color.White)) {
        Column(Modifier.width(32.dp).fillMaxHeight().background(W.field).padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            (1..30).forEach { Text("$it", fontSize = 10.sp, fontFamily = ApexMono, color = Color(0xCC94A3B8), modifier = Modifier.height(20.dp).padding(bottom = 4.dp)) }
        }
        Box(Modifier.offset(x = 32.dp).width(1.dp).fillMaxHeight().background(W.border))
        BasicTextField(
            value, onChange, textStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontFamily = Inter, color = if (ApexColors.isDarkNow) Color(0xFFF1F5F9) else Color(0xFF1E293B)),
            cursorBrush = SolidColor(W.blue), modifier = Modifier.fillMaxSize().padding(start = 44.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            decorationBox = { inner -> Box { if (value.isEmpty()) Text("Mínimo 8 linhas. Escreva seus parágrafos de introdução, desenvolvimento e proposta de intervenção...", fontSize = 14.sp, lineHeight = 20.sp, color = Color(0xFF94A3B8)); inner() } },
        )
    }
}

@Composable
private fun CorrectionView(c: Correction, history: List<Correction>, open: Int, onToggle: (Int) -> Unit) {
    WebCard(padding = 24.dp, gap = 24.dp) {
        // Cabeçalho da nota
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(WebBlueGradient).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("NOTA FINAL DO PROFESSOR", fontSize = 10.sp, fontFamily = ApexMono, color = Color(0xFFDBEAFE), letterSpacing = 0.6.sp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x1AFFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp))
                Text(c.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, textAlign = TextAlign.Center, lineHeight = 22.sp)
                Text("Avaliado em ${c.date}", fontSize = 12.sp, color = Color(0xFFEFF6FF))
            }
            Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0x1AFFFFFF)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
                .padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${c.score}", fontSize = 36.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = (-1.5).sp, lineHeight = 40.sp)
                Text("/ 1000 pts", fontSize = 12.sp, color = Color(0xFFBFDBFE))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WebSectionLabel("Feedback Geral Diagnóstico")
            Text(c.feedback, fontSize = 12.sp, color = W.body, lineHeight = 19.sp,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp)).padding(16.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            WebSectionLabel("Competências do ENEM")
            c.comps.forEachIndexed { i, comp ->
                val isOpen = open == i
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, W.border, RoundedCornerShape(12.dp))
                    .background(if (ApexColors.isDarkNow) Color(0x4D0F172A) else Color(0x80F8FAFC))) {
                    Row(Modifier.fillMaxWidth().clickable { onToggle(i) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("C${comp.n}", fontSize = 10.sp, fontFamily = ApexMono, color = W.link,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (ApexColors.isDarkNow) Color(0x66172554) else Color(0xFFEFF6FF)).padding(6.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(comp.nome, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${comp.nota} / 200", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = W.link)
                        Spacer(Modifier.width(12.dp))
                        Text(if (isOpen) "▲" else "▼", fontSize = 12.sp, color = W.faint)
                    }
                    if (isOpen) Column(Modifier.fillMaxWidth().background(if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color.White)
                        .border(1.dp, W.border).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (comp.desc.isNotBlank()) Text("\" ${comp.desc} \"", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic, color = W.faint)
                        Text(buildAnnotatedString { pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append("Análise do Corretor:"); pop(); append(" ${comp.feedback}") },
                            fontSize = 12.sp, lineHeight = 19.sp, color = if (ApexColors.isDarkNow) Color(0xFFE2E8F0) else Color(0xFF334155),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (ApexColors.isDarkNow) Color(0x801E293B) else Color(0xFFF8FAFC))
                                .border(1.dp, W.border, RoundedCornerShape(8.dp)).padding(12.dp))
                    }
                }
            }
        }
        HorizontalDivider(color = W.border)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WebSectionLabel("Pontos Fortes", W.green, Icons.Outlined.CheckCircle)
            c.strengths.forEach { s -> Row { Text("▶", fontSize = 12.sp, color = W.green); Spacer(Modifier.width(6.dp)); Text(s, fontSize = 12.sp, color = W.muted, lineHeight = 19.sp) } }
        }
        HorizontalDivider(color = W.border)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WebSectionLabel("Plano de Ação (Ajustes)", Color(0xFFD97706), Icons.Outlined.ErrorOutline)
            c.weaknesses.forEach { s -> Row { Text("⚠", fontSize = 12.sp, color = W.amber); Spacer(Modifier.width(6.dp)); Text(s, fontSize = 12.sp, color = W.muted, lineHeight = 19.sp) } }
        }
        if (history.size > 1) {
            HorizontalDivider(color = W.border)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WebSectionLabel("Evolução de Notas", icon = Icons.Outlined.TrendingUp)
                Row(Modifier.fillMaxWidth().height(80.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                    history.take(10).reversed().forEach { e ->
                        val cur = e.id == c.id
                        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                            Text("${e.score}", fontSize = 10.sp, fontFamily = ApexMono, color = if (cur) W.blue else W.faint, fontWeight = if (cur) FontWeight.Bold else FontWeight.Normal)
                            Box(Modifier.fillMaxWidth().fillMaxHeight((e.score / 1000f).coerceIn(0.05f, 1f) * 0.75f).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (cur) W.link else if (e.score >= 800) Color(0xFF4ADE80) else if (e.score >= 600) Color(0xFFFBBF24) else Color(0xFFF87171)))
                        }
                    }
                }
            }
        }
    }
}

private val compNames = listOf("Norma culta", "Compreensão", "Argumentação", "Linguagem", "Intervenção")

private fun JsonElement?.strList(key: String) = this.arr(key).mapNotNull { (it as? JsonPrimitive)?.content }

private fun parseCorrection(r: JsonElement, title: String, date: String, id: String): Correction {
    val comps = r.arr("competencies").mapIndexed { i, c ->
        Comp(c.int("id") ?: (i + 1), c.str("name") ?: compNames.getOrElse(i) { "C${i + 1}" }, c.int("score") ?: 0, c.str("feedback") ?: "", c.str("description") ?: "")
    }
    val score = r.int("score") ?: comps.sumOf { it.nota }
    return Correction(title, score, r.str("generalFeedback") ?: r.str("general_feedback") ?: "", comps, date, r.strList("strengths"), r.strList("weaknesses"), id)
}

private suspend fun loadCorrections(): List<Correction> {
    val uid = Backend.userId() ?: return emptyList()
    return Backend.sbSelect("essay_corrections", "user_id=eq.$uid&select=id,title,score,general_feedback,competencies,strengths,weaknesses,date&order=created_at.desc")
        .map { parseCorrection(it, it.str("title") ?: "Redação", it.str("date") ?: "", it.str("id") ?: "") }
}

private suspend fun encodeImage(ctx: android.content.Context, uri: android.net.Uri): String? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val src = ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) }
            val scale = minOf(1f, 1800f / maxOf(src.width, src.height))
            val bmp = android.graphics.Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true)
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
            "data:image/jpeg;base64," + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        }.getOrNull()
    }

/** Mesmo fluxo do RedacaoView.tsx: POST /api/correct -> polling ai-task -> salva em essay_corrections. */
private suspend fun correctEssay(title: String, text: String?, imageB64: String?): Correction {
    val B = Backend
    val payload = buildJsonObject {
        put("title", JsonPrimitive(title))
        if (text != null) put("text", JsonPrimitive(text))
        if (imageB64 != null) put("imageBase64", JsonPrimitive(imageB64))
    }
    val r = B.resolveAiTask(B.apiPost("/api/correct", payload))
    val date = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR")).format(java.util.Date())
    val id = "cor-${System.currentTimeMillis()}"
    val c = parseCorrection(r, title, date, id)
    val uid = B.userId()
    if (uid != null) runCatching {
        B.sbInsert("essay_corrections", buildJsonObject {
            put("id", JsonPrimitive(id)); put("user_id", JsonPrimitive(uid)); put("title", JsonPrimitive(title))
            put("text", JsonPrimitive(text ?: "Texto manuscrito processado por IA")); put("score", JsonPrimitive(c.score))
            put("general_feedback", JsonPrimitive(c.feedback)); put("competencies", r.arr("competencies"))
            put("strengths", r.arr("strengths")); put("weaknesses", r.arr("weaknesses")); put("date", JsonPrimitive(date))
        }, upsertOn = "id")
    }
    com.apexenem.android.data.Gamification.awardXp(com.apexenem.android.data.Gamification.XP_ESSAY)
    SalasTracking.track("essay", c.score)
    com.apexenem.android.data.Wallet.refresh()
    // Correcao demora: se a pessoa saiu do app, avisa por notificacao
    com.apexenem.android.data.Notify.essayDone(title, c.score)
    return c
}
