package com.vynex.editor.ui.presets

import android.graphics.Bitmap
import androidx.annotation.OptIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.vynex.core.model.ColorAdjust
import com.vynex.core.model.MediaClip
import com.vynex.core.model.MediaType
import com.vynex.core.presets.Preset
import com.vynex.core.presets.PresetCatalog
import com.vynex.core.presets.PresetCategory
import com.vynex.editor.container
import com.vynex.editor.engine.effects.ClipColorEffect
import com.vynex.editor.ui.components.GradientButton
import com.vynex.editor.ui.components.pressable
import com.vynex.editor.ui.editor.EditorViewModel
import com.vynex.editor.ui.theme.VynexColors

/** What the presets screen is listing below the header. */
private sealed interface PresetsView {
    data object Home : PresetsView
    data class Category(val category: PresetCategory) : PresetsView
    data object Saved : PresetsView
    data object Mine : PresetsView
}

private data class Tile(val title: String, val glyph: String, val brush: Brush, val view: PresetsView)

private fun tileBrush(a: Long, b: Long) = Brush.linearGradient(listOf(Color(a), Color(b)))

private val CATEGORY_BRUSH = mapOf(
    PresetCategory.SHAKES to tileBrush(0xFF3B6FE0, 0xFF1E2F7A),
    PresetCategory.TRANSITIONS to tileBrush(0xFFE07A3B, 0xFF7A3A1E),
    PresetCategory.EFFECTS to tileBrush(0xFF3A4060, 0xFF1C2030),
    PresetCategory.CCS to tileBrush(0xFF7C5CFF, 0xFF3A1FA8),
    PresetCategory.TEXTS to tileBrush(0xFF3DAA6B, 0xFF1D5A38),
)
private val CATEGORY_GLYPH = mapOf(
    PresetCategory.SHAKES to "≋", PresetCategory.TRANSITIONS to "⇄", PresetCategory.EFFECTS to "✦",
    PresetCategory.CCS to "◐", PresetCategory.TEXTS to "Tт",
)
private val CATEGORY_DOT = mapOf(
    PresetCategory.SHAKES to Color(0xFF5B8CFF), PresetCategory.TRANSITIONS to Color(0xFFFF9A55),
    PresetCategory.EFFECTS to Color(0xFF22D3EE), PresetCategory.CCS to Color(0xFFB98CFF), PresetCategory.TEXTS to Color(0xFF3DDC97),
)

@OptIn(UnstableApi::class)
@Composable
fun PresetsScreen(vm: EditorViewModel, initialCategory: PresetCategory?, onClose: () -> Unit) {
    val library by vm.presetStore.library.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    var view by remember(initialCategory) { mutableStateOf<PresetsView>(initialCategory?.let { PresetsView.Category(it) } ?: PresetsView.Home) }
    var query by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Preset?>(null) }

    val all = remember(library.userPresets) { PresetCatalog.all + library.userPresets }
    val favorites = all.filter { it.id in library.favorites }
    // Card thumbnails show the clip the preset would be applied to.
    val project = ui.project
    val target = (ui.selected as? MediaClip) ?: project?.mainTrack?.clips?.firstOrNull() as MediaClip?
    val epochDay = remember { System.currentTimeMillis() / 86_400_000L }

    val onPreview: (Preset) -> Unit = { vm.previewPreset(it) }
    val onStar: (Preset) -> Unit = { vm.presetStore.toggleFavorite(it.id) }
    val onLong: (Preset) -> Unit = { if (!it.builtIn) deleting = it }

    val listed: List<Preset>? = when {
        query.isNotBlank() -> all.filter { it.searchText.contains(query.trim().lowercase()) }
        else -> when (val v = view) {
            PresetsView.Home -> null
            is PresetsView.Category -> all.filter { it.category == v.category }
            PresetsView.Saved -> favorites
            PresetsView.Mine -> library.userPresets
        }
    }

    Column(Modifier.fillMaxSize().background(VynexColors.Bg).statusBarsPadding().navigationBarsPadding()) {
        // Header
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "←", fontSize = 22.sp, color = VynexColors.Text,
                modifier = Modifier.pressable {
                    if (view != PresetsView.Home && query.isBlank()) view = PresetsView.Home else onClose()
                }.padding(12.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(headerTitle(view, query), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = VynexColors.Text)
                Text("Toque para ver rodando. “Aplicar” põe no clipe.", fontSize = 13.sp, color = VynexColors.TextDim)
            }
        }
        SearchField(query) { query = it }

        LazyVerticalGrid(
            columns = GridCells.Fixed(if (listed == null) 3 else 2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (listed != null) {
                if (view == PresetsView.Mine && query.isBlank()) item { SaveLookTile { saving = true } }
                if (listed.isEmpty()) item(span = { GridItemSpan(2) }) {
                    Text(
                        if (query.isNotBlank()) "Nada encontrado para “$query”" else "Nada aqui ainda",
                        color = VynexColors.TextDim, modifier = Modifier.padding(24.dp),
                    )
                }
                items(listed, key = { it.id }) { p ->
                    PresetCard(p, p.id in library.favorites, target, Modifier.fillMaxWidth(), onPreview, onStar, onLong)
                }
                return@LazyVerticalGrid
            }

            // ---- Home ----
            val tiles = PresetCategory.entries.map { c ->
                Tile(c.label, CATEGORY_GLYPH.getValue(c), CATEGORY_BRUSH.getValue(c), PresetsView.Category(c))
            } + listOf(
                Tile("Salvos", "★", SolidColor(VynexColors.Surface), PresetsView.Saved),
                Tile("Seus presets", "●", SolidColor(VynexColors.Surface), PresetsView.Mine),
            )
            items(tiles, key = { it.title }) { t ->
                val count = when (val v = t.view) {
                    is PresetsView.Category -> all.count { it.category == v.category }
                    PresetsView.Saved -> favorites.size
                    PresetsView.Mine -> library.userPresets.size
                    PresetsView.Home -> 0
                }
                CategoryTile(t, count) { view = t.view }
            }

            item(span = { GridItemSpan(3) }) { Featured(PresetCatalog.featured(epochDay), target, onPreview) }

            if (favorites.isNotEmpty()) item(span = { GridItemSpan(3) }) {
                Section("Salvos", favorites.size, "Seus favoritos", favorites, library.favorites, target, onPreview, onStar, onLong) {
                    view = PresetsView.Saved
                }
            }
            PresetCategory.entries.forEach { c ->
                item(span = { GridItemSpan(3) }) {
                    val list = all.filter { it.category == c }
                    Section(c.label, list.size, c.subtitle, list, library.favorites, target, onPreview, onStar, onLong) {
                        view = PresetsView.Category(c)
                    }
                }
            }
        }
    }

    if (saving) SavePresetDialog(onDismiss = { saving = false }) { name ->
        if (vm.saveLookAsPreset(name)) saving = false
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = VynexColors.Surface,
            title = { Text("Apagar “${p.name}”?") },
            confirmButton = { TextButton(onClick = { vm.presetStore.deleteUserPreset(p.id); deleting = null }) { Text("Apagar", color = VynexColors.Pink) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
}

private fun headerTitle(v: PresetsView, query: String) = when {
    query.isNotBlank() -> "Busca"
    v is PresetsView.Category -> v.category.label
    v == PresetsView.Saved -> "Salvos"
    v == PresetsView.Mine -> "Seus presets"
    else -> "Presets"
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(48.dp)
            .clip(RoundedCornerShape(24.dp)).background(VynexColors.Surface)
            .border(1.dp, VynexColors.Stroke, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⌕", fontSize = 18.sp, color = VynexColors.TextDim)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Buscar por nome ou efeito (glow, blur, zoom…)", color = VynexColors.TextDim, fontSize = 14.sp, maxLines = 1)
            BasicTextField(
                value, onChange, singleLine = true,
                textStyle = TextStyle(color = VynexColors.Text, fontSize = 14.sp),
                cursorBrush = SolidColor(VynexColors.Violet),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) Text("✕", color = VynexColors.TextDim, modifier = Modifier.pressable { onChange("") }.padding(6.dp))
    }
}

@Composable
private fun CategoryTile(t: Tile, count: Int, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(16.dp)).background(t.brush)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .pressable(onClick = onClick).padding(12.dp),
    ) {
        Text(t.glyph, fontSize = 16.sp, color = Color.White, modifier = Modifier.align(Alignment.TopStart))
        Text("$count", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.TopEnd))
        Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun Featured(list: List<Preset>, target: MediaClip?, onPreview: (Preset) -> Unit) {
    if (list.isEmpty()) return
    val pager = rememberPagerState { list.size }
    Column(Modifier.padding(top = 8.dp)) {
        HorizontalPager(pager, pageSpacing = 12.dp) { page ->
            val p = list[page]
            Row(
                Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(20.dp))
                    .background(Brush.horizontalGradient(listOf(VynexColors.Surface, Color(0xFF15153A))))
                    .border(1.dp, VynexColors.Violet.copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
            ) {
                PresetThumb(p, target, Modifier.width(140.dp).fillMaxSize())
                Column(Modifier.weight(1f).padding(16.dp)) {
                    Text("DESTAQUE DE HOJE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = VynexColors.Cyan)
                    Spacer(Modifier.height(6.dp))
                    Text(p.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = VynexColors.Text, maxLines = 1)
                    Text("${p.category.label} · ${p.description}", fontSize = 12.sp, color = VynexColors.TextDim, maxLines = 2)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(Color.White).pressable { onPreview(p) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) { Text("▶  Ver rodando", color = Color.Black, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
            repeat(list.size) { i ->
                Box(
                    Modifier.padding(3.dp).height(6.dp).width(if (i == pager.currentPage) 18.dp else 6.dp)
                        .clip(CircleShape).background(if (i == pager.currentPage) VynexColors.Violet else VynexColors.Stroke),
                )
            }
        }
    }
}

@Composable
private fun Section(
    title: String, count: Int, subtitle: String, list: List<Preset>, favorites: List<String>, target: MediaClip?,
    onPreview: (Preset) -> Unit, onStar: (Preset) -> Unit, onLong: (Preset) -> Unit, onSeeAll: () -> Unit,
) {
    Column(Modifier.padding(top = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = VynexColors.Text)
                    Text("  $count", fontSize = 13.sp, color = VynexColors.TextDim)
                }
                Text(subtitle, fontSize = 12.sp, color = VynexColors.TextDim)
            }
            Text("Ver tudo →", fontSize = 14.sp, color = VynexColors.Violet, modifier = Modifier.pressable(onClick = onSeeAll).padding(6.dp))
        }
        LazyRow(
            contentPadding = PaddingValues(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(list.take(12), key = { it.id }) { p ->
                PresetCard(p, p.id in favorites, target, Modifier.width(130.dp), onPreview, onStar, onLong)
            }
        }
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PresetCard(
    p: Preset, favorite: Boolean, target: MediaClip?, modifier: Modifier,
    onPreview: (Preset) -> Unit, onStar: (Preset) -> Unit, onLong: (Preset) -> Unit,
) {
    Box(
        modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(VynexColors.Surface)
            .combinedClickable(onClick = { onPreview(p) }, onLongClick = { onLong(p) }),
    ) {
        PresetThumb(p, target, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
        if (!p.builtIn) Text("●", fontSize = 12.sp, color = VynexColors.Cyan, modifier = Modifier.align(Alignment.TopStart).padding(10.dp))
        Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(30.dp).clip(CircleShape).background(Color(0x66000000))
                .pressable { onStar(p) },
            contentAlignment = Alignment.Center,
        ) { Text(if (favorite) "★" else "☆", color = if (favorite) VynexColors.Amber else Color.White, fontSize = 15.sp) }
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text(p.name.uppercase(), fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 2, lineHeight = 16.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(CATEGORY_DOT.getValue(p.category)))
                Text("  ${p.category.label}", fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}

/** Thumbnail: a frame of the target clip, color-graded for CCs; a styled sample for texts; a glyph otherwise. */
@OptIn(UnstableApi::class)
@Composable
private fun PresetThumb(p: Preset, target: MediaClip?, modifier: Modifier) {
    if (p.category == PresetCategory.TEXTS) {
        val s = p.textStyle
        Box(modifier.background(CATEGORY_BRUSH.getValue(PresetCategory.TEXTS)), contentAlignment = Alignment.Center) {
            Text(
                p.sampleText ?: p.name, maxLines = 2,
                modifier = Modifier
                    .then(if (s?.backgroundEnabled == true) Modifier.background(Color(s.backgroundColor), RoundedCornerShape(6.dp)) else Modifier)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = TextStyle(
                    color = Color(s?.color ?: 0xFFFFFFFF.toInt()),
                    fontSize = 20.sp,
                    fontWeight = if (s?.bold != false) FontWeight.Black else FontWeight.Normal,
                    fontStyle = if (s?.italic == true) FontStyle.Italic else FontStyle.Normal,
                    fontFamily = when (s?.fontId) { "serif" -> FontFamily.Serif; "monospace" -> FontFamily.Monospace; "cursive" -> FontFamily.Cursive; else -> FontFamily.SansSerif },
                    shadow = when {
                        s == null -> null
                        s.shadowRadius > 0f -> Shadow(Color(s.shadowColor), Offset(2f, 2f), 18f * s.shadowRadius / 0.3f)
                        s.outlineWidth > 0f -> Shadow(Color(s.outlineColor), Offset(2f, 2f), 2f)
                        else -> null
                    },
                ),
            )
        }
        return
    }
    val bmp = target?.let { clipFrame(it) }
    val filter = remember(p.id) {
        if (p.category == PresetCategory.CCS) ColorFilter.colorMatrix(composeMatrix(p.color ?: ColorAdjust(), p.filterId)) else null
    }
    Box(modifier.background(CATEGORY_BRUSH.getValue(p.category)), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = filter)
        if (p.category != PresetCategory.CCS) {
            Text(CATEGORY_GLYPH.getValue(p.category), fontSize = 30.sp, color = Color.White.copy(alpha = if (bmp != null) 0.75f else 0.9f))
        }
    }
}

@Composable
private fun clipFrame(clip: MediaClip): Bitmap? {
    val cache = LocalContext.current.container.thumbnails
    val h = with(LocalDensity.current) { 160.dp.roundToPx() }
    val isImage = clip.source.type == MediaType.IMAGE
    val t = clip.sourceInUs + (clip.sourceOutUs - clip.sourceInUs) / 3
    val bmp by produceState(cache.peek(clip.source.uri, t, h), clip.source.uri, t, h) {
        if (value == null) value = cache.frame(clip.source.uri, t, isImage, h)
    }
    return bmp
}

/** Same matrix the GPU uses (ClipColorEffect), converted to Compose's 4x5 row-major with 0..255 offsets. */
@OptIn(UnstableApi::class)
private fun composeMatrix(color: ColorAdjust, filterId: String?): ColorMatrix {
    val cm = ClipColorEffect(color, filterId, emptyList(), 0, 1, 0, 0, null, null).getMatrix(0, false)
    fun m(r: Int, c: Int) = cm[c * 4 + r]
    return ColorMatrix(
        floatArrayOf(
            m(0, 0), m(0, 1), m(0, 2), 0f, m(0, 3) * 255f,
            m(1, 0), m(1, 1), m(1, 2), 0f, m(1, 3) * 255f,
            m(2, 0), m(2, 1), m(2, 2), 0f, m(2, 3) * 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

@Composable
private fun SaveLookTile(onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, VynexColors.Violet, RoundedCornerShape(16.dp)).pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("＋", fontSize = 28.sp, color = VynexColors.Violet)
            Text("Salvar look\ndo clipe", fontSize = 13.sp, color = VynexColors.Violet, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun SavePresetDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("Meu preset") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VynexColors.Surface,
        title = { Text("Salvar como preset") },
        text = {
            Column {
                Text("Salva efeitos, filtro, ajustes e transição do clipe selecionado.", fontSize = 13.sp, color = VynexColors.TextDim)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text("Nome") })
            }
        },
        confirmButton = { GradientButton("Salvar", enabled = name.isNotBlank()) { onSave(name.trim()) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Bottom bar shown in the editor while a preset is playing live on the clip. */
@Composable
fun PresetPreviewBar(vm: EditorViewModel, preset: Preset, favorite: Boolean) {
    Column(Modifier.fillMaxWidth().background(VynexColors.Surface).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(preset.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = VynexColors.Text)
                Text("${preset.category.label} · ${preset.description}", fontSize = 12.sp, color = VynexColors.TextDim, maxLines = 2)
            }
            Text(
                if (favorite) "★" else "☆", fontSize = 22.sp, color = if (favorite) VynexColors.Amber else VynexColors.Text,
                modifier = Modifier.pressable { vm.presetStore.toggleFavorite(preset.id) }.padding(8.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(14.dp)).background(VynexColors.SurfaceHigh)
                    .pressable { vm.cancelPresetPreview() },
                contentAlignment = Alignment.Center,
            ) { Text("Voltar", color = VynexColors.Text, fontWeight = FontWeight.SemiBold) }
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(14.dp)).background(VynexColors.SurfaceHigh)
                    .pressable { vm.previewPreset(preset) },
                contentAlignment = Alignment.Center,
            ) { Text("↻  De novo", color = VynexColors.Text, fontWeight = FontWeight.SemiBold) }
            GradientButton("Aplicar", Modifier.weight(1f).height(46.dp)) { vm.applyPresetPreview() }
        }
    }
}
