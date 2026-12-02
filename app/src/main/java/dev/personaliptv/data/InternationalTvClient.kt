package dev.personaliptv.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Reads public schedule rows and country-level TV listings from LiveSoccerTV. */
internal class InternationalTvClient {
    internal data class CollapsedLeague(val competition: SportsCompetition, val id: String, val date: String)
    internal data class Day(val fixtures: List<LiveMatch>, val collapsed: List<CollapsedLeague>)
    private data class CachedPage(val fetchedAt: Long, val broadcasts: List<MatchBroadcast>)
    private val pages = ConcurrentHashMap<String, CachedPage>()
    private val http = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    private val matchPath = Regex("""/match/[a-z0-9-]+/[a-z0-9]+""")
    private val headers = Regex("""<a\b[^>]*\bclass=["'][^"']*\br_complink\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val collapse = Regex("""showMatches\(['"](\d+)['"]\s*,\s*['"](\d{4}-\d{2}-\d{2})['"][^>]*>\s*<span[^>]*>[^<]*</span>\s*<div[^>]*>\s*$""")
    private val rows = Regex("""(<tr\b[^>]*\bdata-timer=["'][^"']*["'][^>]*>).*?</tr>""", RegexOption.DOT_MATCHES_ALL)
    private val matchAnchor = Regex("""(<a\b[^>]*\bid=["']g\d+["'][^>]*>)(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
    private val kickoffTag = Regex("""<span\b[^>]*\bid=["']ko\d+["'][^>]*>""")
    private val scoreTag = Regex("""<score\b[^>]*>\s*(\d+)\s*[-–:]\s*(\d+)\s*</score>""")
    private val minuteFormat = Regex("""\d+['′]?(?:\s*\+\s*\d+['′]?)?""")
    private val competitionByPath = SportsCatalog.competitions.associateBy { it.listingPath }

    fun fetchToday(): SportsFeed {
        val today = SportsToday(Instant.now(), ZoneId.systemDefault())
        val pool = Executors.newFixedThreadPool(4)
        try {
            val dayResults = pool.invokeAll(today.scheduleDates.map { day -> Callable {
                parseDay(request("https://www.livesoccertv.com/schedules/$day/"), day)
            } }, 12, TimeUnit.SECONDS).mapNotNull { runCatching { it.get() }.getOrNull() }
            if (dayResults.isEmpty()) throw IOException("Could not load the LiveSoccerTV schedule")
            val collapsed = dayResults.flatMap { it.collapsed }.distinct()
            val expanded = pool.invokeAll(collapsed.map { league -> Callable {
                val url = "https://www.livesoccertv.com/xschedule.php?pagetype=scompetition" +
                    "&pageid=${league.id}&date=${league.date}&tab=Live&base=1"
                parseFixtures(request(url), league.competition)
            } }, 12, TimeUnit.SECONDS).mapNotNull { runCatching { it.get() }.getOrNull() }
            val matches = (dayResults.flatMap { it.fixtures } + expanded.flatten())
                .distinctBy { it.id }.filter { today.includes(it.kickoff, it.phase) }
            val incomplete = dayResults.size < today.scheduleDates.size || expanded.size < collapsed.size
            return SportsFeed(matches, if (incomplete) "Some LiveSoccerTV fixtures did not refresh" else "")
        } finally { pool.shutdownNow() }
    }

    internal fun parseDay(html: String, day: String): Day {
        val groups = headers.findAll(html).toList()
        if (groups.isEmpty() && !html.contains("class=\"schedules")) {
            throw IOException("LiveSoccerTV did not return a fixture schedule")
        }
        val fixtures = mutableListOf<LiveMatch>()
        val collapsed = mutableListOf<CollapsedLeague>()
        groups.forEachIndexed { index, heading ->
            val route = attribute(heading.value, "href")?.let { it.trimEnd('/') + "/" }
            val competition = competitionByPath[route] ?: return@forEachIndexed
            val body = html.substring(heading.range.last + 1, groups.getOrNull(index + 1)?.range?.first ?: html.length)
            val inline = parseFixtures(body, competition)
            fixtures += inline
            if (inline.isEmpty()) {
                val previous = html.substring((heading.range.first - 350).coerceAtLeast(0), heading.range.first)
                val loader = collapse.find(previous)
                val date = loader?.groupValues?.get(2)
                if (loader != null && date == day) {
                    collapsed += CollapsedLeague(competition, loader.groupValues[1], date)
                }
            }
        }
        return Day(fixtures.distinctBy { it.id }, collapsed.distinct())
    }

    internal fun parseFixtures(html: String, competition: SportsCompetition): List<LiveMatch> =
        rows.findAll(html).mapNotNull { row ->
            val anchor = matchAnchor.find(row.value) ?: return@mapNotNull null
            val tag = anchor.groupValues[1]
            val path = attribute(tag, "href")?.substringBefore('#')?.takeIf(matchPath::matches)
                ?: return@mapNotNull null
            val id = attribute(row.groupValues[1], "id")?.takeIf { it.matches(Regex("""\d{1,20}""")) }
                ?: return@mapNotNull null
            val teams = plainText(attribute(tag, "title").orEmpty()).split(Regex("""\s+vs\.?\s+""", RegexOption.IGNORE_CASE), limit = 2)
            if (teams.size != 2 || teams.any(String::isBlank)) return@mapNotNull null
            val kickoff = kickoffTag.find(row.value)?.value?.let { attribute(it, "dv") }?.toLongOrNull()
                ?: return@mapNotNull null
            val timer = plainText(attribute(row.groupValues[1], "data-timer").orEmpty())
            val clock = plainText(Regex("""<span\b[^>]*\bid=["']t$id["'][^>]*>(.*?)</span>""", RegexOption.DOT_MATCHES_ALL)
                .find(row.value)?.groupValues?.get(1).orEmpty()).ifBlank { timer }
            val label = clock.uppercase()
            val live = attribute(row.groupValues[1], "class").orEmpty().split(Regex("""\s+""")).contains("livematch")
            val phase = when {
                label in setOf("FT", "AET", "PEN", "FINAL", "ENDED", "FULL TIME") -> MatchPhase.COMPLETED
                label in setOf("PPD", "POSTPONED", "CANCELLED", "CANCELED", "ABD", "ABANDONED", "SUSP", "SUSPENDED") -> MatchPhase.OTHER
                live || label in setOf("HT", "HALF TIME", "ET") -> MatchPhase.LIVE
                else -> MatchPhase.UPCOMING
            }
            val score = scoreTag.find(anchor.groupValues[2])
            LiveMatch(id, competition, competition.name, teams[0], teams[1],
                score?.groupValues?.get(1), score?.groupValues?.get(2),
                clock, clock.takeIf { phase == MatchPhase.LIVE && minuteFormat.matches(it) },
                emptyList(), kickoff = kickoff, phase = phase, listingPath = path)
        }.distinctBy { it.id }.toList()

    fun enrich(match: LiveMatch): Pair<LiveMatch, String> {
        val path = match.listingPath?.takeIf(matchPath::matches)
            ?: return match to "International TV page unavailable"
        val now = System.currentTimeMillis()
        val broadcasts = runCatching {
            pages[path]?.takeIf { now - it.fetchedAt in 0 until 30 * 60_000L }?.broadcasts ?: run {
                val body = request("https://www.livesoccertv.com$path")
                if (!body.contains("dynamic-international-tv") && !body.contains("matchdetails")) {
                    throw IOException("LiveSoccerTV did not return a match page")
                }
                parseInternationalTv(body).also { pages[path] = CachedPage(now, it) }
            }
        }.getOrElse { return match to "Could not load the international TV listings for this match" }
        return match.copy(broadcasts = broadcasts, broadcastsAvailable = true) to
            if (broadcasts.isEmpty()) "No international broadcasters are published for this match" else ""
    }

    internal fun parseInternationalTv(html: String): List<MatchBroadcast> {
        val section = html.substringAfter("id='dynamic-international-tv'", "")
            .ifEmpty { html.substringAfter("id=\"dynamic-international-tv\"", "") }
        val table = Regex("<table\\b[^>]*\\bichannels\\b[^>]*>(.*?)</table>", RegexOption.DOT_MATCHES_ALL)
            .find(section)?.groupValues?.get(1) ?: return emptyList()
        val rows = Regex("<tr\\b[^>]*>(.*?)</tr>", RegexOption.DOT_MATCHES_ALL)
        val countryTag = Regex("<span\\b[^>]*\\bclass=[\"']flag[^\"']*[\"'][^>]*>(.*?)</span>", RegexOption.DOT_MATCHES_ALL)
        val stationTag = Regex("<a\\b[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
        return rows.findAll(table).flatMap { row ->
            val country = countryTag.find(row.value)?.groupValues?.get(1)?.let(::plainText).orEmpty()
            if (country.isBlank()) return@flatMap emptySequence()
            stationTag.findAll(row.value).mapNotNull { tag ->
                val name = plainText(tag.groupValues[1])
                if (name.isBlank()) null else MatchBroadcast(
                    "lstv:${SportsNames.normalize(name)}", name, country,
                    if (isStreaming(name)) "STREAMING" else "TV"
                )
            }
        }.distinctBy { "${it.id}|${it.country}" }.toList()
    }

    private fun isStreaming(name: String): Boolean {
        val key = SportsNames.normalize(name)
        return name.contains('+') || listOf(" app", " connect", " streaming", " online", " play", " now").any {
            key.endsWith(it) || key.contains("$it ")
        } || key in setOf("fubotv", "peacock", "paramount plus", "disney plus")
    }

    private fun attribute(tag: String, name: String): String? {
        val match = Regex("\\b$name=(?:\"([^\"]*)\"|'([^']*)')").find(tag) ?: return null
        return match.groupValues[1].ifEmpty { match.groupValues[2] }
    }

    private fun plainText(value: String): String = value.replace(Regex("<[^>]*>"), "")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&apos;", "'").replace("&nbsp;", " ")
        .replace(Regex("&#(x[0-9a-fA-F]+|\\d+);")) { match ->
            val raw = match.groupValues[1]
            val code = if (raw.startsWith('x')) raw.drop(1).toIntOrNull(16) else raw.toIntOrNull()
            code?.let { runCatching { String(Character.toChars(it)) }.getOrNull() } ?: match.value
        }.trim()

    private fun request(url: String): String {
        val request = Request.Builder().url(url)
            .header("Accept", "text/html")
            .header("User-Agent", "Mozilla/5.0 (Android 13; Mobile) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("LiveSoccerTV HTTP ${response.code}")
            val input = response.body?.byteStream() ?: throw IOException("LiveSoccerTV response was empty")
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > 1_500_000) throw IOException("LiveSoccerTV page was too large")
                output.write(buffer, 0, count)
            }
            output.toString("UTF-8")
        }
    }
}
