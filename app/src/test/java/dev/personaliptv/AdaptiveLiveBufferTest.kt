package dev.personaliptv

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.upstream.Allocator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class AdaptiveLiveBufferTest {
    private var timeMs = 0L
    private val buffer = AdaptiveLiveBuffer(object : LoadControl {
        override fun getAllocator(playerId: PlayerId): Allocator = error("Allocator is not used by this test")
        override fun onPrepared(playerId: PlayerId) = Unit
        override fun shouldStartPlayback(parameters: LoadControl.Parameters) =
            parameters.bufferedDurationUs >= 5_000_000L
    }) { timeMs }

    @Test fun buildsReserveAndOnlyIncreasesItAfterSustainedDepletion() {
        assertFalse(ready(5))
        assertTrue(ready(8))
        assertTrue(ready(10, rebuffering = true))
        assertEquals(8, buffer.targetSeconds)

        assertFalse(ready(0, rebuffering = true))
        timeMs += 2_500
        assertFalse(ready(8, rebuffering = true))
        assertEquals(16, buffer.targetSeconds)
        assertTrue(ready(16, rebuffering = true))
    }

    @Test fun preservesLearnedGapAcrossReconnectAndBoundsTheExtraWait() {
        assertTrue(ready(8))
        buffer.noteDepletion(byteGapSeconds = 18)
        buffer.onPrepared(PlayerId.UNSET)
        assertEquals(22, buffer.targetSeconds)
        assertFalse(ready(10))

        timeMs += ADAPTIVE_FILL_LIMIT_MS
        assertFalse(ready(0))
        assertTrue(ready(10))
    }

    private fun ready(seconds: Int, rebuffering: Boolean = false): Boolean =
        buffer.shouldStartPlayback(LoadControl.Parameters(
            PlayerId.UNSET, Timeline.EMPTY, MediaPeriodId("stream"),
            0L, seconds * 1_000_000L, 1f, true, rebuffering, C.TIME_UNSET, C.TIME_UNSET
        ))
}
