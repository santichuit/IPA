package dev.personaliptv

import android.content.Context
import io.sentry.Sentry
import io.sentry.SentryAttribute
import io.sentry.SentryAttributes
import io.sentry.SentryLogLevel
import io.sentry.logger.SentryLogParameters
import java.util.UUID

object PlaybackTelemetry {
    private data class Entry(val event: String, val sessionId: String, val preset: BufferPreset)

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
        Regex("Playback diagnostic: stage=(start|stall|error) buffer=[0-9]+s " +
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
        Sentry.logger().log(SentryLogLevel.INFO, SentryLogParameters.create(attributes), "[$ip] ${entry.event}")
    }

    fun send(event: String, sessionId: String, preset: BufferPreset) {
        if (BuildConfig.SENTRY_DSN.isBlank() || !isSafe(event)) return
        refreshIfNeeded()
        val entry = Entry(event, sessionId, preset)
        val ip = synchronized(lock) {
            publicIp.also { if (it == null) {
                if (pending.size == 200) pending.removeFirst()
                pending.addLast(entry)
            } }
        }
        if (ip != null) emit(entry, ip)
    }
}
