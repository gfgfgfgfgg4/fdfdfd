package com.vynex.core.presets

import com.vynex.core.effects.EffectCatalog
import com.vynex.core.effects.EffectCategory
import com.vynex.core.model.ColorAdjust
import com.vynex.core.model.EffectRef
import com.vynex.core.model.MediaClip
import com.vynex.core.model.Project
import com.vynex.core.model.TextAnimation
import com.vynex.core.model.TextClip
import com.vynex.core.model.TextStyle
import com.vynex.core.model.TransitionRef
import com.vynex.core.model.US_PER_SECOND
import com.vynex.core.timeline.TimelineEngine
import kotlinx.serialization.Serializable

@Serializable
enum class PresetCategory(val label: String, val subtitle: String) {
    SHAKES("Shakes", "Tremidas de câmera, do sutil ao pesado"),
    TRANSITIONS("Transições", "Zoom, flash e troca de cena"),
    EFFECTS("Efeitos", "Glitch, blur, glow, VHS e mais"),
    CCS("CCs", "Correções e looks de cor"),
    TEXTS("Textos", "Estilos prontos de título e legenda"),
}

/**
 * A reusable look. Only the fields relevant to its category are used:
 * SHAKES/EFFECTS -> [effects]; CCS -> [filterId] + [color]; TRANSITIONS -> [transition]; TEXTS -> text fields.
 */
@Serializable
data class Preset(
    val id: String,
    val name: String,
    val category: PresetCategory,
    val description: String = "",
    val effects: List<EffectRef> = emptyList(),
    val filterId: String? = null,
    val color: ColorAdjust? = null,
    val transition: TransitionRef? = null,
    val textStyle: TextStyle? = null,
    val textAnimIn: TextAnimation? = null,
    val textAnimOut: TextAnimation? = null,
    val sampleText: String? = null,
    val builtIn: Boolean = true,
) {
    /** Text used by search: name, description, category and effect names. */
    val searchText: String by lazy {
        buildString {
            append(name).append(' ').append(description).append(' ').append(category.label).append(' ')
            effects.forEach { e -> append(e.id).append(' ').append(EffectCatalog.byId(e.id)?.name.orEmpty()).append(' ') }
            filterId?.let { append(it) }
        }.lowercase()
    }
}

sealed interface ApplyResult {
    data class Ok(val project: Project, val selectId: String?) : ApplyResult
    data class Rejected(val reason: String) : ApplyResult
}

/** Pure application of a preset to a project (no Android); undo/preview is handled by the caller. */
class PresetApplier(private val engine: TimelineEngine, private val newId: () -> String) {

    /**
     * [targetId]: selected clip, if any. Visual presets fall back to the main clip under [playheadUs].
     * Effects in the categories the preset touches are replaced, so re-applying a shake swaps it instead of stacking.
     */
    fun apply(project: Project, preset: Preset, targetId: String?, playheadUs: Long): ApplyResult {
        if (preset.category == PresetCategory.TEXTS) return applyText(project, preset, targetId, playheadUs)

        val target = (targetId?.let { engine.find(project, it)?.second } as? MediaClip)
            ?: engine.mainClipAt(project, playheadUs)
            ?: project.mainTrack.clips.lastOrNull() as MediaClip?
            ?: return ApplyResult.Rejected("Adicione um vídeo primeiro")

        return when (preset.category) {
            PresetCategory.SHAKES, PresetCategory.EFFECTS -> {
                val touched = preset.effects.mapNotNull { EffectCatalog.byId(it.id)?.category }.toSet()
                val p = engine.update(project, target.id) { c ->
                    val m = c as MediaClip
                    m.copy(effects = m.effects.filterNot { EffectCatalog.byId(it.id)?.category in touched } + preset.effects)
                }
                ApplyResult.Ok(p, target.id)
            }
            PresetCategory.CCS -> {
                val p = engine.update(project, target.id) { c ->
                    (c as MediaClip).copy(filterId = preset.filterId, color = preset.color ?: ColorAdjust())
                }
                ApplyResult.Ok(p, target.id)
            }
            PresetCategory.TRANSITIONS -> {
                val mains = project.mainTrack.clips
                // A transition belongs to the cut before a clip; on the first clip use the cut after it.
                val idx = mains.indexOfFirst { it.id == target.id }
                val receiver = (if (idx == 0) mains.getOrNull(1) else target)
                    ?: return ApplyResult.Rejected("Transições precisam de pelo menos 2 clipes")
                val p = engine.update(project, receiver.id) { c -> (c as MediaClip).copy(transitionIn = preset.transition) }
                ApplyResult.Ok(p, receiver.id)
            }
            PresetCategory.TEXTS -> error("handled above")
        }
    }

    private fun applyText(project: Project, preset: Preset, targetId: String?, playheadUs: Long): ApplyResult {
        val style = preset.textStyle ?: TextStyle()
        val existing = targetId?.let { engine.find(project, it)?.second } as? TextClip
        if (existing != null) {
            val p = engine.update(project, existing.id) { c ->
                (c as TextClip).copy(
                    style = style,
                    animIn = preset.textAnimIn ?: c.animIn,
                    animOut = preset.textAnimOut ?: c.animOut,
                )
            }
            return ApplyResult.Ok(p, existing.id)
        }
        val clip = TextClip(
            id = newId(), startUs = playheadUs, durationUs = 3 * US_PER_SECOND,
            text = preset.sampleText ?: preset.name, style = style,
            animIn = preset.textAnimIn ?: TextAnimation.FADE, animOut = preset.textAnimOut ?: TextAnimation.FADE,
        )
        return ApplyResult.Ok(engine.insertFree(project, clip), clip.id)
    }

    companion object {
        private val MOTION = setOf(EffectCategory.SHAKE, EffectCategory.ZOOM)

        /** Builds a user preset from a clip's current look. */
        fun fromClip(id: String, name: String, clip: MediaClip): Preset {
            val hasColor = clip.filterId != null || !clip.color.isNeutral
            val category = when {
                clip.effects.isNotEmpty() && clip.effects.all { EffectCatalog.byId(it.id)?.category in MOTION } -> PresetCategory.SHAKES
                clip.effects.isNotEmpty() -> PresetCategory.EFFECTS
                hasColor -> PresetCategory.CCS
                clip.transitionIn != null -> PresetCategory.TRANSITIONS
                else -> PresetCategory.EFFECTS
            }
            return Preset(
                id = id, name = name, category = category, description = "Seu preset",
                effects = clip.effects,
                filterId = clip.filterId, color = clip.color.takeIf { !it.isNeutral },
                transition = clip.transitionIn, builtIn = false,
            )
        }
    }
}
