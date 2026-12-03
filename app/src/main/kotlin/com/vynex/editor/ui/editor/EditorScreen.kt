package com.vynex.editor.ui.editor

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import com.vynex.core.model.AudioClip
import com.vynex.core.model.AudioRole
import com.vynex.core.model.Clip
import com.vynex.core.model.MediaClip
import com.vynex.core.model.Project
import com.vynex.core.model.StickerClip
import com.vynex.core.model.TextClip
import com.vynex.core.presets.PresetCategory
import com.vynex.editor.ui.presets.PresetPreviewBar
import com.vynex.editor.ui.presets.PresetsScreen
import com.vynex.editor.ui.components.GradientButton
import com.vynex.editor.ui.components.ToolButton
import com.vynex.editor.ui.components.formatTime
import com.vynex.editor.ui.components.pressable
import com.vynex.editor.ui.export.ExportSheet
import com.vynex.editor.ui.theme.VynexColors

@OptIn(UnstableApi::class)
@Composable
fun EditorScreen(projectId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Application
    // The editor owns its ViewModel store so leaving the editor releases the player and decoders immediately
    // (the activity handles config changes itself, so this store doesn't need to survive recreation).
    val owner = remember(projectId) { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() } }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val vm: EditorViewModel = viewModel(viewModelStoreOwner = owner, key = projectId) { EditorViewModel(app, projectId) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val isPlaying by vm.preview.isPlaying.collectAsStateWithLifecycle()
    val playhead by vm.playheadUs.collectAsStateWithLifecycle()

    // ---- pickers ----
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { vm.addMedia(it) }
    val pickOverlay = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(vm::addImageOverlay) }
    var pendingRole by remember { mutableStateOf(AudioRole.MUSIC) }
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> vm.addAudio(u, pendingRole) } }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startRecording() else Toast.makeText(context, "Permissão de microfone negada", Toast.LENGTH_SHORT).show()
    }
    val addMedia: () -> Unit = { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    val toggleRecord: () -> Unit = {
        if (ui.recording) vm.stopRecording()
        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.startRecording()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(ui.message) {
        ui.message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); vm.consumeMessage() }
    }
    BackHandler {
        when {
            ui.showExport -> vm.showExport(false)
            ui.previewingPreset != null -> vm.cancelPresetPreview()
            ui.showPresets -> vm.closePresets()
            ui.fullscreen -> vm.setFullscreen(false)
            ui.panel != Panel.NONE -> vm.closePanel()
            ui.selectedId != null -> vm.select(null)
            else -> onBack()
        }
    }

    val project = ui.project
    Box(Modifier.fillMaxSize().background(VynexColors.Bg)) {
        if (project == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = VynexColors.Violet)
            return@Box
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            if (!ui.fullscreen) TopBar(vm, project, onBack)
            Preview(vm, project, ui.selected.takeIf { ui.previewingPreset == null }, ui.previewError, Modifier.weight(1f).fillMaxWidth())
            Transport(vm, ui, isPlaying, playhead, project.durationUs)
            val previewing = ui.previewingPreset
            if (ui.fullscreen) {
                // Preview only.
            } else if (previewing != null) {
                val library by vm.presetStore.library.collectAsStateWithLifecycle()
                PresetPreviewBar(vm, previewing, previewing.id in library.favorites)
            } else AnimatedContent(
                targetState = ui.panel,
                transitionSpec = { (slideInVertically { it / 3 } + fadeIn()) togetherWith (slideOutVertically { it / 3 } + fadeOut()) },
                label = "panel",
            ) { panel ->
                if (panel == Panel.NONE) {
                    Column {
                        Timeline(
                            vm, project, ui.selectedId, isPlaying, addMedia,
                            onAddAudio = { vm.openPanel(Panel.AUDIO_ADD) },
                            modifier = Modifier.fillMaxWidth().height(210.dp),
                        )
                        Toolbar(vm, ui.selected, project, addMedia, onImage = {
                            pickOverlay.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                    }
                } else {
                    PanelHost(
                        vm, panel, project, ui.selected,
                        onPickAudio = { role -> pendingRole = role; pickAudio.launch(arrayOf("audio/*")) },
                        onRecordToggle = toggleRecord,
                        recording = ui.recording,
                    )
                }
            }
        }

        ui.busy?.let { msg ->
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = VynexColors.Violet)
                    Text(msg, color = Color.White, modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
        AnimatedVisibility(
            visible = ui.showPresets && ui.previewingPreset == null,
            enter = slideInVertically { it / 4 } + fadeIn(),
            exit = slideOutVertically { it / 4 } + fadeOut(),
        ) {
            PresetsScreen(vm, ui.presetsCategory, onClose = vm::closePresets)
        }
        AnimatedVisibility(
            visible = ui.showExport,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            ExportSheet(vm, project, onClose = { vm.showExport(false) })
        }
    }
}

@Composable
private fun TopBar(vm: EditorViewModel, project: Project, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconText("✕", onClick = onBack)
        Text(
            project.name, color = VynexColors.Text, fontWeight = FontWeight.SemiBold, maxLines = 1,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
        )
        val hasClips = project.mainTrack.clips.isNotEmpty()
        Box(
            Modifier.clip(RoundedCornerShape(12.dp)).background(VynexColors.SurfaceHigh)
                .pressable(hasClips) { vm.showExport(true) }.padding(horizontal = 12.dp, vertical = 9.dp),
        ) { Text("${project.canvas.label} · 1080p ▾", fontSize = 13.sp, color = VynexColors.Text) }
        Spacer(Modifier.width(8.dp))
        GradientButton("Exportar", enabled = hasClips) { vm.showExport(true) }
    }
}

@Composable
private fun IconText(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 2.dp).height(36.dp).clip(RoundedCornerShape(10.dp))
            .pressable(enabled, onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 17.sp, color = if (enabled) VynexColors.Text else VynexColors.TextDim.copy(alpha = 0.35f)) }
}

/** Canvas-shaped preview with the player surface and a gesture layer for the selected visual clip. */
@OptIn(UnstableApi::class)
@Composable
private fun Preview(vm: EditorViewModel, project: Project, selected: Clip?, error: String?, modifier: Modifier) {
    BoxWithConstraints(modifier.padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        val aspect = project.canvas.aspect
        val boxModifier = if (maxWidth / maxHeight > aspect) Modifier.fillMaxSize().aspectRatio(aspect, matchHeightConstraintsFirst = true)
        else Modifier.fillMaxWidth().aspectRatio(aspect)
        Box(boxModifier.clip(RoundedCornerShape(6.dp)).background(Color.Black)) {
            if (project.mainTrack.clips.isEmpty()) {
                Text("Adicione vídeos ou imagens para começar", color = VynexColors.TextDim, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center))
            } else {
                PlayerSurface(player = vm.preview.player, modifier = Modifier.fillMaxSize())
            }
            val t = selected?.let { transformOf(it) }
            if (selected != null && t != null && selected !is AudioClip) {
                GestureLayer(vm, selected)
            }
            error?.let {
                Text(
                    it, color = Color.White, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp)
                        .background(VynexColors.Pink.copy(alpha = 0.85f), RoundedCornerShape(8.dp)).padding(8.dp),
                )
            }
        }
    }
}

/** Drag = move, pinch = scale, twist = rotate. One undo step per gesture. */
@Composable
private fun GestureLayer(vm: EditorViewModel, clip: Clip) {
    val current by rememberUpdatedState(clip)
    Box(
        Modifier.fillMaxSize().pointerInput(clip.id) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                vm.pause()
                do {
                    val ev = awaitPointerEvent()
                    val pan = ev.calculatePan(); val zoom = ev.calculateZoom(); val rot = ev.calculateRotation()
                    if (pan != Offset.Zero || zoom != 1f || rot != 0f) {
                        val w = size.width.toFloat(); val h = size.height.toFloat()
                        vm.updateSelectedLive { c ->
                            val tr = transformOf(c) ?: return@updateSelectedLive c
                            withTransform(
                                c,
                                tr.copy(
                                    centerX = (tr.centerX + pan.x / w).coerceIn(-0.5f, 1.5f),
                                    centerY = (tr.centerY + pan.y / h).coerceIn(-0.5f, 1.5f),
                                    scale = (tr.scale * zoom).coerceIn(0.05f, 8f),
                                    rotationDeg = tr.rotationDeg + rot,
                                ),
                            )
                        }
                        ev.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (ev.changes.any { it.pressed })
                vm.commitLive()
            }
        },
    ) {
        val tr = transformOf(current) ?: return@Box
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(tr.centerX * size.width, tr.centerY * size.height)
            if (current is MediaClip) {
                drawRect(Color.White.copy(alpha = 0.7f), style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))))
            } else {
                val r = 26f * tr.scale.coerceIn(0.6f, 3f)
                drawCircle(Color.White.copy(alpha = 0.85f), r, c, style = Stroke(2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))))
            }
            drawCircle(VynexColors.Violet, 5f, c)
        }
    }
}

@Composable
private fun Transport(vm: EditorViewModel, ui: EditorUiState, isPlaying: Boolean, playheadUs: Long, durationUs: Long) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconText(if (ui.fullscreen) "⤡" else "⛶") { vm.setFullscreen(!ui.fullscreen) }
        Text("${formatTime(playheadUs)} / ${formatTime(durationUs)}", fontSize = 12.sp, color = VynexColors.TextDim, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(VynexColors.SurfaceHigh)
                .border(1.dp, VynexColors.Stroke, CircleShape).pressable { vm.togglePlay() },
            contentAlignment = Alignment.Center,
        ) { Text(if (isPlaying) "❚❚" else "▶", color = VynexColors.Text, fontSize = 15.sp) }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
            if (ui.previewingPreset == null) {
                IconText("↶", enabled = ui.canUndo, onClick = vm::undo)
                IconText("↷", enabled = ui.canRedo, onClick = vm::redo)
            }
        }
    }
}

@Composable
private fun Toolbar(vm: EditorViewModel, selected: Clip?, project: Project, onAddMedia: () -> Unit, onImage: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(VynexColors.Surface).horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        when (selected) {
            null -> {
                val hasClips = project.mainTrack.clips.isNotEmpty()
                ToolButton("✂", "Editar", enabled = hasClips) { vm.selectAtPlayhead() }
                ToolButton("♪", "Áudio") { vm.openPanel(Panel.AUDIO_ADD) }
                ToolButton("T", "Texto", onClick = vm::addText)
                ToolButton("✦", "Efeitos") { vm.openPresets(PresetCategory.EFFECTS) }
                ToolButton("◈", "Presets", active = true) { vm.openPresets() }
                ToolButton("🖼", "Camada", onClick = onImage)
                ToolButton("◐", "Filtros", enabled = hasClips) { vm.selectAtPlayhead(Panel.FILTERS) }
                ToolButton("☀", "Ajustar", enabled = hasClips) { vm.selectAtPlayhead(Panel.ADJUST) }
                ToolButton("☺", "Stickers") { vm.openPanel(Panel.STICKERS) }
                ToolButton("▭", "Formato") { vm.openPanel(Panel.CANVAS) }
                ToolButton("＋", "Mídia", onClick = onAddMedia)
            }
            is MediaClip -> {
                ToolButton("◈", "Presets", active = true) { vm.openPresets() }
                ToolButton("✂", "Dividir", onClick = vm::split)
                ToolButton("⏩", "Velocidade") { vm.openPanel(Panel.SPEED) }
                ToolButton("🔊", "Volume", enabled = selected.source.hasAudio) { vm.openPanel(Panel.VOLUME) }
                ToolButton("◑", "Fade") { vm.openPanel(Panel.FADE) }
                ToolButton("☀", "Ajustes") { vm.openPanel(Panel.ADJUST) }
                ToolButton("◐", "Filtros") { vm.openPanel(Panel.FILTERS) }
                ToolButton("✦", "Efeitos") { vm.openPanel(Panel.EFFECTS) }
                ToolButton("⇄", "Transição") { vm.openPanel(Panel.TRANSITION) }
                ToolButton("⤢", "Transformar") { vm.openPanel(Panel.TRANSFORM) }
                ToolButton("⧉", "Duplicar", onClick = vm::duplicate)
                ToolButton("🗑", "Apagar", onClick = vm::delete)
                ToolButton("⇆", "Reverse", enabled = false) {}
            }
            is TextClip -> {
                ToolButton("✎", "Editar") { vm.openPanel(Panel.TEXT_EDIT) }
                ToolButton("◈", "Estilos") { vm.openPresets(PresetCategory.TEXTS) }
                ToolButton("Aa", "Estilo") { vm.openPanel(Panel.TEXT_STYLE) }
                ToolButton("➚", "Animação") { vm.openPanel(Panel.TEXT_ANIM) }
                ToolButton("⤢", "Transformar") { vm.openPanel(Panel.TRANSFORM) }
                ToolButton("✂", "Dividir", onClick = vm::split)
                ToolButton("⧉", "Duplicar", onClick = vm::duplicate)
                ToolButton("🗑", "Apagar", onClick = vm::delete)
            }
            is StickerClip -> {
                ToolButton("➚", "Animação") { vm.openPanel(Panel.TEXT_ANIM) }
                ToolButton("⤢", "Transformar") { vm.openPanel(Panel.TRANSFORM) }
                ToolButton("✂", "Dividir", onClick = vm::split)
                ToolButton("⧉", "Duplicar", onClick = vm::duplicate)
                ToolButton("🗑", "Apagar", onClick = vm::delete)
            }
            is AudioClip -> {
                ToolButton("🔊", "Volume") { vm.openPanel(Panel.VOLUME) }
                ToolButton("◑", "Fade") { vm.openPanel(Panel.FADE) }
                ToolButton("✂", "Dividir", onClick = vm::split)
                ToolButton("⧉", "Duplicar", onClick = vm::duplicate)
                ToolButton("🗑", "Apagar", onClick = vm::delete)
            }
        }
    }
}
