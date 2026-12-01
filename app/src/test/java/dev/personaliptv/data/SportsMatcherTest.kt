package dev.personaliptv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsMatcherTest {
    private fun channel(name: String, group: String = "Sports") = Channel(name, name, group, "", "", "https://example.test/live")

    @Test fun matchesCountryPrefixAndQualityVariants() {
        val listing = MatchBroadcast("1", "ESPN Argentina", "Argentina")
        val channels = listOf(channel("LAT - ESPN ARGENTINA HD"), channel("LAT - ESPN ARGENTINA UHD"))
        val result = SportsMatcher.match(listing, channels)
        assertEquals(2, result.size)
        assertTrue(result.all { it.confidence == MatchConfidence.STRONG })
    }

    @Test fun neverConfusesNumberedStationsOrCountries() {
        val listing = MatchBroadcast("1", "beIN Sports 1", "France")
        val channels = listOf(channel("beIN Sports 2 HD", "France"), channel("beIN Sports 1", "Israel"), channel("beIN Sports 1 FHD", "France"))
        assertEquals(listOf("beIN Sports 1 FHD"), SportsMatcher.match(listing, channels).map { it.channel.name })
    }

    @Test fun matchesIsraeliSportOneAcrossPlaylistNameVariants() {
        val listing = MatchBroadcast("lstv:sport 1", "Sport 1", "Israel")
        val channels = listOf(channel("IL: SPORT1 HD"), channel("Israel Sport 1 FHD"),
            channel("SPORT 1", "Israel"), channel("IL: SPORT2 HD"))
        val result = SportsMatcher.match(listing, channels)
        assertEquals(listOf("IL: SPORT1 HD", "Israel Sport 1 FHD", "SPORT 1"), result.map { it.channel.name })
        assertTrue(result.all { it.confidence == MatchConfidence.STRONG })
    }

    @Test fun numberedStationWithoutCountryNeedsVerification() {
        val listing = MatchBroadcast("lstv:sport 1", "Sport 1", "Israel")
        val result = SportsMatcher.match(listing, listOf(channel("SPORT1 HD")))
        assertEquals(MatchConfidence.POSSIBLE, result.single().confidence)
    }

    @Test fun liveGameShowsEveryIsraeliSportOneStreamOnlyOnce() {
        val broadcast = MatchBroadcast("lstv:sport 1", "Sport 1", "Israel")
        val competition = SportsCatalog.find("English Premier League")!!
        val fixture = LiveMatch("coventry", competition, competition.name, "Coventry City", "Ipswich Town",
            "1", "0", "HT", "HT", listOf(broadcast), true, broadcastSource = "LiveSoccerTV")
        val channels = listOf(channel("IL: SPORT1 HD"), channel("Israel Sport 1 FHD"), channel("IL: SPORT2 HD"))
        val game = SportsMatcher.resolve(listOf(fixture), channels).single()
        assertEquals(2, game.playableCount)
        assertEquals(setOf("IL: SPORT1 HD", "Israel Sport 1 FHD"), game.confirmedChannels.map { it.channel.name }.toSet())
    }

    @Test fun germanCupListingFindsNumberedAndArgentinePlaylistStreams() {
        val cup = SportsCatalog.find("German Cup")!!
        val fixture = LiveMatch("401932919", cup, cup.name, "Holstein Kiel", "FC Cologne",
            "2", "1", "85'", "85", listOf(
                MatchBroadcast("lstv:directv sports argentina", "DIRECTV Sports Argentina", "Argentina"),
                MatchBroadcast("lstv:sky sport 2 hd", "Sky Sport 2/HD", "Germany")
            ), true, broadcastSource = "LiveSoccerTV")
        val channels = listOf(channel("LAT - DIRECTV Sports Argentina HD"),
            channel("DE - Sky Sport 2 HD"), channel("DE - Sky Sport 3 HD"))
        val game = SportsMatcher.resolve(listOf(fixture), channels).single()
        assertEquals(setOf("LAT - DIRECTV Sports Argentina HD", "DE - Sky Sport 2 HD"),
            game.confirmedChannels.map { it.channel.name }.toSet())
        assertEquals(2, game.playableCount)
    }

    @Test fun italianCupListingFindsIsraeliSportThreeWithoutSportTwo() {
        val cup = SportsCatalog.find("Italian Cup")!!
        val fixture = LiveMatch("401912257", cup, cup.name, "Internazionale", "Genoa",
            "1", "0", "56'", "56", listOf(
                MatchBroadcast("lstv:sport 3", "Sport 3", "Israel"),
                MatchBroadcast("lstv:directv sports argentina", "DIRECTV Sports Argentina", "Argentina")
            ), true, broadcastSource = "LiveSoccerTV")
        val channels = listOf(channel("IL: SPORT3 HD"), channel("Israel Sport 3 FHD"),
            channel("LAT - DIRECTV Sports Argentina HD"), channel("IL: SPORT2 HD"))
        val game = SportsMatcher.resolve(listOf(fixture), channels).single()
        assertEquals(3, game.playableCount)
        assertEquals(setOf("IL: SPORT3 HD", "Israel Sport 3 FHD", "LAT - DIRECTV Sports Argentina HD"),
            game.confirmedChannels.map { it.channel.name }.toSet())
    }

    @Test fun importedPlaylistNamesSeparateConfirmedAndPossibleInterStreams() {
        val cup = SportsCatalog.find("Italian Cup")!!
        val fixture = LiveMatch("401912257", cup, cup.name, "Internazionale", "Genoa",
            "1", "0", "Live", "70", listOf(
                MatchBroadcast("lstv:sport 3", "Sport 3", "Israel"),
                MatchBroadcast("lstv:directv sports argentina", "DIRECTV Sports Argentina", "Argentina")
            ), true)
        val channels = listOf(
            channel("IS - SPORT 3 UHD", "|EU| ISRAEL"),
            channel("IS - YES SPORT 3 FHD", "|EU| ISRAEL"),
            channel("IS - SPORT 2 UHD", "|EU| ISRAEL"),
            channel("LAT - DIRECTV SPORTS 1", "|SA| LATINO"),
            channel("LAT - DIRECTV SPORTS 2", "|SA| LATINO"),
            channel("LAT - DIRECTV SPORTS UHD", "|AM| ECUADOR")
        )
        val game = SportsMatcher.resolve(listOf(fixture), channels).single()
        assertEquals(listOf("IS - SPORT 3 UHD"), game.confirmedChannels.map { it.channel.name })
        assertEquals(setOf("IS - YES SPORT 3 FHD", "LAT - DIRECTV SPORTS 1", "LAT - DIRECTV SPORTS 2"),
            game.possibleChannels.map { it.channel.name }.toSet())
    }

    @Test fun doesNotSuggestDifferentSkySportBrandsForGermanCup() {
        val listing = MatchBroadcast("lstv:sky sport 1 hd", "Sky Sport 1/HD", "Germany")
        val channels = listOf(channel("DE - SKY SPORT 1 HD", "|DE| SPORT"),
            channel("DE - SKY SPORT F1 4K", "|DE| SPORT"),
            channel("Sky Sport+ 1", "Sports"),
            channel("|4K| SKY SPORTS 1 UHD", "4K UHD"))
        assertEquals(listOf("DE - SKY SPORT 1 HD"), SportsMatcher.match(listing, channels).map { it.channel.name })
    }

    @Test fun onlyKnownCompetitionsAreSelected() {
        assertEquals(18, SportsCatalog.competitions.size)
        assertEquals("eng", SportsCatalog.find("English Premier League")?.id)
        assertEquals("bra", SportsCatalog.find("Brazilian Serie A")?.id)
        assertEquals("ucl", SportsCatalog.find("UEFA Champions League")?.id)
        assertEquals("arg", SportsCatalog.find("Argentina Liga Profesional")?.id)
        assertEquals("arg", SportsCatalog.find("Argentinian Primera Division")?.id)
        assertEquals("isr", SportsCatalog.find("Israeli Premier League")?.id)
        assertEquals("dfb", SportsCatalog.find("German Cup")?.id)
        assertEquals("coppa", SportsCatalog.find("Italian Cup")?.id)
        assertFalse(SportsCatalog.find("English Championship") != null)
    }

    @Test fun manualMappingKeepsUnlistedChannelAndCanBeRemoved() {
        val channel = channel("Sports Event 27")
        val broadcast = MatchBroadcast("espn-ar", "ESPN Argentina", "Argentina")
        val fixture = LiveMatch("123", SportsCatalog.find("Argentinian Primera Division")!!,
            "Argentinian Primera Division", "Boca", "River", "1", "0", "2H", "71",
            listOf(broadcast), true)
        val key = SportsMatcher.broadcastKey(broadcast)
        val mapped = SportsMatcher.resolve(listOf(fixture), listOf(channel), mapOf(key to setOf(channel.id)))
        assertEquals(MatchConfidence.MAPPED, mapped.single().stations.single().channels.single().confidence)
        assertEquals(1, mapped.single().playableCount)
        assertTrue(SportsMatcher.resolve(listOf(fixture), listOf(channel)).single().stations.single().channels.isEmpty())
    }

    @Test fun typoIsPossibleButNotStrong() {
        val listing = MatchBroadcast("1", "ESPN Argentina", "Argentina")
        val result = SportsMatcher.match(listing, listOf(channel("LAT - EPSN ARGENTINA")))
        assertEquals(MatchConfidence.POSSIBLE, result.single().confidence)
    }
}
