package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.data.Backend
import com.apexenem.android.data.arr
import com.apexenem.android.data.str
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ApexMono
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

private data class Wrong(val subject: String, val source: String)

/** Clone de PerfilView.tsx (layout mobile do site). Toque no avatar para trocar a foto. */
@Composable
fun PerfilScreen(userName: String = "Estudante", userEmail: String = "", onLogout: () -> Unit = {}) {
    var d by remember { mutableStateOf<DashData?>(null) }
    var extra by remember { mutableStateOf<Triple<String?, String?, String?>>(Triple(null, null, null)) }
    var wrongs by remember { mutableStateOf<List<Wrong>>(emptyList()) }
    var avatar by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var avatarErr by remember { mutableStateOf<String?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        runCatching { d = loadDashboard() }
        avatar = avatar ?: d?.avatar
        val uid = Backend.userId()
        if (uid != null) runCatching { Backend.sbSelect("profiles", "id=eq.$uid&select=state,city,serie").firstOrNull() }.getOrNull()?.let {
            extra = Triple(it.str("state"), it.str("city"), it.str("serie"))
        }
        if (userEmail.isNotBlank()) runCatching {
            val row = Backend.sbSelect("ApexEnem_progress", "email=eq.${java.net.URLEncoder.encode(userEmail.lowercase(), "UTF-8")}&select=progress").firstOrNull()
            wrongs = ((row as? JsonObject)?.get("progress")).arr("wrongAnswers").map { Wrong(it.str("subject") ?: "Outro", it.str("source") ?: "simulado") }
        }
    }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) { uploading = true; avatarErr = null; scope.launch {
            runCatching { uploadAvatar(ctx, uri) }.onSuccess { avatar = it }.onFailure { avatarErr = "Falha ao enviar a foto: ${it.message}" }
            uploading = false
        } }
    }
    val dk = ApexColors.isDarkNow
    if (d == null) { com.apexenem.android.ui.components.ViewSkeleton(Modifier.fillMaxSize(), cards = 3); return }
    val data = d ?: DashData(null, null, 1, 0, 0, emptyList(), emptyList(), emptyList())
    val (level, next, progress) = levelFromXp(data.xp)
    val essays = data.essays; val sims = data.simulados

    WebPage {
        // Header
        Column {
            Text("Meu Perfil", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = W.title, letterSpacing = (-0.5).sp)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF3B82F6))); Spacer(Modifier.width(6.dp))
                Text("Visualize suas informações, desempenho e progresso completo.", fontSize = 14.sp, color = W.muted, lineHeight = 20.sp)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Brush.horizontalGradient(listOf(Color(0xFF4F46E5), Color(0xFF4338CA)))).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Star, null, tint = Color(0xFFE0E7FF), modifier = Modifier.size(20.dp)); Spacer(Modifier.width(14.dp))
                Column {
                    Text("NÍVEL", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = Color(0xD9FFFFFF), letterSpacing = 0.6.sp)
                    Text("Nv. $level — ${levelTitle(level)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            Spacer(Modifier.height(20.dp)); HorizontalDivider(color = W.border)
        }

        // Identidade
        WebCard(padding = 24.dp, gap = 0.dp) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(80.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF4F46E5))))
                    .clickable(enabled = !uploading) { picker.launch("image/*") }, contentAlignment = Alignment.Center) {
                    if (avatar != null) coil.compose.AsyncImage(avatar, "Avatar", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Icon(Icons.Outlined.Person, null, tint = Color.White, modifier = Modifier.size(36.dp))
                    if (uploading) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
                }
                Text("Toque na foto para alterar", fontSize = 10.sp, color = W.faint, modifier = Modifier.padding(top = 6.dp))
                avatarErr?.let { Text(it, fontSize = 10.sp, color = Color(0xFFDC2626), textAlign = TextAlign.Center) }
                Spacer(Modifier.height(12.dp))
                Text(data.name ?: userName, fontSize = 18.sp, fontWeight = FontWeight.Black, color = W.title, textAlign = TextAlign.Center)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Icon(Icons.Outlined.Mail, null, tint = W.faint, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(4.dp))
                    Text(userEmail, fontSize = 11.sp, color = W.faint)
                }
                extra.first?.let { st ->
                    MonoLine(Icons.Outlined.LocationOn, Color(0xFF3B82F6), (extra.second?.let { "$it, " } ?: "") + st)
                }
                extra.third?.let { MonoLine(Icons.Outlined.School, Color(0xFFA855F7), formatSerie(it)) }
                Spacer(Modifier.height(16.dp)); HorizontalDivider(color = W.border); Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("${data.xp} XP", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, modifier = Modifier.weight(1f))
                    Text("$next XP", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint)
                }
                Spacer(Modifier.height(4.dp))
                ProgressBar(progress, Brush.horizontalGradient(listOf(Color(0xFF3B82F6), Color(0xFF4F46E5))), 8, if (dk) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                Text("Progresso para próximo nível", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, modifier = Modifier.padding(top = 4.dp))
            }
        }

        // Radar
        WebCard(padding = 24.dp, gap = 8.dp) {
            Text("Análise de Competências", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = W.title)
            Text("Habilidades do ENEM por competência", fontSize = 10.sp, color = W.faint)
            val comps = (0 until 5).map { i -> essays.mapNotNull { it.comps.getOrNull(i) }.let { if (it.isEmpty()) 0 else it.average().toInt() } }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Radar(comps)
                if (essays.isEmpty()) Column(Modifier.clip(RoundedCornerShape(16.dp)).background(if (dk) Color(0xE60F172A) else Color(0xE6F8FAFC))
                    .webDashed(W.border, 16.dp, 1.dp).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.BarChart, null, tint = Color(0xA6A855F7), modifier = Modifier.size(24.dp))
                    Text("Radar vazio", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = W.body)
                    Text("Envie uma redação para mapear seu gráfico de competências.", fontSize = 10.sp, color = W.faint, textAlign = TextAlign.Center)
                }
            }
            HorizontalDivider(color = W.border)
            Text("Meta: Equilibrar e expandir rumo a 200 pts", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }

        // Estatísticas
        WebCard(padding = 24.dp, gap = 12.dp) {
            TitleRow(Icons.Outlined.TrendingUp, Color(0xFF10B981), "Estatísticas Detalhadas")
            val avgEssay = if (essays.isEmpty()) 0 else essays.map { it.score }.average().toInt()
            val avgSim = if (sims.isEmpty()) 0 else sims.map { it.second }.average().toInt()
            listOf(
                Stat(Icons.Outlined.Description, Color(0xFF3B82F6), "Total de Redações", "${essays.size}", if (dk) Color(0xFF60A5FA) else Color(0xFF2563EB)),
                Stat(Icons.Outlined.Star, Color(0xFFF59E0B), "Nota Média Redação", "$avgEssay", if (dk) Color(0xFFFBBF24) else Color(0xFFD97706)),
                Stat(Icons.Outlined.MenuBook, Color(0xFFA855F7), "Simulados Feitos", "${sims.size}", if (dk) Color(0xFFC084FC) else Color(0xFF9333EA)),
                Stat(Icons.Outlined.TrackChanges, Color(0xFF10B981), "Acerto Médio Simulados", "$avgSim%", if (dk) Color(0xFF34D399) else Color(0xFF059669)),
                Stat(Icons.Outlined.LocalFireDepartment, Color(0xFFF97316), "Sequência Atual", "${data.streak} dias", if (dk) Color(0xFFFB923C) else Color(0xFFEA580C)),
                Stat(Icons.Outlined.TrendingUp, Color(0xFF3B82F6), "Total de XP", "${data.xp}", if (dk) Color(0xFF60A5FA) else Color(0xFF2563EB)),
                Stat(Icons.Outlined.EmojiEvents, Color(0xFF6366F1), "Nível Atual", "Nv. $level", if (dk) Color(0xFF818CF8) else Color(0xFF4F46E5)),
                Stat(Icons.Outlined.Shield, Color(0xFFF43F5E), "Maior Sequência", "${maxOf(data.longestStreak, data.streak)} dias", if (dk) Color(0xFFFB7185) else Color(0xFFE11D48)),
            ).forEach { s ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (dk) Color(0x990F172A) else Color(0xFFF8FAFC))
                    .border(1.dp, if (dk) Color(0x991E293B) else Color(0x99E2E8F0), RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(s.icon, null, tint = s.tint, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                    Text(s.label.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), modifier = Modifier.weight(1f))
                    Text(s.value, fontSize = 14.sp, fontWeight = FontWeight.Black, color = s.color)
                }
            }
        }

        // Pontos fortes & melhorias
        WebCard(padding = 24.dp) {
            TitleRow(Icons.Outlined.MonitorHeart, Color(0xFF3B82F6), "Pontos Fortes & Melhorias")
            val bySub = sims.groupBy { it.first }.mapValues { (_, l) -> l.map { it.second }.average().toInt() to l.size }
            val strong = bySub.filter { it.value.first >= 70 }.toList().sortedByDescending { it.second.first }
            val weak = bySub.filter { it.value.first < 50 }.toList().sortedBy { it.second.first }
            if (strong.isEmpty() && weak.isEmpty()) DashedEmpty(Icons.Outlined.BarChart, Color(0xFFCBD5E1), "Sem dados suficientes", "Complete mais simulados para ver seus pontos fortes e fracos.")
            else {
                SubBlock(Icons.Outlined.TrendingUp, if (dk) Color(0xFF34D399) else Color(0xFF059669), "Pontos Fortes (> 70%)", strong, "Nenhuma matéria acima de 70% ainda.", true)
                SubBlock(Icons.Outlined.TrendingDown, if (dk) Color(0xFFF87171) else Color(0xFFDC2626), "Melhorias (< 50%)", weak, "Nenhuma matéria abaixo de 50%. Continue assim!", false)
            }
        }

        // Atividade recente
        WebCard(padding = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TitleRow(Icons.Outlined.Schedule, Color(0xFF3B82F6), "Atividade Recente") }
                WebBadge("ÚLTIMOS ${data.logs.size}", W.link, if (dk) Color(0x66172554) else Color(0xFFEFF6FF))
            }
            if (data.logs.isEmpty()) Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Nenhuma atividade registrada ainda.", fontSize = 12.sp, fontStyle = FontStyle.Italic, color = W.faint)
                Text("Complete simulados ou envie redações para ver seu histórico.", fontSize = 10.sp, color = W.faint, textAlign = TextAlign.Center)
            } else Column(Modifier.padding(start = 6.dp)) {
                data.logs.forEach { log ->
                    val c = when (log.type) { "redacao" -> Color(0xFF2563EB); "simulado" -> Color(0xFF4F46E5); "streak" -> Color(0xFFF59E0B); "onboarding" -> Color(0xFF10B981); else -> Color(0xFF9CA3AF) }
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        Box(Modifier.width(14.dp).fillMaxHeight()) {
                            Box(Modifier.align(Alignment.TopCenter).width(1.dp).fillMaxHeight().background(if (dk) Color(0xFF334155) else Color(0xFFE2E8F0)))
                            Box(Modifier.padding(top = 3.dp).size(14.dp).clip(CircleShape).background(c.copy(alpha = 0.25f)).padding(3.dp).clip(CircleShape).background(c))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.padding(bottom = 20.dp)) {
                            Row { Text(log.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.title, modifier = Modifier.weight(1f)); Text(log.date, fontSize = 10.sp, fontFamily = ApexMono, color = W.faint) }
                            Text(log.desc, fontSize = 12.sp, color = W.muted, lineHeight = 17.sp)
                        }
                    }
                }
            }
        }

        // TRI
        if (data.tri.values.any { it.second > 0 }) TriWidget(data.tri)
        else WebCard(padding = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TitleRow(Icons.Outlined.TrackChanges, Color(0xFF3B82F6), "Nota TRI por Matéria") }
                WebBadge("Escala ENEM (500±100)", W.link, if (dk) Color(0x66172554) else Color(0xFFEFF6FF))
            }
            DashedEmpty(Icons.Outlined.TrackChanges, Color(0xFF93C5FD), "Nenhum dado TRI ainda", "Responda questões para calcular sua nota TRI.")
        }

        // Análise de erros
        WebCard(padding = 24.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TitleRow(Icons.Outlined.WarningAmber, Color(0xFFEF4444), "Análise de Erros") }
                WebBadge("${wrongs.size} ERROS TOTAIS", if (dk) Color(0xFFF87171) else Color(0xFFDC2626), if (dk) Color(0x66450A0A) else Color(0xFFFEF2F2))
            }
            if (wrongs.isEmpty()) DashedEmpty(Icons.Outlined.CheckCircle, Color(0xFF34D399), "Nenhum erro registrado!", "Continue praticando para manter esse desempenho.")
            else {
                Text("POR MATÉRIA", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.ExtraBold, color = Color(0xFF64748B))
                val bySub = wrongs.groupingBy { it.subject }.eachCount().toList().sortedByDescending { it.second }
                val max = bySub.first().second
                bySub.forEach { (s, n) ->
                    val g = when (s) { "Matemática" -> listOf(Color(0xFF3B82F6), Color(0xFF2563EB)); "Humanas" -> listOf(Color(0xFFA855F7), Color(0xFF9333EA))
                        "Natureza" -> listOf(Color(0xFF10B981), Color(0xFF059669)); "Linguagens" -> listOf(Color(0xFFF59E0B), Color(0xFFD97706)); else -> listOf(Color(0xFF64748B), Color(0xFF475569)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), textAlign = TextAlign.End,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(96.dp))
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.weight(1f)) { ProgressBar(n.toFloat() / max, Brush.horizontalGradient(g), 12, if (dk) Color(0xFF1E293B) else Color(0xFFF1F5F9)) }
                        Text("$n", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = W.title, textAlign = TextAlign.End, modifier = Modifier.width(32.dp))
                    }
                }
                Text("POR ORIGEM", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.ExtraBold, color = Color(0xFF64748B))
                val bySrc = wrongs.groupingBy { it.source }.eachCount().toList().sortedByDescending { it.second }
                val maxS = bySrc.first().second
                bySrc.forEach { (src, n) ->
                    val icon = mapOf("simulado" to "🧠", "pergunta-ia" to "✨", "redacao" to "📝")[src] ?: "❓"
                    val label = mapOf("simulado" to "Simulados", "pergunta-ia" to "Questões IA", "redacao" to "Redações", "aula" to "Aulas IA")[src] ?: src
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (dk) Color(0x990F172A) else Color(0xFFF8FAFC))
                        .border(1.dp, if (dk) Color(0x991E293B) else Color(0x99E2E8F0), RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(icon, fontSize = 14.sp); Spacer(Modifier.width(8.dp))
                            Text(label.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = W.body, modifier = Modifier.weight(1f))
                            Text("$n erro${if (n > 1) "s" else ""}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.title)
                        }
                        ProgressBar(n.toFloat() / maxS, Brush.horizontalGradient(listOf(Color(0xFFF87171), Color(0xFFDC2626))), 6, if (dk) Color(0xFF1E293B) else Color(0xFFE2E8F0))
                    }
                }
            }
        }

        // Conquistas
        WebCard(padding = 24.dp, gap = 16.dp) {
            val unlocked = ACHS.count { it.ok(data) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { TitleRow(Icons.Outlined.EmojiEvents, Color(0xFFF59E0B), "Conquistas") }
                WebBadge("$unlocked / ${ACHS.size}", if (dk) Color(0xFFFBBF24) else Color(0xFFD97706), if (dk) Color(0x66451A03) else Color(0xFFFFFBEB))
            }
            ACHS.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a ->
                        val ok = a.ok(data)
                        Column(Modifier.weight(1f).alpha(if (ok) 1f else 0.4f).clip(RoundedCornerShape(12.dp))
                            .background(if (ok) (if (dk) Color(0x990F172A) else Color(0xFFF8FAFC)) else (if (dk) Color(0x4D1E293B) else Color(0x80F1F5F9)))
                            .border(1.dp, if (dk) Color(0x661E293B) else Color(0x66E2E8F0), RoundedCornerShape(12.dp)).padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(if (ok) a.icon else "🔒", fontSize = 20.sp)
                            Text(a.title, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = W.title, textAlign = TextAlign.Center, lineHeight = 12.sp)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private data class Stat(val icon: ImageVector, val tint: Color, val label: String, val value: String, val color: Color)

private fun formatSerie(s: String) = when (s.lowercase()) {
    "1" , "1ano", "1_ano" -> "1º ano do Ensino Médio"; "2", "2ano", "2_ano" -> "2º ano do Ensino Médio"; "3", "3ano", "3_ano" -> "3º ano do Ensino Médio"
    "formado", "concluido" -> "Ensino Médio concluído"; else -> s
}

@Composable
private fun MonoLine(icon: ImageVector, tint: Color, text: String) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(12.dp)); Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 10.sp, fontFamily = ApexMono, color = W.muted)
    }
}

@Composable
private fun TitleRow(icon: ImageVector, tint: Color, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = W.title)
    }
}

@Composable
private fun ProgressBar(p: Float, brush: Brush, h: Int, track: Color) {
    Box(Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(50)).background(track)) {
        Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(brush))
    }
}

@Composable
private fun DashedEmpty(icon: ImageVector, tint: Color, title: String, text: String) {
    Column(Modifier.fillMaxWidth().webDashed(W.border, 16.dp, 1.dp).padding(vertical = 32.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(32.dp)); Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B))
        Text(text, fontSize = 10.sp, color = W.faint, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun SubBlock(icon: ImageVector, color: Color, title: String, items: List<Pair<String, Pair<Int, Int>>>, empty: String, good: Boolean) {
    val dk = ApexColors.isDarkNow
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
            Text(title.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.ExtraBold, color = color)
        }
        if (items.isEmpty()) Text(empty, fontSize = 10.sp, fontStyle = FontStyle.Italic, color = W.faint, modifier = Modifier.padding(start = 20.dp))
        items.forEach { (sub, v) ->
            val bg = if (good) (if (dk) Color(0x26022C22) else Color(0xFFECFDF5)) else (if (dk) Color(0x26450A0A) else Color(0xFFFEF2F2))
            val bd = if (good) (if (dk) Color(0x66064E3B) else Color(0x99A7F3D0)) else (if (dk) Color(0x667F1D1D) else Color(0x99FECACA))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, bd, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row {
                    Text(sub.uppercase(), fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.weight(1f))
                    Text("${v.first}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
                }
                ProgressBar(v.first / 100f, Brush.horizontalGradient(if (good) listOf(Color(0xFF34D399), Color(0xFF059669)) else listOf(Color(0xFFF87171), Color(0xFFDC2626))), 6,
                    if (good) Color(0x80A7F3D0) else Color(0x80FECACA))
                Text("${v.second} simulado${if (v.second > 1) "s" else ""}", fontSize = 10.sp, color = color.copy(alpha = 0.7f))
            }
        }
    }
}

/** Reduz para 512px, JPEG, envia ao bucket avatars e grava profiles.avatar (igual uploadAvatar do web). */
internal suspend fun uploadAvatar(ctx: android.content.Context, uri: android.net.Uri): String {
    val B = com.apexenem.android.data.Backend
    val uid = B.userId() ?: throw Exception("sessão inválida")
    val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val src = ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) } ?: throw Exception("imagem inválida")
        val side = minOf(src.width, src.height)
        val sq = android.graphics.Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = java.io.ByteArrayOutputStream()
        android.graphics.Bitmap.createScaledBitmap(sq, 512, 512, true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
        out.toByteArray()
    }
    val url = B.storageUpload("avatars", "$uid/avatar-${System.currentTimeMillis()}.jpg", bytes, "image/jpeg")
    B.sbPatch("profiles", "id=eq.$uid", kotlinx.serialization.json.buildJsonObject { put("avatar", kotlinx.serialization.json.JsonPrimitive(url)) })
    return url
}
