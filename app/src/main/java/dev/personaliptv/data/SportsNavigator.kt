package dev.personaliptv.data

object SportsNavigator {
    fun next(channels: List<Channel>, currentId: String?, direction: Int): Channel? {
        val ordered = channels.distinctBy { it.id }
        if (ordered.isEmpty()) return null
        val index = ordered.indexOfFirst { it.id == currentId }
        if (index < 0) return if (direction < 0) ordered.last() else ordered.first()
        val step = if (direction < 0) -1 else 1
        return ordered[(index + step + ordered.size) % ordered.size]
    }
}
