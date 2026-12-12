package com.apexenem.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apexenem.android.ui.theme.ApexColors
import com.apexenem.android.ui.theme.ApexMono
import com.apexenem.android.ui.theme.Inter

/**
 * Peças visuais iguais às classes Tailwind do site (bg-white dark:bg-[#1e293b], border-slate-200 dark:border-slate-800,
 * rounded-3xl, text-slate-*), para as telas ficarem idênticas ao web no celular.
 */
object W {
    private val d get() = ApexColors.isDarkNow
    /** border-slate-200 / dark:border-slate-800 */
    val border get() = if (d) Color(0xFF1E293B) else Color(0xFFE2E8F0)
    /** border-slate-700 no escuro (botões outline) */
    val borderStrong get() = if (d) Color(0xFF334155) else Color(0xFFE2E8F0)
    /** bg-slate-50 / dark:bg-[#0f172a] (campos e caixas internas) */
    val field get() = if (d) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    /** bg-slate-100 / dark:bg-[#0f172a] (trilho de abas) */
    val track get() = if (d) Color(0xFF0F172A) else Color(0xFFF1F5F9)
    val card get() = ApexColors.Card
    val page get() = ApexColors.Slate50
    /** text-slate-800 / dark:text-slate-100 */
    val title get() = ApexColors.Slate800
    /** text-slate-500 / dark:text-slate-400 */
    val muted get() = if (d) Color(0xFF94A3B8) else Color(0xFF64748B)
    /** text-slate-400 */
    val faint get() = Color(0xFF94A3B8)
    /** text-slate-600 / dark:text-slate-300 */
    val body get() = if (d) Color(0xFFCBD5E1) else Color(0xFF475569)
    /** text-blue-600 / dark:text-blue-400 */
    val link get() = if (d) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val blue = Color(0xFF2563EB)
    val green = Color(0xFF22C55E)
    val amber = Color(0xFFF59E0B)
    val red = Color(0xFFDC2626)
    val indigo = Color(0xFF4F46E5)
    val purple = Color(0xFFA855F7)
    val emerald = Color(0xFF10B981)
}

/** Página: fundo, rolagem e padding iguais ao <main> mobile do site. */
@Composable
fun WebPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(W.page).verticalScroll(rememberScrollState())
            .statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        content = content,
    )
}

/** Cabeçalho h1 + descrição + borda inferior (padrão de todas as views). */
@Composable
fun WebHeader(title: String, subtitle: String?, trailing: (@Composable () -> Unit)? = null) {
    Column {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = W.title, letterSpacing = (-0.4).sp, lineHeight = 26.sp)
        if (subtitle != null) Text(subtitle, fontSize = 14.sp, color = W.muted, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
        if (trailing != null) { Spacer(Modifier.height(16.dp)); trailing() }
        Spacer(Modifier.height(20.dp))
        HorizontalDivider(color = W.border)
    }
}

/** bg-white dark:bg-[#1e293b] rounded-3xl border p-* */
@Composable
fun WebCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, radius: Dp = 24.dp, borderColor: Color = W.border, gap: Dp = 20.dp,
            content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(radius)).background(W.card).border(1.dp, borderColor, RoundedCornerShape(radius)).padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap), content = content,
    )
}

/** Título de card com ícone em quadradinho azul + borda inferior (ex.: "Nova Submissão"). */
@Composable
fun WebCardTitle(icon: ImageVector, title: String, badge: String? = null, iconBg: Color = W.blue) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(iconBg).padding(4.dp)) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            Spacer(Modifier.width(8.dp))
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = W.title, modifier = Modifier.weight(1f))
            if (badge != null) Text(badge, fontSize = 10.sp, fontFamily = ApexMono, color = if (ApexColors.isDarkNow) Color(0xFF818CF8) else W.indigo,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (ApexColors.isDarkNow) Color(0x4D1E1B4B) else Color(0xFFEEF2FF))
                    .border(1.dp, if (ApexColors.isDarkNow) Color(0x4D312E81) else Color(0xFFE0E7FF), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = W.border)
    }
}

@Composable
fun WebLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (ApexColors.isDarkNow) Color(0xFFE2E8F0) else Color(0xFF334155), modifier = modifier)
}

/** input: px-4 py-2.5 bg-slate-50 dark:bg-[#0f172a] border rounded-xl text-sm */
@Composable
fun WebInput(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, singleLine: Boolean = true,
             minHeight: Dp = 0.dp, visual: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
             keyboard: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default) {
    BasicTextField(
        value, onChange, singleLine = singleLine, visualTransformation = visual, keyboardOptions = keyboard,
        textStyle = TextStyle(fontSize = 14.sp, color = W.title, fontFamily = Inter, lineHeight = 20.sp),
        cursorBrush = SolidColor(W.blue),
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight).clip(RoundedCornerShape(12.dp)).background(W.field)
            .border(1.dp, W.border, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box { if (value.isEmpty()) Text(placeholder, fontSize = 14.sp, color = Color(0xFF94A3B8), maxLines = if (singleLine) 1 else 20, lineHeight = 20.sp); inner() }
        },
    )
}

/** Abas segmentadas (grid-cols-N p-1 bg-slate-100 rounded-xl). */
@Composable
fun WebSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, icons: List<ImageVector?> = emptyList(), badges: List<String?> = emptyList()) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(W.track).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, o ->
            val sel = i == selected
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) (if (ApexColors.isDarkNow) Color(0xFF1E293B) else Color.White) else Color.Transparent)
                    .clickable { onSelect(i) }.padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                val c = if (sel) (if (ApexColors.isDarkNow) Color.White else W.blue) else W.muted
                icons.getOrNull(i)?.let { Icon(it, null, tint = c, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
                Text(o, fontSize = 12.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold, color = c, textAlign = TextAlign.Center)
                badges.getOrNull(i)?.let {
                    Spacer(Modifier.width(6.dp))
                    Text(it, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = W.amber,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (ApexColors.isDarkNow) Color(0x66451A03) else Color(0xFFFFFBEB)).padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
        }
    }
}

/** Botão principal: w-full py-3.5 rounded-xl font-bold text-xs uppercase tracking-wider. */
@Composable
fun WebPrimaryButton(text: String, icon: ImageVector? = null, enabled: Boolean = true, color: Color = W.blue, uppercase: Boolean = true,
                     modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (enabled) color else Color(0xFF93C5FD))
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
        Text(if (uppercase) text.uppercase() else text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, letterSpacing = if (uppercase) 0.6.sp else 0.sp)
    }
}

@Composable
fun WebOutlineButton(text: String, modifier: Modifier = Modifier, color: Color = W.body, onClick: () -> Unit) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = color, textAlign = TextAlign.Center,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, W.borderStrong, RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp))
}

fun Modifier.webDashed(color: Color, radius: Dp = 24.dp, width: Dp = 2.dp) = this.drawBehind {
    drawRoundRect(color, style = Stroke(width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))), cornerRadius = CornerRadius(radius.toPx()))
}

/** Estado vazio tracejado com ícone redondo (ex.: "Aguardando Redação"). */
@Composable
fun WebEmptyState(icon: ImageVector, title: String, text: String, minHeight: Dp = 440.dp, iconTint: Color = W.link) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = minHeight).clip(RoundedCornerShape(24.dp))
            .background(if (ApexColors.isDarkNow) Color(0x991E293B) else Color(0x80F8FAFC)).webDashed(W.border).padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.clip(RoundedCornerShape(50)).background(W.track).padding(14.dp)) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(32.dp)) }
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = W.title, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(text, fontSize = 12.sp, color = W.faint, textAlign = TextAlign.Center, lineHeight = 19.sp)
    }
}

/** Rótulo de seção: text-xs uppercase font-extrabold tracking-wider text-slate-400 font-mono */
@Composable
fun WebSectionLabel(text: String, color: Color = W.faint, icon: ImageVector? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text.uppercase(), fontSize = 12.sp, fontFamily = ApexMono, fontWeight = FontWeight.ExtraBold, color = color, letterSpacing = 0.6.sp)
    }
}

/** Pílula/badge mono pequena. */
@Composable
fun WebBadge(text: String, fg: Color, bg: Color, radius: Dp = 4.dp) {
    Text(text, fontSize = 10.sp, fontFamily = ApexMono, fontWeight = FontWeight.Bold, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(radius)).background(bg).padding(horizontal = 8.dp, vertical = 2.dp))
}

val WebBlueGradient get() = Brush.horizontalGradient(listOf(Color(0xFF1D4ED8), Color(0xFF2563EB), Color(0xFF4F46E5)))

private val MD_IMG = Regex("""!\[([^\]]*)\]\(([^)\s]+)\)""")
private val URL_IMG = Regex("""https?://\S+\.(?:png|jpg|jpeg|gif|webp|svg)(?:\?\S*)?""", RegexOption.IGNORE_CASE)

/** Divide o texto em trechos de texto e URLs de imagem (markdown ![](url) ou URL solta), igual ao renderContent do site. */
fun splitRich(text: String): List<Pair<Boolean, String>> {
    val hits = (MD_IMG.findAll(text).map { it.range to it.groupValues[2] } +
        URL_IMG.findAll(text).map { it.range to it.value }).sortedBy { it.first.first }
    val out = mutableListOf<Pair<Boolean, String>>(); var last = 0
    for ((r, url) in hits) {
        if (r.first < last) continue
        if (r.first > last) out += false to text.substring(last, r.first)
        out += true to url; last = r.last + 1
    }
    if (last < text.length) out += false to text.substring(last)
    return out.map { (img, s) -> img to if (img) s else cleanMath(s) }.filter { it.second.isNotBlank() }
}

/** LaTeX simples para texto legível ($x^2$ -> x²; \frac{a}{b} -> a/b). */
fun cleanMath(s: String): String = s
    .replace(Regex("""\$\$?([^$]+)\$\$?""")) { m ->
        m.groupValues[1].replace(Regex("""\\frac\{([^}]*)\}\{([^}]*)\}"""), "($1)/($2)")
            .replace(Regex("""\\sqrt\{([^}]*)\}"""), "√($1)").replace("\\cdot", "·").replace("\\times", "×")
            .replace("\\pi", "π").replace("\\Delta", "Δ").replace("\\alpha", "α").replace("\\beta", "β").replace("\\theta", "θ")
            .replace("\\%", "%").replace("\\leq", "≤").replace("\\geq", "≥").replace("\\neq", "≠").replace("\\,", " ")
            .replace(Regex("""\^\{?2\}?"""), "²").replace(Regex("""\^\{?3\}?"""), "³")
            .replace(Regex("""\\text\{([^}]*)\}"""), "$1").replace(Regex("""\\(left|right)"""), "").replace("{", "").replace("}", "")
    }

/** Enunciado/alternativa com imagens embutidas (corrige questões do ENEM com figuras). */
@Composable
fun RichText(text: String, fontSize: androidx.compose.ui.unit.TextUnit, color: Color, lineHeight: androidx.compose.ui.unit.TextUnit,
             fontWeight: FontWeight? = null, fontStyle: androidx.compose.ui.text.font.FontStyle? = null, extraImage: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        extraImage?.let { WebImage(it) }
        splitRich(text).forEach { (img, s) ->
            if (img) WebImage(s) else Text(s.trim('\n'), fontSize = fontSize, color = color, lineHeight = lineHeight, fontWeight = fontWeight, fontStyle = fontStyle)
        }
    }
}

@Composable
fun WebImage(url: String) {
    coil.compose.SubcomposeAsyncImage(
        model = url, contentDescription = "Imagem da questão",
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White).border(1.dp, W.borderStrong, RoundedCornerShape(8.dp)),
        contentScale = androidx.compose.ui.layout.ContentScale.FillWidth,
        loading = { Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) } },
    )
}

/** Cabeçalho das telas abertas pelo menu "Mais": voltar + h1 + descrição. */
@Composable
fun WebBackHeader(title: String, subtitle: String?, onBack: () -> Unit) {
    Column {
        Row(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onBack).padding(vertical = 4.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowBack, "Voltar", tint = W.muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp)); Text("Voltar", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = W.muted)
        }
        Spacer(Modifier.height(12.dp))
        WebHeader(title, subtitle)
    }
}
