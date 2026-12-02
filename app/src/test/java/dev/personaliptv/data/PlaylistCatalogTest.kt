package dev.personaliptv.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class PlaylistCatalogTest {
    private val day = TimeUnit.DAYS.toMillis(1)
    private val now = 5 * day

    @Test fun missingOrOverdueHistoryCanRefreshImmediately() {
        assertEquals(0L, PlaylistCatalog.remainingDelayMs(0, 0, now))
        assertEquals(0L, PlaylistCatalog.remainingDelayMs(now - day, 0, now))
    }

    @Test fun schedulesFromLastSuccessOrAttemptAndToleratesClockChanges() {
        assertEquals(day / 2, PlaylistCatalog.remainingDelayMs(now - day / 2, 0, now))
        assertEquals(day - 1_000, PlaylistCatalog.remainingDelayMs(now - day, now - 1_000, now))
        assertEquals(0L, PlaylistCatalog.remainingDelayMs(now + day, 0, now))
    }

    @Test fun catalogHashRetainsExistingFavoriteIdentityFormat() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            M3uParser.sha256("abc"))
    }
}
