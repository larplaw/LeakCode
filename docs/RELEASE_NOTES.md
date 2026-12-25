# LeakCode v2.0.1

LeakCode v2.0.1 removes the mandatory pairing gate and speeds up engine
startup. Chat now opens immediately and uses the selected provider directly;
the companion lane, embedded Termux fallback, WARP VPN consent and Shizuku
Protect are optional steps that can be finished at any time.

## Fixes

- **Chat is never blocked by pairing.** `EngineGate.engineReady` no longer
  checks Shizuku or Protect, and the onboarding screen always offers
  *Continue to chat* even when the lane, VPN consent or Shizuku are missing.
  Skipping first-run setup no longer returns you to the gate later.
- **Shizuku Protect is truly optional.** Onboarding no longer auto-prompts for
  Shizuku permission or auto-runs Protect. Protect remains a manual action in
  setup and Settings.
- **Faster engine start.** Onboarding starts the lane and pins provider calls
  to it without registering a fresh Cloudflare WARP identity or running the
  full rotation ladder. Fresh WARP registration and proof stay deferred to the
  first wall or manual rotate.
- **Single-flight status refresh.** The 1.5 second setup poll now coalesces
  overlapping refreshes and never calls `activateLane()` from a status read,
  so polling cannot pile up behind the lane mutex.
- **Optional lane background start.** Leaving setup starts a paired lane in
  the background when any needed VPN consent is already present. If the lane
  is skipped, provider calls use the direct route until it is started from
  Settings > Connection & recovery.
- **Docs match behavior.** README and release copy describe Shizuku Protect as
  optional and never required for chat or engine setup.

## Kept from v2.0.0

- Keyless Free models, BYOK/custom providers, streaming chat and Stop.
- Companion lane on `127.0.0.1:41988` with embedded Termux fallback.
- Fresh Cloudflare WARP exit rotation, custom SOCKS5/HTTP, Tor, clean direct,
  and automatic recovery on usage walls.
- LeakCode Access local guard counters and recovery switches with no account,
  no subscription and no payment.
- Local loopback WebUI, setup QR sharing/scanning, GitHub update check, AMOLED
  display controls, and optional Shizuku Protect.

## Install

1. Download `LeakCode-v2.0.1.apk` from this release.
2. Allow installs from unknown apps for your browser or file manager.
3. Install on Android 8.0 or newer (`dev.leakcode`).

Release builds are signed with the LeakCode release key. The embedded
companion APK is signed with the same key. If a differently signed debug copy
is installed, uninstall it first.

After installing, chat works immediately. If you want exit rotation, open the
optional engine setup (or Settings > Connection & recovery), install the lane
companion or embedded Termux fallback, allow WARP VPN when WARP rotation is on,
and start the lane. Shizuku Protect is optional.

## Known limits

- The APK is large (roughly 127 MB and up) because the full universal Termux
  APK is embedded as the fallback runtime, plus the small companion APK.
- The companion lane is arm64-only (`libzapplane.so`). Use the Termux fallback
  on devices where it cannot run.
- Both app and companion must come from the same signed release so the signature
  permission and install upgrade work.
- The local WebUI is loopback-only and stops when the app's ViewModel is
  cleared.
- Setup QR never transfers API keys; add keys locally on the destination device.
- The update checker reports and links to GitHub only; manual download and
  verification are required.
- Shizuku Protect requires the Shizuku app and its server running. LeakCode
  never bundles Shizuku.
- WARP rotation requires Android VPN consent. Fresh WARP registration uses
  Cloudflare's keyless API and may be rate limited. Tor mode uses the lane's
  built-in Tor support; the first circuit can take several seconds.
- No export/import or cloud sync for chats, no tool execution or bundled agent
  engine, and holds/turns do not resume after the app process is killed.
- Chat is single-flight (no steer or queue setting yet).
