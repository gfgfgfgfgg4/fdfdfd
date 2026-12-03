package com.vynex.core.effects

enum class EffectCategory(val label: String) {
    GLITCH("Glitch"), SHAKE("Shake"), BLUR("Blur"), FLASH("Flash"), ZOOM("Zoom"),
    RGB("RGB"), VHS("VHS"), CINEMATIC("Cinematic"), RETRO("Retro"), GLOW("Glow"),
}

data class EffectDef(val id: String, val name: String, val category: EffectCategory)

/** Stable ids stored in project files. The Android renderer maps each id to GPU effects (engine/effects). */
object EffectCatalog {
    val all: List<EffectDef> = listOf(
        EffectDef("glitch_digital", "Digital", EffectCategory.GLITCH),
        EffectDef("glitch_slice", "Slice", EffectCategory.GLITCH),
        EffectDef("shake_soft", "Suave", EffectCategory.SHAKE),
        EffectDef("shake_hard", "Forte", EffectCategory.SHAKE),
        EffectDef("shake_x", "Lateral", EffectCategory.SHAKE),
        EffectDef("shake_y", "Vertical", EffectCategory.SHAKE),
        EffectDef("wobble", "Balanço", EffectCategory.SHAKE),
        EffectDef("blur_soft", "Suave", EffectCategory.BLUR),
        EffectDef("blur_dream", "Dream", EffectCategory.BLUR),
        EffectDef("blur_radial", "Zoom blur", EffectCategory.BLUR),
        EffectDef("flash_white", "Branco", EffectCategory.FLASH),
        EffectDef("flash_beat", "Beat", EffectCategory.FLASH),
        EffectDef("zoom_in", "Zoom in", EffectCategory.ZOOM),
        EffectDef("zoom_pulse", "Pulse", EffectCategory.ZOOM),
        EffectDef("impact", "Impacto", EffectCategory.ZOOM),
        EffectDef("rgb_split", "Split", EffectCategory.RGB),
        EffectDef("rgb_cycle", "Cycle", EffectCategory.RGB),
        EffectDef("vhs_tape", "Tape", EffectCategory.VHS),
        EffectDef("cine_teal_orange", "Teal & Orange", EffectCategory.CINEMATIC),
        EffectDef("cine_letterbox", "Letterbox", EffectCategory.CINEMATIC),
        EffectDef("retro_sepia", "Sépia", EffectCategory.RETRO),
        EffectDef("retro_film", "Filme", EffectCategory.RETRO),
        EffectDef("glow", "Glow", EffectCategory.GLOW),
    )

    fun byId(id: String): EffectDef? = all.firstOrNull { it.id == id }
}

data class FilterDef(val id: String, val name: String)

object FilterCatalog {
    val all: List<FilterDef> = listOf(
        FilterDef("vivid", "Vívido"),
        FilterDef("warm", "Quente"),
        FilterDef("cool", "Frio"),
        FilterDef("mono", "P&B"),
        FilterDef("noir", "Noir"),
        FilterDef("fade", "Fade"),
        FilterDef("sunset", "Sunset"),
        FilterDef("mint", "Mint"),
    )
}
