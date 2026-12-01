package dev.personaliptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SportsNavigatorTest {
    private fun channel(id: String) = Channel(id, id, "Sports", "", "", "https://example.com/$id")

    @Test fun followsMatchChannelOrderAndWraps() {
        val channels = listOf(channel("sport-1"), channel("sport-3"), channel("directv"))
        assertEquals("sport-3", SportsNavigator.next(channels, "sport-1", 1)?.id)
        assertEquals("directv", SportsNavigator.next(channels, "sport-1", -1)?.id)
        assertEquals("sport-1", SportsNavigator.next(channels, "directv", 1)?.id)
    }

    @Test fun ignoresDuplicateChannelsAndHandlesEmptyList() {
        val channels = listOf(channel("a"), channel("b"), channel("a"))
        assertEquals("a", SportsNavigator.next(channels, "b", 1)?.id)
        assertNull(SportsNavigator.next(emptyList(), "a", 1))
    }
}
