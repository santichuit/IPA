package dev.personaliptv

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.function.Consumer

/** APK update flow used by the APL settings screen; emits small JSON status events to its WebView. */
object AplUpdateManager {
    @Volatile private var pending: AppUpdate? = null
    @Volatile private var downloaded: File? = null

    @JvmStatic fun check(context: Context, events: Consumer<String>) {
        Thread {
            runCatching { UpdateClient.check(BuildConfig.UPDATE_MANIFEST_URL, context.packageName, BuildConfig.VERSION_CODE.toLong()) }
                .onSuccess { update ->
                    pending = update
                    val json = JSONObject().put("type", "check").put("available", update != null)
                    update?.let { json.put("version", it.versionName) }
                    events.accept(json.toString())
                }
                .onFailure { events.accept(JSONObject().put("type", "error").put("message", "Could not check for updates. Try again later.").toString()) }
        }.start()
    }

    @JvmStatic fun download(context: Context, events: Consumer<String>) {
        val update = pending
        if (update == null) {
            events.accept(JSONObject().put("type", "error").put("message", "Check for updates first.").toString())
            return
        }
        Thread {
            runCatching {
                UpdateClient.download(context, update, { percent ->
                    events.accept(JSONObject().put("type", "progress").put("percent", percent).toString())
                })
            }.onSuccess { file ->
                downloaded = file
                events.accept(JSONObject().put("type", "downloaded").put("version", update.versionName).toString())
            }.onFailure { error ->
                val message = (error as? UpdateDownloadException)?.stage?.failureMessage ?: "Update download failed. Try again."
                events.accept(JSONObject().put("type", "error").put("message", message).toString())
            }
        }.start()
    }

    @JvmStatic fun downloadedApk(): File? = downloaded?.takeIf { it.isFile }
}
