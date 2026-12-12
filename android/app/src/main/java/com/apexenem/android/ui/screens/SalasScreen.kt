package com.apexenem.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** Salas de estudo com ranking (SalasView.tsx): /api/salas, /join, /:id, /:id/leave. */
@Composable
fun SalasScreen(onBack: () -> Unit) {
    var salas by remember { mutableStateOf<List<JsonElement>?>(null) }
    var detalhe by remember { mutableStateOf<JsonElement?>(null) }
    var nome by remember { mutableStateOf("") }
    var codigo by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    suspend fun refresh() { salas = runCatching { Backend.apiGet("/api/salas").arr("salas").toList() }.getOrElse { err = it.message; emptyList() } }
    suspend fun abrir(id: String) { runCatching { detalhe = Backend.apiGet("/api/salas/$id") }.onFailure { err = it.message } }
    LaunchedEffect(Unit) { refresh() }

    detalhe?.let { d ->
        BackHandler { detalhe = null }
        val sala = (d as JsonObject)["sala"]
        val code = sala.str("code") ?: ""
        Column(Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader(sala.str("name") ?: "Sala", "Código: $code") { detalhe = null }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("código", code))
                }) { Text("Copiar código") }
                OutlinedButton(onClick = {
                    val msg = "🏆 Vem competir comigo no *${sala.str("name")}* no ApexEnem!\n\nUse o código *$code* em https://apexenem.com.br/"
                    ctx.openUrl("https://wa.me/?text=" + java.net.URLEncoder.encode(msg, "UTF-8"))
                }) { Text("WhatsApp") }
            }
            RankingCard("Ranking geral (XP total)", d.arr("ranking"), "xp_sala", "XP")
            val w = d.arr("weekly").let { (d as JsonObject)["weekly"] }
            if (w != null) {
                RankingCard("Semana · Melhor redação", w.arr("essay"), "essay_max", "pts")
                RankingCard("Semana · XP", w.arr("xp"), "xp_week", "XP")
                RankingCard("Semana · Aulas concluídas", w.arr("lessons"), "lessons_week", "aulas")
                RankingCard("Semana · Minutos de vídeo", w.arr("video"), "video_minutes_week", "min")
            }
            OutlinedButton(onClick = { confirmLeave = true }, modifier = Modifier.fillMaxWidth()) { Text("Sair da sala", color = Red) }
        }
        if (confirmLeave) AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Sair desta sala?") }, text = { Text("Seu XP acumulado nela será perdido.") },
            confirmButton = { TextButton(onClick = {
                confirmLeave = false
                scope.launch { runCatching { Backend.apiDelete("/api/salas/${sala.str("id")}/leave") }; detalhe = null; refresh() }
            }) { Text("Sair", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Cancelar") } },
        )
        return
    }

    Column(Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Salas", "Estude com amigos e dispute o ranking semanal", onBack)
        ApexCard {
            Text("Criar sala", fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
            OutlinedTextField(nome, { nome = it.take(60) }, label = { Text("Nome da sala") }, modifier = Modifier.fillMaxWidth())
            PrimaryButton("CRIAR", loading = busy, enabled = nome.trim().length >= 2) {
                busy = true; err = null
                scope.launch {
                    runCatching { Backend.apiPost("/api/salas", buildJsonObject { put("name", nome.trim()); put("max_members", 20) }) }
                        .onSuccess { r -> nome = ""; refresh(); (r as JsonObject)["sala"].str("id")?.let { abrir(it) } }
                        .onFailure { err = it.message }
                    busy = false
                }
            }
        }
        ApexCard {
            Text("Entrar com código", fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
            OutlinedTextField(codigo, { codigo = it.uppercase().take(20) }, label = { Text("Código") }, modifier = Modifier.fillMaxWidth())
            PrimaryButton("ENTRAR", loading = busy, enabled = codigo.trim().length >= 4, color = Indigo) {
                busy = true; err = null
                scope.launch {
                    runCatching { Backend.apiPost("/api/salas/join", buildJsonObject { put("code", codigo.trim()) }) }
                        .onSuccess { r -> codigo = ""; refresh(); (r as JsonObject)["sala"].str("id")?.let { abrir(it) } }
                        .onFailure { err = it.message }
                    busy = false
                }
            }
        }
        ErrorText(err)
        Text("MINHAS SALAS", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400)
        when {
            salas == null -> CircularProgressIndicator()
            salas!!.isEmpty() -> Text("Você ainda não está em nenhuma sala.", fontSize = 12.sp, color = ApexColors.Slate500)
            else -> salas!!.forEach { s ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ApexColors.Card)
                        .clickable { scope.launch { abrir(s.str("id") ?: "") } }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.str("name") ?: "", fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
                        Text("Código ${s.str("code")}", fontSize = 11.sp, color = ApexColors.Slate500, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                    }
                    Text("›", fontSize = 22.sp, color = ApexColors.Slate400)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun RankingCard(title: String, list: JsonArray, field: String, unit: String) {
    ApexCard {
        Text(title, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800, fontSize = 14.sp)
        list.forEachIndexed { i, m ->
            val me = (m as? JsonObject)?.get("is_me")?.jsonPrimitive?.booleanOrNull == true
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (me) ApexColors.Blue600.copy(alpha = 0.1f) else ApexColors.Slate50).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val medal = when (i) { 0 -> Color(0xFFF59E0B); 1 -> Color(0xFF94A3B8); 2 -> Color(0xFFEA580C); else -> ApexColors.Slate200 }
                Box(Modifier.size(26.dp).clip(CircleShape).background(medal), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", fontSize = 11.sp, fontWeight = FontWeight.Black, color = if (i < 3) Color.White else ApexColors.Slate600)
                }
                Text((m.str("name") ?: "Estudante") + if (me) " (você)" else "", modifier = Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = ApexColors.Slate800)
                Text("${m.int(field) ?: 0} $unit", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Blue600)
            }
        }
    }
}

/** Tracking das salas (salasTracking.ts) — silencioso. */
object SalasTracking {
    suspend fun track(kind: String, value: Int) {
        runCatching { Backend.apiPost("/api/salas/track", buildJsonObject { put("kind", kind); put("value", value) }) }
    }
}
