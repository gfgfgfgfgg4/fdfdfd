package com.vynex.editor.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/** Narration capture to AAC/M4A in the project's media folder. Caller must hold RECORD_AUDIO. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAtMs = 0L

    val isRecording: Boolean get() = recorder != null

    fun start(outputDir: File): File {
        check(recorder == null) { "Already recording" }
        val out = File(outputDir, "voice_${System.currentTimeMillis()}.m4a")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(128_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release(); out.delete()
            throw e
        }
        recorder = r; file = out; startedAtMs = System.currentTimeMillis()
        return out
    }

    /** Returns the recorded file, or null if it was too short to be valid (MediaRecorder throws on stop then). */
    fun stop(): File? {
        val r = recorder ?: return null
        val f = file
        recorder = null; file = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        if (!ok) { f?.delete(); return null }
        return f
    }

    fun elapsedMs(): Long = if (recorder != null) System.currentTimeMillis() - startedAtMs else 0
}
