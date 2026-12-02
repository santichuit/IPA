package dev.personaliptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InternationalTvClientTest {
    private val client = InternationalTvClient()

    @Test fun pairsGermanCupFixturesWhenSourcesDisagreeOnClubPrefixes() {
        val cup = SportsCatalog.find("DFB Pokal")!!
        val start = 1796230800000L
        val kaiserslautern = LiveMatch("1", cup, cup.name, "Kaiserslautern", "SC Freiburg",
            null, null, "Live", null, emptyList(), kickoff = start)
        val bochum = kaiserslautern.copy(id = "2", home = "VfL Bochum", away = "FC Augsburg")
        val listings = listOf(
            InternationalTvClient.ScheduledMatch("/wrong-time", "Freiburg", "1. FC Kaiserslautern", start + 3_600_000),
            InternationalTvClient.ScheduledMatch("/correct-match", "Freiburg", "1. FC Kaiserslautern", start),
            InternationalTvClient.ScheduledMatch("/bochum", "Bochum", "Augsburg", start),
            InternationalTvClient.ScheduledMatch("/junior", "Bochum U21", "Augsburg U21", start)
        )
        assertEquals("/correct-match", client.findPage(kaiserslautern, listings))
        assertEquals("/bochum", client.findPage(bochum, listings))
        assertNull(client.findPage(bochum, listings.filter { it.path == "/junior" }))
    }

    @Test fun pairsFixtureWithScheduleByBothTeamsAndKickoff() {
        val schedule = client.parseSchedule("""
            <tr id="5831395" class="matchrow" data-timer="51">
              <span id='ko5831395' class='ts started' dv='1796234400000'>13:00</span>
              <a href="/match/real-madrid-vs-real-sociedad/2dlei#5831395"
                 title="Real Sociedad vs Real Madrid" id="g5831395">Real Sociedad 1 - 0 Real Madrid</a>
            </tr>
        """.trimIndent())
        assertEquals(1, schedule.size)
        val competition = SportsCatalog.competitions.first { it.id == "esp" }
        val match = LiveMatch("1", competition, competition.name, "Real Sociedad", "Real Madrid",
            null, null, "Live", "51", emptyList(), kickoff = 1796234400000)
        assertEquals("/match/real-madrid-vs-real-sociedad/2dlei", client.findPage(match, schedule))
        assertNull(client.findPage(match.copy(away = "Atlético Madrid"), schedule))
        assertNull(client.findPage(match.copy(kickoff = 1796250000000), schedule))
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

    @Test fun pairsEspnCologneWithKolnCupFixture() {
        val schedule = client.parseSchedule("""
            <tr id="5828827" class=" livematch" data-timer="85">
              <span id='ko5828827' class='ts started' dv='1796144400000'>12:00</span>
              <a href="/match/koln-vs-holstein-kiel/64mgn#5828827"
                 title="Holstein Kiel vs Köln" id="g5828827">Holstein Kiel 2 - 1 Köln</a>
            </tr>
        """.trimIndent())
        val cup = SportsCatalog.find("German Cup")!!
        val espnMatch = LiveMatch("401932919", cup, cup.name, "Holstein Kiel", "FC Cologne",
            "2", "1", "85'", "85", emptyList(), kickoff = 1796144400000)
        assertEquals("/match/koln-vs-holstein-kiel/64mgn", client.findPage(espnMatch, schedule))
    }

    @Test fun pairsInternazionaleAndGenoaCupFixture() {
        val schedule = client.parseSchedule("""
            <tr id="5815458" class=" livematch" data-timer="56">
              <span id='ko5815458' class='ts started' dv='1796155200000'>15:00</span>
              <a href="/match/genoa-vs-internazionale/1x51k#5815458"
                 title="Internazionale vs Genoa" id="g5815458">Internazionale 1 - 0 Genoa</a>
            </tr>
        """.trimIndent())
        val cup = SportsCatalog.find("Italian Cup")!!
        val fixture = LiveMatch("401912257", cup, cup.name, "Internazionale", "Genoa",
            "1", "0", "56'", "56", emptyList(), kickoff = 1796155200000)
        assertEquals("/match/genoa-vs-internazionale/1x51k", client.findPage(fixture, schedule))
    }
}
