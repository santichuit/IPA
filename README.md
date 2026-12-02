# Personal IPTV

Android TV and phone prototype based on [IPTV_PROJECT_PLAN.md](IPTV_PROJECT_PLAN.md). It imports a user supplied M3U URL/file or Xtream-compatible server login, browses live channels, plays HLS and MPEG-TS using Media3, keeps favorites, and records unprotected HTTP MPEG-TS to a user selected folder using Android's Storage Access Framework. A local loopback relay lets playback and recording of the same MPEG-TS channel share one upstream connection.

## Build

Install JDK 17 and Android SDK Platform 37.1, then run:

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk` on an Android TV or Android 9+ phone. The debug APK is signed with the local debug key. Release signing is not set up.

For free self-updates through GitHub Releases, see [UPDATE_DISTRIBUTION.md](UPDATE_DISTRIBUTION.md). [Download the latest APK](https://github.com/santichuit/IPA/releases/latest) and install it once before the app can check and download later releases itself. Android may require an install confirmation.

For Sentry logs, place the Android project's public DSN in an ignored `sentry.properties` file as `dsn=https://...`, or set `SENTRY_DSN` in the build environment. Builds without a DSN still run, with remote logging disabled. Playback logs include the channel name and group as `iptv.channel` and `iptv.channel_group`, the preset, and a separate `iptv.session` for each player. Use `iptv.player` to distinguish the primary, secondary, and preview players. The two players in split view share an `iptv.view` value. Logs record startup, interruptions, buffering, transfer gaps, dropped frames, video resolution, and failure categories. The app sends the public IP and a persistent anonymous client ID. It gets the IP over HTTPS from ipify and refreshes it every 30 minutes. Provider URLs, headers, credentials, exception messages, screenshots, traces, and automatic crash reports are excluded. Settings → Playback logs has a **Send test log** button.

For a phone smoke test, transfer the APK to the phone and install it, or use `adb install -r app/build/outputs/apk/debug/app-debug.apk` from a connected computer. On first launch, use the login/import screen to add a server or M3U playlist, then select a live channel. You can also choose a writable folder in Settings and try a short MPEG-TS recording. A phone test does not establish USB or standby behavior on the Xiaomi.

## Use

1. On the first-run login screen or later in **Settings**, import a local M3U file, paste an HTTP(S) playlist URL, or enter the server URL, username and password. For Xtream-compatible `get.php` URLs, the app can use the provider API if the M3U endpoint fails.
2. Choose a recording folder with the system folder picker (on the USB drive for the Xiaomi).
3. The **Home** screen opens Live TV, Favorites, Sports, Recordings, or Settings. On TV, Live TV has scrollable categories and channels beside the player. On phones, channels appear in a readable list below the mini player. Tap the star beside a channel to save it to **Favorites**.
4. Selecting a channel starts it in the guide's mini player. Select the current channel again, tap the video, or choose **Full Screen** to expand it. Selecting another channel switches playback immediately. The TV guide keeps the current channel in view and places favorite, recording, reconnect, and diagnostics controls beside the video. Full-screen controls appear over a dark fade; **More** opens the less common actions. Tap the video or press OK on the TV remote to show the controls. **Previous** and **Next** cycle through favorite channels, wrapping at the ends. **Guide** or Android Back returns to the channel list without stopping playback. **Diagnostics** shows player state, actual buffered seconds, recent incoming transfer rate, seconds since the last received byte, network type, recent load-error category, dropped frames, stall count, video bitrate when available, and reconnect attempts.
5. In **Settings → Playback**, choose Low latency, Balanced, or Stable buffering. Larger buffers can reduce short interruptions at the cost of live delay. Changes apply on the next stream. Auto reconnect retries network and generic timeout errors. It reconnects a playing stream after 15 seconds of continuous buffering, or a new stream after 30 seconds, with up to five attempts per unstable session. **Playback logs** keep at most 200 sanitized events in app-private preferences and can be cleared.
6. Select **Record** for a direct MPEG-TS stream. The player reconnects through the recorder's local relay. Press **Stop recording** to finalize it.
7. Open **Recordings** to play or delete saved segments.

### Sports prototype

Sports shows live matches in the [selected competitions](SPORTS_PLAN.md#initial-competition-coverage), International TV listings when a LiveSoccerTV match page can be paired, and matching channels from your playlist. Selecting a game shows its playable playlist channels first; on TV they sit beside a mini player, while on a phone they appear below the game. Possible matches stay separate for checking. **Browse international broadcasters** reveals source stations, starting with Argentina, Israel, USA, and any matched stations; **Show all countries** reveals the full listing. Use **Match another playlist channel** to save a station alias when automatic matching misses a stream. No account, API key, or paid service is required. Listings and channel-match accuracy still need validation on the Xiaomi during real games.

### TV Guide

Open **TV Guide** from Home or Live TV. Browse the timeline on TV or Now & Next on a phone, select a programme for details, and use **Watch live** to tune its channel. The app discovers XMLTV from the saved M3U or Xtream account. If the guide stays empty, add an XMLTV URL under **Settings → TV Guide (EPG)**. Listings are matched by playlist guide ID.

On seekable live streams, the player's **More** menu offers **Back 30s** and **Go live**. **Start over** appears when the current programme's start is still in the stream's seekable window.

The app stores playlist sources, including any provider tokens, in app private storage. It does not export them or include them in USB metadata. Only use streams for which playback and recording are authorized. The app does not bypass DRM or provider limits.

## Test status

- Provider API authentication, live catalog retrieval, and a short MPEG-TS stream probe succeeded without displaying credentials or stream URLs.
- The user reports that v0.1.1 on an Android phone successfully imported channels, played a stream, and recorded.
- v0.11.0 adds one-press channel switching, selected-channel scrolling, player actions beside the TV mini player, compact full-screen controls, and a phone channel list. The APK builds and unit tests pass; the new layout still needs a device check.
- v0.11.1 shortens recovery from repeated Xiaomi stalls and automatically retries the timeout errors observed on the device. The APK builds and unit tests pass; its recovery behavior still needs a device check.
- v0.11.2 adds safe stream-transfer diagnostics to the player and Sentry so future Xiaomi stalls can be separated into data starvation, network loss, source errors, and decoder symptoms. The APK, unit tests, and lint pass; device measurements are still needed.
- v0.13.5 shows the live match list before loading international channels, reveals the channel list only after selecting a match, and limits fixture refresh to 25 seconds. In the full player, Previous and Next cycle through that match's listed channels in order.
- v0.13.4 recognizes the playlist's `IS` Israel prefix, confirms its Sport 3 UHD stream as a match for Internazionale–Genoa, and keeps Yes Sport 3 and numbered DIRECTV Sports streams as possible matches. A short Sport 3 UHD stream probe returned valid MPEG-TS packets; the programme on screen still needs device confirmation.
- v0.13.3 adds Coppa Italia fixtures and verifies that Internazionale–Genoa pairs with its International TV page, which lists Israeli Sport 3 and DIRECTV Sports Argentina.
- v0.13.2 adds DFB Pokal fixtures and pairs ESPN's FC Cologne with Köln in International TV listings, as checked against the Holstein Kiel–Köln fixture.
- v0.13.1 puts playable playlist channels first under each live game, keeps possible matches separate, and matches Israeli Sport 1 playlist name variants without confusing Sport 2.
- v0.13.0 adds country-by-country International TV lookups for live Sports matches, with source labels, a country toggle, and ESPN fallback when a match page cannot be paired. Live data and channel-match quality still need validation on device.
- v0.12.0 adds a no-cost Sports prototype for the agreed leagues and UEFA competitions. It uses free web fixture and partial broadcaster data, matches station names to playlist channels, and allows manual station mapping.
- Xiaomi USB recording, recording replay, long sessions, and standby behavior have not been tested yet.

## Current limits

- Sports uses ESPN fixtures and on-device LiveSoccerTV International TV lookups where a match page can be paired. The fallback ESPN broadcast list is mainly US-focused. The page format may change, and channel matches have not yet been measured against the real playlist. A web listing identifies a broadcaster, not proof that a particular playlist stream is currently carrying the game. LiveSoccerTV permits copying its content for personal use with source acknowledgement; assess reuse terms before distributing this integration beyond personal use.
- Recording accepts direct MPEG-TS only. HLS segment capture, scheduled recording, local time shift, VOD grouping, and signed releases remain future work in the plan.
- Buffering controls can absorb short interruptions or reconnect a stalled session; they cannot repair a persistently slow or unavailable provider stream. Stable mode requests a larger buffer but does not guarantee that a live source can fill it; it may increase live delay and memory use.
- A recording is segmented about every 30 seconds at a TS program association table packet. Segment playback and USB write behavior require testing on the target Xiaomi firmware and drive.
- Recordings interrupted by process death are marked partial on next launch. No automatic restart occurs.
- The app limits concurrent live viewing to the recording channel. No connection budget for other channels is assumed.
- HTTP playlist and stream URLs are allowed for provider compatibility; HTTPS should be preferred because HTTP may expose provider credentials and media on the network.
