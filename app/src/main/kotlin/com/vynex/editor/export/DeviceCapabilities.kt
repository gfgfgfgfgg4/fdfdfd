package com.vynex.editor.export

import android.media.MediaCodecList
import android.media.MediaFormat
import com.vynex.core.export.ExportResolution
import com.vynex.core.export.OutputSize

/** Queries the device's hardware encoders; 4K is offered only when an encoder reports the size and rate. */
object DeviceCapabilities {
    private val encoders by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }
    }

    fun supports(mime: String, size: OutputSize, fps: Int): Boolean = encoders.any { info ->
        info.supportedTypes.any { it.equals(mime, ignoreCase = true) } && runCatching {
            val caps = info.getCapabilitiesForType(mime).videoCapabilities ?: return@runCatching false
            caps.areSizeAndRateSupported(size.width, size.height, fps.toDouble()) ||
                caps.areSizeAndRateSupported(size.height, size.width, fps.toDouble())
        }.getOrDefault(false)
    }

    /** Prefers H.264 for compatibility; falls back to HEVC when only HEVC can encode the size (often 4K). */
    fun pickVideoMime(size: OutputSize, fps: Int): String? = when {
        supports(MediaFormat.MIMETYPE_VIDEO_AVC, size, fps) -> MediaFormat.MIMETYPE_VIDEO_AVC
        supports(MediaFormat.MIMETYPE_VIDEO_HEVC, size, fps) -> MediaFormat.MIMETYPE_VIDEO_HEVC
        else -> null
    }

    fun supportsResolution(resolution: ExportResolution, size: OutputSize, fps: Int): Boolean =
        resolution != ExportResolution.P2160 || pickVideoMime(size, fps) != null
}
