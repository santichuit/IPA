package dev.personaliptv

import android.content.Context
import io.sentry.Sentry
import io.sentry.SentryAttribute
import io.sentry.SentryAttributes
import io.sentry.SentryLogLevel
import io.sentry.logger.SentryLogParameters
import java.util.UUID

object PlaybackTelemetry {
    private data class Entry(val event: String, val sessionId: String, val preset: BufferPreset,
                             val playback: PlaybackLogContext?)

    private val lock = Any()
    private val pending = ArrayDeque<Entry>()
    private var clientId = UUID.randomUUID().toString()
    private var publicIp: String? = null
    private var lastLookupAt = 0L
    private var resolving = false
    private const val refreshMs = 30 * 60 * 1000L
    private const val retryMs = 60 * 1000L

    private val allowed = listOf(
        Regex("App started"),
        Regex("Initial buffer"),
        Regex("Playback buffering"),
        Regex("Playback (started|resumed) after [0-9]+s"),
        Regex("Playback error: ERROR_CODE_[A-Z0-9_]+"),
        Regex("Playback diagnostic: stage=(start|ready|stall|error|end) buffer=[0-9]+s " +
            "byte_age=(unknown|[0-9]+s) incoming=[0-9]+kbps video=(unknown|[0-9]+kbps) " +
            "source=(direct|relay|local) " +
            "network=(wifi|ethernet|cellular|other|offline) validated=(true|false) " +
            "load=(none|http4xx|http5xx|timeout|dns|connect|eof|io) dropped=[0-9]+"),
        Regex("Buffer stalled; reconnect requested"),
        Regex("Reconnect attempt [1-5] scheduled"),
        Regex("Manual reconnect"),
        Regex("Buffer preset: (FAST|BALANCED|STABLE|ADAPTIVE)"),
        Regex("Adaptive cushion: target=[0-9]+s"),
        Regex("Playback continuity: mode=(adaptive|fixed) played_ms=[0-9]+ interruption_ms=[0-9]+ interruptions=[0-9]+"),
        Regex("Playback window: received_bytes=[0-9]+ min_buffer=(unknown|[0-9]+s) " +
            "max_buffer=(unknown|[0-9]+s) max_loading_gap=(unknown|[0-9]+s) dropped_frames=[0-9]+"),
        Regex("Playback video: width=[0-9]+ height=[0-9]+ fps_x100=[0-9]+"),
        Regex("Playback video decoder: name=[A-Za-z0-9._+-]{1,128} mime=video/[A-Za-z0-9._+-]{1,48}"),
        Regex("Playback video frames: rendered_total=[0-9]+ dropped_total=[0-9]+"),
        Regex("Playback interruption: duration_ms=[0-9]+ outcome=(resumed|ended)"),
        Regex("Playback HTTP response: status=[45][0-9]{2}"),
        Regex("Video output stalled: duration_ms=[0-9]+ advanced_ms=[0-9]+ rendered_frames=[0-9]+"),
        Regex("Video recovery requested"),
        Regex("Video recovery completed: first_frame_ms=[0-9]+"),
        Regex("First video frame rendered"),
        Regex("Guide refresh completed: matched_ids=[0-9]+ programmes=[0-9]+"),
        Regex("Guide refresh failed: (HTTP_[0-9]{3}|REDIRECT|WEB_PAGE|INVALID_HTTP|INVALID_XML|NO_MATCH|NETWORK|DNS|TIMEOUT|TLS)"),
        Regex("Update failed: (CONNECTING|DOWNLOADING|VERIFYING_SIZE|VERIFYING_CHECKSUM|VERIFYING_PACKAGE|SAVING)"),
        Regex("Telemetry test")
    )

    fun isSafe(event: String): Boolean = allowed.any { it.matches(event) }

    fun initialize(context: Context) {
        val prefs = context.getSharedPreferences("telemetry", Context.MODE_PRIVATE)
        val saved = prefs.getString("client_id", null)
        clientId = saved ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("client_id", it).apply()
        }
    }

    private fun refreshIfNeeded() {
        val now = System.currentTimeMillis()
        val shouldStart = synchronized(lock) {
            val wait = if (publicIp == "unavailable") retryMs else refreshMs
            if (resolving || now - lastLookupAt < wait) false
            else {
                resolving = true
                publicIp = null
                lastLookupAt = now
                true
            }
        }
        if (!shouldStart) return
        Thread({
            val resolved = PublicIpResolver.lookup() ?: "unavailable"
            val queued = synchronized(lock) {
                publicIp = resolved
                resolving = false
                pending.toList().also { pending.clear() }
            }
            queued.forEach { runCatching { emit(it, resolved) } }
        }, "iptv-public-ip").start()
    }

    private fun emit(entry: Entry, ip: String) {
        val attributes = SentryAttributes.of(
            SentryAttribute.stringAttribute("client.public_ip", ip),
            SentryAttribute.stringAttribute("client.id", clientId),
            SentryAttribute.stringAttribute("iptv.session", entry.sessionId),
            SentryAttribute.stringAttribute("iptv.buffer_preset", entry.preset.name.lowercase())
        )
        entry.playback?.let { playback ->
            attributes.add(SentryAttribute.stringAttribute("iptv.player", playback.slot.name.lowercase()))
            attributes.add(SentryAttribute.stringAttribute("iptv.delivery", playback.delivery.name.lowercase()))
            playback.channelName?.let { attributes.add(SentryAttribute.stringAttribute("iptv.channel", it)) }
            playback.channelGroup?.let { attributes.add(SentryAttribute.stringAttribute("iptv.channel_group", it)) }
            playback.channelId?.let { attributes.add(SentryAttribute.stringAttribute("iptv.channel_id", it)) }
            playback.viewId?.let { attributes.add(SentryAttribute.stringAttribute("iptv.view", it)) }
        }
        Sentry.logger().log(SentryLogLevel.INFO, SentryLogParameters.create(attributes), "[$ip] ${entry.event}")
    }

    internal fun send(event: String, sessionId: String, preset: BufferPreset, playback: PlaybackLogContext? = null) {
        if (BuildConfig.SENTRY_DSN.isBlank() || !isSafe(event)) return
        refreshIfNeeded()
        val entry = Entry(event, sessionId, preset, playback)
        val ip = synchronized(lock) {
            publicIp.also { if (it == null) {
                if (pending.size == 200) pending.removeFirst()
                pending.addLast(entry)
            } }
        }
        if (ip != null) emit(entry, ip)
    }
}
