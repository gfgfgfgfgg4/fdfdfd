package com.vynex.editor.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vynex.editor.ui.theme.VynexColors

/** Press-scale feedback shared by every tappable control. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    return this.scale(s).clickable(source, indication = null, enabled = enabled, onClick = onClick)
}

/** Toolbar button: glyph in a soft tile + label. Glyphs are Unicode so the app has no icon dependency. */
@Composable
fun ToolButton(glyph: String, label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.width(64.dp).pressable(enabled, onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(if (active) VynexColors.Violet.copy(alpha = 0.25f) else VynexColors.SurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, fontSize = 18.sp, color = if (enabled) VynexColors.Text else VynexColors.TextDim.copy(alpha = 0.4f))
        }
        Text(
            label, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center,
            color = if (enabled) VynexColors.TextDim else VynexColors.TextDim.copy(alpha = 0.4f),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp))
            .background(if (enabled) VynexColors.Accent else androidx.compose.ui.graphics.SolidColor(VynexColors.SurfaceHigh))
            .pressable(enabled, onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) VynexColors.Violet.copy(alpha = 0.3f) else VynexColors.SurfaceHigh)
            .border(1.dp, if (selected) VynexColors.Violet else Color.Transparent, RoundedCornerShape(50))
            .pressable(enabled, onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, fontSize = 13.sp, color = if (enabled) VynexColors.Text else VynexColors.TextDim.copy(alpha = 0.5f))
    }
}

/** Labelled slider; [onChange] fires while dragging, [onDone] once on release (use it to commit history). */
@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    onDone: () -> Unit = {},
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
        Row(Modifier, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.sp, color = VynexColors.TextDim, modifier = Modifier.weight(1f))
            Text(format(value), fontSize = 12.sp, color = VynexColors.Text)
        }
        Slider(
            value = value, onValueChange = onChange, onValueChangeFinished = onDone, valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = VynexColors.Violet, inactiveTrackColor = VynexColors.Stroke,
            ),
        )
    }
}

@Composable
fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(color)
            .border(2.dp, if (selected) Color.White else VynexColors.Stroke, CircleShape)
            .pressable(onClick = onClick),
    )
}

fun formatTime(us: Long): String {
    val totalMs = (us / 1000).coerceAtLeast(0)
    val m = totalMs / 60_000
    val s = (totalMs / 1000) % 60
    val cs = (totalMs % 1000) / 10
    return "%d:%02d.%02d".format(m, s, cs)
}
