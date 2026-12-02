package dev.personaliptv.data

import org.junit.Assert.*
import org.junit.Test

class InternationalTvClientTest {
    private val client = InternationalTvClient()

    @Test fun readsLiveFixtureAndCollapsedLeagueWithoutJoiningAnotherProvider() {
        val html = """
            <a href="/competitions/germany/german-cup/" class="r_complink">DFB Pokal</a>
            <tr id="5828828" class="livematch" data-timer="45+2" data-cid="126">
              <span id='ko5828828' dv='1796230800000'>12:00</span>
              <span id="t5828828">45+2<blink>'</blink></span>
              <a href="/match/freiburg-vs-kaiserslautern/25jy1#5828828" title="Kaiserslautern vs Freiburg" id="g5828828">
                Kaiserslautern <score>1 - 0</score> Freiburg
              </a>
            </tr>
            <div class="competition_row clickable" onclick="showMatches('143','2026-12-02','Live')">
              <span class="comp_chevron">&#9662;</span>
              <div class='r_livecomp'><a href="/competitions/israel/premier-league/" class="r_complink">Ligat Ha'Al</a></div>
            </div>
            <a href="/competitions/israel/second-division/" class="r_complink">Second division</a>
        """.trimIndent()
        val day = client.parseDay(html, "2026-12-02")
        val match = day.fixtures.single()
        assertEquals("5828828", match.id)
        assertEquals("/match/freiburg-vs-kaiserslautern/25jy1", match.listingPath)
        assertEquals(MatchPhase.LIVE, match.phase)
        assertEquals("45+2'", match.minute)
        assertEquals("1", match.homeScore)
        assertEquals("0", match.awayScore)
        assertEquals("isr", day.collapsed.single().competition.id)
        assertEquals("143", day.collapsed.single().id)
        assertFalse(match.broadcastsAvailable)
    }

    @Test fun parsesFinalAndUpcomingRows() {
        val cup = SportsCatalog.find("DFB Pokal")!!
        fun row(id: Int, timer: String, kickoff: Long) = """
            <tr id="$id" class="matchrow" data-timer="$timer">
              <span id="ko$id" dv="$kickoff"></span><span id="t$id">$timer</span>
              <a id="g$id" title="Bochum vs Augsburg" href="/match/bochum-vs-augsburg/25yhs#123">Bochum vs Augsburg</a>
            </tr>
        """
        val rows = client.parseFixtures(row(1, "FT", 1796240700000L) + row(2, "", 1796240700000L), cup)
        assertEquals(listOf(MatchPhase.COMPLETED, MatchPhase.UPCOMING), rows.map { it.phase })
        assertTrue(rows.all { it.minute == null && it.kickoff == 1796240700000L })
    }

    @Test fun readsCountrySpecificStationsFromInternationalTable() {
        val html = """
            <div id='dynamic-international-tv'><h2>International Coverage</h2>
              <table class='data aleft ichannels'>
                <tr><td><span class="flag argentina">Argentina</span></td><td>
                  <a href="/channels/espn-sur/">ESPN Argentina</a>
                  <a href="/channels/disney/">Disney+ Premium Argentina</a></td></tr>
                <tr><td><span class="flag usa">USA</span></td><td>
                  <a href="/channels/espn2/">ESPN2</a></td></tr>
              </table>
            </div>
        """.trimIndent()
        val stations = client.parseInternationalTv(html)
        assertEquals(listOf("ESPN Argentina", "Disney+ Premium Argentina", "ESPN2"), stations.map { it.station })
        assertEquals(listOf("Argentina", "Argentina", "USA"), stations.map { it.country })
        assertEquals(listOf("TV", "STREAMING", "TV"), stations.map { it.kind })
    }

}
