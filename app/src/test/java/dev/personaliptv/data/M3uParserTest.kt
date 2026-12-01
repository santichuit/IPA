package dev.personaliptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader

class M3uParserTest {
    private fun parse(source: String) = M3uParser.parse(BufferedReader(StringReader(source)), "provider")

    @Test fun parsesMetadataBomHeadersAndMalformedEntries() {
        val channels = parse("""
            \uFEFF#EXTM3U
            #EXTINF:-1 tvg-id="bbc.one" tvg-logo="https://example.test/logo.png" group-title="News",BBC One
            #EXTVLCOPT:http-user-agent=TestAgent
            https://example.test/live.ts|Referer=https://example.test/
            #EXTINF:-1,Unsafe
            file:///private/video.ts
            #EXTINF:-1,Untitled fallback
            https://example.test/other.ts
        """.trimIndent().replace("\\uFEFF", "\uFEFF"))
        assertEquals(2, channels.size)
        assertEquals("bbc.one", channels[0].tvgId)
        assertEquals("News", channels[0].group)
        assertEquals("TestAgent", channels[0].headers["User-Agent"])
        assertEquals("https://example.test/", channels[0].headers["Referer"])
        assertEquals("Other", channels[1].group)
    }

    @Test fun idsSurviveUrlTokenRefresh() {
        val old = parse("#EXTINF:-1 tvg-id=one,One\nhttps://example.test/live.ts?token=a")
        val refreshed = parse("#EXTINF:-1 tvg-id=one,One\nhttps://example.test/live.ts?token=b")
        assertEquals(old.single().id, refreshed.single().id)
        assertTrue(old.single().url != refreshed.single().url)
    }
}
