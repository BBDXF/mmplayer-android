package com.mmplayer.android.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

val Accent = Color(0xFFFF4F6D)
val AccentSoft = Color(0xFFFF8A9E)

val AndyDark = darkColorScheme(
    primary = Accent, onPrimary = Color.White, primaryContainer = Color(0xFF4A1523), onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFFB9A7FF), onSecondary = Color(0xFF1E1646), secondaryContainer = Color(0xFF2B2550), onSecondaryContainer = Color(0xFFE5DEFF),
    tertiary = Color(0xFF5FD4C4), background = Color(0xFF0D0D12), onBackground = Color(0xFFF2F2F6),
    surface = Color(0xFF0D0D12), onSurface = Color(0xFFF2F2F6), onSurfaceVariant = Color(0xFF9A9AA8),
    surfaceVariant = Color(0xFF23232C), surfaceContainerLowest = Color(0xFF08080B), surfaceContainerLow = Color(0xFF14141A),
    surfaceContainer = Color(0xFF191920), surfaceContainerHigh = Color(0xFF22222B), surfaceContainerHighest = Color(0xFF2B2B36),
    outline = Color(0xFF4A4A58), outlineVariant = Color(0xFF2E2E39), error = Color(0xFFFF6B6B),
)

val AndyLight = lightColorScheme(
    primary = Color(0xFFE5254A), onPrimary = Color.White, primaryContainer = Color(0xFFFFDADF), onPrimaryContainer = Color(0xFF410013),
    secondary = Color(0xFF5B4BC4), secondaryContainer = Color(0xFFE6E0FF), onSecondaryContainer = Color(0xFF1B1048),
    tertiary = Color(0xFF00867A), background = Color(0xFFFAF8FA), onBackground = Color(0xFF16161C),
    surface = Color(0xFFFAF8FA), onSurface = Color(0xFF16161C), onSurfaceVariant = Color(0xFF6C6C7A),
    surfaceVariant = Color(0xFFEDEBF0), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F3F7),
    surfaceContainer = Color(0xFFF0EEF3), surfaceContainerHigh = Color(0xFFEAE8EE), surfaceContainerHighest = Color(0xFFE3E1E8),
    outline = Color(0xFFB9B7C2), outlineVariant = Color(0xFFE0DEE6),
)

private val base = FontFamily.SansSerif
val AndyTypography = Typography(
    displaySmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 27.sp),
    titleLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.2.sp),
)

val AndyShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AndyTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) AndyDark else AndyLight, typography = AndyTypography, shapes = AndyShapes, content = content)
}
