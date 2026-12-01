# Optional OpenVPN client

## User requirements

- Import a local `.ovpn` profile, including its inline certificates and key.
- Keep VPN off by default. Show actual connecting, connected, and error states; provide Connect and Disconnect controls.
- Offer two modes: **Personal IPTV only** and **entire device**. Remember the chosen mode, but never reconnect automatically without an explicit setting and Android consent.
- Route playback, playlist import, update checks, sports data, diagnostics, and recording traffic through the tunnel in app-only mode. Route all Android app traffic in device mode.
- Never include profile contents, credentials, private keys, or server URLs in logs, Sentry events, backups, or update artifacts.

## Implementation

1. Embed an OpenVPN protocol engine in the APK. Android `VpnService` provides the TUN interface but does not implement OpenVPN. Use a current, auditable Android OpenVPN build and verify its artifact hash and source license before distribution.
2. Use the system file picker for `.ovpn` import. Reject oversized files and configurations that refer to missing sidecar files. Store the profile in private, encrypted app storage with backups disabled. Support username/password separately when the profile requires them; never store them in plain preferences.
3. Call `VpnService.prepare()` on Connect and handle the Android permission result. Start the engine only after consent. The engine's service owns the tunnel lifecycle and foreground notification.
4. For **Personal IPTV only**, configure `VpnService.Builder.addAllowedApplication(packageName)`. For **entire device**, do not add an allowed-app list. Configure IPv4 and IPv6 routes and DNS from the server push; verify both families to avoid leaks. Protect the VPN server socket from its own tunnel.
5. Connect before starting or reconnecting playback when the user enables VPN. On tunnel loss, show a disconnected/error state; app-only mode should stop or block playback until the user chooses whether to continue directly. Switching scope requires reconnecting.
6. Test both modes on phone and Xiaomi: public IP before/after, IPv4/IPv6 and DNS, stream playback, reconnect, app backgrounding, Android permission revocation, and updating over the current APK.

## Distribution and size

The evaluated `ics-openvpn` Android engine package is about 33 MB before APK integration. ABI-specific APKs can reduce download size, but the existing GitHub updater currently distributes one universal APK and must be adapted before using splits. The engine is GPL-licensed; publishing an APK with it requires a corresponding source distribution and license review.

## Current status

The engine has **not** been integrated. The external download stalled on a slow connection and the incomplete file was removed. Do not show an enabled VPN toggle or publish an APK claiming VPN support until the engine is included and a real tunnel is verified.
