package com.vynex.editor.engine.effects

import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.RgbMatrix
import com.vynex.core.model.ColorAdjust
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * All per-clip color work (adjustments, filter, fades, transitions, color effects) folded into ONE affine RGB matrix,
 * so it costs a single GPU pass. Matrices here are 4x4 row-major on (r, g, b, 1); [RgbMatrix] wants column-major.
 */
@UnstableApi
class ClipColorEffect(
    private val adjust: ColorAdjust,
    private val filterId: String?,
    private val colorEffects: List<Pair<String, Float>>,
    private val clipStartUs: Long,
    private val durationUs: Long,
    private val fadeInUs: Long,
    private val fadeOutUs: Long,
    /** Transition fades at the clip edges: (durationUs, fade-to-white?). */
    private val edgeIn: Pair<Long, Boolean>?,
    private val edgeOut: Pair<Long, Boolean>?,
) : RgbMatrix {

    private val staticMatrix: FloatArray = buildStatic()

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val t = EffectTime.local(presentationTimeUs, clipStartUs)
        var m = staticMatrix
        for ((id, k) in colorEffects) {
            when (id) {
                "flash_white" -> m = mul(whiteMix(k * pulse(t, 1_000_000L, 0.25f)), m)
                "flash_beat" -> m = mul(scale(1f + 0.6f * k * pulse(t, 500_000L, 0.2f)), m)
                "rgb_cycle" -> m = mul(hueRotate((t / 1_000_000f) * 120f * k), m)
            }
        }
        // Black fades from the clip's own fade in/out.
        var black = 1f
        if (fadeInUs > 0 && t < fadeInUs) black = minOf(black, t.toFloat() / fadeInUs)
        if (fadeOutUs > 0 && t > durationUs - fadeOutUs) black = minOf(black, (durationUs - t).toFloat() / fadeOutUs)
        // Transition dips (half of the transition happens on each side of the cut).
        var white = 0f
        edgeIn?.let { (d, toWhite) -> if (t < d) applyDip(1f - t.toFloat() / d, toWhite).let { (b, w) -> black = minOf(black, b); white = maxOf(white, w) } }
        edgeOut?.let { (d, toWhite) -> if (t > durationUs - d) applyDip(1f - (durationUs - t).toFloat() / d, toWhite).let { (b, w) -> black = minOf(black, b); white = maxOf(white, w) } }
        if (black < 1f) m = mul(scale(black.coerceIn(0f, 1f)), m)
        if (white > 0f) m = mul(whiteMix(white.coerceIn(0f, 1f)), m)
        return toColumnMajor(m)
    }

    /** progress 0 = no dip, 1 = fully black/white at the cut. */
    private fun applyDip(progress: Float, toWhite: Boolean): Pair<Float, Float> =
        if (toWhite) 1f to progress.coerceIn(0f, 1f) else (1f - progress).coerceIn(0f, 1f) to 0f

    private fun buildStatic(): FloatArray {
        var m = identity()
        if (adjust.exposure != 0f) m = mul(scale(2f.pow(adjust.exposure)), m)
        if (adjust.contrast != 0f) {
            val k = 1f + adjust.contrast
            m = mul(affine(k, k, k, 0.5f * (1 - k), 0.5f * (1 - k), 0.5f * (1 - k)), m)
        }
        if (adjust.brightness != 0f) { val b = adjust.brightness * 0.5f; m = mul(affine(1f, 1f, 1f, b, b, b), m) }
        if (adjust.saturation != 0f) m = mul(saturation(1f + adjust.saturation), m)
        filterMatrix(filterId)?.let { m = mul(it, m) }
        for ((id, k) in colorEffects) when (id) {
            "cine_teal_orange" -> m = mul(lerp(identity(), tealOrange(), k), m)
            "retro_sepia" -> m = mul(lerp(identity(), sepia(), k), m)
        }
        return m
    }

    companion object {
        /** Color-effect ids handled by this class (the rest are shaders or motion). */
        val HANDLED = setOf("flash_white", "flash_beat", "rgb_cycle", "cine_teal_orange", "retro_sepia")

        fun filterMatrix(id: String?): FloatArray? = when (id) {
            null -> null
            "vivid" -> mul(saturation(1.35f), affine(1.08f, 1.08f, 1.08f, -0.04f, -0.04f, -0.04f))
            "warm" -> affine(1.08f, 1.0f, 0.88f, 0.02f, 0.01f, 0f)
            "cool" -> affine(0.9f, 1.0f, 1.1f, 0f, 0.01f, 0.03f)
            "mono" -> saturation(0f)
            "noir" -> mul(affine(1.35f, 1.35f, 1.35f, -0.18f, -0.18f, -0.18f), saturation(0f))
            "fade" -> mul(affine(0.82f, 0.82f, 0.85f, 0.1f, 0.1f, 0.1f), saturation(0.8f))
            "sunset" -> mul(affine(1.1f, 0.95f, 0.85f, 0.05f, 0.02f, 0f), saturation(1.15f))
            "mint" -> affine(0.92f, 1.05f, 1.0f, 0f, 0.03f, 0.02f)
            else -> null
        }

        private fun pulse(tUs: Long, periodUs: Long, duty: Float): Float {
            val phase = (tUs.mod(periodUs)).toFloat() / periodUs
            return if (phase < duty) 1f - phase / duty else 0f
        }

        fun identity() = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        fun scale(k: Float) = affine(k, k, k, 0f, 0f, 0f)
        fun affine(r: Float, g: Float, b: Float, or: Float, og: Float, ob: Float) =
            floatArrayOf(r, 0f, 0f, or, 0f, g, 0f, og, 0f, 0f, b, ob, 0f, 0f, 0f, 1f)

        fun whiteMix(a: Float) = affine(1 - a, 1 - a, 1 - a, a, a, a)

        fun saturation(s: Float): FloatArray {
            val lr = 0.2126f; val lg = 0.7152f; val lb = 0.0722f
            return floatArrayOf(
                lr * (1 - s) + s, lg * (1 - s), lb * (1 - s), 0f,
                lr * (1 - s), lg * (1 - s) + s, lb * (1 - s), 0f,
                lr * (1 - s), lg * (1 - s), lb * (1 - s) + s, 0f,
                0f, 0f, 0f, 1f,
            )
        }

        fun sepia() = floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f,
            0.349f, 0.686f, 0.168f, 0f,
            0.272f, 0.534f, 0.131f, 0f,
            0f, 0f, 0f, 1f,
        )

        fun tealOrange() = mul(
            floatArrayOf(
                1.12f, -0.06f, -0.06f, 0.01f,
                -0.02f, 1.02f, 0.0f, 0f,
                -0.08f, 0.04f, 1.10f, 0.02f,
                0f, 0f, 0f, 1f,
            ),
            affine(1.1f, 1.1f, 1.1f, -0.05f, -0.05f, -0.05f),
        )

        fun hueRotate(deg: Float): FloatArray {
            val a = (deg * PI / 180).toFloat()
            val c = kotlin.math.cos(a); val s = sin(a)
            val lr = 0.213f; val lg = 0.715f; val lb = 0.072f
            return floatArrayOf(
                lr + c * (1 - lr) + s * (-lr), lg + c * (-lg) + s * (-lg), lb + c * (-lb) + s * (1 - lb), 0f,
                lr + c * (-lr) + s * 0.143f, lg + c * (1 - lg) + s * 0.140f, lb + c * (-lb) + s * (-0.283f), 0f,
                lr + c * (-lr) + s * (-(1 - lr)), lg + c * (-lg) + s * lg, lb + c * (1 - lb) + s * lb, 0f,
                0f, 0f, 0f, 1f,
            )
        }

        fun lerp(a: FloatArray, b: FloatArray, t: Float) = FloatArray(16) { a[it] + (b[it] - a[it]) * t.coerceIn(0f, 1f) }

        /** Row-major product a * b (apply b first, then a). */
        fun mul(a: FloatArray, b: FloatArray): FloatArray {
            val r = FloatArray(16)
            for (i in 0 until 4) for (j in 0 until 4) {
                var s = 0f
                for (k in 0 until 4) s += a[i * 4 + k] * b[k * 4 + j]
                r[i * 4 + j] = s
            }
            return r
        }

        fun toColumnMajor(m: FloatArray) = FloatArray(16) { idx -> val col = idx / 4; val row = idx % 4; m[row * 4 + col] }
    }
}
