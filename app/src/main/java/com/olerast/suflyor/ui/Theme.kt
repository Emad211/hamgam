package com.olerast.suflyor.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.olerast.suflyor.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Palette {
    val Bg: Color @Composable get() = MaterialTheme.colorScheme.background
    val Surface: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
    val SurfaceHigh: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHigh
    val Outline: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
    val Text: Color @Composable get() = MaterialTheme.colorScheme.onSurface
    val TextSecondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val TextMuted: Color @Composable get() = MaterialTheme.colorScheme.outline
    val Accent: Color @Composable get() = MaterialTheme.colorScheme.primary
    val OnAccent: Color @Composable get() = MaterialTheme.colorScheme.onPrimary
    val AccentSoft: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer
    val Success: Color @Composable get() = MaterialTheme.colorScheme.primary
    val Danger: Color @Composable get() = MaterialTheme.colorScheme.error
}

private fun colors(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val bg = if (dark) Color(0xFF0E1113) else Color(0xFFF3F6F6)
    val surface = if (dark) Color(0xFF191D20) else Color.White
    val high = if (dark) Color(0xFF242A2E) else Color(0xFFE5ECEC)
    val text = if (dark) Color(0xFFF5F8F8) else Color(0xFF131B1D)
    val secondary = if (dark) Color(0xFFC0C9CD) else Color(0xFF38494D)
    val muted = if (dark) Color(0xFFA2AEB4) else Color(0xFF506166)
    val border = if (dark) Color(0xFF353E42) else Color(0xFFD2DEDF)
    val teal = if (dark) Color(0xFF34D6C3) else Color(0xFF006A60)
    val onTeal = if (dark) Color(0xFF002420) else Color.White
    val soft = if (dark) Color(0xFF113A37) else Color(0xFFD3F4EE)
    return base.copy(
        primary = teal,
        onPrimary = onTeal,
        primaryContainer = soft,
        onPrimaryContainer = teal,
        secondary = secondary,
        onSecondary = bg,
        secondaryContainer = high,
        onSecondaryContainer = text,
        background = bg,
        onBackground = text,
        surface = bg,
        onSurface = text,
        surfaceVariant = surface,
        onSurfaceVariant = secondary,
        surfaceContainerLowest = bg,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = high,
        surfaceContainerHighest = high,
        outline = muted,
        outlineVariant = border,
        error = if (dark) Color(0xFFFF9292) else Color(0xFFAD2430),
        onError = if (dark) Color.Black else Color.White,
    )
}

private val darkColors = colors(true)
private val lightColors = colors(false)

/** Vazirmatn: one typeface for Persian and Latin, so mixed lines look like one voice. */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private val type = Typography(
    headlineMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = Vazirmatn, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp),
    titleLarge = TextStyle(fontFamily = Vazirmatn, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp),
    titleMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 18.sp, fontWeight = FontWeight.Medium, lineHeight = 28.sp),
    bodyLarge = TextStyle(fontFamily = Vazirmatn, fontSize = 16.sp, lineHeight = 28.sp),
    bodyMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 14.sp, lineHeight = 24.sp),
    labelLarge = TextStyle(fontFamily = Vazirmatn, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 14.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = Vazirmatn, fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SuflyorTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) darkColors else lightColors, typography = type, shapes = shapes) {
        // Screens draw their own backgrounds instead of sitting in a Surface, so set the text colour here;
        // otherwise Text outside cards falls back to black.
        CompositionLocalProvider(LocalContentColor provides Palette.Text, content = content)
    }
}
