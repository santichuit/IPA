package dev.personaliptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FavoriteNavigatorTest {
    private fun channel(id: String, favorite: Boolean) = Channel(id, id, "group", "", "", "https://example.com/$id", favorite = favorite)
    private val channels = listOf(channel("a", false), channel("b", true), channel("c", false), channel("d", true))

    @Test fun cyclesOnlyFavorites() {
        assertEquals("d", FavoriteNavigator.next(channels, "b", 1)?.id)
        assertEquals("b", FavoriteNavigator.next(channels, "d", 1)?.id)
        assertEquals("d", FavoriteNavigator.next(channels, "b", -1)?.id)
    }

    @Test fun entersFavoritesFromOtherChannelAndHandlesEmptyList() {
        assertEquals("b", FavoriteNavigator.next(channels, "a", 1)?.id)
        assertEquals("d", FavoriteNavigator.next(channels, "a", -1)?.id)
        assertNull(FavoriteNavigator.next(channels.map { it.copy(favorite = false) }, "a", 1))
    }
}
