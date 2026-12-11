package com.apexenem.android.ui.screens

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

/** Pesquisa de repertórios (RepertoiresView.tsx): POST /api/repertoires + polling /api/repertoires/status. */
@Composable
fun RepertoriosScreen(onBack: () -> Unit) {
    var tema by rememberSaveable { mutableStateOf("") }
    var cats by remember { mutableStateOf<JsonArray?>(null) }
    var loading by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    fun buscar(q: String) {
        if (q.trim().length < 4) { err = "Digite um tema com pelo menos 4 caracteres."; return }
        err = null; loading = true; cats = null
        scope.launch {
            try { cats = searchRepertoires(q.trim()) } catch (e: Exception) { err = e.message }
            loading = false; Wallet.refresh()
        }
    }

    Column(
        Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Repertórios", "Filmes, livros, leis, dados e conceitos para a sua redação", onBack)
        OutlinedTextField(tema, { tema = it }, label = { Text("Tema da redação") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
        PrimaryButton(if (loading) "PESQUISANDO…" else "PESQUISAR REPERTÓRIOS", loading = loading) { buscar(tema) }
        ErrorText(err)
        if (cats == null && !loading) {
            Text("SUGESTÕES", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400)
            SUGESTOES.forEach { s ->
                Text(s, fontSize = 12.sp, color = ApexColors.Blue600, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .clickable { tema = s; buscar(s) }.background(ApexColors.Card).padding(12.dp))
            }
        }
        cats?.forEach { c ->
            ApexCard {
                Text(c.str("name") ?: "", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = ApexColors.Slate800)
                c.arr("items").forEach { it2 ->
                    val meta = listOfNotNull(it2.str("type"), it2.str("creator"), it2.str("year")).joinToString(" · ")
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ApexColors.Slate50).padding(10.dp)) {
                        Text(it2.str("title") ?: "", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ApexColors.Slate800)
                        if (meta.isNotBlank()) Text(meta, fontSize = 10.sp, color = ApexColors.Slate500)
                        it2.str("synopsis")?.let { Text(it, fontSize = 12.sp, lineHeight = 17.sp, color = ApexColors.Slate600) }
                        it2.arr("watch").forEach { w ->
                            val url = w.str("url")
                            if (url != null) Text("▶ ${w.str("platform") ?: "Abrir"}", fontSize = 11.sp, color = ApexColors.Blue600, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp).clickable { ctx.openUrl(url) })
                        }
                    }
                }
            }
        }
        if (cats != null) Text("Sugestões geradas por IA — confira as fontes antes de citar.", fontSize = 10.sp, color = ApexColors.Slate400)
        Spacer(Modifier.height(16.dp))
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
