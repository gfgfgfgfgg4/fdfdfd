package com.vynex.editor.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vynex.core.model.AudioClip
import com.vynex.core.model.AudioRole
import com.vynex.core.model.Clip
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaType
import com.vynex.core.model.Project
import com.vynex.core.model.StickerClip
import com.vynex.core.model.StickerContent
import com.vynex.core.model.TextClip
import com.vynex.core.model.TrackKind
import com.vynex.core.timeline.TrimEdge
import com.vynex.editor.container
import com.vynex.editor.ui.components.formatTime
import com.vynex.editor.ui.theme.VynexColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val LANE_MAIN = 56.dp
private val LANE_SMALL = 34.dp
private val LANE_GAP = 6.dp
private val THUMB_W = 40.dp

/**
 * CapCut-style timeline: the playhead is fixed at the horizontal center and the content scrolls under it.
 * Scroll offset in px == playhead time * pxPerUs. Pinch zooms around the playhead.
 */
@Composable
fun Timeline(
    vm: EditorViewModel,
    project: Project,
    selectedId: String?,
    isPlaying: Boolean,
    onAddMedia: () -> Unit,
    onAddAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val playhead by vm.playheadUs.collectAsStateWithLifecycle()
    var pxPerSecond by remember { mutableFloatStateOf(with(density) { 64.dp.toPx() }) }
    val pxPerUs = pxPerSecond / 1_000_000f
    val scroll = rememberScrollState()
    val playing by rememberUpdatedState(isPlaying)

    // Player -> scroll while playing, and after programmatic seeks (undo, split...).
    LaunchedEffect(playhead, pxPerUs) {
        val target = (playhead * pxPerUs).roundToInt()
        if ((playing || !scroll.isScrollInProgress) && abs(target - scroll.value) > 1) scroll.scrollTo(target)
    }
    // User scroll -> seek (only when not playing, so playback scrolling doesn't feed back into seeks).
    LaunchedEffect(pxPerUs) {
        snapshotFlow { scroll.value }.collect { v -> if (!playing && scroll.isScrollInProgress) vm.seek((v / pxPerUs).toLong()) }
    }

    BoxWithConstraints(
        modifier
            .background(VynexColors.Bg)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (playing) vm.pause()
                    do {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        if (ev.changes.count { it.pressed } >= 2) {
                            val z = ev.calculateZoom()
                            if (z != 1f) {
                                pxPerSecond = (pxPerSecond * z).coerceIn(with(density) { 6.dp.toPx() }, with(density) { 600.dp.toPx() })
                                ev.changes.forEach { it.consume() }
                            }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            },
    ) {
        val viewportPx = with(density) { maxWidth.toPx() }
        val halfPx = viewportPx / 2f
        val contentPx = project.durationUs * pxPerUs + viewportPx + with(density) { 64.dp.toPx() }
        val visibleFrom = scroll.value - viewportPx
        val visibleTo = scroll.value + viewportPx * 2

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                Column(
                    Modifier.width(with(density) { contentPx.toDp() })
                        .verticalScroll(rememberScrollState())
                        .clickable(remember { MutableInteractionSource() }, null) { vm.select(null) },
                ) {
                    Ruler(project.durationUs, pxPerSecond, halfPx)
                    val overlays = project.tracks.filter { it.kind == TrackKind.OVERLAY }
                    val audios = project.tracks.filter { it.kind == TrackKind.AUDIO }
                    overlays.asReversed().forEach { t ->
                        Lane(LANE_SMALL) { t.clips.forEach { c -> FreeBlock(vm, c, halfPx, pxPerUs, selectedId == c.id) } }
                    }
                    Lane(LANE_MAIN) {
                        MainTrackHeader(halfPx, project.mainTrack.muted, vm::toggleMainMute)
                        val mains = project.mainTrack.clips.filterIsInstance<MediaClip>()
                        mains.forEach { c ->
                            MainBlock(vm, c, mains, halfPx, pxPerUs, selectedId == c.id, visibleFrom, visibleTo)
                        }
                        AddTile(halfPx + project.mainTrack.clips.sumOf { it.durationUs } * pxPerUs, onAddMedia)
                    }
                    audios.forEach { t ->
                        Lane(LANE_SMALL) { t.clips.forEach { c -> FreeBlock(vm, c, halfPx, pxPerUs, selectedId == c.id) } }
                    }
                    // Shortcut lanes, like empty tracks waiting for content.
                    Lane(LANE_SMALL) { AddLaneButton(halfPx, "♪", "Adicionar áudio", onAddAudio) }
                    if (overlays.isEmpty()) Lane(LANE_SMALL) { AddLaneButton(halfPx, "T", "Adicionar texto", vm::addText) }
                }
            }
        }
        // Fixed playhead.
        Box(Modifier.align(Alignment.TopCenter).width(2.dp).fillMaxHeight().background(Color.White).zIndex(5f))
        Text(
            formatTime(playhead), fontSize = 10.sp, color = Color.White,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-2).dp).zIndex(6f)
                .clip(RoundedCornerShape(4.dp)).background(VynexColors.Violet).padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun Lane(height: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = LANE_GAP / 2).height(height)) { content() }
}

@Composable
private fun Ruler(durationUs: Long, pxPerSecond: Float, startPx: Float) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 9.sp, color = VynexColors.TextDim)
    Canvas(Modifier.fillMaxWidth().height(20.dp)) {
        // Pick a label step so labels are at least ~56 px apart.
        val steps = listOf(0.5f, 1f, 2f, 5f, 10f, 30f, 60f)
        val step = steps.firstOrNull { it * pxPerSecond >= 56f } ?: 120f
        val total = durationUs / 1_000_000f + step
        var t = 0f
        while (t <= total) {
            val x = startPx + t * pxPerSecond
            drawLine(VynexColors.Stroke, Offset(x, size.height * 0.55f), Offset(x, size.height), 1.5f)
            val label = if (step < 1f) "%.1fs".format(t) else "${t.toInt() / 60}:%02d".format(t.toInt() % 60)
            drawText(measurer, label, Offset(x + 3f, 0f), style)
            val half = x + step * pxPerSecond / 2
            drawLine(VynexColors.Stroke, Offset(half, size.height * 0.8f), Offset(half, size.height), 1f)
            t += step
        }
    }
}

/** Sits in the empty space left of time 0, like a track header. */
@Composable
private fun MainTrackHeader(originPx: Float, muted: Boolean, onToggle: () -> Unit) {
    val density = LocalDensity.current
    val w = 76.dp
    Box(
        Modifier.offset { IntOffset((originPx - with(density) { (w + 10.dp).toPx() }).roundToInt(), 0) }
            .width(w).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(VynexColors.Surface)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (muted) "🔇" else "🔊", fontSize = 16.sp)
            Text(if (muted) "Áudio mudo" else "Silenciar", fontSize = 9.sp, color = VynexColors.TextDim)
        }
    }
}

@Composable
private fun AddLaneButton(originPx: Float, glyph: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.offset { IntOffset(originPx.roundToInt() + 4, 0) }.fillMaxHeight().clip(RoundedCornerShape(6.dp))
            .background(VynexColors.Surface).clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text("＋ $label", fontSize = 12.sp, color = VynexColors.TextDim) }
}

@Composable
private fun AddTile(xPx: Float, onClick: () -> Unit) {
    Box(
        Modifier.offset { IntOffset(xPx.roundToInt() + 8, 0) }.size(LANE_MAIN).clip(RoundedCornerShape(10.dp))
            .background(VynexColors.SurfaceHigh).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text("＋", color = VynexColors.Text, fontSize = 22.sp) }
}

@Composable
private fun MainBlock(
    vm: EditorViewModel,
    clip: MediaClip,
    mains: List<MediaClip>,
    originPx: Float,
    pxPerUs: Float,
    selected: Boolean,
    visibleFrom: Float,
    visibleTo: Float,
) {
    val density = LocalDensity.current
    val current by rememberUpdatedState(clip)
    val siblings by rememberUpdatedState(mains)
    val scale by rememberUpdatedState(pxPerUs)
    var dragDx by remember { mutableFloatStateOf(0f) }
    val x = originPx + clip.startUs * pxPerUs
    val w = (clip.durationUs * pxPerUs).coerceAtLeast(4f)

    Box(
        Modifier.offset { IntOffset(x.roundToInt(), 0) }
            .width(with(density) { w.toDp() }).fillMaxHeight()
            .zIndex(if (dragDx != 0f) 3f else if (selected) 2f else 1f)
            .graphicsLayer { translationX = dragDx; if (dragDx != 0f) { scaleY = 1.06f; alpha = 0.9f } }
            .clip(RoundedCornerShape(8.dp))
            .background(VynexColors.SurfaceHigh)
            .border(if (selected) 2.dp else 0.dp, if (selected) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .pointerInput(clip.id) {
                detectTapGestures(onTap = { vm.select(if (vm.ui.value.selectedId == current.id) null else current.id) })
            }
            .pointerInput(clip.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { vm.select(current.id) },
                    onDrag = { ch, d -> ch.consume(); dragDx += d.x },
                    onDragEnd = {
                        val center = current.startUs + current.durationUs / 2 + (dragDx / scale).toLong()
                        // Index in the list without the dragged clip = how many other clips' centers lie before it.
                        val to = siblings.count { it.id != current.id && it.startUs + it.durationUs / 2 <= center }
                        dragDx = 0f
                        vm.moveMain(current.id, to)
                    },
                    onDragCancel = { dragDx = 0f },
                )
            },
    ) {
        Thumbnails(clip, w, pxPerUs, x, visibleFrom, visibleTo)
        val badge = buildString {
            if (clip.speed != 1f) append("${"%.1f".format(clip.speed)}x ")
            if (clip.effects.isNotEmpty()) append("✦ ")
            if (clip.filterId != null) append("◐ ")
            if (clip.volume == 0f) append("🔇")
        }
        if (badge.isNotBlank()) Text(
            badge, fontSize = 9.sp, color = Color.White,
            modifier = Modifier.align(Alignment.TopStart).padding(3.dp).background(Color(0x99000000), RoundedCornerShape(3.dp)).padding(horizontal = 3.dp),
        )
        if (selected) TrimHandles(vm, clip.id, clip.startUs, clip.endUs, pxPerUs)
    }
    // Transition marker between this clip and the previous one.
    if (clip.transitionIn != null) {
        Box(
            Modifier.offset { IntOffset((x - with(density) { 9.dp.toPx() }).roundToInt(), with(density) { 18.dp.roundToPx() }) }
                .size(18.dp).zIndex(4f).clip(RoundedCornerShape(4.dp)).background(VynexColors.Cyan),
            contentAlignment = Alignment.Center,
        ) { Text("⇄", fontSize = 10.sp, color = Color.Black) }
    }
}

@Composable
private fun Thumbnails(clip: MediaClip, widthPx: Float, pxPerUs: Float, clipX: Float, visibleFrom: Float, visibleTo: Float) {
    val density = LocalDensity.current
    val thumbPx = with(density) { THUMB_W.toPx() }
    val heightPx = with(density) { LANE_MAIN.roundToPx() }
    val count = ceil(widthPx / thumbPx).toInt().coerceAtLeast(1)
    Box(Modifier.fillMaxSize()) {
        for (i in 0 until count) {
            val tx = clipX + i * thumbPx
            if (tx + thumbPx < visibleFrom || tx > visibleTo) continue // only decode what's near the viewport
            val srcUs = clip.sourceInUs + ((i * thumbPx / pxPerUs) * clip.speed).toLong()
            Thumb(
                clip.source.uri, srcUs, clip.source.type == MediaType.IMAGE, heightPx,
                Modifier.offset { IntOffset((i * thumbPx).roundToInt(), 0) }.width(THUMB_W).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun Thumb(uri: String, timeUs: Long, isImage: Boolean, heightPx: Int, modifier: Modifier) {
    val cache = LocalContext.current.container.thumbnails
    val bmp by produceState<Bitmap?>(cache.peek(uri, timeUs, heightPx), uri, timeUs / 500_000, heightPx) {
        if (value == null) value = cache.frame(uri, timeUs, isImage, heightPx)
    }
    val b = bmp
    if (b != null) Image(b.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(VynexColors.Surface))
}

@Composable
private fun FreeBlock(vm: EditorViewModel, clip: Clip, originPx: Float, pxPerUs: Float, selected: Boolean) {
    val density = LocalDensity.current
    val current by rememberUpdatedState(clip)
    val scale by rememberUpdatedState(pxPerUs)
    var dragDx by remember { mutableFloatStateOf(0f) }
    val x = originPx + clip.startUs * pxPerUs
    val w = (clip.durationUs * pxPerUs).coerceAtLeast(4f)
    val (color, label) = when (clip) {
        is TextClip -> VynexColors.TextClip to "T  ${clip.text.replace('\n', ' ')}"
        is StickerClip -> VynexColors.StickerClip to when (val c = clip.content) {
            is StickerContent.Emoji -> c.value
            is StickerContent.Image -> "🖼 Imagem"
        }
        is AudioClip -> (if (clip.role == AudioRole.VOICE) VynexColors.VoiceClip else VynexColors.AudioClip) to
            "♪  ${clip.source.displayName.ifBlank { "Áudio" }}"
        else -> VynexColors.Stroke to ""
    }

    Box(
        Modifier.offset { IntOffset(x.roundToInt(), 0) }
            .width(with(density) { w.toDp() }).fillMaxHeight()
            .zIndex(if (dragDx != 0f) 3f else if (selected) 2f else 1f)
            .graphicsLayer { translationX = dragDx; if (dragDx != 0f) alpha = 0.85f }
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = if (selected) 0.95f else 0.7f))
            .border(if (selected) 2.dp else 0.dp, if (selected) Color.White else Color.Transparent, RoundedCornerShape(6.dp))
            .pointerInput(clip.id) {
                detectTapGestures(onTap = { vm.select(if (vm.ui.value.selectedId == current.id) null else current.id) })
            }
            .pointerInput(clip.id) {
                var points = emptyList<Long>()
                detectDragGesturesAfterLongPress(
                    onDragStart = { vm.select(current.id); points = vm.snapPoints(current.id) },
                    onDrag = { ch, d -> ch.consume(); dragDx += d.x },
                    onDragEnd = {
                        val raw = current.startUs + (dragDx / scale).toLong()
                        val threshold = (12.dp.toPx() / scale).toLong()
                        // Snap either edge of the clip.
                        val byStart = vm.snap(raw, points, threshold)
                        val byEnd = vm.snap(raw + current.durationUs, points, threshold) - current.durationUs
                        val snapped = if (byStart != raw) byStart else byEnd
                        dragDx = 0f
                        vm.moveFree(current.id, snapped.coerceAtLeast(0))
                    },
                    onDragCancel = { dragDx = 0f },
                )
            }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, fontSize = 11.sp, color = Color.Black, maxLines = 1)
        if (selected) TrimHandles(vm, clip.id, clip.startUs, clip.endUs, pxPerUs)
    }
}

/** Edge handles; drag commits live trims and one history entry on release. */
@Composable
private fun TrimHandles(vm: EditorViewModel, clipId: String, startUs: Long, endUs: Long, pxPerUs: Float) {
    Box(Modifier.fillMaxSize()) {
        Handle(Modifier.align(Alignment.CenterStart), startUs, pxPerUs, { vm.trimLive(clipId, TrimEdge.START, it) }, vm::commitLive)
        Handle(Modifier.align(Alignment.CenterEnd), endUs, pxPerUs, { vm.trimLive(clipId, TrimEdge.END, it) }, vm::commitLive)
    }
}

/**
 * The handle moves while it is dragged (the clip resizes under the finger), so drag distance is measured in root
 * coordinates instead of the handle's own local coordinates.
 */
@Composable
private fun Handle(modifier: Modifier, edgeUs: Long, pxPerUs: Float, onDrag: (Long) -> Unit, onEnd: () -> Unit) {
    val edge by rememberUpdatedState(edgeUs)
    val scale by rememberUpdatedState(pxPerUs)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    var rootX by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.width(14.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.9f))
            .onGloballyPositioned { rootX = it.positionInRoot().x }
            .pointerInput(Unit) {
                var originUs = 0L
                var downAbs = 0f
                detectHorizontalDragGestures(
                    onDragStart = { pos -> originUs = edge; downAbs = pos.x + rootX },
                    onHorizontalDrag = { ch, _ ->
                        ch.consume()
                        val abs = ch.position.x + rootX
                        drag(originUs + ((abs - downAbs) / scale).toLong())
                    },
                    onDragEnd = { end() },
                    onDragCancel = { end() },
                )
            },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.width(2.dp).height(14.dp).background(VynexColors.Bg)) }
}
