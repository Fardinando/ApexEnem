package com.apexenem.android.ui.screens

import android.net.Uri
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

private val AREAS = listOf("Matemática", "Humanas", "Natureza", "Linguagens")

data class VideoLesson(val id: String, val title: String, val area: String, val topic: String?, val durationS: Int, val hasCaptions: Boolean = false)
data class Lesson(
    val title: String, val subtitle: String, val intro: String,
    val content: List<Pair<String, String>>, val tips: List<String>, val mistakes: List<String>, val review: List<String>,
)

@Composable
fun AulasScreen(userName: String = "", userId: String = "") {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf<VideoLesson?>(null) }

    playing?.let { v ->
        BackHandler { playing = null }
        VideoPlayerScreen(v, userName, userId) { playing = null }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Aulas", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                if (tab == 0) "Geradas pela IA a partir dos seus erros reais."
                else "Videoaulas gravadas por professores da equipe.",
                color = ApexColors.Slate500, fontSize = 12.sp,
            )
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("IA", fontWeight = FontWeight.Bold) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Professores", fontWeight = FontWeight.Bold) })
        }
        if (tab == 0) AulasIA() else VideoaulasList { playing = it }
    }
}

// ------------------------------------------------------------------ Aulas por IA (/api/lesson)

@Composable
private fun AulasIA() {
    var area by rememberSaveable { mutableStateOf(AREAS[0]) }
    var lesson by remember { mutableStateOf<Lesson?>(null) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AREAS.forEach { a ->
                FilterChip(selected = area == a, onClick = { area = a }, label = { Text(a, fontSize = 11.sp) })
            }
        }
        Button(
            onClick = {
                err = null; loading = true
                scope.launch {
                    try { lesson = fetchLesson(area) } catch (e: Exception) { err = e.message }
                    loading = false
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ApexColors.Blue600),
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (loading) "A IA ESTÁ PREPARANDO SUA AULA…" else "GERAR AULA DE ${area.uppercase()}", fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
        err?.let { Text(it, color = Color(0xFFDC2626), fontSize = 12.sp) }
        if (loading) repeat(3) { ShimmerBox(Modifier.fillMaxWidth().height(80.dp)) }
        lesson?.let { LessonView(it) }
    }
}

@Composable
private fun LessonView(l: Lesson) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(l.title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            if (l.subtitle.isNotBlank()) Text(l.subtitle, fontSize = 12.sp, color = ApexColors.Slate500)
            if (l.intro.isNotBlank()) Text(l.intro, fontSize = 13.sp, lineHeight = 19.sp)
            l.content.forEach { (h, b) ->
                Text(h, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ApexColors.Blue600)
                Text(b, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Bullets("Erros comuns", l.mistakes)
            Bullets("Revisão rápida", l.review)
            Bullets("Dicas", l.tips)
            Text("Conteúdo gerado por IA — pode conter imprecisões.", fontSize = 10.sp, color = ApexColors.Slate400)
        }
    }
}

@Composable
private fun Bullets(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ApexColors.Blue600)
    items.forEach { Text("• $it", fontSize = 13.sp, lineHeight = 19.sp) }
}

private suspend fun fetchLesson(area: String): Lesson {
    val body = buildJsonObject {
        put("area", area); put("level", 6); put("topicIndex", (0 until 500).random())
        put("weakTopics", JsonArray(emptyList())); put("wrongAnswers", JsonArray(emptyList()))
    }
    var r = Backend.resolveAiTask(Backend.apiPost("/api/lesson", body), maxAttempts = 72)
    if (r is JsonPrimitive || r.str("title") == null) {
        // resultado pode vir como texto com ```json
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
    return Lesson(r.str("title") ?: area, r.str("subtitle") ?: "", r.str("intro") ?: "", content, list("tips"), list("commonMistakes"), list("quickReview"))
}

// ------------------------------------------------------------------ Videoaulas (/api/videos + HLS)

@Composable
private fun VideoaulasList(onPlay: (VideoLesson) -> Unit) {
    var videos by remember { mutableStateOf<List<VideoLesson>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            videos = Backend.apiGet("/api/videos").arr("videos").map {
                VideoLesson(it.str("id") ?: "", it.str("title") ?: "", it.str("area") ?: "", it.str("topic"), it.int("duration_s") ?: 0, it.str("has_captions") == "true")
            }
        } catch (e: Exception) { err = e.message }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            err != null -> item { Text(err!!, color = Color(0xFFDC2626), fontSize = 12.sp) }
            videos == null -> items(3) { ShimmerBox(Modifier.fillMaxWidth().height(120.dp)) }
            videos!!.isEmpty() -> item { Text("Nenhuma videoaula publicada ainda.", color = ApexColors.Slate500, fontSize = 12.sp) }
            else -> items(videos!!) { v -> VideoCard(v) { onPlay(v) } }
        }
    }
}

@Composable
private fun VideoCard(v: VideoLesson, onClick: () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(72.dp, 54.dp).clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(ApexColors.Blue600, Color(0xFF7C3AED)))),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PlayArrow, null, tint = Color.White) }
            Column(Modifier.weight(1f)) {
                Text(v.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2)
                Text(listOfNotNull(v.area, v.topic).joinToString(" · "), fontSize = 11.sp, color = ApexColors.Slate500)
                Text("%d:%02d".format(v.durationS / 60, v.durationS % 60), fontSize = 10.sp, color = ApexColors.Slate400)
            }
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

    val apiHost = remember { Uri.parse(BuildConfig.API_URL).host }
    val player = remember(token, ready) {
        val t = token
        if (!ready || t == null) null else {
            // Bearer so para a nossa API (playlist e chave AES). Os pedacos do R2 vao com link assinado, sem header.
            val base = androidx.media3.datasource.DefaultDataSource.Factory(ctx, DefaultHttpDataSource.Factory())
            val factory = ResolvingDataSource.Factory(base) { spec ->
                if (spec.uri.host == apiHost) spec.withAdditionalHeaders(mapOf("Authorization" to "Bearer $t")) else spec
            }
            val item = MediaItem.Builder()
                .setUri("${BuildConfig.API_URL.trimEnd('/')}/api/videos/${v.id}/playlist.m3u8")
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

    if (fullscreen) { playerBox(Modifier.fillMaxSize()); return }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.statusBarsPadding()) {
            IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Voltar", tint = Color.White) }
            Text(v.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
        }
        playerBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        if (v.hasCaptions) Text("Legendas em português disponíveis (botão CC).", color = Color(0xFF94A3B8), fontSize = 11.sp, modifier = Modifier.padding(16.dp, 8.dp))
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
