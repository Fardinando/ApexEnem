package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.data.arr
import com.apexenem.android.data.int
import com.apexenem.android.data.str

private val Emerald500 = Color(0xFF10B981)
private val Amber500 = Color(0xFFF59E0B)
private val Red500 = Color(0xFFEF4444)
private val Indigo600 = Color(0xFF4F46E5)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RedacaoScreen() {
    var tema by rememberSaveable { mutableStateOf("Desafios para o combate à desinformação digital no Brasil") }
    var texto by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) }
    var result by remember { mutableStateOf<Correction?>(null) }
    val corrigida = result != null
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var imageB64 by remember { mutableStateOf<String?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri -> if (uri != null) scope.launch { imageB64 = encodeImage(ctx, uri) } }
    fun corrigir() {
        errorMsg = null
        if (tab == 0 && texto.trim().length < 100) { errorMsg = "Escreva pelo menos alguns parágrafos antes de corrigir."; return }
        if (tab == 1 && imageB64 == null) { errorMsg = "Selecione a foto da redação."; return }
        loading = true
        scope.launch {
            try { result = correctEssay(tema, if (tab == 0) texto else null, if (tab == 1) imageB64 else null) }
            catch (e: Exception) { errorMsg = e.message ?: "Falha na correção." }
            loading = false
        }
    }
    var expanded by rememberSaveable { mutableStateOf(-1) }

    Column(
        Modifier
            .fillMaxSize()
            .background(ApexColors.Slate50)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text("Corrigir Redação", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            Text("Correção por IA seguindo a Cartilha ENEM 2025", fontSize = 11.sp, color = ApexColors.Slate500)
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FieldLabel("Tema da Redação")
                OutlinedTextField(
                    value = tema, onValueChange = { tema = it },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ApexColors.Blue600,
                        unfocusedBorderColor = ApexColors.Slate200,
                        focusedContainerColor = ApexColors.Slate50,
                        unfocusedContainerColor = ApexColors.Slate50,
                    ),
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = ApexColors.Slate800),
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ApexColors.Slate100)
                        .padding(4.dp),
                ) {
                    TabPill("Digitar", tab == 0, Modifier.weight(1f)) { tab = 0 }
                    TabPill("Enviar Foto", tab == 1, Modifier.weight(1f)) { tab = 1 }
                }

                if (tab == 0) {
                    FieldLabel("Conteúdo do Texto")
                    val palavras = (texto.length / 5.5).toInt()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${texto.length} chars · ~$palavras palavras", fontSize = 10.sp, color = ApexColors.Slate400, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                        Text(
                            if (palavras >= 250) "✓ Tamanho ideal" else "Meta: ~300 palavras",
                            fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono,
                            color = if (palavras >= 250) Emerald500 else ApexColors.Slate400,
                            fontWeight = if (palavras >= 250) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                    if (texto.isNotEmpty()) {
                        val progress = (palavras.toFloat() / 300f).coerceIn(0f, 1f)
                        val color = when {
                            palavras >= 300 -> Emerald500
                            palavras >= 250 -> ApexColors.Blue600
                            else -> Amber500
                        }
                        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(ApexColors.Slate100)) {
                            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(color))
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(320.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, ApexColors.Slate200, RoundedCornerShape(12.dp))
                            .background(ApexColors.Card),
                    ) {
                        Row(Modifier.fillMaxSize()) {
                            Column(
                                Modifier
                                    .width(36.dp)
                                    .fillMaxHeight()
                                    .background(ApexColors.Slate50)
                                    .padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                (1..20).forEach { n ->
                                    Text(
                                        n.toString().padStart(2, '0'),
                                        fontSize = 10.sp,
                                        color = ApexColors.Slate400,
                                        fontFamily = com.apexenem.android.ui.theme.ApexMono,
                                        modifier = Modifier.padding(vertical = 2.dp),
                                    )
                                }
                            }
                            TextField(
                                value = texto, onValueChange = { texto = it },
                                placeholder = {
                                    Text(
                                        "Mínimo 8 linhas. Escreva seus parágrafos de introdução, desenvolvimento e proposta de intervenção…",
                                        fontSize = 12.sp, color = ApexColors.Slate400,
                                    )
                                },
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = ApexColors.Card,
                                    unfocusedContainerColor = ApexColors.Card,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = ApexColors.Slate800, lineHeight = 20.sp),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(ApexColors.Slate50)
                            .border(2.dp, if (imageB64 != null) Emerald500 else ApexColors.Slate200, RoundedCornerShape(22.dp))
                            .clickable { picker.launch("image/*") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(28.dp))
                                    .background(ApexColors.Blue600.copy(alpha = 0.10f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.FileUpload, null, tint = ApexColors.Blue600, modifier = Modifier.size(26.dp))
                            }
                            Text(if (imageB64 != null) "Foto selecionada ✓ (toque para trocar)" else "Toque para selecionar foto", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
                            Text("Ou arraste da galeria", fontSize = 11.sp, color = ApexColors.Slate400)
                            Text("SUPORTA PNG, JPG, JPEG ATÉ 10MB", fontSize = 9.sp, color = ApexColors.Slate400, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                        }
                    }
                }

                errorMsg?.let { Text(it, color = Red500, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                Button(
                    onClick = { corrigir() },
                    enabled = !loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ApexColors.Blue600, contentColor = Color.White),
                ) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("A IA ESTÁ CORRIGINDO… (ATÉ 4 MIN)", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CORRIGIR COM IA", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
            }
        }

        if (!corrigida) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = ApexColors.Card.copy(alpha = 0.6f)),
                border = androidx.compose.foundation.BorderStroke(2.dp, ApexColors.Slate200),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(ApexColors.Slate100),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.HelpOutline, null, tint = ApexColors.Blue600, modifier = Modifier.size(28.dp))
                    }
                    Text("Aguardando Redação", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = ApexColors.Slate800)
                    Text(
                        "Insira o seu título, digite ou envie uma foto do texto manuscrito pra que a IA faça a análise.",
                        fontSize = 11.sp, color = ApexColors.Slate500, lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            CorrectionResult(c = result!!, expanded = expanded, onToggle = { expanded = if (expanded == it) -1 else it })
        }
    }
}

@Composable
private fun CorrectionResult(c: Correction, expanded: Int, onToggle: (Int) -> Unit) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
        border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF1D4ED8), ApexColors.Blue600, Indigo600)))
                    .padding(16.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.15f)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text("NOTA FINAL DO PROFESSOR", color = Color(0xFFDBEAFE), fontSize = 9.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(c.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 18.sp)
                        Spacer(Modifier.height(4.dp))
                        Text("Avaliado em ${c.date} · estimativa por IA", color = Color(0xFFDBEAFE), fontSize = 10.sp)
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(c.score.toString(), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
                            Text("/ 1000", color = Color(0xFFBFDBFE), fontSize = 10.sp)
                        }
                    }
                }
            }

            SectionTitle("FEEDBACK GERAL DIAGNÓSTICO")
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ApexColors.Slate50)
                    .padding(12.dp),
            ) {
                Text(
                    c.feedback,
                    fontSize = 12.sp, color = ApexColors.Slate600, lineHeight = 17.sp,
                )
            }

            SectionTitle("COMPETÊNCIAS DO ENEM")
            val comps = c.comps
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                comps.forEachIndexed { i, c -> CompetenciaItem(c, expanded == i) { onToggle(i) } }
            }
        }
    }
}

data class Comp(val n: Int, val nome: String, val nota: Int, val feedback: String)

@Composable
private fun CompetenciaItem(c: Comp, expanded: Boolean, onToggle: () -> Unit) {
    val color = when {
        c.nota >= 180 -> Emerald500
        c.nota >= 140 -> Amber500
        else -> Red500
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, ApexColors.Slate200, RoundedCornerShape(12.dp))
            .background(ApexColors.Slate50.copy(alpha = 0.5f))
            .clickable { onToggle() }
            .padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Text("C${c.n}", color = color, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = com.apexenem.android.ui.theme.ApexMono)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(c.nome, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(ApexColors.Slate200)) {
                        Box(Modifier.fillMaxWidth(c.nota / 200f).fillMaxHeight().background(color))
                    }
                    Text("${c.nota}/200", fontSize = 10.sp, color = color, fontWeight = FontWeight.Bold)
                }
            }
            Icon(Icons.Outlined.ExpandMore, null, tint = ApexColors.Slate400)
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text(c.feedback, fontSize = 11.sp, color = ApexColors.Slate600, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400, fontFamily = com.apexenem.android.ui.theme.ApexMono)
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ApexColors.Slate600)
}

@Composable
private fun TabPill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ApexColors.Card else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = if (selected) ApexColors.Blue600 else ApexColors.Slate500,
        )
    }
}

// ---------------------------------------------------------------- dados reais

data class Correction(val title: String, val score: Int, val feedback: String, val comps: List<Comp>, val date: String)

private val compNames = listOf("Norma culta", "Compreensão", "Argumentação", "Linguagem", "Intervenção")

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
    val B = com.apexenem.android.data.Backend
    val payload = kotlinx.serialization.json.buildJsonObject {
        put("title", kotlinx.serialization.json.JsonPrimitive(title.ifBlank { "Redação Sem Título" }))
        if (text != null) put("text", kotlinx.serialization.json.JsonPrimitive(text))
        if (imageB64 != null) put("imageBase64", kotlinx.serialization.json.JsonPrimitive(imageB64))
    }
    val r = B.resolveAiTask(B.apiPost("/api/correct", payload))
    val compsJson = r.arr("competencies")
    val comps = compsJson.mapIndexed { i, c ->
        Comp(c.int("id") ?: (i + 1), compNames.getOrElse(i) { c.str("name") ?: "C${i + 1}" }, c.int("score") ?: 0, c.str("feedback") ?: "")
    }
    val score = comps.sumOf { it.nota }.takeIf { it > 0 } ?: (r.int("score") ?: 0)
    val feedback = r.str("generalFeedback") ?: r.str("general_feedback") ?: ""
    val date = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR")).format(java.util.Date())
    val uid = B.userId()
    if (uid != null) runCatching {
        B.sbInsert("essay_corrections", kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive("cor-${System.currentTimeMillis()}"))
            put("user_id", kotlinx.serialization.json.JsonPrimitive(uid))
            put("title", kotlinx.serialization.json.JsonPrimitive(title))
            put("text", kotlinx.serialization.json.JsonPrimitive(text ?: "Texto manuscrito processado por IA"))
            put("score", kotlinx.serialization.json.JsonPrimitive(score))
            put("general_feedback", kotlinx.serialization.json.JsonPrimitive(feedback))
            put("competencies", compsJson)
            put("strengths", r.arr("strengths"))
            put("weaknesses", r.arr("weaknesses"))
            put("date", kotlinx.serialization.json.JsonPrimitive(date))
        }, upsertOn = "id")
    }
    com.apexenem.android.data.Gamification.awardXp(com.apexenem.android.data.Gamification.XP_ESSAY)
    SalasTracking.track("essay", score)
    com.apexenem.android.data.Wallet.refresh()
    return Correction(title, score, feedback, comps, date)
}
