package com.chatify.accessible.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val DeepTeal = Color(0xFF075E54)
val Emerald = Color(0xFF00A884)
val MintHighlight = Color(0xFF25D366)
val DarkSurface = Color(0xFF0C1317)
val DarkCard = Color(0xFF1A252C)
val LightSurface = Color(0xFFF4F6F9)
val LightCard = Color(0xFFFFFFFF)
val DangerRed = Color(0xFFD32F2F)
val SoftGreenBubble = Color(0xFFD9FDD3)
val DarkGreenBubble = Color(0xFF005C4B)

private val DarkColorScheme = darkColorScheme(
    primary = MintHighlight,
    onPrimary = Color(0xFF002116),
    primaryContainer = DarkGreenBubble,
    onPrimaryContainer = Color(0xFFE9EDEF),
    secondary = Emerald,
    onSecondary = Color(0xFF002116),
    background = DarkSurface,
    onBackground = Color(0xFFE9EDEF),
    surface = DarkCard,
    onSurface = Color(0xFFE9EDEF),
    surfaceVariant = Color(0xFF202C33),
    onSurfaceVariant = Color(0xFFCFD8DC),
    error = Color(0xFFFF6B6B),
    onError = Color.Black
)

private val LightColorScheme = lightColorScheme(
    primary = DeepTeal,
    onPrimary = Color.White,
    primaryContainer = SoftGreenBubble,
    onPrimaryContainer = Color(0xFF0B141A),
    secondary = Emerald,
    onSecondary = Color.White,
    background = LightSurface,
    onBackground = Color(0xFF111111),
    surface = LightCard,
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE8EEF2),
    onSurfaceVariant = Color(0xFF333333),
    error = DangerRed,
    onError = Color.White
)

@Composable
fun AccessibleMessengerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content
    )
}
