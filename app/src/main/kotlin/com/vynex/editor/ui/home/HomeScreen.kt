package com.vynex.editor.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vynex.core.model.CanvasFormat
import com.vynex.editor.container
import com.vynex.editor.project.ProjectSummary
import com.vynex.editor.ui.components.Chip
import com.vynex.editor.ui.components.GradientButton
import com.vynex.editor.ui.components.formatTime
import com.vynex.editor.ui.components.pressable
import com.vynex.editor.ui.theme.VynexColors
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(onOpen: (String) -> Unit) {
    val container = LocalContext.current.container
    val repo = container.projects
    val projects by repo.summaries.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showNew by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<ProjectSummary?>(null) }

    LaunchedEffect(Unit) { repo.refresh() }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().background(VynexColors.Bg).statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text("Vynex", fontSize = 30.sp, fontWeight = FontWeight.Black, color = VynexColors.Text)
                Text("Editor de vídeo · v1.1", fontSize = 14.sp, color = VynexColors.TextDim)
                Spacer(Modifier.height(20.dp))
                NewProjectCard(onClick = { showNew = true })
                Spacer(Modifier.height(24.dp))
                Text(
                    if (projects.isEmpty()) "Nenhum projeto ainda" else "Projetos recentes",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = VynexColors.Text,
                )
            }
        }
        items(projects, key = { it.id }) { p ->
            ProjectCard(p, Modifier.animateItem(), onClick = { onOpen(p.id) }, onLongClick = { actionsFor = p })
        }
    }

    if (showNew) NewProjectDialog(
        onDismiss = { showNew = false },
        onCreate = { name, canvas ->
            showNew = false
            scope.launch { onOpen(repo.create(name, canvas).id) }
        },
    )

    actionsFor?.let { p ->
        ProjectActionsDialog(
            p,
            onDismiss = { actionsFor = null },
            onRename = { name -> scope.launch { repo.rename(p.id, name) }; actionsFor = null },
            onDelete = { scope.launch { repo.delete(p.id) }; actionsFor = null },
        )
    }
}

@Composable
private fun NewProjectCard(onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(20.dp))
            .background(VynexColors.Accent).pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("＋", fontSize = 34.sp, color = androidx.compose.ui.graphics.Color.White)
            Spacer(Modifier.padding(6.dp))
            Text("Novo projeto", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(p: ProjectSummary, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val container = LocalContext.current.container
    val heightPx = with(LocalDensity.current) { 180.dp.roundToPx() }
    val cover by produceState<Bitmap?>(null, p.coverUri) {
        value = p.coverUri?.let { container.thumbnails.frame(it, 0, p.coverIsImage, heightPx) }
    }
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(VynexColors.Surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).background(VynexColors.SurfaceHigh), contentAlignment = Alignment.Center) {
            val bmp = cover
            if (bmp != null) {
                Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Text("▶", fontSize = 28.sp, color = VynexColors.TextDim)
            }
            Text(
                formatTime(p.durationUs).substringBeforeLast('.'),
                fontSize = 11.sp, color = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                    .clip(RoundedCornerShape(6.dp)).background(VynexColors.Bg.copy(alpha = 0.7f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Column(Modifier.padding(10.dp)) {
            Text(p.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = VynexColors.Text, maxLines = 1)
            Text(
                "${p.canvas.label} · ${DateFormat.getDateInstance(DateFormat.SHORT).format(Date(p.updatedAtMs))}",
                fontSize = 11.sp, color = VynexColors.TextDim,
            )
        }
    }
}

@Composable
private fun NewProjectDialog(onDismiss: () -> Unit, onCreate: (String, CanvasFormat) -> Unit) {
    var name by remember { mutableStateOf("Meu vídeo") }
    var canvas by remember { mutableStateOf(CanvasFormat.PORTRAIT_9_16) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VynexColors.Surface,
        title = { Text("Novo projeto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Nome") })
                Text("Formato", fontSize = 12.sp, color = VynexColors.TextDim)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CanvasFormat.entries.forEach { f -> Chip(f.label, canvas == f) { canvas = f } }
                }
                Text(
                    when (canvas) {
                        CanvasFormat.PORTRAIT_9_16 -> "TikTok, Shorts, Reels"
                        CanvasFormat.LANDSCAPE_16_9 -> "YouTube, vídeos comuns"
                        CanvasFormat.SQUARE_1_1 -> "Feed quadrado"
                        CanvasFormat.PORTRAIT_4_5 -> "Feed vertical"
                    },
                    fontSize = 12.sp, color = VynexColors.TextDim,
                )
            }
        },
        confirmButton = { GradientButton("Criar", enabled = name.isNotBlank()) { onCreate(name.trim(), canvas) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun ProjectActionsDialog(p: ProjectSummary, onDismiss: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VynexColors.Surface,
        title = { Text(if (confirmDelete) "Apagar \"${p.name}\"?" else "Projeto") },
        text = {
            if (confirmDelete) Text("O projeto será removido. Os arquivos originais na galeria não são afetados.")
            else OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Nome") })
        },
        confirmButton = {
            if (confirmDelete) TextButton(onClick = onDelete) { Text("Apagar", color = VynexColors.Pink) }
            else TextButton(onClick = { onRename(name.trim()) }, enabled = name.isNotBlank()) { Text("Renomear") }
        },
        dismissButton = {
            if (confirmDelete) TextButton(onClick = onDismiss) { Text("Cancelar") }
            else TextButton(onClick = { confirmDelete = true }) { Text("Apagar", color = VynexColors.Pink) }
        },
    )
}
