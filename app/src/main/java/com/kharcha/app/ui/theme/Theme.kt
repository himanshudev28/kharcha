@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.kharcha.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.kharcha.app.R
import com.kharcha.app.data.ThemeMode

@Immutable
data class KColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val line: Color,
    val track: Color,
    val green: Color,
    val warn: Color,
    val warnBg: Color,
    val amber: Color,
    val inverse: Color,
    val onInverse: Color,
    val onInverseMuted: Color,
    val isDark: Boolean,
)

val LightK = KColors(
    bg = Color(0xFFF5F3EE), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFF5F3EE), ink = Color(0xFF15181A),
    muted = Color(0xFF5D655F), faint = Color(0xFF8A918C), line = Color(0xFFE6E2D9), track = Color(0xFFECE8E0),
    green = Color(0xFF0A7A53), warn = Color(0xFFC2410C), warnBg = Color(0xFFFDF1E7), amber = Color(0xFFD97706),
    inverse = Color(0xFF15181A), onInverse = Color(0xFFF5F3EE), onInverseMuted = Color(0xFFB5BCB7), isDark = false,
)

val DarkK = KColors(
    bg = Color(0xFF0E1110), surface = Color(0xFF171B19), surface2 = Color(0xFF1E2321), ink = Color(0xFFECEFEA),
    muted = Color(0xFF9BA39E), faint = Color(0xFF737B76), line = Color(0xFF262C29), track = Color(0xFF2A302D),
    green = Color(0xFF3CCB94), warn = Color(0xFFF59E5B), warnBg = Color(0xFF2A1F17), amber = Color(0xFFF5B748),
    inverse = Color(0xFFECEFEA), onInverse = Color(0xFF0E1110), onInverseMuted = Color(0xFF4B524E), isDark = true,
)

val LocalK = staticCompositionLocalOf { LightK }

object K {
    val c: KColors @Composable get() = LocalK.current
}

private fun variable(res: Int, w: Int) = Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Inter = FontFamily(variable(R.font.inter, 400), variable(R.font.inter, 500), variable(R.font.inter, 600), variable(R.font.inter, 700))
val Grotesk = FontFamily(variable(R.font.space_grotesk, 500), variable(R.font.space_grotesk, 600), variable(R.font.space_grotesk, 700))

private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

object KType {
    val hero = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold, fontSize = 50.sp, lineHeight = 54.sp, letterSpacing = (-1.2).sp, fontFeatureSettings = "tnum")
    val title = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.8).sp)
    val amountL = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum")
    val amountM = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp, fontFeatureSettings = "tnum")
    val amount = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.2).sp, fontFeatureSettings = "tnum")
    val section = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
    val body = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp)
    val bodyM = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp)
    val small = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)
    val smallM = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp)
    val tiny = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
    val label = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp, lineHeightStyle = trim)
    val monogram = TextStyle(fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp)
}

@Composable
fun KharchaTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val k = if (dark) DarkK else LightK
    val scheme = if (dark) {
        darkColorScheme(
            primary = k.ink, onPrimary = k.bg, background = k.bg, onBackground = k.ink, surface = k.surface, onSurface = k.ink,
            surfaceVariant = k.surface2, onSurfaceVariant = k.muted, outline = k.line, outlineVariant = k.line,
            secondary = k.green, onSecondary = k.bg, error = k.warn, surfaceContainer = k.surface, surfaceContainerHigh = k.surface,
            surfaceContainerLow = k.surface, surfaceContainerHighest = k.surface2, surfaceContainerLowest = k.bg,
        )
    } else {
        lightColorScheme(
            primary = k.ink, onPrimary = k.bg, background = k.bg, onBackground = k.ink, surface = k.surface, onSurface = k.ink,
            surfaceVariant = k.surface2, onSurfaceVariant = k.muted, outline = k.line, outlineVariant = k.line,
            secondary = k.green, onSecondary = Color.White, error = k.warn, surfaceContainer = k.surface, surfaceContainerHigh = k.surface,
            surfaceContainerLow = k.surface, surfaceContainerHighest = k.surface2, surfaceContainerLowest = k.bg,
        )
    }
    val base = Typography()
    val typography = Typography(
        displayLarge = base.displayLarge.copy(fontFamily = Grotesk), headlineMedium = base.headlineMedium.copy(fontFamily = Grotesk),
        titleLarge = base.titleLarge.copy(fontFamily = Grotesk, fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontFamily = Inter), bodyMedium = base.bodyMedium.copy(fontFamily = Inter),
        bodySmall = base.bodySmall.copy(fontFamily = Inter), labelLarge = base.labelLarge.copy(fontFamily = Inter, fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontFamily = Inter), labelSmall = base.labelSmall.copy(fontFamily = Inter),
    )
    CompositionLocalProvider(LocalK provides k) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

/** Category colour, slightly lifted in dark mode so it reads on the dark surface. */
fun catColor(argb: Long, dark: Boolean): Color {
    val c = Color(argb)
    if (!dark) return c
    return Color(
        red = c.red + (1f - c.red) * 0.18f, green = c.green + (1f - c.green) * 0.18f, blue = c.blue + (1f - c.blue) * 0.18f,
    )
}
