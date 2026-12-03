package com.vynex.editor.media

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.vynex.core.model.MediaSource
import com.vynex.core.model.MediaType
import com.vynex.core.model.US_PER_MS
import com.vynex.editor.project.ProjectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed interface ImportResult {
    data class Ok(val source: MediaSource) : ImportResult
    data class Failed(val uri: Uri, val reason: String) : ImportResult
}

/**
 * Turns picker URIs into [MediaSource]s that stay readable after an app restart:
 *  1. take a persistable read grant (works for SAF and, on most devices, the photo picker);
 *  2. if that is refused, copy the file into the project's media folder.
 * Then probes duration, size and audio presence. Files that can't be probed are rejected, not guessed.
 */
class MediaImporter(private val context: Context, private val projects: ProjectRepository) {
    private val resolver: ContentResolver = context.contentResolver

    suspend fun import(projectId: String, uris: List<Uri>, expected: MediaType? = null): List<ImportResult> =
        withContext(Dispatchers.IO) { uris.map { importOne(projectId, it, expected) } }

    private fun importOne(projectId: String, uri: Uri, expected: MediaType?): ImportResult {
        val type = expected ?: typeOf(uri) ?: return ImportResult.Failed(uri, "Tipo de arquivo não suportado")
        val stable = persistOrCopy(projectId, uri) ?: return ImportResult.Failed(uri, "Sem permissão de leitura")
        return runCatching { probe(stable, type) }
            .fold({ ImportResult.Ok(it) }, { ImportResult.Failed(uri, it.message ?: "Falha ao ler mídia") })
    }

    /** Probes a local file created by the app (e.g. a narration recording). */
    fun probeFile(file: File, type: MediaType): MediaSource = probe(Uri.fromFile(file), type)

    private fun typeOf(uri: Uri): MediaType? {
        val mime = resolver.getType(uri) ?: return null
        return when {
            mime.startsWith("video/") -> MediaType.VIDEO
            mime.startsWith("image/") -> MediaType.IMAGE
            mime.startsWith("audio/") -> MediaType.AUDIO
            else -> null
        }
    }

    private fun persistOrCopy(projectId: String, uri: Uri): Uri? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri
        val persisted = runCatching {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.isSuccess
        if (persisted) return uri
        return runCatching {
            val name = displayName(uri).ifBlank { "media" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val dst = File(projects.mediaDir(projectId), "${System.nanoTime()}_$name")
            resolver.openInputStream(uri)!!.use { input -> dst.outputStream().use { input.copyTo(it) } }
            Uri.fromFile(dst)
        }.getOrNull()
    }

    private fun displayName(uri: Uri): String =
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()

    private fun probe(uri: Uri, type: MediaType): MediaSource {
        val name = displayName(uri)
        if (type == MediaType.IMAGE) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
            require(opts.outWidth > 0 && opts.outHeight > 0) { "Imagem inválida" }
            return MediaSource(uri.toString(), type, MediaSource.IMAGE_DEFAULT_US, opts.outWidth, opts.outHeight, false, name)
        }
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, uri)
            val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            require(durMs != null && durMs > 0) { "Duração desconhecida" }
            val hasAudio = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            if (type == MediaType.AUDIO) {
                require(hasAudio) { "Arquivo sem faixa de áudio" }
                return MediaSource(uri.toString(), type, durMs * US_PER_MS, 0, 0, true, name)
            }
            require(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") { "Arquivo sem vídeo" }
            var w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            require(w > 0 && h > 0) { "Resolução de vídeo desconhecida" }
            return MediaSource(uri.toString(), type, durMs * US_PER_MS, w, h, hasAudio, name)
        } finally {
            mmr.release()
        }
    }
}
