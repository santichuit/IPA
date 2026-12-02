package dev.personaliptv

import dev.personaliptv.data.Channel

internal enum class PlaybackSlot { PRIMARY, SECONDARY, PREVIEW, RECORDING }
internal enum class PlaybackDelivery { PROGRESSIVE, HLS, RECORDING }

internal class PlaybackLogContext private constructor(
    val slot: PlaybackSlot,
    val delivery: PlaybackDelivery,
    val channelName: String?,
    val channelGroup: String?,
    val channelId: String?,
    val viewId: String?
) {
    companion object {
        private val whitespace = Regex("[\\p{C}\\s]+")
        private val credentialText = Regex(
            """(?i)(?:[a-z][a-z0-9+.-]*://|www\.|[?&][a-z0-9_.-]+=|\b(?:user(?:name)?|pass(?:word)?|token|key|auth(?:orization)?|cookie|secret)\s*[:=]|\bbearer\s+|[^\s]+:[^\s]+@)"""
        )
        private val channelHash = Regex("[0-9a-f]{64}")

        private fun label(value: String?): String? {
            val normalized = value?.replace(whitespace, " ")?.trim()?.takeIf(String::isNotEmpty) ?: return null
            return normalized.take(160).takeUnless { credentialText.containsMatchIn(normalized) }
        }

        fun create(channel: Channel?, slot: PlaybackSlot, delivery: PlaybackDelivery, viewId: String? = null) =
            PlaybackLogContext(slot, delivery, label(channel?.name), label(channel?.group),
                channel?.id?.takeIf(channelHash::matches), viewId)
    }
}
