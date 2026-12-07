package dev.personaliptv

import android.Manifest
import android.app.PictureInPictureParams
import android.app.PendingIntent
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.provider.Settings
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.compose.material3.Button as MobileButton
import androidx.compose.material3.MaterialTheme as MobileMaterialTheme
import androidx.compose.material3.Text as MobileText
import androidx.compose.material3.darkColorScheme
import androidx.tv.material3.Button as TvButton
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.Text as TvText
import dev.personaliptv.data.AppDatabase
import dev.personaliptv.data.CatalogSource
import dev.personaliptv.data.EpgGuide
import dev.personaliptv.data.EpgLoadException
import dev.personaliptv.data.EpgSource
import dev.personaliptv.data.Channel
import dev.personaliptv.data.FavoriteNavigator
import dev.personaliptv.data.LiveMatch
import dev.personaliptv.data.MatchBroadcast
import dev.personaliptv.data.MatchPhase
import dev.personaliptv.data.PlaylistCatalog
import dev.personaliptv.data.PlaylistRefreshJob
import dev.personaliptv.data.Recording
import dev.personaliptv.data.SportsClient
import dev.personaliptv.data.SportsGame
import dev.personaliptv.data.SportsMatcher
import dev.personaliptv.data.SportsNavigator
import dev.personaliptv.data.XtreamSource
import dev.personaliptv.data.VideoResolution
import dev.personaliptv.dvr.RecordingRuntime
import dev.personaliptv.dvr.RecordingService
import dev.personaliptv.dvr.RecordingStorage
import java.text.DateFormat
import java.util.Date
import java.io.File
import java.util.UUID
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

private val LocalIsTv = staticCompositionLocalOf { true }

private enum class ViewingMode(val label: String) { TV("TV"), PHONE("Phone") }

@Composable
private fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (LocalIsTv.current) TvButton(onClick = onClick, modifier = modifier, enabled = enabled) { content() }
    else MobileButton(onClick = onClick, modifier = modifier, enabled = enabled) { content() }
}

@Composable
private fun Text(text: String, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
                 maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip,
                 modifier: Modifier = Modifier) {
    if (LocalIsTv.current) TvText(text, modifier = modifier, color = color, fontSize = fontSize, maxLines = maxLines, overflow = overflow)
    else MobileText(text, modifier = modifier, color = color, fontSize = fontSize, maxLines = maxLines, overflow = overflow)
}

@Composable
private fun PlayerAction(icon: String, label: String, modifier: Modifier = Modifier, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier.onFocusChanged { state -> focused = state.isFocused; if (state.isFocused) onFocus() }
            .border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFF89E7E4) else Color(0x775D829D), shape)
            .clip(shape)
            .background(if (focused) Color(0xFF285C70) else Color(0xCC102132))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, color = if (focused) Color(0xFF94F0E9) else Color.White, fontSize = 18.sp)
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

class MainActivity : ComponentActivity() {
    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_PREVIOUS -> changeChannel(-1)
                ACTION_PIP_NEXT -> changeChannel(1)
                ACTION_PIP_RECORD -> selectedChannel?.let {
                    if (RecordingRuntime.channelId == it.id) stopRecording() else startRecording(it)
                    refreshPictureInPicture()
                }
                ACTION_PIP_FULLSCREEN -> {
                    val reopen = Intent(this@MainActivity, MainActivity::class.java)
                        .setAction(ACTION_PIP_FULLSCREEN)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    startActivity(reopen)
                }
            }
        }
    }
    private var pipReceiverRegistered = false
    private val pipActions = listOf(ACTION_PIP_PREVIOUS, ACTION_PIP_NEXT, ACTION_PIP_RECORD, ACTION_PIP_FULLSCREEN)

    companion object {
        private const val ACTION_PIP_PREVIOUS = "dev.personaliptv.action.PIP_PREVIOUS"
        private const val ACTION_PIP_NEXT = "dev.personaliptv.action.PIP_NEXT"
        private const val ACTION_PIP_RECORD = "dev.personaliptv.action.PIP_RECORD"
        private const val ACTION_PIP_FULLSCREEN = "dev.personaliptv.action.PIP_FULLSCREEN"
    }
    private lateinit var db: AppDatabase
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var channels by mutableStateOf<List<Channel>>(emptyList())
    private var recordings by mutableStateOf<List<Recording>>(emptyList())
    private var screen by mutableStateOf("Home")
    private var selectedChannel by mutableStateOf<Channel?>(null)
    private var previewChannel by mutableStateOf<Channel?>(null)
    private var selectedRecording by mutableStateOf<Recording?>(null)
    private var sourceInput by mutableStateOf("")
    private var xtreamServer by mutableStateOf("")
    private var xtreamUsername by mutableStateOf("")
    private var xtreamPassword by mutableStateOf("")
    private var playlistName by mutableStateOf("")
    private var query by mutableStateOf("")
    private var group by mutableStateOf("All")
    private var fullScreen by mutableStateOf(false)
    private var viewingMode by mutableStateOf(ViewingMode.PHONE)
    private var guideOpen by mutableStateOf(false)
    private var epgGuide by mutableStateOf<EpgGuide?>(null)
    private var epgLoading by mutableStateOf(false)
    private var epgStatus by mutableStateOf("")
    private var epgInput by mutableStateOf("")
    private var epgGeneration = 0
    private var epgLastAttempt = 0L
    private var epgRequest: Triple<CatalogSource?, String, Set<String>>? = null
    private var floating by mutableStateOf(false)
    private var secondChannel by mutableStateOf<Channel?>(null)
    private var choosingSecondChannel by mutableStateOf(false)
    private var secondAudio by mutableStateOf(false)
    private var showDiagnostics by mutableStateOf(false)
    private var showLogs by mutableStateOf(false)
    private var bufferPreset by mutableStateOf(BufferPreset.BALANCED)
    private var autoReconnect by mutableStateOf(true)
    private var logs by mutableStateOf<List<String>>(emptyList())
    private var availableUpdate by mutableStateOf<AppUpdate?>(null)
    private var updateStatus by mutableStateOf("")
    private var updateChecking by mutableStateOf(false)
    private var updateDownloading by mutableStateOf(false)
    private var downloadedUpdate by mutableStateOf<File?>(null)
    private val sportsClient = SportsClient()
    private var sportsMatches by mutableStateOf<List<LiveMatch>>(emptyList())
    private var sportsGames by mutableStateOf<List<SportsGame>>(emptyList())
    private var sportsAliases by mutableStateOf<Map<String, Set<String>>>(emptyMap())
    private var sportsSelectedId by mutableStateOf<String?>(null)
    private var sportsPlaybackChannels by mutableStateOf<List<Channel>>(emptyList())
    private var sportsCompetitionId by mutableStateOf<String?>(null)
    private var sportsWatchableOnly by mutableStateOf(false)
    private var sportsLoading by mutableStateOf(false)
    private var sportsWatchableLoading by mutableStateOf(false)
    private var sportsError by mutableStateOf("")
    private var sportsWarning by mutableStateOf("")
    private var sportsFetchedAt by mutableStateOf(0L)
    private var sportsListingLoadingId by mutableStateOf<String?>(null)
    private val sportsListingAttempts = mutableMapOf<String, Long>()
    private val sportsListingInFlight = mutableSetOf<String>()
    private var sportsListings = emptyMap<String, List<MatchBroadcast>>()
    private var observedResolutions by mutableStateOf<Map<String, VideoResolution>>(emptyMap())
    private var sportsGeneration = 0
    private var message by mutableStateOf("")
    private var loading by mutableStateOf(false)
    private var waitingForRelay by mutableStateOf(false)
    private var confirmDelete by mutableStateOf<Recording?>(null)
    private var activePlayer: ExoPlayer? = null
    private var previewPlayer: ExoPlayer? = null
    private var secondPlayer: ExoPlayer? = null
    private var pendingRecord: Channel? = null
    private var playbackSessionId = UUID.randomUUID().toString()
    private var listGeneration = 0
    private var lastPlaylistRefresh by mutableStateOf(0L)
    private var lastPlaylistFailure by mutableStateOf(0L)
    private var savedRemotePlaylist by mutableStateOf(false)
    private val playlistChanges = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == PlaylistCatalog.LAST_SUCCESS || key == PlaylistCatalog.LAST_FAILURE) {
            updatePlaylistStatus()
            if (key == PlaylistCatalog.LAST_SUCCESS) refreshLists()
        }
    }

    private val pickPlaylist = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                .onSuccess { importPlaylist(uri.toString()) }
                .onFailure { message = "This file provider cannot keep playlist access" }
        }
    }
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                .onSuccess {
                    prefs.edit().putString("tree", uri.toString()).apply()
                    message = "Recording folder selected"
                }.onFailure { message = "This folder provider cannot keep write access" }
        }
    }
    private val requestNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val channel = pendingRecord
        pendingRecord = null
        if (granted && channel != null) startRecording(channel)
        else message = "Notification permission is required to show recording status"
    }

    private val footballOnly get() = intent.getBooleanExtra("open_football", false)
    private val aplSettingsOnly get() = intent.getBooleanExtra("open_settings", false) || intent.getBooleanExtra("open_updates", false)
    private var aplFootballChannels = emptyList<Channel>()
    private val updatesOnly get() = intent.getBooleanExtra("open_updates", false)
    private val settingsOnly get() = intent.getBooleanExtra("open_settings", false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter().apply { pipActions.forEach(::addAction) }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pipReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(pipReceiver, filter)
        pipReceiverRegistered = true
        if (savedInstanceState == null && intent.action == Intent.ACTION_MAIN) {
            startActivity(Intent(this, com.knikt.apltv.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
            return
        }
        val isTv = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
        if (settingsOnly || updatesOnly) screen = "Settings"
        if (footballOnly) {
            screen = "Sports"
            aplFootballChannels = AplCatalogMigration.takeFootballChannels()
        }
        db = AppDatabase(this)
        if (RecordingRuntime.channelId == null) db.reconcile()
        sourceInput = prefs.getString("playlist", "").orEmpty()
        xtreamServer = prefs.getString("xtream_server", "").orEmpty()
        xtreamUsername = prefs.getString("xtream_username", "").orEmpty()
        xtreamPassword = prefs.getString("xtream_password", "").orEmpty()
        playlistName = prefs.getString("profile_name", "").orEmpty()
        epgInput = prefs.getString("epg_url", "").orEmpty()
        bufferPreset = BufferPreset.from(prefs.getString("buffer_preset", null))
        autoReconnect = prefs.getBoolean("auto_reconnect", true)
        prefs.edit().remove("sports_api_key").apply()
        sportsAliases = runCatching {
            val saved = JSONObject(prefs.getString("sports_aliases", "{}").orEmpty())
            saved.keys().asSequence().take(1000).associateWith { key ->
                val array = saved.optJSONArray(key) ?: JSONArray()
                (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet()
            }
        }.getOrDefault(emptyMap())
        observedResolutions = runCatching {
            val saved = JSONObject(prefs.getString("video_resolutions", "{}").orEmpty())
            saved.keys().asSequence().take(800).mapNotNull { id ->
                val value = saved.optJSONArray(id) ?: return@mapNotNull null
                val resolution = VideoResolution(value.optInt(0), value.optInt(1))
                if (resolution.valid) id to resolution else null
            }.toMap()
        }.getOrDefault(emptyMap())
        logs = runCatching {
            val saved = JSONArray(prefs.getString("playback_log", "[]"))
            (0 until saved.length()).map { saved.getString(it) }
        }.getOrDefault(emptyList())
        refreshLists()
        logEvent("App started")
        val defaultMode = if (isTv) ViewingMode.TV else ViewingMode.PHONE
        viewingMode = ViewingMode.entries.firstOrNull { it.name == prefs.getString("viewing_mode", null) } ?: defaultMode
        setContent {
            CompositionLocalProvider(LocalIsTv provides isTv, LocalBufferPreset provides bufferPreset,
                LocalVideoResolutionObserver provides ::rememberVideoResolution, LocalEpgGuide provides epgGuide) {
                val content: @Composable () -> Unit = {
                    if (settingsOnly || updatesOnly) {
                        Column(Modifier.fillMaxSize().background(Color(0xFF060B1C))
                            .safeDrawingPadding().padding(20.dp)) {
                            Button(onClick = { finish() }) { Text("‹ Back") }
                            if (updatesOnly) UpdateSettingsCard() else SettingsScreen()
                        }
                    } else AppScreen()
                }
                if (isTv) TvMaterialTheme { content() }
                else MobileMaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF65D6D1))) { content() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::db.isInitialized) return
        refreshLists()
        updatePlaylistStatus()
        PlaylistRefreshJob.schedule(this)
        if (updatesOnly && downloadedUpdate == null) checkForUpdates()
        else if (System.currentTimeMillis() - prefs.getLong("last_update_check", 0L) > 6 * 60 * 60 * 1000L)
            checkForUpdates(silent = true)
    }

    override fun onStart() {
        super.onStart()
        prefs.registerOnSharedPreferenceChangeListener(playlistChanges)
    }

    override fun onDestroy() {
        if (pipReceiverRegistered) {
            runCatching { unregisterReceiver(pipReceiver) }
            pipReceiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onStop() {
        // A visible picture-in-picture activity remains started even after it loses focus.
        stopViewing()
        prefs.unregisterOnSharedPreferenceChangeListener(playlistChanges)
        super.onStop()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && canFloatLivePlayback()) {
            runCatching { enterPictureInPictureMode(pictureInPictureParams()) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_PIP_FULLSCREEN) {
            floating = false
            screen = "Live TV"
            fullScreen = true
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        floating = isInPictureInPictureMode
        if (floating) {
            guideOpen = false
            choosingSecondChannel = false
            secondPlayer?.stop()
            selectSecondAudio(false)
        }
    }

    private fun supportsFloatingPlayback() =
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun canFloatLivePlayback() =
        viewingMode == ViewingMode.PHONE && selectedChannel != null && activePlayer != null &&
            !choosingSecondChannel && supportsFloatingPlayback()

    private fun pictureInPictureParams() = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9)).apply {
            if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(canFloatLivePlayback())
            if (Build.VERSION.SDK_INT >= 26 && selectedChannel != null) {
                val context = this@MainActivity
                fun action(action: String, icon: Int, label: String, requestCode: Int) = RemoteAction(
                    Icon.createWithResource(context, icon), label, label,
                    PendingIntent.getBroadcast(context, requestCode, Intent(action).setPackage(packageName),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                )
                setActions(listOf(
                    action(ACTION_PIP_PREVIOUS, android.R.drawable.ic_media_previous, "Previous", 2101),
                    action(ACTION_PIP_NEXT, android.R.drawable.ic_media_next, "Next", 2102),
                    action(ACTION_PIP_RECORD, if (RecordingRuntime.channelId == selectedChannel?.id) android.R.drawable.ic_media_pause else android.R.drawable.ic_menu_save,
                        if (RecordingRuntime.channelId == selectedChannel?.id) "Stop recording" else "Record", 2103),
                    action(ACTION_PIP_FULLSCREEN, android.R.drawable.ic_menu_view, "Full screen", 2104)
                ))
            }
        }.build()

    private fun refreshPictureInPicture() {
        if (Build.VERSION.SDK_INT >= 31 && supportsFloatingPlayback()) {
            runCatching { setPictureInPictureParams(pictureInPictureParams()) }
        }
    }

    private fun stopPreview() {
        previewPlayer?.stop()
        previewChannel = null
    }

    private fun selectSecondAudio(enabled: Boolean) {
        secondAudio = enabled
        if (enabled) {
            activePlayer?.volume = 0f
            secondPlayer?.volume = 1f
        } else {
            secondPlayer?.volume = 0f
            activePlayer?.volume = 1f
        }
    }

    private fun closeSecondChannel() {
        secondPlayer?.stop()
        secondChannel = null
        choosingSecondChannel = false
        selectSecondAudio(false)
    }

    private fun stopViewing() {
        val player = activePlayer
        activePlayer = null
        player?.stop()
        stopPreview()
        closeSecondChannel()
        selectedChannel = null
        selectedRecording = null
        sportsPlaybackChannels = emptyList()
        fullScreen = false
        waitingForRelay = false
        showDiagnostics = false
        refreshPictureInPicture()
    }

    private fun checkForUpdates(silent: Boolean = false) {
        if (updateChecking || updateDownloading) return
        updateChecking = true
        if (!silent) updateStatus = "Checking for updates…"
        prefs.edit().putLong("last_update_check", System.currentTimeMillis()).apply()
        Thread {
            val result = runCatching { UpdateClient.check(BuildConfig.UPDATE_MANIFEST_URL, packageName, BuildConfig.VERSION_CODE.toLong()) }
            runOnUiThread {
                updateChecking = false
                result.onSuccess { update ->
                    availableUpdate = update
                    updateStatus = if (update == null) "You have the latest version" else "Version ${update.versionName} is available"
                }.onFailure { if (!silent) updateStatus = "Could not check the update server" }
            }
        }.start()
    }

    private fun downloadUpdate() {
        val update = availableUpdate ?: return
        if (updateDownloading) return
        updateDownloading = true
        downloadedUpdate = null
        updateStatus = "Downloading update…"
        Thread {
            val onProgress: (Int) -> Unit = { percent ->
                runOnUiThread { updateStatus = "Downloading update… $percent%" }
            }
            val onStage: (UpdateStage) -> Unit = { stage ->
                if (stage != UpdateStage.DOWNLOADING) runOnUiThread {
                    updateStatus = when (stage) {
                        UpdateStage.CONNECTING -> "Connecting to update download…"
                        UpdateStage.VERIFYING_SIZE -> "Checking APK size…"
                        UpdateStage.VERIFYING_CHECKSUM -> "Checking APK checksum…"
                        UpdateStage.VERIFYING_PACKAGE -> "Checking APK signature…"
                        UpdateStage.SAVING -> "Saving verified APK…"
                        else -> updateStatus
                    }
                }
            }
            var result = runCatching { UpdateClient.download(this, update, onProgress, onStage) }
            val firstFailure = result.exceptionOrNull() as? UpdateDownloadException
            if (firstFailure?.stage == UpdateStage.CONNECTING || firstFailure?.stage == UpdateStage.DOWNLOADING) {
                runOnUiThread { updateStatus = "Download interrupted; retrying once…" }
                Thread.sleep(1_000)
                result = runCatching { UpdateClient.download(this, update, onProgress, onStage) }
            }
            runOnUiThread {
                updateDownloading = false
                result.onSuccess {
                    downloadedUpdate = it
                    updateStatus = "Update verified. Android will ask you to install it."
                    installDownloadedUpdate()
                }.onFailure { error ->
                    val failure = error as? UpdateDownloadException
                    updateStatus = failure?.stage?.failureMessage ?: "Update failed. Try again or download the APK from GitHub."
                    if (failure != null) logEvent("Update failed: ${failure.stage.name}")
                }
            }
        }.start()
    }

    private fun installDownloadedUpdate() {
        val file = downloadedUpdate?.takeIf { it.exists() } ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            updateStatus = "Allow installs from this app, then tap Install downloaded update."
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) }
                .onFailure { updateStatus = "Open Android settings and allow installs from Personal IPTV" }
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { updateStatus = "Could not open Android's package installer" }
    }

    private fun logEvent(event: String, sessionId: String = playbackSessionId, preset: BufferPreset = bufferPreset,
                         playback: PlaybackLogContext? = null) {
        // Callers pass only fixed labels or Media3 error codes. Never store stream URLs or exception messages.
        val entry = "${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date())}  $event"
        logs = (logs + entry).takeLast(200)
        prefs.edit().putString("playback_log", JSONArray(logs).toString()).apply()
        runCatching { PlaybackTelemetry.send(event, sessionId, preset, playback) }
    }

    private fun updateImmersiveMode(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun updatePlaylistStatus() {
        lastPlaylistRefresh = prefs.getLong(PlaylistCatalog.LAST_SUCCESS, 0)
        lastPlaylistFailure = prefs.getLong(PlaylistCatalog.LAST_FAILURE, 0)
        savedRemotePlaylist = PlaylistCatalog.isRemote(PlaylistCatalog.savedSource(prefs))
    }

    private fun refreshLists() {
        val generation = ++listGeneration
        Thread {
            val savedChannels = db.channels()
            val loadedChannels = if (footballOnly && aplFootballChannels.isNotEmpty())
                (savedChannels + aplFootballChannels).distinctBy { it.url } else savedChannels
            val loadedRecordings = db.recordings()
            runOnUiThread {
                if (generation != listGeneration || isDestroyed) return@runOnUiThread
                if (channels != loadedChannels) {
                    channels = loadedChannels
                    rematchCurrentSports()
                }
                refreshEpg()
                recordings = loadedRecordings
                if (loadedChannels.isEmpty() && screen == "Home") screen = "Login"
            }
        }.start()
    }

    private fun openEpg() {
        guideOpen = true
        refreshEpg()
    }

    private fun refreshEpg(force: Boolean = false) {
        if (channels.isEmpty()) {
            if (guideOpen) epgStatus = "Import a channel playlist to use the guide."
            return
        }
        val source = PlaylistCatalog.savedSource(prefs)
        val provider = EpgSource.providerUrl(source)
        val overrideUrl = prefs.getString("epg_url", "").orEmpty().takeIf {
            provider == null || EpgSource.sameProvider(it, provider)
        }.orEmpty()
        val ids = channels.asSequence().map { EpgSource.key(it.tvgId) }.filter(String::isNotEmpty).toSet()
        val request = Triple(source, overrideUrl, ids)
        val previous = epgRequest
        val now = System.currentTimeMillis()
        val fresh = epgGuide?.let { now - it.fetchedAt in 0 until EpgSource.FRESH_MS } == true
        if (request == previous && (epgLoading || (!force && (fresh || now - epgLastAttempt in 0 until 10 * 60_000L)))) return
        if (previous?.first != source || previous?.second != overrideUrl) epgGuide = null
        epgRequest = request
        epgLastAttempt = now
        val generation = ++epgGeneration
        if (ids.isEmpty()) {
            epgGuide = null
            epgLoading = false
            epgStatus = "This playlist has no guide channel IDs."
            return
        }
        epgLoading = true
        epgStatus = "Updating TV guide…"
        val app = applicationContext
        Thread({
            val result = runCatching {
                val urls = if (overrideUrl.isNotBlank()) sequenceOf(overrideUrl)
                    else EpgSource.automaticUrls(app, source, force)
                var failure: EpgLoadException? = null
                for (url in urls) {
                    val key = EpgSource.cacheKey(url, ids)
                    val cached = EpgSource.readCache(app, key)?.takeIf { it.programmes.isNotEmpty() }
                    if (cached != null) {
                        if (!force && System.currentTimeMillis() - cached.fetchedAt in 0 until EpgSource.FRESH_MS) {
                            return@runCatching cached
                        }
                        runOnUiThread { if (epgGeneration == generation && !isDestroyed) epgGuide = cached }
                    }
                    try {
                        val downloaded = EpgSource.fetch(url, ids)
                        if (downloaded.programmes.isEmpty()) {
                            throw EpgLoadException("The guide has no current listings matching this playlist’s channel IDs.", "NO_MATCH")
                        }
                        runCatching { EpgSource.writeCache(app, key, downloaded) }
                        runOnUiThread {
                            if (epgGeneration == generation && !isDestroyed) {
                                logEvent("Guide refresh completed: matched_ids=${downloaded.programmes.size} " +
                                    "programmes=${downloaded.programmes.values.sumOf { it.size }}")
                            }
                        }
                        return@runCatching downloaded
                    } catch (error: Exception) {
                        val diagnostic = guideError(error)
                        failure = when {
                            failure == null || diagnostic.category == "NO_MATCH" -> diagnostic
                            failure.category in setOf("NETWORK", "DNS", "TIMEOUT", "TLS") &&
                                diagnostic.category !in setOf("NETWORK", "DNS", "TIMEOUT", "TLS") -> diagnostic
                            else -> failure
                        }
                    }
                }
                if (failure != null) throw failure
                null
            }
            runOnUiThread {
                if (generation != epgGeneration || isDestroyed) return@runOnUiThread
                epgLoading = false
                result.onSuccess { guide ->
                    epgGuide = guide
                    epgStatus = if (guide == null) "This playlist does not advertise an XMLTV guide on its provider."
                        else "${guide.programmes.size} guide IDs matched"
                }.onFailure {
                    val failure = guideError(it)
                    epgStatus = failure.message.orEmpty() + if (epgGuide != null) " Showing saved listings." else ""
                    logEvent("Guide refresh failed: ${failure.category}")
                }
            }
        }, "xmltv-guide").start()
    }

    private fun guideError(error: Throwable): EpgLoadException = when (error) {
        is EpgLoadException -> error
        is java.net.SocketTimeoutException -> EpgLoadException("The provider guide timed out.", "TIMEOUT")
        is java.net.UnknownHostException -> EpgLoadException("Could not resolve the provider’s guide host.", "DNS")
        is javax.net.ssl.SSLException -> EpgLoadException("Could not establish a secure connection to the guide.", "TLS")
        is java.net.ProtocolException -> EpgLoadException("The provider did not return a valid HTTP response.", "INVALID_HTTP")
        is org.xmlpull.v1.XmlPullParserException -> EpgLoadException("The provider response is not a readable XMLTV guide.", "INVALID_XML")
        else -> EpgLoadException("Could not download the provider’s XMLTV guide.", "NETWORK")
    }

    private fun rematchCurrentSports() {
        val matches = sportsMatches
        if (matches.isEmpty()) return
        val catalog = channels
        val aliases = sportsAliases
        Thread {
            val games = SportsMatcher.resolve(matches, catalog, aliases)
            runOnUiThread {
                if (sportsMatches === matches && channels === catalog && sportsAliases === aliases) sportsGames = games
            }
        }.start()
    }

    private fun rememberVideoResolution(channelId: String, resolution: VideoResolution) {
        if (!resolution.valid || observedResolutions[channelId] == resolution) return
        val updated = (observedResolutions - channelId + (channelId to resolution)).entries.toList().takeLast(800)
        observedResolutions = updated.associate { it.toPair() }
        val saved = JSONObject()
        updated.forEach { (id, value) -> saved.put(id, JSONArray(listOf(value.width, value.height))) }
        prefs.edit().putString("video_resolutions", saved.toString()).apply()
    }

    private fun LiveMatch.withSavedBroadcasts(cache: Map<String, List<MatchBroadcast>>): LiveMatch =
        cache[id]?.let { copy(broadcasts = it, broadcastsAvailable = true) } ?: this

    private fun refreshSports(forceListing: Boolean = false) {
        if (forceListing) sportsSelectedId?.let(sportsListingAttempts::remove)
        if (sportsLoading) return
        sportsLoading = true
        sportsError = ""
        val generation = ++sportsGeneration
        val channelSnapshot = channels
        val aliasSnapshot = sportsAliases
        val listingSnapshot = sportsListings
        Thread {
            val result = runCatching {
                val feed = sportsClient.fetch()
                feed to SportsMatcher.resolve(feed.matches.map { it.withSavedBroadcasts(listingSnapshot) },
                    channelSnapshot, aliasSnapshot)
            }
            runOnUiThread {
                if (generation != sportsGeneration) return@runOnUiThread
                sportsLoading = false
                result.onSuccess { (feed, games) ->
                    val ids = feed.matches.map { it.id }.toSet()
                    val listingsChanged = sportsListings !== listingSnapshot
                    sportsListings = sportsListings.filterKeys { it in ids }
                    sportsListingAttempts.keys.retainAll(ids)
                    sportsMatches = feed.matches.map { it.withSavedBroadcasts(sportsListings) }
                    sportsGames = games
                    sportsWarning = feed.warning
                    sportsFetchedAt = System.currentTimeMillis()
                    if (listingsChanged || channels !== channelSnapshot || sportsAliases !== aliasSnapshot) rematchCurrentSports()
                    if (sportsSelectedId != null && games.none { game -> game.match.id == sportsSelectedId }) {
                        sportsSelectedId = null
                        stopPreview()
                    }
                    sportsSelectedId?.let(::loadSportsListings)
                }.onFailure {
                    sportsError = (it as? java.io.IOException)?.message ?: "Could not load live sports data"
                }
            }
        }.start()
    }

    private fun loadSportsListings(matchId: String) {
        val match = sportsMatches.firstOrNull { it.id == matchId } ?: return
        if (matchId in sportsListingInFlight) {
            sportsListingLoadingId = matchId
            return
        }
        val now = System.currentTimeMillis()
        val retryAfter = if (matchId in sportsListings) 30 * 60_000L else 5 * 60_000L
        if (sportsListingAttempts[matchId]?.let { now - it in 0 until retryAfter } == true) return
        sportsListingAttempts[matchId] = now
        sportsListingInFlight.add(matchId)
        sportsListingLoadingId = matchId
        sportsWarning = ""
        Thread {
            val result = runCatching { sportsClient.enrich(match) }
            runOnUiThread {
                sportsListingInFlight.remove(matchId)
                if (sportsListingLoadingId == matchId) sportsListingLoadingId = null
                if (isDestroyed || sportsMatches.none { it.id == matchId }) return@runOnUiThread
                result.onSuccess { (enriched, warning) ->
                    if (sportsSelectedId == matchId) sportsWarning = warning
                    if (!enriched.broadcastsAvailable) return@onSuccess
                    sportsListings = sportsListings + (matchId to enriched.broadcasts)
                    sportsMatches = sportsMatches.map { if (it.id == matchId) it.withSavedBroadcasts(sportsListings) else it }
                    rematchCurrentSports()
                }.onFailure {
                    if (sportsSelectedId == matchId) sportsWarning = "Could not refresh the international listings for this match"
                }
            }
        }.start()
    }

    private fun loadWatchableSports() {
        if (sportsWatchableLoading) return
        val now = System.currentTimeMillis()
        val competition = sportsCompetitionId
        val pending = sportsMatches.asSequence()
            .filter { competition == null || it.competition.id == competition }
            .filter { it.id !in sportsListings && it.id !in sportsListingInFlight }
            .filter { match -> sportsListingAttempts[match.id]?.let { now - it >= 5 * 60_000L } ?: true }
            .sortedBy { it.phase.ordinal }
            .take(32).toList()
        if (pending.isEmpty()) return
        val ids = pending.map { it.id }
        ids.forEach { sportsListingAttempts[it] = now }
        sportsListingInFlight.addAll(ids)
        sportsWatchableLoading = true
        Thread {
            val listings = runCatching { sportsClient.loadListings(pending) }.getOrDefault(emptyMap())
            runOnUiThread {
                sportsListingInFlight.removeAll(ids.toSet())
                if (sportsListingLoadingId in ids) sportsListingLoadingId = null
                sportsWatchableLoading = false
                if (isDestroyed) return@runOnUiThread
                val activeIds = sportsMatches.mapTo(mutableSetOf()) { it.id }
                sportsListings = sportsListings + listings.filterKeys { it in activeIds }
                sportsMatches = sportsMatches.map { it.withSavedBroadcasts(sportsListings) }
                rematchCurrentSports()
            }
        }.start()
    }

    private fun updateSportsAlias(broadcast: MatchBroadcast, channel: Channel, add: Boolean) {
        val key = SportsMatcher.broadcastKey(broadcast)
        val values = sportsAliases[key].orEmpty().let { if (add) it + channel.id else it - channel.id }
        sportsAliases = if (values.isEmpty()) sportsAliases - key else sportsAliases + (key to values)
        val saved = JSONObject()
        sportsAliases.forEach { (name, ids) -> saved.put(name, JSONArray(ids.toList())) }
        prefs.edit().putString("sports_aliases", saved.toString()).apply()
        val matches = sportsMatches
        val channelSnapshot = channels
        val aliases = sportsAliases
        Thread {
            val resolved = SportsMatcher.resolve(matches, channelSnapshot, aliases)
            runOnUiThread { if (sportsAliases === aliases && sportsMatches === matches) sportsGames = resolved }
        }.start()
    }

    private fun importPlaylist(source: String) = importCatalog(CatalogSource.Playlist(source))

    private fun importXtream() {
        if (loading) return
        val login = runCatching { XtreamSource.Login(xtreamServer, xtreamUsername, xtreamPassword).normalized() }
            .getOrElse { message = it.message ?: "Invalid server or login"; return }
        importCatalog(CatalogSource.Server(login))
    }

    private fun importCatalog(source: CatalogSource) {
        if (loading) return
        loading = true
        message = "Importing live channels…"
        val name = playlistName.ifBlank { "My Playlist" }
        Thread {
            val result = runCatching { PlaylistCatalog.importSource(applicationContext, db, source, name) }
            if (result.isSuccess) PlaylistRefreshJob.schedule(applicationContext)
            runOnUiThread {
                loading = false
                result.onSuccess {
                    when (source) {
                        is CatalogSource.Playlist -> sourceInput = source.address
                        is CatalogSource.Server -> {
                            sourceInput = ""
                            xtreamServer = source.login.server
                        }
                    }
                    updatePlaylistStatus()
                    message = "Imported $it live channels"
                    refreshLists()
                    screen = "Live TV"
                }.onFailure {
                    message = if (it is java.io.IOException) "Source download or read failed"
                        else it.message?.replace(Regex("https?://\\S+"), "[source]") ?: "Playlist import failed"
                }
            }
        }.start()
    }

    private fun startRecording(channel: Channel) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingRecord = channel
            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val tree = prefs.getString("tree", null)
        if (tree == null) { message = "Select a recording folder in Settings"; return }
        if (RecordingRuntime.channelId != null) { message = "Stop the current recording first"; return }
        if (channel.url.substringBefore('?').endsWith(".m3u8", true)) {
            message = "HLS recording is not supported yet; direct MPEG-TS only"
            return
        }
        closeSecondChannel()
        activePlayer?.stop()
        activePlayer?.clearMediaItems()
        waitingForRelay = true
        RecordingRuntime.status = "Starting recording"
        val intent = Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_START)
            .putExtra(RecordingService.EXTRA_ID, channel.id)
            .putExtra(RecordingService.EXTRA_NAME, channel.name)
            .putExtra(RecordingService.EXTRA_URL, channel.url)
            .putExtra(RecordingService.EXTRA_TREE, tree)
            .putExtra(RecordingService.EXTRA_HEADERS, HashMap(channel.headers))
        try { startForegroundService(intent) } catch (e: Exception) {
            waitingForRelay = false
            message = e.message ?: "Could not start recorder"
        }
    }

    private fun stopRecording() {
        startService(Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_STOP))
        message = "Stopping recording…"
    }

    @Composable
    private fun AppScreen() {
        val isTv = LocalIsTv.current
        val compact = !isTv && LocalConfiguration.current.screenWidthDp < 600
        val activeId = RecordingRuntime.channelId
        val relayUrl = RecordingRuntime.relayUrl
        val recordingStatus = RecordingRuntime.status
        DisposableEffect(fullScreen) {
            updateImmersiveMode(fullScreen)
            onDispose { if (fullScreen) updateImmersiveMode(false) }
        }
        LaunchedEffect(recordingStatus) {
            if (recordingStatus == "Idle" || (recordingStatus != "Starting recording" && !recordingStatus.startsWith("Recording "))) {
                refreshLists()
            }
            if (waitingForRelay && recordingStatus != "Starting recording" && activeId == null) {
                waitingForRelay = false
                if (recordingStatus != "Idle") message = recordingStatus
            } else if (recordingStatus != "Idle" && recordingStatus != "Starting recording" && !recordingStatus.startsWith("Recording ")) {
                message = recordingStatus
            }
        }
        LaunchedEffect(screen, selectedChannel) {
            if (screen == "Sports" && selectedChannel == null) {
                while (true) {
                    val now = System.currentTimeMillis()
                    val liveOrStarting = sportsMatches.any { it.phase == MatchPhase.LIVE ||
                        (it.phase == MatchPhase.UPCOMING && (it.kickoff ?: Long.MAX_VALUE) <= now + 60_000L) }
                    val interval = if (liveOrStarting) 60_000L else 5 * 60_000L
                    if (now - sportsFetchedAt >= interval) refreshSports()
                    delay(30_000)
                }
            }
        }
        LaunchedEffect(viewingMode, choosingSecondChannel) { refreshPictureInPicture() }
        LaunchedEffect(screen, sportsWatchableOnly, sportsCompetitionId, sportsFetchedAt, sportsWatchableLoading) {
            if (screen == "Sports" && sportsWatchableOnly && !sportsWatchableLoading) loadWatchableSports()
        }
        BackHandler(!floating && (fullScreen || selectedChannel != null || selectedRecording != null || confirmDelete != null || screen != "Home")) {
            when {
                secondChannel != null -> closeSecondChannel()
                fullScreen -> fullScreen = false
                confirmDelete != null -> confirmDelete = null
                selectedChannel != null || selectedRecording != null -> stopViewing()
                footballOnly -> {
                    stopPreview()
                    if (screen == "Settings") screen = "Sports" else finish()
                }
                aplSettingsOnly -> finish()
                else -> { stopPreview(); screen = "Home" }
            }
        }
        val destinations = listOf("Home", "Live TV", "Favorites", "Sports", "Recordings", "Settings")
        val browsing = selectedChannel == null && selectedRecording == null
        val footballInsets = if (footballOnly && !fullScreen) Modifier.safeDrawingPadding() else Modifier
        Column(Modifier.fillMaxSize().background(Color(0xFF060B1C)).then(footballInsets)
            .padding(if (fullScreen || selectedChannel != null || screen == "Home" || screen == "Login" || (isTv && browsing && (screen == "Live TV" || screen == "Favorites"))) 0.dp else if (compact) 10.dp else 20.dp)) {
                if (!fullScreen && selectedChannel == null && (selectedRecording != null ||
                    screen == "Recordings" || screen == "Settings" || footballOnly || (!isTv && screen != "Home"))) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (footballOnly && browsing) Button(onClick = {
                            stopPreview()
                            if (screen == "Settings") screen = "Sports" else finish()
                        }) { Text(if (screen == "Settings") "‹ Football" else "‹ Sports") }
                        else if (aplSettingsOnly && browsing) Button(onClick = { finish() }) { Text("‹ APL TV") }
                        else if (isTv && browsing) Button(onClick = { screen = "Home" }) { Text("‹ Home") }
                        Text(if (browsing && footballOnly && screen == "Sports") "Football" else if (browsing) screen else "Now playing", color = Color.White, fontSize = if (compact) 22.sp else 28.sp)
                        Spacer(Modifier.weight(1f))
                        if (activeId != null && !isTv) Button(onClick = { stopRecording() }) { Text("● REC") }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (message.isNotBlank()) Text(message, color = Color(0xFFFFD166), fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                }
                Column(Modifier.weight(1f)) {
                when {
                screen == "Login" && browsing -> SmartersLoginScreen(isTv, playlistName, { playlistName = it },
                    xtreamServer, { xtreamServer = it }, xtreamUsername, { xtreamUsername = it },
                    xtreamPassword, { xtreamPassword = it }, sourceInput, { sourceInput = it }, loading, message,
                    onAddUser = { importXtream() }, onImportUrl = { importPlaylist(sourceInput.trim()) },
                    onPickFile = { pickPlaylist.launch(arrayOf("*/*")) })
                selectedRecording != null -> {
                    val record = selectedRecording!!
                    val index = remember(record.id) {
                        runCatching { RecordingStorage.folder(this@MainActivity, record)?.findFile("index.m3u8") }.getOrNull()
                    }
                    if (index == null) Text("Recording media is unavailable. Reconnect the storage device.", color = Color.White)
                    else PlayerScreen(index.uri.toString(), emptyMap(), true, record.channelName, compact, fullScreen, ::stopViewing)
                }
                selectedChannel != null -> {
                    val channel = selectedChannel!!
                    val playRelay = activeId == channel.id || waitingForRelay
                    val uri = if (playRelay) relayUrl.orEmpty() else channel.url
                    PlayerScreen(uri, if (playRelay) emptyMap() else channel.headers, false, channel.name, compact,
                        fullScreen, ::stopViewing, channel)
                }
                screen == "Home" -> SmartersDashboard(isTv, playlistName.ifBlank { "My Playlist" }, channels.size, channels.count { it.favorite }, recordings.size,
                    updateVersion = availableUpdate?.versionName, onUpdate = { screen = "Settings" },
                    onLive = { screen = "Live TV"; group = "All" },
                    onFavorites = { screen = "Favorites"; group = "All" },
                    onSports = { screen = "Sports"; sportsSelectedId = null; previewChannel = null; refreshSports() },
                    onGuide = ::openEpg,
                    onRecordings = { screen = "Recordings"; refreshLists() },
                    onSettings = { screen = "Settings" })
                screen == "Live TV" || screen == "Favorites" -> LiveList(screen == "Favorites")
                screen == "Sports" -> SportsScreen(isTv, sportsGames, channels, sportsSelectedId, observedResolutions,
                    sportsCompetitionId, sportsWatchableOnly,
                    previewChannel, previewChannel?.let { selected ->
                        when (RecordingRuntime.channelId) {
                            null -> selected.url
                            selected.id -> RecordingRuntime.relayUrl
                            else -> null
                        }
                    }, sportsLoading, sportsWatchableOnly && sportsWatchableLoading, sportsListingLoadingId,
                    sportsError, sportsWarning, sportsFetchedAt,
                    onSelect = { sportsSelectedId = it; previewChannel = null; loadSportsListings(it) },
                    onCompetition = { sportsCompetitionId = it; previewChannel = null },
                    onWatchableOnly = { sportsWatchableOnly = it; previewChannel = null },
                    onChannel = { if (isTv) previewChannel = it else openSportsChannel(it) },
                    onMap = { broadcast, channel -> updateSportsAlias(broadcast, channel, true) },
                    onUnmap = { broadcast, channel -> updateSportsAlias(broadcast, channel, false) },
                    onExpand = { previewChannel?.let(::openSportsChannel) },
                    onPreviewPlayer = { previewPlayer = it }, onRefresh = { refreshSports(forceListing = true) },
                    onSettings = { screen = "Settings" }, onHome = { stopPreview(); if (footballOnly) finish() else screen = "Home" },
                    standaloneFootball = footballOnly)
                screen == "Recordings" -> RecordingList()
                else -> SettingsScreen()
                }
                }
                if (!footballOnly && !floating && !isTv && browsing && !fullScreen && screen != "Login") {
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(destinations) { tab -> Button(onClick = { screen = tab; group = "All"; if (tab == "Recordings") refreshLists(); if (tab == "Sports") { sportsSelectedId = null; previewChannel = null; refreshSports() } }, modifier = Modifier.width(76.dp)) {
                            Text(when (tab) { "Home" -> "⌂"; "Live TV" -> "Live"; "Favorites" -> "★"; "Sports" -> "⚽"; "Recordings" -> "DVR"; else -> "⚙" }, fontSize = 12.sp)
                        } }
                    }
                }
        }
        if (guideOpen && !floating) {
            Dialog(onDismissRequest = { guideOpen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                EpgScreen(isTv, channels, epgGuide, selectedChannel ?: previewChannel, epgLoading, epgStatus,
                    onRefresh = { refreshEpg(force = true) },
                    onSettings = { guideOpen = false; stopViewing(); screen = "Settings" },
                    onClose = { guideOpen = false },
                    onWatch = { channel ->
                        guideOpen = false
                        if (selectedChannel?.id == channel.id) fullScreen = true
                        else openChannel(channel)
                    })
            }
        }
    }

    private fun changeChannel(direction: Int) {
        val current = selectedChannel ?: return
        val matchChannels = sportsPlaybackChannels
        val next = if (matchChannels.isNotEmpty()) SportsNavigator.next(matchChannels, current.id, direction)
            else FavoriteNavigator.next(channels, current.id, direction)
        if (next == null) {
            Toast.makeText(this, "Add a favorite channel to use Previous and Next", Toast.LENGTH_SHORT).show()
            return
        }
        openChannel(next, fullScreen, if (matchChannels.isNotEmpty()) matchChannels else null)
    }

    private fun openSportsChannel(channel: Channel) {
        val game = sportsGames.firstOrNull { it.match.id == sportsSelectedId }
        val matchChannels = game?.let { selected ->
            (selected.byQuality(selected.confirmedChannels, observedResolutions) +
                selected.byQuality(selected.possibleChannels, observedResolutions)).map { it.channel }
        }.orEmpty().ifEmpty { listOf(channel) }
        openChannel(channel, true, matchChannels)
    }

    private fun openChannel(channel: Channel, immersive: Boolean = true, matchChannels: List<Channel>? = null) {
        if (RecordingRuntime.channelId != null && RecordingRuntime.channelId != channel.id) {
            message = "Stop the current recording before changing channels"
            return
        }
        stopPreview()
        if (secondChannel?.let { it.id == channel.id || it.url == channel.url } == true) closeSecondChannel()
        if (selectedChannel?.id != channel.id) playbackSessionId = UUID.randomUUID().toString()
        selectedChannel = channel
        sportsPlaybackChannels = matchChannels.orEmpty()
        waitingForRelay = RecordingRuntime.channelId == channel.id
        fullScreen = immersive
    }

    private fun toggleFavorite(channel: Channel) {
        val newValue = !channel.favorite
        db.favorite(channel.id, newValue)
        channels = channels.map { if (it.id == channel.id) it.copy(favorite = newValue) else it }
        if (previewChannel?.id == channel.id) previewChannel = channel.copy(favorite = newValue)
        if (selectedChannel?.id == channel.id) selectedChannel = channel.copy(favorite = newValue)
        sportsPlaybackChannels = sportsPlaybackChannels.map {
            if (it.id == channel.id) it.copy(favorite = newValue) else it
        }
    }

    @Composable
    private fun LiveList(favorites: Boolean) {
        if (channels.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Import an M3U playlist or server login to get started.", color = Color.White)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { screen = "Settings" }) { Text("Open Settings") }
            }
            return
        }
        if (LocalIsTv.current) SmartersTvGuide(channels, favorites, query, { query = it }, group,
            { group = it; previewChannel = null }, previewChannel, { previewChannel = it },
            previewChannel?.let { selected ->
                when (RecordingRuntime.channelId) {
                    null -> selected.url
                    selected.id -> RecordingRuntime.relayUrl
                    else -> null
                }
            },
            { previewPlayer = it },
            { channel, immersive -> openChannel(channel, immersive) }, { toggleFavorite(it) },
            { stopPreview(); screen = "Home" }, onEpg = ::openEpg)
        else SmartersPhoneGuide(channels, favorites, query, { query = it }, group,
            { group = it }, { openChannel(it, false) }, { toggleFavorite(it) }, onEpg = ::openEpg)
    }

    @Composable
    private fun ColumnScope.RecordingList() {
        val record = confirmDelete
        if (record != null) {
            Text("Delete ${record.channelName} recording?", color = Color.White)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = {
                    val folder = RecordingStorage.folder(this@MainActivity, record)
                    if (folder?.delete() == true) { db.deleteRecording(record.id); refreshLists(); message = "Recording deleted" }
                    else message = "Could not delete recording from storage"
                    confirmDelete = null
                }) { Text("Delete recording") }
                Button(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
            return
        }
        if (recordings.isEmpty()) Text("No recordings yet. Start a recording from a live channel.", color = Color.LightGray)
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(recordings, key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth().background(Color(0xFF14243C), RoundedCornerShape(7.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(item.channelName, color = Color.White, fontSize = 19.sp)
                    Text("${DateFormat.getDateTimeInstance().format(Date(item.startedAt))}  ·  ${item.status}  ·  ${item.bytes / 1_000_000} MB", color = Color.LightGray)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { selectedRecording = item }) { Text("▶ Play") }
                        if (item.status != "RECORDING") Button(onClick = { confirmDelete = item }) { Text("Delete") }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
        Column(Modifier.fillMaxWidth().background(Color(0xFF14243C), RoundedCornerShape(7.dp)).padding(16.dp)) {
            Text(title, color = Color.White, fontSize = 21.sp)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }

    @Composable
    private fun UpdateSettingsCard() {
        SettingsCard("App updates") {
            Text("Installed version ${BuildConfig.VERSION_NAME}", color = Color.LightGray)
            if (updateStatus.isNotBlank()) Text(updateStatus, color = Color(0xFFFFEB91))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { checkForUpdates() }, enabled = !updateChecking && !updateDownloading) { Text("Check for updates") }
                if (availableUpdate != null) Button(onClick = { downloadUpdate() }, enabled = !updateDownloading) { Text("Download and install") }
                availableUpdate?.let { available -> Button(onClick = {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(available.apkUrl))) }
                        .onFailure { updateStatus = "Could not open a browser for the APK" }
                }) { Text("Open APK in browser") } }
                if (downloadedUpdate != null) Button(onClick = { installDownloadedUpdate() }) { Text("Install downloaded update") }
            }
            Text("The app checks when opened. Android may ask you to allow and confirm installation.", color = Color.LightGray)
        }
    }

    @Composable
    private fun SettingsScreen() {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsCard("When you leave the app") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewingMode.entries.forEach { mode ->
                        Button(onClick = {
                            viewingMode = mode
                            prefs.edit().putString("viewing_mode", mode.name).apply()
                        }) { Text(if (viewingMode == mode) "● ${mode.label}" else mode.label) }
                    }
                }
                Text(if (viewingMode == ViewingMode.TV) "Streams stop when you leave the app."
                    else if (supportsFloatingPlayback()) "Live TV floats when you leave. Close the floating window to stop."
                    else "This device does not support a floating window. Streams stop when you leave.",
                    color = Color.LightGray)
            }
            UpdateSettingsCard()
            SettingsCard("Playback") {
            Text("Buffer size · ${bufferPreset.label}", color = Color.LightGray)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BufferPreset.entries.forEach { option -> Button(onClick = {
                    bufferPreset = option
                    prefs.edit().putString("buffer_preset", option.name).apply()
                    logEvent("Buffer preset: ${option.name}")
                }) { Text(if (option == bufferPreset) "● ${option.label}" else option.label) } }
            }
            Text("Adaptive builds an 8–30 second cushion on continuous live streams. Choose it if you prefer fewer interruptions and can watch farther behind live.", color = Color.LightGray)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { autoReconnect = !autoReconnect; prefs.edit().putBoolean("auto_reconnect", autoReconnect).apply() }) {
                Text(if (autoReconnect) "● Auto reconnect: On" else "Auto reconnect: Off")
            }
            Text("Retries temporary network failures and unexpected live endings up to five times. Authentication or decoder failures need manual action.", color = Color.LightGray)
            }
            SettingsCard("Playback logs") {
            Text("Recent events stay on this device. Sentry receives playback diagnostics, channel labels, public IP and anonymous client ID.", color = Color.LightGray)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { showLogs = !showLogs }) { Text(if (showLogs) "Hide logs" else "Show logs (${logs.size})") }
                Button(onClick = { logs = emptyList(); prefs.edit().remove("playback_log").apply() }) { Text("Clear logs") }
                if (BuildConfig.SENTRY_DSN.isNotBlank()) Button(onClick = { logEvent("Telemetry test"); message = "Sentry test log queued" }) { Text("Send test log") }
            }
            if (showLogs) logs.asReversed().forEach { entry -> Text(entry, color = Color.LightGray, fontSize = 13.sp) }
            }
            SettingsCard("Sports data") {
                Text("Sports uses LiveSoccerTV for fixtures, scores, and international TV listings. Listings can change; check uncertain channel matches before playing.",
                    color = Color.LightGray)
                Button(onClick = { refreshSports(forceListing = true) }) { Text("Refresh matches") }
                Text("Covers ten major first divisions, Argentina, Israel, and UEFA club competitions. Broadcast names are matched to your playlist; a listing does not guarantee the stream is playing that game.",
                    color = Color.LightGray)
            }
            SettingsCard("TV Guide (EPG)") {
                Text("Use the XMLTV guide from your saved provider. A manual URL for a remote playlist must also use that provider.", color = Color.LightGray)
                Input(epgInput, { epgInput = it }, "https://…/guide.xml or .xml.gz", Modifier.fillMaxWidth(), secret = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        epgInput = ""
                        prefs.edit().remove("epg_url").apply()
                        refreshEpg(force = true)
                    }) { Text("Use playlist source") }
                    Button(onClick = {
                        val url = epgInput.trim()
                        val provider = EpgSource.providerUrl(PlaylistCatalog.savedSource(prefs))
                        if (EpgSource.httpUrl(url) == null) {
                            epgStatus = "Enter an HTTP or HTTPS XMLTV URL."
                        } else if (provider != null && !EpgSource.sameProvider(url, provider)) {
                            epgStatus = "Enter a guide URL from the same provider as the playlist."
                        } else {
                            prefs.edit().putString("epg_url", url).apply()
                            refreshEpg(force = true)
                        }
                    }) { Text("Save guide URL") }
                }
                if (epgStatus.isNotBlank()) Text(epgStatus, color = Color.LightGray)
            }
            SettingsCard("Playlist") {
            if (savedRemotePlaylist) {
                Text("The saved source refreshes daily when Android can reach the network.", color = Color.LightGray)
                if (lastPlaylistRefresh > 0) Text(
                    "Last refreshed ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastPlaylistRefresh))}",
                    color = Color.LightGray)
                if (lastPlaylistFailure > lastPlaylistRefresh)
                    Text("The last automatic refresh failed. Your saved channels are still available.", color = Color(0xFFFFD166))
            }
            Input(sourceInput, { sourceInput = it }, "https://…/playlist.m3u", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { importPlaylist(sourceInput.trim()) }, enabled = !loading) { Text(if (loading) "Importing…" else "Import URL / refresh") }
                Button(onClick = { pickPlaylist.launch(arrayOf("*/*")) }) { Text("Choose M3U file") }
            }
            }
            SettingsCard("Server login") {
            Input(xtreamServer, { xtreamServer = it }, "http://server:port", Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Input(xtreamUsername, { xtreamUsername = it }, "Username", Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Input(xtreamPassword, { xtreamPassword = it }, "Password", Modifier.fillMaxWidth(), secret = true)
            Spacer(Modifier.height(6.dp))
            Button(onClick = { importXtream() }, enabled = !loading) { Text("Import live channels") }
            }
            SettingsCard("Recording folder") {
            Text(if (prefs.contains("tree")) "Folder selected" else "No folder selected", color = Color.LightGray)
            Button(onClick = { pickFolder.launch(null) }) { Text("Choose folder") }
            Text("Recording supports unprotected HTTP MPEG-TS.", color = Color.LightGray)
            }
        }
    }

    @Composable
    private fun Input(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, secret: Boolean = false) {
        Box(modifier.background(Color(0xFF25374F)).padding(12.dp)) {
            if (value.isEmpty()) Text(hint, color = Color.Gray)
            BasicTextField(value, onChange, textStyle = TextStyle(color = Color.White, fontSize = 18.sp), singleLine = true,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.fillMaxWidth())
        }
    }

    @Composable
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun ColumnScope.PlayerScreen(uri: String, headers: Map<String, String>, isRecording: Boolean, title: String, compact: Boolean, immersive: Boolean, onBack: () -> Unit, channel: Channel? = null) {
        if (!immersive && channel == null) Text(title, color = Color.White, fontSize = 22.sp)
        if (uri.isBlank()) {
            if (channel != null) WatchingLayout(channel, immersive) { modifier ->
                Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) { Text("Connecting recorder…", color = Color.White) }
            } else Box(if (immersive || !compact) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
                Text("Connecting recorder…", color = Color.White)
            }
        } else {
            val context = LocalContext.current
            val chosenPreset = bufferPreset
            val sourceUri = remember(uri) { Uri.parse(uri) }
            val hls = isRecording || sourceUri.path?.endsWith(".m3u8", true) == true
            val adaptiveEnabled = !isRecording && usesAdaptiveLiveBuffer(chosenPreset, uri)
            var playerGeneration by remember(channel?.id, uri, headers, chosenPreset) { mutableIntStateOf(0) }
            var restartBufferTarget by remember(channel?.id, uri, headers, chosenPreset) { mutableIntStateOf(8) }
            val videoRecovery = remember(channel?.id, uri, headers, chosenPreset) { VideoRecoveryBudget() }
            val loadControl = remember(channel?.id, uri, headers, chosenPreset, isRecording, playerGeneration) {
                streamLoadControl(chosenPreset, adaptiveEnabled, restartBufferTarget)
            }
            val adaptiveBuffer = loadControl as? AdaptiveLiveBuffer
            val health = remember(loadControl) {
                val source = when {
                    isRecording -> PlaybackSource.LOCAL
                    sourceUri.host in setOf("127.0.0.1", "localhost") -> PlaybackSource.RELAY
                    else -> PlaybackSource.DIRECT
                }
                PlaybackHealthTracker(context, source)
            }
            val player = remember(uri, headers, loadControl, health) {
                val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers)
                    .setTransferListener(health.transferListener)
                val data = DefaultDataSource.Factory(context, http)
                ExoPlayer.Builder(context).setLoadControl(loadControl)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(data)).build()
            }
            var playbackError by remember(player) { mutableStateOf("") }
            var playbackState by remember(player) { mutableStateOf("Connecting") }
            var bufferEvents by remember(player) { mutableIntStateOf(0) }
            var bufferStartedAt by remember(player) { mutableStateOf<Long?>(null) }
            var lastBufferSeconds by remember(player) { mutableIntStateOf(0) }
            var bufferedSeconds by remember(player) { mutableIntStateOf(0) }
            var incomingKbps by remember(player) { mutableIntStateOf(0) }
            var healthSnapshot by remember(player) { mutableStateOf<PlaybackHealthSnapshot?>(null) }
            var replayWindow by remember(player) { mutableStateOf<LiveReplayWindow?>(null) }
            var retryAttempt by remember(player) { mutableIntStateOf(0) }
            var readySince by remember(player) { mutableStateOf<Long?>(null) }
            var streamReconnectPending by remember(player) { mutableStateOf(false) }
            var hasPlayed by remember(player) { mutableStateOf(false) }
            var paused by remember(player) { mutableStateOf(false) }
            val emitPlayback = remember(player) {
                val sessionId = UUID.randomUUID().toString()
                val slot = if (isRecording) PlaybackSlot.RECORDING else PlaybackSlot.PRIMARY
                val delivery = when {
                    isRecording -> PlaybackDelivery.RECORDING
                    hls -> PlaybackDelivery.HLS
                    else -> PlaybackDelivery.PROGRESSIVE
                }
                val logContext = PlaybackLogContext.create(channel, slot, delivery, playbackSessionId)
                val emit: (String) -> Unit = { logEvent(it, sessionId, chosenPreset, logContext) }
                emit
            }
            val monitor = remember(player) {
                PlaybackSessionMonitor(player, health, adaptiveBuffer, videoRecovery.takePendingRecovery(), emitPlayback)
            }
            val videoWatchdog = remember(player) { VideoOutputWatchdog(player) }
            var adaptiveTarget by remember(player) { mutableIntStateOf(adaptiveBuffer?.targetSeconds ?: 0) }
            fun recovering() = !paused && (streamReconnectPending || (playbackError.isNotBlank() && retryAttempt > 0))
            fun rebuildPlayer() {
                restartBufferTarget = adaptiveBuffer?.targetSeconds ?: 8
                playerGeneration++
            }
            val reconnect: () -> Unit = {
                emitPlayback("Manual reconnect")
                if (isRecording) {
                    paused = false
                    playbackError = ""
                    retryAttempt = 0
                    streamReconnectPending = false
                    bufferStartedAt = null
                    player.stop()
                    player.prepare()
                    player.playWhenReady = true
                } else rebuildPlayer()
            }
            DisposableEffect(player, uri) {
                activePlayer = player
                player.volume = if (secondAudio && !floating) 0f else 1f
                refreshPictureInPicture()
                val listener = object : Player.Listener {
                    override fun onRenderedFirstFrame() { monitor.onRenderedFirstFrame() }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        channel?.let { rememberVideoResolution(it.id, VideoResolution(videoSize.width, videoSize.height)) }
                    }

                    override fun onEvents(player: Player, events: Player.Events) {
                        monitor.onEvents(recovering())
                        replayWindow = LiveReplayWindow.current(player)
                    }
                    override fun onPlaybackStateChanged(state: Int) {
                        playbackState = when (state) {
                            Player.STATE_BUFFERING -> "Buffering"
                            Player.STATE_READY -> "Playing"
                            Player.STATE_ENDED -> if (isRecording) "Ended" else "Live stream ended"
                            else -> "Connecting"
                        }
                        if (state == Player.STATE_BUFFERING && bufferStartedAt == null) {
                            bufferStartedAt = System.currentTimeMillis()
                            if (hasPlayed) bufferEvents++
                        }
                        if (state == Player.STATE_ENDED && !isRecording) {
                            val snapshot = monitor.snapshot()
                            emitPlayback(snapshot.event("end"))
                            bufferStartedAt = null
                            if (autoReconnect && !streamReconnectPending && PlaybackRecovery.shouldRetryLiveEnd(
                                    playbackRequested = !paused && player.playWhenReady, attempts = retryAttempt
                                )) {
                                adaptiveBuffer?.noteDepletion(snapshot.byteAgeSeconds ?: 0)
                                streamReconnectPending = true
                                retryAttempt++
                            }
                        }
                        if (state == Player.STATE_READY) {
                            val started = bufferStartedAt
                            if (started != null) {
                                val waitSeconds = ((System.currentTimeMillis() - started) / 1000).toInt()
                                if (hasPlayed) lastBufferSeconds = waitSeconds
                                bufferStartedAt = null
                            }
                            if (readySince == null) readySince = System.currentTimeMillis()
                            hasPlayed = true
                            playbackError = ""
                        } else readySince = null
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        playbackError = error.errorCodeName
                        playbackState = "Error"
                        val snapshot = monitor.snapshot()
                        monitor.onError(error, snapshot)
                        val httpStatus = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                        val retryable = PlaybackRecovery.shouldRetry(error.errorCodeName, httpStatus)
                        if (autoReconnect && retryable && retryAttempt < 5) {
                            if (snapshot.bufferedSeconds <= 2) {
                                adaptiveBuffer?.noteDepletion(snapshot.byteAgeSeconds ?: 0)
                            }
                            retryAttempt++
                        }
                    }
                }
                player.addListener(listener)
                player.addAnalyticsListener(health.analyticsListener)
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
                    player.removeListener(listener)
                    player.removeAnalyticsListener(health.analyticsListener)
                    if (activePlayer === player) {
                        activePlayer = null
                        refreshPictureInPicture()
                    }
                    player.release()
                }
            }
            LaunchedEffect(player) {
                while (true) {
                    val snapshot = monitor.poll(recovering())
                    incomingKbps = snapshot.incomingKbps
                    healthSnapshot = snapshot
                    bufferedSeconds = snapshot.bufferedSeconds
                    adaptiveTarget = adaptiveBuffer?.targetSeconds ?: 0
                    if (!isRecording) videoWatchdog.poll(snapshot)?.let { gap ->
                        emitPlayback(gap.event())
                        emitPlayback(snapshot.event("stall"))
                        if (autoReconnect && activePlayer === player && videoRecovery.take(SystemClock.elapsedRealtime())) {
                            emitPlayback("Video recovery requested")
                            rebuildPlayer()
                            return@LaunchedEffect
                        }
                    }
                    if (readySince != null && System.currentTimeMillis() - readySince!! > 30_000) retryAttempt = 0
                    val fillingCushion = adaptiveEnabled && snapshot.bufferedSeconds >= 2 &&
                        (snapshot.byteAgeSeconds ?: Int.MAX_VALUE) <= 3
                    val timeout = if (fillingCushion) ADAPTIVE_FILL_LIMIT_MS + 9_000
                        else PlaybackRecovery.stallTimeoutMs(hasPlayed)
                    if (autoReconnect && !paused && playbackState == "Buffering" && bufferStartedAt != null &&
                        System.currentTimeMillis() - bufferStartedAt!! > timeout && retryAttempt < 5) {
                        if (snapshot.bufferedSeconds <= 2) {
                            adaptiveBuffer?.noteDepletion(snapshot.byteAgeSeconds ?: 0)
                        }
                        bufferStartedAt = null
                        streamReconnectPending = true
                        retryAttempt++
                        emitPlayback("Buffer stalled; reconnect requested")
                        emitPlayback(snapshot.event("stall"))
                        player.stop()
                    }
                    delay(1_000)
                }
            }
            LaunchedEffect(player, retryAttempt, streamReconnectPending, paused) {
                if (!paused && retryAttempt > 0 && (playbackError.isNotBlank() || streamReconnectPending)) {
                    val waitSeconds = listOf(2, 4, 8, 16, 30)[retryAttempt - 1]
                    playbackState = "Reconnecting in ${waitSeconds}s ($retryAttempt/5)"
                    emitPlayback("Reconnect attempt $retryAttempt scheduled")
                    delay(waitSeconds * 1_000L)
                    if (activePlayer !== player) return@LaunchedEffect
                    playbackError = ""
                    if (player.playbackState == Player.STATE_ENDED) {
                        // Open a fresh live source at its default position after EOF.
                        player.currentMediaItem?.let { item ->
                            player.stop()
                            player.setMediaItem(item)
                        }
                    }
                    player.prepare()
                    player.playWhenReady = true
                    streamReconnectPending = false
                }
            }
            var controlsVisible by remember(uri) { mutableStateOf(true) }
            var controlsTouched by remember(uri) { mutableIntStateOf(0) }
            val videoFocus = remember(uri) { FocusRequester() }
            val firstControlFocus = remember(uri) { FocusRequester() }
            val isTv = LocalIsTv.current
            fun startOverPosition(): Long? {
                val live = LiveReplayWindow.current(player) ?: return null
                val positionTime = live.startTimeMs?.plus(player.currentPosition) ?: return null
                val programme = channel?.let { epgGuide?.nowOn(it, positionTime) } ?: return null
                return live.positionFor(programme.start)
            }
            val keepControls: () -> Unit = { controlsTouched += 1 }
            var moreControls by remember(uri) { mutableStateOf(false) }
            LaunchedEffect(uri, controlsVisible, controlsTouched, immersive) {
                if (channel != null && immersive && controlsVisible) {
                    delay(10_000)
                    controlsVisible = false
                    moreControls = false
                }
            }
            LaunchedEffect(controlsVisible, immersive, floating, secondChannel?.id, choosingSecondChannel) {
                if (channel != null && isTv && immersive && !floating &&
                    secondChannel == null && !choosingSecondChannel) {
                    if (controlsVisible) firstControlFocus.requestFocus() else videoFocus.requestFocus()
                }
            }
            val playerView: @Composable (Modifier) -> Unit = { modifier ->
                key(player) {
                    AndroidView(factory = { PlayerView(it).apply {
                        useController = channel == null
                        isFocusable = channel == null
                        isFocusableInTouchMode = channel == null
                        keepScreenOn = true
                        this.player = player
                    } },
                        update = {
                            it.player = player
                            it.useController = channel == null && !floating
                            videoWatchdog.attach(it)
                        }, onReset = null, onRelease = {
                            videoWatchdog.detach(it)
                            it.player = null
                        }, modifier = modifier)
                }
            }
            val video: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier.background(Color.Black).onPreviewKeyEvent { keyEvent ->
                    if (channel != null && immersive && keyEvent.type == KeyEventType.KeyDown) {
                        keepControls()
                        if (!controlsVisible && keyEvent.key in setOf(Key.DirectionCenter, Key.Enter,
                                Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)) {
                            controlsVisible = true
                            true
                        } else false
                    } else false
                }) {
                    playerView(Modifier.fillMaxSize())
                    if (channel != null) {
                        Box(Modifier.fillMaxSize().focusRequester(videoFocus)
                            .onPreviewKeyEvent { keyEvent ->
                                if (immersive && !controlsVisible && keyEvent.type == KeyEventType.KeyDown && keyEvent.key in setOf(
                                        Key.DirectionCenter, Key.Enter, Key.DirectionUp, Key.DirectionDown,
                                        Key.DirectionLeft, Key.DirectionRight
                                    )) {
                                    controlsVisible = true
                                    true
                                } else false
                            }
                            .clickable {
                                if (immersive) controlsVisible = !controlsVisible else fullScreen = true
                                keepControls()
                            })
                        if (showDiagnostics) {
                            Column(Modifier.align(Alignment.TopEnd).padding(18.dp)
                                .clip(RoundedCornerShape(8.dp)).background(Color(0xD90B1827)).padding(10.dp)) {
                                val format = player.videoFormat
                                val snapshot = healthSnapshot
                                Text("$playbackState · buffer ${bufferedSeconds}s · stalls $bufferEvents", color = Color(0xFF9CE9E5), fontSize = 13.sp)
                                Text("Last stall ${lastBufferSeconds}s · ${player.videoSize.width}×${player.videoSize.height}", color = Color.White, fontSize = 12.sp)
                                Text("${if (format?.bitrate != null && format.bitrate > 0) "${format.bitrate / 1000} kb/s" else "bitrate unknown"} · ${bufferPreset.label}", color = Color.LightGray, fontSize = 12.sp)
                                if (adaptiveEnabled) Text("Adaptive cushion target: ${adaptiveTarget}s",
                                    color = Color.LightGray, fontSize = 12.sp)
                                else {
                                    val fixed = if (chosenPreset == BufferPreset.ADAPTIVE) BufferPreset.STABLE else chosenPreset
                                    Text("Target ${fixed.minMs / 1000}–${fixed.maxMs / 1000}s · start ${fixed.startMs / 1000}s · resume ${fixed.rebufferMs / 1000}s",
                                        color = Color.LightGray, fontSize = 12.sp)
                                }
                                Text("Incoming avg (~10s): $incomingKbps kb/s · last byte ${snapshot?.byteAgeSeconds?.let { "${it}s" } ?: "unknown"}", color = Color.White, fontSize = 12.sp)
                                Text("${snapshot?.source?.name ?: "UNKNOWN"} · ${snapshot?.transport?.name ?: "UNKNOWN"} · internet ${if (snapshot?.validated == true) "yes" else "no"} · load ${snapshot?.loadFailure?.name ?: "NONE"} · dropped ${snapshot?.droppedFrames ?: 0}", color = Color.LightGray, fontSize = 12.sp)
                                if (retryAttempt > 0) Text("Reconnect attempts: $retryAttempt/5", color = Color.LightGray, fontSize = 12.sp)
                            }
                        }
                        if (immersive && controlsVisible) {
                            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(
                                if (isTv) { if (moreControls) 192.dp else 132.dp }
                                else { if (moreControls) 270.dp else 190.dp })
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000610)))))
                            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                .padding(start = if (isTv) 24.dp else 12.dp, end = if (isTv) 24.dp else 12.dp,
                                    bottom = 20.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        Text(title, color = Color.White, fontSize = 21.sp,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(if (playbackState == "Playing") "● LIVE" else playbackState,
                                        color = if (playbackState == "Playing") Color(0xFF8EE2DE) else Color(0xFFFFD166), fontSize = 12.sp)
                                }
                                if (epgGuide != null) NowNext(channel)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                    maxItemsInEachRow = if (isTv) 6 else 3) {
                                    PlayerAction("☷", "Guide", modifier = Modifier.focusRequester(firstControlFocus), onFocus = keepControls) {
                                        keepControls(); fullScreen = false
                                    }
                                    PlayerAction(if (paused) "▶" else "Ⅱ", if (paused) "Play" else "Pause", onFocus = keepControls) {
                                        keepControls(); paused = !paused; player.playWhenReady = !paused
                                    }
                                    if (RecordingRuntime.channelId == null) {
                                        PlayerAction("‹", if (sportsPlaybackChannels.isNotEmpty()) "Previous channel" else "Previous ★", onFocus = keepControls) { keepControls(); changeChannel(-1) }
                                        PlayerAction("›", if (sportsPlaybackChannels.isNotEmpty()) "Next channel" else "Next ★", onFocus = keepControls) { keepControls(); changeChannel(1) }
                                    }
                                    PlayerAction(if (channel.favorite) "★" else "☆", "Favorite", onFocus = keepControls) { keepControls(); toggleFavorite(channel) }
                                    PlayerAction(if (moreControls) "⌃" else "⋯", "More", onFocus = keepControls) {
                                        keepControls(); moreControls = !moreControls
                                    }
                                }
                                if (moreControls) {
                                    Spacer(Modifier.height(8.dp))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp),
                                        maxItemsInEachRow = if (isTv) 4 else 2) {
                                        if (RecordingRuntime.channelId == channel.id) PlayerAction("■", "Stop REC", onFocus = keepControls) { keepControls(); stopRecording() }
                                        else if (RecordingRuntime.channelId == null && !waitingForRelay) PlayerAction("●", "Record", onFocus = keepControls) { keepControls(); startRecording(channel) }
                                        PlayerAction("↻", "Reconnect", onFocus = keepControls) {
                                            keepControls(); reconnect()
                                        }
                                        PlayerAction("▤", "TV Guide", onFocus = keepControls) { keepControls(); openEpg() }
                                        if (canOpenSecondChannel()) PlayerAction("▥", "2 channels", onFocus = keepControls) {
                                            keepControls(); choosingSecondChannel = true
                                        }
                                        PlayerAction("▤", "Diagnostics", onFocus = keepControls) { keepControls(); showDiagnostics = !showDiagnostics }
                                        if (canFloatLivePlayback()) PlayerAction("▣", "Floating mode", onFocus = keepControls) {
                                            keepControls()
                                            runCatching { enterPictureInPictureMode(pictureInPictureParams()) }
                                        }
                                        PlayerAction("✕", "Exit", onFocus = keepControls) { onBack() }
                                    }
                                    if (replayWindow != null) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                            PlayerAction("↶", "Back 30s", onFocus = keepControls) {
                                                keepControls()
                                                if (LiveReplayWindow.current(player) != null)
                                                    player.seekTo((player.currentPosition - 30_000L).coerceAtLeast(0))
                                            }
                                            if (startOverPosition() != null) {
                                                PlayerAction("⏮", "Start over", onFocus = keepControls) {
                                                    keepControls()
                                                    startOverPosition()?.let { player.seekTo(it) }
                                                }
                                            }
                                            PlayerAction("▶", "Go live", onFocus = keepControls) {
                                                keepControls()
                                                if (LiveReplayWindow.current(player) != null) player.seekToDefaultPosition()
                                            }
                                        }
                                    }
                                }
                                if (playbackError.isNotBlank()) Text("Playback error: $playbackError", color = Color(0xFFFFD166), fontSize = 13.sp)
                            }
                        } else if (!immersive && !isTv) {
                            PlayerAction("⛶", "Full screen", modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
                                fullScreen = true
                            }
                            if (canFloatLivePlayback()) PlayerAction("▣", "Floating mode",
                                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                                runCatching { enterPictureInPictureMode(pictureInPictureParams()) }
                            }
                        }
                    } else if (immersive) {
                        Button(onClick = { fullScreen = false }, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)) { Text("Exit full screen") }
                    }
                }
            }
            val secondary = secondChannel
            if (channel != null && floating) {
                playerView(Modifier.fillMaxWidth().weight(1f).background(Color.Black))
            } else if (channel != null && secondary != null) {
                DualChannelView(channel, secondary, playerView, paused) {
                    paused = !paused
                    player.playWhenReady = !paused
                }
            } else if (channel != null) WatchingLayout(channel, immersive, reconnect, video)
            else if (immersive) video(Modifier.fillMaxWidth().weight(1f))
            else {
                video(if (compact) Modifier.fillMaxWidth().aspectRatio(16f / 9f) else Modifier.fillMaxWidth().weight(1f))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { fullScreen = true }) { Text("⛶ Full screen") }
                    Button(onClick = { showDiagnostics = !showDiagnostics }) { Text(if (showDiagnostics) "Hide diagnostics" else "Live diagnostics") }
                    Button(onClick = reconnect) { Text("Reconnect") }
                }
                if (showDiagnostics) Text("$playbackState · buffer ${bufferedSeconds}s · incoming avg (~10s) $incomingKbps kb/s · last byte ${healthSnapshot?.byteAgeSeconds?.let { "${it}s" } ?: "unknown"} · load ${healthSnapshot?.loadFailure?.name ?: "NONE"} · stalls $bufferEvents · last stall ${lastBufferSeconds}s", color = Color(0xFF6DE0D8))
                if (playbackError.isNotBlank()) Text("Playback error: $playbackError", color = Color(0xFFFFD166))
            }
            if (channel != null && choosingSecondChannel && !floating) {
                SecondChannelPicker(channel) { picked ->
                    if (canOpenSecondChannel() && picked.id != channel.id && picked.id != secondChannel?.id) {
                        secondPlayer?.stop()
                        selectSecondAudio(false)
                        secondChannel = picked
                        fullScreen = true
                    }
                    choosingSecondChannel = false
                }
            }
        }
        if (!immersive && channel == null) Button(onClick = onBack) { Text("Back to list") }
    }

    @Composable
    private fun ColumnScope.WatchingLayout(channel: Channel, immersive: Boolean, onReconnect: () -> Unit = {},
                                          video: @Composable (Modifier) -> Unit) {
        if (immersive) video(Modifier.fillMaxWidth().weight(1f))
        else if (LocalIsTv.current) SmartersTvGuide(channels, screen == "Favorites", query, { query = it }, group,
            { group = it }, channel, { openChannel(it, false) }, null, { previewPlayer = it },
            { selected, expand -> openChannel(selected, expand) }, { toggleFavorite(it) },
            { stopViewing(); screen = "Home" }, playerContent = { video(Modifier.fillMaxSize()) },
            onExpand = { fullScreen = true },
            onRecord = if (RecordingRuntime.channelId == channel.id ||
                (RecordingRuntime.channelId == null && !waitingForRelay)) {
                { if (RecordingRuntime.channelId == channel.id) stopRecording() else startRecording(channel) }
            } else null,
            recording = RecordingRuntime.channelId == channel.id,
            onReconnect = onReconnect,
            onDiagnostics = { showDiagnostics = !showDiagnostics },
            onSecondChannel = if (canOpenSecondChannel()) ({ choosingSecondChannel = true }) else null,
            onEpg = ::openEpg)
        else SmartersPhoneGuide(channels, screen == "Favorites", query, { query = it }, group,
            { group = it }, { openChannel(it, it.id == channel.id) }, { toggleFavorite(it) },
            playerContent = {
                video(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                if (canOpenSecondChannel()) Button(onClick = { choosingSecondChannel = true }) { Text("2 channels") }
            }, nowPlaying = channel, onEpg = ::openEpg)
    }

    private fun canOpenSecondChannel() = RecordingRuntime.channelId == null && !waitingForRelay

    @Composable
    private fun ColumnScope.DualChannelView(
        primary: Channel,
        secondary: Channel,
        primaryVideo: @Composable (Modifier) -> Unit,
        primaryPaused: Boolean,
        onPrimaryToggle: () -> Unit
    ) {
        val closeFocus = remember { FocusRequester() }
        val tv = LocalIsTv.current
        LaunchedEffect(tv, choosingSecondChannel) {
            if (tv && !choosingSecondChannel) closeFocus.requestFocus()
        }
        val first: @Composable (Modifier) -> Unit = { pane ->
            SplitPane(primary.name, !secondAudio, pane) { primaryVideo(Modifier.fillMaxSize()) }
        }
        val second: @Composable (Modifier) -> Unit = { pane ->
            SplitPane(secondary.name, secondAudio, pane) {
                TvPreviewPlayer(secondary, secondary.url, { player ->
                    secondPlayer = player
                    player?.volume = if (secondAudio && !floating) 1f else 0f
                }, failureLabel = "Second channel unavailable", slot = PlaybackSlot.SECONDARY,
                    viewId = playbackSessionId, recoverVideo = autoReconnect)
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
            if (maxWidth >= maxHeight) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    first(Modifier.weight(1f).fillMaxHeight())
                    second(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    first(Modifier.weight(1f).fillMaxWidth())
                    second(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { selectSecondAudio(!secondAudio) }) {
                Text(if (secondAudio) "Listen to channel 1" else "Listen to channel 2")
            }
            Button(onClick = onPrimaryToggle) { Text(if (primaryPaused) "Play channel 1" else "Pause channel 1") }
            Button(onClick = { choosingSecondChannel = true }) { Text("Change channel 2") }
            Button(onClick = ::closeSecondChannel, modifier = Modifier.focusRequester(closeFocus)) {
                Text("Close split view")
            }
        }
    }

    @Composable
    private fun SplitPane(title: String, audible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
        Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            content()
            Text(if (audible) "♪  $title" else title, color = Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.TopStart)
                    .background(Color(0xC0000000)).padding(horizontal = 10.dp, vertical = 6.dp))
        }
    }

    @Composable
    private fun SecondChannelPicker(primary: Channel, onPick: (Channel) -> Unit) {
        var search by remember { mutableStateOf("") }
        val candidates = remember(channels, primary.id) {
            channels.filter { it.id != primary.id && it.url != primary.url }.sortedBy { !it.favorite }
        }
        val visible = remember(candidates, search) {
            val term = search.trim()
            candidates.filter { it.name.contains(term, true) || it.group.contains(term, true) }
        }
        val tv = LocalIsTv.current
        Dialog(onDismissRequest = { choosingSecondChannel = false }) {
            val cancelFocus = remember { FocusRequester() }
            LaunchedEffect(tv) { if (tv) cancelFocus.requestFocus() }
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.78f)
                .clip(RoundedCornerShape(14.dp)).background(Color(0xFF10203A)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Choose channel 2", color = Color.White, fontSize = 19.sp, modifier = Modifier.weight(1f))
                    Button(onClick = { choosingSecondChannel = false }, modifier = Modifier.focusRequester(cancelFocus)) {
                        Text("Cancel")
                    }
                }
                BasicTextField(search, { search = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF243850)).padding(12.dp),
                    decorationBox = { input ->
                        if (search.isEmpty()) Text("Search channels", color = Color.LightGray)
                        input()
                    })
                if (visible.isEmpty()) Text("No matching channels", color = Color.LightGray)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(visible, key = { it.id }) { channel ->
                        Button(onClick = { onPick(channel) }, modifier = Modifier.fillMaxWidth()) {
                            Text(channel.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
