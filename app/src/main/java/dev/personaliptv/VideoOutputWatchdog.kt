package dev.personaliptv

import android.os.Build
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

internal data class VideoOutputGap(val durationMs: Long, val advancedMs: Long, val renderedFrames: Int) {
    fun event() = "Video output stalled: duration_ms=$durationMs advanced_ms=$advancedMs rendered_frames=$renderedFrames"
}

internal class VideoOutputProgress {
    private var startMs: Long? = null
    private var lastTimeMs = 0L
    private var lastPositionMs = 0L
    private var lastFrames = 0
    private var advancedMs = 0L
    private var reported = false

    fun reset() { startMs = null }

    fun sample(now: Long, position: Long, renderedFrames: Int, healthyMiBoxBuffer: Boolean = false): VideoOutputGap? {
        val elapsed = now - lastTimeMs
        val advance = position - lastPositionMs
        if (startMs == null || renderedFrames != lastFrames || advance < 0 ||
            elapsed > 2_500 || advance > elapsed + 1_000) {
            startMs = now
            advancedMs = 0L
            reported = false
        } else {
            advancedMs += advance
        }
        lastFrames = renderedFrames
        lastTimeMs = now
        lastPositionMs = position
        val duration = now - checkNotNull(startMs)
        val minimumDuration = if (healthyMiBoxBuffer) 4_500L else 7_000L
        val minimumAdvance = if (healthyMiBoxBuffer) 3_500L else 5_000L
        if (reported || duration < minimumDuration || advancedMs < minimumAdvance) return null
        reported = true
        return VideoOutputGap(duration, advancedMs, renderedFrames)
    }
}

@OptIn(UnstableApi::class)
internal class VideoOutputWatchdog(private val player: ExoPlayer) {
    private val progress = VideoOutputProgress()
    private val isMiBox4 = Build.MODEL.equals("MIBOX4", ignoreCase = true)
    private var view: PlayerView? = null

    fun attach(next: PlayerView) {
        if (view === next) return
        view = next
        progress.reset()
    }

    fun detach(previous: PlayerView) {
        if (view !== previous) return
        view = null
        progress.reset()
    }

    fun poll(health: PlaybackHealthSnapshot): VideoOutputGap? {
        val surface = view?.videoSurfaceView
        val visible = surface?.isAttachedToWindow == true && surface.isShown &&
            surface.windowVisibility == android.view.View.VISIBLE && surface.width > 0 && surface.height > 0
        val tracks = player.currentTracks
        if (!visible || !player.isPlaying ||
            !tracks.isTypeSelected(C.TRACK_TYPE_VIDEO) || !tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) {
            progress.reset()
            return null
        }
        val counters = player.videoDecoderCounters
        if (counters == null) {
            progress.reset()
            return null
        }
        counters.ensureUpdated()
        val healthyMiBoxBuffer = isMiBox4 && health.bufferedSeconds >= 5 &&
            health.byteAgeSeconds?.let { it <= 3 } == true && health.loadFailure == PlaybackLoadFailure.NONE
        return progress.sample(SystemClock.elapsedRealtime(), player.currentPosition,
            counters.renderedOutputBufferCount, healthyMiBoxBuffer)
    }
}

/** Allows one recovery per minute and at most two during one tune. */
internal class VideoRecoveryBudget {
    private var lastRecoveryMs: Long? = null
    private var pendingRecoveryMs: Long? = null
    private var attempts = 0

    fun take(now: Long): Boolean {
        if (attempts >= 2 || lastRecoveryMs?.let { now - it < 60_000 } == true) return false
        lastRecoveryMs = now
        pendingRecoveryMs = now
        attempts++
        return true
    }

    fun takePendingRecovery(): Long? = pendingRecoveryMs.also { pendingRecoveryMs = null }
}
