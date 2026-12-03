package com.vynex.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.vynex.core.model.TextAlign
import com.vynex.core.model.TextStyle
import kotlin.math.ceil

data class FontDef(val id: String, val label: String)

/** System families plus any .ttf/.otf dropped into assets/fonts/ (id = "asset:<file>"). */
class FontCatalog(private val context: Context) {
    val fonts: List<FontDef> by lazy {
        val system = listOf(
            FontDef("sans", "Sans"), FontDef("sans-serif-black", "Black"), FontDef("sans-serif-condensed", "Condensed"),
            FontDef("serif", "Serif"), FontDef("monospace", "Mono"), FontDef("casual", "Casual"), FontDef("cursive", "Cursive"),
        )
        val assets = runCatching { context.assets.list("fonts").orEmpty() }.getOrDefault(emptyArray())
            .filter { it.endsWith(".ttf", true) || it.endsWith(".otf", true) }
            .map { FontDef("asset:$it", it.substringBeforeLast('.')) }
        system + assets
    }

    private val cache = HashMap<String, Typeface>()

    fun typeface(id: String, bold: Boolean, italic: Boolean): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC; bold -> Typeface.BOLD; italic -> Typeface.ITALIC; else -> Typeface.NORMAL
        }
        val base = cache.getOrPut(id) {
            if (id.startsWith("asset:")) {
                runCatching { Typeface.createFromAsset(context.assets, "fonts/" + id.removePrefix("asset:")) }
                    .getOrDefault(Typeface.DEFAULT)
            } else Typeface.create(if (id == "sans") "sans-serif" else id, Typeface.NORMAL)
        }
        return Typeface.create(base, style)
    }
}

/**
 * Renders styled text to a bitmap sized for a render target of [targetHeight] px.
 * Outline is a stroke pass under the fill; shadow is a blur layer on the fill; background is a rounded box.
 */
class TextRenderer(private val fonts: FontCatalog) {

    fun render(text: String, style: TextStyle, targetWidth: Int, targetHeight: Int): Bitmap {
        val sizePx = (style.size * targetHeight).coerceAtLeast(6f)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = sizePx
            typeface = fonts.typeface(style.fontId, style.bold, style.italic)
            color = style.color
        }
        val align = when (style.align) {
            TextAlign.START -> Layout.Alignment.ALIGN_NORMAL
            TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val content = text.ifEmpty { " " }
        val maxWidth = (targetWidth * 0.9f).toInt().coerceAtLeast(1)
        val measured = ceil(content.lines().maxOf { paint.measureText(it) }).toInt().coerceIn(1, maxWidth)
        val layout = StaticLayout.Builder.obtain(content, 0, content.length, paint, measured)
            .setAlignment(align).setIncludePad(false).build()

        val outline = style.outlineWidth * sizePx
        val shadow = style.shadowRadius * sizePx
        val pad = (if (style.backgroundEnabled) sizePx * 0.35f else 0f) + outline + shadow * 1.5f + 2f
        val w = ceil(layout.width + pad * 2).toInt()
        val h = ceil(layout.height + pad * 2).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        if (style.backgroundEnabled) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.backgroundColor }
            val r = sizePx * 0.25f
            canvas.drawRoundRect(RectF(outline, outline, w - outline, h - outline), r, r, bg)
        }
        canvas.save()
        canvas.translate(pad, pad)
        if (outline > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = outline * 2f
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = style.outlineColor
            layout.draw(canvas)
        }
        paint.style = Paint.Style.FILL
        paint.color = style.color
        if (shadow > 0f) paint.setShadowLayer(shadow, shadow * 0.3f, shadow * 0.3f, style.shadowColor)
        layout.draw(canvas)
        canvas.restore()
        return bmp
    }

    fun renderEmoji(emoji: String, targetHeight: Int): Bitmap {
        val sizePx = targetHeight * 0.12f
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sizePx }
        val w = ceil(paint.measureText(emoji)).toInt().coerceAtLeast(1) + 8
        val fm = paint.fontMetrics
        val h = ceil(fm.descent - fm.ascent).toInt() + 8
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(emoji, 4f, 4f - fm.ascent, paint)
        return bmp
    }
}
