package com.vynex.editor.ui.export

import android.content.Intent
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.vynex.core.export.ExportMath
import com.vynex.core.export.ExportQuality
import com.vynex.core.export.ExportResolution
import com.vynex.core.export.ExportSettings
import com.vynex.core.model.Project
import com.vynex.editor.export.DeviceCapabilities
import com.vynex.editor.export.ExportState
import com.vynex.editor.ui.components.Chip
import com.vynex.editor.ui.components.GradientButton
import com.vynex.editor.ui.components.pressable
import com.vynex.editor.ui.editor.EditorViewModel
import com.vynex.editor.ui.theme.VynexColors

@OptIn(UnstableApi::class)
@Composable
fun ExportSheet(vm: EditorViewModel, project: Project, onClose: () -> Unit) {
    val context = LocalContext.current
    val state by vm.exporter.state.collectAsStateWithLifecycle()
    var resolution by remember { mutableStateOf(ExportResolution.P1080) }
    var fps by remember { mutableStateOf(30) }
    var quality by remember { mutableStateOf(ExportQuality.MEDIUM) }

    val size = ExportMath.outputSize(project.canvas, resolution)
    val bitrate = ExportMath.bitrate(size, fps, quality)
    val estMb = ExportMath.estimatedBytes(bitrate, project.durationUs) / 1_000_000.0
    val supported = remember(project.canvas) {
        ExportResolution.entries.associateWith { r ->
            DeviceCapabilities.supportsResolution(r, ExportMath.outputSize(project.canvas, r), 30)
        }
    }

    Box(Modifier.fillMaxSize().background(VynexColors.Bg).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Exportar", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = VynexColors.Text, modifier = Modifier.weight(1f))
                if (state !is ExportState.Running) {
                    Text("✕", fontSize = 20.sp, color = VynexColors.TextDim, modifier = Modifier.pressable(onClick = onClose).padding(8.dp))
                }
            }

            when (val s = state) {
                is ExportState.Running -> {
                    val p by animateFloatAsState(s.progress, label = "progress")
                    Spacer(Modifier.height(40.dp))
                    Text("${(p * 100).toInt()}%", fontSize = 44.sp, fontWeight = FontWeight.Black, color = VynexColors.Text,
                        modifier = Modifier.align(Alignment.CenterHorizontally))
                    LinearProgressIndicator(
                        progress = { p }, color = VynexColors.Violet, trackColor = VynexColors.SurfaceHigh,
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    )
                    Text("${s.stage}… mantenha o app aberto.", fontSize = 13.sp, color = VynexColors.TextDim)
                    Spacer(Modifier.weight(1f))
                    GradientButton("Cancelar", Modifier.fillMaxWidth()) { vm.exporter.cancel() }
                }
                is ExportState.Done -> {
                    Spacer(Modifier.height(40.dp))
                    Text("✓", fontSize = 56.sp, color = VynexColors.Green, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text("Vídeo salvo na galeria (Movies/Vynex)", color = VynexColors.Text, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Text("%.1f MB".format(s.bytes / 1_000_000.0), color = VynexColors.TextDim, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Spacer(Modifier.weight(1f))
                    GradientButton("Compartilhar", Modifier.fillMaxWidth()) {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"; putExtra(Intent.EXTRA_STREAM, s.galleryUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, "Compartilhar vídeo"))
                    }
                    Chip("Voltar ao editor", false, onClick = onClose)
                }
                else -> {
                    Section("Resolução")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportResolution.entries.forEach { r ->
                            val ok = supported[r] == true
                            Chip(if (ok) r.label else "${r.label} (indisponível)", resolution == r, enabled = ok) { resolution = r }
                        }
                    }
                    Section("Taxa de quadros")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportSettings.SUPPORTED_FPS.forEach { f -> Chip("$f FPS", fps == f) { fps = f } }
                    }
                    Section("Qualidade")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportQuality.entries.forEach { q -> Chip(q.label, quality == q) { quality = q } }
                    }
                    Text(
                        "${size.width}×${size.height} · ${"%.1f".format(bitrate / 1e6)} Mbps · ~${"%.0f".format(estMb)} MB",
                        fontSize = 12.sp, color = VynexColors.TextDim,
                    )
                    if (fps == 60) Text("60 FPS mantém no máximo a taxa original dos clipes.", fontSize = 12.sp, color = VynexColors.TextDim)
                    if (s is ExportState.Failed) Text(s.message, fontSize = 13.sp, color = VynexColors.Pink)
                    Spacer(Modifier.weight(1f))
                    GradientButton("Exportar vídeo", Modifier.fillMaxWidth()) {
                        vm.startExport(ExportSettings(resolution, fps, quality))
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) = Text(text, fontSize = 13.sp, color = VynexColors.TextDim)
