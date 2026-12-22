package com.apexenem.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.data.*
import com.apexenem.android.ui.components.*
import com.apexenem.android.ui.theme.ApexColors
import kotlinx.coroutines.launch

/** Telas que aparecem antes do app quando a conta ainda precisa do código 2FA ou da data de nascimento. */
@Composable
fun AccountGate(state: AccountState, email: String, onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    fun run(action: suspend () -> Unit) {
        busy = true; err = null
        scope.launch {
            try { action() } catch (e: Exception) { err = e.message ?: "Não foi possível concluir. Tente de novo." }
            busy = false
        }
    }
    Column(
        Modifier.fillMaxSize().background(ApexColors.Slate50).systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        when (state) {
            AccountState.Loading, AccountState.Ready -> { CircularProgressIndicator(); return@Column }
            is AccountState.Failed -> WebCard(padding = 24.dp) {
                GateText("Não foi possível abrir sua conta", state.message)
                WebPrimaryButton(if (busy) "Tentando…" else "Tentar de novo", enabled = !busy, uppercase = false) { run { Account.check() } }
            }
            is AccountState.Mfa -> {
                var code by remember { mutableStateOf("") }
                WebCard(padding = 24.dp) {
                    GateText("Verificação em duas etapas", "Digite o código de 6 dígitos do seu app autenticador.")
                    WebInput(code, { v -> code = v.filter(Char::isDigit).take(6) }, "000000", keyboard = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    WebPrimaryButton(if (busy) "Verificando…" else "Confirmar e entrar", enabled = !busy && code.length == 6, uppercase = false) {
                        run { try { Account.verifyMfa(state.factorId, code) } finally { code = "" } }
                    }
                }
            }
            AccountState.MissingBirthdate -> {
                var birth by remember { mutableStateOf("") }
                var parent by remember { mutableStateOf("") }
                var consent by remember { mutableStateOf(false) }
                WebCard(padding = 24.dp) {
                    GateText("Complete seu cadastro", "Falta a sua data de nascimento. Ela é usada para aplicar as proteções da lei a menores de 18 anos e não pode ser alterada depois.")
                    BirthFields(birth, { birth = it }, parent, { parent = it }, consent) { consent = it }
                    WebPrimaryButton(if (busy) "Salvando…" else "Salvar e continuar", enabled = !busy, uppercase = false) {
                        val problem = birthError(birth, email, parent, consent)
                        if (problem != null) { err = problem; return@WebPrimaryButton }
                        val iso = birthToIso(birth)!!
                        run { Account.completeProfile(iso, parent.trim().lowercase().takeIf { ageFromIso(iso)!! < 18 }) }
                    }
                }
            }
        }
        err?.let { Text(it, fontSize = 13.sp, color = W.red, textAlign = TextAlign.Center) }
        Text("Sair da conta", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = W.muted, modifier = Modifier.clickable(onClick = onLogout).padding(12.dp))
    }
}

@Composable
private fun GateText(title: String, text: String) {
    Text(title, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = W.title)
    Text(text, fontSize = 13.sp, lineHeight = 19.sp, color = W.muted)
}

/** Data de nascimento e, para menores de 18, responsável. Usado no cadastro e no "Complete seu cadastro". */
@Composable
fun BirthFields(birth: String, onBirth: (String) -> Unit, parent: String, onParent: (String) -> Unit, consent: Boolean, onConsent: (Boolean) -> Unit) {
    val age = birthToIso(birth)?.let { ageFromIso(it) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WebLabel("Data de nascimento")
        WebInput(birth, { v -> onBirth(v.filter(Char::isDigit).take(8)) }, "dd/mm/aaaa", visual = DateMask, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    if (age != null && age in 13..17) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WebLabel("E-mail do responsável legal")
            WebInput(parent, onParent, "responsavel@exemplo.com", keyboard = KeyboardOptions(keyboardType = KeyboardType.Email))
        }
        Row(Modifier.fillMaxWidth().clickable { onConsent(!consent) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(consent, onConsent)
            Text("Meu responsável autorizou o uso desta conta. Ele vai receber um aviso por e-mail.", fontSize = 12.sp, lineHeight = 17.sp, color = W.body)
        }
    }
}

/** Mostra 31122008 como 31/12/2008 sem guardar as barras. */
private object DateMask : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val out = buildString { s.forEachIndexed { i, c -> if (i == 2 || i == 4) append('/'); append(c) } }
        return TransformedText(AnnotatedString(out), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset + (if (offset > 4) 2 else if (offset > 2) 1 else 0)
            override fun transformedToOriginal(offset: Int) = (offset - (if (offset > 5) 2 else if (offset > 2) 1 else 0)).coerceIn(0, s.length)
        })
    }
}
