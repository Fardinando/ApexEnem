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
import com.apexenem.android.data.int
import com.apexenem.android.data.str
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope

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
    var d by remember { mutableStateOf<DashData?>(null) }
    var wallet by remember { mutableStateOf<Pair<String, Int>?>(null) }
    LaunchedEffect(Unit) {
        runCatching { d = loadDashboard() }
        runCatching {
            val w = com.apexenem.android.data.Backend.apiGet("/api/wallet").let { (it as kotlinx.serialization.json.JsonObject)["wallet"] }
            wallet = (w.str("plan") ?: "free") to (w.int("coins") ?: 0)
        }
    }
    var avatar by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var avatarErr by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(d) { if (avatar == null) avatar = d?.avatar }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) { uploading = true; avatarErr = null; scope.launch {
            runCatching { uploadAvatar(ctx, uri) }.onSuccess { avatar = it }.onFailure { avatarErr = "Falha ao enviar a foto: ${it.message}" }
            uploading = false
        } }
    }
    val essays = d?.essays.orEmpty(); val sims = d?.simulados.orEmpty()
    val avgEssay = if (essays.isEmpty()) 0 else essays.map { it.score }.average().toInt()
    val avgSim = if (sims.isEmpty()) 0 else sims.map { it.second }.average().toInt()
    val xp = d?.xp ?: 0
    val nivel = levelFromXp(xp).first
    val plan = wallet?.first ?: "free"
    val planName = when (plan) { "pro" -> "PRO"; "apex" -> "APEX"; else -> "FREE" }
    fun subjAvg(sub: String) = sims.filter { it.first == sub }.map { it.second }.let { if (it.isEmpty()) null else it.average().toInt() }
    val bySubject = listOf("Matemática", "Humanas", "Natureza", "Linguagens").mapNotNull { n -> subjAvg(n)?.let { n.uppercase() to it } }
    val initials = (d?.name ?: userName).trim().split(" ").let {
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
            colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
            border = androidx.compose.foundation.BorderStroke(1.dp, ApexColors.Slate200),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(ApexColors.Blue600, Indigo600)))
                        .clickable(enabled = !uploading) { picker.launch("image/*") },
                    contentAlignment = Alignment.Center,
                ) {
                    if (avatar != null) coil.compose.AsyncImage(model = avatar, contentDescription = "Foto de perfil",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Text(initials, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    if (uploading) CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text(d?.name ?: userName, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
                    Text(userEmail, fontSize = 11.sp, color = ApexColors.Slate500)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill("PLANO $planName", ApexColors.Blue600)
                        Pill("NÍVEL $nivel", Amber500)
                        wallet?.let { Pill("${it.second} MOEDAS", Emerald500) }
                    }
                }
                IconButton(onClick = { picker.launch("image/*") }) { Icon(Icons.Outlined.Edit, "Trocar foto", tint = ApexColors.Slate400) }
            }
            avatarErr?.let { Text(it, color = Red500, fontSize = 11.sp, modifier = Modifier.padding(start = 18.dp, bottom = 12.dp)) }
        }

        // Stats detalhadas grid
        SectionCard(icon = Icons.Outlined.TrendingUp, iconColor = Emerald500, title = "Estatísticas Detalhadas") {
            val stats = listOf(
                StatRow(Icons.Outlined.TrackChanges, "Total de Redações", "${essays.size}", ApexColors.Blue600),
                StatRow(Icons.Outlined.Star, "Nota Média Redação", "$avgEssay", Amber500),
                StatRow(Icons.Outlined.BarChart, "Simulados Feitos", "${sims.size}", Purple500),
                StatRow(Icons.Outlined.TrackChanges, "Acerto Médio", "$avgSim%", Emerald500),
                StatRow(Icons.Outlined.Bolt, "Sequência Atual", "${d?.streak ?: 0} dias", Orange500),
                StatRow(Icons.Outlined.TrendingUp, "Total de XP", "$xp", ApexColors.Blue600),
                StatRow(Icons.Outlined.EmojiEvents, "Nível Atual", "Nv. $nivel", Indigo600),
                StatRow(Icons.Outlined.Shield, "Maior Sequência", "${d?.longestStreak ?: 0} dias", Rose500),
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
                            Text(s.label.uppercase(), fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.Bold, color = ApexColors.Slate500)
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
                        Text("PONTOS FORTES (> 70%)", fontSize = 9.sp, color = Emerald500, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold)
                    }
                    bySubject.filter { it.second > 70 }.forEach { StrengthBar(it.first, it.second, Emerald500, strong = true) }
                    if (bySubject.none { it.second > 70 }) Text("Faça simulados por matéria para descobrir.", fontSize = 10.sp, color = ApexColors.Slate400)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.TrendingDown, null, tint = Red500, modifier = Modifier.size(12.dp))
                        Text("MELHORIAS (< 50%)", fontSize = 9.sp, color = Red500, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold)
                    }
                    bySubject.filter { it.second < 50 }.forEach { StrengthBar(it.first, it.second, Red500, strong = false) }
                    if (bySubject.none { it.second < 50 }) Text("Nenhuma matéria abaixo de 50%.", fontSize = 10.sp, color = ApexColors.Slate400)
                }
            }
        }

        d?.let { TriWidget(it.tri) }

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
        SectionCard(icon = Icons.Outlined.WorkspacePremium, iconColor = Amber500, title = "Plano", subtitle = "Moedas e benefícios de cada plano") {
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
                        Text(if (plan == "free") "FREE (atual)" else "FREE", fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.Bold, color = ApexColors.Slate500)
                        Text("15 moedas/semana · +5 por anúncio", fontSize = 11.sp, color = ApexColors.Slate600)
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
                        Text(if (plan == "pro") "PRO (atual)" else "PRO", fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.Bold, color = Color(0xFFDBEAFE))
                        Text("600 moedas/mês · sem anúncios", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("R\$ 10", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White)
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
        Text(text, fontSize = 9.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.Bold, color = color)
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
            Text(name, fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.Bold, color = color)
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
                        Text(it, fontSize = 9.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.Bold, color = ApexColors.Blue600)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}


/** Reduz para 512px, JPEG, envia ao bucket avatars e grava profiles.avatar (igual uploadAvatar do web). */
private suspend fun uploadAvatar(ctx: android.content.Context, uri: android.net.Uri): String {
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
