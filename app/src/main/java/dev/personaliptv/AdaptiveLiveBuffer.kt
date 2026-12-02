package dev.personaliptv

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId

internal const val ADAPTIVE_FILL_LIMIT_MS = 36_000L
internal val LocalBufferPreset = staticCompositionLocalOf { BufferPreset.BALANCED }

internal fun usesAdaptiveLiveBuffer(preset: BufferPreset, uri: String): Boolean {
    val source = Uri.parse(uri)
    return preset == BufferPreset.ADAPTIVE && source.scheme in setOf("http", "https") &&
        source.path?.endsWith(".m3u8", ignoreCase = true) != true
}

@OptIn(UnstableApi::class)
internal fun streamLoadControl(preset: BufferPreset, adaptive: Boolean): LoadControl {
    val fixed = if (preset == BufferPreset.ADAPTIVE && !adaptive) BufferPreset.STABLE else preset
    val base = DefaultLoadControl.Builder()
        .setBufferDurationsMsForStreaming(fixed.minMs, fixed.maxMs, fixed.startMs, fixed.rebufferMs)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()
    return if (adaptive) AdaptiveLiveBuffer(base) else base
}

/** Builds actual media ahead of playback on continuous live streams. */
@OptIn(UnstableApi::class)
internal class AdaptiveLiveBuffer(
    private val delegate: LoadControl,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime
) : LoadControl by delegate {
    @Volatile
    var targetSeconds = 8
        private set

    private var starting = true
    private var fillingSinceMs: Long? = null
    private var depleted = false
    private var raisedTarget = false

    @Synchronized
    override fun onPrepared(playerId: PlayerId) {
        starting = true
        resetFill()
        delegate.onPrepared(playerId)
    }

    @Synchronized
    override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
        val normallyReady = delegate.shouldStartPlayback(parameters)
        if (parameters.targetLiveOffsetUs != C.TIME_UNSET || !parameters.playWhenReady) {
            if (normallyReady) starting = false
            resetFill()
            return normallyReady
        }
        if (parameters.rebuffering) starting = false
        if (!starting && !parameters.rebuffering) return normallyReady

        val now = nowMs()
        val bufferMs = parameters.bufferedDurationUs / 1_000
        val since = fillingSinceMs ?: now.also {
            fillingSinceMs = it
            depleted = !starting && bufferMs <= 2_000
        }
        val elapsed = now - since
        if (depleted && !raisedTarget && elapsed >= 2_000) noteDepletion()
        val needsCushion = starting || depleted
        val ready = normallyReady && (!needsCushion || bufferMs >= targetSeconds * 1_000L ||
            elapsed >= ADAPTIVE_FILL_LIMIT_MS)
        if (ready) {
            starting = false
            resetFill()
        }
        return ready
    }

    @Synchronized
    fun noteDepletion(byteGapSeconds: Int = 0) {
        if (starting) return
        val nextStep = if (raisedTarget) targetSeconds else targetSeconds + 8
        targetSeconds = maxOf(nextStep, byteGapSeconds.coerceIn(0, 30) + 4).coerceAtMost(30)
        raisedTarget = true
    }

    private fun resetFill() {
        fillingSinceMs = null
        depleted = false
        raisedTarget = false
    }
}
