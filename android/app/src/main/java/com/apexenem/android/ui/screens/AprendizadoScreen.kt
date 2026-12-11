package com.apexenem.android.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/**
 * Aprendizado (AprendizadoView.tsx): trilha do currículo ENEM (assets/curriculum.json, gerado de
 * src/data/curriculum.ts) -> módulo -> capítulo -> aula por IA (/api/chapter-lesson) com exercícios e quiz.
 * Aba "Praticar": questões comentadas por área (/api/questoes-ai).
 */
@Composable
fun AprendizadoScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val curriculum = remember { loadCurriculum(ctx) }
    val prefs = remember { ctx.getSharedPreferences("apex_learning", Context.MODE_PRIVATE) }
    var done by remember { mutableStateOf(prefs.getStringSet("done", emptySet())!!.toSet()) }
    var tab by remember { mutableIntStateOf(0) }
    var subject by remember { mutableStateOf<JsonElement?>(null) }
    var module by remember { mutableStateOf<JsonElement?>(null) }
    var chapter by remember { mutableStateOf<JsonElement?>(null) }
    var lesson by remember { mutableStateOf<JsonElement?>(null) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun back() { when { lesson != null -> { lesson = null; chapter = null }; module != null -> module = null; subject != null -> subject = null; else -> onBack() } }
    BackHandler { back() }

    fun markDone(id: String) {
        done = done + id; prefs.edit().putStringSet("done", done).apply()
        scope.launch { SalasTracking.track("lesson", 1) }
    }

    Column(Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val title = lesson?.str("chapterTitle") ?: chapter?.str("title") ?: module?.str("title") ?: subject?.str("name") ?: "Aprendizado"
        ScreenHeader(title, if (subject == null) "Trilha completa do ENEM com aulas por IA" else null) { back() }

        if (subject == null) {
            TabRow(selectedTabIndex = tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text("Cursinho", fontWeight = FontWeight.Bold) })
                Tab(tab == 1, { tab = 1 }, text = { Text("Praticar", fontWeight = FontWeight.Bold) })
            }
            if (tab == 1) { PraticarArea(); return@Column }
            curriculum.forEach { s ->
                val chs = s.arr("modules").flatMap { it.arr("chapters") }
                val n = chs.count { it.str("id") in done }
                NavRow(s.str("name") ?: "", "${s.arr("modules").size} módulos · $n/${chs.size} capítulos concluídos", n.toFloat() / chs.size.coerceAtLeast(1)) { subject = s }
            }
            return@Column
        }
        if (module == null) {
            subject!!.arr("modules").forEach { m ->
                val chs = m.arr("chapters"); val n = chs.count { it.str("id") in done }
                NavRow(m.str("title") ?: "", m.str("description") ?: "", n.toFloat() / chs.size.coerceAtLeast(1)) { module = m }
            }
            return@Column
        }
        if (lesson == null) {
            module!!.arr("chapters").forEach { c ->
                val id = c.str("id") ?: ""
                NavRow((if (id in done) "✓ " else "") + (c.str("title") ?: ""), "${c.str("description")} · ${c.int("estimatedMinutes") ?: 20} min", null) {
                    chapter = c; err = null; loading = true
                    scope.launch {
                        try { lesson = fetchChapterLesson(subject.str("name") ?: "", module.str("title") ?: "", c) }
                        catch (e: Exception) { err = e.message; chapter = null }
                        loading = false; Wallet.refresh()
                    }
                }
            }
            if (loading) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("A IA está preparando a aula do capítulo…", fontSize = 12.sp, color = ApexColors.Slate500) }
            ErrorText(err)
            return@Column
        }
        // aula
        var qn = 0
        lesson!!.arr("sections").forEach { sec ->
            val type = sec.str("type")
            when (type) {
                "exercise" -> { qn++; parseMc(buildJsonObject {
                    put("statement", sec.str("content") ?: ""); put("options", sec.arr("options")); put("correctIndex", sec.int("correctIndex") ?: 0); put("explanation", sec.str("explanation") ?: "")
                })?.let { McQuestionCard(qn, it) } }
                "quiz" -> {
                    Text(sec.str("title") ?: "Quiz", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = ApexColors.Slate800)
                    sec.arr("questions").forEach { q -> qn++; parseMc(q)?.let { McQuestionCard(qn, it) } }
                }
                else -> ApexCard {
                    Text(sec.str("title") ?: "", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = if (type == "insight") AmberC else ApexColors.Blue600)
                    Text(sec.str("content") ?: "", fontSize = 13.sp, lineHeight = 20.sp, color = ApexColors.Slate800)
                }
            }
        }
        val cid = chapter?.str("id") ?: ""
        if (cid !in done) PrimaryButton("CONCLUIR CAPÍTULO", color = EmeraldDark) { markDone(cid); lesson = null; chapter = null }
        Text("Aula gerada por IA — pode conter imprecisões.", fontSize = 10.sp, color = ApexColors.Slate400)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NavRow(title: String, sub: String, progress: Float?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ApexColors.Card).clickable { onClick() }.padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ApexColors.Slate800)
                Text(sub, fontSize = 11.sp, color = ApexColors.Slate500, lineHeight = 15.sp)
            }
            Text("›", fontSize = 22.sp, color = ApexColors.Slate400)
        }
        if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = EmeraldDark, trackColor = ApexColors.Slate200)
    }
}

@Composable
private fun PraticarArea() {
    var area by remember { mutableStateOf("Matemática") }
    var qs by remember { mutableStateOf<List<McQuestion>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AreaChips(listOf("Matemática", "Humanas", "Natureza", "Linguagens"), area) { area = it }
    PrimaryButton(if (loading) "GERANDO…" else "PRATICAR $area".uppercase(), loading = loading) {
        loading = true; err = null; qs = emptyList()
        scope.launch {
            try {
                val r = Backend.resolveAiTask(Backend.apiPost("/api/questoes-ai", buildJsonObject { put("area", area); put("count", 5) }))
                val list = if (r is JsonArray) r else r.arr("questions")
                qs = list.mapNotNull(::parseMc)
                if (qs.isEmpty()) err = "A IA não retornou questões. Tente de novo."
            } catch (e: Exception) { err = e.message }
            loading = false; Wallet.refresh()
        }
    }
    ErrorText(err)
    qs.forEachIndexed { i, q -> McQuestionCard(i + 1, q) }
}

private fun loadCurriculum(ctx: Context): JsonArray =
    Backend.json.parseToJsonElement(ctx.assets.open("curriculum.json").bufferedReader().use { it.readText() }).jsonArray

private suspend fun fetchChapterLesson(subject: String, moduleTitle: String, c: JsonElement): JsonElement {
    val body = buildJsonObject {
        put("subject", subject); put("moduleTitle", moduleTitle)
        put("chapterTitle", c.str("title") ?: ""); put("chapterDescription", c.str("description") ?: "")
        put("difficulty", c.int("difficulty") ?: 2); put("weakTopics", JsonArray(emptyList()))
    }
    val r = Backend.resolveAiTask(Backend.apiPost("/api/chapter-lesson", body), maxAttempts = 60)
    val obj = if (r is JsonPrimitive) Backend.json.parseToJsonElement(r.content.replace("```json", "").replace("```", "").trim()) else r
    if (obj.arr("sections").isEmpty()) throw Exception("A IA não conseguiu gerar a aula. Tente novamente.")
    return obj
}
