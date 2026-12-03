package com.vynex.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Timeline/cover thumbnails. Times are bucketed to 0.5 s so scrolling and zooming reuse frames.
 * Decoding is limited to 2 concurrent retrievers to keep the UI thread and codecs free for playback.
 */
class ThumbnailCache(private val context: Context) {
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val gate = Semaphore(2)

    fun peek(uri: String, timeUs: Long, heightPx: Int): Bitmap? = cache.get(key(uri, timeUs, heightPx))

    suspend fun frame(uri: String, timeUs: Long, isImage: Boolean, heightPx: Int): Bitmap? {
        val k = key(uri, if (isImage) 0 else timeUs, heightPx)
        cache.get(k)?.let { return it }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                cache.get(k) ?: runCatching {
                    if (isImage) decodeImage(Uri.parse(uri), heightPx) else decodeVideo(Uri.parse(uri), bucket(timeUs), heightPx)
                }.getOrNull()?.also { cache.put(k, it) }
            }
        }
    }

    private fun decodeVideo(uri: Uri, timeUs: Long, heightPx: Int): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(context, uri)
            val w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            val h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val (dw, dh) = if (rot == 90 || rot == 270) h to w else w to h
            val outH = heightPx.coerceAtLeast(16)
            val outW = (outH * dw.toFloat() / dh).toInt().coerceAtLeast(16)
            mmr.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, outW, outH)
        } finally {
            mmr.release()
        }
    }

    private fun decodeImage(uri: Uri, heightPx: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= heightPx) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun bucket(timeUs: Long) = (timeUs / BUCKET_US) * BUCKET_US
    private fun key(uri: String, timeUs: Long, h: Int) = "$uri@${bucket(timeUs)}@$h"

    private companion object { const val BUCKET_US = 500_000L }
}
