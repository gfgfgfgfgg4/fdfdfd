package com.vynex.editor.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import com.vynex.core.model.AudioClip
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaType
import com.vynex.core.model.Project
import com.vynex.core.model.Track
import com.vynex.core.model.TrackKind
import com.vynex.core.model.TransitionType
import com.vynex.editor.audio.GainAudioProcessor
import com.vynex.editor.engine.effects.ClipColorEffect
import com.vynex.editor.engine.effects.ClipTransformEffect
import com.vynex.editor.engine.effects.ShaderEffect
import com.vynex.editor.engine.effects.TimestampProbe

/** Output frame size and rate the composition renders at. Preview uses a smaller target than export. */
data class RenderTarget(val width: Int, val height: Int, val frameRate: Int, val forExport: Boolean)

class UnsupportedEditException(message: String) : Exception(message)

/**
 * The editing engine's single translation point: immutable [Project] -> Media3 [Composition].
 * Preview ([com.vynex.editor.render.PreviewController]) and export ([com.vynex.editor.export.ExportController])
 * both call this, so what you see is what you export.
 *
 * Layout:
 *  - sequence 0: main track (video + audio), each clip fitted to the canvas, then transform/color/effects;
 *  - sequences 1..n: one audio-only sequence per AUDIO track, with gaps between clips;
 *  - composition effects: text/sticker overlays, then frame-rate limiting for export.
 */
@UnstableApi
class CompositionFactory(private val context: Context, private val textRenderer: TextRenderer) {

    private val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    @Throws(UnsupportedEditException::class)
    fun build(project: Project, target: RenderTarget): Composition {
        val main = project.mainTrack.clips.filterIsInstance<MediaClip>()
        if (main.isEmpty()) throw UnsupportedEditException("Adicione um vídeo ou imagem à timeline")
        main.firstOrNull { it.reversed }?.let { throw UnsupportedEditException("Reverse ainda não é suportado pelo motor") }

        val mainGain = if (project.mainTrack.muted) 0f else project.mainTrack.volume
        val aspect = target.width.toFloat() / target.height
        val items = main.mapIndexed { i, clip ->
            mainItem(clip, next = main.getOrNull(i + 1), target, aspect, mainGain)
        }
        val sequences = mutableListOf(
            EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)).addItems(items).build(),
        )
        project.tracks.filter { it.kind == TrackKind.AUDIO && !it.muted }
            .mapNotNullTo(sequences) { audioSequence(it) }

        val overlays = OverlayFactory(context, textRenderer, target.width, target.height).build(project)
        val compositionEffects = buildList<Effect> {
            if (overlays.isNotEmpty()) add(OverlayEffect(ImmutableList.copyOf(overlays)))
            if (target.forExport && target.frameRate < 60) add(FrameDropEffect.createDefaultFrameDropEffect(target.frameRate.toFloat()))
        }
        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), compositionEffects))
            .build()
    }

    private fun mainItem(clip: MediaClip, next: MediaClip?, target: RenderTarget, aspect: Float, trackGain: Float): EditedMediaItem {
        val src = clip.source
        val mediaItem = if (src.type == MediaType.IMAGE) {
            MediaItem.Builder().setUri(src.uri).setImageDurationMs((clip.sourceOutUs - clip.sourceInUs) / 1000).build()
        } else {
            MediaItem.Builder().setUri(src.uri).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.sourceInUs / 1000)
                    .setEndPositionMs(clip.sourceOutUs / 1000)
                    .build(),
            ).build()
        }

        val effectPairs = clip.effects.map { it.id to it.intensity }
        val tIn = clip.transitionIn
        val tOut = next?.transitionIn
        // Each side of a cut takes half of the transition.
        fun dip(type: TransitionType?, d: Long?): Pair<Long, Boolean>? = when (type) {
            TransitionType.DIP_BLACK -> d!! / 2 to false
            TransitionType.DIP_WHITE, TransitionType.FLASH -> d!! / 2 to true
            else -> null
        }

        val video = buildList<Effect> {
            if (debuggable) add(TimestampProbe(src.displayName, clip.startUs))
            add(Presentation.createForWidthAndHeight(target.width, target.height, Presentation.LAYOUT_SCALE_TO_FIT))
            add(
                ClipTransformEffect(
                    clip.transform, aspect,
                    effectPairs.filter { it.first in ClipTransformEffect.HANDLED },
                    clip.startUs,
                    zoomInUs = if (tIn?.type == TransitionType.ZOOM_IN) tIn.durationUs else null,
                ),
            )
            val colorFx = effectPairs.filter { it.first in ClipColorEffect.HANDLED }
            val edgeIn = dip(tIn?.type, tIn?.durationUs)
            val edgeOut = dip(tOut?.type, tOut?.durationUs)
            if (!clip.color.isNeutral || clip.filterId != null || colorFx.isNotEmpty() ||
                clip.fadeInUs > 0 || clip.fadeOutUs > 0 || edgeIn != null || edgeOut != null
            ) {
                add(ClipColorEffect(clip.color, clip.filterId, colorFx, clip.startUs, clip.durationUs, clip.fadeInUs, clip.fadeOutUs, edgeIn, edgeOut))
            }
            effectPairs.filter { it.first in ShaderEffect.HANDLED }.forEach { (id, k) -> add(ShaderEffect(id, k, clip.startUs)) }
        }

        val gain = clip.volume * trackGain
        val audio = buildList<AudioProcessor> {
            if (src.hasAudio && (gain != 1f || clip.fadeInUs > 0 || clip.fadeOutUs > 0)) {
                val speed = clip.speed
                add(
                    GainAudioProcessor(
                        gain,
                        (clip.fadeInUs * speed).toLong(),
                        (clip.fadeOutUs * speed).toLong(),
                        clip.sourceOutUs - clip.sourceInUs,
                    ),
                )
            }
        }

        val builder = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(audio, video))
            .setRemoveAudio(!src.hasAudio || gain == 0f)
        if (src.type == MediaType.IMAGE) {
            builder.setDurationUs(clip.sourceOutUs - clip.sourceInUs).setFrameRate(target.frameRate)
        } else {
            // CompositionPlayer requires the (pre-clipping) media duration on every item.
            builder.setDurationUs(src.durationUs)
            if (clip.speed != 1f) builder.setSpeed(ConstantSpeed(clip.speed))
        }
        return builder.build()
    }

    private fun audioSequence(track: Track): EditedMediaItemSequence? {
        val clips = track.clips.filterIsInstance<AudioClip>().sortedBy { it.startUs }
        if (clips.isEmpty()) return null
        val b = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        var cursor = 0L
        for (c in clips) {
            if (c.startUs > cursor) b.addGap(c.startUs - cursor)
            val item = MediaItem.Builder().setUri(c.source.uri).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.sourceInUs / 1000)
                    .setEndPositionMs(c.sourceOutUs / 1000)
                    .build(),
            ).build()
            val gain = c.volume * track.volume
            val processors = if (gain != 1f || c.fadeInUs > 0 || c.fadeOutUs > 0) {
                listOf<AudioProcessor>(GainAudioProcessor(gain, c.fadeInUs, c.fadeOutUs, c.durationUs))
            } else emptyList()
            b.addItem(
                EditedMediaItem.Builder(item)
                    .setRemoveVideo(true)
                    .setDurationUs(c.source.durationUs)
                    .setEffects(Effects(processors, emptyList()))
                    .build(),
            )
            cursor = c.endUs
        }
        return b.build()
    }
}

@UnstableApi
private class ConstantSpeed(private val speed: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long): Float = speed
    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}
