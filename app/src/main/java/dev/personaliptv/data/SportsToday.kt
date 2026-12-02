package dev.personaliptv.data

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal class SportsToday(now: Instant, zone: ZoneId) {
    private val date = now.atZone(zone).toLocalDate()
    private val start = date.atStartOfDay(zone).toInstant()
    private val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    private val espnZone = ZoneId.of("America/New_York")

    val espnDates: List<String> = listOf(
        (if (now.isBefore(start.plusSeconds(4 * 3_600))) start.minusSeconds(4 * 3_600) else start)
            .atZone(espnZone).toLocalDate(),
        date,
        end.minusMillis(1).atZone(espnZone).toLocalDate()
    ).distinct().map { it.format(DateTimeFormatter.BASIC_ISO_DATE) }

    fun includes(kickoff: Long?, phase: MatchPhase): Boolean {
        if (kickoff == null) return phase == MatchPhase.LIVE
        val instant = Instant.ofEpochMilli(kickoff)
        return (instant >= start && instant < end) || (phase == MatchPhase.LIVE && instant < start)
    }

    companion object {
        fun kickoff(value: String): Long? =
            runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
    }
}
