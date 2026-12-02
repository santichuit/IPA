package dev.personaliptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class SportsTodayTest {
    @Test fun usesLocalMidnightAndKeepsLiveMatchesThatStartedYesterday() {
        val today = SportsToday(Instant.parse("2026-12-02T00:15:00Z"), ZoneId.of("Europe/Paris"))
        assertEquals(listOf("20261201", "20261202"), today.espnDates)
        val yesterday = SportsToday.kickoff("2026-12-01T22:45Z")
        val thisMorning = SportsToday.kickoff("2026-12-01T23:15Z")
        val tomorrow = SportsToday.kickoff("2026-12-02T23:00Z")
        assertEquals(Instant.parse("2026-12-01T23:15:00Z").toEpochMilli(), thisMorning)
        assertTrue(today.includes(thisMorning, MatchPhase.UPCOMING))
        assertTrue(today.includes(yesterday, MatchPhase.LIVE))
        assertFalse(today.includes(yesterday, MatchPhase.COMPLETED))
        assertFalse(today.includes(tomorrow, MatchPhase.UPCOMING))
    }

    @Test fun lastSeenResolutionTakesPrecedenceOverPlaylistMarketing() {
        val labelOnly = Channel("1", "Sport 1 FHD", "", "", "", "")
        val overrated = labelOnly.copy(id = "2", name = "Sport 1 UHD", favorite = true)
        val unlabelled = labelOnly.copy(id = "3", name = "Sport 1")
        val match = LiveMatch("1", SportsCatalog.competitions.first(), "", "A", "B",
            null, null, "", null, emptyList())
        val station = MatchBroadcast("station", "Sport 1", "Israel")
        val game = SportsGame(match, listOf(SportsStation(station,
            listOf(labelOnly, overrated, unlabelled).map { MatchedChannel(it, station, MatchConfidence.STRONG) })))
        val observed = mapOf("2" to VideoResolution(1280, 720))
        assertEquals(listOf("1", "2", "3"), game.byQuality(game.confirmedChannels, observed).map { it.channel.id })
        assertEquals("1280×720", SportsChannelQuality.of(overrated, observed["2"]).label)
        assertEquals("4K/UHD*", SportsChannelQuality.of(overrated, null).label)
        assertEquals("sport 1", SportsNames.station("IL - Sport 1 1920x1080"))
    }
}
