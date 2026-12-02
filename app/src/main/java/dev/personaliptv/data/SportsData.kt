package dev.personaliptv.data

import java.text.Normalizer
import java.util.Locale

data class SportsCompetition(val id: String, val name: String, val aliases: List<String>, val listingPath: String)

/** An editorial coverage set. Source IDs are resolved through names, not hard-coded. */
object SportsCatalog {
    val competitions = listOf(
        SportsCompetition("eng", "Premier League", listOf("English Premier League", "England Premier League"), "/competitions/england/premier-league/"),
        SportsCompetition("esp", "La Liga", listOf("Spanish La Liga", "Spain La Liga", "Primera Division Spain"), "/competitions/spain/primera-division/"),
        SportsCompetition("ita", "Serie A", listOf("Italian Serie A", "Italy Serie A"), "/competitions/italy/serie-a/"),
        SportsCompetition("coppa", "Coppa Italia", listOf("Italian Cup", "Coppa Italia Frecciarossa"), "/competitions/italy/coppa-italia/"),
        SportsCompetition("ger", "Bundesliga", listOf("German Bundesliga", "Germany Bundesliga"), "/competitions/germany/bundesliga/"),
        SportsCompetition("dfb", "DFB Pokal", listOf("German Cup", "DFB-Pokal"), "/competitions/germany/german-cup/"),
        SportsCompetition("fra", "Ligue 1", listOf("French Ligue 1", "France Ligue 1"), "/competitions/france/ligue-1/"),
        SportsCompetition("por", "Primeira Liga", listOf("Portuguese Primeira Liga", "Portugal Primeira Liga", "Liga Portugal"), "/competitions/portugal/liga-sagres/"),
        SportsCompetition("ned", "Eredivisie", listOf("Dutch Eredivisie", "Netherlands Eredivisie"), "/competitions/netherlands/eredivisie/"),
        SportsCompetition("bel", "Pro League", listOf("Belgian Pro League", "Belgium Pro League", "Jupiler Pro League"), "/competitions/belgium/pro-league/"),
        SportsCompetition("bra", "Brasileirão Série A", listOf("Brazilian Serie A", "Brazil Serie A", "Campeonato Brasileiro Serie A", "Brasileirao Serie A"), "/competitions/brazil/serie-a-brasileirao/"),
        SportsCompetition("mls", "Major League Soccer", listOf("American Major League Soccer", "USA Major League Soccer", "MLS"), "/competitions/united-states/major-league-soccer/"),
        SportsCompetition("arg", "Liga Profesional Argentina", listOf("Argentinian Primera Division", "Argentine Primera Division", "Argentina Primera Division", "Argentina Liga Profesional", "Argentine Primera"), "/competitions/argentina/primera-division/"),
        SportsCompetition("isr", "Israeli Premier League", listOf("Israel Premier League", "Ligat HaAl", "Ligat Ha'al", "Israeli Ligat HaAl"), "/competitions/israel/premier-league/"),
        SportsCompetition("ucl", "Champions League", listOf("UEFA Champions League"), "/competitions/international/uefa-champions-league/"),
        SportsCompetition("uel", "Europa League", listOf("UEFA Europa League"), "/competitions/international/uefa-europa-league/"),
        SportsCompetition("uecl", "Conference League", listOf("UEFA Europa Conference League", "UEFA Conference League"), "/competitions/international/uefa-europa-conference-league/"),
        SportsCompetition("usc", "UEFA Super Cup", listOf("European Super Cup"), "/competitions/international/uefa-super-cup/")
    )

    fun find(sourceName: String): SportsCompetition? {
        val key = SportsNames.normalize(sourceName)
        return competitions.firstOrNull { competition ->
            (listOf(competition.name) + competition.aliases).any { SportsNames.normalize(it) == key }
        }
    }
}

data class LiveMatch(
    val id: String,
    val competition: SportsCompetition,
    val sourceLeague: String,
    val home: String,
    val away: String,
    val homeScore: String?,
    val awayScore: String?,
    val status: String,
    val minute: String?,
    val broadcasts: List<MatchBroadcast>,
    val broadcastsAvailable: Boolean = false,
    val kickoff: Long? = null,
    val broadcastSource: String = "LiveSoccerTV",
    val phase: MatchPhase = MatchPhase.LIVE,
    val listingPath: String? = null
)

enum class MatchPhase { LIVE, UPCOMING, COMPLETED, OTHER }

data class SportsFeed(val matches: List<LiveMatch>, val warning: String)

data class MatchBroadcast(val id: String, val station: String, val country: String, val kind: String = "TV")

data class MatchedChannel(val channel: Channel, val broadcast: MatchBroadcast, val confidence: MatchConfidence)

enum class MatchConfidence { MAPPED, STRONG, POSSIBLE }

data class SportsStation(val broadcast: MatchBroadcast, val channels: List<MatchedChannel>)

data class SportsGame(val match: LiveMatch, val stations: List<SportsStation>) {
    val confirmedChannels: List<MatchedChannel> = stations.flatMap { it.channels }
        .filter { it.confidence != MatchConfidence.POSSIBLE }.distinctBy { it.channel.id }
        .sortedWith(compareBy<MatchedChannel> { !it.channel.favorite }.thenBy { it.channel.name })
    val possibleChannels: List<MatchedChannel> = stations.flatMap { it.channels }
        .filter { possible ->
            possible.confidence == MatchConfidence.POSSIBLE &&
                confirmedChannels.none { it.channel.id == possible.channel.id }
        }.distinctBy { it.channel.id }.sortedBy { it.channel.name }
    val playableCount: Int get() = confirmedChannels.size

    internal fun byQuality(list: List<MatchedChannel>, observed: Map<String, VideoResolution>): List<MatchedChannel> =
        list.map { it to SportsChannelQuality.of(it.channel, observed[it.channel.id]).height }
            .sortedByDescending { it.second }.map { it.first }
}

object SportsNames {
    fun normalize(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim().replace(Regex("\\s+"), " ")

    private val quality = setOf("hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "h265", "h264", "backup")
    private val playlistPrefixes = setOf("lat", "uk", "us", "usa", "il", "is", "isr", "ar", "arg", "br", "bra", "es", "fr", "de", "pt")
    private val countryAliases = buildMap {
        Locale.getISOCountries().forEach { code ->
            val name = normalize(Locale("", code).getDisplayCountry(Locale.ENGLISH))
            if (name.isNotBlank()) { put(name, name); put(code.lowercase(Locale.ROOT), name) }
        }
        putAll(mapOf(
        "argentina" to "argentina", "arg" to "argentina", "ar" to "argentina",
        "israel" to "israel", "isr" to "israel", "il" to "israel",
        "brazil" to "brazil", "brasil" to "brazil", "bra" to "brazil", "br" to "brazil",
        "united kingdom" to "united kingdom", "uk" to "united kingdom", "gb" to "united kingdom",
        "united states" to "united states", "usa" to "united states", "us" to "united states",
        "spain" to "spain", "espana" to "spain", "es" to "spain",
        "france" to "france", "fr" to "france", "germany" to "germany", "de" to "germany",
        "portugal" to "portugal", "pt" to "portugal", "italy" to "italy",
        "netherlands" to "netherlands", "holland" to "netherlands", "belgium" to "belgium"
        ))
    }

    fun country(value: String): String? {
        val normalized = normalize(value)
        countryAliases[normalized]?.let { return it }
        val words = normalized.split(' ').filter(String::isNotBlank)
        for (size in minOf(3, words.size) downTo 1) {
            for (start in 0..words.size - size) {
                val phrase = words.subList(start, start + size).joinToString(" ")
                if (phrase.length > 3) countryAliases[phrase]?.let { return it }
            }
        }
        return null
    }

    fun station(value: String): String {
        val words = normalize(SportsChannelQuality.withoutHints(value)).replace(Regex("(?<=\\p{L})(?=\\d)"), " ")
            .split(' ').filter { it.isNotBlank() }.toMutableList()
        if (words.size > 1 && (words.first() in playlistPrefixes ||
                    countryAliases[words.first()] != null)) words.removeAt(0)
        words.removeAll { it in quality }
        return words.joinToString(" ")
    }
}

object SportsMatcher {
    private data class PreparedChannel(val channel: Channel, val station: String, val country: String?,
                                       val numbers: List<String>, val plusBrand: Boolean)
    private data class PreparedPlaylist(val channels: List<Channel>, val byId: Map<String, Channel>,
                                        val byFirst: Map<Char?, List<PreparedChannel>>)
    @Volatile private var lastPlaylist: PreparedPlaylist? = null

    private fun prepare(channel: Channel): PreparedChannel {
        val station = SportsNames.station(channel.name)
        val groupCountry = SportsNames.country(channel.group)
        val prefixCountry = Regex("^\\s*([A-Za-z]{2,3})\\s*[-|:]").find(channel.name)
            ?.groupValues?.get(1)?.let { prefix ->
                if (prefix.equals("IS", true) && groupCountry == "israel") "israel"
                else if (prefix.equals("AR", true) && channel.group.contains("|AR|", true)) null
                else SportsNames.country(prefix)
            }
        return PreparedChannel(channel, station,
            groupCountry ?: SportsNames.country(channel.name) ?: prefixCountry, numberTokens(station),
            Regex("(?i)\\bsports?\\s*\\+").containsMatchIn(channel.name))
    }

    fun broadcastKey(broadcast: MatchBroadcast): String =
        "${broadcast.id.ifBlank { SportsNames.normalize(broadcast.station) }}|${SportsNames.normalize(broadcast.country)}"

    fun resolve(matches: List<LiveMatch>, channels: List<Channel>, aliases: Map<String, Set<String>> = emptyMap()): List<SportsGame> {
        val playlist = lastPlaylist?.takeIf { it.channels === channels }
            ?: PreparedPlaylist(channels, channels.associateBy { it.id },
                channels.map(::prepare).groupBy { it.station.firstOrNull() }).also { lastPlaylist = it }
        val matchedStations = HashMap<String, List<MatchedChannel>>()
        return matches.map { match ->
            SportsGame(match, match.broadcasts.map { broadcast ->
                val manual = aliases[broadcastKey(broadcast)].orEmpty().mapNotNull { id -> playlist.byId[id] }
                    .map { MatchedChannel(it, broadcast, MatchConfidence.MAPPED) }
                val automatic = matchedStations.getOrPut(broadcastKey(broadcast)) {
                    val first = SportsNames.station(broadcast.station).firstOrNull()
                    val candidates = playlist.byFirst[first].orEmpty() +
                        if (SportsNames.country(broadcast.country) == "israel" &&
                            SportsNames.station(broadcast.station).startsWith("sport ")) playlist.byFirst['y'].orEmpty()
                        else emptyList()
                    this.matchPrepared(broadcast, candidates)
                }.map { it.copy(broadcast = broadcast) }
                SportsStation(broadcast, (manual + automatic)
                    .distinctBy { it.channel.id }.sortedWith(compareBy<MatchedChannel> {
                    it.confidence == MatchConfidence.POSSIBLE
                }.thenBy { !it.channel.favorite }.thenBy { it.channel.name }))
            }.sortedWith(compareBy<SportsStation> { it.channels.none { channel -> channel.confidence != MatchConfidence.POSSIBLE } }
                .thenBy { it.broadcast.country }.thenBy { it.broadcast.station }))
        }.sortedWith(compareBy<SportsGame> { it.match.phase.ordinal }
            .thenBy { it.match.kickoff ?: Long.MAX_VALUE }.thenBy { it.match.competition.name }.thenBy { it.match.home })
    }

    fun match(broadcast: MatchBroadcast, channels: List<Channel>): List<MatchedChannel> =
        matchPrepared(broadcast, channels.map(::prepare))

    private fun matchPrepared(broadcast: MatchBroadcast, channels: List<PreparedChannel>): List<MatchedChannel> {
        if (broadcast.kind != "TV") return emptyList()
        val station = SportsNames.station(broadcast.station)
        if (station.isBlank()) return emptyList()
        val market = SportsNames.country(broadcast.country)
        val stationNumbers = numberTokens(station)
        return channels.mapNotNull { prepared ->
            val name = prepared.station
            val channelCountry = prepared.country
            if (market != null && channelCountry != null && channelCountry != market) return@mapNotNull null
            if (prepared.plusBrand && !Regex("(?i)\\bsports?\\s*\\+").containsMatchIn(broadcast.station)) return@mapNotNull null
            val exact = name == station
            val countrySuffix = market != null && (name == "$station $market" || station == "$name $market")
            val providerPrefix = market == "israel" && name == "yes $station"
            val unnumberedNetwork = market != null && stationNumbers.isEmpty() &&
                station.endsWith(" $market") && name.startsWith("${station.removeSuffix(" $market")} ") &&
                prepared.numbers.isNotEmpty() && channelCountry == null
            val possible = !exact && !countrySuffix && station.length >= 7 && name.length >= 7 &&
                (market == null || channelCountry == market) &&
                prepared.numbers == stationNumbers && (
                    name.startsWith("$station ") || station.startsWith("$name ") ||
                    (name.split(' ').size == station.split(' ').size && name.first() == station.first() &&
                        kotlin.math.abs(name.length - station.length) <= 2 &&
                        editDistanceAtMostTwo(name, station)))
            when {
                exact || countrySuffix -> MatchedChannel(prepared.channel, broadcast,
                    if (market != null && channelCountry == null) MatchConfidence.POSSIBLE else MatchConfidence.STRONG)
                providerPrefix || unnumberedNetwork || possible -> MatchedChannel(prepared.channel, broadcast, MatchConfidence.POSSIBLE)
                else -> null
            }
        }
    }

    private fun numberTokens(value: String) = Regex("\\b\\d+\\b").findAll(value).map { it.value }.toList()

    private fun editDistanceAtMostTwo(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 2) return false
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            var rowMin = current[0]
            for (j in b.indices) {
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1,
                    previous[j] + if (a[i] == b[j]) 0 else 1)
                rowMin = minOf(rowMin, current[j + 1])
            }
            if (rowMin > 2) return false
            previous = current
        }
        return previous[b.length] <= 2
    }
}
