package com.vynex.core.presets

import com.vynex.core.model.ColorAdjust
import com.vynex.core.model.EffectRef
import com.vynex.core.model.TextAlign
import com.vynex.core.model.TextAnimation
import com.vynex.core.model.TextStyle
import com.vynex.core.model.TransitionRef
import com.vynex.core.model.TransitionType
import com.vynex.core.model.US_PER_MS

/** Built-in presets. Ids are stable ("b:<slug>") because favorites store them. */
object PresetCatalog {

    private fun fx(vararg e: Pair<String, Float>) = e.map { (id, k) -> EffectRef(id, k) }

    private fun shake(slug: String, name: String, desc: String, vararg e: Pair<String, Float>) =
        Preset("b:$slug", name, PresetCategory.SHAKES, desc, effects = fx(*e))

    private fun effect(slug: String, name: String, desc: String, vararg e: Pair<String, Float>) =
        Preset("b:$slug", name, PresetCategory.EFFECTS, desc, effects = fx(*e))

    private fun cc(slug: String, name: String, desc: String, filter: String?, color: ColorAdjust? = null) =
        Preset("b:$slug", name, PresetCategory.CCS, desc, filterId = filter, color = color)

    private fun transition(slug: String, name: String, desc: String, type: TransitionType, ms: Long) =
        Preset("b:$slug", name, PresetCategory.TRANSITIONS, desc, transition = TransitionRef(type, ms * US_PER_MS))

    private fun text(slug: String, name: String, desc: String, style: TextStyle, aIn: TextAnimation, aOut: TextAnimation, sample: String) =
        Preset("b:$slug", name, PresetCategory.TEXTS, desc, textStyle = style, textAnimIn = aIn, textAnimOut = aOut, sampleText = sample)

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    val all: List<Preset> = listOf(
        // ---- Shakes ----
        shake("shake-subtle", "Sutil", "Tremida leve, quase imperceptível", "shake_soft" to 0.4f),
        shake("shake-soft", "Suave", "Câmera na mão", "shake_soft" to 0.8f),
        shake("shake-medium", "Médio", "Tremida marcada", "shake_hard" to 0.45f),
        shake("shake-heavy", "Pesado", "Tremida forte para drops", "shake_hard" to 1f),
        shake("shake-x", "Lateral", "Vai e volta na horizontal", "shake_x" to 0.8f),
        shake("shake-y", "Vertical", "Batida de cima pra baixo", "shake_y" to 0.8f),
        shake("shake-impact", "Impacto", "Zoom de impacto no início do clipe", "impact" to 1f),
        shake("shake-impact-heavy", "Impacto pesado", "Impacto + tremida forte", "impact" to 1f, "shake_hard" to 0.7f),
        shake("shake-wobble", "Balanço", "Rotação suave de um lado pro outro", "wobble" to 0.8f),
        shake("shake-blur", "Shake com blur", "Tremida com zoom blur", "shake_hard" to 0.6f, "blur_radial" to 0.5f),
        shake("shake-pulse", "Pulse shake", "Tremida + pulso de zoom no ritmo", "shake_soft" to 0.7f, "zoom_pulse" to 0.8f),
        shake("shake-rgb", "RGB shake", "Tremida com separação de cores", "shake_hard" to 0.7f, "rgb_split" to 0.7f),
        shake("shake-beat", "Beat shake", "Lateral + flash no beat", "shake_x" to 0.7f, "flash_beat" to 0.6f),
        shake("shake-zoom-in", "Zoom in lento", "Aproximação contínua", "zoom_in" to 0.8f),

        // ---- Transições ----
        transition("tr-black-fast", "Preto rápido", "Corte com piscada preta", TransitionType.DIP_BLACK, 400),
        transition("tr-black", "Fade preto", "Escurece e volta", TransitionType.DIP_BLACK, 800),
        transition("tr-white", "Fade branco", "Clareia e volta", TransitionType.DIP_WHITE, 700),
        transition("tr-flash", "Flash", "Clarão rápido no corte", TransitionType.FLASH, 300),
        transition("tr-zoom", "Zoom", "Entra com zoom", TransitionType.ZOOM_IN, 500),
        transition("tr-zoom-slow", "Zoom lento", "Zoom longo e suave", TransitionType.ZOOM_IN, 1200),

        // ---- Efeitos ----
        effect("fx-zoom-blur", "Zoom blur", "Desfoque radial do centro", "blur_radial" to 0.8f),
        effect("fx-glow", "Glow", "Brilho nas partes claras", "glow" to 0.8f),
        effect("fx-dream", "Sonho", "Glow + desfoque suave", "glow" to 0.6f, "blur_dream" to 0.6f),
        effect("fx-blur", "Desfoque", "Blur suave", "blur_soft" to 0.8f),
        effect("fx-glitch", "Glitch", "Falhas digitais", "glitch_digital" to 0.8f),
        effect("fx-glitch-heavy", "Glitch pesado", "Glitch + RGB", "glitch_digital" to 1f, "rgb_split" to 0.8f),
        effect("fx-slice", "Slice", "Fatias deslocadas", "glitch_slice" to 0.8f),
        effect("fx-rgb", "RGB split", "Canais de cor separados", "rgb_split" to 0.8f),
        effect("fx-rgb-cycle", "Arco-íris", "Cores girando", "rgb_cycle" to 0.7f),
        effect("fx-vhs", "VHS", "Fita antiga", "vhs_tape" to 0.9f),
        effect("fx-vhs-retro", "VHS retrô", "VHS + grão de filme", "vhs_tape" to 0.8f, "retro_film" to 0.6f),
        effect("fx-film", "Filme", "Grão, vinheta e flicker", "retro_film" to 0.8f),
        effect("fx-cinema", "Cinema", "Barras + teal & orange", "cine_letterbox" to 0.8f, "cine_teal_orange" to 0.8f),
        effect("fx-flash", "Flash", "Piscadas brancas", "flash_white" to 0.8f),
        effect("fx-sepia", "Sépia", "Tom antigo", "retro_sepia" to 0.9f),

        // ---- CCs ----
        cc("cc-vivid", "Vívido", "Cores fortes", "vivid"),
        cc("cc-warm", "Quente", "Tons dourados", "warm"),
        cc("cc-cool", "Frio", "Tons azulados", "cool"),
        cc("cc-mono", "P&B", "Preto e branco", "mono"),
        cc("cc-noir", "Noir", "P&B com contraste alto", "noir"),
        cc("cc-fade", "Fade", "Desbotado e suave", "fade"),
        cc("cc-sunset", "Sunset", "Pôr do sol", "sunset"),
        cc("cc-mint", "Mint", "Verde fresco", "mint"),
        cc("cc-contrast", "Contraste", "Mais punch", null, ColorAdjust(contrast = 0.35f, saturation = 0.1f)),
        cc("cc-dark", "Dark mood", "Escuro e dessaturado", null, ColorAdjust(contrast = 0.25f, saturation = -0.3f, exposure = -0.45f)),
        cc("cc-bright", "Claro", "Mais luz", null, ColorAdjust(brightness = 0.06f, exposure = 0.4f)),
        cc("cc-teal", "Teal", "Frio com contraste", "cool", ColorAdjust(contrast = 0.2f, saturation = 0.15f)),
        cc("cc-desat", "Dessaturado", "Cores lavadas", null, ColorAdjust(saturation = -0.55f, contrast = 0.15f)),

        // ---- Textos ----
        text("tx-classic", "Clássico", "Branco com contorno",
            TextStyle(outlineColor = BLACK, outlineWidth = 0.12f), TextAnimation.FADE, TextAnimation.FADE, "TÍTULO"),
        text("tx-impact", "Impacto", "Grande e pesado, entra com pop",
            TextStyle(fontId = "sans-serif-black", size = 0.07f, outlineWidth = 0.1f), TextAnimation.POP, TextAnimation.ZOOM, "BOOM"),
        text("tx-neon", "Neon", "Ciano com brilho",
            TextStyle(color = 0xFF22D3EE.toInt(), shadowColor = 0xFF22D3EE.toInt(), shadowRadius = 0.35f), TextAnimation.FADE, TextAnimation.FADE, "NEON"),
        text("tx-caption", "Legenda", "Caixa escura atrás do texto",
            TextStyle(size = 0.032f, bold = false, backgroundEnabled = true), TextAnimation.FADE, TextAnimation.FADE, "Sua legenda aqui"),
        text("tx-typewriter", "Máquina", "Aparece letra por letra",
            TextStyle(fontId = "monospace", size = 0.035f, backgroundEnabled = true), TextAnimation.TYPEWRITER, TextAnimation.FADE, "digitando..."),
        text("tx-elegant", "Elegante", "Serifada em itálico",
            TextStyle(fontId = "serif", bold = false, italic = true, size = 0.05f, shadowRadius = 0.15f), TextAnimation.SLIDE_UP, TextAnimation.FADE, "Elegante"),
        text("tx-meme", "Meme", "Amarelo com contorno preto",
            TextStyle(fontId = "sans-serif-condensed", color = 0xFFFFE14D.toInt(), outlineWidth = 0.16f, size = 0.06f), TextAnimation.POP, TextAnimation.NONE, "QUANDO..."),
        text("tx-pink", "Rosa pop", "Rosa com contorno branco",
            TextStyle(color = 0xFFFF4D9D.toInt(), outlineColor = WHITE, outlineWidth = 0.1f, size = 0.055f), TextAnimation.ZOOM, TextAnimation.ZOOM, "POP"),
        text("tx-minimal", "Minimal", "Pequeno e limpo",
            TextStyle(size = 0.028f, bold = false, align = TextAlign.CENTER), TextAnimation.SLIDE_UP, TextAnimation.SLIDE_DOWN, "minimal"),
        text("tx-shadow", "Sombra", "Branco com sombra forte",
            TextStyle(size = 0.05f, shadowRadius = 0.3f, shadowColor = 0xCC000000.toInt()), TextAnimation.SLIDE_DOWN, TextAnimation.FADE, "SOMBRA"),
    )

    fun byCategory(c: PresetCategory) = all.filter { it.category == c }

    /** Deterministic "today's highlights": rotates through the catalog by day. */
    fun featured(epochDay: Long, count: Int = 5): List<Preset> {
        val pool = all.filter { it.category != PresetCategory.TEXTS }
        if (pool.isEmpty()) return emptyList()
        val start = (epochDay * 7).mod(pool.size.toLong()).toInt()
        return (0 until minOf(count, pool.size)).map { pool[(start + it * 3) % pool.size] }.distinct()
    }
}
