package dev.personaliptv.data

import dev.personaliptv.LiveReplayWindow
import org.junit.Assert.*
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.time.Instant

class EpgSourceTest {
    @Test fun importsOnlyMatchedProgrammesAndRespectsTheirTimeOffsets() {
        val now = Instant.parse("2026-12-02T18:00:00Z").toEpochMilli()
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE tv SYSTEM "https://invalid.example/xmltv.dtd">
            <tv>
              <programme channel="C13.AR" start="20261202150000 -0300" stop="20261202160000 -0300">
                <desc>Description</desc><title>News &amp; Weather</title>
              </programme>
              <programme channel="foreign" start="20261202180000 +0000" stop="20261202190000 +0000"><title>Ignore</title></programme>
              <programme channel="C13.AR" start="20261205180000 +0000" stop="20261205190000 +0000"><title>Outside window</title></programme>
            </tv>
        """.trimIndent()
        val rows = EpgSource.parse(xml.byteInputStream(), setOf("c13.ar"), now, KXmlParser())
        assertEquals(setOf("c13.ar"), rows.keys)
        assertEquals(EpgProgramme(now, now + 3_600_000L, "News & Weather", "Description"), rows.getValue("c13.ar").single())
    }

    @Test fun acceptsOnlyHttpGuideLinksAndResolvesRelativeDeclarations() {
        val base = "https://example.test/playlist/list.m3u"
        assertEquals("https://example.test/epg.xml.gz", M3uParser.guideUrl("#EXTM3U x-tvg-url=\"/epg.xml.gz\"", base))
        assertNull(M3uParser.guideUrl("#EXTM3U url-tvg=\"file:///tmp/guide.xml\"", base))
        assertNull(EpgSource.timestamp("20260230120000 +0000"))
    }

    @Test fun startOverRequiresTheProgrammeToBeInTheSeekableWindow() {
        val window = LiveReplayWindow(100_000, 30_000)
        assertEquals(5_000L, window.positionFor(105_000))
        assertNull(window.positionFor(99_000))
        assertNull(window.positionFor(130_000))
        assertNull(LiveReplayWindow(null, 30_000).positionFor(105_000))
    }
}
