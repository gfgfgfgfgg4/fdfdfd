package com.vynex.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextureOverlay
import com.vynex.core.model.Project
import com.vynex.core.model.StickerClip
import com.vynex.core.model.StickerContent
import com.vynex.core.model.TextAnimation
import com.vynex.core.model.TextClip
import com.vynex.core.model.TrackKind
import com.vynex.core.model.Transform
import kotlin.math.max
import kotlin.math.min

/**
 * Text and sticker clips become [BitmapOverlay]s applied at Composition level, so their presentation time is the
 * project timeline time. Bitmaps are rendered once (lazily) at the render target's resolution; animations only
 * change overlay settings (alpha, scale, anchor), which is cheap per frame.
 */
@UnstableApi
class OverlayFactory(
    private val context: Context,
    private val textRenderer: TextRenderer,
    private val targetWidth: Int,
    private val targetHeight: Int,
) {
    fun build(project: Project): List<TextureOverlay> =
        project.tracks.filter { it.kind == TrackKind.OVERLAY && !it.muted }
            // Lower tracks first so higher tracks draw on top.
            .flatMap { t ->
                t.clips.mapNotNull { c ->
                    when (c) {
                        is TextClip -> TextOverlayItem(c)
                        is StickerClip -> StickerOverlayItem(c)
                        else -> null
                    }
                }
            }

    private abstract inner class TimedOverlay(
        private val startUs: Long,
        private val durationUs: Long,
        private val transform: Transform,
        private val animIn: TextAnimation,
        private val animOut: TextAnimation,
    ) : BitmapOverlay() {

        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
            val t = presentationTimeUs - startUs
            if (t < 0 || t >= durationUs) return HIDDEN
            val a = Anim.state(animIn, t, durationUs, entering = true)
            val b = Anim.state(animOut, durationUs - t, durationUs, entering = false)
            val scale = transform.scale * a.scale * b.scale
            return StaticOverlaySettings.Builder()
                .setAlphaScale((a.alpha * b.alpha).coerceIn(0f, 1f))
                .setScale(scale, scale)
                .setRotationDegrees(-transform.rotationDeg)
                .setBackgroundFrameAnchor(
                    (transform.centerX - 0.5f) * 2f,
                    -(transform.centerY - 0.5f) * 2f + a.dy + b.dy,
                )
                .build()
        }
    }

    private inner class TextOverlayItem(private val clip: TextClip) :
        TimedOverlay(clip.startUs, clip.durationUs, clip.transform, clip.animIn, clip.animOut) {
        private var cached: Bitmap? = null
        private var cachedChars = -1

        override fun getBitmap(presentationTimeUs: Long): Bitmap {
            val t = presentationTimeUs - clip.startUs
            val chars = if (clip.animIn == TextAnimation.TYPEWRITER) {
                val typeUs = max(600_000L, clip.durationUs * 2 / 5)
                (clip.text.length * (t.toFloat() / typeUs)).toInt().coerceIn(0, clip.text.length)
            } else clip.text.length
            val current = cached
            if (current != null && chars == cachedChars) return current
            // Render the full text box size even while typing so the layout doesn't jump.
            val visible = clip.text.take(chars) + clip.text.drop(chars).map { if (it == '\n') '\n' else ' ' }.joinToString("")
            return textRenderer.render(visible, clip.style, targetWidth, targetHeight).also {
                cached = it; cachedChars = chars
            }
        }
    }

    private inner class StickerOverlayItem(private val clip: StickerClip) :
        TimedOverlay(clip.startUs, clip.durationUs, clip.transform, clip.animIn, clip.animOut) {
        private val bitmap: Bitmap by lazy {
            when (val c = clip.content) {
                is StickerContent.Emoji -> textRenderer.renderEmoji(c.value, targetHeight)
                is StickerContent.Image -> decodeScaled(Uri.parse(c.uri), (min(targetWidth, targetHeight) * 0.4f).toInt())
            }
        }
        override fun getBitmap(presentationTimeUs: Long): Bitmap = bitmap
    }

    /** Decodes so the longest side is about [maxSide] px; a 1x1 transparent bitmap if the source is unreadable. */
    private fun decodeScaled(uri: Uri, maxSide: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } }
        val longest = max(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        var sample = 1
        while (longest / (sample * 2) >= maxSide) sample *= 2
        val decoded = runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }.getOrNull() ?: return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val k = maxSide.toFloat() / max(decoded.width, decoded.height)
        return Bitmap.createScaledBitmap(decoded, (decoded.width * k).toInt().coerceAtLeast(1), (decoded.height * k).toInt().coerceAtLeast(1), true)
    }

    private companion object {
        val HIDDEN: OverlaySettings = StaticOverlaySettings.Builder().setAlphaScale(0f).build()
    }
}

/** Entry/exit animation curves shared by preview gestures and rendering. */
object Anim {
    data class State(val alpha: Float = 1f, val scale: Float = 1f, val dy: Float = 0f)

    const val DURATION_US = 350_000L

    /** [t] is time since start (entering) or time until end (leaving). */
    fun state(anim: TextAnimation, t: Long, clipDurationUs: Long, entering: Boolean): State {
        val d = min(DURATION_US, clipDurationUs / 2).coerceAtLeast(1)
        if (t >= d) return State()
        val p = (t.toFloat() / d).coerceIn(0f, 1f)
        val e = 1f - (1f - p) * (1f - p) // ease-out
        return when (anim) {
            TextAnimation.NONE -> State()
            TextAnimation.FADE -> State(alpha = e)
            TextAnimation.SLIDE_UP -> State(alpha = e, dy = -(1f - e) * 0.15f * if (entering) 1f else -1f)
            TextAnimation.SLIDE_DOWN -> State(alpha = e, dy = (1f - e) * 0.15f * if (entering) 1f else -1f)
            TextAnimation.ZOOM -> State(alpha = e, scale = 0.6f + 0.4f * e)
            TextAnimation.POP -> State(alpha = min(1f, p * 3f), scale = backOut(p))
            TextAnimation.TYPEWRITER -> if (entering) State() else State(alpha = e)
        }
    }

    private fun backOut(p: Float): Float {
        val c1 = 1.70158f; val c3 = c1 + 1f
        val x = p - 1f
        return (1f + c3 * x * x * x + c1 * x * x).coerceAtLeast(0f)
    }
}
