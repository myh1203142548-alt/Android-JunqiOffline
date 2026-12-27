package com.junqi.game.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object JunqiColors {
    val BgDark = Color(0xFF161D17)
    val SurfaceDark = Color(0xFF202A22)
    val SurfaceElevated = Color(0xFF2A362C)
    val BorderSubtle = Color(0xFF3E4E41)
    val BrassGold = Color(0xFFD4AF5A)
    val BrassLight = Color(0xFFF3D98B)
    val BrassDark = Color(0xFF8E7030)
    val Parchment = Color(0xFFEFE3C6)
    val ParchmentDark = Color(0xFFDCC9A3)
    val InkSepia = Color(0xFF3E3022)
    val RailSteel = Color(0xFF2D2E32)
    val RedArmy = Color(0xFFB91C1C)
    val RedArmyDeep = Color(0xFF7F1D1D)
    val BlueArmy = Color(0xFF1D4ED8)
    val BlueArmyDeep = Color(0xFF1E3A8A)
    val HiddenTile = Color(0xFF4C5C47)
    val HiddenTileDeep = Color(0xFF354231)
    val TextPrimary = Color(0xFFEAE5D6)
    val TextSecondary = Color(0xFFA7B1A3)
    val EmeraldTarget = Color(0xFF10B981)
    val CrimsonTarget = Color(0xFFEF4444)
    val AmberHighlight = Color(0xFFF59E0B)
}

private val JunqiDarkScheme = darkColorScheme(
    primary = JunqiColors.BrassGold,
    onPrimary = Color(0xFF1B1609),
    secondary = JunqiColors.SurfaceElevated,
    onSecondary = JunqiColors.TextPrimary,
    background = JunqiColors.BgDark,
    onBackground = JunqiColors.TextPrimary,
    surface = JunqiColors.SurfaceDark,
    onSurface = JunqiColors.TextPrimary,
    surfaceVariant = JunqiColors.SurfaceElevated,
    onSurfaceVariant = JunqiColors.TextSecondary,
    outline = JunqiColors.BorderSubtle,
    error = JunqiColors.CrimsonTarget
)

private val JunqiTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun JunqiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JunqiDarkScheme,
        typography = JunqiTypography,
        content = content
    )
}
