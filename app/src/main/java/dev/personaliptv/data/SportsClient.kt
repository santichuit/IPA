package dev.personaliptv.data

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Reads the fixture and its international listings from the same source. */
class SportsClient {
    private val source = InternationalTvClient()
    fun fetch(): SportsFeed = source.fetchToday()
    fun enrich(match: LiveMatch): Pair<LiveMatch, String> = source.enrich(match)

    fun loadListings(matches: List<LiveMatch>): Map<String, List<MatchBroadcast>> {
        val pool = Executors.newFixedThreadPool(4)
        return try {
            pool.invokeAll(matches.map { match -> Callable { enrich(match).first } }, 24, TimeUnit.SECONDS)
                .mapNotNull { runCatching { it.get() }.getOrNull()?.takeIf(LiveMatch::broadcastsAvailable) }
                .associate { it.id to it.broadcasts }
        } finally {
            pool.shutdownNow()
        }
    }
}
