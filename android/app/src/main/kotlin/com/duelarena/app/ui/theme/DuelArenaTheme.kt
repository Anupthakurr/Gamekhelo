package com.duelarena.app.ui.theme

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duelarena.app.R

/**
 * DuelArena Six-Game Print Palette from `DuelArena_Six_Games_Kit/android/res/values/duel_colors.xml`.
 * Wallpaper-driven dynamic colors are strictly disabled.
 */
object PrintColors {
    val Paper = Color(0xFFF8EAD6)
    val PaperRecessed = Color(0xFFEDDBC2)
    val PaperLastMove = Color(0xFFEBCCB9)
    val PaperWin = Color(0xFFF2D4C6)
    val Ink = Color(0xFF1D1A16)
    val Muted = Color(0xFF675C50)
    // Essential grid rule (>= 3:1 contrast against #F8EAD6 paper)
    val GridEssential = Color(0xFF907F6B)
    val RuleDecorative = Color(0xFFB3A18B)
    val ChessDark = Color(0xFFDBB78C)
    val CheckersDark = Color(0xFFCDA778)
    val SnakesAlt = Color(0xFFECDBC2)
    val LudoFoxLane = Color(0xFFE8A892)
    val LudoRavenLane = Color(0xFFB9B0A0)
    val Vermilion = Color(0xFFC53119)
    // Reserved strictly for active indicator on the dark ink navigation rail
    val RailActiveVermilion = Color(0xFFF04B2B)
    val PaperOnDark = Color(0xFFF8EAD6)
    val MutedOnDark = Color(0xFFB5A897)
}

val BarlowCondensed = FontFamily(
    Font(R.font.duel_condensed, FontWeight.Bold),
)

val DmSans = FontFamily(
    Font(R.font.duel_text, FontWeight.Normal),
    Font(R.font.duel_bold, FontWeight.Bold),
)

private val PrintLightPalette = lightColorScheme(
    primary = PrintColors.Vermilion,
    onPrimary = PrintColors.Paper,
    primaryContainer = PrintColors.PaperWin,
    onPrimaryContainer = PrintColors.Ink,
    secondary = PrintColors.Ink,
    onSecondary = PrintColors.Paper,
    secondaryContainer = PrintColors.PaperRecessed,
    onSecondaryContainer = PrintColors.Ink,
    background = PrintColors.Paper,
    onBackground = PrintColors.Ink,
    surface = PrintColors.Paper,
    onSurface = PrintColors.Ink,
    surfaceVariant = PrintColors.PaperRecessed,
    onSurfaceVariant = PrintColors.Muted,
    outline = PrintColors.GridEssential,
    outlineVariant = PrintColors.RuleDecorative,
    error = PrintColors.Vermilion,
    onError = PrintColors.Paper,
)

private val PrintTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.8.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = 0.6.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.4.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = DmSans,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = DmSans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = DmSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.8.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = DmSans,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
    ),
)

@Composable
fun DuelArenaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PrintLightPalette,
        typography = PrintTypography,
        content = content,
    )
}

fun Modifier.printPressSettle(
    interactionSource: MutableInteractionSource,
    reducedMotion: Boolean = false,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val offsetY by animateDpAsState(
        targetValue = if (pressed) 2.dp else 0.dp,
        animationSpec = when {
            reducedMotion -> tween(0)
            pressed -> tween(durationMillis = 65)
            else -> tween(durationMillis = 110)
        },
        label = "pressSettle",
    )
    graphicsLayer { translationY = offsetY.toPx() }
}
