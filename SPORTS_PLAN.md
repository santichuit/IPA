# Sports section plan

**Status:** first app implementation in progress, 2026-12-01
**Focus:** live football on TV and phone

## Goal and scope

Add **Sports** beside **Favorites**. The main view groups channels under the football match they are currently showing. A match opens a list of every matching channel in the imported playlist; choosing one plays it in the existing mini player or full-screen player.

Default view: **All live football** from the chosen source, including matches for which the playlist has no channel. A **Watchable now** filter narrows this to matches with at least one strong playlist match. Web broadcast listings are the primary source of match-to-channel candidates; EPG is an optional cross-check.

The phrase “all live games” is limited by the fixture provider's competition coverage and data freshness. The phrase “all channels showing a game” is limited by the web listing's country/channel coverage and how well its station names can be mapped to the playlist. Surface both limits in the UI.

## Initial competition coverage

The initial **ten major first divisions** are a fixed product scope, not a claim that one ranking is definitive:

| Region | Competitions |
|---|---|
| Europe | English Premier League, Spanish La Liga, Italian Serie A, German Bundesliga, French Ligue 1, Portuguese Primeira Liga, Dutch Eredivisie, Belgian Pro League |
| Americas | Brazilian Série A, US/Canadian Major League Soccer |
| Added for this app | Argentine Primera División / Liga Profesional, Israeli Premier League / Ligat Ha'Al |
| UEFA club competitions | Champions League, Europa League, Conference League, UEFA Super Cup |

These are 12 domestic leagues plus four UEFA club competitions. DFB Pokal and Coppa Italia were added after the Holstein Kiel–Köln and Internazionale–Genoa tests exposed domestic-cup gaps. Source league IDs and naming aliases must be resolved from the selected API; avoid filtering on a single display name. Show competition chips so the user can include or hide any of them. European national-team tournaments are a later extension unless explicitly selected.

**Cost constraint:** no paid data service. The first adapter reads public ESPN scoreboard data for the selected competitions, including whatever per-match broadcaster names it exposes. These listings are largely US-market and incomplete for Argentina, Israel, and other regions. The app labels this limitation, keeps unmatched fixtures visible, and lets the user map playlist channels manually. Optional EPG can add evidence later. A free source that reliably returns every broadcaster worldwide has not been verified.

## What the app has today

- M3U imports already retain channel name, group, logo, and `tvg-id`. Xtream imports retain `epg_channel_id` as the same field.
- Favorites, TV and phone channel guides, mini player, and full-screen playback already exist.
- No web broadcast listing feed, EPG programme import, fixture feed, or match-to-channel mapping exists. SQLite currently contains channels and recordings only.
- The M3U parser does not currently retain a playlist-level `x-tvg-url` / `url-tvg` guide reference. EPG can be added later for verification, but it is not a prerequisite for Sports.

## Data flow

```mermaid
flowchart LR
    M3U[M3U / Xtream channels] --> C[(Channels)]
    WEB[Free ESPN fixtures + partial web broadcasters] --> F[(Fixtures and broadcasts)]
    EPG[Optional provider EPG] --> P[(Current programmes)]
    C --> MATCH[Match resolver]
    F --> MATCH
    P --> MATCH
    OVERRIDE[User corrections and aliases] --> MATCH
    MATCH --> SPORTS[Sports screen]
    SPORTS --> PLAYER[Existing player]
```

1. **Channels:** Keep existing channel IDs and favorites. Parse a candidate country and station identity from each channel's name/group and provider metadata. Country is a hint, not an assertion; the viewer's public IP does not determine the country of a playlist channel.
2. **Free web listings:** Retrieve live football fixtures and their available per-match TV-station names, country/market when supplied, and TV/streaming type when supplied. Keep source adapters so another free source can supplement missing markets later. Show missing broadcast data clearly; do not infer an exact station from league rights alone.
3. **Resolver:** Normalize punctuation, accents, case, language aliases, country prefixes, and quality suffixes such as HD/UHD. Preserve station numbers and variants: `beIN Sports 1` must not automatically match `beIN Sports 2`. Score station name/alias, number, country, and source freshness. A saved user alias can tie a web station to one or more playlist channel IDs; a match-specific correction expires after that fixture.
4. **Optional EPG check:** If programme data exists, compare its current title with the fixture. Agreement raises confidence and a conflicting named game lowers it. Missing EPG does not hide a web-listed channel.

### Match evidence and display rules

| Evidence | Display |
|---|---|
| Web listing has exact station name/number and compatible country; EPG agrees if available | **Strong match** |
| Web listing has a saved alias to this playlist channel | **Mapped by you** |
| Web listing has a close station-name match but country or variant is missing | **Possible**; show separately and allow correction |
| Web listing names only a network brand or rights holder, with no specific station | Do not claim a confirmed channel; optionally show as a search hint |
| EPG explicitly names another simultaneous fixture | Downgrade or exclude this channel and show the conflict |

Keep every broadcaster returned by the web source, grouped by country and marked **In your list**, **Possible match**, or **Not in your list**. Under matched broadcasters, show every playlist stream, including SD/HD/UHD variants, with station name, logo, favorite state, and the reason it matched. A streaming service named online is not automatically a playable playlist channel. Deduplicate only identical channel IDs, not distinct streams. Do not silently assign an ambiguous playlist channel to two simultaneous games. The user can mark a suggestion as correct or wrong while watching; save reusable station aliases separately from one-game corrections.

## UX

### TV

- Add Sports to the home tiles and top-level navigation beside Favorites. Keep D-pad focus visible and preserve selected match/scroll position when returning from playback.
- Left: compact list of all live matches, ordered by watchable first, then competition/kick-off. Each row shows teams, score/minute if available, number of strong/possible channel matches, and data age.
- Right: broadcasters grouped by country, with matched playlist channels first, possible matches next, and other web-listed broadcasters after those; alongside one mini player. OK on a playable channel starts it; OK/full-screen on the mini player expands the existing player. Back returns to the same match.
- Filters: **All live**, **Watchable now**, competition, country, and optionally Favorites channels. Search team, league, or channel.

### Phone

- Sports tab beside Favorites. Match cards expand to channel rows; tapping a row opens the same player flow. Keep play controls in the player overlay.
- Empty states distinguish **No live matches**, **No matching channels**, **Broadcast data missing**, and **Fixture feed offline**. Show when cached data was last updated.

### Playback rule

The Sports screen is a discovery layer over the existing player. Opening it must not create multiple simultaneous preview streams; changing channels releases the previous preview session. Previous/Next while playing a match should cycle through its mapped channels, while the existing Favorites behavior remains available outside the Sports context.

## Data and implementation boundaries

- Add an additive SQLite migration for fixtures, broadcast listings, source/cache metadata, playlist-station aliases, match associations, and user corrections. Optional programmes can follow separately. Preserve channel IDs, favorites, recordings, and settings.
- Keep fixture and broadcast timestamps in UTC. Store source ID, fetched time, country, live/replay flag, and expiry; show stale data rather than presenting it as live.
- Perform matching off the UI thread. Bound feed size, retained rows, and cache age for the Xiaomi's memory budget.
- The current source uses no API key or backend. Do not log playlist URLs that contain credentials. Cache public fixture responses briefly and handle source errors without claiming that no match is live.
- Refresh live fixtures/listings while Sports is visible, with a quota-aware interval. Stop or slow polling in the background. Optional EPG refresh is independent.

## Delivery sequence

1. **Audit the playlist safely.** On-device, summarize channel names/groups, inferred countries, numbered variants, and duplicate names without exporting credentials. Identify likely markets and leagues from the actual list.
2. **Benchmark free web sources.** For a sample of live games across the playlist's countries/leagues, compare broadcast completeness, exact station naming, latency, permitted access, and caching. Keep no-cost sources only; do not commit raw playlist data.
3. **Fixture/listing adapter and resolver.** Fetch live football and its per-match stations, normalize station names/countries, score playlist matches, provide evidence labels, and save aliases/corrections. EPG is an optional enhancement, not a gate.
4. **Sports UI.** Add TV and phone navigation, all-live match list, strong/possible per-match channel lists, mini player/full-screen route, empty/stale states, and remote scrolling.
5. **Device validation.** Verify on Xiaomi and phone during live matches. Measure discovery accuracy, navigation, memory, feed usage, and whether switching a Sports channel causes extra provider sessions or buffering.

## Acceptance checks

- A live match carried by two or more imported channels shows all of them, and each opens correctly.
- A web-listed broadcaster absent from the playlist remains visible as **Not in your list** and cannot be selected for playback.
- A generic network or sports category is not claimed to show a specific match without a fixture-level broadcast listing.
- Missing country tags, English/Hebrew/Spanish/Arabic station aliases, numbered stations, postponed/half-time games, duplicate names, replay listings, and local daylight-saving changes do not create misleading matches.
- A named game in the optional EPG can confirm or contradict a web match; no EPG data is required for a strong web/playlist match.
- No match, offline feed, stale feed, and exhausted quota produce distinct, useful states.
- TV remote can move from match list to channel list to mini player to full screen and back without losing context.
- Channel switching does not start multiple unwanted streams; existing favorites and recordings survive the database migration.

## Decisions to validate with the real provider

- Which countries and leagues actually dominate the playlist? This determines the broadcast source to benchmark and the useful default country filter.
- How many playlist names identify a precise station (for example, a numbered sports channel), and which need saved aliases?
- How fresh must scores/listings be, and what daily feed budget is acceptable across the phone and Xiaomi?
- Does the provider expose an EPG that can serve as a secondary check? Its absence does not block Sports.

## Candidate source notes

- [ESPN's public scoreboards](https://site.api.espn.com/apis/site/v2/sports/soccer/esp.1/scoreboard) include fixture state and some per-match `geoBroadcasts`. This feed uses no key, but its endpoint is undocumented for outside developers and observed listings are mainly US-market; handle shape changes and failures visibly.
- [TheSportsDB free API](https://api.thesportsdb.com/documentation) can supplement individual matches, but free responses are capped at two TV broadcasters per event and its free TV schedule at one row. It cannot be treated as a complete global broadcast list.
- [LiveSoccerTV's International Coverage table](https://www.livesoccertv.com/match/real-madrid-vs-real-sociedad/2dlei) has country-by-country stations for a match. The app now pairs ESPN live games with site schedule pages and performs a bounded, cached, on-device match-page lookup. A pairing failure retains ESPN's partial list. Its [disclaimer](https://www.livesoccertv.com/disclaimer/) permits copying content only for personal use with acknowledgement; distribution or other reuse requires separate review or permission.
- An optional provider [XMLTV guide](https://github.com/XMLTV/xmltv/blob/master/xmltv.dtd) can corroborate a web-listed broadcaster after its channel ID is mapped to playlist `tvg-id`.
