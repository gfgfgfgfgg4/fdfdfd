package com.vynex.editor.engine.effects

import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import android.graphics.Matrix

/**
 * Single place that decides how a per-clip effect turns Media3's presentationTimeUs into clip-local time.
 *
 * ASSUMPTION (not yet measured on a device): inside an EditedMediaItemSequence, per-item effects receive
 * timestamps on the sequence timeline (cumulative, i.e. clip N starts at the sum of previous durations).
 * If the [TimestampProbe] log shows each clip restarting near 0 instead, set [ITEM_TIMESTAMPS_CUMULATIVE] = false.
 */
object EffectTime {
    const val ITEM_TIMESTAMPS_CUMULATIVE = true

    fun local(presentationTimeUs: Long, clipStartUs: Long): Long =
        if (ITEM_TIMESTAMPS_CUMULATIVE) presentationTimeUs - clipStartUs else presentationTimeUs
}

/** Debug-only identity effect that logs the timestamps an item's effects receive. Remove once verified. */
@UnstableApi
class TimestampProbe(private val label: String, private val clipStartUs: Long) : MatrixTransformation {
    private var frames = 0
    override fun getMatrix(presentationTimeUs: Long): Matrix {
        if (frames++ % 30 == 0) Log.d("VynexTime", "$label clipStart=$clipStartUs pts=$presentationTimeUs")
        return Matrix()
    }
}
