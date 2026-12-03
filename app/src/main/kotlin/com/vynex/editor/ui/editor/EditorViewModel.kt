package com.vynex.editor.ui.editor

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.vynex.core.export.ExportMath
import com.vynex.core.export.ExportResolution
import com.vynex.core.export.ExportSettings
import com.vynex.core.history.EditHistory
import com.vynex.core.model.AudioClip
import com.vynex.core.model.AudioRole
import com.vynex.core.model.CanvasFormat
import com.vynex.core.model.Clip
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaType
import com.vynex.core.model.Project
import com.vynex.core.model.StickerClip
import com.vynex.core.model.StickerContent
import com.vynex.core.model.TextClip
import com.vynex.core.model.TrackKind
import com.vynex.core.model.US_PER_SECOND
import com.vynex.core.presets.ApplyResult
import com.vynex.core.presets.Preset
import com.vynex.core.presets.PresetApplier
import com.vynex.core.presets.PresetCategory
import com.vynex.core.timeline.TrimEdge
import com.vynex.editor.audio.VoiceRecorder
import com.vynex.editor.container
import com.vynex.editor.engine.CompositionFactory
import com.vynex.editor.engine.FontCatalog
import com.vynex.editor.engine.RenderTarget
import com.vynex.editor.engine.TextRenderer
import com.vynex.editor.export.ExportController
import com.vynex.editor.media.ImportResult
import com.vynex.editor.render.PreviewController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class Panel {
    NONE, SPEED, VOLUME, FADE, ADJUST, FILTERS, EFFECTS, TRANSITION, TRANSFORM,
    TEXT_EDIT, TEXT_STYLE, TEXT_ANIM, STICKERS, CANVAS, AUDIO_ADD,
}

data class EditorUiState(
    val project: Project? = null,
    val selectedId: String? = null,
    val panel: Panel = Panel.NONE,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val busy: String? = null,
    val message: String? = null,
    val previewError: String? = null,
    val recording: Boolean = false,
    val showExport: Boolean = false,
    /** Presets screen open; [presetsCategory] = which list to start on (null = presets home). */
    val showPresets: Boolean = false,
    val presetsCategory: PresetCategory? = null,
    /** Preset currently applied live (not yet in history) for "ver rodando". */
    val previewingPreset: Preset? = null,
    val fullscreen: Boolean = false,
) {
    val selected: Clip? get() = project?.let { p -> p.tracks.firstNotNullOfOrNull { t -> t.clips.firstOrNull { it.id == selectedId } } }
}

/**
 * Editor state holder. The project is an immutable value; every edit produces a new value, which is
 * (1) pushed to undo history, (2) rebuilt into a preview Composition after a short debounce, (3) autosaved.
 * Continuous edits (sliders, gestures) call [live] repeatedly and [commitLive] once, so they make one undo step.
 */
@OptIn(UnstableApi::class)
class EditorViewModel(app: Application, private val projectId: String) : AndroidViewModel(app) {
    private val container = app.container
    private val engine = container.timeline
    private val history = EditHistory<Project>()
    val fonts = FontCatalog(app)
    private val factory = CompositionFactory(app, TextRenderer(fonts))
    val preview = PreviewController(app)
    val exporter = ExportController(app, factory, viewModelScope)
    private val recorder = VoiceRecorder(app)
    val presetStore = container.presets
    private val presetApplier = PresetApplier(engine) { UUID.randomUUID().toString() }

    private val _ui = MutableStateFlow(EditorUiState())
    val ui: StateFlow<EditorUiState> = _ui
    private val _playheadUs = MutableStateFlow(0L)
    val playheadUs: StateFlow<Long> = _playheadUs

    private var liveSnapshot: Project? = null
    private var playOnNextBuild = false
    private var rebuildJob: Job? = null
    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            val p = container.projects.load(projectId)
            if (p == null) _ui.update { it.copy(message = "Projeto não encontrado") }
            else { _ui.update { it.copy(project = p) }; schedulePreview(0) }
        }
        viewModelScope.launch {
            preview.error.collect { e -> _ui.update { it.copy(previewError = e) } }
        }
        // Playhead follows the player while playing (~30 Hz); the timeline scrolls from this.
        viewModelScope.launch {
            while (isActive) {
                if (preview.isPlaying.value) _playheadUs.value = preview.positionUs
                delay(33)
            }
        }
    }

    private val project: Project? get() = _ui.value.project

    // ---------- state plumbing ----------

    private fun commit(newProject: Project, select: String? = _ui.value.selectedId) {
        val old = project ?: return
        if (newProject === old) return
        history.push(old)
        setProject(newProject.copy(updatedAtMs = System.currentTimeMillis()), select)
    }

    private fun setProject(p: Project, select: String?) {
        val stillExists = select != null && p.tracks.any { t -> t.clips.any { it.id == select } }
        _ui.update {
            it.copy(
                project = p,
                selectedId = if (stillExists) select else null,
                panel = if (stillExists || it.panel in GLOBAL_PANELS) it.panel else Panel.NONE,
                canUndo = history.canUndo, canRedo = history.canRedo,
            )
        }
        schedulePreview()
        scheduleSave()
    }

    /** Continuous edit step without a history entry. */
    fun live(f: (Project) -> Project) {
        val p = project ?: return
        if (liveSnapshot == null) liveSnapshot = p
        val next = f(p)
        if (next !== p) setProject(next, _ui.value.selectedId)
    }

    /** Drops a live edit and restores the state from before it started. */
    fun cancelLive() {
        val snap = liveSnapshot ?: return
        liveSnapshot = null
        setProject(snap, _ui.value.selectedId)
    }

    fun commitLive() {
        val snap = liveSnapshot ?: return
        liveSnapshot = null
        if (snap != project) { history.push(snap); _ui.update { it.copy(canUndo = true, canRedo = history.canRedo) } }
    }

    private fun schedulePreview(debounceMs: Long = 120) {
        rebuildJob?.cancel()
        rebuildJob = viewModelScope.launch {
            delay(debounceMs)
            val p = project ?: return@launch
            if (p.mainTrack.clips.isEmpty()) { preview.clear(); return@launch }
            val size = ExportMath.outputSize(p.canvas, ExportResolution.P720)
            try {
                preview.setComposition(factory.build(p, RenderTarget(size.width, size.height, 30, forExport = false)), _playheadUs.value)
                if (playOnNextBuild) { playOnNextBuild = false; preview.player.play() }
                _ui.update { it.copy(previewError = null) }
            } catch (e: Exception) {
                preview.clear()
                _ui.update { it.copy(previewError = e.message) }
            }
        }
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(600)
            project?.let { container.projects.save(it) }
        }
    }

    // ---------- selection, panels, transport ----------

    fun select(id: String?) {
        commitLive()
        selectInternal(id)
    }

    private fun selectInternal(id: String?) = _ui.update { it.copy(selectedId = id, panel = if (id == null && it.panel !in GLOBAL_PANELS) Panel.NONE else if (id != it.selectedId) Panel.NONE else it.panel) }
    fun openPanel(panel: Panel) {
        commitLive()
        _ui.update { it.copy(panel = if (it.panel == panel) Panel.NONE else panel) }
    }

    fun closePanel() {
        commitLive()
        _ui.update { it.copy(panel = Panel.NONE) }
    }
    fun consumeMessage() = _ui.update { it.copy(message = null) }
    fun showExport(show: Boolean) {
        if (show) preview.pause() else exporter.reset()
        _ui.update { it.copy(showExport = show) }
    }

    fun seek(us: Long) {
        val d = project?.durationUs ?: 0
        val clamped = us.coerceIn(0, d)
        _playheadUs.value = clamped
        preview.seekTo(clamped)
    }

    fun togglePlay() = preview.togglePlay(project?.durationUs ?: 0)
    fun pause() = preview.pause()

    fun undo() {
        commitLive()
        val p = project ?: return
        history.undo(p)?.let { setProject(it, _ui.value.selectedId) }
        _ui.update { it.copy(canUndo = history.canUndo, canRedo = history.canRedo) }
    }

    fun redo() {
        commitLive()
        val p = project ?: return
        history.redo(p)?.let { setProject(it, _ui.value.selectedId) }
        _ui.update { it.copy(canUndo = history.canUndo, canRedo = history.canRedo) }
    }

    // ---------- import ----------

    fun addMedia(uris: List<Uri>) = importThen(uris, null) { p, sources ->
        val main = p.mainTrack.clips
        val idx = main.indexOfFirst { _playheadUs.value < it.endUs }.let { if (it < 0) main.size else it + 1 }
        engine.insertMain(p, sources, if (main.isEmpty()) 0 else idx)
    }

    fun addAudio(uri: Uri, role: AudioRole) = importThen(listOf(uri), MediaType.AUDIO) { p, sources ->
        sources.fold(p) { acc, s ->
            engine.insertFree(acc, AudioClip(newId(), s, _playheadUs.value, 0, s.durationUs, role = role))
        }
    }

    fun addImageOverlay(uri: Uri) = importThen(listOf(uri), MediaType.IMAGE) { p, sources ->
        sources.fold(p) { acc, s ->
            engine.insertFree(acc, StickerClip(newId(), _playheadUs.value, 3 * US_PER_SECOND, StickerContent.Image(s.uri, s.width, s.height)))
        }
    }

    private fun importThen(uris: List<Uri>, type: MediaType?, edit: (Project, List<com.vynex.core.model.MediaSource>) -> Project) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = "Importando…") }
            val results = container.importer.import(projectId, uris, type)
            val ok = results.filterIsInstance<ImportResult.Ok>().map { it.source }
            val failed = results.filterIsInstance<ImportResult.Failed>()
            _ui.update {
                it.copy(busy = null, message = if (failed.isNotEmpty()) "${failed.size} arquivo(s) ignorado(s): ${failed.first().reason}" else null)
            }
            val p = project ?: return@launch
            if (ok.isNotEmpty()) commit(edit(p, ok))
        }
    }

    // ---------- clip creation ----------

    fun addText() {
        val p = project ?: return
        val clip = TextClip(newId(), _playheadUs.value, 3 * US_PER_SECOND, "Seu texto")
        commit(engine.insertFree(p, clip), select = clip.id)
        _ui.update { it.copy(panel = Panel.TEXT_EDIT) }
    }

    fun addSticker(emoji: String) {
        val p = project ?: return
        val clip = StickerClip(newId(), _playheadUs.value, 3 * US_PER_SECOND, StickerContent.Emoji(emoji))
        commit(engine.insertFree(p, clip), select = clip.id)
    }

    fun startRecording(): Boolean {
        if (recorder.isRecording) return true
        return runCatching {
            preview.pause()
            recorder.start(container.projects.mediaDir(projectId))
            _ui.update { it.copy(recording = true) }
        }.onFailure { e -> _ui.update { it.copy(message = "Não foi possível gravar: ${e.message}") } }.isSuccess
    }

    fun stopRecording() {
        val startAt = _playheadUs.value
        val file = recorder.stop()
        _ui.update { it.copy(recording = false) }
        if (file == null) { _ui.update { it.copy(message = "Gravação muito curta") }; return }
        viewModelScope.launch {
            val src = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { container.importer.probeFile(file, MediaType.AUDIO) }
            }.getOrElse { e -> _ui.update { it.copy(message = "Gravação inválida: ${e.message}") }; return@launch }
            val p = project ?: return@launch
            commit(engine.insertFree(p, AudioClip(newId(), src.copy(displayName = "Narração"), startAt, 0, src.durationUs, role = AudioRole.VOICE)))
        }
    }

    // ---------- clip edits ----------

    private fun targetClipId(): String? =
        _ui.value.selectedId ?: project?.let { engine.mainClipAt(it, _playheadUs.value)?.id }

    fun split() {
        val p = project ?: return
        val id = targetClipId() ?: return
        val next = engine.split(p, id, _playheadUs.value)
        if (next === p) _ui.update { it.copy(message = "Posicione o cursor dentro do clipe para dividir") } else commit(next)
    }

    fun delete() {
        val p = project ?: return
        val id = _ui.value.selectedId ?: return
        commit(engine.delete(p, id), select = null)
    }

    fun duplicate() {
        val p = project ?: return
        val id = _ui.value.selectedId ?: return
        commit(engine.duplicate(p, id))
    }

    /** Discrete property change (one undo step). */
    fun updateSelected(f: (Clip) -> Clip) {
        val p = project ?: return
        val id = _ui.value.selectedId ?: return
        commit(engine.update(p, id, f))
    }

    /** Continuous property change (slider drag / gesture); finish with [commitLive]. */
    fun updateSelectedLive(f: (Clip) -> Clip) {
        val id = _ui.value.selectedId ?: return
        live { engine.update(it, id, f) }
    }

    fun setSpeedLive(speed: Float) {
        val id = _ui.value.selectedId ?: return
        live { engine.setSpeed(it, id, speed) }
    }

    fun moveMain(id: String, toIndex: Int) { project?.let { commit(engine.moveMain(it, id, toIndex)) } }
    fun moveFree(id: String, startUs: Long) { project?.let { commit(engine.moveFree(it, id, startUs)) } }
    fun trimLive(id: String, edge: TrimEdge, edgeUs: Long) = live { engine.trim(it, id, edge, edgeUs) }

    fun setCanvas(format: CanvasFormat) { project?.let { commit(it.copy(canvas = format)) } }

    fun toggleTrackMute(trackId: String) {
        val p = project ?: return
        val t = p.tracks.firstOrNull { it.id == trackId } ?: return
        commit(engine.setTrackMuted(p, trackId, !t.muted))
    }

    fun snapPoints(excludeId: String?) = project?.let { engine.snapPoints(it, excludeId, listOf(_playheadUs.value)) }.orEmpty()
    fun snap(us: Long, points: List<Long>, thresholdUs: Long) = engine.snap(us, points, thresholdUs)

    // ---------- presets ----------

    fun openPresets(category: PresetCategory? = null) {
        commitLive()
        preview.pause()
        _ui.update { it.copy(showPresets = true, presetsCategory = category, panel = Panel.NONE) }
    }

    fun closePresets() {
        cancelPresetPreview()
        _ui.update { it.copy(showPresets = false) }
    }

    /** "Ver rodando": applies the preset without a history entry and plays the affected part. */
    fun previewPreset(preset: Preset) {
        cancelPresetPreview()
        val p = project ?: return
        when (val r = presetApplier.apply(p, preset, _ui.value.selectedId, _playheadUs.value)) {
            is ApplyResult.Rejected -> _ui.update { it.copy(message = r.reason) }
            is ApplyResult.Ok -> {
                liveSnapshot = p
                setProject(r.project, r.selectId)
                _ui.update { it.copy(previewingPreset = preset) }
                val clip = r.selectId?.let { id -> engine.find(r.project, id)?.second }
                // Transitions are seen across the cut, so start a bit before it.
                val from = when {
                    clip == null -> _playheadUs.value
                    preset.category == PresetCategory.TRANSITIONS -> (clip.startUs - 800_000).coerceAtLeast(0)
                    else -> clip.startUs
                }
                // The rebuild (scheduled by setProject) starts at the playhead and then plays.
                _playheadUs.value = from
                playOnNextBuild = true
            }
        }
    }

    fun cancelPresetPreview() {
        if (_ui.value.previewingPreset == null) return
        preview.pause()
        cancelLive()
        _ui.update { it.copy(previewingPreset = null) }
    }

    fun applyPresetPreview() {
        if (_ui.value.previewingPreset == null) return
        preview.pause()
        commitLive()
        _ui.update { it.copy(previewingPreset = null, showPresets = false) }
    }

    /** Saves the selected (or playhead) video clip's look as a user preset. */
    fun saveLookAsPreset(name: String): Boolean {
        val p = project ?: return false
        val clip = (_ui.value.selected as? MediaClip) ?: engine.mainClipAt(p, _playheadUs.value)
        if (clip == null || (clip.effects.isEmpty() && clip.filterId == null && clip.color.isNeutral && clip.transitionIn == null)) {
            _ui.update { it.copy(message = "O clipe não tem efeitos, filtro ou ajustes para salvar") }
            return false
        }
        presetStore.saveUserPreset(PresetApplier.fromClip("u:" + UUID.randomUUID(), name.ifBlank { "Meu preset" }, clip))
        _ui.update { it.copy(message = "Preset salvo em Seus presets") }
        return true
    }

    // ---------- editor chrome ----------

    fun setFullscreen(on: Boolean) = _ui.update { it.copy(fullscreen = on) }

    /** Selects the main clip under the playhead (toolbar shortcuts like Editar, Filtros, Ajustar). */
    fun selectAtPlayhead(panel: Panel = Panel.NONE): Boolean {
        val p = project ?: return false
        val clip = engine.mainClipAt(p, _playheadUs.value) ?: p.mainTrack.clips.lastOrNull()
        if (clip == null) { _ui.update { it.copy(message = "Adicione um vídeo primeiro") }; return false }
        commitLive()
        _ui.update { it.copy(selectedId = clip.id, panel = panel) }
        return true
    }

    fun toggleMainMute() { project?.let { toggleTrackMute(it.mainTrack.id) } }

    fun startExport(settings: ExportSettings) { project?.let { exporter.start(it, settings) } }

    private fun newId() = UUID.randomUUID().toString()

    override fun onCleared() {
        if (recorder.isRecording) recorder.stop()
        exporter.cancel()
        preview.release()
        // Final save outlives the ViewModel scope.
        project?.let { p -> container.appScope.launch { container.projects.save(p) } }
    }

    companion object {
        val GLOBAL_PANELS = setOf(Panel.STICKERS, Panel.CANVAS, Panel.AUDIO_ADD)
        fun trackKindOf(clip: Clip): TrackKind = when (clip) {
            is MediaClip -> TrackKind.MAIN; is AudioClip -> TrackKind.AUDIO; else -> TrackKind.OVERLAY
        }
    }
}
