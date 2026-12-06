package dev.personaliptv

enum class BufferPreset(val label: String, val minMs: Int, val maxMs: Int, val startMs: Int, val rebufferMs: Int) {
    FAST("Low latency", 5_000, 15_000, 1_000, 2_000),
    BALANCED("Balanced", 15_000, 45_000, 2_000, 5_000),
    STABLE("Stable", 30_000, 90_000, 5_000, 10_000),
    ADAPTIVE("Adaptive", 30_000, 60_000, 5_000, 5_000);

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.name == value } ?: BALANCED
    }
}

object PlaybackRecovery {
    internal fun shouldRetryLiveEnd(playbackRequested: Boolean, attempts: Int): Boolean =
        playbackRequested && attempts < 5

    // Give a new stream longer to start, but recover sooner after live playback has stopped.
    fun stallTimeoutMs(hasPlayed: Boolean): Long = if (hasPlayed) 15_000L else 30_000L

    fun shouldRetry(errorCodeName: String, httpStatus: Int?): Boolean =
        (httpStatus != null && httpStatus in 500..599) || errorCodeName in setOf(
            "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED",
            "ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT",
            "ERROR_CODE_IO_UNSPECIFIED",
            "ERROR_CODE_TIMEOUT"
        )
}
