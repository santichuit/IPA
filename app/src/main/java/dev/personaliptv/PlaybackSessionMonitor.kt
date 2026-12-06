package dev.personaliptv

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer

/** Samples one player. Its callbacks and polling run on the player's application thread. */
@OptIn(UnstableApi::class)
internal class PlaybackSessionMonitor(
    private val player: ExoPlayer,
    private val health: PlaybackHealthTracker,
    private val adaptiveBuffer: AdaptiveLiveBuffer?,
    private val videoRecoveryStartedAt: Long?,
    private val emit: (String) -> Unit
) {
    private val continuity = PlaybackContinuity()
    private val byteSamples = ArrayDeque<Pair<Long, Long>>()
    private var incomingKbps = 0
    private var hasPlayed = false
    private var startingSince: Long? = null
    private var interruptionSince: Long? = null
    private var wasBuffering = false
    private var reportedFirstFrame = false
    private var reportedDecoder: String? = null
    private var observedTarget = adaptiveBuffer?.targetSeconds
    private var reportAt = SystemClock.elapsedRealtime() + REPORT_INTERVAL_MS
    private var reportedBytes = 0L
    private var reportedDropped = 0L
    private var minBuffer: Int? = null
    private var maxBuffer: Int? = null
    private var maxLoadingGap: Int? = null

    fun snapshot() = health.snapshot(player, incomingKbps)

    fun onEvents(recovering: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val buffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        if (buffering && !wasBuffering) {
            if (hasPlayed) {
                emit("Playback buffering")
                if (interruptionSince == null) emit(snapshot().event("start"))
            } else if (startingSince == null) {
                startingSince = now
                emit("Initial buffer")
                observedTarget?.let { emit("Adaptive cushion: target=${it}s") }
            }
        }
        wasBuffering = buffering
        val phase = when {
            player.isPlaying -> PlaybackContinuity.Phase.PLAYING
            hasPlayed && player.playWhenReady && (buffering || recovering) -> PlaybackContinuity.Phase.INTERRUPTED
            else -> PlaybackContinuity.Phase.IDLE
        }
        if (phase == PlaybackContinuity.Phase.INTERRUPTED && interruptionSince == null) interruptionSince = now
        if (phase == PlaybackContinuity.Phase.PLAYING) {
            if (!hasPlayed) {
                val wait = startingSince?.let { now - it } ?: 0L
                emit("Playback started after ${wait / 1_000}s")
                emit(snapshot().event("ready"))
                reportVideo()
            } else interruptionSince?.let {
                emit("Playback resumed after ${(now - it) / 1_000}s")
                if (now - it >= 1_000) emit(snapshot().event("ready"))
            }
            hasPlayed = true
        }
        if (phase != PlaybackContinuity.Phase.INTERRUPTED) finishInterruption(now, player.isPlaying)
        continuity.update(phase, now)
    }

    fun onError(error: PlaybackException, sample: PlaybackHealthSnapshot = snapshot()) {
        emit("Playback error: ${error.errorCodeName}")
        emit(sample.event("error"))
        generateSequence<Throwable>(error) { it.cause }.take(5)
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
            ?.responseCode?.takeIf { it in 400..599 }
            ?.let { emit("Playback HTTP response: status=$it") }
    }

    fun onRenderedFirstFrame() {
        if (reportedFirstFrame) return
        reportedFirstFrame = true
        emit("First video frame rendered")
        videoRecoveryStartedAt?.let {
            emit("Video recovery completed: first_frame_ms=${(SystemClock.elapsedRealtime() - it).coerceAtLeast(0)}")
        }
    }

    fun poll(recovering: Boolean = false): PlaybackHealthSnapshot {
        val now = SystemClock.elapsedRealtime()
        val bytes = health.totalBytes()
        byteSamples.addLast(now to bytes)
        while (byteSamples.size > 1 && now - byteSamples.first().first > 10_000) byteSamples.removeFirst()
        val (firstMs, firstBytes) = byteSamples.first()
        incomingKbps = if (now == firstMs) 0 else
            ((bytes - firstBytes) * 8 / (now - firstMs)).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        val sample = snapshot()
        onEvents(recovering)
        reportDecoder()
        if (player.isPlaying || interruptionSince != null) {
            minBuffer = minOf(minBuffer ?: sample.bufferedSeconds, sample.bufferedSeconds)
            maxBuffer = maxOf(maxBuffer ?: sample.bufferedSeconds, sample.bufferedSeconds)
        }
        if (player.playWhenReady && (player.isLoading || player.playbackState == Player.STATE_BUFFERING)) {
            sample.byteAgeSeconds?.let { maxLoadingGap = maxOf(maxLoadingGap ?: it, it) }
        }
        adaptiveBuffer?.targetSeconds?.takeIf { it != observedTarget }?.let {
            observedTarget = it
            emit("Adaptive cushion: target=${it}s")
        }
        if (now >= reportAt) {
            report(bytes, sample.droppedFrames)
            reportAt = now + REPORT_INTERVAL_MS
        }
        return sample
    }

    fun close() {
        val now = SystemClock.elapsedRealtime()
        finishInterruption(now, resumed = false)
        continuity.update(PlaybackContinuity.Phase.IDLE, now)
        report(health.totalBytes(), snapshot().droppedFrames)
    }

    private fun finishInterruption(now: Long, resumed: Boolean) {
        val since = interruptionSince ?: return
        interruptionSince = null
        val duration = now - since
        if (duration >= 1_000) {
            emit("Playback interruption: duration_ms=$duration outcome=${if (resumed) "resumed" else "ended"}")
        }
    }

    private fun report(bytes: Long, dropped: Long) {
        val played = continuity.drain(if (adaptiveBuffer != null) "adaptive" else "fixed")
        played?.let(emit)
        if (played != null || bytes != reportedBytes || dropped != reportedDropped) {
            fun seconds(value: Int?) = value?.let { "${it}s" } ?: "unknown"
            emit("Playback window: received_bytes=${bytes - reportedBytes} min_buffer=${seconds(minBuffer)} " +
                "max_buffer=${seconds(maxBuffer)} max_loading_gap=${seconds(maxLoadingGap)} " +
                "dropped_frames=${dropped - reportedDropped}")
            player.videoDecoderCounters?.let { counters ->
                counters.ensureUpdated()
                emit("Playback video frames: rendered_total=${counters.renderedOutputBufferCount.coerceAtLeast(0)} " +
                    "dropped_total=${counters.droppedBufferCount.coerceAtLeast(0)}")
            }
        }
        reportedBytes = bytes
        reportedDropped = dropped
        minBuffer = null
        maxBuffer = null
        maxLoadingGap = null
    }

    private fun reportVideo() {
        val format = player.videoFormat ?: return
        val fps = format.frameRate.takeIf { it.isFinite() && it > 0 } ?: 0f
        emit("Playback video: width=${format.width.coerceAtLeast(0)} height=${format.height.coerceAtLeast(0)} " +
            "fps_x100=${(fps * 100).toInt()}")
    }

    private fun reportDecoder() {
        val name = health.videoDecoderName?.takeIf(DECODER_NAME::matches) ?: return
        val mime = player.videoFormat?.sampleMimeType?.takeIf(VIDEO_MIME::matches) ?: return
        val event = "Playback video decoder: name=$name mime=$mime"
        if (event != reportedDecoder) {
            reportedDecoder = event
            emit(event)
        }
    }

    private companion object {
        const val REPORT_INTERVAL_MS = 300_000L
        val DECODER_NAME = Regex("[A-Za-z0-9._+-]{1,128}")
        val VIDEO_MIME = Regex("video/[A-Za-z0-9._+-]{1,48}")
    }
}
