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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.ArrowOutward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Schedule
import kotlin.math.roundToInt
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
fun DashboardScreen(userName: String = "Estudante", onNavigate: (String) -> Unit = {}) {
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
    DashboardContent(data, userName, onNavigate)
}

private val Border get() = if (ApexColors.isDarkNow) Color(0xFF1E293B) else Color(0xFFE2E8F0)
private val Inner get() = if (ApexColors.isDarkNow) Color(0x990F172A) else Color(0xFFF8FAFC)
private val InnerBorder get() = if (ApexColors.isDarkNow) Color(0x991E293B) else Color(0x99E2E8F0)
private val Mono = com.apexenem.android.ui.theme.ApexMono

internal data class Ach(val title: String, val desc: String, val icon: String, val ok: (DashData) -> Boolean)
internal val ACHS = listOf(
    Ach("Primeira Redação", "Enviou sua primeira redação para correção", "✍️") { it.essays.size >= 1 },
    Ach("Escritor Dedicado", "Enviou 5 redações", "📝") { it.essays.size >= 5 },
    Ach("Mestre da Escrita", "Enviou 10 redações", "📚") { it.essays.size >= 10 },
    Ach("Pluma de Ouro", "Enviou 25 redações", "🪶") { it.essays.size >= 25 },
    Ach("Nota Alta", "Alcançou 800+ pontos em uma redação", "🎯") { d -> d.essays.any { it.score >= 800 } },
    Ach("Quase Perfeita", "Alcançou 900+ pontos em uma redação", "🌟") { d -> d.essays.any { it.score >= 900 } },
    Ach("Redação Nota 1000", "Alcançou a nota máxima em uma redação", "👑") { d -> d.essays.any { it.score >= 1000 } },
    Ach("Primeiro Simulado", "Completou seu primeiro simulado", "🧠") { it.simulados.size >= 1 },
    Ach("Atleta Mental", "Completou 5 simulados", "💪") { it.simulados.size >= 5 },
    Ach("Veterano de Provas", "Completou 10 simulados", "🎖️") { it.simulados.size >= 10 },
    Ach("Máquina de Simulados", "Completou 25 simulados", "🏆") { it.simulados.size >= 25 },
    Ach("100% de Acerto", "Acertou todas as questões de um simulado", "💯") { d -> d.simulados.any { it.second >= 100 } },
    Ach("Fogo Aceso", "Manteve sequência de 3 dias", "🔥") { maxOf(it.longestStreak, it.streak) >= 3 },
    Ach("Semana Perfeita", "Manteve sequência de 7 dias", "⚡") { maxOf(it.longestStreak, it.streak) >= 7 },
    Ach("Disciplina Total", "Manteve sequência de 14 dias", "🛡️") { maxOf(it.longestStreak, it.streak) >= 14 },
    Ach("Lenda do Estudo", "Manteve sequência de 30 dias", "🏅") { maxOf(it.longestStreak, it.streak) >= 30 },
    Ach("Milhar de XP", "Acumulou 1000 pontos de experiência", "⭐") { it.xp >= 1000 },
    Ach("Experiência Máxima", "Acumulou 5000 pontos de experiência", "💎") { it.xp >= 5000 },
    Ach("Lenda do XP", "Acumulou 10.000 pontos de experiência", "🌌") { it.xp >= 10000 },
    Ach("Primeiro Passo", "Respondeu 10 questões", "✅") { it.questions >= 10 },
    Ach("Estudante Dedicado", "Respondeu 50 questões", "📖") { it.questions >= 50 },
    Ach("Centenário", "Respondeu 100 questões", "🔥") { it.questions >= 100 },
    Ach("Máquina de Questões", "Respondeu 250 questões", "⚙️") { it.questions >= 250 },
    Ach("Titã do Conhecimento", "Respondeu 500 questões", "🗿") { it.questions >= 500 },
    Ach("Acima da Média", "Alcançou 80%+ de acerto em um simulado", "📊") { d -> d.simulados.any { it.second >= 80 } },
    Ach("Vestibulando Nato", "Alcançou 90%+ de acerto em um simulado", "🎓") { d -> d.simulados.any { it.second >= 90 } },
    Ach("Maratonista", "Completou 50 simulados", "🏃") { it.simulados.size >= 50 },
    Ach("Autor Prolífico", "Enviou 50 redações", "✍️") { it.essays.size >= 50 },
    Ach("Redator Consistente", "Manteve média de 700+ pontos nas redações", "🎯") { d -> d.essays.size >= 3 && d.essays.map { it.score }.average() >= 700 },
)

@Composable
private fun BentoCard(modifier: Modifier = Modifier, pad: Int = 24, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(ApexColors.Card)
            .border(1.dp, Border, RoundedCornerShape(24.dp)).padding(pad.dp),
        content = content,
    )
}

@Composable
private fun CardTitle(icon: ImageVector?, tint: Color, title: String, sub: String?, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) { Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(title, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = ApexColors.Slate800, lineHeight = 18.sp)
            }
            if (sub != null) Text(sub, fontSize = 10.sp, color = ApexColors.Slate400, lineHeight = 13.sp, modifier = Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}

@Composable
private fun Badge(text: String, fg: Color, bg: Color) {
    Text(text, fontSize = 10.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp))
}

private val linkColor get() = if (ApexColors.isDarkNow) ApexColors.Blue400 else ApexColors.Blue600

@Composable
private fun OutlineLinkButton(text: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, if (ApexColors.isDarkNow) Color(0xFF334155) else Color(0xFFE2E8F0), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = linkColor)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Outlined.ArrowOutward, null, tint = linkColor, modifier = Modifier.size(14.dp))
    }
}

private fun Modifier.dashedBorder(color: Color) = this.drawBehind {
    drawRoundRect(color = color, style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
        cornerRadius = CornerRadius(16.dp.toPx()))
}

@Composable
private fun EmptyDashed(icon: ImageVector, tint: Color, title: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(if (ApexColors.isDarkNow) Color(0x4D0F172A) else Color(0x80F8FAFC))
            .dashedBorder(Border).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = tint.copy(alpha = 0.65f), modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate600)
        Text(text, fontSize = 10.sp, color = ApexColors.Slate400, textAlign = TextAlign.Center, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DashboardContent(data: DashData, userName: String, onNavigate: (String) -> Unit = {}) {
    val lvl = levelFromXp(data.xp)
    val target = data.target ?: 900
    val essays = data.essays
    val avgEssay = if (essays.isEmpty()) 0 else essays.map { it.score }.average().roundToInt()
    val avgSim = if (data.simulados.isEmpty()) 0 else data.simulados.map { it.second }.average().roundToInt()
    val compAvg = (0 until 5).map { i -> if (essays.isEmpty()) 0 else (essays.sumOf { it.comps.getOrElse(i) { 0 } }.toDouble() / essays.size).roundToInt() }
    val first = (data.name ?: userName).split(" ").first()

    Column(
        Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState())
            .statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 48.dp),
    ) {
        Text("${saudacao()}, $first!", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800, letterSpacing = (-0.5).sp, lineHeight = 30.sp)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(Color(0xFF22C55E)))
            Spacer(Modifier.width(6.dp))
            Text("Acompanhe seu avanço em rumo aos ${target}+ pontos no ENEM.", fontSize = 14.sp, color = ApexColors.Slate500, lineHeight = 20.sp)
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).background(Brush.horizontalGradient(listOf(ApexColors.Blue600, Color(0xFF1D4ED8)))).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.TrendingUp, null, tint = Color(0xFFDBEAFE), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("FOCO NO SONHO", fontSize = 10.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f), letterSpacing = 1.sp)
                Text("Simulando $target pontos", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
        Spacer(Modifier.height(20.dp))
        HorizontalDivider(color = Border)
        Spacer(Modifier.height(32.dp))

        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            StreakCard(data.streak, lvl.first, levelTitle(lvl.first), data.xp, lvl.second, lvl.third)

            BentoCard {
                Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    StatItem("REDAÇÕES", essays.size.toString(), "corrigidas por IA", Icons.Outlined.Description, Color(0xFF3B82F6))
                    StatItem("NOTA MÉDIA", avgEssay.toString(), "↑ No alvo $target", Icons.Outlined.AutoAwesome, Amber500, subColor = Color(0xFF22C55E))
                    StatItem("SIMULADOS", data.simulados.size.toString(), "completados", Icons.Outlined.MenuBook, Purple500)
                    StatItem("ACERTOS (M)", "$avgSim%", "taxa de acertos", Icons.Outlined.BarChart, Emerald500)
                }
            }

            if (data.tri.values.any { it.second > 0 }) TriWidget(data.tri)

            BentoCard {
                CardTitle(Icons.Outlined.TrendingUp, linkColor, "Evolução Teórica em Redação",
                    "Acompanhamento dos scores agregados das redações submetidas") { OutlineLinkButton("Escrever Nova") { onNavigate("redacao") } }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth().height(176.dp)) {
                    if (essays.isEmpty()) EmptyDashed(Icons.Outlined.Description, Color(0xFF3B82F6), "Nenhuma redação enviada",
                        "As notas das suas redações corrigidas por Inteligência Artificial aparecerão aqui de forma clara e cronológica.", Modifier.fillMaxSize())
                    else LineChart(essays.map { it.score }.reversed())
                }
            }

            BentoCard {
                Text("Análise de Competências", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = ApexColors.Slate800)
                Text("Visão espacial das 5 habilidades do ENEM", fontSize = 10.sp, color = ApexColors.Slate400, modifier = Modifier.padding(top = 2.dp))
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(245.dp), contentAlignment = Alignment.Center) {
                    Radar(compAvg)
                    if (essays.isEmpty()) EmptyDashed(Icons.Outlined.BarChart, Purple500, "Radar vazio",
                        "Sua primeira correção de redação mapeará o gráfico poligonal aqui em tempo real.", Modifier.fillMaxSize())
                }
                HorizontalDivider(color = Border)
                Text("Meta: Equilibrar e expandir rumo às pontas (200 pts)", fontSize = 10.sp, fontFamily = Mono, color = ApexColors.Slate400,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }

            BentoCard {
                CardTitle(Icons.Outlined.Schedule, Color(0xFF3B82F6), "Feed de Atividades", "Seu histórico de rotina de estudos") {
                    Badge("ATIVO", linkColor, if (ApexColors.isDarkNow) Color(0x66172554) else Color(0xFFEFF6FF))
                }
                Spacer(Modifier.height(24.dp))
                if (data.logs.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Nenhuma atividade registrada ainda.", fontSize = 12.sp, color = ApexColors.Slate400, fontStyle = FontStyle.Italic)
                        Text("Conclua redações ou responda simulados para rastrear seus avanços!", fontSize = 10.sp, color = ApexColors.Slate400, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    }
                } else Column(
                    Modifier.drawBehind { drawLine(Border, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx()) }.padding(start = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    data.logs.forEach { log ->
                        val c = when (log.type) { "redacao" -> ApexColors.Blue600; "simulado" -> Indigo600; "streak" -> Amber500; "onboarding" -> Emerald500; else -> Color(0xFF9CA3AF) }
                        Box {
                            Box(Modifier.offset(x = (-23).dp, y = 3.dp).size(14.dp).clip(CircleShape).background(c).border(2.dp, ApexColors.Card, CircleShape))
                            Column {
                                Row {
                                    Text(log.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800, modifier = Modifier.weight(1f))
                                    Text(log.date, fontSize = 10.sp, fontFamily = Mono, color = ApexColors.Slate400)
                                }
                                Text(log.desc, fontSize = 12.sp, color = ApexColors.Slate500)
                            }
                        }
                    }
                }
            }

            DicaCard(onNavigate)

            val unlocked = ACHS.count { it.ok(data) }
            BentoCard {
                CardTitle(Icons.Outlined.EmojiEvents, Amber500, "Conquistas", "$unlocked de ${ACHS.size}") {
                    Badge("${(unlocked * 100f / ACHS.size).roundToInt()}%", if (ApexColors.isDarkNow) Color(0xFFFBBF24) else Amber600, if (ApexColors.isDarkNow) Color(0x66451A03) else Color(0xFFFFFBEB))
                }
                Spacer(Modifier.height(16.dp))
                ACHS.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { a -> AchTile(a, a.ok(data), Modifier.weight(1f).fillMaxHeight()) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                HorizontalDivider(color = Border, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
                    Text("Progresso Geral", fontSize = 10.sp, fontFamily = Mono, color = ApexColors.Slate400, modifier = Modifier.weight(1f))
                    Text("$unlocked/${ACHS.size}", fontSize = 10.sp, fontFamily = Mono, color = ApexColors.Slate400)
                }
                Bar(unlocked.toFloat() / ACHS.size, Brush.horizontalGradient(listOf(Color(0xFFFBBF24), Amber600)), 6)
            }

            val bySubject = data.simulados.groupBy { it.first }
                .mapValues { (_, l) -> l.size to l.map { it.second }.average().roundToInt() }.toList().sortedByDescending { it.second.first }
            if (bySubject.isNotEmpty()) BentoCard {
                CardTitle(Icons.Outlined.BarChart, Purple500, "Desempenho por Matéria", "Média de acertos nos simulados por área de conhecimento")
                Spacer(Modifier.height(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    bySubject.forEach { (sub, v) ->
                        val g = when (sub) {
                            "Matemática" -> listOf(Color(0xFF3B82F6), ApexColors.Blue600); "Humanas" -> listOf(Purple500, Color(0xFF9333EA))
                            "Natureza" -> listOf(Emerald500, Emerald600); "Linguagens" -> listOf(Amber500, Amber600); else -> listOf(Color(0xFF64748B), Color(0xFF475569))
                        }
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Inner).border(1.dp, InnerBorder, RoundedCornerShape(12.dp)).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row {
                                Text(sub.uppercase(), fontSize = 10.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, color = ApexColors.Slate500, modifier = Modifier.weight(1f))
                                Text("${v.second}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate600)
                            }
                            Bar(v.second / 100f, Brush.horizontalGradient(g), 8)
                            Text("${v.first} simulado${if (v.first > 1) "s" else ""}", fontSize = 10.sp, color = ApexColors.Slate400)
                        }
                    }
                }
            }

            BentoCard {
                val n = essays.size
                CardTitle(Icons.Outlined.Description, Color(0xFF3B82F6), "Todas as Redações", "$n redaç${if (n != 1) "ões" else "ão"} corrigida${if (n != 1) "s" else ""}") {
                    OutlineLinkButton("Nova Redação") { onNavigate("redacao") }
                }
                Spacer(Modifier.height(20.dp))
                if (essays.isEmpty()) {
                    Column(Modifier.fillMaxWidth().dashedBorder(Border).padding(vertical = 40.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Description, null, tint = if (ApexColors.isDarkNow) Color(0xFF475569) else Color(0xFFCBD5E1), modifier = Modifier.size(32.dp))
                        Text("Nenhuma redação enviada ainda", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate500, modifier = Modifier.padding(top = 8.dp))
                        Text("Envie sua primeira redação para receber a nota estimada pela IA", fontSize = 10.sp, color = ApexColors.Slate400, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    }
                } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    essays.forEach { e ->
                        val (fg, bg, bd) = when {
                            e.score >= 800 -> Triple(Emerald500, Color(0x33064E3B), Color(0x66064E3B))
                            e.score >= 600 -> Triple(Amber500, Color(0x33451A03), Color(0x66451A03))
                            else -> Triple(Red500, Color(0x33450A0A), Color(0x66450A0A))
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Inner).border(1.dp, InnerBorder, RoundedCornerShape(12.dp)).padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(e.score.toString(), fontSize = 18.sp, fontWeight = FontWeight.Black, color = fg, textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, bd, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp))
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate800, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.date, fontSize = 10.sp, color = ApexColors.Slate400, modifier = Modifier.padding(top = 2.dp))
                                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    e.comps.forEachIndexed { i, c ->
                                        Text("C${i + 1}: $c", fontSize = 10.sp, fontFamily = Mono, color = ApexColors.Slate500,
                                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(ApexColors.Slate100).padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, sub: String, icon: ImageVector, tint: Color, subColor: Color? = null) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Inner).border(1.dp, InnerBorder, RoundedCornerShape(12.dp)).padding(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 10.sp, fontFamily = Mono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400, modifier = Modifier.weight(1f))
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black, color = ApexColors.Slate800)
        Text(sub, fontSize = 10.sp, color = subColor ?: ApexColors.Slate500, fontWeight = if (subColor == null) FontWeight.Normal else FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
    }
}

private val DropShape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 0, bottomEndPercent = 55, bottomStartPercent = 50)

@Composable
private fun StreakCard(streak: Int, level: Int, title: String, xp: Int, next: Int, progress: Float) {
    val days = streak.coerceAtLeast(1)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 220.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFFD97706)))).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("NÍVEL $level — ${title.uppercase()}", fontSize = 10.sp, fontFamily = Mono, fontWeight = FontWeight.ExtraBold, color = Color(0xFFFFFBEB).copy(alpha = 0.8f), letterSpacing = 1.sp)
        Text("Foco Diário", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White)
        Box(Modifier.padding(vertical = 8.dp).size(144.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(140.dp).background(Brush.radialGradient(listOf(Color(0x59DC2626), Color.Transparent))))
            Box(Modifier.size(100.dp).background(Brush.radialGradient(listOf(Color(0x80FACC15), Color.Transparent))))
            Box(
                Modifier.size(96.dp).rotate(-45f).clip(DropShape).background(Color.White.copy(alpha = 0.10f)).border(2.dp, Color.White.copy(alpha = 0.5f), DropShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(48.dp).alpha(0.4f).clip(RoundedCornerShape(topStartPercent = 50, topEndPercent = 0, bottomEndPercent = 50, bottomStartPercent = 50))
                    .background(Brush.linearGradient(listOf(Color(0xFFEA580C), Color(0xFFFACC15)))))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(days.toString(), fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 38.sp,
                    style = LocalTextStyle.current.copy(shadow = Shadow(Color(0x8C000000), Offset(0f, 2f), 5f)))
                Text("DIAS", fontSize = 10.sp, fontFamily = Mono, fontWeight = FontWeight.Black, color = Color(0xFFFFFBEB), lineHeight = 11.sp)
            }
        }
        Text("$days dias de garra", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Complete simulados e redações para expandir seu fogo!", fontSize = 10.sp, color = Color(0xFFFFFBEB).copy(alpha = 0.9f), textAlign = TextAlign.Center,
            lineHeight = 16.sp, modifier = Modifier.fillMaxWidth(0.9f).padding(top = 4.dp))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
            Text("$xp XP", fontSize = 10.sp, fontFamily = Mono, color = Color(0xFFFEF3C7), modifier = Modifier.weight(1f))
            Text("$next XP", fontSize = 10.sp, fontFamily = Mono, color = Color(0xFFFEF3C7))
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(Color.White))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DicaCard(onNavigate: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF0F172A)).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("💡", fontSize = 20.sp); Spacer(Modifier.width(8.dp))
            Text("Dica da IA ApexEnem", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
        }
        Text("Com base no seu onboarding, percebemos que focar na Proposta de Intervenção ou redações adaptativas é a menor distância rumo à aprovação. Experimente agora:",
            fontSize = 12.sp, color = Color(0xFFCBD5E1), lineHeight = 19.sp, modifier = Modifier.padding(vertical = 16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DicaLi("🎯", "Próximo Passo Recomendado:", Color.White, "Corrija uma Redação enviando uma foto da sua folha manuscrita para simular o dia de prova.")
            DicaLi("🪄", "Praticar:", Color.White, "Gere 3 questões mágicas focadas nas matérias mais desafiadoras selecionadas.")
            DicaLi("🐐", "Duolingo do ENEM:", Color(0xFF34D399), "Pratique nas trilhas de micro-desafios gamificados da nossa nova Arena de Aprendizado.")
        }
        HorizontalDivider(color = Color(0xFF1E293B), modifier = Modifier.padding(top = 24.dp))
        FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DicaBtn("Mágica de Questões", Color(0xFF1E293B), Color(0xFF334155)) { onNavigate("perguntas") }
            DicaBtn("🐐 Jogar Arena", Emerald600, null) { onNavigate("aprendizado") }
            DicaBtn("Fazer Simulado", ApexColors.Blue600, null) { onNavigate("simulado") }
        }
    }
}

@Composable
private fun DicaLi(emoji: String, bold: String, boldColor: Color, text: String) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xCC1E293B)).border(1.dp, Color(0x99334155), RoundedCornerShape(12.dp)).padding(10.dp)) {
        Text(emoji, fontSize = 12.sp); Spacer(Modifier.width(8.dp))
        Text(buildAnnotatedString {
            pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)); append(bold); pop(); append(" $text")
        }, fontSize = 12.sp, color = Color.White, lineHeight = 17.sp)
    }
}

@Composable
private fun DicaBtn(text: String, bg: Color, border: Color?, onClick: () -> Unit) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(bg)
            .then(if (border != null) Modifier.border(1.dp, border, RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
private fun AchTile(a: Ach, unlocked: Boolean, modifier: Modifier) {
    Column(
        modifier.alpha(if (unlocked) 1f else 0.4f).clip(RoundedCornerShape(12.dp))
            .background(if (unlocked) Inner else if (ApexColors.isDarkNow) Color(0x4D1E293B) else Color(0x80F1F5F9))
            .border(1.dp, if (unlocked) InnerBorder else InnerBorder.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(if (unlocked) a.icon else "🔒", fontSize = 20.sp)
        Text(a.title, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = ApexColors.Slate600, textAlign = TextAlign.Center, lineHeight = 12.sp)
        Text(a.desc, fontSize = 10.sp, color = if (ApexColors.isDarkNow) Color(0xFF64748B) else Color(0xFF94A3B8), textAlign = TextAlign.Center, lineHeight = 12.sp)
    }
}

@Composable
private fun Bar(p: Float, brush: Brush, h: Int) {
    Box(Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(50)).background(ApexColors.Slate100)) {
        Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(brush))
    }
}

@Composable
private fun LineChart(scores: List<Int>) {
    val line = linkColor
    val grid = ApexColors.Slate400
    Canvas(Modifier.fillMaxSize()) {
        val sx = size.width / 500f; val sy = size.height / 160f
        listOf(30f, 65f, 100f).forEach { y ->
            drawLine(grid.copy(alpha = 0.15f), Offset(30 * sx, y * sy), Offset(480 * sx, y * sy), 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        drawLine(grid.copy(alpha = 0.3f), Offset(30 * sx, 135 * sy), Offset(480 * sx, 135 * sy), 1f)
        val n = scores.size
        val pts = scores.mapIndexed { i, s -> Offset((40 + i * 410f / (n - 1).coerceAtLeast(1)) * sx, (135 - ((s - 100) / 900f) * 115) * sy) }
        val path = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        val fill = Path().apply { addPath(path); lineTo(pts.last().x, 135 * sy); lineTo(pts.first().x, 135 * sy); close() }
        drawPath(fill, Brush.verticalGradient(listOf(Color(0x2E3B82F6), Color.Transparent)))
        drawPath(path, line, style = Stroke(3.2f * sx, cap = StrokeCap.Round))
        pts.forEach { drawCircle(line, 5f * sx, it) }
    }
}

@Composable
internal fun Radar(values: List<Int>) {
    val ring = if (ApexColors.isDarkNow) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    val c = if (ApexColors.isDarkNow) ApexColors.Blue400 else Color(0xFF3B82F6)
    val labels = listOf("Norma Culta", "Compreensão", "Argumentação", "Linguagem", "Intervenção")
    val lblColor = ApexColors.Slate500
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.size(260.dp, 245.dp)) {
        val k = size.width / 260f; val cx = 130 * k; val cy = 118 * k; val r = 75 * k
        fun pt(i: Int, rr: Float): Offset { val a = i * 2 * PI / 5 - PI / 2; return Offset(cx + rr * cos(a).toFloat(), cy + rr * sin(a).toFloat()) }
        listOf(1f, .75f, .5f, .25f).forEach { f ->
            drawPath(Path().apply { (0..4).forEach { i -> val p = pt(i, r * f); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }, ring, style = Stroke(1f * k))
        }
        (0..4).forEach { drawLine(ring, Offset(cx, cy), pt(it, r), 1.2f * k) }
        val poly = Path().apply { values.forEachIndexed { i, v -> val p = pt(i, v / 200f * r); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
        drawPath(poly, c.copy(alpha = 0.15f)); drawPath(poly, c, style = Stroke(2.5f * k))
        values.forEachIndexed { i, v -> drawCircle(c, 4f * k, pt(i, v / 200f * r)) }
        val pos = listOf(
            Offset(cx, cy - r - 12 * k) to 0, Offset(cx + r + 14 * k, cy - 18 * k) to -1, Offset(cx + r - 14 * k, cy + r + 10 * k) to -1,
            Offset(cx - r + 14 * k, cy + r + 10 * k) to 1, Offset(cx - r - 14 * k, cy - 18 * k) to 1,
        )
        pos.forEachIndexed { i, (o, anchor) ->
            val t = measurer.measure("${labels[i]} (${values[i]})", TextStyle(fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.SemiBold, color = lblColor))
            val x = when (anchor) { 0 -> o.x - t.size.width / 2; -1 -> o.x; else -> o.x - t.size.width }
            drawText(t, topLeft = Offset(x.coerceIn(0f, (size.width - t.size.width).coerceAtLeast(0f)), o.y - t.size.height))
        }
    }
}

@Composable
internal fun TriWidget(tri: Map<String, Pair<Int?, Int>>) {
    BentoCard(pad = 20) {
        CardTitle(Icons.Outlined.TrackChanges, Color(0xFF3B82F6), "Nota TRI", null) { Badge("Escala ENEM", linkColor, if (ApexColors.isDarkNow) Color(0x66172554) else Color(0xFFEFF6FF)) }
        Spacer(Modifier.height(16.dp))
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
        Text(name.uppercase(), fontSize = 9.sp, color = ApexColors.Slate400, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.Bold)
        Text(score?.toString() ?: "—", fontSize = 18.sp, fontWeight = FontWeight.Black, color = color)
        Text(if (score == null) "$n/3 respostas" else com.apexenem.android.data.Tri.label(score) + " · $n resp.", fontSize = 9.sp, color = color)
    }
}

data class EssayItem(val title: String, val score: Int, val date: String, val comps: List<Int>)
data class LogItem(val type: String, val title: String, val desc: String, val date: String)
data class DashData(
    val name: String?, val target: Int?, val streak: Int, val longestStreak: Int, val xp: Int,
    val essays: List<EssayItem>, val simulados: List<Pair<String, Int>>, val logs: List<LogItem>,
    val tri: Map<String, Pair<Int?, Int>> = emptyMap(), val avatar: String? = null, val questions: Int = 0,
)

internal suspend fun loadDashboard(): DashData = kotlinx.coroutines.coroutineScope {
    val B = com.apexenem.android.data.Backend
    val uid = B.userId() ?: throw Exception("Sessão inválida. Entre novamente.")
    val prof = async { runCatching { B.sbSelect("profiles", "id=eq.$uid&select=*").firstOrNull() }.getOrNull() }
    val ess = async { runCatching { B.sbSelect("essay_corrections", "user_id=eq.$uid&select=title,score,date,competencies&order=created_at.desc") }.getOrElse { kotlinx.serialization.json.JsonArray(emptyList()) } }
    val sims = async { runCatching { B.sbSelect("simulado_history", "user_id=eq.$uid&select=subject,scorePercent&order=created_at.desc") }.getOrElse { kotlinx.serialization.json.JsonArray(emptyList()) } }
    val logs = async { runCatching { B.sbSelect("activity_logs", "user_id=eq.$uid&select=type,title,description,date&order=created_at.desc&limit=10") }.getOrElse { kotlinx.serialization.json.JsonArray(emptyList()) } }
    val tri = async { com.apexenem.android.data.Tri.profile() }
    val qs = async { runCatching { B.sbSelect("question_responses", "user_id=eq.$uid&select=id").size }.getOrDefault(0) }
    val p = prof.await()
    DashData(
        name = p.str("name"), target = p.int("target_score"),
        streak = p.int("streak") ?: 1, longestStreak = p.int("longest_streak") ?: 0, xp = p.int("total_xp") ?: 0,
        essays = ess.await().map { e -> EssayItem(e.str("title") ?: "Redação", e.int("score") ?: 0, e.str("date") ?: "", e.arr("competencies").map { it.int("score") ?: 0 }) },
        simulados = sims.await().map { (it.str("subject") ?: "Geral") to (it.int("scorePercent") ?: 0) },
        tri = tri.await(), avatar = p.str("avatar"), questions = qs.await(),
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

internal fun levelTitle(l: Int) = when {
    l <= 2 -> "Calouro"; l <= 5 -> "Estudante"; l <= 8 -> "Disciplinado"; l <= 12 -> "Experiente"
    l <= 15 -> "Mestre"; l <= 18 -> "Lenda"; else -> "Apex Master"
}

private fun saudacao(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when { h < 12 -> "Bom dia"; h < 18 -> "Boa tarde"; else -> "Boa noite" }
}
