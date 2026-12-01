package dev.personaliptv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackTelemetryTest {
    @Test fun allowsPlaybackEvents() {
        assertTrue(PlaybackTelemetry.isSafe("App started"))
        assertTrue(PlaybackTelemetry.isSafe("Playback resumed after 13s"))
        assertTrue(PlaybackTelemetry.isSafe("Playback error: ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT"))
        assertTrue(PlaybackTelemetry.isSafe("Buffer preset: STABLE"))
        assertTrue(PlaybackTelemetry.isSafe(PlaybackHealthSnapshot(0, 17, 0, 8500,
            PlaybackSource.DIRECT, PlaybackTransport.WIFI, true, PlaybackLoadFailure.TIMEOUT, 2).event("stall")))
    }

    @Test fun rejectsProviderData() {
        assertFalse(PlaybackTelemetry.isSafe("Playback error: https://provider.test/live?username=user&password=secret"))
        assertFalse(PlaybackTelemetry.isSafe("Playback buffering token=secret"))
        assertFalse(PlaybackTelemetry.isSafe("Channel ESPN"))
        assertFalse(PlaybackTelemetry.isSafe("Playback diagnostic: stage=stall buffer=0s provider=https://secret.example"))
    }
}
