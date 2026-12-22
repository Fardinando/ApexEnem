package com.apexenem.android.ui.screens

import android.net.Uri
import com.apexenem.android.ui.theme.ApexMono
import com.apexenem.android.ui.components.*
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView
import com.apexenem.android.BuildConfig
import com.apexenem.android.data.Backend
import com.apexenem.android.data.arr
import com.apexenem.android.data.int
import com.apexenem.android.data.str
import com.apexenem.android.ui.components.ShimmerBox
import com.apexenem.android.ui.components.findActivity
import com.apexenem.android.ui.theme.ApexColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private val AREAS = listOf("Matemática", "Linguagens", "Humanas", "Natureza", "Redação")

data class VideoLesson(val id: String, val title: String, val area: String, val topic: String?, val durationS: Int, val hasCaptions: Boolean = false)
data class Lesson(
    val title: String, val subtitle: String, val intro: String,
    val content: List<Pair<String, String>>, val tips: List<String>, val mistakes: List<String>, val review: List<String>,
    val examples: List<Triple<String, String, String>> = emptyList(), val nextSteps: List<String> = emptyList(),
)

/** Clone de AulasView.tsx + VideoaulasView.tsx (layout mobile do site). */
@Composable
fun AulasScreen(userName: String = "", userId: String = "") {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf<VideoLesson?>(null) }

    playing?.let { v ->
        BackHandler { playing = null }
        VideoPlayerScreen(v, userName, userId) { playing = null }
        return
    }

    WebPage {
        Column {
            Row(Modifier.clip(RoundedCornerShape(50)).background(if (ApexColors.isDarkNow) Color(0x4D172554) else Color(0xFFEFF6FF))
                .border(1.dp, if (ApexColors.isDarkNow) Color(0x661E3A8A) else Color(0xFFBFDBFE), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.PlayCircle, null, tint = W.link, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                Text("Aulas", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (ApexColors.isDarkNow) Color(0xFF60A5FA) else Color(0xFF1D4ED8))
            }
            Spacer(Modifier.height(12.dp))
            Text("Olá, ${userName.split(" ").firstOrNull()?.ifBlank { null } ?: "Estudante"}", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = W.title, letterSpacing = (-0.5).sp)
            Spacer(Modifier.height(8.dp))
            Text("Duas trilhas de aprendizado: aulas em texto geradas por IA sob demanda, e videoaulas gravadas pelos professores do ApexEnem.",
                fontSize = 14.sp, color = W.muted, lineHeight = 22.sp)
        }
        Box(Modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, W.border, RoundedCornerShape(16.dp))) {
            WebSegmented(listOf("IA (texto)", "Professores (vídeo)"), tab, { tab = it }, icons = listOf(Icons.Outlined.AutoAwesome, Icons.Outlined.Movie))
        }
        if (tab == 0) AulasIA() else VideoaulasList { playing = it }
    }
}

@Composable
private fun AulasIA() {
    var area by rememberSaveable { mutableStateOf(AREAS[0]) }
    var lesson by remember { mutableStateOf<Lesson?>(null) }
    var lessonArea by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        WebCard(padding = 20.dp, radius = 16.dp, gap = 12.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = W.blue, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                Text("Gerar uma aula agora", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp))
                        .clickable(enabled = !loading) { open = true }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(area, fontSize = 14.sp, color = W.title, modifier = Modifier.weight(1f))
                        Icon(Icons.Outlined.KeyboardArrowDown, null, tint = W.faint, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(open, { open = false }) { AREAS.forEach { a -> DropdownMenuItem({ Text(a) }, { area = a; open = false }) } }
                }
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (loading) Color(0x992563EB) else W.blue).clickable(enabled = !loading) {
                    err = null; loading = true
                    scope.launch {
                        try { lesson = fetchLesson(area); lessonArea = area } catch (e: Exception) { err = e.message }
                        loading = false
                        com.apexenem.android.data.Wallet.refresh()
                    }
                }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    else Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (loading) "Gerando..." else "Gerar aula (7 moedas)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            Text(buildAnnotatedString {
                append("Aula gerada por IA em formato texto. Para videoaulas gravadas com professores, use a aba ")
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append("Professores"); pop(); append(".")
            }, fontSize = 11.sp, color = W.muted, lineHeight = 17.sp)
        }
        err?.let {
            Text(it, fontSize = 14.sp, color = if (ApexColors.isDarkNow) Color(0xFFF87171) else Color(0xFFB91C1C),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) Color(0x33450A0A) else Color(0xFFFEF2F2))
                    .border(1.dp, if (ApexColors.isDarkNow) Color(0x667F1D1D) else Color(0xFFFECACA), RoundedCornerShape(12.dp)).padding(16.dp))
        }
        if (loading) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { repeat(4) { ShimmerBox(Modifier.fillMaxWidth().height(64.dp)) } }
        if (!loading) lesson?.let { LessonView(it, lessonArea) }
    }
}

@Composable
private fun LessonView(l: Lesson, area: String) {
    val d = ApexColors.isDarkNow
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(W.card).border(1.dp, W.border, RoundedCornerShape(24.dp))) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF4F46E5), Color(0xFF7E22CE)))).padding(24.dp)) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MenuBook, null, tint = Color.White, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(8.dp))
                Text("AULA DE ${area.uppercase()}", fontSize = 10.sp, fontFamily = ApexMono, color = Color.White, letterSpacing = 0.6.sp)
            }
            Spacer(Modifier.height(12.dp))
            Text(l.title, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 28.sp, letterSpacing = (-0.5).sp)
            if (l.subtitle.isNotBlank()) Text(l.subtitle, fontSize = 14.sp, color = Color(0xD9FFFFFF), lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(32.dp)) {
            if (l.intro.isNotBlank()) Column {
                MonoLabel("Introdução"); Spacer(Modifier.height(8.dp))
                Text(l.intro, fontSize = 14.sp, lineHeight = 23.sp, color = if (d) Color(0xFFCBD5E1) else Color(0xFF334155))
            }
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                MonoLabel("Conteúdo")
                l.content.forEachIndexed { i, (h, b) ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(if (d) Color(0x66172554) else Color(0xFFEFF6FF)), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Black, color = W.link)
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(h, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = W.title, lineHeight = 21.sp)
                        }
                        Text(b, fontSize = 14.sp, lineHeight = 23.sp, color = W.body, modifier = Modifier.padding(start = 40.dp))
                    }
                }
            }
            if (l.examples.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.TrackChanges, null, tint = if (d) Color(0xFF34D399) else Color(0xFF059669), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                    Text("EXERCÍCIOS RESOLVIDOS", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = W.muted, letterSpacing = 0.6.sp)
                }
                l.examples.forEachIndexed { i, (st, sol, ans) -> ExampleCard(i, st, sol, ans) }
            }
            ColoredList(l.mistakes, "Erros clássicos a evitar", Icons.Outlined.ErrorOutline, "•",
                if (d) Color(0x33450A0A) else Color(0x99FEF2F2), if (d) Color(0x667F1D1D) else Color(0xFFFECACA),
                if (d) Color(0xFFF87171) else Color(0xFFB91C1C), if (d) Color(0xFFFECACA) else Color(0xFF7F1D1D), Color(0xFFEF4444))
            ColoredList(l.review, "Revisão em bullets (bom pra véspera)", Icons.Outlined.Bolt, "▸",
                if (d) Color(0x331E1B4B) else Color(0x99EEF2FF), if (d) Color(0x66312E81) else Color(0xFFC7D2FE),
                if (d) Color(0xFF818CF8) else Color(0xFF4338CA), if (d) Color(0xFFC7D2FE) else Color(0xFF312E81), Color(0xFF6366F1))
            ColoredList(l.tips, "Dicas estratégicas pro dia da prova", Icons.Outlined.Lightbulb, "🎯",
                if (d) Color(0x33451A03) else Color(0xFFFFFBEB), if (d) Color(0x6678350F) else Color(0xFFFDE68A),
                if (d) Color(0xFFFBBF24) else Color(0xFFB45309), if (d) Color(0xFFFDE68A) else Color(0xFF78350F), Color(0xFFF59E0B))
            ColoredList(l.nextSteps, "O que estudar em seguida", Icons.AutoMirrored.Outlined.ArrowForward, "→",
                W.field, W.border, if (d) Color(0xFF94A3B8) else Color(0xFF475569), if (d) Color(0xFFE2E8F0) else Color(0xFF334155), Color(0xFF94A3B8))
            Text("Conteúdo gerado por IA — pode conter imprecisões.", fontSize = 10.sp, color = W.faint)
        }
    }
}

@Composable
private fun MonoLabel(t: String) = Text(t.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, letterSpacing = 0.6.sp)

@Composable
private fun ExampleCard(i: Int, statement: String, solution: String, answer: String) {
    val d = ApexColors.isDarkNow
    var open by remember { mutableStateOf(false) }
    val green = if (d) Color(0xFF34D399) else Color(0xFF047857)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (d) Color(0x33022C22) else Color(0x99ECFDF5))
        .border(1.dp, if (d) Color(0x66064E3B) else Color(0xFFA7F3D0), RoundedCornerShape(16.dp))) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp)) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF059669)), contentAlignment = Alignment.Center) {
                Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("QUESTÃO", fontSize = 10.sp, fontFamily = ApexMono, color = green, letterSpacing = 0.6.sp)
                Spacer(Modifier.height(4.dp))
                Text(statement, fontSize = 14.sp, lineHeight = 23.sp, color = if (d) Color(0xFFE2E8F0) else Color(0xFF334155))
            }
            Text("+", fontSize = 20.sp, color = Color(0xFF059669), modifier = Modifier.rotate(if (open) 45f else 0f))
        }
        if (open) Column(Modifier.padding(start = 56.dp, end = 16.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("RESOLUÇÃO PASSO A PASSO", fontSize = 10.sp, fontFamily = ApexMono, color = green, letterSpacing = 0.6.sp)
            Text(solution, fontSize = 14.sp, lineHeight = 23.sp, color = W.body)
            if (answer.isNotBlank()) Text("Resposta: $answer", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF059669)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun ColoredList(items: List<String>, title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, bullet: String,
                        bg: Color, border: Color, titleColor: Color, textColor: Color, bulletColor: Color) {
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg).border(1.dp, border, RoundedCornerShape(16.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = titleColor, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
            Text(title.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = titleColor, letterSpacing = 0.6.sp)
        }
        Spacer(Modifier.height(4.dp))
        items.forEach { Row { Text(bullet, fontSize = 14.sp, color = bulletColor); Spacer(Modifier.width(8.dp)); Text(it, fontSize = 14.sp, lineHeight = 22.sp, color = textColor) } }
    }
}

private suspend fun fetchLesson(area: String): Lesson {
    val body = buildJsonObject {
        put("area", area); put("level", 6); put("topicIndex", (0 until 500).random())
        put("weakTopics", JsonArray(emptyList())); put("wrongAnswers", JsonArray(emptyList()))
    }
    var r = Backend.resolveAiTask(Backend.apiPost("/api/lesson", body), maxAttempts = 72)
    com.apexenem.android.data.Gamification.recordActivity()
    if (r is JsonPrimitive || r.str("title") == null) {
        val raw = (r as? JsonPrimitive)?.content ?: r.toString()
        val m = Regex("\\{[\\s\\S]*\\}").find(raw.replace("```json", "").replace("```", ""))?.value
        r = m?.let { runCatching { Backend.json.parseToJsonElement(it) }.getOrNull() } ?: throw Exception("A IA não conseguiu gerar a aula. Tente de novo.")
    }
    fun list(k: String) = r.arr(k).mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    val content = r.arr("content").mapIndexed { i, c ->
        if (c is JsonPrimitive) "Parte ${i + 1}" to c.content
        else (c.str("heading") ?: "Parte ${i + 1}") to (c.str("body") ?: "")
    }
    if (content.isEmpty()) throw Exception("A IA não conseguiu gerar a aula. Tente de novo.")
    val examples = r.arr("examples").map { Triple(it.str("statement") ?: "", it.str("solution") ?: "", it.str("answer") ?: "") }.filter { it.first.isNotBlank() }
    return Lesson(r.str("title") ?: area, r.str("subtitle") ?: "", r.str("intro") ?: "", content, list("tips"), list("commonMistakes"), list("quickReview"),
        examples, list("nextSteps"))
}

// ------------------------------------------------------------------ Videoaulas (/api/videos + HLS)

@Composable
private fun VideoaulasList(onPlay: (VideoLesson) -> Unit) {
    var videos by remember { mutableStateOf<List<VideoLesson>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            videos = Backend.apiGet("/api/videos").arr("videos").map {
                val o = it as? JsonObject
                VideoLesson(it.str("id") ?: "", it.str("title") ?: "", it.str("area") ?: "", it.str("topic"), it.int("duration_s") ?: 0,
                    o?.get("has_captions")?.jsonPrimitive?.let { p -> p.booleanOrNull ?: (p.contentOrNull == "true") } ?: false)
            }
        } catch (e: Exception) { err = "Não foi possível carregar as videoaulas." }
    }
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column {
            Text("Videoaulas dos professores", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (ApexColors.isDarkNow) Color.White else Color(0xFF0F172A))
            Text("Aulas gravadas por professores, com legendas em português", fontSize = 14.sp, color = W.body, modifier = Modifier.padding(top = 4.dp))
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color.White)
            .border(1.dp, if (ApexColors.isDarkNow) Color(0xFF334155) else Color(0xFFCBD5E1), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null, tint = W.faint, modifier = Modifier.size(16.dp))
            Box(Modifier.weight(1f)) { WebInputBare(query, { query = it }, "Buscar por assunto (ex.: função, porcentagem)") }
        }
        err?.let { Text(it, fontSize = 14.sp, color = if (ApexColors.isDarkNow) Color(0xFFF87171) else Color(0xFFDC2626)) }
        when {
            videos == null && err == null -> repeat(4) { ShimmerBox(Modifier.fillMaxWidth().height(76.dp)) }
            videos?.isEmpty() == true -> Text("As videoaulas estão sendo preparadas e aparecem aqui em breve.", fontSize = 14.sp, color = W.body)
            videos != null -> {
                val q = query.trim().lowercase()
                videos!!.filter { q.isEmpty() || "${it.title} ${it.topic ?: ""}".lowercase().contains(q) }.groupBy { it.area }.forEach { (area, list) ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(area, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = W.title)
                        list.forEach { v -> VideoCard(v) { onPlay(v) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebInputBare(value: String, onChange: (String) -> Unit, placeholder: String) {
    androidx.compose.foundation.text.BasicTextField(value, onChange, singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = W.title, fontFamily = com.apexenem.android.ui.theme.Inter),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(W.blue), modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 9.dp, bottom = 9.dp),
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(placeholder, fontSize = 14.sp, color = W.faint, maxLines = 1); inner() } })
}

@Composable
private fun VideoCard(v: VideoLesson, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) Color(0xFF0F172A) else Color.White)
        .border(1.dp, W.border, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(16.dp)) {
        Icon(Icons.Outlined.PlayCircle, null, tint = W.link, modifier = Modifier.padding(top = 2.dp).size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(v.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (ApexColors.isDarkNow) Color.White else Color(0xFF0F172A), lineHeight = 21.sp)
            Text("%d:%02d".format(v.durationS / 60, v.durationS % 60) + if (v.hasCaptions) " · com legendas" else "", fontSize = 12.sp, color = W.body, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerScreen(v: VideoLesson, userName: String, userId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val activity = remember { ctx.findActivity() }
    var token by remember { mutableStateOf<String?>(null) }
    var captionFile by remember { mutableStateOf<java.io.File?>(null) }
    var ready by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var fullscreen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        token = Backend.accessToken()
        // Legenda: baixada com login e entregue ao player como arquivo local (igual ao web).
        if (v.hasCaptions) runCatching {
            val vtt = Backend.apiGetText("/api/videos/${v.id}/captions.vtt")
            java.io.File(ctx.cacheDir, "cap-${v.id}.vtt").apply { writeText(vtt) }
        }.onSuccess { captionFile = it }
        ready = true
    }

    val apiHost = remember { Uri.parse(com.apexenem.android.data.Backend.apiBase).host }
    val player = remember(token, ready) {
        val t = token
        if (!ready || t == null) null else {
            // Bearer so para a nossa API (playlist e chave AES). Os pedacos do R2 vao com link assinado, sem header.
            val base = androidx.media3.datasource.DefaultDataSource.Factory(ctx, DefaultHttpDataSource.Factory())
            val factory = ResolvingDataSource.Factory(base) { spec ->
                if (spec.uri.host == apiHost) spec.withAdditionalHeaders(mapOf("Authorization" to "Bearer $t")) else spec
            }
            val item = MediaItem.Builder()
                .setUri("${com.apexenem.android.data.Backend.apiBase}/api/videos/${v.id}/playlist.m3u8")
                .setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                .setSubtitleConfigurations(listOfNotNull(captionFile?.let {
                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(it))
                        .setMimeType(androidx.media3.common.MimeTypes.TEXT_VTT).setLanguage("pt")
                        .setLabel("Português").setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT).build()
                }))
                .build()
            ExoPlayer.Builder(ctx).setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(factory)).build().apply {
                setMediaItem(item)
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                        error = "Não foi possível carregar esta videoaula. Tente de novo em instantes."
                    }
                })
                prepare(); playWhenReady = true
            }
        }
    }
    val scope = rememberCoroutineScope()
    DisposableEffect(player) {
        onDispose {
            player?.let { p ->
                val min = (p.currentPosition / 60000).toInt()
                if (min > 0) scope.launch { SalasTracking.track("video_minutes", min) }
                p.release()
            }
        }
    }

    // Tela cheia: paisagem + esconde barras do sistema
    DisposableEffect(fullscreen) {
        val act = activity
        com.apexenem.android.ui.nav.Immersive.on = fullscreen
        if (act != null) {
            val ctl = androidx.core.view.WindowCompat.getInsetsController(act.window, act.window.decorView)
            if (fullscreen) {
                act.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                ctl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                ctl.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                act.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                ctl.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            com.apexenem.android.ui.nav.Immersive.on = false
            if (fullscreen && act != null) {
                act.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                androidx.core.view.WindowCompat.getInsetsController(act.window, act.window.decorView).show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }

    val playerBox: @Composable (Modifier) -> Unit = { mod ->
        Box(mod.background(Color.Black)) {
            if (player != null) AndroidView(
                factory = { PlayerView(it).apply {
                    this.player = player
                    setShowSubtitleButton(true)
                    setFullscreenButtonClickListener { fs -> fullscreen = fs }
                } },
                update = { it.setFullscreenButtonState(fullscreen) },
                modifier = Modifier.fillMaxSize(),
            ) else CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
            Watermark("$userName · ID $userId")
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        // Mesmo lugar na composicao nos dois modos: o PlayerView nao e recriado ao entrar/sair da tela cheia
        if (!fullscreen) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.statusBarsPadding()) {
            IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Voltar", tint = Color.White) }
            Text(v.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
        }
        playerBox(if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        if (v.hasCaptions && !fullscreen) Text("Legendas em português disponíveis (botão CC).", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(16.dp, 8.dp))
        error?.let { Text(it, color = Color(0xFFFCA5A5), fontSize = 12.sp, modifier = Modifier.padding(16.dp)) }
    }
}

/** Marca d'agua diagonal com nome + ID cobrindo o video inteiro (igual VideoaulasView.tsx). */
@Composable
private fun Watermark(text: String) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp))) {
        Column(
            Modifier.requiredSize(900.dp).align(Alignment.Center).rotate(-30f),
            verticalArrangement = Arrangement.spacedBy(36.dp),
        ) {
            repeat(18) { l ->
                Text(
                    List(8) { text }.joinToString("      "),
                    color = Color.White.copy(alpha = 0.17f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.offset(x = if (l % 2 == 1) (-60).dp else 0.dp),
                )
            }
        }
    }
}
