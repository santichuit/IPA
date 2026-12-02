package dev.personaliptv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoOutputProgressTest {
    @Test fun reportsAudioClockProgressWithNoOutputOnlyOncePerGap() {
        val progress = VideoOutputProgress()
        for (second in 0L..6L) assertNull(progress.sample(second * 1_000, second * 1_000, 30))
        assertEquals(VideoOutputGap(7_000, 7_000, 30), progress.sample(7_000, 7_000, 30))
        assertNull(progress.sample(8_000, 8_000, 30))
        assertNull(progress.sample(9_000, 9_000, 60))
        assertNull(progress.sample(10_000, 10_000, 60))
    }

    @Test fun ignoresStoppedClockAndRestartsTimingAfterBufferingOrSeek() {
        val progress = VideoOutputProgress()
        for (second in 0L..10L) assertNull(progress.sample(second * 1_000, 0, 0))
        assertNull(progress.sample(11_000, 120_000, 0))
        for (second in 12L..16L) assertNull(progress.sample(second * 1_000, (second + 109) * 1_000, 0))
        progress.reset()
        assertNull(progress.sample(17_000, 126_000, 0))
    }

    @Test fun limitsAutomaticPlayerRebuilds() {
        val budget = VideoRecoveryBudget()
        assertTrue(budget.take(10_000))
        assertFalse(budget.take(20_000))
        assertTrue(budget.take(70_000))
        assertFalse(budget.take(140_000))
    }
}
