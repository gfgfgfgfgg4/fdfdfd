package com.vynex.core.timeline

import com.vynex.core.model.AudioClip
import com.vynex.core.model.Clip
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaSource
import com.vynex.core.model.MediaType
import com.vynex.core.model.Project
import com.vynex.core.model.StickerClip
import com.vynex.core.model.TextClip
import com.vynex.core.model.Track
import com.vynex.core.model.TrackKind
import com.vynex.core.model.US_PER_MS
import com.vynex.core.model.trackKind
import java.util.UUID

enum class TrimEdge { START, END }

/**
 * Pure, immutable timeline operations. Every function returns a new [Project]; invalid requests return the input
 * unchanged, so callers can compare by reference to detect a no-op.
 *
 * Rules:
 *  - The MAIN track is magnetic: clips are contiguous from 0 in list order (like CapCut's main track).
 *  - OVERLAY and AUDIO tracks are free: clips keep their own start; a clip never overlaps another on the same track.
 *    If a placement would overlap, the clip goes to the first free track of that kind, or a new track.
 */
class TimelineEngine(private val newId: () -> String = { UUID.randomUUID().toString() }) {

    // ---------- queries ----------

    fun find(project: Project, clipId: String): Pair<Track, Clip>? {
        for (t in project.tracks) for (c in t.clips) if (c.id == clipId) return t to c
        return null
    }

    fun mainClipAt(project: Project, timeUs: Long): MediaClip? =
        project.mainTrack.clips.firstOrNull { timeUs >= it.startUs && timeUs < it.endUs } as MediaClip?

    /** Edges of every clip plus [extra] points, used for snapping while dragging. */
    fun snapPoints(project: Project, excludeClipId: String?, extra: List<Long> = emptyList()): List<Long> =
        buildList {
            add(0L)
            addAll(extra)
            project.tracks.forEach { t ->
                t.clips.forEach { c -> if (c.id != excludeClipId) { add(c.startUs); add(c.endUs) } }
            }
        }.distinct().sorted()

    fun snap(valueUs: Long, points: List<Long>, thresholdUs: Long): Long {
        val nearest = points.minByOrNull { kotlin.math.abs(it - valueUs) } ?: return valueUs
        return if (kotlin.math.abs(nearest - valueUs) <= thresholdUs) nearest else valueUs
    }

    // ---------- insertion ----------

    /** Appends media to the main track at [index] (default: end). Images get [MediaSource.IMAGE_DEFAULT_US]. */
    fun insertMain(project: Project, sources: List<MediaSource>, index: Int? = null): Project {
        val usable = sources.filter { it.type != MediaType.AUDIO && (it.type == MediaType.IMAGE || it.durationUs > MIN_CLIP_US) }
        if (usable.isEmpty()) return project
        val main = project.mainTrack
        val at = (index ?: main.clips.size).coerceIn(0, main.clips.size)
        val newClips = usable.map { src ->
            MediaClip(
                id = newId(),
                source = src,
                startUs = 0,
                sourceInUs = 0,
                sourceOutUs = if (src.type == MediaType.IMAGE) MediaSource.IMAGE_DEFAULT_US else src.durationUs,
            )
        }
        val clips = main.clips.toMutableList().apply { addAll(at, newClips) }
        return project.replaceTrack(main.copy(clips = layoutMain(clips)))
    }

    /** Places a free clip (text, sticker, audio) at its own startUs on the first free track of its kind. */
    fun insertFree(project: Project, clip: Clip): Project {
        val kind = clip.trackKind()
        require(kind != TrackKind.MAIN) { "Main-track clips go through insertMain" }
        val c = clip.withStart(clip.startUs.coerceAtLeast(0))
        return placeOnFreeTrack(project, c, kind, preferredTrackId = null)
    }

    // ---------- editing ----------

    /** Splits the clip at timeline time [atUs]. Both halves must be at least [MIN_CLIP_US]. */
    fun split(project: Project, clipId: String, atUs: Long): Project {
        val (track, clip) = find(project, clipId) ?: return project
        if (atUs - clip.startUs < MIN_CLIP_US || clip.endUs - atUs < MIN_CLIP_US) return project
        val offsetUs = atUs - clip.startUs
        val (left, right) = when (clip) {
            is MediaClip -> {
                val cut = clip.sourceInUs + (offsetUs * clip.speed).toLong()
                clip.copy(sourceOutUs = cut, fadeOutUs = 0) to
                    clip.copy(id = newId(), startUs = atUs, sourceInUs = cut, fadeInUs = 0, transitionIn = null)
            }
            is AudioClip -> {
                val cut = clip.sourceInUs + offsetUs
                clip.copy(sourceOutUs = cut, fadeOutUs = 0) to
                    clip.copy(id = newId(), startUs = atUs, sourceInUs = cut, fadeInUs = 0)
            }
            is TextClip -> clip.copy(durationUs = offsetUs) to
                clip.copy(id = newId(), startUs = atUs, durationUs = clip.durationUs - offsetUs)
            is StickerClip -> clip.copy(durationUs = offsetUs) to
                clip.copy(id = newId(), startUs = atUs, durationUs = clip.durationUs - offsetUs)
        }
        val idx = track.clips.indexOfFirst { it.id == clipId }
        val clips = track.clips.toMutableList().apply { set(idx, left); add(idx + 1, right) }
        return project.replaceTrack(track.withClips(clips))
    }

    fun delete(project: Project, clipId: String): Project {
        val (track, _) = find(project, clipId) ?: return project
        val clips = track.clips.filterNot { it.id == clipId }
        return project.replaceTrack(track.withClips(clips)).dropEmptyFreeTracks()
    }

    /** Duplicates right after the original (main track) or at the original's end time (free tracks). */
    fun duplicate(project: Project, clipId: String): Project {
        val (track, clip) = find(project, clipId) ?: return project
        val copy = clip.withId(newId())
        return if (track.kind == TrackKind.MAIN) {
            val idx = track.clips.indexOfFirst { it.id == clipId }
            val clips = track.clips.toMutableList().apply { add(idx + 1, copy) }
            project.replaceTrack(track.withClips(clips))
        } else {
            placeOnFreeTrack(project, copy.withStart(clip.endUs), track.kind, preferredTrackId = track.id)
        }
    }

    /** Reorders a main-track clip to [toIndex]. */
    fun moveMain(project: Project, clipId: String, toIndex: Int): Project {
        val main = project.mainTrack
        val from = main.clips.indexOfFirst { it.id == clipId }
        if (from < 0) return project
        val to = toIndex.coerceIn(0, main.clips.lastIndex)
        if (from == to) return project
        val clips = main.clips.toMutableList().apply { add(to, removeAt(from)) }
        return project.replaceTrack(main.withClips(clips))
    }

    /** Moves a free clip to [newStartUs], keeping it on its track when free, otherwise relocating it. */
    fun moveFree(project: Project, clipId: String, newStartUs: Long): Project {
        val (track, clip) = find(project, clipId) ?: return project
        if (track.kind == TrackKind.MAIN) return project
        val without = project.replaceTrack(track.withClips(track.clips.filterNot { it.id == clipId }))
        return placeOnFreeTrack(without, clip.withStart(newStartUs.coerceAtLeast(0)), track.kind, preferredTrackId = track.id)
            .dropEmptyFreeTracks()
    }

    /**
     * Moves one edge of a clip to timeline time [edgeUs]. On the main track the start edge trims the source in-point
     * and the following clips ripple. Free clips that would overlap a neighbour are clamped to it.
     */
    fun trim(project: Project, clipId: String, edge: TrimEdge, edgeUs: Long): Project {
        val (track, clip) = find(project, clipId) ?: return project
        val (lo, hi) = freeNeighbourBounds(track, clip)
        val trimmed: Clip = when (clip) {
            is MediaClip -> trimMedia(clip, edge, edgeUs, track.kind == TrackKind.MAIN, lo, hi)
            is AudioClip -> trimAudio(clip, edge, edgeUs, lo, hi)
            is TextClip -> trimPlain(clip.startUs, clip.endUs, edge, edgeUs, lo, hi)
                .let { (s, e) -> clip.copy(startUs = s, durationUs = e - s) }
            is StickerClip -> trimPlain(clip.startUs, clip.endUs, edge, edgeUs, lo, hi)
                .let { (s, e) -> clip.copy(startUs = s, durationUs = e - s) }
        }
        if (trimmed == clip) return project
        val clips = track.clips.map { if (it.id == clipId) trimmed else it }
        return project.replaceTrack(track.withClips(clips))
    }

    fun setSpeed(project: Project, clipId: String, speed: Float): Project =
        update(project, clipId) { c -> if (c is MediaClip) c.copy(speed = speed.coerceIn(MIN_SPEED, MAX_SPEED)) else c }

    /** Generic property edit. Timing changes on the main track are re-laid-out automatically. */
    fun update(project: Project, clipId: String, transform: (Clip) -> Clip): Project {
        val (track, clip) = find(project, clipId) ?: return project
        val updated = transform(clip)
        if (updated == clip) return project
        require(updated.id == clip.id && updated.trackKind() == clip.trackKind()) { "update must keep id and type" }
        return project.replaceTrack(track.withClips(track.clips.map { if (it.id == clipId) updated else it }))
    }

    fun setTrackMuted(project: Project, trackId: String, muted: Boolean): Project {
        val track = project.tracks.firstOrNull { it.id == trackId } ?: return project
        return project.replaceTrack(track.copy(muted = muted))
    }

    // ---------- internals ----------

    private fun trimMedia(c: MediaClip, edge: TrimEdge, edgeUs: Long, magnetic: Boolean, lo: Long, hi: Long): MediaClip {
        val minSrc = (MIN_CLIP_US * c.speed).toLong()
        return when (edge) {
            TrimEdge.START -> {
                val earliest = if (magnetic) c.startUs - (c.sourceInUs / c.speed).toLong() else maxOf(lo, c.startUs - (c.sourceInUs / c.speed).toLong())
                val newStart = edgeUs.coerceIn(earliest, c.endUs - MIN_CLIP_US)
                val newIn = (c.sourceInUs + ((newStart - c.startUs) * c.speed).toLong()).coerceIn(0, c.sourceOutUs - minSrc)
                c.copy(sourceInUs = newIn, startUs = if (magnetic) c.startUs else newStart)
            }
            TrimEdge.END -> {
                val newEnd = edgeUs.coerceIn(c.startUs + MIN_CLIP_US, if (magnetic) Long.MAX_VALUE else hi)
                val newOut = (c.sourceInUs + ((newEnd - c.startUs) * c.speed).toLong())
                    .coerceIn(c.sourceInUs + minSrc, c.source.maxSourceUs)
                c.copy(sourceOutUs = newOut)
            }
        }
    }

    private fun trimAudio(c: AudioClip, edge: TrimEdge, edgeUs: Long, lo: Long, hi: Long): AudioClip = when (edge) {
        TrimEdge.START -> {
            val newStart = edgeUs.coerceIn(maxOf(lo, c.startUs - c.sourceInUs), c.endUs - MIN_CLIP_US)
            c.copy(startUs = newStart, sourceInUs = c.sourceInUs + (newStart - c.startUs))
        }
        TrimEdge.END -> {
            val newEnd = edgeUs.coerceIn(c.startUs + MIN_CLIP_US, minOf(hi, c.startUs + (c.source.durationUs - c.sourceInUs)))
            c.copy(sourceOutUs = c.sourceInUs + (newEnd - c.startUs))
        }
    }

    private fun trimPlain(start: Long, end: Long, edge: TrimEdge, edgeUs: Long, lo: Long, hi: Long): Pair<Long, Long> =
        when (edge) {
            TrimEdge.START -> edgeUs.coerceIn(lo, end - MIN_CLIP_US) to end
            TrimEdge.END -> start to edgeUs.coerceIn(start + MIN_CLIP_US, hi)
        }

    /** For free tracks: the end of the previous clip and the start of the next clip. */
    private fun freeNeighbourBounds(track: Track, clip: Clip): Pair<Long, Long> {
        if (track.kind == TrackKind.MAIN) return 0L to Long.MAX_VALUE
        val others = track.clips.filter { it.id != clip.id }
        val lo = others.filter { it.endUs <= clip.startUs }.maxOfOrNull { it.endUs } ?: 0L
        val hi = others.filter { it.startUs >= clip.endUs }.minOfOrNull { it.startUs } ?: Long.MAX_VALUE
        return lo to hi
    }

    private fun placeOnFreeTrack(project: Project, clip: Clip, kind: TrackKind, preferredTrackId: String?): Project {
        val candidates = project.tracks.filter { it.kind == kind }
            .sortedBy { if (it.id == preferredTrackId) 0 else 1 }
        val target = candidates.firstOrNull { t -> t.clips.none { overlaps(it, clip) } }
        return if (target != null) {
            project.replaceTrack(target.withClips(target.clips + clip))
        } else {
            project.copy(tracks = project.tracks + Track(id = newId(), kind = kind, clips = listOf(clip)))
        }
    }

    private fun overlaps(a: Clip, b: Clip) = a.startUs < b.endUs && b.startUs < a.endUs

    private fun Track.withClips(clips: List<Clip>): Track =
        if (kind == TrackKind.MAIN) copy(clips = layoutMain(clips)) else copy(clips = clips.sortedBy { it.startUs })

    private fun layoutMain(clips: List<Clip>): List<Clip> {
        var t = 0L
        return clips.mapIndexed { i, c ->
            var mc = c as MediaClip
            if (i == 0 && mc.transitionIn != null) mc = mc.copy(transitionIn = null)
            val placed = mc.withStart(t)
            t += placed.durationUs
            placed
        }
    }

    private fun Project.replaceTrack(track: Track): Project =
        copy(tracks = tracks.map { if (it.id == track.id) track else it })

    private fun Project.dropEmptyFreeTracks(): Project =
        copy(tracks = tracks.filter { it.kind == TrackKind.MAIN || it.clips.isNotEmpty() })

    companion object {
        const val MIN_CLIP_US = 100 * US_PER_MS
        const val MIN_SPEED = 0.1f
        const val MAX_SPEED = 10f
    }
}
