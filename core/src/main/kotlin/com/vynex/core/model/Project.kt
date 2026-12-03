package com.vynex.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** All timeline times are microseconds (Long). Positions are canvas-normalized: (0,0) top-left, (1,1) bottom-right. */
const val US_PER_MS = 1_000L
const val US_PER_SECOND = 1_000_000L

@Serializable
data class Project(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val canvas: CanvasFormat = CanvasFormat.PORTRAIT_9_16,
    val tracks: List<Track> = listOf(Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN)),
    val schemaVersion: Int = CURRENT_SCHEMA,
) {
    val mainTrack: Track get() = tracks.first { it.kind == TrackKind.MAIN }
    val durationUs: Long get() = tracks.maxOfOrNull { t -> t.clips.maxOfOrNull { it.endUs } ?: 0L } ?: 0L

    companion object {
        const val MAIN_TRACK_ID = "main"
        const val CURRENT_SCHEMA = 1
    }
}

@Serializable
enum class CanvasFormat(val width: Int, val height: Int, val label: String) {
    PORTRAIT_9_16(1080, 1920, "9:16"),
    LANDSCAPE_16_9(1920, 1080, "16:9"),
    SQUARE_1_1(1080, 1080, "1:1"),
    PORTRAIT_4_5(1080, 1350, "4:5");

    val aspect: Float get() = width.toFloat() / height
}

@Serializable
enum class TrackKind { MAIN, OVERLAY, AUDIO }

@Serializable
data class Track(
    val id: String,
    val kind: TrackKind,
    val clips: List<Clip> = emptyList(),
    val muted: Boolean = false,
    val volume: Float = 1f,
)

@Serializable
enum class MediaType { VIDEO, IMAGE, AUDIO }

@Serializable
data class MediaSource(
    val uri: String,
    val type: MediaType,
    /** Intrinsic duration. Images have no intrinsic duration and use [IMAGE_MAX_US] as the trim limit. */
    val durationUs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val hasAudio: Boolean = false,
    val displayName: String = "",
) {
    val maxSourceUs: Long get() = if (type == MediaType.IMAGE) IMAGE_MAX_US else durationUs

    companion object {
        const val IMAGE_DEFAULT_US = 3 * US_PER_SECOND
        const val IMAGE_MAX_US = 60 * 60 * US_PER_SECOND
    }
}

@Serializable
data class Transform(
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
) {
    val isIdentity: Boolean get() = centerX == 0.5f && centerY == 0.5f && scale == 1f && rotationDeg == 0f
}

/** Each value is 0 at neutral. brightness/contrast/saturation in [-1, 1], exposure in EV [-2, 2]. */
@Serializable
data class ColorAdjust(
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val exposure: Float = 0f,
) {
    val isNeutral: Boolean get() = brightness == 0f && contrast == 0f && saturation == 0f && exposure == 0f
}

@Serializable
data class EffectRef(val id: String, val intensity: Float = 1f)

@Serializable
enum class TransitionType { DIP_BLACK, DIP_WHITE, FLASH, ZOOM_IN, CROSSFADE }

@Serializable
data class TransitionRef(val type: TransitionType, val durationUs: Long = 500 * US_PER_MS)

@Serializable
enum class TextAnimation { NONE, FADE, SLIDE_UP, SLIDE_DOWN, ZOOM, POP, TYPEWRITER }

@Serializable
enum class TextAlign { START, CENTER, END }

@Serializable
data class TextStyle(
    val fontId: String = "sans",
    /** Font size as a fraction of the canvas height. */
    val size: Float = 0.045f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val bold: Boolean = true,
    val italic: Boolean = false,
    val align: TextAlign = TextAlign.CENTER,
    val outlineColor: Int = 0xFF000000.toInt(),
    /** Outline width as a fraction of the font size; 0 disables. */
    val outlineWidth: Float = 0f,
    val shadowColor: Int = 0x99000000.toInt(),
    /** Shadow blur radius as a fraction of the font size; 0 disables. */
    val shadowRadius: Float = 0f,
    val backgroundColor: Int = 0xCC000000.toInt(),
    val backgroundEnabled: Boolean = false,
)

@Serializable
enum class AudioRole { MUSIC, SFX, VOICE }

@Serializable
sealed interface StickerContent {
    @Serializable @SerialName("emoji")
    data class Emoji(val value: String) : StickerContent

    @Serializable @SerialName("image")
    data class Image(val uri: String, val width: Int, val height: Int) : StickerContent
}

@Serializable
sealed interface Clip {
    val id: String
    val startUs: Long
    val durationUs: Long
    val endUs: Long get() = startUs + durationUs

    fun withStart(startUs: Long): Clip
    fun withId(id: String): Clip
}

/** Video or image on the main track. Timeline duration = (sourceOut - sourceIn) / speed. */
@Serializable @SerialName("media")
data class MediaClip(
    override val id: String,
    val source: MediaSource,
    override val startUs: Long,
    val sourceInUs: Long,
    val sourceOutUs: Long,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val fadeInUs: Long = 0,
    val fadeOutUs: Long = 0,
    val transform: Transform = Transform(),
    val color: ColorAdjust = ColorAdjust(),
    val filterId: String? = null,
    val effects: List<EffectRef> = emptyList(),
    /** Transition into this clip from the previous clip on the main track. */
    val transitionIn: TransitionRef? = null,
    val reversed: Boolean = false,
) : Clip {
    override val durationUs: Long get() = ((sourceOutUs - sourceInUs) / speed).toLong()
    override fun withStart(startUs: Long) = copy(startUs = startUs)
    override fun withId(id: String) = copy(id = id)
}

@Serializable @SerialName("audio")
data class AudioClip(
    override val id: String,
    val source: MediaSource,
    override val startUs: Long,
    val sourceInUs: Long,
    val sourceOutUs: Long,
    val role: AudioRole = AudioRole.MUSIC,
    val volume: Float = 1f,
    val fadeInUs: Long = 0,
    val fadeOutUs: Long = 0,
) : Clip {
    override val durationUs: Long get() = sourceOutUs - sourceInUs
    override fun withStart(startUs: Long) = copy(startUs = startUs)
    override fun withId(id: String) = copy(id = id)
}

@Serializable @SerialName("text")
data class TextClip(
    override val id: String,
    override val startUs: Long,
    override val durationUs: Long,
    val text: String,
    val style: TextStyle = TextStyle(),
    val transform: Transform = Transform(centerY = 0.75f),
    val animIn: TextAnimation = TextAnimation.FADE,
    val animOut: TextAnimation = TextAnimation.FADE,
) : Clip {
    override fun withStart(startUs: Long) = copy(startUs = startUs)
    override fun withId(id: String) = copy(id = id)
}

@Serializable @SerialName("sticker")
data class StickerClip(
    override val id: String,
    override val startUs: Long,
    override val durationUs: Long,
    val content: StickerContent,
    val transform: Transform = Transform(),
    val animIn: TextAnimation = TextAnimation.POP,
    val animOut: TextAnimation = TextAnimation.FADE,
) : Clip {
    override fun withStart(startUs: Long) = copy(startUs = startUs)
    override fun withId(id: String) = copy(id = id)
}

/** Which kind of track a clip type lives on. */
fun Clip.trackKind(): TrackKind = when (this) {
    is MediaClip -> TrackKind.MAIN
    is AudioClip -> TrackKind.AUDIO
    is TextClip, is StickerClip -> TrackKind.OVERLAY
}
