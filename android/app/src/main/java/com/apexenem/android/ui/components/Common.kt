package com.apexenem.android.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.apexenem.android.data.Wallet
import com.apexenem.android.ui.theme.ApexColors
import kotlinx.coroutines.launch

val Emerald = Color(0xFF10B981)
val EmeraldDark = Color(0xFF059669)
val Red = Color(0xFFDC2626)
val AmberC = Color(0xFFF59E0B)
val Indigo = Color(0xFF4F46E5)

fun Context.findActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) { if (c is FragmentActivity) return c; c = c.baseContext }
    return null
}

fun Context.openUrl(url: String) = runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.Outlined.ArrowBack, "Voltar", tint = ApexColors.Slate800) }
        Column {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate800)
            if (subtitle != null) Text(subtitle, fontSize = 11.sp, color = ApexColors.Slate500)
        }
    }
}

@Composable
fun ApexCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = ApexColors.Card),
        border = BorderStroke(1.dp, ApexColors.Slate200),
        modifier = modifier.fillMaxWidth(),
    ) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
}

@Composable
fun PrimaryButton(text: String, loading: Boolean = false, enabled: Boolean = true, color: Color = ApexColors.Blue600, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled && !loading,
        modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
    ) {
        if (loading) { CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
fun ErrorText(msg: String?) { if (msg != null) Text(msg, color = Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }

@Composable
fun AreaChips(areas: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScrollSafe()) {
        areas.forEach { a -> FilterChip(selected = selected == a, onClick = { onSelect(a) }, label = { Text(a, fontSize = 11.sp) }) }
    }
}

@Composable
private fun Modifier.horizontalScrollSafe() = this.then(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()))

/** Questao de multipla escolha com correcao e explicacao (Questoes IA, Aprendizado). */
data class McQuestion(val statement: String, val options: List<String>, val correct: Int, val explanation: String, val topic: String? = null)

@Composable
fun McQuestionCard(index: Int, q: McQuestion, onChoice: (Int) -> Unit = {}, onAnswered: (Boolean) -> Unit = {}) {
    var chosen by remember(q) { mutableStateOf<Int?>(null) }
    ApexCard {
        Text("QUESTÃO $index" + (q.topic?.let { " · ${it.uppercase()}" } ?: ""), fontSize = 10.sp, fontFamily = com.apexenem.android.ui.theme.ApexMono, fontWeight = FontWeight.ExtraBold, color = ApexColors.Slate400)
        Text(q.statement, fontSize = 13.sp, lineHeight = 19.sp, color = ApexColors.Slate800)
        q.options.forEachIndexed { i, opt ->
            val letter = ('A' + i).toString()
            val answered = chosen != null
            val border = when {
                answered && i == q.correct -> Emerald
                answered && i == chosen -> Red
                else -> ApexColors.Slate200
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(ApexColors.Slate50)
                    .border(if (answered && (i == q.correct || i == chosen)) 2.dp else 1.dp, border, RoundedCornerShape(12.dp))
                    .clickable(enabled = !answered) { chosen = i; onChoice(i); onAnswered(i == q.correct) }.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(letter, fontWeight = FontWeight.Black, fontFamily = com.apexenem.android.ui.theme.ApexMono, color = ApexColors.Blue600)
                Text(opt, fontSize = 12.sp, lineHeight = 17.sp, color = ApexColors.Slate800, modifier = Modifier.weight(1f))
            }
        }
        if (chosen != null) {
            Text(if (chosen == q.correct) "✓ Correto!" else "✗ Resposta correta: ${'A' + q.correct}", fontWeight = FontWeight.Bold, color = if (chosen == q.correct) EmeraldDark else Red, fontSize = 12.sp)
            if (q.explanation.isNotBlank()) Text(q.explanation, fontSize = 12.sp, lineHeight = 17.sp, color = ApexColors.Slate600)
        }
    }
}

/** Dialogo "moedas insuficientes" + anuncio recompensado (CoinGateModal/RewardAdOverlay do web). */
@Composable
fun CoinGateDialog() {
    if (!Wallet.gateOpen) return
    RewardDialog(title = "Moedas insuficientes", text = "As ferramentas de IA custam moedas. Assista a um anúncio para ganhar +5 moedas ou aguarde a recarga semanal.") { Wallet.gateOpen = false }
}

@Composable
fun RewardDialog(title: String, text: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text, fontSize = 13.sp)
                Text("Saldo atual: ${Wallet.coins ?: "—"} moedas", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                msg?.let { Text(it, fontSize = 12.sp, color = ApexColors.Blue600) }
            }
        },
        confirmButton = {
            if (Wallet.adsEnabled) TextButton(enabled = !busy, onClick = {
                val act = ctx.findActivity() ?: return@TextButton
                busy = true
                scope.launch {
                    msg = if (Wallet.showRewardedAd(act)) Wallet.claimReward() else "Anúncio indisponível ou fechado antes do fim. Tente de novo."
                    busy = false
                }
            }) { Text(if (busy) "Carregando…" else "Assistir anúncio (+5)") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Fechar") } },
    )
}
