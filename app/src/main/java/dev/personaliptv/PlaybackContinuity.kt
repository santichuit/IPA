package dev.personaliptv

internal class PlaybackContinuity {
    enum class Phase { IDLE, PLAYING, INTERRUPTED }

    private var phase = Phase.IDLE
    private var changedAtMs: Long? = null
    private var playedMs = 0L
    private var interruptedMs = 0L
    private var interruptionMs = 0L
    private var interruptions = 0

    fun update(next: Phase, nowMs: Long) {
        val elapsed = changedAtMs?.let { nowMs - it } ?: 0L
        when (phase) {
            Phase.PLAYING -> playedMs += elapsed
            Phase.INTERRUPTED -> {
                interruptedMs += elapsed
                val previous = interruptionMs
                interruptionMs += elapsed
                if (previous < 1_000 && interruptionMs >= 1_000) interruptions++
            }
            Phase.IDLE -> Unit
        }
        if (next != Phase.INTERRUPTED) interruptionMs = 0
        phase = next
        changedAtMs = nowMs
    }

    fun drain(mode: String): String? {
        if (playedMs == 0L && interruptedMs == 0L) return null
        val event = "Playback continuity: mode=$mode played_ms=$playedMs interruption_ms=$interruptedMs " +
            "interruptions=$interruptions"
        playedMs = 0
        interruptedMs = 0
        interruptions = 0
        return event
    }
}
