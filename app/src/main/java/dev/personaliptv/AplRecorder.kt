package dev.personaliptv

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import dev.personaliptv.data.AppDatabase
import dev.personaliptv.data.PlaylistCatalog
import dev.personaliptv.dvr.RecordingRuntime
import dev.personaliptv.dvr.RecordingService
import dev.personaliptv.dvr.RecordingStorage
import org.json.JSONObject
import org.json.JSONArray
import java.util.function.Consumer

class AplRecorder(
    private val activity: Activity,
    private val disconnectPlayback: Runnable,
    private val event: Consumer<String>
) {
    private data class Request(val id: String, val name: String, val url: String, val userAgent: String)
    private val prefs = PlaylistCatalog.preferences(activity)
    private var pending: Request? = null
    @Volatile private var startingId: String? = null

    fun start(id: String, name: String, url: String, userAgent: String) {
        if (pending != null || isBusy()) return
        val uri = Uri.parse(url)
        if (id.isBlank() || uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank() ||
            uri.path.orEmpty().endsWith(".m3u8", true) || uri.path.orEmpty().endsWith(".mpd", true)) {
            report("error", "Recording requires a direct MPEG-TS channel.")
            return
        }
        pending = Request(id, name.take(160), url, userAgent.take(512))
        continueStart()
    }

    private fun continueStart() {
        val request = pending ?: return
        if (Build.VERSION.SDK_INT >= 33 &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), PERMISSION)
            return
        }
        val tree = prefs.getString("tree", null) ?: RecordingStorage.defaultUri(activity)
        if (tree == null) {
            cancel("Recording storage unavailable.")
            return
        }
        pending = null
        if (isBusy()) return
        startingId = request.id
        RecordingRuntime.status = "Starting recording"
        disconnectPlayback.run()
        val intent = Intent(activity, RecordingService::class.java).setAction(RecordingService.ACTION_START)
            .putExtra(RecordingService.EXTRA_ID, request.id)
            .putExtra(RecordingService.EXTRA_NAME, request.name)
            .putExtra(RecordingService.EXTRA_URL, request.url)
            .putExtra(RecordingService.EXTRA_TREE, tree)
            .putExtra(RecordingService.EXTRA_HEADERS, hashMapOf("User-Agent" to request.userAgent)
                .takeIf { request.userAgent.isNotBlank() })
        runCatching { activity.startForegroundService(intent) }
            .onSuccess { report("started", request.id) }
            .onFailure {
                RecordingRuntime.status = "Idle"
                startingId = null
                report("failedToStart", "Could not start recording.")
            }
    }

    fun permissionsResult(code: Int, granted: Boolean) {
        if (code != PERMISSION || pending == null) return
        if (granted) continueStart() else cancel("Allow notifications to start recording.")
    }

    fun stop() {
        if (!isBusy()) return
        activity.startService(Intent(activity, RecordingService::class.java).setAction(RecordingService.ACTION_STOP))
    }

    fun state(): String = JSONObject()
        .put("id", RecordingRuntime.channelId ?: startingId.takeIf { RecordingRuntime.status == "Starting recording" }.orEmpty())
        .put("relay", RecordingRuntime.relayUrl.orEmpty())
        .put("status", RecordingRuntime.status)
        .toString()

    fun library(): String = AppDatabase(activity).use { db ->
        JSONArray().apply {
            for (recording in db.recordings()) put(JSONObject()
                .put("id", recording.id)
                .put("name", recording.channelName)
                .put("startedAt", recording.startedAt)
                .put("status", recording.status)
                .put("playable", recording.status != "RECORDING" && recording.bytes > 0))
        }.toString()
    }

    fun playbackAddress(id: String): String = AppDatabase(activity).use { db ->
        val recording = db.recording(id)?.takeUnless { it.status == "RECORDING" } ?: return@use ""
        runCatching { RecordingStorage.folder(activity, recording)?.findFile("index.m3u8")?.uri?.toString() }
            .getOrNull().orEmpty()
    }

    fun delete(id: String): Boolean = AppDatabase(activity).use { db ->
        val recording = db.recording(id)?.takeUnless { it.status == "RECORDING" } ?: return@use false
        val deleted = runCatching { RecordingStorage.folder(activity, recording)?.delete() == true }.getOrDefault(false)
        if (deleted) db.deleteRecording(recording.id)
        deleted
    }

    private fun isBusy(): Boolean =
        RecordingRuntime.channelId != null || RecordingRuntime.status == "Starting recording"

    private fun cancel(message: String) {
        pending = null
        report("error", message)
    }

    private fun report(action: String, value: String) {
        event.accept(JSONObject().put("action", action).put("value", value).toString())
    }

    private companion object {
        const val PERMISSION = 91
    }
}
