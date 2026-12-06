package dev.personaliptv

import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

internal const val ADAPTIVE_FILL_LIMIT_MS = 36_000L
internal val LocalBufferPreset = staticCompositionLocalOf { BufferPreset.BALANCED }

internal fun usesAdaptiveLiveBuffer(preset: BufferPreset, uri: String): Boolean {
    val source = Uri.parse(uri)
    return preset == BufferPreset.ADAPTIVE && source.scheme in setOf("http", "https") &&
        source.path?.endsWith(".m3u8", ignoreCase = true) != true
}

@OptIn(UnstableApi::class)
internal fun streamLoadControl(preset: BufferPreset, adaptive: Boolean, initialTarget: Int = 8,
                               targetBufferBytes: Int? = null): LoadControl {
    val fixed = if (preset == BufferPreset.ADAPTIVE && !adaptive) BufferPreset.STABLE else preset
    val base = DefaultLoadControl.Builder()
        .setBufferDurationsMsForStreaming(fixed.minMs, fixed.maxMs, fixed.startMs, fixed.rebufferMs)
        .setPrioritizeTimeOverSizeThresholdsForStreaming(targetBufferBytes == null)
        .apply { targetBufferBytes?.let(::setTargetBufferBytes) }
        .build()
    return if (adaptive) AdaptiveLiveBuffer(base, initialTarget) else base
}

/** Builds actual media ahead of playback on continuous live streams. */
@OptIn(UnstableApi::class)
internal class AdaptiveLiveBuffer(
    private val delegate: LoadControl,
    initialTarget: Int = 8,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime
) : LoadControl {
    @Volatile
    var targetSeconds = initialTarget.coerceIn(8, 30)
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

    // Kotlin interface delegation does not forward these Java default methods.
    override fun onTracksSelected(
        parameters: LoadControl.Parameters,
        trackGroups: TrackGroupArray,
        trackSelections: Array<out ExoTrackSelection?>
    ) = delegate.onTracksSelected(parameters, trackGroups, trackSelections)

    override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)
    override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)
    override fun getAllocator(playerId: PlayerId): Allocator = delegate.getAllocator(playerId)
    override fun getBackBufferDurationUs(playerId: PlayerId) = delegate.getBackBufferDurationUs(playerId)
    override fun retainBackBufferFromKeyframe(playerId: PlayerId) = delegate.retainBackBufferFromKeyframe(playerId)
    override fun shouldContinueLoading(parameters: LoadControl.Parameters) =
        delegate.shouldContinueLoading(parameters)

    override fun shouldContinuePreloading(
        playerId: PlayerId,
        timeline: Timeline,
        mediaPeriodId: MediaPeriodId,
        bufferedDurationUs: Long
    ) = delegate.shouldContinuePreloading(playerId, timeline, mediaPeriodId, bufferedDurationUs)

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
