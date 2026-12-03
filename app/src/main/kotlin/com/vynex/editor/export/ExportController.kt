package com.vynex.editor.export

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.vynex.core.export.ExportMath
import com.vynex.core.export.ExportSettings
import com.vynex.core.model.Project
import com.vynex.editor.engine.CompositionFactory
import com.vynex.editor.engine.RenderTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Float, val stage: String) : ExportState
    data class Done(val galleryUri: Uri, val bytes: Long) : ExportState
    data class Failed(val message: String) : ExportState
}

/**
 * Runs a Transformer export of the project. Must be driven from the main thread (Transformer's looper).
 * Output goes to cache first, then is copied into the gallery; the cache file is deleted afterwards.
 */
@UnstableApi
class ExportController(
    private val context: Context,
    private val factory: CompositionFactory,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state

    private var transformer: Transformer? = null
    private var poller: Job? = null
    private var output: File? = null

    fun start(project: Project, settings: ExportSettings) {
        if (_state.value is ExportState.Running) return
        val size = ExportMath.outputSize(project.canvas, settings.resolution)
        val mime = DeviceCapabilities.pickVideoMime(size, settings.frameRate)
            ?: return fail("O dispositivo não tem encoder para ${size.width}x${size.height} @ ${settings.frameRate} fps")
        val composition = try {
            factory.build(project, RenderTarget(size.width, size.height, settings.frameRate, forExport = true))
        } catch (e: Exception) {
            return fail(e.message ?: "Projeto inválido para exportação")
        }
        val bitrate = ExportMath.bitrate(size, settings.frameRate, settings.quality)
        val out = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4").also { output = it }

        val t = Transformer.Builder(context)
            .setVideoMimeType(mime)
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                    .setEnableFallback(true)
                    .build(),
            )
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) = onFinished(project, out)
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    out.delete()
                    fail("Falha na exportação: ${exportException.errorCodeName}")
                }
            })
            .build()
        transformer = t
        _state.value = ExportState.Running(0f, "Renderizando")
        t.start(composition, out.absolutePath)

        val holder = ProgressHolder()
        poller = scope.launch(Dispatchers.Main) {
            while (isActive && _state.value is ExportState.Running) {
                if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    _state.value = ExportState.Running(holder.progress / 100f * 0.97f, "Renderizando")
                }
                delay(200)
            }
        }
    }

    private fun onFinished(project: Project, file: File) {
        poller?.cancel()
        _state.value = ExportState.Running(0.98f, "Salvando na galeria")
        scope.launch(Dispatchers.Main) {
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val safeName = project.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "Vynex" }
                val bytes = file.length()
                val uri = GallerySaver.saveVideo(context, file, "${safeName}_$stamp.mp4")
                _state.value = ExportState.Done(uri, bytes)
            } catch (e: Exception) {
                fail("Vídeo renderizado, mas não foi possível salvar na galeria: ${e.message}")
            } finally {
                file.delete()
                transformer = null
            }
        }
    }

    fun cancel() {
        transformer?.cancel()
        transformer = null
        poller?.cancel()
        output?.delete()
        _state.value = ExportState.Idle
    }

    fun reset() { if (_state.value !is ExportState.Running) _state.value = ExportState.Idle }

    private fun fail(message: String) {
        poller?.cancel()
        transformer = null
        _state.value = ExportState.Failed(message)
    }
}
