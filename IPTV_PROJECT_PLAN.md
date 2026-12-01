# Personal IPTV & DVR — Project Plan

**Version:** 1.0
**Date:** 2026-11-30
**Status:** v0.5.0 is published as a GitHub Release with a public manifest and APK; v0.4.0 added APK verification and Android installer handoff. v0.3.0 added login, TV dashboard and guide, phone grid, and TV preview. User-reported phone import, playback, and recording passed on v0.1.1; device update flow, new UI, and Xiaomi USB testing pending.
**Primary target:** Xiaomi TV Box S (3rd Gen), Google TV
**Distribution:** Privately sideloaded Android APK
**Content source:** User-provided, authorized M3U playlist
**Recording storage:** USB flash drive (DiskOnKey)

## 1. Objective

Build a standalone, TV-first IPTV application inspired by the functionality of IPTV Smarters Pro, with an original interface and independent source code. The application must play the user's existing IPTV streams, organize live television and on-demand content, record live programs directly to USB, and eventually provide scheduling and time shifting.

The main use case is watching live TV and sports, including recording football matches and watching them later or from the beginning while recording is still in progress.

The proposed live-football discovery section is detailed in [SPORTS_PLAN.md](SPORTS_PLAN.md).

The initial solution must not require a server, cloud account, rooting, subscription to a player application, or Google Play publication. Only use streams for which playback and recording are authorized. Do not bypass DRM, provider limits or access controls.

## 2. Confirmed decisions and working assumptions

| Topic | Decision / assumption |
|---|---|
| Primary device | Xiaomi TV Box S (3rd Gen), assumed to be the user's Xiaomi streamer 3s; confirm model and firmware |
| Content | Existing M3U playlist; structure, formats and connection allowance not yet inspected |
| UI | Android TV first, remote-control friendly; mobile UI optional later |
| Deployment | Signed APK installed directly on the Xiaomi |
| Storage | User-supplied USB flash drive; no SSD required for basic recording |
| Processing | Hardware video decoding for playback; stream copy without re-encoding for recording |
| Backend | None for the first release |
| Code | Native Kotlin; original design, no modification of Smarters APK |
| CI/CD | Private GitHub repository and GitHub Actions proposed |
| Recording | Instant recording is a core requirement; scheduling and time shift follow |

All technology selections and numerical acceptance targets below are engineering proposals, not results from testing the actual device.

## 3. Target hardware and constraints

Xiaomi's published specifications for the TV Box S (3rd Gen) include:

- Quad-core Cortex-A55 CPU and Google TV.
- 2 GB RAM and 32 GB internal storage (usable storage is lower).
- Up to 4K 60 fps output; actual decoding depends on codec, profile and stream.
- Wi-Fi 6 and one USB 2.0 port.
- HDMI output and separate DC power input.

Design implications:

- Use one active hardware decoder by default.
- Avoid transcoding on the box; recording should copy original compressed media.
- Paginate large playlists and cache thumbnails with bounded memory and disk budgets.
- Keep databases and settings internally; send recording payloads to the USB drive.
- USB 2.0 bandwidth should be adequate for typical individual streams, but sustained write speed, heat and reliability of the actual flash drive must be tested.
- A switched-off TV panel is not the same as a sleeping or powered-off streamer. HDMI-CEC may affect standby. Recording cannot run without power, and recording during streamer sleep is not guaranteed.

## 4. Functional requirements

### 4.1 Onboarding and playlist management

- Import an M3U from a URL or local file, including USB where accessible.
- Support refresh, manual reload and optional periodic background refresh.
- Parse EXTINF metadata, display names, group-title, tvg-id, tvg-name, tvg-logo and optional EPG references.
- Preserve stream URLs and supported provider-specified headers; never log credentials.
- Handle BOMs, line endings, malformed records, missing logos, duplicate channels and large playlists gracefully.
- Build country/category filtering from actual playlist metadata rather than assuming a naming convention.
- Preserve favorites and preferences across refreshes using stable provider-scoped identifiers where possible.
- Distinguish live, movies and series only when the source provides sufficient signals; permit manual overrides.
- Consider Xtream-compatible APIs only if the provider supports and authorizes them. M3U is the only required integration initially.

### 4.2 Live TV and playback

- Channel categories, logos, searchable channel list, favorites and recent channels.
- Full-screen player with current channel, program title, clock, buffering status and recording indicator.
- D-pad channel switching, player controls, back navigation and audio/subtitle track selection.
- HLS and HTTP MPEG-TS support as initial targets; validate real playlist streams.
- Adaptive bitrate for supported sources; configurable buffer presets and reconnect behavior.
- Graceful errors for unavailable streams, authentication failures, unsupported codecs and provider session limits.
- Optional LibVLC fallback only if actual compatibility tests justify its extra size and complexity.

### 4.3 Movies and series

- Category browsing, poster grids, search and resume playback.
- Episode and season grouping where metadata permits it.
- Details and descriptions only when supplied by an authorized metadata source.
- Watch history and playback position stored locally.
- No automatic assumptions that every M3U exposes VOD catalogs, accurate seasons or metadata.

### 4.4 Electronic program guide (EPG)

- Import XMLTV from playlist-provided or manually configured URL; gzip support.
- Map XMLTV channel IDs to M3U tvg-id; offer manual mapping if necessary.
- Now/next program and timeline grid; display in device local time while storing timestamps in UTC.
- Refresh in background, prune expired data and handle daylight-saving changes.
- Schedule recording from EPG, with manual time-based scheduling when EPG is unavailable.

### 4.5 DVR/PVR

| Feature | Priority | Notes |
|---|---|---|
| Instant start/stop recording | P0 | Record a live channel to USB; visible REC and duration |
| Recording library | P0 | Play, list, inspect and delete completed or partial recordings |
| Record while watching same channel | P0 | Target one provider session where protocol permits |
| Recording recovery | P0 | Retain completed segments on failure and report partial status |
| Background recording | P1 | Validate Home screen/app minimization on target firmware |
| Scheduled recording | P1 | Manual times and EPG programs, subject to Android restrictions |
| Pause/rewind live TV | P1 | Bounded rolling disk buffer; opt-in |
| Chase playback | P1 | Watch from beginning while recording continues |
| Watch another channel while recording | P1 | Only if provider permits concurrent sessions |
| Recurring/series recording | P2 | EPG metadata dependent |
| Automatic football recording | P2 | Use reliable fixture and channel mapping; resolve overlaps |
| Multiple simultaneous recordings | P2 | Provider, storage and resource limits apply |

Recording is intended for accessible, authorized, non-DRM streams. Do not attempt to decrypt protected content or defeat provider restrictions.

### 4.6 Settings and diagnostics

- Playlist, EPG, storage, recording and playback settings.
- Hide unwanted groups, favorite channels and reorder preferred channels.
- USB folder selector, available-space indication where measurable, and configurable retention policy.
- Playback diagnostics: codec, resolution, estimated bitrate, buffering, network errors and reconnect counts.
- Recording diagnostics: bytes, duration, segment count, storage errors and last successful write.
- Export sanitized diagnostics on demand; no external telemetry by default.

## 5. Technology stack

| Area | Proposed technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose for TV and Android TV focus navigation |
| Playback | AndroidX Media3 ExoPlayer, MediaSession when appropriate |
| HTTP | OkHttp |
| Concurrency | Kotlin coroutines and Flow |
| Persistence | Room / SQLite; DataStore for non-sensitive preferences |
| Images | Coil, bounded caching |
| XMLTV | Streaming XML parser (XmlPullParser or equivalent) |
| Recording | Direct MPEG-TS copy and HLS segment persistence; native FFmpeg/libavformat for cases requiring remuxing |
| Native integration | Android NDK/JNI if needed; verify device-supported ABIs |
| File access | Storage Access Framework (SAF), ContentResolver and persisted URI grants |
| Scheduling | AlarmManager for recording deadlines where permitted; WorkManager for deferrable refresh/maintenance |
| DVR service | Android foreground service with applicable DVR/mediaPlayback declaration and notification |
| Build | Gradle Kotlin DSL, version catalog, reproducible dependency versions |
| Testing | JVM unit tests, Android instrumentation, local synthetic stream server and physical Xiaomi |
| Delivery | Private GitHub Actions pipeline and signed APK releases |

Use supported stable dependency versions when scaffolding the repository. Do not hardcode unverified SDK or library versions in this plan. Confirm the device API level before choosing minimum SDK, and choose an appropriate current target SDK without using an artificially old target to avoid platform restrictions.

## 6. Architecture

```mermaid
flowchart TD
    M3U[Authorized M3U provider] --> ING[Playlist importer]
    EPG[XMLTV source] --> GUIDE[EPG importer]
    ING --> DB[(Room / SQLite)]
    GUIDE --> DB
    DB --> UI[Compose for TV UI]
    UI --> CTRL[Playback and DVR controllers]
    CTRL --> SESSION[Provider session manager]
    SOURCE[Authorized stream origin] --> SESSION
    SESSION --> PLAYER[Media3 playback]
    SESSION --> REC[Recorder / shared segment ingestion]
    REC --> USB[(USB flash drive)]
    USB --> LIB[Recording library / local playback]
    LIB --> PLAYER
    DB --> SCHED[Recording scheduler]
    SCHED --> REC
    REC --> DB
```

### 6.1 Suggested modules

```text
personal-iptv/
  app/                    # TV entry point, navigation, composition root
  core-model/             # Domain models and interfaces
  core-network/           # HTTP, provider sessions, retry policies
  core-database/          # Room entities, DAOs, migrations
  core-storage/           # USB grants, file operations and quota
  feature-playlist/       # M3U import and refresh
  feature-live/           # Live TV, search and categories
  feature-player/         # Media3 playback and remote controls
  feature-epg/            # XMLTV parsing and guide UI
  feature-dvr/            # Recording service, engine, scheduler and library
  feature-vod/            # Movies, series and history
  feature-settings/       # Preferences and diagnostics
  native-recorder/        # Optional FFmpeg/JNI integration
  test-fixtures/          # Sanitized M3U/XMLTV and synthetic stream fixtures
  docs/                   # Architecture, ADRs, testing and deployment
  .github/workflows/      # CI and release pipelines
  README.md
  gradle/libs.versions.toml
```

Logical modules can start as packages in fewer Gradle modules to reduce build overhead. Split modules as the codebase grows.

## 7. Recording engine design

### 7.1 Protocol-specific recording

The application must not capture the screen or decode and re-encode video merely to record it.

**HTTP MPEG-TS:** one upstream reader writes compressed packets to sequential files. When sharing that same upstream connection with the player, expose recorded segments or a bounded local relay to Media3. Simply launching a separate ExoPlayer and FFmpeg process against the origin would normally open two upstream sessions.

**HLS:** fetch authorized media playlist updates and persist media segments in sequence, along with initialization segments, timing, discontinuities and audio/subtitle tracks as applicable. Use a shared segment cache or local playlist when the live player and recorder must share upstream requests. An HLS stream can involve multiple HTTP requests even though it represents one logical viewing session. Provider accounting must be measured, not assumed.

**Other containers:** only support after testing. Use a maintained FFmpeg/libavformat build when direct copy is unsuitable. Stream copy/remux preserves the original compressed samples without transcoding, but a destination container might not support every source track.

Do not assume that all HLS segments are MPEG-TS: fragmented MP4 and separate rendition tracks require different handling. Start with the actual provider's format and extend support incrementally.

### 7.2 Shared stream lifecycle

- One session manager tracks active live playback, recordings and provider connection budgets.
- Session identity includes stream and required authentication/rendition configuration.
- Reference-count consumers; stopping viewing does not stop an ongoing recording.
- Prioritize uninterrupted recording over optional preview and prefetch work.
- Never retry indefinitely on authentication or connection-limit failures.
- A different channel consumes an additional logical session unless the provider explicitly supports another mode.
- For the first prototype, direct player and direct recorder may be tested separately. Enable simultaneous operation only when the shared-ingestion approach or provider allowance is verified.

### 7.3 Segmented storage

Proposed layout for MPEG-TS recordings:

```text
USB/
  IPTV/
    Recordings/
      2026-11-30_2100_<recording-id>/
        metadata.json
        index.m3u8           # generated only where valid for segment playback
        part_000001.ts
        part_000002.ts
        part_000003.ts
    Timeshift/
      <session-id>/
```

HLS/fMP4 recordings may use `.m4s`, initialization files and rendition-specific directories instead. The precise on-disk format is an implementation decision driven by the input protocol.

- Start with a 30–60 second segment target, adjusted at appropriate media boundaries. For HLS, preserve source segment boundaries where practical.
- Track segment timestamps, durations, bytes and completion status.
- Publish an index only after completed segments are durable; use temporary names or a journal where supported. SAF rename/atomicity varies by provider and must be tested.
- Align independently playable segments with keyframes and necessary program tables when feasible; arbitrary byte splits are not guaranteed to be independently seekable.
- Keep individual files safely below FAT32's 4 GiB per-file limit.
- Recover completed segments after process crash, USB removal or power failure; mark interrupted recordings as partial.
- Preserve original audio and subtitles where compatible with the source and recording format.
- Expose optional export/remux to a single MP4/MKV file later; do not promise universal container compatibility.

### 7.4 Recording state machine

```mermaid
stateDiagram-v2
    [*] --> Scheduled
    [*] --> Starting
    Scheduled --> Starting
    Scheduled --> Canceled
    Scheduled --> Missed
    Starting --> Recording
    Starting --> Failed
    Recording --> Reconnecting
    Reconnecting --> Recording
    Reconnecting --> Partial
    Recording --> Finalizing
    Recording --> Partial
    Finalizing --> Completed
    Finalizing --> Partial
```

Store state transitions in Room. On restart, reconcile stale jobs with existing USB segments; do not report a recording as complete if it was interrupted. Record actual start/end timestamps and any missing intervals.

### 7.5 Failures and recovery

- Retry transient network failures with bounded exponential backoff and jitter.
- Record discontinuities/gaps and notify the user; do not silently present gaps as continuous coverage.
- Stop safely on USB removal, revoked permission, write error or low-space threshold.
- Keep existing recordings intact; no automatic fallback to filling internal storage.
- Make stop operations idempotent and finalize metadata on normal shutdown.
- Use bounded buffers and backpressure rather than unbounded RAM growth.
- Test whether a disk-backed rolling buffer can feed ExoPlayer without excessive latency.

## 8. USB flash drive and storage strategy

The USB drive is the primary video storage. Start with an existing drive; 128–256 GB is a practical capacity if buying one for occasional recordings. An SSD is an optional upgrade for frequent continuous writes, not a prerequisite.

### 8.1 Filesystems and permissions

| Filesystem | Plan |
|---|---|
| FAT32 | Baseline candidate; segment files below 4 GiB |
| exFAT | Preferred if the actual Xiaomi mounts it read/write and SAF exposes it |
| NTFS | Do not depend on it; device support is unverified |

Do not format a drive without backing up existing content. Actual USB mount and write behavior must be verified on the installed firmware.

1. Plug the drive into the Xiaomi and configure it as removable storage where offered.
2. Let the user select a dedicated IPTV recording directory through `ACTION_OPEN_DOCUMENT_TREE` if available and supported.
3. Persist URI permissions with `takePersistableUriPermission` where the provider allows it.
4. Use ContentResolver/DocumentFile or file descriptors as appropriate. A `content://` URI is not a normal filesystem path.
5. Test writing, reading, seeking, listing and deleting a sample file, including after reboot.
6. If no usable picker or write access exists, investigate supported app-specific removable storage directories and their lifecycle implications; do not request broad storage permissions by default or assume a hardcoded mount path.
7. Surface a clear setup error if no supported writable destination exists.

When using a native recorder, bridge SAF via supported file descriptors or a controlled stream adapter. Some muxers require seekable output; choose a compatible recording format or explicitly test staging/remux behavior without exhausting internal storage.

### 8.2 Capacity estimates

Formula using decimal units: `GB/hour = average Mbps × 0.45`.

| Nominal drive capacity | 720p / 3 Mbps | 1080p / 8 Mbps | 4K / 25 Mbps |
|---:|---:|---:|---:|
| 32 GB | 23.7 h | 8.9 h | 2.8 h |
| 64 GB | 47.4 h | 17.8 h | 5.7 h |
| 128 GB | 94.8 h | 35.6 h | 11.4 h |
| 256 GB | 189.6 h | 71.1 h | 22.8 h |
| 512 GB | 379.3 h | 142.2 h | 45.5 h |

These are theoretical capacities before overhead, free-space reserve and existing files. Resolution alone does not determine bitrate. A 2-hour match at 8 Mbps is approximately 7.2 GB; at 25 Mbps it is approximately 22.5 GB.

### 8.3 Quotas and retention

- Proposed default: stop new recordings below the greater of 2 GB or 5% free space when capacity is available; allow configuration.
- If SAF cannot provide reliable free-space information, enforce the app's own recording quota and handle write failures explicitly.
- Never delete user files outside the application's recording directory.
- Automatic deletion is opt-in; protect pinned recordings and active jobs.
- Suggested default time-shift window: 60 minutes, configurable or disabled. At 8 Mbps this uses roughly 3.6 GB.
- USB flash drives vary considerably in sustained write speed and endurance. Continuous time shift may justify a high-endurance drive or SSD.

## 9. Background execution and scheduled recording

Use an appropriate Android foreground service for DVR; Android's documentation explicitly lists DVR on Android TV under the `mediaPlayback` type. Include required manifest declarations and permissions for the target SDK, and an ongoing recording notification. Use a partial wake lock only when necessary, bounded to active recording and released on all exit paths. A wake lock does not guarantee that Xiaomi firmware will keep the device or network active in all standby states.

- Use WorkManager for playlist/EPG refresh, cleanup and deferrable work, not precise program start times.
- Use AlarmManager exact alarms for precise schedules only if applicable and permitted. Check permissions and background foreground-service start rules; handle denial gracefully and mark timing as best-effort where necessary.
- Persist scheduled jobs in Room. Reconcile and re-register future eligible alarms after reboot or time changes where supported.
- Android 15+ targets cannot start a mediaPlayback foreground service from `BOOT_COMPLETED`; do not assume automatic recording resumption at boot. Verify permitted paths on the target firmware.
- Proposed recording padding: 2 minutes before and 5 minutes after EPG events; user configurable, with longer sports padding available.
- Resolve conflicts using provider limits and free space; ask for priority rather than silently losing a job.
- Distinguish app minimized, screen off, TV off, streamer standby, reboot and power loss in tests.
- If the Xiaomi cannot reliably wake and record unattended, clearly label scheduled recording limitations; a separately powered recorder is an optional later alternative.

## 10. UI and remote control

### 10.1 Main navigation

```text
HOME
  Live TV | Movies | Series | EPG | Recordings | Favorites | Settings
```

Home should show current/next recording, recently viewed channels and a continue-watching row. Prioritize 10-foot readability and responsive focus over heavy visual effects.

### 10.2 Live player

```text
Channel name                     REC 00:23:14
Now: Current program             HD / audio / subtitles

                    [ Live video ]

[ Guide ] [ Channels ] [ Record / Stop ] [ Pause / Live ] [ Settings ]
```

- D-pad and OK navigate all actions; no touchscreen dependency.
- Back closes overlays before exiting playback.
- Record opens a duration or stop-at-program-end dialog; show available storage estimate if known.
- Stop recording must not stop the live player unless requested.
- Red REC status remains visible or readily accessible; never hide recording failures.
- Dedicated remote color buttons may be mapped when present, but are not required.

### 10.3 Recording library

Show title, channel, date, actual duration, file size and status (scheduled, recording, complete, partial, missed or failed). Support play, resume, rename display title, pin, and confirmed deletion. Show an explicit jump-to-live button during chase playback. Handle missing/unmounted USB media without deleting library entries.

## 11. Local data model

| Entity | Key fields |
|---|---|
| Playlist | id, displayName, source reference, refresh policy, last refresh, provider limits |
| Channel | id, playlistId, providerId, name, group, logo, tvgId, stream reference, content type |
| EpgProgram | id, channelId, startUtc, endUtc, title, description |
| Favorite | channelId, order, createdAt |
| PlaybackHistory | mediaId, position, updatedAt |
| StorageTarget | id, persisted tree URI, status, quota |
| RecordingJob | id, channelId, title, requested start/end, padding, priority, state |
| Recording | id, jobId, channelId, actual start/end, storage reference, bytes, status, error |
| Segment | recordingId, sequence, media URI, timestamp, duration, bytes, status |

Use transactional writes for metadata and migrations between database versions. Keep playlist/provider secrets out of routine diagnostics and unencrypted exports; use app-private storage with Android Keystore-backed protection as appropriate. Treat metadata on removable media as untrusted and avoid storing credentials or original authenticated URLs there.

## 12. Security, privacy and licensing

- Use authorized provider streams and respect simultaneous connection allowances.
- Never commit M3U credentials, provider URLs containing tokens, signing keys or real user data to Git.
- Keep sanitized fixtures and a `.gitignore` for local settings and secrets.
- Prefer HTTPS with normal certificate validation. If the provider requires HTTP, make the exception explicit and scoped where possible; warn that credentials/media may travel unencrypted. Never disable certificate validation globally.
- Bound playlist/EPG download sizes and parser inputs; reject unsafe schemes and sanitize filesystem names.
- Disable XML external entity processing; treat imported metadata as untrusted.
- Bind any internal relay to loopback only and prevent unauthorized local access; do not expose the IPTV provider to the LAN by default.
- No analytics, remote logging or cloud sync by default.
- Use original app name, branding and interface assets. Do not copy Smarters code or proprietary assets.
- If shipping FFmpeg, audit LGPL/GPL configuration, native build provenance, notices, source/relinking obligations as applicable. Avoid abandoned binary wrappers without a maintenance/security review.
- Store release signing material securely, outside the repository; retain a backup for future APK upgrades.

## 13. Development and deployment

### 13.1 Initial device discovery

Enable developer options and the supported ADB debugging mode on the Xiaomi. Use the pairing details shown by the device when Wireless debugging is available. Run on a trusted local network and turn debugging off after use.

```bash
# If the firmware supports modern Wireless debugging:
adb pair <DEVICE_IP>:<PAIRING_PORT>
adb connect <DEVICE_IP>:<DEBUG_PORT>

# Inspect actual device capabilities:
adb devices
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.product.cpu.abilist
adb shell df -h
adb shell sm list-volumes all
```

Some firmware exposes legacy ADB network debugging instead (`adb connect <DEVICE_IP>:5555`); use only if explicitly enabled. Device discovery commands do not prove that the application can write to USB under its own permissions.

### 13.2 Build and install

```bash
./gradlew lint testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat
```

Use Android Studio or Android command-line tools, a supported JDK, and the checked-in Gradle wrapper. Configure TV launcher intent (`LEANBACK_LAUNCHER`), TV banner, non-required touchscreen and appropriate device features. Verify the app appears in the Google TV launcher and works with the actual remote.

### 13.3 CI/CD

```mermaid
flowchart LR
    PUSH[Push / pull request] --> CHECK[Lint and unit tests]
    CHECK --> BUILD[Build debug APK]
    BUILD --> TAG[Release tag]
    TAG --> SIGN[Build and sign release APK]
    SIGN --> RELEASE[Private GitHub release + checksum]
```

- Pin CI actions and dependency versions; use minimal token permissions.
- Run tests and build on every PR; publish signed APK only from approved release workflow/tag.
- Keep signing secrets in protected CI secrets or sign locally; never expose secrets to untrusted PRs.
- Upload APK, checksum, version and release notes; verify upgrade preserves data and USB grants where supported.
- CI cannot substitute for physical-device playback, USB and standby tests.

## 14. Implementation roadmap

### Phase 0 — Feasibility and discovery (P0)

- [ ] Confirm device model, Android API level, ABI and firmware.
- [ ] Connect existing DiskOnKey, test FAT32/exFAT where appropriate, and verify read/write after reboot.
- [ ] Obtain a sanitized representative M3U sample and optional XMLTV sample.
- [ ] Identify actual stream protocols, codecs, provider connection allowance and recording permissions.
- [ ] Build a minimal APK with one stream player and a small USB write/read test.
- [ ] Prove a short recording, then replay it from USB.
- [ ] Test background behavior and standby separately; record results.

**Exit gate:** actual Xiaomi plays an authorized stream and can create and replay a recording on the selected USB drive. Otherwise resolve the storage/format blocker before building a full DVR UI.

### Phase 1 — Usable TV player and instant recording (P0)

- [ ] Create project, tests, CI and original app identity.
- [ ] Implement M3U URL/file import, local database, categories and search.
- [ ] Implement remote-friendly live player, favorites and track selection.
- [ ] Implement USB folder setup and persisted permissions.
- [ ] Implement protocol-specific recording, session budgeting, start/stop and recording indicator.
- [ ] Implement segmented library, playback and deletion.
- [ ] Implement interruption handling and sanitized diagnostics.
- [ ] Build and install signed v0.1 APK.

**Exit gate:** reliable end-to-end live playback and instant USB recording; one-session watch/record proven or explicitly restricted.

### Phase 2 — EPG and advanced DVR (P1)

- [ ] XMLTV import, mapping and TV guide.
- [ ] Manual and EPG scheduled recordings, recording padding and conflict handling.
- [ ] Background recording and lifecycle recovery on actual firmware.
- [ ] Time-shift rolling buffer, pause/rewind and chase playback.
- [ ] Watch another channel while recording when provider limits permit.
- [ ] Storage quota, retention and reliable reconnect policies.
- [ ] Movies, series, resume playback and history where metadata supports them.

**Exit gate:** EPG and scheduler are usable, real standby constraints documented, and time shift passes sustained tests.

### Phase 3 — Premium and optional features (P2)

- [ ] Recurring/series recording.
- [ ] Automatic football match recording using reliable fixtures and channel mappings.
- [ ] Optional additional stream formats or LibVLC fallback.
- [ ] Multi-view only after hardware and provider capacity testing.
- [ ] Provider failover where authorized and configured.
- [ ] Optional phone UI and shared library features.
- [ ] Optional export/remux of segmented recordings.
- [ ] Optional always-on DVR server if local scheduling proves unreliable.

## 15. Acceptance tests and proposed quality targets

These are initial goals for measurement, not guaranteed performance or completed tests. Capture firmware, stream bitrate, format, USB model and network conditions with each run.

| Test | Proposed pass criteria |
|---|---|
| Install / launch | APK installs, appears in TV launcher, and all screens navigable with D-pad |
| Playlist ingestion | Parse representative real playlist plus synthetic 50,000-entry input without crash or UI freeze |
| Refresh | Favorites survive refresh; malformed entries are reported/skipped safely |
| Playback | 60 minutes of supported HD playback without app-induced crash or sustained memory growth |
| 4K | Play supported 4K stream; record it without transcoding if source and disk sustain it |
| Channel switching | Median start under 3 seconds on known healthy test streams; report p95 and separate provider delay |
| USB persistence | Write and replay a test file after unplug/replug and reboot, with permission recovery if needed |
| Instant recording | Record 2 hours of HD while watching, then play the full recording; no app-induced gaps under stable test conditions |
| Session budget | Verify watch+record on same channel stays within authorized provider allowance; block excess sessions |
| FAT32 | Record total content beyond 4 GiB with individual files below limit |
| Network drop | Recover when origin returns; explicitly mark missing intervals |
| USB removal/full | Stop cleanly, preserve finalized segments, never silently fill internal storage |
| App process death | Reconcile state; recover completed segments and mark incomplete job as partial |
| Background | Confirm ongoing recording when pressing Home for a sustained session |
| Scheduling | Test foreground, Home screen, TV off, streamer standby, reboot and denied exact-alarm permission separately |
| Schedule timing | Proposed within 10 seconds of requested start on awake, permitted device with healthy network; measure separately in standby |
| Time shift | Pause, resume, seek backward and jump live using bounded storage |
| EPG | Verify time zones, DST, mapping, conflicts and missing EPG fallback |
| Upgrade | Install signed next release without losing favorites, library or settings |
| Secrets | No real provider credentials in repo, logs, export, USB metadata or CI artifacts |

Include unit tests for parsers, identifier stability, quotas, schedule overlap, state transitions and retry policies; integration tests with a synthetic HTTP/TS/HLS origin; and physical-device tests for decoder and storage behavior. Test fixtures should be self-generated or appropriately licensed.

## 16. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Xiaomi cannot grant write access to removable storage | Phase 0 SAF/device test; investigate supported app-specific storage before committing to full DVR implementation |
| USB sleeps, overheats, wears out or writes too slowly | Sustained write test, bounded buffer, storage error handling; use SSD/high-endurance media if necessary |
| Provider allows one session only | Shared ingestion or authorized single-session mode; block incompatible concurrent features |
| Provider HLS format differs from assumptions | Inspect actual playlist, select protocol-specific strategy; avoid claiming universal recording compatibility |
| Scheduled recording misses events during sleep | Test device states, communicate limits, consider optional always-on server |
| 2 GB RAM constrains guide, images and playback | Streaming parsers, paging, bounded caches, no default transcoding/multi-view |
| EPG data inaccurate or absent | Manual schedules, configurable mapping/padding and explicit missing data |
| Power loss or interrupted write | Segmented files, journal/reconciliation, partial status |
| Native FFmpeg dependency/licensing complexity | Prefer direct supported formats first; maintain auditable native build if needed |
| Provider credentials leak | Keystore-backed storage where appropriate, redaction, no secrets in Git or USB metadata |

## 17. Optional future server (not part of initial deployment)

Only revisit if the Xiaomi's standby behavior, storage or concurrency makes local DVR inadequate. A separately powered laptop/NAS could run Docker, a small scheduler/API, FFmpeg and local disk storage; the same APK could act as a client. Optional secure remote access through a private VPN such as Tailscale. This would improve independence from TV power state but add maintenance, electricity and security responsibilities. No backend is required for the current plan.

## 18. Open questions / inputs needed

1. Is the exact device Xiaomi TV Box S (3rd Gen), and what Android version does it run?
2. What USB drive capacity, filesystem and sustained write performance are available?
3. Is the playlist a local M3U file or an M3U URL? Can a sanitized representative sample be supplied?
4. Which actual stream formats, codecs and audio tracks are in use?
5. Does the provider expose an XMLTV guide, and does it permit recording and simultaneous sessions?
6. How important is recording while the streamer is asleep versus while only the television panel is off?
7. What app name, language and visual branding should be used? Defaults: temporary English name and original TV-first design.

Do not share real playlist usernames, passwords, tokens or signed URLs in chat or source control. Configure actual secrets locally on the device or in a private development environment.

## 19. Primary technical references

- [Xiaomi TV Box S (3rd Gen) official specifications](https://www.mi.com/global/product/xiaomi-tv-box-s-3rd-gen/specs/)
- [Xiaomi TV Box S (3rd Gen) official FAQ](https://www.mi.com/uk/support/faq/details/KA-567165/)
- [Media3 ExoPlayer supported formats](https://developer.android.com/media/media3/exoplayer/supported-formats)
- [Media3 HLS support](https://developer.android.com/media/media3/exoplayer/hls)
- [Android foreground service types, including DVR on TV](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Media3 background playback](https://developer.android.com/media/media3/session/background-playback)
- [Android Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files)
- [Android alarm scheduling](https://developer.android.com/develop/background-work/services/alarms/schedule)
- [Android TV development](https://developer.android.com/training/tv)
- [FFmpeg legal and licensing considerations](https://ffmpeg.org/legal.html)

Hardware specifications, Media3 format support and Android DVR foreground-service classification were checked against official sources for this plan. Exact firmware behavior, USB compatibility, provider features and recording performance have not been measured. Other reference links are provided for implementation guidance; consult their current requirements when coding.

## 20. Definition of done for first release

A signed, installable APK on the actual Xiaomi imports the existing authorized M3U, browses and plays live channels through the TV remote, records a supported stream directly to the user's DiskOnKey without re-encoding, and plays that recording from its library. It handles storage and network failures visibly, respects provider session limits, and requires no external server. Scheduling and time shifting are explicitly later milestones unless their device feasibility is demonstrated earlier.
