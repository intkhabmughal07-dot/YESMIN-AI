package com.yesmin.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val Neon = listOf(Color(0xFF8B5CF6), Color(0xFF3B82F6), Color(0xFFEC4899), Color(0xFF22D3EE))
val NeonNames = listOf("Purple", "Blue", "Pink", "Cyan")
val NeonBlue = Color(0xFF3B82F6)

@Composable
fun YesminTheme(accent: Int, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Neon[accent.coerceIn(0, 3)], secondary = NeonBlue, background = Color.Black,
            surface = Color(0xFF0B0B14), onPrimary = Color.White, onBackground = Color.White, onSurface = Color.White,
            surfaceVariant = Color(0xFF15152A), onSurfaceVariant = Color(0xFFCBD5E1), secondaryContainer = Color(0x33FFFFFF)
        ), content = content
    )
}

/** Glassmorphism: translucent gradient + hairline border. */
fun Modifier.glass(radius: Dp = 20.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    return this.clip(shape)
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.04f))), shape)
        .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
}
