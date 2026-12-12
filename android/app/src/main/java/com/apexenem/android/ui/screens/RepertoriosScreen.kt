@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.apexenem.android.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private val SUGESTOES = listOf(
    "Desafios para a valorização da saúde mental no Brasil",
    "Caminhos para combater a desinformação nas redes sociais",
    "Desafios da educação a distância no Brasil",
    "Impactos da inteligência artificial no mercado de trabalho",
    "O combate ao trabalho infantil no Brasil",
)

/** Clone de RepertoireSearch (embedded) do site: POST /api/repertoires + polling /api/repertoires/status. */
@Composable
fun RepertoriosScreen(onBack: () -> Unit) {
    var tema by rememberSaveable { mutableStateOf("") }
    var used by remember { mutableStateOf("") }
    var cats by remember { mutableStateOf<JsonArray?>(null) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val dk = ApexColors.isDarkNow

    fun buscar(q: String) {
        if (q.trim().length < 4) { err = "Digite um tema com pelo menos 4 caracteres."; return }
        err = null; loading = true; cats = null
        scope.launch {
            try { cats = searchRepertoires(q.trim()); used = q.trim() } catch (e: Exception) { err = e.message }
            loading = false; Wallet.refresh()
        }
    }

    WebPage {
        WebBackHeader("Repertórios", "Filmes, livros, séries, dados, leis e conceitos filosóficos para enriquecer seu argumento — com sinopse e onde assistir ou encontrar.", onBack)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.card).border(1.dp, if (dk) Color(0xFF334155) else Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, null, tint = W.faint, modifier = Modifier.size(16.dp))
                androidx.compose.foundation.text.BasicTextField(tema, { tema = it }, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = W.title, fontFamily = com.apexenem.android.ui.theme.Inter),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(W.blue), modifier = Modifier.weight(1f).padding(start = 10.dp, top = 14.dp, bottom = 14.dp),
                    decorationBox = { inner -> Box { if (tema.isEmpty()) Text("Ex.: Desafios da saúde mental no Brasil", fontSize = 14.sp, color = W.faint, maxLines = 1); inner() } })
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (loading) Color(0x992563EB) else W.blue).clickable(enabled = !loading) { buscar(tema) }
                .padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                else Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (loading) "Buscando..." else "Buscar repertórios", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SUGESTOES.forEach { s ->
                    Text(s, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = W.muted,
                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, if (dk) Color(0xFF334155) else Color(0xFFE2E8F0), RoundedCornerShape(50))
                            .clickable { tema = s; buscar(s) }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
        err?.let {
            Text(it, fontSize = 14.sp, color = if (dk) Color(0xFFF87171) else Color(0xFFDC2626), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (dk) Color(0x33450A0A) else Color(0xFFFEF2F2)).border(1.dp, if (dk) Color(0x667F1D1D) else Color(0xFFFECACA), RoundedCornerShape(12.dp)).padding(16.dp))
        }
        if (loading) repeat(3) { ShimmerBox(Modifier.fillMaxWidth().height(192.dp)) }
        cats?.let { list ->
            Text(androidx.compose.ui.text.buildAnnotatedString {
                append("Repertórios sugeridos para: ")
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold, color = W.body)); append(used); pop()
            }, fontSize = 14.sp, color = W.faint)
            list.forEach { c ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (dk) Color(0x66172554) else Color(0xFFDBEAFE)).padding(6.dp)) {
                            Icon(catIcon(c.str("name") ?: ""), null, tint = W.link, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(c.str("name") ?: "", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = W.title, letterSpacing = (-0.3).sp)
                    }
                    c.arr("items").forEach { it2 ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(W.card).border(1.dp, W.border, RoundedCornerShape(16.dp)).padding(20.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(it2.str("title") ?: "", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title, modifier = Modifier.weight(1f, false))
                                if ((it2 as? JsonObject)?.get("titleVerified")?.jsonPrimitive?.booleanOrNull == true) {
                                    Spacer(Modifier.width(6.dp)); Icon(Icons.Outlined.Verified, "Título confirmado", tint = Color(0xFF10B981), modifier = Modifier.size(14.dp))
                                }
                            }
                            val meta = listOfNotNull(it2.str("creator"), it2.str("studio"), it2.str("year")).joinToString(" · ")
                            if (meta.isNotBlank()) Text(meta, fontSize = 11.sp, color = W.faint, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                            it2.str("synopsis")?.let { Text(it, fontSize = 12.sp, lineHeight = 19.sp, color = W.muted, modifier = Modifier.padding(bottom = 12.dp)) }
                            it2.str("rating")?.let {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
                                    Icon(Icons.Filled.Star, null, tint = if (dk) Color(0xFFFBBF24) else Color(0xFFD97706), modifier = Modifier.size(12.dp)); Spacer(Modifier.width(4.dp))
                                    Text(it, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (dk) Color(0xFFFBBF24) else Color(0xFFD97706))
                                }
                            }
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                it2.arr("watch").forEach { w ->
                                    val url = w.str("url") ?: return@forEach
                                    Row(Modifier.clip(RoundedCornerShape(8.dp)).background(if (dk) Color(0xFF1E293B) else Color(0xFFF1F5F9)).clickable { ctx.openUrl(url) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(w.str("platform") ?: "Abrir", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = W.body); Spacer(Modifier.width(4.dp))
                                        Icon(Icons.Outlined.OpenInNew, null, tint = W.body, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Text("Sugestões geradas por IA — confira as fontes antes de citar.", fontSize = 10.sp, color = W.faint)
        }
    }
}

private fun catIcon(n: String) = n.lowercase().let {
    when {
        "filme" in it || "série" in it || "serie" in it -> Icons.Outlined.Movie
        "livro" in it || "literat" in it -> Icons.Outlined.MenuBook
        "lei" in it || "jur" in it || "constitu" in it -> Icons.Outlined.Gavel
        "dado" in it || "estat" in it -> Icons.Outlined.BarChart
        "filos" in it || "concei" in it -> Icons.Outlined.Lightbulb
        "hist" in it -> Icons.Outlined.HistoryEdu
        else -> Icons.Outlined.AutoAwesome
    }
}

private suspend fun searchRepertoires(theme: String): JsonArray {
    val r = Backend.apiPost("/api/repertoires", buildJsonObject { put("theme", theme) })
    val direct = (r as? JsonObject)?.get("categories") as? JsonArray
    if (direct != null) return direct
    val cura = r.str("cura") ?: throw Exception(r.str("error") ?: "Não foi possível buscar repertórios agora.")
    val deadline = System.currentTimeMillis() + 180_000
    while (System.currentTimeMillis() < deadline) {
        delay(2500)
        val d = runCatching { Backend.apiGet("/api/repertoires/status/$cura", authed = false) }.getOrNull() ?: continue
        when (d.str("status")) {
            "done" -> return ((d as JsonObject)["result"] as? JsonObject)?.get("categories") as? JsonArray ?: throw Exception("Resposta da IA inválida. Tente novamente.")
            "error" -> throw Exception("A IA não conseguiu gerar os repertórios. Tente novamente.")
        }
    }
    throw Exception("A busca demorou mais que o esperado. Tente novamente.")
}
