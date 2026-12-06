package dev.personaliptv.dvr

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import dev.personaliptv.data.Recording
import java.io.File

internal object RecordingStorage {
    private fun appFolders(context: Context): List<File> =
        listOfNotNull(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), File(context.filesDir, "movies"))

    fun defaultUri(context: Context): String? =
        appFolders(context).firstOrNull { it.isDirectory || it.mkdirs() }?.let { Uri.fromFile(it).toString() }

    fun root(context: Context, address: String): DocumentFile? {
        val uri = Uri.parse(address)
        return when (uri.scheme) {
            "content" -> DocumentFile.fromTreeUri(context, uri)
            "file" -> runCatching {
                val file = File(uri.path ?: return null).canonicalFile
                appFolders(context).firstOrNull { it.canonicalFile == file }?.let(DocumentFile::fromFile)
            }.getOrNull()
            else -> null
        }
    }

    fun folder(context: Context, recording: Recording): DocumentFile? =
        root(context, recording.treeUri)?.findFile("Recordings")?.findFile(recording.id)

    fun createFile(directory: DocumentFile, mime: String, name: String): DocumentFile? {
        if (directory.uri.scheme != "file") return directory.createFile(mime, name)
        val child = File(directory.uri.path ?: return null, name)
        return DocumentFile.fromFile(child).takeIf { child.createNewFile() }
    }
}
