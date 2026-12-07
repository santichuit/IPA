package dev.personaliptv

import android.content.Context
import dev.personaliptv.data.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.function.Consumer

/** Supplies the APL Sports screen with the app's LiveSoccerTV fixtures and channel matches. */
object AplFootballData {
    private val client = SportsClient()
    @Volatile private var matches: List<LiveMatch> = emptyList()
    @Volatile private var channels: List<Channel> = emptyList()
    @Volatile private var fetchedAt = 0L
    private val generation = AtomicLong()
    private val worker = Executors.newFixedThreadPool(3) { task -> Thread(task, "apl-football-data").apply { isDaemon = true } }
    private val enrichedMatches = ConcurrentHashMap<String, CompletableFuture<Pair<LiveMatch, String>>>()

    private fun enrich(match: LiveMatch) = enrichedMatches.computeIfAbsent(match.id) {
        CompletableFuture.supplyAsync({ client.enrich(match) }, worker)
    }

    @JvmStatic fun fixtures(channelJson: String, callback: Consumer<String>) {
        val currentChannels = AplCatalogMigration.parseFootballChannels(channelJson)
        channels = currentChannels
        val token = generation.incrementAndGet()
        Thread {
            runCatching { if (System.currentTimeMillis() - fetchedAt < 5 * 60_000L) SportsFeed(matches, "") else client.fetch() }
                .onSuccess { feed ->
                    if (generation.get() == token) {
                        matches = feed.matches; fetchedAt = System.currentTimeMillis()
                        // Warm likely first selections while the fixture list is being rendered. A tap can
                        // reuse the same in-flight request instead of waiting for a cold broadcaster lookup.
                        enrichedMatches.clear()
                        feed.matches.asSequence().take(3).forEach(::enrich)
                    }
                    val json = JSONObject().put("type", "fixtures").put("warning", feed.warning)
                        .put("updatedAt", fetchedAt).put("matches", JSONArray().also { rows -> feed.matches.forEach { rows.put(matchJson(it)) } })
                    callback.accept(json.toString())
                }
                .onFailure { callback.accept(JSONObject().put("type", "error").put("message", "Could not load today's football fixtures from LiveSoccerTV.").toString()) }
        }.start()
    }

    @JvmStatic fun broadcasters(context: Context, id: String, callback: Consumer<String>) {
        val match = matches.firstOrNull { it.id == id }
        val channelSnapshot = channels
        if (match == null) { callback.accept(JSONObject().put("type", "error").put("message", "Refresh the match list and try again.").toString()); return }
        val aliases = runCatching {
            val saved = JSONObject(context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("sports_aliases", "{}").orEmpty())
            saved.keys().asSequence().take(1000).associateWith { key ->
                val a = saved.optJSONArray(key) ?: JSONArray()
                (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }.toSet()
            }
        }.getOrDefault(emptyMap())
        Thread {
            runCatching {
                val enriched = enrich(match).get()
                val game = SportsMatcher.resolve(listOf(enriched.first), channelSnapshot, aliases).first()
                JSONObject().put("type", "broadcasters").put("id", id).put("warning", enriched.second).put("stations", JSONArray().also { rows ->
                    game.stations.forEach { station ->
                        val matched = station.channels.sortedWith(compareBy<MatchedChannel> { it.confidence == MatchConfidence.POSSIBLE }
                            .thenByDescending { SportsChannelQuality.of(it.channel, null).height }
                            .thenBy { !it.channel.favorite }.thenBy { it.channel.name })
                        rows.put(JSONObject().put("station", station.broadcast.station).put("country", station.broadcast.country)
                            .put("kind", station.broadcast.kind).put("channels", JSONArray().also { list -> matched.forEach { item ->
                                list.put(JSONObject().put("id", item.channel.id).put("name", item.channel.name).put("url", item.channel.url)
                                    .put("group", item.channel.group).put("logo", item.channel.logo)
                                    .put("confidence", item.confidence.name).put("favorite", item.channel.favorite)
                                    .put("quality", SportsChannelQuality.of(item.channel, null).label))
                            } }))
                    }
                })
            }.onSuccess { callback.accept(it.toString()) }
                .onFailure { callback.accept(JSONObject().put("type", "error").put("id", id).put("message", "Could not load this match's international TV listings.").toString()) }
        }.start()
    }

    private fun matchJson(match: LiveMatch) = JSONObject().put("id", match.id).put("competition", match.competition.name)
        .put("home", match.home).put("away", match.away).put("homeScore", match.homeScore).put("awayScore", match.awayScore)
        .put("status", match.status).put("minute", match.minute).put("phase", match.phase.name).put("kickoff", match.kickoff)
}
