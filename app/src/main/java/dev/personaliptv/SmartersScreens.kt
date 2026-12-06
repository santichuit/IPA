package dev.personaliptv

import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import coil3.compose.AsyncImage
import dev.personaliptv.data.Channel
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import dev.personaliptv.data.VideoResolution
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.delay

private val ink = Color(0xFF060B1C)
private val panel = Color(0xFF152845)
private val muted = Color(0xFFAABBD0)
private val accent = Color(0xFF4CA9FF)

@Composable
private fun LiveClock(showDate: Boolean = false) {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) { delay(30_000); now = Date() }
    }
    Text(
        DateFormat.getTimeInstance(DateFormat.SHORT).format(now) +
            if (showDate) "   ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(now)}" else "",
        color = muted, fontSize = 16.sp
    )
}

@Composable
private fun FocusSurface(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    fill: Color = panel,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier.onFocusChanged { focused = it.isFocused }
            .border(BorderStroke(if (focused) 3.dp else 1.dp,
                if (focused) Color.White else if (selected) accent else Color(0xFF284366)), shape)
            .clip(shape)
            .background(if (focused) Color(0xFF3764A0) else if (selected) Color(0xFF244B80) else fill)
            .clickable(onClick = onClick)
    ) { content() }
}

@Composable
private fun HeroTile(
    title: String, symbol: String, foot: String, colors: List<Color>,
    modifier: Modifier = Modifier, onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier.onFocusChanged { focused = it.isFocused }
            .border(if (focused) 3.dp else 0.dp, Color.White, shape)
            .clip(shape).background(Brush.verticalGradient(colors)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.weight(1f).fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(symbol, color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Light)
            Spacer(Modifier.height(8.dp))
            Text(title, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().background(Color(0x55050818)).padding(12.dp), contentAlignment = Alignment.Center) {
            Text(foot, color = Color.White, fontSize = 13.sp)
        }
    }
}

@Composable
fun SmartersDashboard(
    isTv: Boolean, profileName: String, channelCount: Int, favoriteCount: Int, recordingCount: Int,
    updateVersion: String?, onUpdate: () -> Unit,
    onLive: () -> Unit, onFavorites: () -> Unit, onSports: () -> Unit, onGuide: () -> Unit,
    onRecordings: () -> Unit, onSettings: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF07112B), ink)))
        .padding(if (isTv) 24.dp else 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("PERSONAL IPTV", color = Color.White, fontSize = if (isTv) 25.sp else 21.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            LiveClock(showDate = isTv)
        }
        Text(if (isTv) profileName else "What would you like to watch, $profileName?",
            color = muted, fontSize = if (isTv) 19.sp else 15.sp)
        if (updateVersion != null) {
            Spacer(Modifier.height(10.dp))
            FocusSurface(Modifier.fillMaxWidth().height(48.dp), fill = Color(0xFF245684), onClick = onUpdate) {
                Box(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                    Text("Update $updateVersion available  →  Open Settings", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(if (isTv) 40.dp else 20.dp))
        if (isTv) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                HeroTile("LIVE TV", "▣", "$channelCount channels", listOf(Color(0xFF29CFA2), Color(0xFF3654D7)), Modifier.weight(1f).fillMaxHeight(), onLive)
                HeroTile("FAVORITES", "★", "$favoriteCount saved", listOf(Color(0xFFF45561), Color(0xFFFA9538)), Modifier.weight(1f).fillMaxHeight(), onFavorites)
                HeroTile("SPORTS", "⚽", "Live football", listOf(Color(0xFF155B69), Color(0xFF28865F)), Modifier.weight(1f).fillMaxHeight(), onSports)
                HeroTile("RECORDINGS", "▤", "$recordingCount recordings", listOf(Color(0xFF9B45C5), Color(0xFF398DD8)), Modifier.weight(1f).fillMaxHeight(), onRecordings)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                FocusSurface(Modifier.weight(1f).height(70.dp), fill = Color(0xFF215F75), onClick = onGuide) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("▤  TV GUIDE", color = Color.White, fontWeight = FontWeight.Bold) }
                }
                FocusSurface(Modifier.weight(1f).height(70.dp), fill = Color(0xFF72AC8E), onClick = onFavorites) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("★  YOUR FAVORITES", color = Color.White, fontWeight = FontWeight.Bold) }
                }
                FocusSurface(Modifier.weight(1f).height(70.dp), fill = Color(0xFF72AC8E), onClick = onSettings) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("⚙  SETTINGS", color = Color.White, fontWeight = FontWeight.Bold) }
                }
            }
            Spacer(Modifier.height(28.dp))
        } else {
            Row(Modifier.fillMaxWidth().height(172.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroTile("LIVE TV", "▣", "$channelCount channels", listOf(Color(0xFF29CFA2), Color(0xFF3654D7)), Modifier.weight(1f).fillMaxHeight(), onLive)
                HeroTile("FAVORITES", "★", "$favoriteCount saved", listOf(Color(0xFFF45561), Color(0xFFFA9538)), Modifier.weight(1f).fillMaxHeight(), onFavorites)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(172.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroTile("SPORTS", "⚽", "Live football", listOf(Color(0xFF155B69), Color(0xFF28865F)), Modifier.weight(1f).fillMaxHeight(), onSports)
                HeroTile("RECORDINGS", "▤", "$recordingCount saved", listOf(Color(0xFF9B45C5), Color(0xFF398DD8)), Modifier.weight(1f).fillMaxHeight(), onRecordings)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(116.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroTile("TV GUIDE", "▤", "Now & next", listOf(Color(0xFF215F75), Color(0xFF287A81)), Modifier.weight(1f).fillMaxHeight(), onGuide)
                HeroTile("SETTINGS", "⚙", "Playlist & playback", listOf(Color(0xFF2F6579), Color(0xFF26847E)), Modifier.weight(1f).fillMaxHeight(), onSettings)
            }
        }
    }
}

@Composable
private fun LoginField(value: String, hint: String, secret: Boolean = false, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().height(58.dp)
        .border(2.dp, Color.White, RoundedCornerShape(5.dp))
        .background(Color(0x66FFFFFF), RoundedCornerShape(5.dp))
        .padding(horizontal = 15.dp, vertical = 16.dp)) {
        if (value.isEmpty()) Text(hint, color = Color.White, fontSize = 19.sp)
        BasicTextField(value, onChange, singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 19.sp),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun SmartersLoginScreen(
    isTv: Boolean, name: String, onName: (String) -> Unit,
    server: String, onServer: (String) -> Unit, username: String, onUsername: (String) -> Unit,
    password: String, onPassword: (String) -> Unit, m3u: String, onM3u: (String) -> Unit,
    loading: Boolean, message: String, onAddUser: () -> Unit, onImportUrl: () -> Unit, onPickFile: () -> Unit
) {
    val form: @Composable () -> Unit = {
        var showPassword by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Enter Your Login Details", color = Color.White,
                fontSize = if (isTv) 32.sp else 26.sp, fontWeight = FontWeight.Bold)
            if (message.isNotBlank()) Text(message, color = Color(0xFFFFEB91), fontSize = 15.sp)
            Spacer(Modifier.height(6.dp))
            LoginField(name, "Any Name", onChange = onName)
            LoginField(username, "Username", onChange = onUsername)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f)) { LoginField(password, "Password", secret = !showPassword, onChange = onPassword) }
                FocusSurface(Modifier.width(58.dp).height(58.dp), fill = Color(0x66FFFFFF), onClick = { showPassword = !showPassword }) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(if (showPassword) "◉" else "◎", color = Color.White, fontSize = 24.sp)
                    }
                }
            }
            LoginField(server, "http://server:port", onChange = onServer)
            FocusSurface(Modifier.fillMaxWidth().height(58.dp), fill = Color.White, onClick = onAddUser) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (loading) "IMPORTING…" else "ADD USER", color = Color(0xFF101327), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(9.dp))
            Text("Or import an M3U playlist", color = Color.White, fontSize = 18.sp)
            LoginField(m3u, "M3U URL", onChange = onM3u)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusSurface(Modifier.weight(1f).height(48.dp), fill = Color(0xDDE8E9F7), onClick = onImportUrl) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("IMPORT URL", color = ink, fontWeight = FontWeight.Bold) }
                }
                FocusSurface(Modifier.weight(1f).height(48.dp), fill = Color(0xDDE8E9F7), onClick = onPickFile) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("CHOOSE FILE", color = ink, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
    if (isTv) {
        Row(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xFF4933C5), Color(0xFFED787C))))
            .padding(32.dp), horizontalArrangement = Arrangement.spacedBy(35.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(0.48f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("▣", color = Color.White, fontSize = 110.sp)
                Text("PERSONAL", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Light)
                Text("IPTV", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.weight(0.52f).fillMaxHeight(), contentAlignment = Alignment.Center) { form() }
        }
    } else {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF4933C5), Color(0xFFED787C))))
            .padding(18.dp)) {
            Text("▣ PERSONAL IPTV", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            Box(Modifier.weight(1f)) { form() }
        }
    }
}

@Composable
private fun Logo(channel: Channel, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(7.dp)).background(Color(0xFF273346)), contentAlignment = Alignment.Center) {
        Text("▣", color = muted, fontSize = 25.sp)
        AsyncImage(
            model = channel.logo.takeIf { it.startsWith("https://") || it.startsWith("http://") },
            contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(4.dp)
        )
    }
}

@Composable
private fun GuideSearch(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.border(1.dp, Color(0xFF395475), RoundedCornerShape(5.dp))
        .background(Color(0xFF14233C)).padding(horizontal = 13.dp, vertical = 12.dp)) {
        if (query.isBlank()) Text("⌕  Search channels", color = muted)
        BasicTextField(query, onQuery, singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 17.sp), modifier = Modifier.fillMaxWidth())
    }
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun TvPreviewPlayer(
    channel: Channel,
    uri: String,
    onPlayer: (ExoPlayer?) -> Unit,
    failureLabel: String = "Preview unavailable",
    slot: PlaybackSlot = PlaybackSlot.PREVIEW,
    viewId: String? = null,
    recoverVideo: Boolean = false
) {
    val context = LocalContext.current
    val headers = if (uri == channel.url) channel.headers else emptyMap()
    val preset = LocalBufferPreset.current
    val observeResolution = LocalVideoResolutionObserver.current
    val sourceUri = remember(uri) { Uri.parse(uri) }
    val hls = sourceUri.path?.endsWith(".m3u8", true) == true
    var playerGeneration by remember(channel.id, uri, headers, preset) { mutableIntStateOf(0) }
    var restartBufferTarget by remember(channel.id, uri, headers, preset) { mutableIntStateOf(8) }
    val videoRecovery = remember(channel.id, uri, headers, preset) { VideoRecoveryBudget() }
    val loadControl = remember(channel.id, uri, headers, preset, playerGeneration) {
        streamLoadControl(preset, usesAdaptiveLiveBuffer(preset, uri), restartBufferTarget)
    }
    val health = remember(loadControl) {
        val source = if (sourceUri.host in setOf("127.0.0.1", "localhost")) PlaybackSource.RELAY else PlaybackSource.DIRECT
        PlaybackHealthTracker(context, source)
    }
    val player = remember(loadControl, health) {
        val data = DefaultDataSource.Factory(context,
            DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers).setTransferListener(health.transferListener))
        ExoPlayer.Builder(context).setLoadControl(loadControl).setMediaSourceFactory(
            DefaultMediaSourceFactory(context).setDataSourceFactory(data)).build()
    }
    val emitPlayback = remember(player) {
        val sessionId = UUID.randomUUID().toString()
        val delivery = if (hls) PlaybackDelivery.HLS else PlaybackDelivery.PROGRESSIVE
        val logContext = PlaybackLogContext.create(channel, slot, delivery, viewId)
        val emit: (String) -> Unit = { event ->
            runCatching { PlaybackTelemetry.send(event, sessionId, preset, logContext) }
        }
        emit
    }
    val adaptiveBuffer = loadControl as? AdaptiveLiveBuffer
    val monitor = remember(player) {
        PlaybackSessionMonitor(player, health, adaptiveBuffer, videoRecovery.takePendingRecovery(), emitPlayback)
    }
    val videoWatchdog = remember(player) { VideoOutputWatchdog(player) }
    var failed by remember(player) { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { monitor.onRenderedFirstFrame() }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                observeResolution(channel.id, VideoResolution(videoSize.width, videoSize.height))
            }
            override fun onEvents(player: Player, events: Player.Events) { monitor.onEvents() }
            override fun onPlayerError(error: PlaybackException) {
                failed = true
                monitor.onError(error)
            }
        }
        player.addListener(listener)
        player.addAnalyticsListener(health.analyticsListener)
        onPlayer(player)
        val mime = when {
            hls -> MimeTypes.APPLICATION_M3U8
            uri.contains("127.0.0.1") -> MimeTypes.VIDEO_MP2T
            else -> null
        }
        player.setMediaItem(MediaItem.Builder().setUri(uri).apply { if (mime != null) setMimeType(mime) }.build())
        player.prepare()
        player.playWhenReady = true
        onDispose {
            monitor.close()
            onPlayer(null)
            player.removeListener(listener)
            player.removeAnalyticsListener(health.analyticsListener)
            player.release()
        }
    }
    LaunchedEffect(player, recoverVideo) {
        while (true) {
            val snapshot = monitor.poll()
            videoWatchdog.poll(snapshot)?.let { gap ->
                emitPlayback(gap.event())
                emitPlayback(snapshot.event("stall"))
                if (recoverVideo && videoRecovery.take(SystemClock.elapsedRealtime())) {
                    emitPlayback("Video recovery requested")
                    restartBufferTarget = adaptiveBuffer?.targetSeconds ?: 8
                    playerGeneration++
                    return@LaunchedEffect
                }
            }
            delay(1_000)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        key(player) {
            AndroidView(factory = { PlayerView(it).apply {
                useController = false
                isFocusable = false
                isFocusableInTouchMode = false
                this.player = player
            } },
                update = {
                    it.player = player
                    videoWatchdog.attach(it)
                }, onReset = null, onRelease = {
                    videoWatchdog.detach(it)
                    it.player = null
                }, modifier = Modifier.fillMaxSize())
        }
        if (failed) Text(failureLabel, color = muted)
    }
}

@Composable
fun SmartersTvGuide(
    channels: List<Channel>, favorites: Boolean, query: String, onQuery: (String) -> Unit,
    group: String, onGroup: (String) -> Unit, preview: Channel?, onPreview: (Channel) -> Unit,
    previewUri: String?, onPreviewPlayer: (ExoPlayer?) -> Unit,
    onPlay: (Channel, Boolean) -> Unit, onFavorite: (Channel) -> Unit, onHome: () -> Unit,
    playerContent: (@Composable () -> Unit)? = null,
    onExpand: (() -> Unit)? = null,
    onRecord: (() -> Unit)? = null,
    recording: Boolean = false,
    onReconnect: (() -> Unit)? = null,
    onDiagnostics: (() -> Unit)? = null,
    onSecondChannel: (() -> Unit)? = null,
    onEpg: (() -> Unit)? = null
) {
    val source = remember(channels, favorites) { channels.filter { !favorites || it.favorite } }
    val epg = LocalEpgGuide.current
    val guideTime = if (epg != null) guideClock() else 0L
    val groups = remember(source) { source.groupingBy { it.group }.eachCount().toList().sortedBy { it.first.lowercase() } }
    val visible = remember(source, query, group) {
        source.filter { (group == "All" || it.group == group) && it.name.contains(query, true) }
    }
    val categoryListState = rememberLazyListState()
    val channelListState = rememberLazyListState()
    LaunchedEffect(group, favorites) {
        val position = if (group == "All") 0 else groups.indexOfFirst { it.first == group } + 1
        if (position >= 0) categoryListState.scrollToItem(position)
    }
    LaunchedEffect(preview?.id, group, query, favorites) {
        val position = visible.indexOfFirst { it.id == preview?.id }
        if (position >= 0) channelListState.scrollToItem(position)
    }
    Column(Modifier.fillMaxSize().background(ink).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            FocusSurface(Modifier.width(105.dp).height(46.dp), onClick = onHome) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("‹  HOME", color = Color.White) }
            }
            Text(if (favorites) "FAVOURITES" else "LIVE TV", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            GuideSearch(query, onQuery, Modifier.weight(1f))
            if (onEpg != null) FocusSurface(Modifier.width(90.dp).height(46.dp), onClick = onEpg) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("TV GUIDE", color = Color.White) }
            }
            LiveClock(showDate = true)
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(0.22f).fillMaxHeight().background(Color(0xFF0C1930)).padding(8.dp)) {
                Text("CATEGORIES", color = muted, fontWeight = FontWeight.Bold, modifier = Modifier.padding(9.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp), state = categoryListState) {
                    item { FocusSurface(Modifier.fillMaxWidth().height(58.dp), selected = group == "All", onClick = { onGroup("All") }) {
                        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("▣", color = Color.White, fontSize = 20.sp); Spacer(Modifier.width(10.dp))
                            Text("ALL", color = Color.White, modifier = Modifier.weight(1f)); Text("${source.size}", color = muted)
                        }
                    } }
                    items(groups, key = { it.first }) { (name, count) ->
                        FocusSurface(Modifier.fillMaxWidth().height(58.dp), selected = group == name, onClick = { onGroup(name) }) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("▣", color = Color.White, fontSize = 20.sp); Spacer(Modifier.width(10.dp))
                                Text(name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text("$count", color = muted)
                            }
                        }
                    }
                }
            }
            Column(Modifier.weight(0.38f).fillMaxHeight().background(Color(0xFF0C1930)).padding(8.dp)) {
                Row(Modifier.fillMaxWidth().padding(9.dp)) {
                    Text("CHANNELS", color = muted, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f)); Text("${visible.size}", color = muted)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp), state = channelListState) {
                    items(visible, key = { it.id }) { channel ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            FocusSurface(Modifier.weight(1f).height(68.dp), selected = preview?.id == channel.id,
                                onClick = { onPlay(channel, playerContent != null && preview?.id == channel.id) }) {
                                Row(Modifier.fillMaxSize().padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Logo(channel, Modifier.size(52.dp)); Spacer(Modifier.width(9.dp))
                                    Column {
                                        Text(channel.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(epg?.nowOn(channel, guideTime)?.title ?: channel.group, color = muted,
                                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            FocusSurface(Modifier.width(44.dp).height(68.dp), onClick = { onFavorite(channel) }) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(if (channel.favorite) "★" else "☆", color = if (channel.favorite) Color(0xFFFFD460) else Color.White, fontSize = 25.sp)
                                }
                            }
                        }
                    }
                }
            }
            Column(Modifier.weight(0.40f).fillMaxHeight().background(Color(0xFF0C1930)).padding(14.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), contentAlignment = Alignment.Center) {
                    if (playerContent != null) playerContent()
                    else if (preview == null) Text("Select a channel", color = muted, fontSize = 20.sp)
                    else if (previewUri.isNullOrBlank()) Text("Preview unavailable while another channel records", color = muted)
                    else TvPreviewPlayer(preview, previewUri, onPreviewPlayer)
                }
                Spacer(Modifier.height(15.dp))
                Text(preview?.name ?: "Live TV", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(preview?.group ?: "Choose a category and channel", color = muted)
                preview?.let { NowNext(it) }
                Spacer(Modifier.height(14.dp))
                if (playerContent != null && preview != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        FocusSurface(Modifier.weight(1f).height(52.dp), fill = Color(0xFF2E74B7), onClick = { onExpand?.invoke() }) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("⛶  FULL SCREEN", color = Color.White, fontWeight = FontWeight.Bold) }
                        }
                        FocusSurface(Modifier.width(58.dp).height(52.dp), onClick = { onFavorite(preview) }) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(if (preview.favorite) "★" else "☆", color = Color(0xFFFFD460), fontSize = 25.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (onRecord != null) FocusSurface(Modifier.weight(1f).height(46.dp), onClick = onRecord) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(if (recording) "■ STOP REC" else "● RECORD", color = Color.White)
                            }
                        }
                        if (onReconnect != null) FocusSurface(Modifier.weight(1f).height(46.dp), onClick = onReconnect) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("↻ RECONNECT", color = Color.White) }
                        }
                        if (onDiagnostics != null) FocusSurface(Modifier.weight(1f).height(46.dp), onClick = onDiagnostics) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("▤ INFO", color = Color.White) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (onSecondChannel != null) {
                        FocusSurface(Modifier.fillMaxWidth().height(46.dp), onClick = onSecondChannel) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("▥  2 CHANNELS", color = Color.White)
                            }
                        }
                    }
                } else if (preview != null) {
                    FocusSurface(Modifier.fillMaxWidth().height(52.dp), onClick = { onPlay(preview, true) }) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("⛶  FULL SCREEN", color = Color.White) }
                    }
                } else {
                    Text("Select a channel to start watching", color = muted, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun SmartersPhoneGuide(
    channels: List<Channel>, favorites: Boolean, query: String, onQuery: (String) -> Unit,
    group: String, onGroup: (String) -> Unit, onPlay: (Channel) -> Unit, onFavorite: (Channel) -> Unit,
    playerContent: (@Composable () -> Unit)? = null, nowPlaying: Channel? = null,
    onEpg: (() -> Unit)? = null
) {
    val source = remember(channels, favorites) { channels.filter { !favorites || it.favorite } }
    val epg = LocalEpgGuide.current
    val guideTime = if (epg != null) guideClock() else 0L
    val groups = remember(source) { listOf("All") + source.map { it.group }.distinct().sorted() }
    val visible = remember(source, query, group) {
        source.filter { (group == "All" || it.group == group) && it.name.contains(query, true) }
    }
    val channelListState = rememberLazyListState()
    LaunchedEffect(nowPlaying?.id, group, query, favorites) {
        val position = visible.indexOfFirst { it.id == nowPlaying?.id }
        if (position >= 0) channelListState.scrollToItem(position)
    }
    Column(Modifier.fillMaxSize().background(ink).padding(horizontal = 10.dp)) {
        if (playerContent != null) {
            playerContent()
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(nowPlaying?.name ?: "Now playing", color = Color.White, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(nowPlaying?.group.orEmpty(), color = muted, fontSize = 12.sp)
                    nowPlaying?.let { NowNext(it) }
                }
                Text("● LIVE", color = Color(0xFF8EE2DE), fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            GuideSearch(query, onQuery, Modifier.weight(1f))
            if (onEpg != null) FocusSurface(Modifier.width(82.dp).height(40.dp), onClick = onEpg) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("TV Guide", color = Color.White, fontSize = 13.sp) }
            }
        }
        Spacer(Modifier.height(9.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            items(groups) { name ->
                FocusSurface(selected = group == name, onClick = { onGroup(name) }) {
                    Text(name, color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("${visible.size} channels", color = muted, fontSize = 13.sp)
        if (favorites && visible.isEmpty()) Text("Star channels in Live TV to save them here.", color = muted)
        Spacer(Modifier.height(6.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp),
            state = channelListState, modifier = Modifier.weight(1f)) {
            items(visible, key = { it.id }) { channel ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FocusSurface(Modifier.weight(1f).height(70.dp), selected = nowPlaying?.id == channel.id,
                        fill = Color(0xFF111C30), onClick = { onPlay(channel) }) {
                        Row(Modifier.fillMaxSize().padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Logo(channel, Modifier.size(52.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(channel.name, color = Color.White, fontSize = 16.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(epg?.nowOn(channel, guideTime)?.title ?: channel.group, color = muted, fontSize = 12.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    FocusSurface(Modifier.width(52.dp).height(70.dp), fill = Color(0xCC071122), onClick = { onFavorite(channel) }) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(if (channel.favorite) "★" else "☆", color = accent, fontSize = 24.sp)
                        }
                    }
                }
            }
        }
    }
}
