package com.apexenem.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ApexMono
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private val GRADS = listOf(
    listOf(Color(0xFF3B82F6), Color(0xFF6366F1), Color(0xFF9333EA)),
    listOf(Color(0xFF10B981), Color(0xFF14B8A6), Color(0xFF0891B2)),
    listOf(Color(0xFFF59E0B), Color(0xFFF97316), Color(0xFFDC2626)),
    listOf(Color(0xFFA855F7), Color(0xFFD946EF), Color(0xFFDB2777)),
    listOf(Color(0xFF0EA5E9), Color(0xFF3B82F6), Color(0xFF4F46E5)),
    listOf(Color(0xFFF43F5E), Color(0xFFEC4899), Color(0xFFC026D3)),
)
private fun grad(seed: String): List<Color> { var h = 0L; seed.forEach { h = (h * 31 + it.code) and 0xFFFFFFFFL }; return GRADS[(h % GRADS.size).toInt()] }
private fun daysSince(iso: String?): Int = runCatching {
    ((System.currentTimeMillis() - java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli()) / 86_400_000L).toInt().coerceAtLeast(0)
}.getOrDefault(0)
private fun initials(n: String) = n.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.let {
    when { it.isEmpty() -> "A"; it.size == 1 -> it[0].take(2).uppercase(); else -> (it.first().take(1) + it.last().take(1)).uppercase() }
}
private fun fmt(n: Int) = java.text.NumberFormat.getIntegerInstance(java.util.Locale("pt", "BR")).format(n)
private fun JsonElement?.bool(k: String) = (this as? JsonObject)?.get(k)?.jsonPrimitive?.booleanOrNull == true
private fun JsonElement?.obj(k: String): JsonElement? = (this as? JsonObject)?.get(k)?.takeIf { it !is JsonNull }

/** Clone de SalasView.tsx: /api/salas, /join, /:id, /:id/leave. */
@Composable
fun SalasScreen(onBack: () -> Unit) {
    var salas by remember { mutableStateOf<List<JsonElement>?>(null) }
    val detalhes = remember { mutableStateMapOf<String, JsonElement>() }
    var modal by remember { mutableStateOf<JsonElement?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var nome by remember { mutableStateOf("") }
    var maxMembers by remember { mutableIntStateOf(20) }
    var codigo by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val dk = ApexColors.isDarkNow

    suspend fun refresh() {
        val list = runCatching { Backend.apiGet("/api/salas").arr("salas").toList() }.getOrElse { err = it.message; emptyList() }
        salas = list
        list.forEach { s -> s.str("id")?.let { id -> runCatching { Backend.apiGet("/api/salas/$id") }.getOrNull()?.let { detalhes[id] = it } } }
    }
    suspend fun abrir(id: String) { runCatching { Backend.apiGet("/api/salas/$id") }.onSuccess { detalhes[id] = it; modal = it }.onFailure { err = it.message } }
    fun copiar(code: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("código", code)); copied = code
    }
    fun share(sala: JsonElement?) {
        val msg = "🏆 Vem competir comigo no ${sala.str("name")} no ApexEnem!\n\nUse o código ${sala.str("code")} em https://apexenem.com.br/"
        // Folha de compartilhar do Android: a pessoa escolhe o app (WhatsApp, Instagram, Telegram, SMS, copiar...)
        runCatching {
            ctx.startActivity(android.content.Intent.createChooser(
                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, msg), "Convidar amigos"))
        }
    }
    LaunchedEffect(Unit) { refresh() }

    val rankings = salas.orEmpty().mapNotNull { s -> detalhes[s.str("id")]?.arr("ranking") }
    val totalAmigos = rankings.flatMap { r -> r.filter { !it.bool("is_me") }.mapNotNull { it.str("user_id") } }.toSet().size
    val totalXp = rankings.sumOf { r -> r.sumOf { it.int("xp_sala") ?: 0 } }
    val melhor = rankings.mapNotNull { r -> r.firstOrNull { it.bool("is_me") }?.int("position") }.minOrNull()

    Column(Modifier.fillMaxSize().background(W.page).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Voltar", tint = W.muted, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
            Text("Voltar", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = W.muted)
        }
        // Hero
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF4F46E5), Color(0xFF7E22CE)))).padding(24.dp)) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.EmojiEvents, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                Text("Competição com amigos", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Spacer(Modifier.height(16.dp))
            Text("Salas do ApexEnem", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = (-0.5).sp)
            Text("Crie uma sala, compartilhe o código e dispute XP com a galera. Toda redação, simulado e aula vale pontos.",
                fontSize = 14.sp, lineHeight = 21.sp, color = Color(0xCCFFFFFF), modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatPill(Icons.Outlined.Group, "Minhas salas", "${salas?.size ?: 0}", Modifier.weight(1f))
                StatPill(Icons.Outlined.AutoAwesome, "Amigos competindo", "$totalAmigos", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatPill(Icons.Outlined.TrendingUp, "XP acumulado", fmt(totalXp), Modifier.weight(1f))
                StatPill(Icons.Outlined.TrackChanges, "Melhor posição", melhor?.let { "#$it" } ?: "—", Modifier.weight(1f))
            }
        }
        // Ações
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(W.blue).clickable { showCreate = true; showJoin = false; err = null }
                .padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Add, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                Text("Criar sala", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(W.card).border(1.dp, W.border, RoundedCornerShape(12.dp))
                .clickable { showJoin = true; showCreate = false; err = null }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.Login, null, tint = W.body, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                Text("Entrar por código", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.body)
            }
        }
        if (showCreate || showJoin) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(W.card).border(1.dp, W.border, RoundedCornerShape(16.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (showCreate) Icons.Outlined.Add else Icons.AutoMirrored.Outlined.Login, null, tint = W.blue, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                Text(if (showCreate) "Criar nova sala" else "Entrar com código", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title)
            }
            if (showCreate) {
                FieldBox(nome, { nome = it.take(60) }, "Nome da sala (ex.: Turma 3ºC)")
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Máximo de membros", fontSize = 12.sp, color = W.body, modifier = Modifier.weight(1f))
                    var open by remember { mutableStateOf(false) }
                    Box {
                        Row(Modifier.clip(RoundedCornerShape(8.dp)).background(W.card).border(1.dp, W.border, RoundedCornerShape(8.dp)).clickable { open = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$maxMembers", fontSize = 12.sp, color = W.title); Icon(Icons.Outlined.ExpandMore, null, tint = W.muted, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(open, { open = false }) { listOf(5, 10, 20, 30, 50).forEach { n -> DropdownMenuItem({ Text("$n") }, { maxMembers = n; open = false }) } }
                    }
                }
            } else FieldBox(codigo, { codigo = it.uppercase().filterNot { c -> c.isWhitespace() }.take(10) }, "CÓDIGO", mono = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val ok = if (showCreate) nome.trim().length >= 2 else codigo.trim().length >= 4
                Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (ok && !busy) W.blue else Color(0x992563EB)).clickable(enabled = ok && !busy) {
                    busy = true; err = null
                    val creating = showCreate
                    scope.launch {
                        runCatching {
                            if (creating) Backend.apiPost("/api/salas", buildJsonObject { put("name", nome.trim()); put("max_members", maxMembers) })
                            else Backend.apiPost("/api/salas/join", buildJsonObject { put("code", codigo.trim()) })
                        }.onSuccess { r -> nome = ""; codigo = ""; showCreate = false; showJoin = false; refresh(); r.obj("sala").str("id")?.let { abrir(it) } }
                            .onFailure { err = it.message }
                        busy = false
                    }
                }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(if (busy) (if (showCreate) "Criando..." else "Entrando...") else (if (showCreate) "Criar sala" else "Entrar na sala"),
                        fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Text("Cancelar", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .border(1.dp, W.border, RoundedCornerShape(12.dp)).clickable { showCreate = false; showJoin = false; err = null }.padding(horizontal = 16.dp, vertical = 11.dp))
            }
            err?.let {
                Text(it, fontSize = 12.sp, color = if (dk) Color(0xFFF87171) else Color(0xFFB91C1C), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (dk) Color(0x33450A0A) else Color(0xFFFEF2F2)).padding(10.dp))
            }
        }
        // Lista
        when {
            salas == null -> repeat(2) { Box(Modifier.fillMaxWidth().height(224.dp).clip(RoundedCornerShape(16.dp)).background(W.track)) }
            salas!!.isEmpty() -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(W.card).webDashed(W.border, 24.dp, 2.dp).padding(40.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF9333EA)))).padding(16.dp)) {
                    Icon(Icons.Outlined.Group, null, tint = Color.White, modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text("Nenhuma sala ainda", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = W.title)
                Text("Crie uma sala agora e desafie os amigos — o primeiro passo pra turbinar seus estudos.", fontSize = 14.sp, color = W.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
                Row(Modifier.clip(RoundedCornerShape(12.dp)).background(W.blue).clickable { showCreate = true }.padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Add, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                    Text("Criar minha primeira sala", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            else -> salas!!.forEach { s ->
                SalaCard(s, detalhes[s.str("id")]?.arr("ranking") ?: JsonArray(emptyList()), copied == s.str("code"),
                    onOpen = { scope.launch { abrir(s.str("id") ?: "") } }, onCopy = { copiar(s.str("code") ?: "") }, onShare = { share(s) })
            }
        }
    }

    modal?.let { d ->
        ModalRanking(d, copied == d.obj("sala").str("code"), onClose = { modal = null }, onCopy = { copiar(it) }, onShare = { share(d.obj("sala")) },
            onLeave = { scope.launch { runCatching { Backend.apiDelete("/api/salas/${d.obj("sala").str("id")}/leave") }; modal = null; detalhes.clear(); refresh() } })
    }
}

@Composable
private fun FieldBox(v: String, on: (String) -> Unit, ph: String, mono: Boolean = false) {
    BasicTextField(v, on, singleLine = true, cursorBrush = SolidColor(W.blue),
        textStyle = TextStyle(fontSize = if (mono) 18.sp else 14.sp, color = W.title, fontFamily = if (mono) ApexMono else null,
            letterSpacing = if (mono) 4.sp else 0.sp, textAlign = if (mono) TextAlign.Center else TextAlign.Start, fontWeight = if (mono) FontWeight.Black else FontWeight.Normal),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp)).padding(12.dp),
        decorationBox = { inner ->
            Box {
                if (v.isEmpty()) Text(ph, fontSize = if (mono) 18.sp else 14.sp, color = W.faint, fontFamily = if (mono) ApexMono else null,
                    textAlign = if (mono) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth())
                inner()
            }
        })
}

@Composable
private fun StatPill(icon: ImageVector, label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0x26FFFFFF)).border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Color(0xB3FFFFFF), modifier = Modifier.size(12.dp)); Spacer(Modifier.width(6.dp))
            Text(label.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, color = Color(0xB3FFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Avatar(name: String, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(W.page).padding(2.dp).clip(CircleShape).background(Brush.linearGradient(grad(name))), contentAlignment = Alignment.Center) {
        Text(initials(name), fontSize = when { size <= 24 -> 8.sp; size >= 56 -> 18.sp; else -> 12.sp }, fontWeight = FontWeight.Black, color = Color.White)
    }
}

@Composable
private fun Medalha(pos: Int) {
    if (pos > 3) { Text("#$pos", fontSize = 12.sp, fontFamily = ApexMono, color = W.faint); return }
    val g = when (pos) { 1 -> listOf(Color(0xFFFBBF24), Color(0xFFCA8A04)); 2 -> listOf(Color(0xFFCBD5E1), Color(0xFF64748B)); else -> listOf(Color(0xFFFB923C), Color(0xFFC2410C)) }
    Box(Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(g)), contentAlignment = Alignment.Center) {
        Icon(if (pos == 1) Icons.Outlined.WorkspacePremium else Icons.Outlined.MilitaryTech, null, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun SalaCard(s: JsonElement, ranking: JsonArray, copied: Boolean, onOpen: () -> Unit, onCopy: () -> Unit, onShare: () -> Unit) {
    val dk = ApexColors.isDarkNow
    val id = s.str("id") ?: ""
    val total = ranking.sumOf { it.int("xp_sala") ?: 0 }
    val minha = ranking.firstOrNull { it.bool("is_me") }
    val top = ranking.firstOrNull()
    val dias = daysSince(s.str("created_at"))
    val uid by produceState<String?>(null) { value = Backend.userId() }
    val isOwner = s.str("owner_id") != null && s.str("owner_id") == uid
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(W.card).border(1.dp, W.border, RoundedCornerShape(24.dp))) {
        Box(Modifier.fillMaxWidth().height(96.dp).background(Brush.linearGradient(grad(id))).padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(s.str("name") ?: "", fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("#${s.str("code")}", fontSize = 10.sp, fontFamily = ApexMono, color = Color(0xCCFFFFFF), letterSpacing = 3.sp)
                }
                if (isOwner) Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x40FFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WorkspacePremium, null, tint = Color.White, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(4.dp))
                    Text("DONO", fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 0.6.sp)
                }
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat(Icons.Outlined.Group, "${ranking.size}", "membros", Modifier.weight(1f))
                MiniStat(Icons.Outlined.LocalFireDepartment, fmt(total), "XP total", Modifier.weight(1f))
                MiniStat(Icons.Outlined.CalendarToday, "$dias", if (dias == 1) "dia" else "dias", Modifier.weight(1f))
            }
            if (minha != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(Brush.horizontalGradient(if (dk) listOf(Color(0x4D172554), Color(0x4D1E1B4B)) else listOf(Color(0xFFEFF6FF), Color(0xFFEEF2FF))))
                .border(1.dp, if (dk) Color(0x661E3A8A) else Color(0xFFDBEAFE), RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Medalha(minha.int("position") ?: 0); Spacer(Modifier.width(10.dp))
                Column {
                    Text("SUA POSIÇÃO", fontSize = 10.sp, fontFamily = ApexMono, color = if (dk) Color(0xFF60A5FA) else Color(0xFF3B82F6), letterSpacing = 0.6.sp)
                    Text("${minha.int("position")}º lugar · ${minha.int("xp_sala") ?: 0} XP", fontSize = 14.sp, fontWeight = FontWeight.Black,
                        color = if (dk) Color(0xFF93C5FD) else Color(0xFF1D4ED8))
                }
            }
            if (top != null && !top.bool("is_me")) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.EmojiEvents, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                Text(buildAnnotatedString {
                    append("Liderando: "); pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = W.title)); append(top.str("name") ?: ""); pop()
                    append(" (${top.int("xp_sala") ?: 0} XP)")
                }, fontSize = 11.sp, color = W.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (ranking.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                ranking.take(5).forEach { Avatar(it.str("name") ?: "", 24) }
                if (ranking.size > 5) Box(Modifier.size(24.dp).clip(CircleShape).background(W.page).padding(2.dp).clip(CircleShape)
                    .background(if (dk) Color(0xFF334155) else Color(0xFFE2E8F0)), contentAlignment = Alignment.Center) {
                    Text("+${ranking.size - 5}", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = W.muted)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(W.blue).clickable(onClick = onOpen).padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.EmojiEvents, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
                    Text("Ranking completo", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (dk) W.field else Color(0xFFF1F5F9)).clickable(onClick = onCopy).padding(8.dp)) {
                    Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, "Copiar código", tint = if (copied) Color(0xFF10B981) else W.body, modifier = Modifier.size(16.dp))
                }
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (dk) Color(0x4D022C22) else Color(0xFFECFDF5)).clickable(onClick = onShare).padding(8.dp)) {
                    Icon(Icons.Outlined.Share, "Compartilhar", tint = Color(0xFF059669), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun MiniStat(icon: ImageVector, value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(if (ApexColors.isDarkNow) W.field else Color(0xFFF8FAFC)).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = W.faint, modifier = Modifier.size(14.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Black, color = W.title, modifier = Modifier.padding(top = 2.dp))
        Text(label.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, color = W.faint)
    }
}

@Composable
private fun ModalRanking(d: JsonElement, copied: Boolean, onClose: () -> Unit, onCopy: (String) -> Unit, onShare: () -> Unit, onLeave: () -> Unit) {
    BackHandler(onBack = onClose)
    val dk = ApexColors.isDarkNow
    val sala = d.obj("sala"); val ranking = d.arr("ranking"); val weekly = d.obj("weekly")
    val code = sala.str("code") ?: ""
    val topXp = ranking.firstOrNull()?.int("xp_sala") ?: 0
    val total = ranking.sumOf { it.int("xp_sala") ?: 0 }
    val avg = if (ranking.isEmpty()) 0 else total / ranking.size
    val minha = ranking.firstOrNull { it.bool("is_me") }
    val dias = daysSince(sala.str("created_at"))
    val uid by produceState<String?>(null) { value = Backend.userId() }
    val isOwner = sala.str("owner_id") != null && sala.str("owner_id") == uid
    var weekTab by remember { mutableStateOf("xp") }
    var confirmLeave by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(onClick = onClose), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(W.card).clickable(enabled = false) {}) {
                Box(Modifier.fillMaxWidth().background(Brush.linearGradient(grad(sala.str("id") ?: ""))).padding(20.dp)) {
                    Column {
                        Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x40FFFFFF)).padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Tag, null, tint = Color.White, modifier = Modifier.size(10.dp))
                            Text(code, fontSize = 10.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 0.6.sp); Spacer(Modifier.width(4.dp))
                            Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, "Copiar código", tint = Color(0xCCFFFFFF),
                                modifier = Modifier.size(12.dp).clickable { onCopy(code) })
                        }
                        Text(sala.str("name") ?: "", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.padding(top = 8.dp, end = 40.dp, bottom = 4.dp))
                        Text("${ranking.size} membros · $dias ${if (dias == 1) "dia" else "dias"} · XP total ${fmt(total)}", fontSize = 12.sp, color = Color(0xCCFFFFFF))
                    }
                    Box(Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Color(0x33FFFFFF)).clickable(onClick = onClose).padding(8.dp)) {
                        Icon(Icons.Outlined.Close, "Fechar", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    if (ranking.isNotEmpty()) Column(Modifier.padding(20.dp)) {
                        Text("PÓDIO", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, letterSpacing = 0.6.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                            listOf(1, 0, 2).forEach { i ->
                                val p = ranking.getOrNull(i)
                                if (p == null) Spacer(Modifier.weight(1f)) else {
                                    val pos = p.int("position") ?: (i + 1)
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Avatar(p.str("name") ?: "", 56)
                                        Text((p.str("name") ?: "") + if (p.bool("is_me")) " (você)" else "", fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis, color = if (p.bool("is_me")) W.link else W.title, modifier = Modifier.padding(top = 8.dp))
                                        Text("${p.int("xp_sala") ?: 0} XP", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint)
                                        val g = when (pos) {
                                            1 -> listOf(Color(0xFFFBBF24), Color(0xFFEAB308)); 2 -> listOf(Color(0xFFCBD5E1), Color(0xFF64748B))
                                            else -> listOf(Color(0xFFFB923C), Color(0xFFC2410C))
                                        }
                                        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(when (pos) { 1 -> 112.dp; 2 -> 80.dp; else -> 64.dp })
                                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(Brush.linearGradient(g)).padding(top = 4.dp),
                                            contentAlignment = Alignment.TopCenter) {
                                            if (pos == 1) Icon(Icons.Outlined.WorkspacePremium, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                            else Text("${pos}º", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (ranking.size > 3) {
                        HorizontalDivider(color = W.border)
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("DEMAIS COLOCAÇÕES", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, letterSpacing = 0.6.sp)
                            ranking.drop(3).forEach { r ->
                                val me = r.bool("is_me"); val xp = r.int("xp_sala") ?: 0
                                val pct = if (topXp > 0) xp.toFloat() / topXp else 0f
                                Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(12.dp))
                                    .background(if (me) (if (dk) Color(0x4D172554) else Color(0xFFEFF6FF)) else (if (dk) W.field else Color(0xFFF8FAFC)))
                                    .then(if (me) Modifier.border(1.dp, if (dk) Color(0x661E3A8A) else Color(0xFFBFDBFE), RoundedCornerShape(12.dp)) else Modifier)) {
                                    Box(Modifier.fillMaxHeight().fillMaxWidth(pct).background(Color(0xFF3B82F6).copy(alpha = if (dk) 0.15f else 0.08f)))
                                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("#${r.int("position")}", fontSize = 14.sp, fontWeight = FontWeight.Black, color = W.faint, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
                                        Spacer(Modifier.width(12.dp)); Avatar(r.str("name") ?: "", 24); Spacer(Modifier.width(12.dp))
                                        Text((r.str("name") ?: "") + if (me) "  VOCÊ" else "", fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            color = if (me) (if (dk) Color(0xFF93C5FD) else Color(0xFF1D4ED8)) else W.title, modifier = Modifier.weight(1f))
                                        Text("${fmt(xp)} XP", fontSize = 14.sp, fontWeight = FontWeight.Black, color = W.body)
                                    }
                                }
                            }
                        }
                    }
                    if (ranking.isEmpty()) Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Group, null, tint = Color(0xFFCBD5E1), modifier = Modifier.size(40.dp))
                        Text("Ninguém pontuou ainda. Seja o primeiro!", fontSize = 14.sp, color = Color(0xFF64748B), modifier = Modifier.padding(top = 8.dp))
                    }
                    if (weekly != null) {
                        HorizontalDivider(color = W.border)
                        Column(Modifier.padding(20.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.LocalFireDepartment, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                                Text("COMPETIÇÕES DESTA SEMANA", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = W.muted, letterSpacing = 0.6.sp)
                            }
                            Text("Reseta toda segunda-feira 00h UTC.", fontSize = 10.sp, color = W.faint, modifier = Modifier.padding(top = 12.dp, bottom = 16.dp))
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (dk) W.field else Color(0xFFF1F5F9)).horizontalScroll(rememberScrollState()).padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf("xp" to "Mais XP", "essay" to "Maior nota de redação", "lessons" to "Mais aulas", "video" to "Mais tempo em vídeo").forEach { (k, l) ->
                                    val sel = weekTab == k
                                    Text(l, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (sel) (if (dk) Color.White else W.blue) else W.muted,
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) W.card else Color.Transparent).clickable { weekTab = k }
                                            .padding(horizontal = 12.dp, vertical = 6.dp))
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            val (field, unit) = when (weekTab) {
                                "essay" -> "essay_max" to "pts"; "lessons" -> "lessons_week" to "aulas"; "video" -> "video_minutes_week" to "min"; else -> "xp_week" to "XP"
                            }
                            val list = weekly.arr(weekTab)
                            if (list.isEmpty()) Text("Ninguém pontuou nessa competição ainda.", fontSize = 12.sp, color = W.faint, fontStyle = FontStyle.Italic)
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                list.forEachIndexed { i, m ->
                                    val me = m.bool("is_me")
                                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                        .background(if (me) (if (dk) Color(0x4D172554) else Color(0xFFEFF6FF)) else (if (dk) W.field else Color(0xFFF8FAFC)))
                                        .padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) { Medalha(i + 1) }
                                        Spacer(Modifier.width(10.dp)); Avatar(m.str("name") ?: "", 24); Spacer(Modifier.width(10.dp))
                                        Text((m.str("name") ?: "Estudante") + if (me) " (você)" else "", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = W.title,
                                            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${m.int(field) ?: 0} $unit", fontSize = 13.sp, fontWeight = FontWeight.Black, color = W.link)
                                    }
                                }
                            }
                        }
                    }
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Insight(Icons.Outlined.TrendingUp, "XP médio por membro", fmt(avg))
                        Insight(Icons.Outlined.TrackChanges, "Sua posição", minha?.let { "${it.int("position")}º / ${ranking.size}" } ?: "—")
                        val mx = minha?.int("xp_sala") ?: 0
                        Insight(Icons.Outlined.LocalFireDepartment, "XP pra alcançar líder",
                            when { minha != null && topXp > mx -> "+${fmt(topXp - mx)}"; minha?.int("position") == 1 -> "Você lidera 🏆"; else -> "—" })
                    }
                }
                HorizontalDivider(color = W.border)
                Row(Modifier.fillMaxWidth().background(if (dk) W.field else Color(0xFFF8FAFC)).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF10B981)).clickable(onClick = onShare).padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Share, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                        Text("Convidar amigos", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    if (!isOwner) Row(Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, if (dk) Color(0x667F1D1D) else Color(0xFFFECACA), RoundedCornerShape(12.dp))
                        .clickable { confirmLeave = true }.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, null, tint = Color(0xFFDC2626), modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
                        Text("Sair", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
                    }
                }
            }
        }
        if (confirmLeave) AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Sair desta sala?") }, text = { Text("Seu XP acumulado nela será perdido.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; onLeave() }) { Text("Sair", color = Color(0xFFDC2626)) } },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Insight(icon: ImageVector, label: String, value: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (ApexColors.isDarkNow) W.field else Color(0xFFF8FAFC))
        .border(1.dp, W.border, RoundedCornerShape(16.dp)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = W.faint, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(6.dp))
            Text(label.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, letterSpacing = 0.6.sp)
        }
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Black, color = W.title, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Tracking das salas (salasTracking.ts) — silencioso. */
object SalasTracking {
    suspend fun track(kind: String, value: Int) {
        com.apexenem.android.data.Gamification.recordActivity()
        runCatching { Backend.apiPost("/api/salas/track", buildJsonObject { put("kind", kind); put("value", value) }) }
    }
}
