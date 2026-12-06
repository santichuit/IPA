package dev.personaliptv

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import dev.personaliptv.data.Channel
import dev.personaliptv.data.M3uParser
import java.util.UUID

@OptIn(UnstableApi::class)
class AplPlaybackSession(
    context: Context,
    private val player: ExoPlayer,
    http: DefaultHttpDataSource.Factory,
    url: String,
    channelId: String,
    channelName: String,
    channelGroup: String,
    preview: Boolean,
    secondary: Boolean,
    viewId: String,
    preset: BufferPreset,
    control: LoadControl
) {
    private val source = Uri.parse(url)
    private val health = PlaybackHealthTracker(context, when {
        source.scheme !in setOf("http", "https") -> PlaybackSource.LOCAL
        source.host in setOf("127.0.0.1", "localhost") -> PlaybackSource.RELAY
        else -> PlaybackSource.DIRECT
    })
    private val sessionId = UUID.randomUUID().toString()
    private val logContext = PlaybackLogContext.create(
        channel = channelId.takeIf(String::isNotBlank)?.let {
            Channel(M3uParser.sha256("apl:$it"), channelName, channelGroup, "", "", url)
        },
        slot = when {
            secondary -> PlaybackSlot.SECONDARY
            preview -> PlaybackSlot.PREVIEW
            else -> PlaybackSlot.PRIMARY
        },
        delivery = if (source.path.orEmpty().endsWith(".m3u8", true)) PlaybackDelivery.HLS else PlaybackDelivery.PROGRESSIVE,
        viewId = viewId.takeIf { it.matches(Regex("[a-z0-9-]{1,48}")) } ?: sessionId
    )
    private val adaptive = control as? AdaptiveLiveBuffer
    private val monitor = PlaybackSessionMonitor(player, health, adaptive, null) { event ->
        PlaybackTelemetry.send(event, sessionId, preset, logContext)
    }
    @Volatile
    var fillingCushion: Boolean = false
        private set

    init {
        http.setTransferListener(health.transferListener)
        player.addAnalyticsListener(health.analyticsListener)
    }

    fun poll() {
        val sample = monitor.poll()
        fillingCushion = adaptive != null && sample.bufferedSeconds >= 2 &&
            sample.byteAgeSeconds?.let { it <= 3 } == true && player.isLoading
    }

    fun adaptiveTarget(): Int = adaptive?.targetSeconds ?: 0
    fun firstFrame() { monitor.onRenderedFirstFrame() }
    fun error(error: PlaybackException) { monitor.onError(error) }

    fun close() {
        monitor.close()
        player.removeAnalyticsListener(health.analyticsListener)
    }

    companion object {
        @JvmStatic
        fun appStarted(context: Context) {
            PlaybackTelemetry.send("App started", UUID.randomUUID().toString(), AplBufferSettings.selected(context))
        }
    }
}
