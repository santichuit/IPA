package dev.personaliptv.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** No-key scoreboard adapter; international listings are loaded when a match is selected. */
class SportsClient {
    private val internationalTv = InternationalTvClient()

    @Synchronized fun enrich(match: LiveMatch): Pair<LiveMatch, String> {
        val (matches, warning) = internationalTv.enrich(listOf(match))
        return matches.single() to warning
    }

    fun fetch(): SportsFeed {
        val today = SportsToday(Instant.now(), ZoneId.systemDefault())
        val dates = today.espnDates
        val pool = Executors.newFixedThreadPool(8)
        val failures = mutableListOf<String>()
        val matches = try {
            val requests = SportsCatalog.competitions.flatMap { competition ->
                dates.map { date -> competition to Callable {
                    request("https://site.api.espn.com/apis/site/v2/sports/soccer/${competition.espnSlug}/scoreboard?dates=$date")
                } }
            }
            val jobs = pool.invokeAll(requests.map { it.second }, 25, TimeUnit.SECONDS)
            requests.zip(jobs).flatMap { (request, job) ->
                val competition = request.first
                val json = runCatching { job.get() }.getOrElse {
                    failures += competition.name
                    null
                }
                if (json == null) emptyList() else parseEvents(json, competition, today)
            }
        } finally { pool.shutdownNow() }
        if (matches.isEmpty() && failures.size == SportsCatalog.competitions.size * dates.size)
            throw IOException("Could not reach the free sports fixture source")
        val warning = buildList {
            add("Select a match to load its international channels")
            if (failures.isNotEmpty()) add("${failures.distinct().size} competitions did not refresh")
        }.joinToString(" · ")
        return SportsFeed(matches.distinctBy { it.id }, warning)
    }

    private fun parseEvents(json: JSONObject, competition: SportsCompetition, today: SportsToday): List<LiveMatch> {
        val events = json.optJSONArray("events") ?: JSONArray()
        return (0 until events.length()).mapNotNull { index ->
            val event = events.optJSONObject(index) ?: return@mapNotNull null
            val status = event.optJSONObject("status") ?: return@mapNotNull null
            val type = status.optJSONObject("type") ?: return@mapNotNull null
            val stateName = type.optString("name")
            val phase = when {
                stateName in setOf("STATUS_POSTPONED", "STATUS_CANCELED", "STATUS_CANCELLED", "STATUS_ABANDONED", "STATUS_SUSPENDED") ->
                    MatchPhase.OTHER
                type.optString("state") == "pre" && stateName == "STATUS_SCHEDULED" -> MatchPhase.UPCOMING
                type.optString("state") == "in" -> MatchPhase.LIVE
                type.optString("state") == "post" -> MatchPhase.COMPLETED
                else -> MatchPhase.OTHER
            }
            val kickoff = SportsToday.kickoff(event.optString("date"))
            if (!today.includes(kickoff, phase)) return@mapNotNull null
            val id = event.optString("id").takeIf { it.matches(Regex("\\d{1,20}")) } ?: return@mapNotNull null
            val match = event.optJSONArray("competitions")?.optJSONObject(0) ?: return@mapNotNull null
            val competitors = match.optJSONArray("competitors") ?: JSONArray()
            val home = (0 until competitors.length()).mapNotNull(competitors::optJSONObject)
                .firstOrNull { it.optString("homeAway") == "home" }
            val away = (0 until competitors.length()).mapNotNull(competitors::optJSONObject)
                .firstOrNull { it.optString("homeAway") == "away" }
            if (home == null || away == null) return@mapNotNull null
            val broadcasts = parseBroadcasts(match)
            LiveMatch(
                id = id, competition = competition, sourceLeague = competition.name,
                home = home.optJSONObject("team")?.optString("displayName").orEmpty(),
                away = away.optJSONObject("team")?.optString("displayName").orEmpty(),
                homeScore = home.optString("score").takeIf { phase != MatchPhase.UPCOMING && it.isNotBlank() },
                awayScore = away.optString("score").takeIf { phase != MatchPhase.UPCOMING && it.isNotBlank() },
                status = type.optString("shortDetail"),
                minute = status.optString("displayClock").takeIf { clock ->
                    phase == MatchPhase.LIVE && stateName !in setOf("STATUS_HALFTIME", "STATUS_END_PERIOD", "STATUS_DELAYED") &&
                        clock.matches(Regex("""\d+['′]?(?:\+\d+['′]?)?"""))
                },
                broadcasts = broadcasts, broadcastsAvailable = true,
                kickoff = kickoff, phase = phase
            )
        }
    }

    private fun parseBroadcasts(match: JSONObject): List<MatchBroadcast> {
        val geo = match.optJSONArray("geoBroadcasts") ?: JSONArray()
        val fromGeo = (0 until geo.length()).mapNotNull { index ->
            val row = geo.optJSONObject(index) ?: return@mapNotNull null
            val station = row.optJSONObject("media")?.optString("shortName")?.trim().orEmpty()
            if (station.isBlank()) return@mapNotNull null
            val region = row.optString("region").ifBlank { "us" }
            val kind = row.optJSONObject("type")?.optString("shortName").orEmpty()
            MatchBroadcast("espn:${SportsNames.normalize(station)}", station, region, kind)
        }
        if (fromGeo.isNotEmpty()) return fromGeo.distinctBy { "${it.id}|${it.country}" }
        val rows = match.optJSONArray("broadcasts") ?: JSONArray()
        return (0 until rows.length()).flatMap { index ->
            val names = rows.optJSONObject(index)?.optJSONArray("names") ?: JSONArray()
            (0 until names.length()).mapNotNull { i ->
                names.optString(i).takeIf { it.isNotBlank() }?.let { name ->
                    MatchBroadcast("espn:${SportsNames.normalize(name)}", name, "us", "UNKNOWN")
                }
            }
        }.distinctBy { it.id }
    }

    private fun request(url: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; PersonalIPTV/0.12)")
        }
        return try {
            if (connection.responseCode !in 200..299) throw IOException("Sports source HTTP ${connection.responseCode}")
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > 1_500_000) throw IOException("Sports response too large")
                    output.write(buffer, 0, count)
                }
                JSONObject(output.toString("UTF-8").trimStart('\uFEFF'))
            }
        } finally { connection.disconnect() }
    }
}
