package com.vynex.core.export

import com.vynex.core.model.CanvasFormat
import kotlin.math.roundToInt

enum class ExportResolution(val shortSide: Int, val label: String) {
    P720(720, "720p"),
    P1080(1080, "1080p"),
    P2160(2160, "4K"),
}

enum class ExportQuality(val bitsPerPixel: Float, val label: String) {
    LOW(0.05f, "Leve"),
    MEDIUM(0.09f, "Recomendada"),
    HIGH(0.14f, "Alta"),
}

data class ExportSettings(
    val resolution: ExportResolution = ExportResolution.P1080,
    val frameRate: Int = 30,
    val quality: ExportQuality = ExportQuality.MEDIUM,
) {
    init { require(frameRate in SUPPORTED_FPS) { "Unsupported frame rate $frameRate" } }

    companion object {
        val SUPPORTED_FPS = listOf(24, 30, 60)
    }
}

data class OutputSize(val width: Int, val height: Int)

object ExportMath {
    /** Output size for the canvas aspect with the requested short side; both sides even (encoder requirement). */
    fun outputSize(canvas: CanvasFormat, resolution: ExportResolution): OutputSize {
        val short = resolution.shortSide
        return if (canvas.width <= canvas.height) {
            OutputSize(even(short), even(short * canvas.height.toFloat() / canvas.width))
        } else {
            OutputSize(even(short * canvas.width.toFloat() / canvas.height), even(short))
        }
    }

    /** Target bitrate in bits/s, clamped to [1, 80] Mbps. */
    fun bitrate(size: OutputSize, frameRate: Int, quality: ExportQuality): Int {
        val raw = size.width.toLong() * size.height * frameRate * quality.bitsPerPixel
        return raw.toLong().coerceIn(1_000_000L, 80_000_000L).toInt()
    }

    /** Rough output file size in bytes for a duration (video + 192 kbps audio). */
    fun estimatedBytes(bitrate: Int, durationUs: Long): Long =
        ((bitrate + 192_000L) * durationUs / 1_000_000L) / 8

    private fun even(v: Float): Int = (v.roundToInt() / 2) * 2
    private fun even(v: Int): Int = (v / 2) * 2
}
