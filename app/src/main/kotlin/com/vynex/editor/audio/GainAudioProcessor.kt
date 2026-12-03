package com.vynex.editor.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Per-clip volume with linear fade in/out, for 16-bit PCM and float PCM.
 * Fade timing counts frames since the last flush, so it is exact for export (which plays each item from its start).
 * In preview, seeking into the middle of a clip restarts the count: fades may be audible at the seek point.
 */
@UnstableApi
class GainAudioProcessor(
    private val gain: Float,
    private val fadeInUs: Long,
    private val fadeOutUs: Long,
    /** Item duration in the processor's time base (source time). */
    private val durationUs: Long,
) : BaseAudioProcessor() {

    private var framesSeen = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        val neutral = gain == 1f && fadeInUs <= 0 && fadeOutUs <= 0
        return if (neutral) AudioProcessor.AudioFormat.NOT_SET else inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val fmt = inputAudioFormat
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining).order(ByteOrder.nativeOrder())
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        val channels = fmt.channelCount
        val rate = fmt.sampleRate.toDouble()
        val frames = remaining / fmt.bytesPerFrame
        for (f in 0 until frames) {
            val tUs = ((framesSeen + f) * 1_000_000.0 / rate).toLong()
            val g = gain * envelope(tUs)
            for (ch in 0 until channels) {
                if (fmt.encoding == C.ENCODING_PCM_16BIT) {
                    val s = (input.short * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    out.putShort(s.toShort())
                } else {
                    out.putFloat((input.float * g).coerceIn(-1f, 1f))
                }
            }
        }
        framesSeen += frames
        out.flip()
    }

    private fun envelope(tUs: Long): Float {
        var e = 1f
        if (fadeInUs > 0 && tUs < fadeInUs) e = minOf(e, tUs.toFloat() / fadeInUs)
        if (fadeOutUs > 0 && tUs > durationUs - fadeOutUs) e = minOf(e, ((durationUs - tUs).toFloat() / fadeOutUs).coerceAtLeast(0f))
        return e
    }

    override fun onFlush() { framesSeen = 0 }
    override fun onReset() { framesSeen = 0 }
}
