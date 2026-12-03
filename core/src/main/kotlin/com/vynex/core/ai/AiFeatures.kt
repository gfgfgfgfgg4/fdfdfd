package com.vynex.core.ai

import com.vynex.core.model.ColorAdjust
import com.vynex.core.model.MediaSource
import com.vynex.core.model.Project
import com.vynex.core.model.TextClip

/**
 * Extension points for future AI features. The editor only talks to these interfaces through [AiRegistry];
 * an implementation (on-device model, ML Kit, server API) is registered at app start without touching the editor.
 * Every result is a plain model edit, so AI output stays undoable and serializable like any manual edit.
 */
interface AiFeature {
    val id: String
    val displayName: String
    /** false when the device or configuration can't run it; the UI hides the action. */
    suspend fun isAvailable(): Boolean
}

fun interface ProgressSink { fun onProgress(fraction: Float) }

/** Automatic captions: speech-to-text into timed [TextClip]s. */
interface CaptionGenerator : AiFeature {
    suspend fun generate(source: MediaSource, languageTag: String, progress: ProgressSink): List<TextClip>
}

/** Background removal: produces a per-frame alpha matte as a new media file (e.g. VP9 with alpha or PNG sequence). */
interface BackgroundRemover : AiFeature {
    suspend fun removeBackground(source: MediaSource, outputDir: String, progress: ProgressSink): MediaSource
}

data class TrackedBox(val timeUs: Long, val cx: Float, val cy: Float, val w: Float, val h: Float)

/** Object tracking: canvas-normalized boxes over time, used to drive a clip's Transform keyframes. */
interface ObjectTracker : AiFeature {
    suspend fun track(source: MediaSource, startUs: Long, initial: TrackedBox, progress: ProgressSink): List<TrackedBox>
}

/** Automatic enhancement: suggests a color adjustment for a clip. */
interface AutoEnhancer : AiFeature {
    suspend fun suggest(source: MediaSource, atUs: Long): ColorAdjust
}

/** Beat detection for auto-sync: beat times in microseconds of the audio source. */
interface BeatDetector : AiFeature {
    suspend fun detectBeats(source: MediaSource, progress: ProgressSink): List<Long>
}

/** Effect generation from a prompt: returns an edited project (e.g. effects placed on beats). */
interface EffectGenerator : AiFeature {
    suspend fun apply(project: Project, prompt: String, progress: ProgressSink): Project
}

class AiRegistry {
    private val features = linkedMapOf<String, AiFeature>()

    fun register(feature: AiFeature) { features[feature.id] = feature }

    inline fun <reified T : AiFeature> get(): T? = all().filterIsInstance<T>().firstOrNull()

    fun all(): List<AiFeature> = features.values.toList()
}
