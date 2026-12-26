package com.xiaohu.tingshu.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val BrandAmber = Color(0xFFEA7A26)
val BrandAmberDark = Color(0xFFD16212)
val BrandAmberSoft = Color(0xFFFFF1E4)
val InkDark = Color(0xFF1E2329)
val InkMuted = Color(0xFF6B7280)
val PaperBg = Color(0xFFF7F7F5)
val CardWhite = Color(0xFFFFFFFF)

private val LightColors = lightColorScheme(
    primary = BrandAmber,
    onPrimary = Color.White,
    primaryContainer = BrandAmberSoft,
    onPrimaryContainer = Color(0xFF5A2700),
    secondary = Color(0xFF2F5496),
    onSecondary = Color.White,
    background = PaperBg,
    onBackground = InkDark,
    surface = CardWhite,
    onSurface = InkDark,
    surfaceVariant = Color(0xFFEFEEEA),
    onSurfaceVariant = InkMuted,
    outline = Color(0xFFE0DFDA)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFA559),
    onPrimary = Color(0xFF3E1C00),
    primaryContainer = Color(0xFF5A2E08),
    onPrimaryContainer = Color(0xFFFFDEC2),
    secondary = Color(0xFF8AB4F8),
    background = Color(0xFF121418),
    onBackground = Color(0xFFE5E7EB),
    surface = Color(0xFF1C1F26),
    onSurface = Color(0xFFE5E7EB),
    surfaceVariant = Color(0xFF262A33),
    onSurfaceVariant = Color(0xFF9CA3AF)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun XiaoHuTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
