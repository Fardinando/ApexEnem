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

    val Slate50 = Color(0xFFF8FAFC)
    val Slate100 = Color(0xFFF1F5F9)
    val Slate200 = Color(0xFFE2E8F0)
    val Slate400 = Color(0xFF94A3B8)
    val Slate500 = Color(0xFF64748B)
    val Slate600 = Color(0xFF475569)
    val Slate800 = Color(0xFF1E293B)
    val Slate900 = Color(0xFF0F172A)
    val Dark = Color(0xFF0A0814)
}

private val LightScheme = lightColorScheme(
    primary = ApexColors.Blue600,
    onPrimary = Color.White,
    secondary = ApexColors.Purple600,
    onSecondary = Color.White,
    tertiary = ApexColors.Amber,
    background = Color.White,
    onBackground = ApexColors.Slate900,
    surface = Color.White,
    onSurface = ApexColors.Slate900,
    surfaceVariant = ApexColors.Slate50,
    outline = ApexColors.Slate200,
)

private val DarkScheme = darkColorScheme(
    primary = ApexColors.Blue400,
    onPrimary = Color.White,
    secondary = ApexColors.Purple400,
    onSecondary = Color.White,
    tertiary = ApexColors.Amber,
    background = ApexColors.Dark,
    onBackground = ApexColors.Slate100,
    surface = ApexColors.Slate800,
    onSurface = ApexColors.Slate100,
    surfaceVariant = ApexColors.Slate900,
    outline = ApexColors.Slate600,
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
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = Typography,
        content = content,
    )
}
