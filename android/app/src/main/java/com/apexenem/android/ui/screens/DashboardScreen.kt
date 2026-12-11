package com.apexenem.android.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.data.arr
import com.apexenem.android.data.int
import com.apexenem.android.data.str
import kotlinx.coroutines.async
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sin

private val Amber500 = Color(0xFFF59E0B)
private val Amber600 = Color(0xFFD97706)
private val Amber50 = Color(0xFFFEF3C7)
private val Red500 = Color(0xFFEF4444)
private val Red600 = Color(0xFFDC2626)
private val Emerald500 = Color(0xFF10B981)
private val Emerald600 = Color(0xFF059669)
private val Indigo600 = Color(0xFF4F46E5)
private val Purple500 = Color(0xFFA855F7)

@Composable
fun DashboardScreen(userName: String = "Estudante") {
    var d by remember { mutableStateOf<DashData?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try { d = loadDashboard() } catch (e: Exception) { err = e.message }
    }
    val data = d
    if (data == null) {
        Box(Modifier.fillMaxSize().background(ApexColors.Slate50), contentAlignment = Alignment.Center) {
            if (err != null) Text(err!!, color = Red500, fontSize = 12.sp, modifier = Modifier.padding(24.dp))
            else CircularProgressIndicator(color = ApexColors.Blue600)
        }
        return
    }
    val lvl = levelFromXp(data.xp)
    val essayScores = data.essays.map { it.score }
    val avgEssay = if (essayScores.isEmpty()) 0 else essayScores.average().toInt()
    val avgSim = if (data.simulados.isEmpty()) 0 else data.simulados.map { it.second }.average().toInt()
    val compAvg = (0 until 5).map { i -> data.essays.mapNotNull { it.comps.getOrNull(i) }.let { if (it.isEmpty()) 0 else it.average().toInt() } }
    Column(
        Modifier
            .fillMaxSize()
            .background(ApexColors.Slate50)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        WelcomeHeader(data.name ?: userName, data.target)
        StreakFlameCard(streakDays = data.streak, level = lvl.first, levelTitle = levelTitle(lvl.first), xpProgress = lvl.third, currentXp = data.xp, nextXp = lvl.second)
        TriWidget(data.tri)
        StatsGrid(totalEssays = data.essays.size, avgEssayScore = avgEssay, totalSimulados = data.simulados.size, avgCorrectRate = avgSim)
        if (essayScores.isNotEmpty()) {
            EvolucaoRedacaoCard(scores = essayScores.take(8).reversed())
            RadarCompetenciasCard(values = compAvg)
        }
        FeedAtividadesCard(data.logs)
        DicaIaCard()
        ConquistasCard(data, avgEssay)
        DesempenhoMateriasCard(data.simulados)
        TodasRedacoesCard(data.essays)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun WelcomeHeader(userName: String, target: Int?) {
    Column {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${saudacao()}, ${userName.substringBefore(" ")}!",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ApexColors.Slate800,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Emerald500))
                    Text(
                        "Rumo aos 900+ no ENEM",
                        fontSize = 12.sp, color = ApexColors.Slate500,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        // Target meta badge — linear-gradient(from-blue-600 to-blue-700)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.horizontalGradient(listOf(ApexColors.Blue600, Color(0xFF1D4ED8))))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.TrendingUp, null, tint = Color(0xFFDBEAFE), modifier = Modifier.size(22.dp))
                Column {
                    Text("FOCO NO SONHO", fontSize = 9.sp, color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    Text(if (target != null) "Meta: $target pontos" else "Defina sua meta no perfil", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Divider(color = ApexColors.Slate200)
    }
}

@Composable
private fun StreakFlameCard(streakDays: Int, level: Int, levelTitle: String, xpProgress: Float, currentXp: Int, nextXp: Int) {
    // from-[#F59E0B] to-[#D97706]
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Amber500, Amber600)))
            .padding(18.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(
                "NÍVEL $level — ${levelTitle.uppercase()}",
                fontSize = 9.sp, color = Amber50, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold,
            )
            Text("Foco Diário", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black)

            Spacer(Modifier.height(12.dp))

            // Flame visual (circle with number inside)
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(140.dp)) {
                Box(Modifier.size(110.dp).clip(CircleShape).background(Red600.copy(alpha = 0.28f)))
                Box(Modifier.size(80.dp).clip(CircleShape).background(Color(0xFFFACC15).copy(alpha = 0.35f)))
                Box(
                    Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(topStart = 50.dp, topEnd = 0.dp, bottomEnd = 50.dp, bottomStart = 50.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$streakDays", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
                    Text("DIAS", color = Amber50, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("$streakDays dias de garra", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                "Complete simulados e redações para expandir seu fogo!",
                color = Amber50, fontSize = 10.sp, lineHeight = 13.sp,
            )

            Spacer(Modifier.height(10.dp))
            // XP bar
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("$currentXp XP", color = Color(0xFFFEF3C7), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                Text("$nextXp XP", color = Color(0xFFFEF3C7), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.height(2.dp))
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.22f))) {
                Box(Modifier.fillMaxWidth(xpProgress).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(ApexColors.Card))
            }
        }
    }
}

@Composable
private fun StatsGrid(totalEssays: Int, avgEssayScore: Int, totalSimulados: Int, avgCorrectRate: Int) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
        border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox("REDAÇÕES", totalEssays.toString(), "corrigidas por IA", Icons.Outlined.Description, ApexColors.Blue600, Modifier.weight(1f))
                StatBox("NOTA MÉDIA", avgEssayScore.toString(), "↑ no alvo 900", Icons.Outlined.Star, Amber500, Modifier.weight(1f), subColor = Emerald500)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox("SIMULADOS", totalSimulados.toString(), "completados", Icons.Outlined.MenuBook, Purple500, Modifier.weight(1f))
                StatBox("ACERTOS (M)", "$avgCorrectRate%", "taxa de acertos", Icons.Outlined.BarChart, Emerald500, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, sub: String, icon: ImageVector, iconColor: Color, modifier: Modifier = Modifier, subColor: Color = ApexColors.Slate500) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ApexColors.Slate50)
            .padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 9.sp, color = ApexColors.Slate400, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold)
            Icon(icon, null, tint = iconColor, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Black, color = ApexColors.Slate800)
        Text(sub, fontSize = 9.sp, color = subColor, fontWeight = if (subColor == Emerald500) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun TriWidget(tri: Map<String, Pair<Int?, Int>>) {
    SectionCard(icon = Icons.Outlined.TrackChanges, iconColor = ApexColors.Blue600, title = "Nota TRI (estimativa)", badge = "ESCALA ENEM") {
        val items = com.apexenem.android.data.Tri.SUBJECTS.map { it to (tri[it] ?: (null to 0)) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (name, v) -> TriChip(name, v.first, v.second, Modifier.weight(1f)) }
                }
            }
            Text("Calculada pelo modelo TRI (3 parâmetros) com suas respostas em simulados e questões IA. Mínimo de 3 respostas por área. Não é a nota oficial do INEP.", fontSize = 9.sp, color = ApexColors.Slate400, lineHeight = 12.sp)
        }
    }
}

@Composable
private fun TriChip(name: String, score: Int?, n: Int, modifier: Modifier = Modifier) {
    val color = when { score == null -> ApexColors.Slate400; score < 400 -> Red500; score < 500 -> Amber500; score < 600 -> Emerald500; score < 700 -> ApexColors.Blue600; else -> Purple500 }
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(ApexColors.Slate50).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(name.uppercase(), fontSize = 9.sp, color = ApexColors.Slate400, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Text(score?.toString() ?: "—", fontSize = 18.sp, fontWeight = FontWeight.Black, color = color)
        Text(if (score == null) "$n/3 respostas" else com.apexenem.android.data.Tri.label(score) + " · $n resp.", fontSize = 9.sp, color = color)
    }
}

@Composable
private fun EvolucaoRedacaoCard(scores: List<Int>) {
    SectionCard(icon = Icons.Outlined.TrendingUp, iconColor = ApexColors.Blue600, title = "Evolução em Redação", badge = null, subtitle = "Scores agregados das redações submetidas") {
        // Line chart simplificado
        Box(
            Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ApexColors.Slate50)
                .padding(12.dp),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // Grid
                val gridColor = Color(0xFFE2E8F0)
                listOf(0f, 0.33f, 0.66f, 1f).forEach { f ->
                    drawLine(gridColor, Offset(0f, h * f), Offset(w, h * f), 1f)
                }
                // Line
                val pts = scores.mapIndexed { i, s ->
                    val x = w * (i.toFloat() / (scores.size - 1).coerceAtLeast(1))
                    val y = h - (s / 1000f) * h
                    Offset(x, y)
                }
                // Fill under
                val fillPath = Path().apply {
                    moveTo(pts.first().x, h)
                    pts.forEach { lineTo(it.x, it.y) }
                    lineTo(pts.last().x, h)
                    close()
                }
                drawPath(fillPath, Color(0xFF3B82F6).copy(alpha = 0.15f))
                // Stroke line
                val linePath = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    pts.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(linePath, ApexColors.Blue600, style = Stroke(width = 4f))
                // Dots
                pts.forEach { drawCircle(ApexColors.Blue600, radius = 6f, center = it) }
            }
        }
    }
}

@Composable
private fun RadarCompetenciasCard(values: List<Int>) {
    SectionCard(icon = Icons.Outlined.BarChart, iconColor = Purple500, title = "Análise de Competências", subtitle = "5 habilidades do ENEM") {
        val labels = listOf("Norma", "Compreens.", "Argument.", "Linguagem", "Interv.")
        Box(
            Modifier
                .fillMaxWidth()
                .height(220.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(220.dp)) {
                val cx = size.width / 2
                val cy = size.height / 2
                val r = size.minDimension / 2 * 0.65f
                val gridColor = Color(0xFFCBD5E1)
                // Rings
                listOf(1f, 0.75f, 0.5f, 0.25f).forEach { factor ->
                    val path = Path()
                    for (i in 0..4) {
                        val angle = (i * 2 * PI / 5 - PI / 2).toFloat()
                        val x = cx + r * factor * cos(angle)
                        val y = cy + r * factor * sin(angle)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    drawPath(path, gridColor, style = Stroke(width = 1f))
                }
                // Axes
                for (i in 0..4) {
                    val angle = (i * 2 * PI / 5 - PI / 2).toFloat()
                    drawLine(gridColor, Offset(cx, cy), Offset(cx + r * cos(angle), cy + r * sin(angle)), 1f)
                }
                // Value polygon
                val valPath = Path()
                values.forEachIndexed { i, v ->
                    val angle = (i * 2 * PI / 5 - PI / 2).toFloat()
                    val factor = (v / 200f).coerceIn(0f, 1f)
                    val x = cx + r * factor * cos(angle)
                    val y = cy + r * factor * sin(angle)
                    if (i == 0) valPath.moveTo(x, y) else valPath.lineTo(x, y)
                }
                valPath.close()
                drawPath(valPath, ApexColors.Blue600.copy(alpha = 0.18f))
                drawPath(valPath, ApexColors.Blue600, style = Stroke(width = 3f))
                values.forEachIndexed { i, v ->
                    val angle = (i * 2 * PI / 5 - PI / 2).toFloat()
                    val factor = (v / 200f).coerceIn(0f, 1f)
                    drawCircle(ApexColors.Blue600, radius = 5f, center = Offset(cx + r * factor * cos(angle), cy + r * factor * sin(angle)))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            labels.forEachIndexed { i, lbl ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(lbl, fontSize = 9.sp, color = ApexColors.Slate500, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    Text(values[i].toString(), fontSize = 10.sp, color = ApexColors.Blue600, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun FeedAtividadesCard(logs: List<LogItem>) {
    SectionCard(icon = Icons.Outlined.TrendingUp, iconColor = ApexColors.Blue600, title = "Feed de Atividades", subtitle = "Histórico de rotina de estudos", badge = "ATIVO") {
        val events = logs.take(6).map { l ->
            FeedEvent(l.title, l.desc, l.date, when (l.type) { "essay", "redacao" -> ApexColors.Blue600; "simulado" -> Indigo600; else -> Emerald500 })
        }
        if (events.isEmpty()) Text("Nenhuma atividade ainda. Corrija uma redação ou faça um simulado!", fontSize = 11.sp, color = ApexColors.Slate500)
        Column(Modifier.fillMaxWidth().padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            events.forEach { ev ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(ev.color),
                    )
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(ev.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
                            Text(ev.time, fontSize = 9.sp, color = ApexColors.Slate400, fontFamily = FontFamily.Monospace)
                        }
                        Text(ev.desc, fontSize = 11.sp, color = ApexColors.Slate500)
                    }
                }
            }
        }
    }
}

private data class FeedEvent(val title: String, val desc: String, val time: String, val color: Color)

@Composable
private fun DicaIaCard() {
    // bg-slate-900 (equivalente ao Shortcuts card da web)
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ApexColors.Slate900),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("💡", fontSize = 20.sp)
                Text("Dica da IA ApexEnem", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                "Focar na Proposta de Intervenção é a menor distância rumo à aprovação. Experimente agora:",
                color = Color(0xFFCBD5E1), fontSize = 11.sp, lineHeight = 15.sp,
            )
            DicaItem("🎯", ApexColors.Blue400, "Próximo Passo:", "Corrija uma Redação enviando foto da folha manuscrita.")
            DicaItem("🪄", Amber500, "Praticar:", "Gere 3 questões mágicas focadas nas matérias mais desafiadoras.")
            DicaItem("🐐", Emerald500, "Duolingo do ENEM:", "Pratique nas trilhas da Arena de Aprendizado.")

            Divider(color = Color(0xFF1E293B))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton("🐐 Jogar Arena", Emerald600, Modifier.weight(1f))
                PillButton("Fazer Simulado", ApexColors.Blue600, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DicaItem(emoji: String, color: Color, title: String, desc: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1E293B))
            .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(emoji, fontSize = 15.sp, color = color)
        Column {
            Text(title, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(desc, color = Color(0xFFCBD5E1), fontSize = 10.sp, lineHeight = 13.sp)
        }
    }
}

@Composable
private fun PillButton(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ConquistasCard(d: DashData, avgEssay: Int) {
    val best = d.essays.maxOfOrNull { it.score } ?: 0
    val achievements = listOf(
        Triple("📚", "Primeira Redação", d.essays.isNotEmpty()),
        Triple("🎯", "5 Simulados", d.simulados.size >= 5),
        Triple("🔥", "7 dias seguidos", d.longestStreak >= 7 || d.streak >= 7),
        Triple("⭐", "Nota 800+", best >= 800),
        Triple("🏆", "Nota 900+", best >= 900),
        Triple("🎓", "20 Simulados", d.simulados.size >= 20),
    )
    val n = achievements.count { it.third }
    SectionCard(icon = Icons.Outlined.EmojiEvents, iconColor = Amber500, title = "Conquistas", subtitle = "$n de ${achievements.size}", badge = "${n * 100 / achievements.size}%") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            achievements.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { a ->
                        AchievementTile(a.first, a.second, a.third, Modifier.weight(1f))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AchievementTile(emoji: String, title: String, unlocked: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (unlocked) ApexColors.Slate50 else ApexColors.Slate100.copy(alpha = 0.4f))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (unlocked) emoji else "🔒", fontSize = 18.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            title, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            color = if (unlocked) ApexColors.Slate800 else ApexColors.Slate400,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 11.sp,
        )
    }
}

@Composable
private fun DesempenhoMateriasCard(sims: List<Pair<String, Int>>) {
    SectionCard(icon = Icons.Outlined.BarChart, iconColor = Purple500, title = "Desempenho por Matéria", subtitle = "Média de acertos por área") {
        fun avg(sub: String) = sims.filter { it.first == sub }.map { it.second }.let { if (it.isEmpty()) 0 else it.average().toInt() }
        val subjects = listOf(
            Triple("MATEMÁTICA", avg("Matemática"), ApexColors.Blue600),
            Triple("HUMANAS", avg("Humanas"), Purple500),
            Triple("NATUREZA", avg("Natureza"), Emerald500),
            Triple("LINGUAGENS", avg("Linguagens"), Amber500),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            subjects.forEach { (name, pct, color) ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ApexColors.Slate50)
                        .padding(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(name, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = ApexColors.Slate500)
                        Text("$pct%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800)
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(ApexColors.Slate200)) {
                        Box(Modifier.fillMaxWidth(pct / 100f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(color))
                    }
                }
            }
        }
    }
}

@Composable
private fun TodasRedacoesCard(list: List<EssayItem>) {
    SectionCard(icon = Icons.Outlined.Description, iconColor = ApexColors.Blue600, title = "Todas as Redações", subtitle = "${list.size} corrigidas") {
        if (list.isEmpty()) Text("Nenhuma redação corrigida ainda.", fontSize = 11.sp, color = ApexColors.Slate500)
        val essays = list.map { e -> Triple(e.title, e.score, when { e.score >= 800 -> Emerald500; e.score >= 600 -> Amber500; else -> Red500 }) }
        val dates = list.map { it.date }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            essays.forEachIndexed { idx, (title, score, color) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ApexColors.Slate50)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(color.copy(alpha = 0.12f))
                            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(score.toString(), fontSize = 15.sp, fontWeight = FontWeight.Black, color = color)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800, maxLines = 1)
                        Text(dates[idx], fontSize = 9.sp, color = ApexColors.Slate400)
                    }
                }
            }
        }
    }
}

// Helper: card com header padrão (icon + title + subtitle + badge)
@Composable
private fun SectionCard(
    icon: ImageVector,
    iconColor: Color,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
        border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(icon, null, tint = iconColor, modifier = Modifier.size(16.dp))
                    Column {
                        Text(title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
                        subtitle?.let { Text(it, fontSize = 9.sp, color = ApexColors.Slate400, lineHeight = 11.sp) }
                    }
                }
                badge?.let {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ApexColors.Blue600.copy(alpha = 0.08f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(it, fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = ApexColors.Blue600)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}



// ---------------------------------------------------------------- dados reais (Supabase via RLS)

data class EssayItem(val title: String, val score: Int, val date: String, val comps: List<Int>)
data class LogItem(val type: String, val title: String, val desc: String, val date: String)
data class DashData(
    val name: String?, val target: Int?, val streak: Int, val longestStreak: Int, val xp: Int,
    val essays: List<EssayItem>, val simulados: List<Pair<String, Int>>, val logs: List<LogItem>,
    val tri: Map<String, Pair<Int?, Int>> = emptyMap(), val avatar: String? = null,
)

internal suspend fun loadDashboard(): DashData = kotlinx.coroutines.coroutineScope {
    val B = com.apexenem.android.data.Backend
    val uid = B.userId() ?: throw Exception("Sessão inválida. Entre novamente.")
    val prof = async { runCatching { B.sbSelect("profiles", "id=eq.$uid&select=*").firstOrNull() }.getOrNull() }
    val ess = async { runCatching { B.sbSelect("essay_corrections", "user_id=eq.$uid&select=title,score,date,competencies&order=created_at.desc") }.getOrElse { kotlinx.serialization.json.JsonArray(emptyList()) } }
    val sims = async { runCatching { B.sbSelect("simulado_history", "user_id=eq.$uid&select=subject,scorePercent&order=created_at.desc") }.getOrElse { kotlinx.serialization.json.JsonArray(emptyList()) } }
    val logs = async { runCatching { B.sbSelect("activity_logs", "user_id=eq.$uid&select=type,title,description,date&order=created_at.desc&limit=10") }.getOrElse { kotlinx.serialization.json.JsonArray(emptyList()) } }
    val tri = async { com.apexenem.android.data.Tri.profile() }
    val p = prof.await()
    DashData(
        name = p.str("name"), target = p.int("target_score"),
        streak = p.int("streak") ?: 1, longestStreak = p.int("longest_streak") ?: 0, xp = p.int("total_xp") ?: 0,
        essays = ess.await().map { e -> EssayItem(e.str("title") ?: "Redação", e.int("score") ?: 0, e.str("date") ?: "", e.arr("competencies").map { it.int("score") ?: 0 }) },
        simulados = sims.await().map { (it.str("subject") ?: "Geral") to (it.int("scorePercent") ?: 0) },
        tri = tri.await(), avatar = p.str("avatar"),
        logs = logs.await().map { LogItem(it.str("type") ?: "", it.str("title") ?: "", it.str("description") ?: "", it.str("date")?.take(10) ?: "") },
    )
}

private val LEVELS = intArrayOf(0, 100, 250, 500, 800, 1200, 1700, 2300, 3000, 3800, 4700, 5700, 6800, 8000, 9500, 11000, 13000, 15000, 17500, 20000)

/** (nivel, proximo limiar, progresso 0..1) — igual getLevelFromXp do web. */
internal fun levelFromXp(xp: Int): Triple<Int, Int, Float> {
    var level = 0
    for (i in 1 until LEVELS.size) { if (xp >= LEVELS[i]) level = i else break }
    val cur = LEVELS[level]
    val next = LEVELS.getOrElse(level + 1) { LEVELS.last() + 5000 }
    return Triple(level + 1, next, ((xp - cur).toFloat() / (next - cur)).coerceIn(0f, 1f))
}

private fun levelTitle(l: Int) = when {
    l <= 2 -> "Calouro"; l <= 5 -> "Estudante"; l <= 8 -> "Disciplinado"; l <= 12 -> "Experiente"
    l <= 15 -> "Mestre"; l <= 18 -> "Lenda"; else -> "Apex Master"
}

private fun saudacao(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when { h < 12 -> "Bom dia"; h < 18 -> "Boa tarde"; else -> "Boa noite" }
}
