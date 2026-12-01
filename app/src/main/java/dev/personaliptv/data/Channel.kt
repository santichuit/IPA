package dev.personaliptv.data

data class Channel(
    val id: String,
    val name: String,
    val group: String,
    val tvgId: String,
    val logo: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val favorite: Boolean = false
)

data class Recording(
    val id: String,
    val channelName: String,
    val startedAt: Long,
    val endedAt: Long?,
    val bytes: Long,
    val status: String,
    val treeUri: String,
    val folderUri: String,
    val error: String? = null
)
