package dev.personaliptv.data

import java.time.Instant
import java.time.ZoneId

internal class SportsToday(now: Instant, zone: ZoneId) {
    private val date = now.atZone(zone).toLocalDate()
    private val start = date.atStartOfDay(zone).toInstant()
    private val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    private val sourceZone = ZoneId.of("America/New_York")

    val scheduleDates: List<String> = listOf(
        (if (now.isBefore(start.plusSeconds(4 * 3_600))) start.minusSeconds(4 * 3_600) else start)
            .atZone(sourceZone).toLocalDate(),
        end.minusMillis(1).atZone(sourceZone).toLocalDate()
    ).distinct().map { it.toString() }

    fun includes(kickoff: Long?, phase: MatchPhase): Boolean {
        if (kickoff == null) return phase == MatchPhase.LIVE
        val instant = Instant.ofEpochMilli(kickoff)
        return (instant >= start && instant < end) || (phase == MatchPhase.LIVE && instant < start)
    }

}
