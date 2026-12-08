package com.olerast.suflyor.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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

/** Dark, high-contrast palette with one amber accent — the colour of a camera's recording lamp. */
object Palette {
    val Bg = Color(0xFF0E0E11)
    val Surface = Color(0xFF17171B)
    val SurfaceHigh = Color(0xFF202026)
    val Outline = Color(0xFF2A2A31)
    val Text = Color(0xFFF2F2F4)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF6E6E77)
    val Accent = Color(0xFF34D6C3)
    val OnAccent = Color(0xFF002420)
    val AccentSoft = Color(0xFF0B3632)
    val Success = Color(0xFF46D778)
    val Danger = Color(0xFFFF5A5A)
}

private val colors = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    primaryContainer = Palette.AccentSoft,
    onPrimaryContainer = Palette.Accent,
    secondary = Palette.TextSecondary,
    onSecondary = Palette.Bg,
    secondaryContainer = Palette.SurfaceHigh,
    onSecondaryContainer = Palette.Text,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Bg,
    onSurface = Palette.Text,
    surfaceVariant = Palette.Surface,
    onSurfaceVariant = Palette.TextSecondary,
    surfaceContainerLowest = Palette.Bg,
    surfaceContainerLow = Palette.Surface,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.SurfaceHigh,
    surfaceContainerHighest = Palette.SurfaceHigh,
    outline = Palette.Outline,
    outlineVariant = Palette.Outline,
    error = Palette.Danger,
    onError = Color.Black,
)

/** Vazirmatn: one typeface for Persian and Latin, so mixed lines look like one voice. */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private val type = Typography(
    headlineMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = Vazirmatn, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = Vazirmatn, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 17.sp, fontWeight = FontWeight.Medium, lineHeight = 23.sp),
    bodyLarge = TextStyle(fontFamily = Vazirmatn, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = Vazirmatn, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = Vazirmatn, fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = Vazirmatn, fontSize = 12.sp, fontWeight = FontWeight.Medium),
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SuflyorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, shapes = shapes) {
        // Screens draw their own backgrounds instead of sitting in a Surface, so set the text colour here;
        // otherwise Text outside cards falls back to black.
        CompositionLocalProvider(LocalContentColor provides Palette.Text, content = content)
    }
}
