package dev.personaliptv.data

object FavoriteNavigator {
    fun next(channels: List<Channel>, currentId: String?, direction: Int): Channel? {
        val favorites = channels.filter { it.favorite }
        if (favorites.isEmpty()) return null
        val index = favorites.indexOfFirst { it.id == currentId }
        if (index < 0) return if (direction < 0) favorites.last() else favorites.first()
        val step = if (direction < 0) -1 else 1
        return favorites[(index + step + favorites.size) % favorites.size]
    }
}
