# APK updates through GitHub Releases

**Current release:** [Personal IPTV v0.13.16](https://github.com/santichuit/IPA/releases/tag/v33). The public `latest.json` and APK download without GitHub authentication; the published manifest matches the built APK's size and SHA-256 digest.

The app checks `https://github.com/santichuit/IPA/releases/latest/download/latest.json` when opened and at most once every six hours. The Home screen shows a new version when one is available. Settings can check immediately, download, verify, and open Android's installer.

The repository is public so a device can fetch the release assets without a GitHub login. Playlist URLs and server credentials stay in app-private data on the device and are not included in the release.

Android updates require the same package name and signing certificate, and a suitable version code. The updater also checks the HTTPS bucket path, SHA-256, APK size, package name, version code, and certificate before offering installation. Android may require **Allow from this source** and an explicit install confirmation. There is no silent install or Google Play dependency.

## First update

Install v0.5.0 manually once on devices running v0.4.0 or earlier, because v0.4.0 points to an unpublished Cloud Storage URL and earlier versions have no updater. Use the APK URL in the published manifest, or `adb install -r app/build/outputs/apk/debug/app-debug.apk` from a connected computer. Existing app data remains only when Android accepts the update under the same signing certificate.

If the in-app download on v0.8.0 or v0.9.0 shows a generic "Download or verification failed" message, install v0.10.0 manually from GitHub Releases. On some Android firmware, `getPackageArchiveInfo` does not populate `signingInfo` when only `GET_SIGNING_CERTIFICATES` is requested. v0.10.0 requests both signing flags and checks the legacy signatures as a verified fallback. Its updater also reports the failed stage and offers to open the APK in a browser.

To verify the fixed updater on a device already running v0.10.0, use Settings → App updates to install v0.10.1. The new version emits an allowlisted "App started" Sentry log on launch.

Version 0.11.0 updates the TV and phone watching layouts. Devices on v0.10.1 can install it through Settings → App updates; the new layout has not yet been checked on the Xiaomi streamer.

Version 0.11.1 reduces the reconnect wait for a stream that was already playing and retries generic playback timeouts. Devices on v0.11.0 can install it through Settings → App updates.

Version 0.11.2 records safe playback health measurements at buffering, stall, and error events, and shows them in the player diagnostics overlay. Devices on v0.11.1 can install it through Settings → App updates.

Version 0.13.4 adds Sports match discovery with International TV broadcaster matching and includes DFB Pokal and Coppa Italia. Its real-playlist matching was checked against Internazionale–Genoa and Holstein Kiel–Köln; whether each selected stream shows the expected match must be confirmed on the device.

Version 0.13.5 displays the live fixture list before international lookup, reveals channels after a match is selected, caps fixture refresh at 25 seconds, and makes player Previous and Next cycle through that match's listed channels.

Version 0.13.6 adds TV and Phone viewing modes, stops hidden playback, and adds a two-channel split view with selectable audio. Phone mode floats the primary live channel on devices that support Android picture-in-picture. This release also includes Adaptive buffering for direct MPEG-TS and Sentry playback continuity measurements.

Version 0.13.7 keeps touch controls on phones and remote controls on TVs regardless of the playback mode selected under **When you leave the app**.

Version 0.13.8 fixes a player startup crash when Adaptive buffering is enabled.

Version 0.13.9 adds channel names and separate playback diagnostics for both players in split view, including interruption duration and buffer, transfer, and frame statistics.

Version 0.13.10 detects missing video output while the playback clock advances, logs the first rendered frame from each player, and can restart a stalled video player while keeping its learned Adaptive target.

Version 0.13.11 refreshes a saved remote M3U or Xtream source daily when Android can schedule network access. The current playlist stays available if refresh fails, and favorites survive for channels with matching IDs. Player diagnostics label incoming traffic as an average over roughly ten seconds.

Version 0.13.12 shows today's football fixtures in the device time zone. Open a match for its channel listings. Live matches show the source's game clock where available, and playlist channels rank by last observed video resolution or an estimate from the channel name.

Version 0.13.13 adds an XMLTV guide with a timeline on TV and Now/Next on phones. It can discover the XMLTV source from the playlist or Xtream account, and supports a manual URL in Settings. Seekable live streams expose rewind and Go live, and offer Start over when the guide's programme start is still in the live window.

Version 0.13.14 keeps XMLTV discovery on the saved playlist provider, prioritizes its Xtream XMLTV endpoint, and reports guide request errors and matching coverage.

Version 0.13.15 uses LiveSoccerTV for the football schedule, score, live minute, and country-by-country broadcaster listings. Each fixture opens its own TV listing, including local broadcasters and matches found in the playlist.

Version 0.13.16 loads larger XMLTV guides from the saved IPTV provider and tries its XMLTV endpoint before downloading the M3U header again. Playlist refresh also recovers guide IDs following commas in quoted M3U metadata while preserving existing channel identities.

## Publish

The publish script creates a GitHub Release in `santichuit/IPA` with a versioned APK and `latest.json`. It verifies the APK signing certificate and version first. GitHub's stable latest-release link lets installed clients find new versions.

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-17
export PATH="$JAVA_HOME/bin:$PATH"
./gradlew testDebugUnitTest assembleDebug
scripts/publish-github-update.sh --dry-run
scripts/publish-github-update.sh
```

The script refuses to publish an APK with a different signing certificate or to reuse an existing version code. Each later release must increase `versionCode` in `app/build.gradle.kts`. The current signing certificate comes from this workspace's `~/.android/debug.keystore`; back up that keystore securely before updating from another machine. A different key will not update existing installations in place. The APK is currently a debug build for private testing; set up a stable release signing process before wider distribution.

## Cloud Storage alternative

The earlier `scripts/publish-update.sh` script can publish to Google Cloud Storage if billing is enabled. The selected Google Cloud project currently has no active billing account, so no Cloud Storage bucket was created.
