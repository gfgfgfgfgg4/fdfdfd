package com.vynex.core.presets

import com.vynex.core.effects.EffectCatalog
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaSource
import com.vynex.core.model.MediaType
import com.vynex.core.model.Project
import com.vynex.core.model.TextClip
import com.vynex.core.model.US_PER_SECOND
import com.vynex.core.timeline.TimelineEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PresetApplierTest {
    private var n = 0
    private val engine = TimelineEngine { "id${n++}" }
    private val applier = PresetApplier(engine) { "id${n++}" }
    private val s = US_PER_SECOND

    private fun twoClips(): Project = engine.insertMain(
        Project("p", "T", 0, 0),
        listOf(MediaSource("v1", MediaType.VIDEO, 5 * s, 1080, 1920, true), MediaSource("v2", MediaType.VIDEO, 5 * s, 1080, 1920, true)),
    )

    private fun byId(id: String) = PresetCatalog.all.first { it.id == id }

    @Test fun catalogIdsUniqueAndEffectsKnown() {
        assertEquals(PresetCatalog.all.size, PresetCatalog.all.map { it.id }.toSet().size)
        PresetCatalog.all.flatMap { it.effects }.forEach { assertTrue(EffectCatalog.byId(it.id) != null, "unknown effect ${it.id}") }
        PresetCategory.entries.forEach { assertTrue(PresetCatalog.byCategory(it).isNotEmpty()) }
    }

    @Test fun shakeReplacesPreviousShake() {
        var p = twoClips()
        val id = p.mainTrack.clips[0].id
        p = (applier.apply(p, byId("b:shake-heavy"), id, 0) as ApplyResult.Ok).project
        p = (applier.apply(p, byId("b:shake-x"), id, 0) as ApplyResult.Ok).project
        assertEquals(listOf("shake_x"), (p.mainTrack.clips[0] as MediaClip).effects.map { it.id })
    }

    @Test fun transitionOnFirstClipGoesToSecond() {
        val p0 = twoClips()
        val r = applier.apply(p0, byId("b:tr-flash"), p0.mainTrack.clips[0].id, 0) as ApplyResult.Ok
        assertEquals(p0.mainTrack.clips[1].id, r.selectId)
        assertTrue((r.project.mainTrack.clips[1] as MediaClip).transitionIn != null)
    }

    @Test fun textPresetCreatesClipAtPlayhead() {
        val r = applier.apply(twoClips(), byId("b:tx-neon"), null, 2 * s) as ApplyResult.Ok
        val t = r.project.tracks.flatMap { it.clips }.filterIsInstance<TextClip>().single()
        assertEquals(2 * s, t.startUs)
        assertEquals(r.selectId, t.id)
    }

    @Test fun visualPresetWithoutVideoIsRejected() {
        assertIs<ApplyResult.Rejected>(applier.apply(Project("p", "T", 0, 0), byId("b:cc-noir"), null, 0))
    }

    @Test fun featuredIsStableAndDistinct() {
        val a = PresetCatalog.featured(20_000)
        assertEquals(a, PresetCatalog.featured(20_000))
        assertEquals(a.size, a.toSet().size)
    }
}
