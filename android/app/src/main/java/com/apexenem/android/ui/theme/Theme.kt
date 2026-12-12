package com.apexenem.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Paleta espelha o Tailwind da web: blue-600 → purple-600 gradiente, neutros slate.
object ApexColors {
    val Blue600 = Color(0xFF2563EB)
    val Blue400 = Color(0xFF60A5FA)
    val Purple600 = Color(0xFF9333EA)
    val Purple400 = Color(0xFFC084FC)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFE11D48)
    val Emerald = Color(0xFF10B981)

    // Neutros reagem ao tema (igual as classes dark: do Tailwind no web).
    // Leitura de estado do Compose => as telas recompõem sozinhas ao trocar o tema.
    private val d get() = ThemePrefs.isDark
    val Slate50 get() = if (d) Color(0xFF0F172A) else Color(0xFFF8FAFC)
    val Slate100 get() = if (d) Color(0xFF1E293B) else Color(0xFFF1F5F9)
    val Slate200 get() = if (d) Color(0xFF334155) else Color(0xFFE2E8F0)
    val Slate400 get() = if (d) Color(0xFF64748B) else Color(0xFF94A3B8)
    val Slate500 get() = if (d) Color(0xFF94A3B8) else Color(0xFF64748B)
    val Slate600 get() = if (d) Color(0xFFCBD5E1) else Color(0xFF475569)
    val Slate800 get() = if (d) Color(0xFFF1F5F9) else Color(0xFF1E293B)
    val Slate900 get() = if (d) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    /** Fundo de cards (bg-white / dark:bg-[#1e293b]). */
    val isDarkNow get() = d
    val Card get() = if (d) Color(0xFF1E293B) else Color.White
    val Dark = Color(0xFF0A0814)
}

private val LightScheme = lightColorScheme(
    primary = ApexColors.Blue600,
    onPrimary = Color.White,
    secondary = ApexColors.Purple600,
    onSecondary = Color.White,
    tertiary = ApexColors.Amber,
    background = Color.White,
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF8FAFC),
    outline = Color(0xFFE2E8F0),
)

private val DarkScheme = darkColorScheme(
    primary = ApexColors.Blue400,
    onPrimary = Color.White,
    secondary = ApexColors.Purple400,
    onSecondary = Color.White,
    tertiary = ApexColors.Amber,
    background = Color(0xFF0F172A),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF1E293B),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF0F172A),
    outline = Color(0xFF334155),
)

private val Typography = androidx.compose.material3.Typography(
    displayLarge = TextStyle(fontSize = 48.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
    displayMedium = TextStyle(fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold),
    headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp),
)

@Composable
fun ApexEnemTheme(content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (ThemePrefs.mode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    ThemePrefs.isDark = darkTheme
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = InterTypography,
        content = content,
    )
}


@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun interAt(w: Int, file: Int) = androidx.compose.ui.text.font.Font(
    file, androidx.compose.ui.text.font.FontWeight(w),
    variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(w)),
)

/** Inter (igual ao site: --font-sans / --font-display). */
val Inter = androidx.compose.ui.text.font.FontFamily(listOf(300, 400, 500, 600, 700, 800, 900).map { interAt(it, com.apexenem.android.R.font.inter) })
/** JetBrains Mono (igual ao site: --font-mono). */
val ApexMono = androidx.compose.ui.text.font.FontFamily(listOf(400, 500, 600, 700, 800).map { interAt(it, com.apexenem.android.R.font.jetbrains_mono) })

private val InterTypography = Typography.let { t ->
    fun androidx.compose.ui.text.TextStyle.i() = copy(fontFamily = Inter)
    androidx.compose.material3.Typography(
        displayLarge = t.displayLarge.i(), displayMedium = t.displayMedium.i(), displaySmall = t.displaySmall.i(),
        headlineLarge = t.headlineLarge.i(), headlineMedium = t.headlineMedium.i(), headlineSmall = t.headlineSmall.i(),
        titleLarge = t.titleLarge.i(), titleMedium = t.titleMedium.i(), titleSmall = t.titleSmall.i(),
        bodyLarge = t.bodyLarge.i(), bodyMedium = t.bodyMedium.i(), bodySmall = t.bodySmall.i(),
        labelLarge = t.labelLarge.i(), labelMedium = t.labelMedium.i(), labelSmall = t.labelSmall.i(),
    )
}
