package dev.personaliptv

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

enum class PlaybackTransport { WIFI, ETHERNET, CELLULAR, OTHER, OFFLINE }
enum class PlaybackLoadFailure { NONE, HTTP4XX, HTTP5XX, TIMEOUT, DNS, CONNECT, EOF, IO }
enum class PlaybackSource { DIRECT, RELAY, LOCAL }

data class PlaybackHealthSnapshot(
    val bufferedSeconds: Int,
    val byteAgeSeconds: Int?,
    val incomingKbps: Int,
    val videoKbps: Int?,
    val source: PlaybackSource,
    val transport: PlaybackTransport,
    val validated: Boolean,
    val loadFailure: PlaybackLoadFailure,
    val droppedFrames: Long
) {
    fun event(stage: String): String {
        require(stage in setOf("start", "ready", "stall", "error", "end"))
        return "Playback diagnostic: stage=$stage buffer=${bufferedSeconds.coerceIn(0, 3600)}s " +
            "byte_age=${byteAgeSeconds?.coerceIn(0, 3600)?.let { "${it}s" } ?: "unknown"} " +
            "incoming=${incomingKbps.coerceIn(0, 999999)}kbps " +
            "video=${videoKbps?.coerceIn(0, 999999)?.let { "${it}kbps" } ?: "unknown"} " +
            "source=${source.name.lowercase()} " +
            "network=${transport.name.lowercase()} validated=$validated " +
            "load=${loadFailure.name.lowercase()} dropped=${droppedFrames.coerceIn(0, 999999)}"
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackHealthTracker(private val context: Context, private val source: PlaybackSource) {
    private val receivedBytes = AtomicLong(0)
    private val lastByteAtMs = AtomicLong(0)
    private val lastLoadFailure = AtomicReference(PlaybackLoadFailure.NONE)
    private val lastLoadFailureAtMs = AtomicLong(0)
    private val droppedFrames = AtomicLong(0)
    internal var videoDecoderName: String? = null
        private set

    val transferListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork && bytesTransferred > 0) {
                receivedBytes.addAndGet(bytesTransferred.toLong())
                lastByteAtMs.set(SystemClock.elapsedRealtime())
            }
        }
    }

    val analyticsListener = object : AnalyticsListener {
        override fun onLoadError(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo,
                                 mediaLoadData: MediaLoadData, error: IOException, wasCanceled: Boolean) {
            if (!wasCanceled) {
                lastLoadFailure.set(classifyLoadFailure(error))
                lastLoadFailureAtMs.set(SystemClock.elapsedRealtime())
            }
        }

        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, frames: Int, elapsedMs: Long) {
            droppedFrames.addAndGet(frames.toLong().coerceAtLeast(0))
        }

        override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String,
                                               initializedTimestampMs: Long, initializationDurationMs: Long) {
            videoDecoderName = decoderName
        }
    }

    fun totalBytes(): Long = receivedBytes.get()

    fun snapshot(player: ExoPlayer, incomingKbps: Int): PlaybackHealthSnapshot {
        val now = SystemClock.elapsedRealtime()
        val byteAt = lastByteAtMs.get()
        val capabilities = runCatching {
            val manager = context.getSystemService(ConnectivityManager::class.java)
            manager?.activeNetwork?.let { manager.getNetworkCapabilities(it) }
        }.getOrNull()
        val transport = when {
            capabilities == null -> PlaybackTransport.OFFLINE
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> PlaybackTransport.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> PlaybackTransport.ETHERNET
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> PlaybackTransport.CELLULAR
            else -> PlaybackTransport.OTHER
        }
        val recentLoadFailure = if (now - lastLoadFailureAtMs.get() <= 60_000)
            lastLoadFailure.get() else PlaybackLoadFailure.NONE
        return PlaybackHealthSnapshot(
            bufferedSeconds = (player.totalBufferedDuration / 1000).toInt().coerceAtLeast(0),
            byteAgeSeconds = if (byteAt == 0L) null else ((now - byteAt) / 1000).toInt().coerceAtLeast(0),
            incomingKbps = incomingKbps,
            videoKbps = player.videoFormat?.bitrate?.takeIf { it > 0 }?.div(1000),
            source = source,
            transport = transport,
            validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            loadFailure = recentLoadFailure,
            droppedFrames = droppedFrames.get()
        )
    }

    companion object {
        fun classifyLoadFailure(error: IOException): PlaybackLoadFailure {
            val causes = generateSequence<Throwable>(error) { it.cause }.take(5).toList()
            val response = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
            if (response != null) return when (response) {
                in 400..499 -> PlaybackLoadFailure.HTTP4XX
                in 500..599 -> PlaybackLoadFailure.HTTP5XX
                else -> PlaybackLoadFailure.IO
            }
            return when {
                causes.any { it is SocketTimeoutException } -> PlaybackLoadFailure.TIMEOUT
                causes.any { it is UnknownHostException } -> PlaybackLoadFailure.DNS
                causes.any { it is ConnectException } -> PlaybackLoadFailure.CONNECT
                causes.any { it is EOFException } -> PlaybackLoadFailure.EOF
                else -> PlaybackLoadFailure.IO
            }
        }
    }
}
