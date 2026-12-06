package dev.personaliptv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import dev.personaliptv.data.Channel
import dev.personaliptv.data.MatchConfidence
import dev.personaliptv.data.MatchPhase
import dev.personaliptv.data.MatchBroadcast
import dev.personaliptv.data.MatchedChannel
import dev.personaliptv.data.SportsGame
import dev.personaliptv.data.SportsCatalog
import dev.personaliptv.data.SportsMatcher
import dev.personaliptv.data.SportsNames
import dev.personaliptv.data.SportsStation
import dev.personaliptv.data.SportsChannelQuality
import dev.personaliptv.data.VideoResolution
import java.util.Date

private val sportsMuted = Color(0xFFB4C8DC)
private val sportsAccent = Color(0xFF65D6D1)
internal val LocalVideoResolutionObserver = staticCompositionLocalOf<(String, VideoResolution) -> Unit> { { _, _ -> } }

@Composable
private fun SportsTile(modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit, content: @Composable () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.onFocusChanged { focused = it.isFocused }
        .border(if (focused) 3.dp else 1.dp, if (focused) Color.White else if (selected) sportsAccent else Color(0xFF375576), shape)
        .clip(shape).background(if (focused) Color(0xFF326184) else if (selected) Color(0xFF1C4967) else Color(0xFF142941))
        .clickable(onClick = onClick)) { content() }
}

@Composable
private fun GameRow(game: SportsGame, selected: Boolean, onClick: () -> Unit) {
    val match = game.match
    val context = LocalContext.current
    val timeLabel = when (match.phase) {
        MatchPhase.LIVE -> match.minute?.let { "LIVE ${it.trimEnd('\'', '′')}′" }
            ?: "LIVE · ${match.status.ifBlank { "In progress" }}"
        MatchPhase.UPCOMING -> match.kickoff?.let { android.text.format.DateFormat.getTimeFormat(context).format(Date(it)) }
            ?: "Scheduled"
        MatchPhase.COMPLETED -> match.status.ifBlank { "Final" }
        MatchPhase.OTHER -> match.status.ifBlank { "Pending" }
    }
    SportsTile(modifier = Modifier.fillMaxWidth().height(82.dp), selected = selected, onClick = onClick) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(game.match.competition.name, color = sportsAccent, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(timeLabel,
                    color = Color(0xFFFFD875), fontSize = 12.sp)
            }
            val score = if (match.homeScore != null && match.awayScore != null)
                "${match.homeScore} : ${match.awayScore}" else "vs"
            Text("${match.home}  $score  ${match.away}",
                color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val channelSummary = if (!match.broadcastsAvailable)
                "Open for channel listings"
            else "${game.playableCount} in your list · ${match.broadcasts.size} web broadcasts"
            Text(channelSummary,
                color = sportsMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun StationRows(station: SportsStation, onFindChannel: (MatchBroadcast) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val strong = station.channels.count { it.confidence != MatchConfidence.POSSIBLE }
        val label = when {
            strong > 0 -> "IN YOUR LIST"
            station.channels.isNotEmpty() -> "POSSIBLE MATCH"
            else -> "NOT IN YOUR LIST"
        }
        Text("${station.broadcast.station}  ·  ${station.broadcast.country.ifBlank { "Country unknown" }}  ·  ${station.broadcast.kind}  ·  $label",
            color = if (strong > 0) sportsAccent else sportsMuted, fontSize = 13.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        SportsTile(modifier = Modifier.fillMaxWidth().height(40.dp), onClick = { onFindChannel(station.broadcast) }) {
            Box(Modifier.fillMaxSize().padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                Text("+ Match another playlist channel", color = sportsMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ChannelRow(matched: MatchedChannel, observed: VideoResolution?,
                       onChannel: (Channel) -> Unit, onUnmap: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        SportsTile(modifier = Modifier.weight(1f).height(52.dp), onClick = { onChannel(matched.channel) }) {
            Row(Modifier.fillMaxSize().padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("▶", color = sportsAccent, fontSize = 17.sp)
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(matched.channel.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(SportsChannelQuality.of(matched.channel, observed).label, color = sportsMuted, fontSize = 11.sp)
                }
                Text(when (matched.confidence) {
                    MatchConfidence.MAPPED -> "YOURS"
                    MatchConfidence.STRONG -> "MATCH"
                    MatchConfidence.POSSIBLE -> "CHECK"
                }, color = if (matched.confidence == MatchConfidence.POSSIBLE) Color(0xFFFFD875) else sportsAccent,
                    fontSize = 11.sp)
            }
        }
        if (matched.confidence == MatchConfidence.MAPPED) SportsTile(modifier = Modifier.width(42.dp).height(52.dp), onClick = onUnmap) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("×", color = Color.White, fontSize = 19.sp) }
        }
    }
}

@Composable
fun SportsScreen(
    isTv: Boolean, games: List<SportsGame>, channels: List<Channel>, selectedId: String?,
    observed: Map<String, VideoResolution>,
    competitionId: String?, watchableOnly: Boolean,
    preview: Channel?, previewUri: String?, loading: Boolean, checkingWatchable: Boolean, listingLoadingId: String?,
    error: String, warning: String, fetchedAt: Long,
    onSelect: (String) -> Unit, onCompetition: (String?) -> Unit,
    onWatchableOnly: (Boolean) -> Unit, onChannel: (Channel) -> Unit,
    onMap: (MatchBroadcast, Channel) -> Unit, onUnmap: (MatchBroadcast, Channel) -> Unit,
    onExpand: () -> Unit, onPreviewPlayer: (ExoPlayer?) -> Unit,
    onRefresh: () -> Unit, onSettings: () -> Unit, onHome: () -> Unit,
    standaloneFootball: Boolean = false
) {
    var mappingStation by remember { mutableStateOf<MatchBroadcast?>(null) }
    var mappingQuery by remember { mutableStateOf("") }
    var allCountries by remember { mutableStateOf(false) }
    var broadcasterPreference by remember(selectedId) { mutableStateOf<Boolean?>(null) }
    fun stationsFor(game: SportsGame): List<SportsStation> {
        if (allCountries) return game.stations
        val regional = game.stations.filter { station ->
            station.channels.isNotEmpty() || SportsNames.country(station.broadcast.country) in
                setOf("argentina", "israel", "united states")
        }
        val country = when (game.match.competition.id) {
            "dfb", "ger" -> "germany"
            "esp" -> "spain"
            "coppa", "ita" -> "italy"
            "eng" -> "united kingdom"
            else -> null
        }
        return (regional + game.stations.filter {
            country != null && SportsNames.country(it.broadcast.country) == country
        }).distinct().ifEmpty { game.stations }
    }
    BackHandler(mappingStation != null) { mappingStation = null }
    if (mappingStation != null) {
        val station = mappingStation!!
        val suggestions = remember(channels, mappingQuery) {
            channels.asSequence().filter {
                mappingQuery.isBlank() || it.name.contains(mappingQuery, true) || it.group.contains(mappingQuery, true)
            }.take(60).toList()
        }
        Column(Modifier.fillMaxSize().background(Color(0xFF060B1C)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SportsTile(modifier = Modifier.width(100.dp).height(43.dp), onClick = { mappingStation = null }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("‹ BACK", color = Color.White) }
            }
            Text("Match ${station.station} · ${station.country} to a playlist channel", color = Color.White, fontSize = 20.sp)
            Box(Modifier.fillMaxWidth().background(Color(0xFF25374F)).padding(12.dp)) {
                if (mappingQuery.isEmpty()) Text("Search your channels", color = sportsMuted)
                BasicTextField(mappingQuery, { mappingQuery = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 18.sp), modifier = Modifier.fillMaxWidth())
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(suggestions, key = { it.id }) { channel ->
                    SportsTile(modifier = Modifier.fillMaxWidth().height(52.dp), onClick = {
                        onMap(station, channel); mappingStation = null; mappingQuery = ""
                    }) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(channel.name, color = Color.White, modifier = Modifier.weight(1f))
                            Text(channel.group, color = sportsMuted, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        return
    }
    val visible = games.filter { (competitionId == null || it.match.competition.id == competitionId) &&
        (!watchableOnly || it.playableCount > 0) }
    val selected = visible.firstOrNull { it.match.id == selectedId }
    val confirmed = remember(selected, observed) { selected?.byQuality(selected.confirmedChannels, observed).orEmpty() }
    val possible = remember(selected, observed) { selected?.byQuality(selected.possibleChannels, observed).orEmpty() }
    val showBroadcasters = broadcasterPreference ?: (confirmed.isEmpty() || selected?.match?.phase == MatchPhase.UPCOMING)
    val matchListState = rememberLazyListState()
    LaunchedEffect(selected?.match?.id) {
        val position = visible.indexOfFirst { it.match.id == selected?.match?.id }
        if (position >= 0) matchListState.scrollToItem(position)
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF060B1C)).padding(if (isTv) 16.dp else 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isTv && !standaloneFootball) SportsTile(modifier = Modifier.width(86.dp).height(43.dp), onClick = onHome) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("‹ HOME", color = Color.White) }
            }
            if (!standaloneFootball) Text("SPORTS", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            SportsTile(selected = !watchableOnly, modifier = Modifier.width(if (isTv) 100.dp else 65.dp).height(43.dp),
                onClick = { onWatchableOnly(false) }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Today", color = Color.White, fontSize = 13.sp) }
            }
            SportsTile(selected = watchableOnly, modifier = Modifier.width(if (isTv) 130.dp else 88.dp).height(43.dp),
                onClick = { onWatchableOnly(true) }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Watchable", color = Color.White, fontSize = 13.sp) }
            }
            SportsTile(modifier = Modifier.width(44.dp).height(43.dp), onClick = onRefresh) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("↻", color = Color.White, fontSize = 22.sp) }
            }
            if (isTv) SportsTile(modifier = Modifier.width(44.dp).height(43.dp), onClick = onSettings) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("⚙", color = Color.White, fontSize = 19.sp) }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                SportsTile(selected = competitionId == null, modifier = Modifier.width(76.dp).height(38.dp),
                    onClick = { onCompetition(null) }) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("All", color = Color.White, fontSize = 13.sp) }
                }
            }
            items(SportsCatalog.competitions, key = { it.id }) { competition ->
                SportsTile(selected = competition.id == competitionId, modifier = Modifier.width(140.dp).height(38.dp),
                    onClick = { onCompetition(competition.id) }) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                        Text(competition.name, color = Color.White, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (loading) Text("Updating matches…", color = sportsMuted, modifier = Modifier.padding(top = 7.dp))
        if (checkingWatchable) Text("Checking today’s TV listings against your playlist…",
            color = sportsMuted, modifier = Modifier.padding(top = 7.dp))
        if (error.isNotBlank()) Text(error, color = Color(0xFFFFD875), modifier = Modifier.padding(top = 7.dp))
        if (warning.isNotBlank()) Text(warning, color = Color(0xFFFFD875), fontSize = 12.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
        if (fetchedAt > 0) Text("Updated ${((System.currentTimeMillis() - fetchedAt).coerceAtLeast(0) / 60_000)} min ago",
            color = sportsMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
        if (fetchedAt > 0) Text("Fixtures and TV listings: LiveSoccerTV", color = sportsMuted,
            fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        if (visible.isEmpty() && !loading && !checkingWatchable) {
            Text(when {
                error.isNotBlank() -> "Matches are unavailable. Check the connection and refresh."
                watchableOnly && games.isNotEmpty() -> "No known playlist matches in this view. Select Today to see all fixtures."
                else -> "No matches today in the selected competitions."
            }, color = sportsMuted)
        } else if (isTv) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(Modifier.weight(0.29f).fillMaxHeight(), state = matchListState,
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(visible, key = { it.match.id }) { game ->
                        GameRow(game, selected?.match?.id == game.match.id) { onSelect(game.match.id) }
                    }
                }
                LazyColumn(Modifier.weight(0.35f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text(selected?.let { "${it.match.home} vs ${it.match.away}" } ?: "Select a match", color = Color.White,
                            fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        if (selected != null) Text("Channel listings: ${selected.match.broadcastSource}",
                            color = sportsMuted, fontSize = 11.sp)
                        if (selected?.match?.id == listingLoadingId)
                            Text("Finding international channels…", color = sportsMuted, fontSize = 12.sp)
                        if (selected == null) {
                            Text("Select a match to see its channels", color = sportsMuted,
                                modifier = Modifier.padding(top = 12.dp))
                        } else {
                            Text("LISTED PLAYLIST CHANNELS", color = sportsAccent, fontSize = 13.sp,
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
                            Text("* From playlist label · dimensions were seen in playback", color = sportsMuted, fontSize = 11.sp)
                            if (selected.match.phase == MatchPhase.UPCOMING)
                                Text("The match has not started yet.", color = sportsMuted, fontSize = 12.sp)
                        }
                        if (selected != null && selected.match.id != listingLoadingId && confirmed.isEmpty())
                            Text(if (!selected.match.broadcastsAvailable) "TV listings are unavailable. Refresh to retry."
                                else if (selected.match.broadcasts.isEmpty()) "No broadcasters published for this match."
                                else "Broadcasters are listed below. No confirmed playlist channel matched.",
                                color = sportsMuted)
                    }
                    if (selected != null) {
                        items(confirmed, key = { "confirmed:${it.channel.id}" }) { matched ->
                            ChannelRow(matched, observed[matched.channel.id], onChannel, { onUnmap(matched.broadcast, matched.channel) })
                        }
                        if (selected.possibleChannels.isNotEmpty()) item {
                            Text("POSSIBLE CHANNELS · CHECK BEFORE WATCHING", color = Color(0xFFFFD875),
                                fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        items(possible, key = { "possible:${it.channel.id}" }) { matched ->
                            ChannelRow(matched, observed[matched.channel.id], onChannel, { onUnmap(matched.broadcast, matched.channel) })
                        }
                        if (selected.match.broadcasts.isNotEmpty()) item {
                            SportsTile(modifier = Modifier.fillMaxWidth().height(42.dp),
                                onClick = { broadcasterPreference = !showBroadcasters }) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(if (showBroadcasters) "Hide international broadcasters"
                                        else "Browse international broadcasters", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }
                        if (showBroadcasters && selected.match.broadcasts.isNotEmpty()) {
                            item {
                                SportsTile(modifier = Modifier.fillMaxWidth().height(38.dp),
                                    onClick = { allCountries = !allCountries }) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(if (allCountries) "Show preferred countries + matches"
                                            else "Show all countries", color = Color.White, fontSize = 12.sp)
                                    }
                                }
                            }
                            items(stationsFor(selected), key = { "station:${SportsMatcher.broadcastKey(it.broadcast)}" }) { station ->
                                StationRows(station) { mappingStation = it; mappingQuery = "" }
                            }
                        }
                    }
                }
                Column(Modifier.weight(0.36f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), contentAlignment = Alignment.Center) {
                        if (preview == null) Text("Choose a channel", color = sportsMuted)
                        else if (previewUri == null) Text("Preview unavailable while recording another channel", color = sportsMuted)
                        else TvPreviewPlayer(preview, previewUri, onPreviewPlayer)
                    }
                    Text(preview?.name ?: "Today's football", color = Color.White, fontSize = 19.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (preview != null) SportsTile(modifier = Modifier.fillMaxWidth().height(50.dp), onClick = onExpand) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("⛶  FULL SCREEN", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visible.forEach { game ->
                    item(key = game.match.id) {
                        GameRow(game, selected?.match?.id == game.match.id) { onSelect(game.match.id) }
                    }
                    if (selected?.match?.id == game.match.id) {
                        item(key = "${game.match.id}:source") {
                            Text("LISTED PLAYLIST CHANNELS · ${game.match.broadcastSource}", color = sportsAccent,
                                fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("* From playlist label · dimensions were seen in playback", color = sportsMuted, fontSize = 11.sp)
                            if (game.match.phase == MatchPhase.UPCOMING)
                                Text("The match has not started yet.", color = sportsMuted, fontSize = 12.sp)
                            if (game.match.id == listingLoadingId)
                                Text("Finding international channels…", color = sportsMuted, fontSize = 12.sp)
                        }
                        item(key = "${game.match.id}:status") {
                            if (confirmed.isEmpty() && game.match.id != listingLoadingId)
                                Text(if (!game.match.broadcastsAvailable) "TV listings are unavailable. Refresh to retry."
                                    else if (game.match.broadcasts.isEmpty()) "No broadcasters published for this match."
                                    else "Broadcasters are listed below. No confirmed playlist channel matched.",
                                    color = sportsMuted)
                        }
                        items(confirmed, key = { "${game.match.id}:confirmed:${it.channel.id}" }) { matched ->
                            ChannelRow(matched, observed[matched.channel.id], onChannel, { onUnmap(matched.broadcast, matched.channel) })
                        }
                        if (game.possibleChannels.isNotEmpty()) item(key = "${game.match.id}:possible-heading") {
                            Text("POSSIBLE CHANNELS · CHECK BEFORE WATCHING", color = Color(0xFFFFD875),
                                fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        items(possible, key = { "${game.match.id}:possible:${it.channel.id}" }) { matched ->
                            ChannelRow(matched, observed[matched.channel.id], onChannel, { onUnmap(matched.broadcast, matched.channel) })
                        }
                        if (game.match.broadcasts.isNotEmpty()) item(key = "${game.match.id}:broadcasters-toggle") {
                            SportsTile(modifier = Modifier.fillMaxWidth().height(42.dp),
                                onClick = { broadcasterPreference = !showBroadcasters }) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(if (showBroadcasters) "Hide international broadcasters"
                                        else "Browse international broadcasters", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }
                        if (showBroadcasters && game.match.broadcasts.isNotEmpty()) {
                            item(key = "${game.match.id}:countries") {
                                SportsTile(modifier = Modifier.fillMaxWidth().height(38.dp),
                                    onClick = { allCountries = !allCountries }) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Text(if (allCountries) "Show preferred countries + matches"
                                            else "Show all countries", color = Color.White, fontSize = 12.sp)
                                    }
                                }
                            }
                            items(stationsFor(game), key = { "${game.match.id}:station:${SportsMatcher.broadcastKey(it.broadcast)}" }) { station ->
                                StationRows(station) { mappingStation = it; mappingQuery = "" }
                            }
                        }
                    }
                }
            }
        }
    }
}
