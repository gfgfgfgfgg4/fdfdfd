package com.vynex.editor.engine.effects

import android.graphics.Matrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import com.vynex.core.model.Transform
import kotlin.math.PI
import kotlin.math.sin

/**
 * User transform (position, scale, rotation) plus motion effects (shake, zoom) and the zoom transition,
 * all folded into one matrix so they cost one GPU pass.
 *
 * Works in Media3's NDC space (x right, y up, both in [-1, 1]) of a frame that is already canvas-sized.
 * Rotation is done in an aspect-corrected space so a rotated clip is not sheared on non-square canvases.
 */
@UnstableApi
class ClipTransformEffect(
    private val transform: Transform,
    private val canvasAspect: Float,
    private val motion: List<Pair<String, Float>>,
    private val clipStartUs: Long,
    /** Zoom-in transition at the start of the clip (durationUs) or null. */
    private val zoomInUs: Long?,
) : MatrixTransformation {

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val t = EffectTime.local(presentationTimeUs, clipStartUs)
        val sec = t / 1_000_000f
        var s = transform.scale
        var dx = (transform.centerX - 0.5f) * 2f
        var dy = -(transform.centerY - 0.5f) * 2f
        var rot = transform.rotationDeg

        for ((id, k) in motion) when (id) {
            "shake_soft", "shake_hard" -> {
                val amp = (if (id == "shake_hard") 0.05f else 0.018f) * k
                dx += amp * noise(sec * 23f)
                dy += amp * noise(sec * 19f + 7.3f)
                rot += (if (id == "shake_hard") 2.5f else 0.8f) * k * noise(sec * 13f + 3.1f)
                s *= 1f + amp // hide edges revealed by the shake
            }
            "shake_x" -> { val a = 0.035f * k; dx += a * noise(sec * 29f); s *= 1f + a }
            "shake_y" -> { val a = 0.035f * k; dy += a * noise(sec * 27f + 2.1f); s *= 1f + a }
            "wobble" -> rot += 4f * k * sin(sec * 2f * PI.toFloat() * 0.8f)
            "impact" -> {
                // Punch-in at the clip start: 1 + 0.3k, easing back to 1 over 350 ms.
                val p = (1f - sec / 0.35f).coerceIn(0f, 1f)
                s *= 1f + 0.3f * k * p * p
            }
            "zoom_in" -> s *= 1f + 0.25f * k * minOf(1f, sec / 3f)
            "zoom_pulse" -> s *= 1f + 0.08f * k * pulse(sec, 0.5f)
        }
        if (zoomInUs != null && t < zoomInUs) {
            val p = 1f - t.toFloat() / zoomInUs
            s *= 1f + 0.35f * p * p
        }

        return Matrix().apply {
            setScale(s, s)
            postScale(canvasAspect, 1f)
            postRotate(-rot)
            postScale(1f / canvasAspect, 1f)
            postTranslate(dx, dy)
        }
    }

    companion object {
        val HANDLED = setOf("shake_soft", "shake_hard", "shake_x", "shake_y", "wobble", "impact", "zoom_in", "zoom_pulse")

        /** Smooth pseudo-noise in [-1, 1] from layered sines (deterministic: export == preview). */
        private fun noise(x: Float): Float =
            (sin(x) * 0.5f + sin(x * 2.3f + 1.7f) * 0.3f + sin(x * 5.1f + 4.2f) * 0.2f)

        private fun pulse(sec: Float, period: Float): Float {
            val ph = (sec % period) / period
            return (sin(ph * PI).toFloat()).let { it * it }
        }
    }
}
