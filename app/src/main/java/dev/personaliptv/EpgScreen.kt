package dev.personaliptv

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.personaliptv.data.Channel
import dev.personaliptv.data.EpgGuide
import dev.personaliptv.data.EpgProgramme
import java.util.Date
import kotlinx.coroutines.delay

internal val LocalEpgGuide = staticCompositionLocalOf<EpgGuide?> { null }
private val background = Color(0xFF091328)
private val accent = Color(0xFF79E2D6)
private val muted = Color(0xFFB4C7DC)
private const val HALF_HOUR = 30 * 60_000L
private const val PAGE = 6 * HALF_HOUR

@Composable
private fun GuideButton(label: String, onClick: () -> Unit, selected: Boolean = false,
                        modifier: Modifier = Modifier, enabled: Boolean = true) {
    GuideTile(modifier, selected, onClick = onClick, enabled = enabled) {
        Text(label, color = if (enabled) Color.White else muted, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), maxLines = 1)
    }
}

@Composable
private fun GuideTile(modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true,
                      onFocus: (() -> Unit)? = null, onClick: () -> Unit, content: @Composable () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.onFocusChanged {
        val gainedFocus = it.isFocused && !focused
        focused = it.isFocused
        if (gainedFocus) onFocus?.invoke()
    }.clip(shape)
        .background(if (focused) Color(0xFF315778) else if (selected) Color(0xFF1F4D59) else Color(0xFF172944))
        .then(if (focused) Modifier.border(2.dp, accent, shape) else Modifier)
        .clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.CenterStart) { content() }
}

@Composable
internal fun EpgScreen(
    isTv: Boolean, channels: List<Channel>, guide: EpgGuide?, initialChannel: Channel?,
    loading: Boolean, status: String, onRefresh: () -> Unit, onSettings: () -> Unit,
    onClose: () -> Unit, onWatch: (Channel) -> Unit
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var offset by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Pair<Channel, EpgProgramme>?>(null) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val localTime = DateFormat.getTimeFormat(LocalContext.current)
    val localDate = DateFormat.getMediumDateFormat(LocalContext.current)
    val queryAt = now + offset * PAGE
    val start = queryAt - queryAt % HALF_HOUR
    val end = start + PAGE
    val visible = remember(channels, guide, search, favorites) {
        channels.filter { (guide?.schedule(it)?.isNotEmpty() == true || (guide != null && search.isNotBlank())) &&
            (!favorites || it.favorite) &&
            (search.isBlank() || it.name.contains(search.trim(), true) || it.group.contains(search.trim(), true)) }
    }
    val list = rememberLazyListState()
    LaunchedEffect(initialChannel?.id, guide) {
        val position = visible.indexOfFirst { it.id == initialChannel?.id }
        if (position >= 0) list.scrollToItem(position)
    }
    Column(Modifier.fillMaxSize().background(background).padding(if (isTv) 20.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GuideButton("‹ Back", onClose)
            Text("TV Guide", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            GuideButton("Refresh", onRefresh, enabled = !loading)
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF1C304D)).padding(10.dp)) {
            if (search.isEmpty()) Text("Search channels", color = muted)
            BasicTextField(search, { search = it }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 16.sp), modifier = Modifier.fillMaxWidth())
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GuideButton("‹ 3h", { offset--; selection = null }, enabled = offset > -7)
            GuideButton("Now", { offset = 0; selection = null }, selected = offset == 0)
            GuideButton("3h ›", { offset++; selection = null }, enabled = offset < 15)
            GuideButton(if (favorites) "★ Favorites" else "☆ Favorites", { favorites = !favorites }, selected = favorites)
        }
        Text("${localDate.format(Date(queryAt))} · ${localTime.format(Date(if (isTv) start else queryAt))}" +
            if (isTv) " – ${localTime.format(Date(end))}" else if (offset == 0) " · Now & next" else " · At this time",
            color = accent, fontSize = 12.sp)
        if (status.isNotBlank()) Text(status, color = muted, fontSize = 13.sp, maxLines = 2)
        if (guide == null) {
            if (!loading) GuideButton("Guide settings", onSettings)
            return@Column
        }
        selection?.let { (channel, programme) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF172944)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(programme.title, color = Color.White, fontSize = 16.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${localTime.format(Date(programme.start))}–${localTime.format(Date(programme.end))} · ${channel.name}",
                        color = accent, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (programme.description.isNotBlank()) Text(programme.description, color = muted,
                        fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                GuideButton("Watch live", { onWatch(channel) })
            }
        }
        if (visible.isEmpty()) {
            Text(if (search.isNotBlank() || favorites) "No matching channels in the guide."
                else "This guide has no programmes matched to your playlist.", color = muted)
            GuideButton("Guide settings", onSettings)
        }
        if (isTv && visible.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
            Text("CHANNEL", modifier = Modifier.width(150.dp), color = muted, fontSize = 11.sp)
            repeat(6) { index ->
                Text(localTime.format(Date(start + index * HALF_HOUR)), modifier = Modifier.weight(1f),
                    color = muted, fontSize = 11.sp)
            }
        }
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            items(visible, key = { it.id }) { channel ->
                val schedule = guide.schedule(channel)
                if (isTv) {
                    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
                        GuideTile(Modifier.width(145.dp).fillMaxHeight(), onClick = { onWatch(channel) }) {
                            Text(channel.name, color = Color.White, fontSize = 13.sp, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                            val lane = maxWidth
                            schedule.filter { it.start < end && it.end > start }.forEach { p ->
                                val left = (maxOf(p.start, start) - start).toFloat() / PAGE
                                val width = (minOf(p.end, end) - maxOf(p.start, start)).toFloat() / PAGE
                                GuideTile(Modifier.offset(x = lane * left).width(lane * width).fillMaxHeight().padding(end = 3.dp),
                                    selected = selection == (channel to p) || now in p.start until p.end,
                                    onFocus = { selection = channel to p }, onClick = { selection = channel to p }) {
                                    Text(p.title, color = Color.White, fontSize = 13.sp, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(7.dp))
                                }
                            }
                            if (schedule.none { it.start < end && it.end > start }) {
                                Text("No listings in this window", color = muted, fontSize = 12.sp,
                                    modifier = Modifier.align(Alignment.CenterStart).padding(7.dp))
                            }
                            if (now in start until end) Box(Modifier.offset(x = lane * ((now - start).toFloat() / PAGE))
                                .width(2.dp).fillMaxHeight().background(accent))
                        }
                    }
                } else {
                    val current = schedule.lastOrNull { queryAt in it.start until it.end }
                    val next = schedule.firstOrNull { it.start >= (current?.end ?: queryAt) }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF12223A)).padding(9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(channel.name, color = accent, fontWeight = FontWeight.Bold, maxLines = 1)
                        if (current == null && next == null) {
                            Text("No listings at this time", color = muted, fontSize = 12.sp)
                            GuideButton("Watch live", { onWatch(channel) })
                        }
                        listOfNotNull(current, next).forEach { p ->
                            val label = if (p === current && offset == 0) "Now" else localTime.format(Date(p.start))
                            GuideTile(Modifier.fillMaxWidth(), selected = selection == (channel to p),
                                onClick = { selection = channel to p }) {
                                Text("$label · ${p.title}", color = Color.White, fontSize = 14.sp,
                                    modifier = Modifier.padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun guideClock(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    return now
}

@Composable
internal fun NowNext(channel: Channel, modifier: Modifier = Modifier) {
    val guide = LocalEpgGuide.current ?: return
    val now = guideClock()
    val current = guide.nowOn(channel, now)
    val next = guide.schedule(channel).firstOrNull { it.start >= (current?.end ?: now) }
    if (current != null || next != null) Column(modifier.padding(vertical = 4.dp)) {
        current?.let { Text("Now · ${it.title}", color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        next?.let { Text("Next · ${it.title}", color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}
