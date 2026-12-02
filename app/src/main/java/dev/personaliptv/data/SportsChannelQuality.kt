package dev.personaliptv.data

data class VideoResolution(val width: Int, val height: Int) {
    val valid: Boolean get() = width in 1..8192 && height in 1..8192
}

internal data class SportsChannelQuality(val height: Int, val label: String) {
    companion object {
        private val dimensions = Regex("""(?i)(?<!\d)(\d{3,4})[x×](\d{3,4})(?!\d)""")
        private val tier = listOf(
            Triple(4320, "8K", Regex("""(?i)\b(?:8k|4320[pi]?)\b""")),
            Triple(2160, "4K/UHD", Regex("""(?i)\b(?:4k|uhd|ultra[ -]?hd|2160[pi]?)\b""")),
            Triple(1440, "QHD", Regex("""(?i)\b(?:qhd|1440[pi]?)\b""")),
            Triple(1080, "FHD", Regex("""(?i)\b(?:fhd|full[ -]?hd|1080[pi]?)\b""")),
            Triple(720, "HD", Regex("""(?i)\b(?:hd|720[pi]?)\b""")),
            Triple(480, "SD", Regex("""(?i)\b(?:sd|480[pi]?|576[pi]?)\b"""))
        )

        fun of(channel: Channel, observed: VideoResolution?): SportsChannelQuality {
            if (observed?.valid == true) return SportsChannelQuality(
                observed.height, "${observed.width}×${observed.height}")
            dimensions.find(channel.name)?.let { match ->
                val resolution = VideoResolution(match.groupValues[1].toInt(), match.groupValues[2].toInt())
                if (resolution.valid) return SportsChannelQuality(resolution.height, "${resolution.width}×${resolution.height}*")
            }
            val hint = tier.firstOrNull { (_, _, pattern) -> pattern.containsMatchIn(channel.name) }
            return if (hint == null) SportsChannelQuality(0, "Unknown")
                else SportsChannelQuality(hint.first, "${hint.second}*")
        }

        fun withoutHints(name: String): String {
            var clean = dimensions.replace(name, " ")
            tier.forEach { (_, _, pattern) -> clean = pattern.replace(clean, " ") }
            return clean
        }
    }
}
