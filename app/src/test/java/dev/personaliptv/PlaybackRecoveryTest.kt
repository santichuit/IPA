package dev.personaliptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryTest {
    @Test fun liveEndRecoveryRespectsPlayIntentAndRetryLimit() {
        assertTrue(PlaybackRecovery.shouldRetryLiveEnd(playbackRequested = true, attempts = 4))
        assertFalse(PlaybackRecovery.shouldRetryLiveEnd(playbackRequested = true, attempts = 5))
        assertFalse(PlaybackRecovery.shouldRetryLiveEnd(playbackRequested = false, attempts = 0))
    }

    @Test fun retriesTheTimeoutSeenOnTheXiaomi() {
        assertTrue(PlaybackRecovery.shouldRetry("ERROR_CODE_TIMEOUT", null))
        assertTrue(PlaybackRecovery.shouldRetry("ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", null))
        assertTrue(PlaybackRecovery.shouldRetry("ERROR_CODE_IO_UNSPECIFIED", 503))
    }

    @Test fun doesNotLoopOnAuthenticationOrDecoderFailures() {
        assertFalse(PlaybackRecovery.shouldRetry("ERROR_CODE_IO_BAD_HTTP_STATUS", 401))
        assertFalse(PlaybackRecovery.shouldRetry("ERROR_CODE_DECODING_FAILED", null))
    }

    @Test fun givesStartingStreamsLongerThanInterruptedStreams() {
        assertEquals(30_000L, PlaybackRecovery.stallTimeoutMs(hasPlayed = false))
        assertEquals(15_000L, PlaybackRecovery.stallTimeoutMs(hasPlayed = true))
    }
}
