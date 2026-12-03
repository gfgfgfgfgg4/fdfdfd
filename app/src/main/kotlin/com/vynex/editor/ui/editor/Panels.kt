package com.vynex.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vynex.core.effects.EffectCatalog
import com.vynex.core.effects.EffectCategory
import com.vynex.core.effects.FilterCatalog
import com.vynex.core.model.AudioClip
import com.vynex.core.model.AudioRole
import com.vynex.core.model.CanvasFormat
import com.vynex.core.model.Clip
import com.vynex.core.model.ColorAdjust
import com.vynex.core.model.EffectRef
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaType
import com.vynex.core.model.Project
import com.vynex.core.model.StickerClip
import com.vynex.core.model.TextAlign
import com.vynex.core.model.TextAnimation
import com.vynex.core.model.TextClip
import com.vynex.core.model.Transform
import com.vynex.core.model.TransitionRef
import com.vynex.core.model.TransitionType
import com.vynex.core.model.US_PER_MS
import com.vynex.editor.ui.components.Chip
import com.vynex.editor.ui.components.ColorDot
import com.vynex.editor.ui.components.LabeledSlider
import com.vynex.editor.ui.components.pressable
import com.vynex.editor.ui.theme.VynexColors
import kotlin.math.max
import kotlin.math.roundToInt

private val PALETTE = listOf(
    Color.White, Color.Black, Color(0xFFFF4D4D), Color(0xFFFFB547), Color(0xFFFFE14D),
    Color(0xFF3DDC97), Color(0xFF22D3EE), Color(0xFF4D7CFF), Color(0xFF7C5CFF), Color(0xFFFF4D9D),
)

private val EMOJIS = listOf(
    "😀", "😂", "😍", "😎", "🤯", "😭", "👀", "🔥", "💯", "✨", "🎉", "❤️", "👍", "👏",
    "💥", "⭐", "⚡", "🎵", "📌", "✅", "❌", "➡️", "⬆️", "💬",
)

private val ANIMS = listOf(
    TextAnimation.NONE to "Nenhuma", TextAnimation.FADE to "Fade", TextAnimation.SLIDE_UP to "Subir",
    TextAnimation.SLIDE_DOWN to "Descer", TextAnimation.ZOOM to "Zoom", TextAnimation.POP to "Pop",
)

@Composable
fun PanelHost(
    vm: EditorViewModel,
    panel: Panel,
    project: Project,
    selected: Clip?,
    onPickAudio: (AudioRole) -> Unit,
    onRecordToggle: () -> Unit,
    recording: Boolean,
) {
    Column(Modifier.fillMaxWidth().height(300.dp).background(VynexColors.Surface)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title(panel), fontWeight = FontWeight.SemiBold, color = VynexColors.Text, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(VynexColors.Violet).pressable { vm.closePanel() },
                contentAlignment = Alignment.Center,
            ) { Text("✓", color = Color.White) }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            when (panel) {
                Panel.SPEED -> (selected as? MediaClip)?.let { SpeedPanel(vm, it) }
                Panel.VOLUME -> selected?.let { VolumePanel(vm, it, project) }
                Panel.FADE -> selected?.let { FadePanel(vm, it) }
                Panel.ADJUST -> (selected as? MediaClip)?.let { AdjustPanel(vm, it) }
                Panel.FILTERS -> (selected as? MediaClip)?.let { FiltersPanel(vm, it) }
                Panel.EFFECTS -> (selected as? MediaClip)?.let { EffectsPanel(vm, it) }
                Panel.TRANSITION -> (selected as? MediaClip)?.let { TransitionPanel(vm, it, project) }
                Panel.TRANSFORM -> selected?.let { TransformPanel(vm, it, project) }
                Panel.TEXT_EDIT -> (selected as? TextClip)?.let { TextEditPanel(vm, it) }
                Panel.TEXT_STYLE -> (selected as? TextClip)?.let { TextStylePanel(vm, it) }
                Panel.TEXT_ANIM -> selected?.let { AnimPanel(vm, it) }
                Panel.STICKERS -> StickerPanel(vm)
                Panel.CANVAS -> CanvasPanel(vm, project)
                Panel.AUDIO_ADD -> AudioAddPanel(onPickAudio, onRecordToggle, recording)
                Panel.NONE -> Unit
            }
        }
    }
}

private fun title(p: Panel) = when (p) {
    Panel.SPEED -> "Velocidade"; Panel.VOLUME -> "Volume"; Panel.FADE -> "Fade in/out"; Panel.ADJUST -> "Ajustes"
    Panel.FILTERS -> "Filtros"; Panel.EFFECTS -> "Efeitos"; Panel.TRANSITION -> "Transição"; Panel.TRANSFORM -> "Posição e tamanho"
    Panel.TEXT_EDIT -> "Texto"; Panel.TEXT_STYLE -> "Estilo do texto"; Panel.TEXT_ANIM -> "Animação"
    Panel.STICKERS -> "Stickers"; Panel.CANVAS -> "Formato"; Panel.AUDIO_ADD -> "Áudio"; Panel.NONE -> ""
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun SpeedPanel(vm: EditorViewModel, c: MediaClip) {
    if (c.source.type == MediaType.IMAGE) { Hint("Imagens não têm velocidade; ajuste a duração arrastando as bordas do clipe."); return }
    ChipRow {
        listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 5f).forEach { s ->
            Chip("${s}x", c.speed == s) { vm.setSpeedLive(s); vm.commitLive() }
        }
    }
    LabeledSlider("Velocidade", c.speed, 0.1f..10f, { "%.2fx".format(it) }, { vm.setSpeedLive((it * 20).roundToInt() / 20f) }, vm::commitLive)
    Hint("Duração na timeline: ${"%.1f".format(c.durationUs / 1e6)} s")
}

@Composable
private fun VolumePanel(vm: EditorViewModel, c: Clip, project: Project) {
    val volume = when (c) { is MediaClip -> c.volume; is AudioClip -> c.volume; else -> return }
    LabeledSlider("Volume do clipe", volume, 0f..2f, { "${(it * 100).roundToInt()}%" }, { v ->
        vm.updateSelectedLive { x -> when (x) { is MediaClip -> x.copy(volume = v); is AudioClip -> x.copy(volume = v); else -> x } }
    }, vm::commitLive)
    val track = project.tracks.first { t -> t.clips.any { it.id == c.id } }
    ChipRow {
        Chip(if (track.muted) "Faixa silenciada" else "Silenciar faixa", track.muted) { vm.toggleTrackMute(track.id) }
        Chip("Mudo", volume == 0f) {
            vm.updateSelected { x -> when (x) { is MediaClip -> x.copy(volume = if (volume == 0f) 1f else 0f); is AudioClip -> x.copy(volume = if (volume == 0f) 1f else 0f); else -> x } }
        }
    }
}

@Composable
private fun FadePanel(vm: EditorViewModel, c: Clip) {
    val (fi, fo) = when (c) { is MediaClip -> c.fadeInUs to c.fadeOutUs; is AudioClip -> c.fadeInUs to c.fadeOutUs; else -> return }
    val maxS = (c.durationUs / 2 / 1e6f).coerceAtMost(5f).coerceAtLeast(0.1f)
    fun set(inUs: Long?, outUs: Long?) = vm.updateSelectedLive { x ->
        when (x) {
            is MediaClip -> x.copy(fadeInUs = inUs ?: x.fadeInUs, fadeOutUs = outUs ?: x.fadeOutUs)
            is AudioClip -> x.copy(fadeInUs = inUs ?: x.fadeInUs, fadeOutUs = outUs ?: x.fadeOutUs)
            else -> x
        }
    }
    LabeledSlider("Fade in", fi / 1e6f, 0f..maxS, { "%.1f s".format(it) }, { set((it * 1e6).toLong(), null) }, vm::commitLive)
    LabeledSlider("Fade out", fo / 1e6f, 0f..maxS, { "%.1f s".format(it) }, { set(null, (it * 1e6).toLong()) }, vm::commitLive)
    if (c is MediaClip) Hint("Em vídeo, o fade escurece a imagem e abaixa o áudio juntos.")
}

@Composable
private fun AdjustPanel(vm: EditorViewModel, c: MediaClip) {
    fun set(f: (ColorAdjust) -> ColorAdjust) = vm.updateSelectedLive { (it as MediaClip).copy(color = f(it.color)) }
    val pct: (Float) -> String = { "${(it * 100).roundToInt()}" }
    LabeledSlider("Brilho", c.color.brightness, -1f..1f, pct, { v -> set { it.copy(brightness = v) } }, vm::commitLive)
    LabeledSlider("Contraste", c.color.contrast, -1f..1f, pct, { v -> set { it.copy(contrast = v) } }, vm::commitLive)
    LabeledSlider("Saturação", c.color.saturation, -1f..1f, pct, { v -> set { it.copy(saturation = v) } }, vm::commitLive)
    LabeledSlider("Exposição", c.color.exposure, -2f..2f, { "%.1f EV".format(it) }, { v -> set { it.copy(exposure = v) } }, vm::commitLive)
    ChipRow { Chip("Redefinir", false) { vm.updateSelected { (it as MediaClip).copy(color = ColorAdjust()) } } }
}

@Composable
private fun FiltersPanel(vm: EditorViewModel, c: MediaClip) {
    ChipRow {
        Chip("Nenhum", c.filterId == null) { vm.updateSelected { (it as MediaClip).copy(filterId = null) } }
        FilterCatalog.all.forEach { f -> Chip(f.name, c.filterId == f.id) { vm.updateSelected { (it as MediaClip).copy(filterId = f.id) } } }
    }
    Hint("O filtro é aplicado ao clipe inteiro, combinado com os ajustes.")
}

@Composable
private fun EffectsPanel(vm: EditorViewModel, c: MediaClip) {
    var category by remember { mutableStateOf(EffectCategory.GLITCH) }
    ChipRow { EffectCategory.entries.forEach { cat -> Chip(cat.label, category == cat) { category = cat } } }
    ChipRow {
        EffectCatalog.all.filter { it.category == category }.forEach { e ->
            val on = c.effects.any { it.id == e.id }
            Chip(e.name, on) {
                vm.updateSelected { x ->
                    val m = x as MediaClip
                    m.copy(effects = if (on) m.effects.filterNot { it.id == e.id } else m.effects + EffectRef(e.id))
                }
            }
        }
    }
    val last = c.effects.lastOrNull()
    if (last != null) {
        LabeledSlider("Intensidade: ${EffectCatalog.byId(last.id)?.name ?: last.id}", last.intensity, 0f..1f, { "${(it * 100).roundToInt()}%" }, { v ->
            vm.updateSelectedLive { x -> val m = x as MediaClip; m.copy(effects = m.effects.dropLast(1) + last.copy(intensity = v)) }
        }, vm::commitLive)
    }
    Hint("Efeitos ativos: ${c.effects.size}. Toque de novo para remover.")
}

@Composable
private fun TransitionPanel(vm: EditorViewModel, c: MediaClip, project: Project) {
    if (project.mainTrack.clips.firstOrNull()?.id == c.id) { Hint("A transição fica entre o clipe anterior e este. Selecione o segundo clipe ou um posterior."); return }
    val types = listOf(null to "Nenhuma", TransitionType.DIP_BLACK to "Preto", TransitionType.DIP_WHITE to "Branco",
        TransitionType.FLASH to "Flash", TransitionType.ZOOM_IN to "Zoom")
    ChipRow {
        types.forEach { (t, label) ->
            Chip(label, c.transitionIn?.type == t) {
                vm.updateSelected { (it as MediaClip).copy(transitionIn = t?.let { type -> TransitionRef(type, c.transitionIn?.durationUs ?: (500 * US_PER_MS)) }) }
            }
        }
        Chip("Crossfade (em breve)", false, enabled = false) {}
    }
    c.transitionIn?.let { tr ->
        LabeledSlider("Duração", tr.durationUs / 1e6f, 0.2f..1.5f, { "%.1f s".format(it) }, { v ->
            vm.updateSelectedLive { x -> (x as MediaClip).copy(transitionIn = tr.copy(durationUs = (v * 1e6).toLong())) }
        }, vm::commitLive)
    }
}

@Composable
private fun TransformPanel(vm: EditorViewModel, c: Clip, project: Project) {
    val t = transformOf(c) ?: return
    fun set(f: (Transform) -> Transform) = vm.updateSelectedLive { withTransform(it, f(transformOf(it)!!)) }
    LabeledSlider("Escala", t.scale, 0.1f..4f, { "${(it * 100).roundToInt()}%" }, { v -> set { it.copy(scale = v) } }, vm::commitLive)
    LabeledSlider("Rotação", t.rotationDeg, -180f..180f, { "${it.roundToInt()}°" }, { v -> set { it.copy(rotationDeg = v) } }, vm::commitLive)
    ChipRow {
        Chip("Girar 90°", false) { vm.updateSelected { withTransform(it, t.copy(rotationDeg = ((t.rotationDeg + 90 + 180) % 360) - 180)) } }
        if (c is MediaClip && c.source.width > 0) {
            val src = c.source.width.toFloat() / c.source.height
            val fill = max(project.canvas.aspect / src, src / project.canvas.aspect)
            Chip("Preencher", t.scale == fill) { vm.updateSelected { withTransform(it, Transform(scale = fill)) } }
            Chip("Ajustar", t.isIdentity) { vm.updateSelected { withTransform(it, Transform()) } }
        } else {
            Chip("Centralizar", false) { vm.updateSelected { withTransform(it, t.copy(centerX = 0.5f, centerY = 0.5f)) } }
        }
    }
    Hint("Dica: arraste, pince e gire com dois dedos direto na pré-visualização.")
}

fun transformOf(c: Clip): Transform? = when (c) {
    is MediaClip -> c.transform; is TextClip -> c.transform; is StickerClip -> c.transform; else -> null
}

fun withTransform(c: Clip, t: Transform): Clip = when (c) {
    is MediaClip -> c.copy(transform = t); is TextClip -> c.copy(transform = t); is StickerClip -> c.copy(transform = t); else -> c
}

@Composable
private fun TextEditPanel(vm: EditorViewModel, c: TextClip) {
    OutlinedTextField(
        value = c.text,
        onValueChange = { v -> vm.updateSelectedLive { (it as TextClip).copy(text = v.take(500)) } },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        minLines = 2, maxLines = 5,
        label = { Text("Digite o texto") },
    )
    ChipRow {
        Chip("Estilo", false) { vm.commitLive(); vm.openPanel(Panel.TEXT_STYLE) }
        Chip("Animação", false) { vm.commitLive(); vm.openPanel(Panel.TEXT_ANIM) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextStylePanel(vm: EditorViewModel, c: TextClip) {
    val s = c.style
    fun set(f: (com.vynex.core.model.TextStyle) -> com.vynex.core.model.TextStyle, live: Boolean = false) =
        if (live) vm.updateSelectedLive { (it as TextClip).copy(style = f(it.style)) }
        else vm.updateSelected { (it as TextClip).copy(style = f(it.style)) }

    SectionLabel("Fonte")
    ChipRow { vm.fonts.fonts.forEach { f -> Chip(f.label, s.fontId == f.id) { set({ it.copy(fontId = f.id) }) } } }
    ChipRow {
        Chip("Negrito", s.bold) { set({ it.copy(bold = !it.bold) }) }
        Chip("Itálico", s.italic) { set({ it.copy(italic = !it.italic) }) }
        listOf(TextAlign.START to "Esq.", TextAlign.CENTER to "Centro", TextAlign.END to "Dir.").forEach { (a, l) ->
            Chip(l, s.align == a) { set({ it.copy(align = a) }) }
        }
    }
    LabeledSlider("Tamanho", s.size, 0.015f..0.15f, { "${(it * 1000).roundToInt()}" }, { v -> set({ it.copy(size = v) }, live = true) }, vm::commitLive)
    SectionLabel("Cor")
    ColorRow(s.color) { col -> set({ it.copy(color = col) }) }
    LabeledSlider("Contorno", s.outlineWidth, 0f..0.25f, { "${(it * 100).roundToInt()}" }, { v -> set({ it.copy(outlineWidth = v) }, live = true) }, vm::commitLive)
    if (s.outlineWidth > 0f) ColorRow(s.outlineColor) { col -> set({ it.copy(outlineColor = col) }) }
    LabeledSlider("Sombra", s.shadowRadius, 0f..0.4f, { "${(it * 100).roundToInt()}" }, { v -> set({ it.copy(shadowRadius = v) }, live = true) }, vm::commitLive)
    ChipRow { Chip("Fundo", s.backgroundEnabled) { set({ it.copy(backgroundEnabled = !it.backgroundEnabled) }) } }
    if (s.backgroundEnabled) ColorRow(s.backgroundColor or 0xFF000000.toInt()) { col -> set({ it.copy(backgroundColor = (col and 0x00FFFFFF) or 0xCC000000.toInt()) }) }
}

@Composable
private fun ColorRow(current: Int, onPick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) { PALETTE.forEach { c -> ColorDot(c, c.toArgb() == current) { onPick(c.toArgb()) } } }
}

@Composable
private fun AnimPanel(vm: EditorViewModel, c: Clip) {
    val (aIn, aOut) = when (c) { is TextClip -> c.animIn to c.animOut; is StickerClip -> c.animIn to c.animOut; else -> return }
    fun set(i: TextAnimation?, o: TextAnimation?) = vm.updateSelected { x ->
        when (x) {
            is TextClip -> x.copy(animIn = i ?: x.animIn, animOut = o ?: x.animOut)
            is StickerClip -> x.copy(animIn = i ?: x.animIn, animOut = o ?: x.animOut)
            else -> x
        }
    }
    SectionLabel("Entrada")
    ChipRow {
        ANIMS.forEach { (a, l) -> Chip(l, aIn == a) { set(a, null) } }
        if (c is TextClip) Chip("Máquina de escrever", aIn == TextAnimation.TYPEWRITER) { set(TextAnimation.TYPEWRITER, null) }
    }
    SectionLabel("Saída")
    ChipRow { ANIMS.forEach { (a, l) -> Chip(l, aOut == a) { set(null, a) } } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StickerPanel(vm: EditorViewModel) {
    FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        EMOJIS.forEach { e ->
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(VynexColors.SurfaceHigh).pressable { vm.addSticker(e) },
                contentAlignment = Alignment.Center,
            ) { Text(e, fontSize = 24.sp) }
        }
    }
}

@Composable
private fun CanvasPanel(vm: EditorViewModel, project: Project) {
    ChipRow { CanvasFormat.entries.forEach { f -> Chip(f.label, project.canvas == f) { vm.setCanvas(f) } } }
    Hint("Os clipes são ajustados ao novo formato; use Transformar > Preencher para cortar as bordas.")
}

@Composable
private fun AudioAddPanel(onPick: (AudioRole) -> Unit, onRecordToggle: () -> Unit, recording: Boolean) {
    ChipRow {
        Chip("♪  Música", false) { onPick(AudioRole.MUSIC) }
        Chip("🔊  Efeito sonoro", false) { onPick(AudioRole.SFX) }
        Chip(if (recording) "■  Parar gravação" else "●  Gravar narração", recording) { onRecordToggle() }
    }
    Hint(
        if (recording) "Gravando a partir do cursor… toque em Parar para inserir na timeline."
        else "O áudio entra na posição do cursor. Arraste o clipe na timeline para sincronizar com o vídeo.",
    )
}

@Composable
private fun SectionLabel(text: String) =
    Text(text, fontSize = 12.sp, color = VynexColors.TextDim, modifier = Modifier.padding(start = 16.dp, top = 8.dp))

@Composable
private fun Hint(text: String) {
    Spacer(Modifier.height(4.dp))
    Text(text, fontSize = 12.sp, color = VynexColors.TextDim, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
}

