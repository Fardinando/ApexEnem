package com.apexenem.android.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ThemeMode
import com.apexenem.android.ui.theme.ThemePrefs
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private val SERIES = listOf("1º ano EM", "2º ano EM", "3º ano EM", "Cursinho", "Já concluí o EM")

/** Configurações da conta (ConfiguracoesView.tsx): perfil, senha, tema, LGPD (export/exclusão), sair. */
@Composable
fun ConfiguracoesScreen(onBack: () -> Unit, onLogout: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var nome by remember { mutableStateOf("") }
    var serie by remember { mutableStateOf("") }
    var meta by remember { mutableStateOf("") }
    var senha by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var confirmText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val uid = Backend.userId() ?: return@LaunchedEffect
        runCatching { Backend.sbSelect("profiles", "id=eq.$uid&select=name,serie,target_score").firstOrNull() }.getOrNull()?.let {
            nome = it.str("name") ?: ""; serie = it.str("serie") ?: ""; meta = it.int("target_score")?.toString() ?: ""
        }
    }

    Column(Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Configurações", "Conta, aparência e privacidade", onBack)
        msg?.let { Text(it, color = EmeraldDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        ErrorText(err)

        ApexCard {
            Text("Perfil", fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            OutlinedTextField(nome, { nome = it.take(80) }, label = { Text("Nome completo") }, modifier = Modifier.fillMaxWidth())
            Text("Ano escolar / série", fontSize = 11.sp, color = ApexColors.Slate500)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SERIES.forEach { s -> FilterChip(serie == s, { serie = s }, label = { Text(s, fontSize = 11.sp) }) }
            }
            OutlinedTextField(meta, { meta = it.filter(Char::isDigit).take(4) }, label = { Text("Meta de nota no ENEM") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            PrimaryButton("SALVAR PERFIL", loading = busy) {
                busy = true; msg = null; err = null
                scope.launch {
                    runCatching {
                        val uid = Backend.userId()!!
                        Backend.sbPatch("profiles", "id=eq.$uid", buildJsonObject {
                            put("name", nome.trim().ifBlank { "Estudante" }); put("serie", serie)
                            meta.toIntOrNull()?.let { put("target_score", it.coerceIn(0, 1000)) }
                        })
                    }.onSuccess { msg = "Perfil atualizado." }.onFailure { err = it.message }
                    busy = false
                }
            }
        }

        ApexCard {
            Text("Aparência", fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(ThemeMode.Light to "Claro", ThemeMode.Dark to "Escuro", ThemeMode.System to "Sistema").forEach { (m, l) ->
                    FilterChip(ThemePrefs.mode == m, { ThemePrefs.mode = m }, label = { Text(l) })
                }
            }
        }

        ApexCard {
            Text("Segurança", fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            OutlinedTextField(senha, { senha = it }, label = { Text("Nova senha (mín. 8)") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            PrimaryButton("ALTERAR SENHA", loading = busy, enabled = senha.length >= 8, color = Indigo) {
                busy = true; msg = null; err = null
                scope.launch {
                    runCatching { Backend.authUpdate(buildJsonObject { put("password", senha) }) }
                        .onSuccess { msg = "Senha alterada."; senha = "" }.onFailure { err = it.message }
                    busy = false
                }
            }
        }

        ApexCard {
            Text("Privacidade (LGPD)", fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            OutlinedButton(onClick = {
                scope.launch {
                    runCatching {
                        val txt = Backend.apiGetText("/api/user-data-export")
                        val f = java.io.File(ctx.cacheDir, "meus-dados-apexenem.json").apply { writeText(txt) }
                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Exportar meus dados"))
                    }.onFailure { err = it.message }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Exportar meus dados") }
            OutlinedButton(onClick = { showDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Excluir conta permanentemente", color = Red) }
            Text("DPO: dpo@apexenem.com.br", fontSize = 10.sp, color = ApexColors.Slate500)
        }

        ApexCard {
            Text("Sobre e políticas", fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            listOf("Termos de Uso" to "/termos", "Política de Privacidade" to "/privacidade", "Política de Cookies" to "/cookies",
                "Termos de Assinatura" to "/assinatura", "Reembolso" to "/reembolso", "Sobre o ApexEnem" to "/sobre",
                "Contato" to "/contato", "Denunciar conteúdo" to "/denunciar").forEach { (l, p) ->
                Text(l, color = ApexColors.Blue600, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .clickable { ctx.openUrl("https://apexenem.com.br$p") }.padding(vertical = 8.dp))
            }
        }

        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(46.dp)) { Text("Sair da conta", color = Red, fontWeight = FontWeight.Bold) }
        Text("ApexEnem ${com.apexenem.android.BuildConfig.VERSION_NAME}", fontSize = 10.sp, color = ApexColors.Slate400)
        Spacer(Modifier.height(16.dp))
    }

    if (showDelete) AlertDialog(
        onDismissRequest = { showDelete = false },
        title = { Text("Excluir conta permanentemente") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Todos os seus dados (redações, simulados, progresso e moedas) serão apagados. Esta ação não pode ser desfeita.")
                OutlinedTextField(confirmText, { confirmText = it }, label = { Text("Digite EXCLUIR") })
            }
        },
        confirmButton = {
            TextButton(enabled = confirmText.trim().uppercase() == "EXCLUIR", onClick = {
                showDelete = false
                scope.launch {
                    runCatching { Backend.apiPost("/api/delete-account", buildJsonObject { put("confirm", "APAGAR MINHA CONTA") }) }
                        .onSuccess { onLogout() }.onFailure { err = it.message }
                }
            }) { Text("Excluir", color = Red) }
        },
        dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancelar") } },
    )
}

/** Planos (PlansPage.tsx). So informativo: compra de assinatura digital dentro do app exigiria Google Play Billing. */
@Composable
fun PlanosScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Wallet.refresh() }
    data class P(val id: String, val nome: String, val preco: String, val tag: String, val itens: List<String>)
    val planos = listOf(
        P("free", "Free", "R$ 0", "Para começar sem pagar nada", listOf("Correção de redação por IA", "Questões inéditas com IA", "Simulados com questões reais do ENEM", "15 moedas por semana", "+5 moedas por anúncio")),
        P("pro", "PRO", "R$ 10/mês", "Sem anúncios e com muito mais IA", listOf("Tudo do Free", "Sem anúncios", "600 moedas por mês", "Vídeos sem limite")),
        P("apex", "Apex", "R$ 25/mês", "Para quem quer o máximo da IA", listOf("Tudo do PRO", "2000 moedas por mês", "IA Professora: planos de aula", "Prioridade no processamento", "Suporte prioritário")),
    )
    Column(Modifier.fillMaxSize().background(ApexColors.Slate50).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("Planos", "Seu plano: ${Wallet.plan.uppercase()} · ${Wallet.coins ?: "—"} moedas", onBack)
        planos.forEach { p ->
            ApexCard {
                Row { Text(p.nome + if (Wallet.plan == p.id) " (atual)" else "", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = ApexColors.Slate800, modifier = Modifier.weight(1f))
                    Text(p.preco, fontWeight = FontWeight.Black, color = ApexColors.Blue600) }
                Text(p.tag, fontSize = 12.sp, color = ApexColors.Slate500)
                p.itens.forEach { Text("✓ $it", fontSize = 12.sp, color = ApexColors.Slate600) }
            }
        }
        Text("Assinaturas não são vendidas pelo app. Se você já assina, seu plano aparece aqui automaticamente.", fontSize = 11.sp, color = ApexColors.Slate500)
        Text("A IA não segue 100% a correção oficial do ENEM — as notas são estimativas.", fontSize = 10.sp, color = ApexColors.Slate400)
    }
}
