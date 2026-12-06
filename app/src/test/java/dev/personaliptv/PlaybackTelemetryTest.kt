package dev.personaliptv

import dev.personaliptv.data.Channel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        assertTrue(PlaybackTelemetry.isSafe(PlaybackHealthSnapshot(0, 2, 0, null,
            PlaybackSource.DIRECT, PlaybackTransport.WIFI, true, PlaybackLoadFailure.NONE, 0).event("end")))
    }

    @Test fun rejectsProviderData() {
        assertFalse(PlaybackTelemetry.isSafe("Playback error: https://provider.test/live?username=user&password=secret"))
        assertFalse(PlaybackTelemetry.isSafe("Playback buffering token=secret"))
        assertFalse(PlaybackTelemetry.isSafe("Channel ESPN"))
        assertFalse(PlaybackTelemetry.isSafe("Playback diagnostic: stage=stall buffer=0s provider=https://secret.example"))
    }

    @Test fun playbackContextKeepsChannelLabelsAndDropsCredentialText() {
        val channel = Channel("a".repeat(64), "  AR · Canal 13 HD  ", "Argentina", "untrusted tvg-id",
            "https://example.test/logo", "https://example.test/live?password=secret")
        val context = PlaybackLogContext.create(channel, PlaybackSlot.SECONDARY, PlaybackDelivery.PROGRESSIVE)
        assertEquals("AR · Canal 13 HD", context.channelName)
        assertEquals("Argentina", context.channelGroup)
        assertEquals(channel.id, context.channelId)
        val unsafe = PlaybackLogContext.create(
            channel.copy(id = "token=secret", name = channel.url, group = "Authorization: Bearer secret"),
            PlaybackSlot.PRIMARY, PlaybackDelivery.HLS)
        assertNull(unsafe.channelName)
        assertNull(unsafe.channelGroup)
        assertNull(unsafe.channelId)
    }

    @Test fun allowsNumericContinuityAndStreamHealth() {
        assertTrue(PlaybackTelemetry.isSafe("Playback interruption: duration_ms=17908 outcome=resumed"))
        assertTrue(PlaybackTelemetry.isSafe("Playback window: received_bytes=12000 min_buffer=0s " +
            "max_buffer=12s max_loading_gap=8s dropped_frames=0"))
        assertTrue(PlaybackTelemetry.isSafe("Playback video: width=1920 height=1080 fps_x100=5000"))
        assertTrue(PlaybackTelemetry.isSafe("Playback video decoder: name=OMX.amlogic.avc.decoder mime=video/avc"))
        assertTrue(PlaybackTelemetry.isSafe("Playback video frames: rendered_total=4200 dropped_total=160"))
        assertTrue(PlaybackTelemetry.isSafe("Video recovery completed: first_frame_ms=1800"))
        assertFalse(PlaybackTelemetry.isSafe("Playback video decoder: name=https://example.test mime=video/avc"))
        assertTrue(PlaybackTelemetry.isSafe("Playback HTTP response: status=503"))
        assertFalse(PlaybackTelemetry.isSafe("Playback HTTP response: status=503 https://example.test"))
    }
}
