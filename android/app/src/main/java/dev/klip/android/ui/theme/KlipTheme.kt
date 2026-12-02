package dev.klip.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object KlipColors {
    val Background = Color(0xFF0E110F)
    val SurfaceCard = Color(0xFF1A1F1B)
    val SurfaceCardElevated = Color(0xFF202622)
    val SurfaceSelected = Color(0xFF182A21)
    val BorderSubtle = Color(0xFF262D28)
    val BorderMint = Color(0xFF2E4D3E)
    val Mint = Color(0xFFA9E9CC)
    val MintMuted = Color(0xFF24382C)
    val TextPrimary = Color(0xFFF4F6F5)
    val TextSecondary = Color(0xFF8E9490)
    val TextOnMint = Color(0xFF0E110F)
}

private val KlipDarkColorScheme = darkColorScheme(
    primary = KlipColors.Mint,
    onPrimary = KlipColors.TextOnMint,
    background = KlipColors.Background,
    onBackground = KlipColors.TextPrimary,
    surface = KlipColors.SurfaceCard,
    onSurface = KlipColors.TextPrimary,
    surfaceVariant = KlipColors.SurfaceCardElevated,
    onSurfaceVariant = KlipColors.TextSecondary,
    outline = KlipColors.BorderSubtle,
)

@Composable
fun KlipTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KlipDarkColorScheme,
        content = content,
    )
}
