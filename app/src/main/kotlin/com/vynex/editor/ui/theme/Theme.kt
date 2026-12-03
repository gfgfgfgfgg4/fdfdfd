package com.vynex.editor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object VynexColors {
    val Bg = Color(0xFF0B0B10)
    val Surface = Color(0xFF15151D)
    val SurfaceHigh = Color(0xFF1F1F2A)
    val Stroke = Color(0xFF2C2C3A)
    val Violet = Color(0xFF7C5CFF)
    val Cyan = Color(0xFF22D3EE)
    val Pink = Color(0xFFFF4D9D)
    val Amber = Color(0xFFFFB547)
    val Green = Color(0xFF3DDC97)
    val Text = Color(0xFFF2F2F7)
    val TextDim = Color(0xFF9A9AAD)

    val Accent = Brush.linearGradient(listOf(Violet, Cyan))
    val TextClip = Color(0xFFB98CFF)
    val StickerClip = Amber
    val AudioClip = Green
    val VoiceClip = Pink
}

@Composable
fun VynexTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = VynexColors.Violet,
            secondary = VynexColors.Cyan,
            background = VynexColors.Bg,
            surface = VynexColors.Surface,
            surfaceVariant = VynexColors.SurfaceHigh,
            onPrimary = Color.White,
            onBackground = VynexColors.Text,
            onSurface = VynexColors.Text,
            onSurfaceVariant = VynexColors.TextDim,
            outline = VynexColors.Stroke,
        ),
        content = content,
    )
}
