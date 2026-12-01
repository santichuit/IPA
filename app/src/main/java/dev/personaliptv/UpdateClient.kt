package dev.personaliptv

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

data class AppUpdate(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long
)

enum class UpdateStage(val failureMessage: String) {
    CONNECTING("Could not connect to the APK download. Retry or download it from GitHub."),
    DOWNLOADING("APK download was interrupted. Retry or download it from GitHub."),
    VERIFYING_SIZE("Downloaded APK size differs from the update manifest. Retry the download."),
    VERIFYING_CHECKSUM("Downloaded APK checksum differs from the update manifest. Retry the download."),
    VERIFYING_PACKAGE("This device could not verify the APK. Download it from GitHub and install it manually."),
    SAVING("Could not save the verified APK. Check free storage on the device.")
}

class UpdateDownloadException(val stage: UpdateStage, cause: Throwable) : Exception(stage.failureMessage, cause)

object UpdateClient {
    private const val MAX_APK_BYTES = 150L * 1024 * 1024

    fun check(manifestUrl: String, packageName: String, currentVersion: Long): AppUpdate? {
        val base = validatedBase(manifestUrl)
        val connection = connect(manifestUrl)
        val body = try {
            require(connection.responseCode == 200) { "Update server returned HTTP ${connection.responseCode}" }
            connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= 16_384) { "Update manifest is too large" }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } finally { connection.disconnect() }
        val json = JSONObject(body)
        require(json.getString("packageName") == packageName) { "Update package does not match this app" }
        val versionCode = json.getLong("versionCode")
        if (versionCode <= currentVersion) return null
        val apkUrl = json.getString("apkUrl")
        require(apkUrl.startsWith(base) && apkUrl.endsWith(".apk")) { "Update APK must be in the update bucket" }
        val sha256 = json.getString("sha256").lowercase()
        require(sha256.matches(Regex("[0-9a-f]{64}"))) { "Invalid update checksum" }
        val size = json.getLong("sizeBytes")
        require(size in 1..MAX_APK_BYTES) { "Invalid update size" }
        return AppUpdate(versionCode, json.getString("versionName"), apkUrl, sha256, size)
    }

    fun download(context: Context, update: AppUpdate, onProgress: (Int) -> Unit, onStage: (UpdateStage) -> Unit = {}): File {
        require(update.apkUrl.startsWith(validatedBase(BuildConfig.UPDATE_MANIFEST_URL)))
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val temporary = File(directory, "update-download.apk")
        val result = File(directory, "update-${update.versionCode}.apk")
        temporary.delete()
        val digest = MessageDigest.getInstance("SHA-256")
        var stage = UpdateStage.CONNECTING
        var connection: HttpsURLConnection? = null
        try {
            onStage(stage)
            connection = connect(update.apkUrl)
            require(connection.responseCode == 200) { "APK download returned HTTP ${connection.responseCode}" }
            stage = UpdateStage.VERIFYING_SIZE
            onStage(stage)
            val contentLength = connection.contentLengthLong
            require(contentLength <= MAX_APK_BYTES && (contentLength < 0 || contentLength == update.sizeBytes)) {
                "APK size differs from manifest"
            }
            stage = UpdateStage.DOWNLOADING
            onStage(stage)
            var received = 0L
            var lastProgress = -1
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        received += count
                        require(received <= update.sizeBytes) { "APK exceeds manifest size" }
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        val progress = ((received * 100) / update.sizeBytes).toInt()
                        if (progress >= lastProgress + 5 || progress == 100) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }
                    output.fd.sync()
                }
            }
            stage = UpdateStage.VERIFYING_SIZE
            onStage(stage)
            require(received == update.sizeBytes) { "APK download is incomplete" }
            stage = UpdateStage.VERIFYING_CHECKSUM
            onStage(stage)
            require(digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) } == update.sha256) {
                "APK checksum does not match"
            }
            stage = UpdateStage.VERIFYING_PACKAGE
            onStage(stage)
            verifyApk(context, temporary, update)
            stage = UpdateStage.SAVING
            onStage(stage)
            result.delete()
            require(temporary.renameTo(result)) { "Cannot save verified APK" }
            directory.listFiles()?.filter { it != result }?.forEach { it.delete() }
            return result
        } catch (error: Exception) {
            temporary.delete()
            throw UpdateDownloadException(stage, error)
        } finally { connection?.disconnect() }
    }

    private fun verifyApk(context: Context, file: File, update: AppUpdate) {
        val manager = context.packageManager
        // Some Android TV firmware inherits the Android 13 archive bug where signingInfo is null
        // unless both flags are requested. Keep GET_SIGNATURES as a checked fallback.
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        val downloaded = manager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: error("Downloaded file is not a valid APK")
        val installed = manager.getPackageInfo(context.packageName, flags)
        require(downloaded.packageName == context.packageName && downloaded.longVersionCode == update.versionCode) {
            "APK identity or version does not match"
        }
        val downloadedSigners = signerCertificates(downloaded)
        val installedSigners = signerCertificates(installed)
        require(!downloadedSigners.isNullOrEmpty() && downloadedSigners == installedSigners) {
            "APK signing certificate does not match the installed app"
        }
    }

    @Suppress("DEPRECATION")
    private fun signerCertificates(info: PackageInfo): Set<List<Byte>>? {
        val signatures = info.signingInfo?.apkContentsSigners?.takeIf { it.isNotEmpty() }
            ?: info.signatures?.takeIf { it.isNotEmpty() }
        return signatures?.map { it.toByteArray().toList() }?.toSet()
    }

    private fun validatedBase(manifestUrl: String): String {
        val url = URL(manifestUrl)
        require(url.protocol == "https" && url.query == null) { "Invalid update manifest URL" }
        if (url.host == "storage.googleapis.com" && url.path.endsWith("/latest.json"))
            return manifestUrl.substringBeforeLast('/') + "/"
        val match = Regex("^/([A-Za-z0-9_-]+)/([A-Za-z0-9_.-]+)/releases/latest/download/latest\\.json$")
            .matchEntire(url.path)
        require(url.host == "github.com" && match != null) { "Invalid update manifest URL" }
        return "https://github.com/${match.groupValues[1]}/${match.groupValues[2]}/releases/download/"
    }

    private fun connect(url: String): HttpsURLConnection {
        var current = URL(url)
        repeat(6) {
            require(current.protocol == "https" && (current.host == "storage.googleapis.com" ||
                current.host == "github.com" || current.host.endsWith(".githubusercontent.com"))) {
                "Update redirect is outside the trusted host"
            }
            val connection = (current.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("Accept", "application/octet-stream, application/json")
            }
            if (connection.responseCode !in 300..399) return connection
            val location = connection.getHeaderField("Location") ?: error("Update redirect has no destination")
            connection.disconnect()
            current = URL(current, location)
        }
        error("Too many update redirects")
    }
}
