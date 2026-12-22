package com.apexenem.android.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ApexMono
import com.apexenem.android.ui.theme.ThemeMode
import com.apexenem.android.ui.theme.ThemePrefs
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** Mesmos códigos gravados pelo site em profiles.serie. */
private val SERIES = listOf(
    "9_fundamental" to "9º Ano Ensino Fundamental", "1_medio" to "1º Ano Ensino Médio", "2_medio" to "2º Ano Ensino Médio",
    "3_medio" to "3º Ano Ensino Médio", "cursinho" to "Pré-Vestibular / Cursinho", "outro" to "Outro perfil de estudante",
)
/** Tabelas apagadas por "Reiniciar Conta" (src/lib/supabase.ts). */
private val RESET_TABLES = listOf("essay_corrections", "simulado_history", "activity_logs", "question_responses")
private val MATERIAS = listOf("Matemática", "Natureza", "Humanas", "Linguagens", "Redação")

private data class Conta(val nome: String, val serie: String?, val meta: Int, val dificeis: List<String>, val avatar: String?)

/** Configurações da Conta (ConfiguracoesView.tsx). */
@Composable
fun ConfiguracoesScreen(userEmail: String, onBack: () -> Unit, onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dk = ApexColors.isDarkNow
    var conta by remember { mutableStateOf<Conta?>(null) }
    var editing by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var confirmOut by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    suspend fun load() {
        val uid = Backend.userId() ?: return
        runCatching { Backend.sbSelect("profiles", "id=eq.$uid&select=name,serie,target_score,hard_subjects,avatar").firstOrNull() }
            .onSuccess { p ->
                conta = Conta(p.str("name") ?: "Estudante", p.str("serie"), p.int("target_score") ?: 750,
                    p.arr("hard_subjects").mapNotNull { (it as? JsonPrimitive)?.contentOrNull }, p.str("avatar"))
            }.onFailure { err = it.message }
    }
    LaunchedEffect(Unit) { load() }

    WebPage {
        WebBackHeader("Configurações da Conta", "Gerencie suas preferências de perfil educacional, alterne o modo escuro ou reinicie seu progresso acadêmico.", onBack)
        msg?.let { Aviso(it, Color(0xFF059669)) }
        err?.let { Aviso(it, W.red) }

        // Bloco 1: perfil do estudante
        WebCard(padding = 24.dp, gap = 16.dp) {
            CardHead(Icons.Outlined.Person, W.blue, if (editing) "Editar Perfil Estudantil" else "Perfil do Estudante") {
                if (!editing && conta != null) SmallPill("✏ Editar Perfil", W.link, if (dk) Color(0x33172554) else Color(0xFFEFF6FF)) { editing = true; msg = null; err = null }
            }
            val c = conta
            when {
                c == null -> if (err == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = W.blue, trackColor = W.track)
                editing -> EditarPerfil(c, onCancel = { editing = false }, onError = { err = it }, onSaved = { conta = it; editing = false; msg = "Perfil atualizado" })
                else -> VerPerfil(c, userEmail)
            }
        }

        // Bloco 2: aparência
        WebCard(padding = 24.dp, gap = 16.dp) {
            CardHead(Icons.Outlined.LightMode, W.amber, "Aparência e Design")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Modo de Visualização Escuro", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.title)
                Text("Inverta a iluminação da interface para poupar a vista em estudos noturnos.", fontSize = 11.sp, color = W.faint, lineHeight = 16.sp)
            }
            val fg = if (dk) Color(0xFF78350F) else W.blue
            Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (dk) Color(0xFFFFFBEB) else Color(0xFFEFF6FF))
                .border(1.dp, if (dk) Color(0xFFFDE68A) else Color(0xFFBFDBFE), RoundedCornerShape(12.dp))
                .clickable { ThemePrefs.mode = if (dk) ThemeMode.Light else ThemeMode.Dark }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (dk) Icons.Outlined.LightMode else Icons.Outlined.DarkMode, null, tint = if (dk) Color(0xFFD97706) else W.blue, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp)); Text(if (dk) "Modo Claro" else "Modo Escuro", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg)
            }
        }

        IconeENotificacoes()

        DoisFatores()
        TrocarSenha(onMsg = { msg = it; err = null }, onErr = { err = it; msg = null })

        // Zona de perigo
        WebCard(padding = 24.dp, gap = 16.dp, borderColor = if (dk) Color(0x66450A0A) else Color(0xFFFEE2E2)) {
            CardHead(Icons.Outlined.GppMaybe, if (dk) Color(0xFFF87171) else W.red, "Zona de Perigo", titleColor = if (dk) Color(0xFFF87171) else W.red)
            Text("As seguintes ações são destrutivas e irreversíveis. Certifique-se dos comandos antes de clicar nos botões abaixo.", fontSize = 12.sp, color = W.muted, lineHeight = 19.sp)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionBtn("Baixar meus dados (LGPD Art. 18)", null, if (dk) Color(0xFF60A5FA) else Color(0xFF1D4ED8), Color.Transparent, if (dk) Color(0xFF1E3A8A) else Color(0xFFBFDBFE)) {
                    scope.launch {
                        runCatching {
                            val f = java.io.File(ctx.cacheDir, "apexenem-meus-dados.json").apply { writeText(Backend.apiGetText("/api/user-data-export")) }
                            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json")
                                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Baixar meus dados"))
                        }.onFailure { err = "Não foi possível exportar agora. Tente novamente em instantes." }
                    }
                }
                ActionBtn("Reiniciar Conta para o Zero", Icons.Outlined.Delete, if (dk) Color(0xFFF87171) else Color(0xFFB91C1C), Color.Transparent, if (dk) Color(0x99450A0A) else Color(0xFFFECACA)) { showReset = true }
                ActionBtn("Sair da Plataforma", Icons.Outlined.Logout, if (dk) Color(0xFFE2E8F0) else Color(0xFF334155), if (dk) Color(0xFF0F172A) else Color(0xFFF1F5F9), if (dk) Color(0xFF334155) else Color(0xFFCBD5E1)) { confirmOut = true }
                ActionBtn("Excluir Minha Conta Permanentemente", Icons.Outlined.Delete, Color.White, W.red, W.red) { showDelete = true }
            }
        }

        // Políticas: exigidas pela Play Store dentro do app
        WebCard(padding = 24.dp, gap = 4.dp) {
            CardHead(Icons.Outlined.Description, W.blue, "Sobre e políticas")
            listOf("Termos de Uso" to "/termos", "Política de Privacidade" to "/privacidade", "Política de Cookies" to "/cookies",
                "Sobre o ApexEnem" to "/sobre", "Contato" to "/contato", "Denunciar conteúdo" to "/denunciar").forEach { (l, p) ->
                Text(l, color = W.link, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .clickable { ctx.openUrl("https://www.apexenem.com.br$p") }.padding(vertical = 10.dp))
            }
            Text("Versão ${com.apexenem.android.BuildConfig.VERSION_NAME}", fontSize = 10.sp, fontFamily = ApexMono, color = W.faint)
        }
    }

    if (confirmOut) AlertDialog(onDismissRequest = { confirmOut = false }, text = { Text("Deseja realmente sair da Plataforma ApexEnem?") },
        confirmButton = { TextButton({ confirmOut = false; onLogout() }) { Text("Sair", color = W.red) } },
        dismissButton = { TextButton({ confirmOut = false }) { Text("Cancelar") } })
    if (showReset) ReiniciarDialog(userEmail) { done -> showReset = false; if (done) { msg = "Conta reiniciada! Seus dados de estudo foram apagados."; err = null } }
    if (showDelete) ExcluirDialog(userEmail, onClose = { showDelete = false }, onDeleted = { showDelete = false; onLogout() })
}

@Composable
private fun Aviso(text: String, color: Color) =
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.1f)).padding(12.dp))

@Composable
private fun CardHead(icon: ImageVector, tint: Color, title: String, titleColor: Color = W.title, trailing: (@Composable () -> Unit)? = null) {
    Column {
        Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Black, color = titleColor, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Spacer(Modifier.height(12.dp)); HorizontalDivider(color = W.border)
    }
}

@Composable
private fun SmallPill(text: String, fg: Color, bg: Color, onClick: () -> Unit) =
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bg).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp))

@Composable
private fun ActionBtn(text: String, icon: ImageVector?, fg: Color, bg: Color, border: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).border(1.dp, border, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg, textAlign = TextAlign.Center)
    }
}

@Composable
private fun AvatarBox(url: String?, size: Int) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(W.track).border(1.dp, W.border, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        if (url != null) coil.compose.AsyncImage(url, "Foto de perfil", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Outlined.Person, null, tint = W.faint, modifier = Modifier.size(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VerPerfil(c: Conta, email: String) {
    val dk = ApexColors.isDarkNow
    Row(verticalAlignment = Alignment.CenterVertically) {
        AvatarBox(c.avatar, 56); Spacer(Modifier.width(16.dp))
        Column { Text(c.nome, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title); Text(email, fontSize = 11.sp, color = W.faint) }
    }
    HorizontalDivider(color = W.border)
    listOf(
        Triple("Nome Completo", c.nome, W.title), Triple("E-mail Cadastrado", email, W.title),
        Triple("Série / Ano Escolar", SERIES.firstOrNull { it.first == c.serie }?.second ?: "Não especificado", W.title),
        Triple("Meta de Nota ENEM", "${c.meta} pontos", W.link),
    ).forEach { (l, v, col) ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(l, fontSize = 12.sp, fontFamily = ApexMono, color = W.faint); Text(v, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = col)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("SEUS DESAFIOS DE ESTUDOS:", fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = Color(0xFF777587), letterSpacing = 0.5.sp)
        if (c.dificeis.isEmpty()) Text("Nenhuma matéria desafiadora configurada.", fontSize = 12.sp, fontStyle = FontStyle.Italic, color = W.faint)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            c.dificeis.forEach {
                Text("⚠ $it", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (dk) Color(0xFFF87171) else W.red,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (dk) Color(0x40450A0A) else Color(0xFFFEF2F2))
                        .border(1.dp, if (dk) Color(0x66450A0A) else Color(0xFFFEE2E2), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
private fun EditarPerfil(c: Conta, onCancel: () -> Unit, onError: (String?) -> Unit, onSaved: (Conta) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dk = ApexColors.isDarkNow
    var nome by remember { mutableStateOf(c.nome) }
    var serie by remember { mutableStateOf(c.serie ?: "3_medio") }
    var meta by remember { mutableFloatStateOf(c.meta.coerceIn(600, 1000).toFloat()) }
    var dificeis by remember { mutableStateOf(c.dificeis) }
    var avatar by remember { mutableStateOf(c.avatar) }
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching { uploadAvatar(ctx, uri) }.onSuccess { avatar = it; onError(null) }.onFailure { onError("Não foi possível enviar sua foto agora. Tente de novo em alguns minutos.") }
            busy = false
        }
    }
    val label: @Composable (String) -> Unit = { Text(it, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = W.muted) }

    label("Foto de Perfil")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AvatarBox(avatar, 64); Spacer(Modifier.width(8.dp))
        SmallPill(if (busy) "Aguarde…" else if (avatar != null) "Trocar" else "Upload", W.link, if (dk) Color(0x33172554) else Color(0xFFEFF6FF)) {
            if (!busy) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (avatar != null) SmallPill("Remover", if (dk) Color(0xFFF87171) else Color(0xFFB91C1C), if (dk) Color(0x33450A0A) else Color(0xFFFEF2F2)) { avatar = null }
    }
    label("Nome Completo")
    WebInput(nome, { nome = it.take(80) }, "Seu nome")
    label("Ano Escolar / Série")
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.field).border(1.dp, W.border, RoundedCornerShape(12.dp)).clickable { menu = true }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(SERIES.firstOrNull { it.first == serie }?.second ?: "Não especificado", fontSize = 14.sp, color = W.title, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.ExpandMore, null, tint = W.faint, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(menu, { menu = false }, containerColor = W.card) { SERIES.forEach { (k, l) -> DropdownMenuItem({ Text(l, fontSize = 13.sp, color = W.title) }, { serie = k; menu = false }) } }
    }
    Row { Box(Modifier.weight(1f)) { label("Meta de Nota ENEM") }; Text("${meta.toInt()} pontos", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = W.link) }
    Column {
        Slider(meta, { meta = (it / 10).toInt() * 10f }, valueRange = 600f..1000f, colors = SliderDefaults.colors(thumbColor = W.blue, activeTrackColor = W.blue, inactiveTrackColor = W.track))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { listOf("600 pto", "Meta Ideal", "1000 Apex Enem").forEach { Text(it, fontSize = 10.sp, color = W.faint) } }
    }
    label("Suas Disciplinas mais Desafiadoras")
    MATERIAS.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { m ->
                val on = m in dificeis
                Text((if (on) "⚠ " else "") + m, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    color = if (on) (if (dk) Color(0xFFF87171) else Color(0xFFB91C1C)) else W.body,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) (if (dk) Color(0x33450A0A) else Color(0xFFFEF2F2)) else W.field)
                        .border(1.dp, if (on) (if (dk) Color(0xFF7F1D1D) else Color(0xFFFECACA)) else W.border, RoundedCornerShape(12.dp))
                        .clickable { dificeis = if (on) dificeis - m else dificeis + m }.padding(vertical = 10.dp))
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    HorizontalDivider(color = W.border)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
        DlgBtn("Cancelar", W.muted, Color.Transparent, true, onCancel)
        DlgBtn(if (busy) "Salvando…" else "✓ Salvar Alterações", Color.White, Color(0xFF059669), !busy) {
            if (nome.isBlank()) { onError("Por favor, informe seu nome."); return@DlgBtn }
            busy = true
            scope.launch {
                runCatching {
                    val uid = Backend.userId() ?: throw Exception("Sessão expirada. Entre novamente.")
                    // JsonObject direto: avatar precisa ir como null para ser removido
                    Backend.sbPatch("profiles", "id=eq.$uid", JsonObject(mapOf(
                        "name" to JsonPrimitive(nome.trim()), "serie" to JsonPrimitive(serie), "target_score" to JsonPrimitive(meta.toInt()),
                        "hard_subjects" to JsonArray(dificeis.map { JsonPrimitive(it) }), "avatar" to JsonPrimitive(avatar),
                    )))
                }.onSuccess { onError(null); onSaved(Conta(nome.trim(), serie, meta.toInt(), dificeis, avatar)) }.onFailure { onError(it.message) }
                busy = false
            }
        }
    }
}

@Composable
private fun DlgBtn(text: String, fg: Color, bg: Color, enabled: Boolean, onClick: () -> Unit) =
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg.copy(alpha = if (enabled) 1f else 0.6f),
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(bg.copy(alpha = bg.alpha * if (enabled) 1f else 0.5f)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp))

/** 2FA: mostra o estado real da conta; o cadastro (QR) é feito no site. */
@Composable
private fun DoisFatores() {
    val ctx = LocalContext.current
    val dk = ApexColors.isDarkNow
    val ativo by produceState<Boolean?>(null) {
        value = runCatching { Backend.authUser().arr("factors").any { it.str("status") == "verified" } }.getOrDefault(false)
    }
    WebCard(padding = 20.dp, radius = 16.dp, gap = 16.dp) {
        Row {
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (dk) Color(0x4D172554) else Color(0xFFEFF6FF)).padding(8.dp)) {
                Icon(if (ativo == true) Icons.Outlined.VerifiedUser else Icons.Outlined.Shield, null, tint = W.link, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Autenticação em duas etapas (2FA)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title)
                Text("Protege sua conta mesmo se a senha vazar. Use um app autenticador (Google Authenticator, Authy, 1Password, Bitwarden).", fontSize = 11.sp, color = W.muted, lineHeight = 16.sp)
            }
        }
        when (ativo) {
            null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = W.blue, trackColor = W.track)
            true -> Aviso("2FA ativa", Color(0xFF059669))
            false -> WebOutlineButton("Ativar 2FA pelo site", Modifier.fillMaxWidth(), W.link) { ctx.openUrl("https://www.apexenem.com.br/") }
        }
    }
}

@Composable
private fun TrocarSenha(onMsg: (String) -> Unit, onErr: (String) -> Unit) {
    var senha by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    WebCard(padding = 24.dp, gap = 16.dp) {
        CardHead(Icons.Outlined.Key, W.blue, "Alterar senha")
        WebInput(senha, { senha = it }, "Nova senha (mínimo 8 caracteres)", visual = PasswordVisualTransformation())
        WebPrimaryButton(if (busy) "Salvando…" else "Alterar senha", enabled = senha.length >= 8 && !busy, uppercase = false) {
            busy = true
            scope.launch {
                runCatching { Backend.authUpdate(buildJsonObject { put("password", senha) }) }
                    .onSuccess { senha = ""; onMsg("Senha alterada") }.onFailure { onErr(it.message ?: "Não foi possível alterar a senha.") }
                busy = false
            }
        }
    }
}

@Composable
private fun DangerDialog(icon: ImageVector, accent: Color, title: String, subtitle: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose) {
        WebCard(padding = 24.dp, radius = 16.dp, gap = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.15f)).padding(8.dp)) { Icon(icon, null, tint = accent, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(12.dp))
                Column { Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title); Text(subtitle, fontSize = 10.sp, color = W.faint) }
            }
            content()
        }
    }
}

/** Apaga redações, simulados e histórico (mesmas tabelas do handleClearLocalData do site). */
@Composable
private fun ReiniciarDialog(email: String, onClose: (done: Boolean) -> Unit) {
    var typed by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DangerDialog(Icons.Outlined.Warning, Color(0xFFD97706), "Reiniciar Conta", "Seus dados de estudo serão apagados", { if (!busy) onClose(false) }) {
        Text("Esta ação apaga todas as suas redações, o histórico de simulados e o registro de atividades. Não dá para desfazer.", fontSize = 12.sp, color = W.muted, lineHeight = 18.sp)
        Text("SEU E-MAIL CADASTRADO", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = W.muted)
        WebInput(typed, { typed = it }, email)
        err?.let { Text(it, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            DlgBtn("Cancelar", W.muted, Color.Transparent, !busy) { onClose(false) }
            DlgBtn(if (busy) "Apagando…" else "Reiniciar Conta", Color.White, W.amber, !busy) {
                if (!typed.trim().equals(email, true)) { err = "E-mail incorreto."; return@DlgBtn }
                busy = true; err = null
                scope.launch {
                    runCatching {
                        val uid = Backend.userId() ?: throw Exception("Sessão expirada. Faça login novamente.")
                        RESET_TABLES.forEach { Backend.sbDelete(it, "user_id=eq.$uid") }
                        Backend.sbDelete("ApexEnem_progress", "email=eq.${java.net.URLEncoder.encode(email.lowercase(), "UTF-8")}")
                    }.onSuccess { onClose(true) }.onFailure { err = it.message }
                    busy = false
                }
            }
        }
    }
}

@Composable
private fun ExcluirDialog(email: String, onClose: () -> Unit, onDeleted: () -> Unit) {
    var step by remember { mutableIntStateOf(1) }
    var typed by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DangerDialog(Icons.Outlined.Delete, W.red, "Excluir Conta Permanentemente", "Passo $step de 2", { if (!busy) onClose() }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (1..2).forEach { Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(50)).background(if (step >= it) Color(0xFFEF4444) else W.borderStrong)) }
        }
        Text(if (step == 1) "Confirme seu e-mail para iniciar o processo de exclusão."
            else "Última chance. Redações, simulados, progresso, moedas e perfil serão apagados para sempre. Digite EXCLUIR para confirmar.", fontSize = 12.sp, color = W.muted, lineHeight = 18.sp)
        WebInput(typed, { typed = it }, if (step == 1) email else "EXCLUIR")
        err?.let { Text(it, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFFEF4444)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            DlgBtn("Cancelar", W.muted, Color.Transparent, !busy, onClose)
            DlgBtn(if (busy) "Excluindo…" else if (step == 1) "Próximo" else "Excluir Permanentemente", Color.White, W.red, !busy) {
                err = null
                if (step == 1) {
                    if (typed.trim().equals(email, true)) { step = 2; typed = "" } else err = "E-mail incorreto."
                    return@DlgBtn
                }
                if (typed.trim().uppercase() != "EXCLUIR") { err = "Digite EXCLUIR para confirmar."; return@DlgBtn }
                busy = true
                scope.launch {
                    runCatching { Backend.apiPost("/api/delete-account", buildJsonObject { put("confirm", "APAGAR MINHA CONTA") }) }
                        .onSuccess { onDeleted() }.onFailure { err = it.message; busy = false }
                }
            }
        }
    }
}

private data class Plano(val id: String, val nome: String, val tag: String, val preco: Int, val icon: ImageVector, val itens: List<Pair<String, Boolean>>)

/** Textos e preços de src/config/plans.ts. */
private val PLANOS = listOf(
    Plano("free", "Free", "Para começar sem pagar nada", 0, Icons.Outlined.LocalFlorist, listOf(
        "Correção de redação por IA" to true, "Questões inéditas com IA" to true, "Simulados com questões reais do ENEM" to true,
        "Plano de estudos adaptativo" to true, "Pesquisa de repertórios" to true, "15 moedas por semana (renovadas toda semana)" to true,
        "Recarga com anúncios (+5 moedas por anúncio, até 100 por dia)" to true, "Sem anúncios" to false, "IA Professora (planos de aula)" to false, "Vídeos sem limite" to true)),
    Plano("pro", "PRO", "Sem anúncios e com muito mais IA", 10, Icons.Outlined.RocketLaunch, listOf(
        "Tudo do Free" to true, "Sem anúncios" to true, "600 moedas por mês" to true, "Vídeos sem limite" to true,
        "Ao esgotar a cota, recarga com anúncios (opcional)" to true, "IA Professora (planos de aula)" to false)),
    Plano("apex", "Apex", "Para quem quer o máximo da IA", 25, Icons.Outlined.WorkspacePremium, listOf(
        "Tudo do PRO" to true, "2000 moedas por mês" to true, "IA Professora: planos de aula personalizados" to true,
        "Prioridade no processamento da IA" to true, "Suporte prioritário" to true)),
)

/** Planos (PlansPage.tsx). Só informativo: vender assinatura digital dentro do app exige Google Play Billing. */
@Composable
fun PlanosScreen(onBack: () -> Unit) {
    val dk = ApexColors.isDarkNow
    LaunchedEffect(Unit) { Wallet.refresh() }
    WebPage {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ArrowBack, "Voltar", tint = W.muted, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
            Text("Voltar", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = W.muted)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(if (dk) Color(0x4D172554) else Color(0xFFEFF6FF)).border(1.dp, if (dk) Color(0x661E3A8A) else Color(0xFFBFDBFE), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = W.link, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                Text("Planos do ApexEnem", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = W.link)
            }
            Text("Comece grátis. Suba de nível quando quiser", fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.7).sp, textAlign = TextAlign.Center,
                color = W.title, modifier = Modifier.padding(top = 20.dp, bottom = 16.dp))
            Text("Todos os planos incluem a base completa de estudos. Os planos pagos removem anúncios e dão muito mais moedas de IA.", fontSize = 15.sp, lineHeight = 24.sp, color = W.muted, textAlign = TextAlign.Center)
            Text("Seu saldo: ${Wallet.coins ?: "—"} moedas", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.amber, modifier = Modifier.padding(top = 12.dp))
        }
        PLANOS.forEach { p -> PlanoCard(p) }
        Text("Assinaturas não são vendidas pelo app. Se você já assina, seu plano aparece aqui automaticamente.", fontSize = 12.sp, lineHeight = 19.sp, color = W.faint, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun PlanoCard(p: Plano) {
    val dk = ApexColors.isDarkNow
    val pop = p.id == "pro"
    val atual = Wallet.plan == p.id
    Box {
        WebCard(Modifier.padding(top = if (pop) 10.dp else 0.dp), padding = 24.dp, gap = 0.dp, borderColor = if (pop) (if (dk) Color(0xFF1D4ED8) else Color(0xFF93C5FD)) else W.border) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (dk) Color(0x66172554) else Color(0xFFDBEAFE)).padding(10.dp)) { Icon(p.icon, null, tint = W.link, modifier = Modifier.size(20.dp)) }
                Spacer(Modifier.width(12.dp))
                Column { Text(p.nome, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = W.title); Text(p.tag, fontSize = 11.sp, color = W.faint) }
            }
            Row(Modifier.padding(top = 16.dp, bottom = 24.dp), verticalAlignment = Alignment.Bottom) {
                Text(if (p.preco == 0) "Grátis" else "R$ ${p.preco},00", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = W.title, letterSpacing = (-0.7).sp)
                if (p.preco > 0) Text("/mês", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = W.faint, modifier = Modifier.padding(bottom = 4.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                p.itens.forEach { (t, ok) ->
                    Row {
                        Icon(if (ok) Icons.Outlined.Check else Icons.Outlined.Close, null, tint = if (ok) W.emerald else if (dk) Color(0xFF475569) else Color(0xFFCBD5E1), modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(t, fontSize = 14.sp, lineHeight = 20.sp, color = if (ok) W.body else W.faint, textDecoration = if (ok) null else TextDecoration.LineThrough)
                    }
                }
            }
            if (atual) Text("Seu plano atual", fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = if (dk) Color(0xFFE2E8F0) else Color(0xFF334155),
                modifier = Modifier.padding(top = 24.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (dk) Color(0xFF0F172A) else Color(0xFFF1F5F9)).padding(vertical = 12.dp))
        }
        if (pop) Text("MAIS POPULAR", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = 0.5.sp,
            modifier = Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(50)).background(W.blue).padding(horizontal = 12.dp, vertical = 2.dp))
    }
}

/** Cor de fundo do ícone do app e quais avisos o app manda. */
@Composable
private fun IconeENotificacoes() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var icon by remember { mutableStateOf(com.apexenem.android.data.IconSwitcher.choice(ctx)) }
    WebCard(padding = 24.dp, gap = 16.dp) {
        CardHead(Icons.Outlined.LightMode, W.blue, "Ícone do app")
        Text("Por padrão o ícone fica branco no modo claro e preto no modo escuro. A troca aparece ao sair do app.", fontSize = 11.sp, color = W.faint, lineHeight = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(com.apexenem.android.data.IconSwitcher.AUTO to "Automático", com.apexenem.android.data.IconSwitcher.LIGHT to "Branco", com.apexenem.android.data.IconSwitcher.DARK to "Preto").forEach { (k, label) ->
                val sel = icon == k
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).border(if (sel) 2.dp else 1.dp, if (sel) W.blue else W.border, RoundedCornerShape(12.dp))
                    .clickable { icon = k; com.apexenem.android.data.IconSwitcher.setChoice(ctx, k) }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val bg = when (k) { com.apexenem.android.data.IconSwitcher.LIGHT -> Color.White; com.apexenem.android.data.IconSwitcher.DARK -> Color.Black; else -> Color.Transparent }
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (k == com.apexenem.android.data.IconSwitcher.AUTO) Color.White else bg).border(1.dp, W.border, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        if (k == com.apexenem.android.data.IconSwitcher.AUTO) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(22.dp).background(Color.Black))
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.apexenem.android.R.drawable.logo_favicon), null, Modifier.size(28.dp))
                    }
                    Text(label, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) W.blue else W.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
    WebCard(padding = 24.dp, gap = 12.dp) {
        CardHead(Icons.Outlined.Notifications, W.amber, "Notificações")
        listOf(
            Triple(com.apexenem.android.data.Notify.CH_STREAK, "Lembrete de ofensiva", "À noite, se você ainda não estudou hoje"),
            Triple(com.apexenem.android.data.Notify.CH_SALAS, "Salas", "Quando um colega passa na sua frente"),
            Triple(com.apexenem.android.data.Notify.CH_ESSAY, "Correção de redação", "Quando a correção fica pronta"),
        ).forEach { (ch, t, d) ->
            var on by remember { mutableStateOf(com.apexenem.android.data.Notify.enabled(ctx, ch)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = W.title)
                    Text(d, fontSize = 11.sp, color = W.faint)
                }
                Switch(checked = on, onCheckedChange = { on = it; com.apexenem.android.data.Notify.setEnabled(ctx, ch, it) })
            }
        }
    }
}
