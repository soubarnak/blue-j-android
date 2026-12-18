package dev.bluej.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Spacing, border, and corner-radius tokens from `docs/design.md`.
 */
object BlueJTokens {
    val PaneCornerRadius = 5.dp
    val PaneBorderWidth = 1.dp
    val CardBorderWidth = 1.dp
    val SelectedCardBorderWidth = 3.dp
    val ObjectBenchPillRadius = 10.dp
    val ObjectBenchPillBorderWidth = 1.5.dp
    val WorkspacePadding = 6.dp
    val MinTouchTarget = 48.dp
}

val BlueJTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp
    )
)

val BlueJCodeTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 20.sp
)

private val BlueJLightColorScheme = lightColorScheme(
    primary = BlueJColors.VmActivityBarActive,
    onPrimary = BlueJColors.White,
    secondary = BlueJColors.JavaClassCard,
    onSecondary = BlueJColors.BlackBorder,
    background = BlueJColors.WindowChromeBackground,
    onBackground = BlueJColors.BlackBorder,
    surface = BlueJColors.ClassDiagramCanvas,
    onSurface = BlueJColors.BlackBorder,
    surfaceVariant = BlueJColors.ObjectBenchSurface,
    onSurfaceVariant = BlueJColors.BlackBorder,
    outline = BlueJColors.PaneBorder,
    error = BlueJColors.StopOctagonButton,
    onError = BlueJColors.White
)

@Composable
fun BlueJTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BlueJLightColorScheme,
        typography = BlueJTypography,
        content = content
    )
}
