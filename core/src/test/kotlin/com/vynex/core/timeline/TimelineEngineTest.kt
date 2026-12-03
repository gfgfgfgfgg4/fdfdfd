package com.vynex.core.timeline

import com.vynex.core.export.ExportMath
import com.vynex.core.export.ExportQuality
import com.vynex.core.export.ExportResolution
import com.vynex.core.model.AudioClip
import com.vynex.core.model.CanvasFormat
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaSource
import com.vynex.core.model.MediaType
import com.vynex.core.model.Project
import com.vynex.core.model.TextClip
import com.vynex.core.model.TrackKind
import com.vynex.core.model.US_PER_SECOND
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TimelineEngineTest {
    private var n = 0
    private val engine = TimelineEngine { "id${n++}" }
    private val s = US_PER_SECOND

    private fun video(sec: Long) = MediaSource("content://v$sec", MediaType.VIDEO, sec * s, 1080, 1920, true)
    private fun empty() = Project("p", "Test", 0, 0)

    @Test fun insertMainLaysOutContiguously() {
        val p = engine.insertMain(empty(), listOf(video(5), video(3)))
        val clips = p.mainTrack.clips
        assertEquals(listOf(0L, 5 * s), clips.map { it.startUs })
        assertEquals(8 * s, p.durationUs)
    }

    @Test fun splitMapsSourceTimeWithSpeed() {
        var p = engine.insertMain(empty(), listOf(video(10)))
        val id = p.mainTrack.clips[0].id
        p = engine.setSpeed(p, id, 2f)          // 10 s source -> 5 s on timeline
        assertEquals(5 * s, p.durationUs)
        p = engine.split(p, id, 2 * s)
        val (a, b) = p.mainTrack.clips.map { it as MediaClip }
        assertEquals(4 * s, a.sourceOutUs)      // 2 s timeline * 2x = 4 s source
        assertEquals(4 * s, b.sourceInUs)
        assertEquals(2 * s, b.startUs)
        assertEquals(5 * s, p.durationUs)
    }

    @Test fun splitAtEdgeIsNoOp() {
        val p = engine.insertMain(empty(), listOf(video(5)))
        assertSame(p, engine.split(p, p.mainTrack.clips[0].id, 50_000))
    }

    @Test fun deleteRipplesMainTrack() {
        var p = engine.insertMain(empty(), listOf(video(5), video(3), video(2)))
        p = engine.delete(p, p.mainTrack.clips[0].id)
        assertEquals(listOf(0L, 3 * s), p.mainTrack.clips.map { it.startUs })
    }

    @Test fun duplicateAndMoveMain() {
        var p = engine.insertMain(empty(), listOf(video(5), video(3)))
        val first = p.mainTrack.clips[0].id
        p = engine.duplicate(p, first)
        assertEquals(3, p.mainTrack.clips.size)
        assertEquals(13 * s, p.durationUs)
        p = engine.moveMain(p, first, 2)
        assertEquals(first, p.mainTrack.clips[2].id)
        assertEquals(8 * s, p.mainTrack.clips[2].startUs)
    }

    @Test fun overlappingFreeClipsGoToNewTrack() {
        var p = empty()
        p = engine.insertFree(p, TextClip("t1", 0, 3 * s, "A"))
        p = engine.insertFree(p, TextClip("t2", 2 * s, 3 * s, "B"))
        p = engine.insertFree(p, TextClip("t3", 3 * s, 1 * s, "C"))
        val overlay = p.tracks.filter { it.kind == TrackKind.OVERLAY }
        assertEquals(2, overlay.size)
        assertEquals(listOf("t1", "t3"), overlay[0].clips.map { it.id })
    }

    @Test fun trimMainStartAdjustsSourceIn() {
        var p = engine.insertMain(empty(), listOf(video(10), video(4)))
        val id = p.mainTrack.clips[0].id
        p = engine.trim(p, id, TrimEdge.START, 3 * s)
        val c = p.mainTrack.clips[0] as MediaClip
        assertEquals(3 * s, c.sourceInUs)
        assertEquals(0L, c.startUs)
        assertEquals(7 * s, p.mainTrack.clips[1].startUs)
    }

    @Test fun trimEndCannotExceedSource() {
        var p = engine.insertMain(empty(), listOf(video(4)))
        p = engine.trim(p, p.mainTrack.clips[0].id, TrimEdge.END, 100 * s)
        assertEquals(4 * s, p.durationUs)
    }

    @Test fun trimFreeClampsToNeighbour() {
        var p = empty()
        val src = MediaSource("content://a", MediaType.AUDIO, 60 * s)
        p = engine.insertFree(p, AudioClip("a1", src, 0, 0, 5 * s))
        p = engine.insertFree(p, AudioClip("a2", src, 8 * s, 0, 5 * s))
        p = engine.trim(p, "a1", TrimEdge.END, 20 * s)
        assertEquals(8 * s, engine.find(p, "a1")!!.second.endUs)
    }

    @Test fun projectJsonRoundTrip() {
        var p = engine.insertMain(empty(), listOf(video(5)))
        p = engine.insertFree(p, TextClip("t", 0, s, "Olá"))
        val json = Json { encodeDefaults = true }
        val back = json.decodeFromString(Project.serializer(), json.encodeToString(Project.serializer(), p))
        assertEquals(p, back)
    }

    @Test fun exportSizeIsEvenAndMatchesAspect() {
        val size = ExportMath.outputSize(CanvasFormat.PORTRAIT_9_16, ExportResolution.P1080)
        assertEquals(1080, size.width); assertEquals(1920, size.height)
        val sq = ExportMath.outputSize(CanvasFormat.PORTRAIT_4_5, ExportResolution.P720)
        assertEquals(720, sq.width); assertEquals(900, sq.height)
        val br = ExportMath.bitrate(size, 30, ExportQuality.MEDIUM)
        assertTrue(br in 4_000_000..8_000_000)
    }
}
