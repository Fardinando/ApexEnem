package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import com.apexenem.android.ui.theme.ThemeMode
import com.apexenem.android.ui.theme.ThemePrefs
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors

private val Amber500 = Color(0xFFF59E0B)
private val Emerald500 = Color(0xFF10B981)
private val Red500 = Color(0xFFEF4444)
private val Purple500 = Color(0xFFA855F7)
private val Indigo600 = Color(0xFF4F46E5)
private val Orange500 = Color(0xFFF97316)
private val Rose500 = Color(0xFFF43F5E)

@Composable
fun PerfilScreen(
    userName: String = "Estudante",
    userEmail: String = "",
    onLogout: () -> Unit,
) {
    val initials = userName.trim().split(" ").let {
        if (it.size == 1) it[0].take(2).uppercase()
        else (it.first().take(1) + it.last().take(1)).uppercase()
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(ApexColors.Slate50)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Avatar hero
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(ApexColors.Blue600, Indigo600))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(initials, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(Modifier.weight(1f)) {
                    Text(userName, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
                    Text(userEmail, fontSize = 11.sp, color = ApexColors.Slate500)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill("PLANO FREE", ApexColors.Blue600)
                        Pill("NÍVEL 3", Amber500)
                    }
                }
                Icon(Icons.Outlined.Edit, null, tint = ApexColors.Slate400)
            }
        }

        // Stats detalhadas grid
        SectionCard(icon = Icons.Outlined.TrendingUp, iconColor = Emerald500, title = "Estatísticas Detalhadas") {
            val stats = listOf(
                StatRow(Icons.Outlined.TrackChanges, "Total de Redações", "5", ApexColors.Blue600),
                StatRow(Icons.Outlined.Star, "Nota Média Redação", "820", Amber500),
                StatRow(Icons.Outlined.BarChart, "Simulados Feitos", "12", Purple500),
                StatRow(Icons.Outlined.TrackChanges, "Acerto Médio", "73%", Emerald500),
                StatRow(Icons.Outlined.Bolt, "Sequência Atual", "7 dias", Orange500),
                StatRow(Icons.Outlined.TrendingUp, "Total de XP", "420", ApexColors.Blue600),
                StatRow(Icons.Outlined.EmojiEvents, "Nível Atual", "Nv. 3", Indigo600),
                StatRow(Icons.Outlined.Shield, "Maior Sequência", "14 dias", Rose500),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                stats.forEach { s ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ApexColors.Slate50)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(s.icon, null, tint = s.color, modifier = Modifier.size(14.dp))
                            Text(s.label.uppercase(), fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = ApexColors.Slate500)
                        }
                        Text(s.value, fontSize = 13.sp, fontWeight = FontWeight.Black, color = s.color)
                    }
                }
            }
        }

        // Pontos Fortes & Melhorias
        SectionCard(icon = Icons.Outlined.BarChart, iconColor = ApexColors.Blue600, title = "Pontos Fortes & Melhorias") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.TrendingUp, null, tint = Emerald500, modifier = Modifier.size(12.dp))
                        Text("PONTOS FORTES (> 70%)", fontSize = 9.sp, color = Emerald500, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold)
                    }
                    StrengthBar("HUMANAS", 85, Emerald500, strong = true)
                    StrengthBar("MATEMÁTICA", 78, Emerald500, strong = true)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.TrendingDown, null, tint = Red500, modifier = Modifier.size(12.dp))
                        Text("MELHORIAS (< 50%)", fontSize = 9.sp, color = Red500, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold)
                    }
                    StrengthBar("NATUREZA", 42, Red500, strong = false)
                }
            }
        }

        // TRI por Matéria
        SectionCard(icon = Icons.Outlined.TrackChanges, iconColor = ApexColors.Blue600, title = "Nota TRI por Matéria", badge = "ESCALA ENEM (500±100)") {
            val tri = listOf(
                Triple("MATEMÁTICA", 580, Emerald500),
                Triple("HUMANAS", 620, Emerald500),
                Triple("NATUREZA", 480, Amber500),
                Triple("LINGUAGENS", 560, Emerald500),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tri.forEach { (name, score, color) ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ApexColors.Slate50)
                            .padding(12.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = ApexColors.Slate500)
                            Text("42 resp.", fontSize = 9.sp, color = ApexColors.Slate400)
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(ApexColors.Slate200)) {
                                val pct = ((score - 200) / 600f).coerceIn(0.05f, 1f)
                                Box(Modifier.fillMaxWidth(pct).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(color))
                            }
                            Text(score.toString(), fontSize = 14.sp, fontWeight = FontWeight.Black, color = color, modifier = Modifier.width(44.dp))
                        }
                        Text(if (score >= 550) "Bom" else "Em progresso", fontSize = 9.sp, color = color, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Aparência (tema)
        SectionCard(icon = Icons.Outlined.SettingsBrightness, iconColor = Indigo600, title = "Aparência", subtitle = "Modo claro, escuro ou seguir o sistema") {
            val options = listOf(
                Triple(ThemeMode.Light, "Claro", Icons.Outlined.LightMode),
                Triple(ThemeMode.Dark, "Escuro", Icons.Outlined.DarkMode),
                Triple(ThemeMode.System, "Sistema", Icons.Outlined.SettingsBrightness),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { (mode, label, icon) ->
                    val selected = ThemePrefs.mode == mode
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) ApexColors.Blue600.copy(alpha = 0.08f) else ApexColors.Slate50)
                            .border(1.dp, if (selected) ApexColors.Blue600 else ApexColors.Slate200, RoundedCornerShape(10.dp))
                            .clickable { ThemePrefs.mode = mode }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(icon, null, tint = if (selected) ApexColors.Blue600 else ApexColors.Slate500, modifier = Modifier.size(18.dp))
                        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (selected) ApexColors.Blue600 else ApexColors.Slate800, modifier = Modifier.weight(1f))
                        RadioButton(
                            selected = selected,
                            onClick = { ThemePrefs.mode = mode },
                            colors = RadioButtonDefaults.colors(selectedColor = ApexColors.Blue600, unselectedColor = ApexColors.Slate400),
                        )
                    }
                }
            }
        }

        // LGPD / Privacidade
        SectionCard(icon = Icons.Outlined.PrivacyTip, iconColor = Purple500, title = "Privacidade & LGPD", subtitle = "Lei 13.709/2018") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LgpdItem("Baixar meus dados (JSON)", "Exercer direito de portabilidade — Art. 18, V", Icons.Outlined.Shield)
                LgpdItem("Solicitar anonimização", "Dados mantidos sem identificação — Art. 16", Icons.Outlined.Lock)
                LgpdItem("Excluir conta", "Apaga conta e dados após 30 dias — Art. 18, VI", Icons.Outlined.PrivacyTip, danger = true)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFFEF3C7))
                        .border(1.dp, Color(0xFFFCD34D), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                ) {
                    Text(
                        "DPO: dpo@apexenem.com.br — solicitações atendidas em até 15 dias.",
                        fontSize = 10.sp, color = Color(0xFFB45309), lineHeight = 14.sp,
                    )
                }
            }
        }

        // Plano
        SectionCard(icon = Icons.Outlined.WorkspacePremium, iconColor = Amber500, title = "Plano", subtitle = "Upgrade pra ter mais moedas e remover anúncios") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ApexColors.Slate50)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("FREE (atual)", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = ApexColors.Slate500)
                        Text("50 moedas/semana · com anúncios", fontSize = 11.sp, color = ApexColors.Slate600)
                    }
                    Text("R\$ 0", fontSize = 15.sp, fontWeight = FontWeight.Black, color = ApexColors.Slate800)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(ApexColors.Blue600, Indigo600)))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("PRÓ", fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color(0xFFDBEAFE))
                        Text("500 moedas/semana · sem anúncios", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("R\$ 19", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text("/mês", fontSize = 9.sp, color = Color(0xFFDBEAFE))
                    }
                }
            }
        }

        // Logout
        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Red500),
            border = androidx.compose.foundation.BorderStroke(1.dp, Red500.copy(alpha = 0.3f)),
        ) {
            Icon(Icons.Outlined.Logout, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Sair da conta", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(24.dp))
    }
}

private data class StatRow(val icon: ImageVector, val label: String, val value: String, val color: Color)

@Composable
private fun Pill(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun StrengthBar(name: String, pct: Int, color: Color, strong: Boolean) {
    val bg = if (strong) Color(0xFFD1FAE5) else Color(0xFFFEE2E2)
    val border = color.copy(alpha = 0.3f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg.copy(alpha = 0.5f))
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = color)
            Text("$pct%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color)
        }
        Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(color.copy(alpha = 0.2f))) {
            Box(Modifier.fillMaxWidth(pct / 100f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(color))
        }
    }
}

@Composable
private fun LgpdItem(title: String, desc: String, icon: ImageVector, danger: Boolean = false) {
    val color = if (danger) Red500 else ApexColors.Slate800
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ApexColors.Slate50)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = if (danger) Red500 else Purple500, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
            Text(desc, fontSize = 10.sp, color = ApexColors.Slate500, lineHeight = 13.sp)
        }
    }
}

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
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(icon, null, tint = iconColor, modifier = Modifier.size(16.dp))
                    Column {
                        Text(title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
                        subtitle?.let { Text(it, fontSize = 9.sp, color = ApexColors.Slate400) }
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
