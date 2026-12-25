# LeakCode v2.0.2

LeakCode v2.0.2 keeps chat usable without optional engine pairing and fixes
the two failure modes that made a Free-model turn look broken: a silent
long usage-limit hold and an unclear Android VPN consent prompt.

## Fixes

- **Usage-limit holds are explained in chat.** When a Free model is metered,
  the turn now adds a visible message with the provider's countdown, the exit
  rotation failure if one happened (for example missing VPN consent or an
  offline lane), and the ways out: allow WARP VPN and start the lane, add your
  own provider/API key, or tap the X button next to the input to cancel the
  wait. The status line now reads
  `Free usage limit ... auto-retry in mm:ss (tap X to cancel)` instead of the
  unexplained `Free window ... resuming`.
- **Android VPN consent has a clear flow.** `Allow WARP VPN` now opens
  Android's own system `Connection request` dialog through an activity-result
  launcher. Granting, cancelling, or a launch failure each reports what
  happened. `Open VPN settings` actions in both setup and Settings are the
  fallback when the system prompt cannot be shown. Copy in setup and Settings
  explains that the permission is used only for the lane's WARP tunnel and
  that chat works without it.
- **Settings keeps connection status fresh.** While Settings is open, lane,
  VPN consent, tunnel and pairing status refresh periodically instead of
  waiting for a manual refresh. Granting VPN consent starts the lane
  automatically when pairing is already complete.
- **No pairing gate.** Carried from v2.0.1: `EngineGate.engineReady` checks
  only lane pairing, lane health and WARP consent when needed; Shizuku Protect
  is never required. Onboarding always offers *Continue to chat*, and engine
  setup no longer registers a fresh WARP identity or runs the rotation ladder
  during startup.

## Kept from v2.0.0 / v2.0.1

- Keyless Free models, BYOK/custom providers, streaming chat and Stop.
- Companion lane on `127.0.0.1:41988` with embedded Termux fallback.
- Fresh Cloudflare WARP exit rotation, custom SOCKS5/HTTP, Tor, clean direct,
  and automatic recovery on usage walls.
- LeakCode Access local guard counters and recovery switches with no account,
  no subscription and no payment.
- Local loopback WebUI, setup QR sharing/scanning, GitHub update check, AMOLED
  display controls, and optional Shizuku Protect.

## Install

1. Download `LeakCode-v2.0.2.apk` from this release.
2. Allow installs from unknown apps for your browser or file manager.
3. Install on Android 8.0 or newer (`dev.leakcode`). Installing over v2.0.0 or
   v2.0.1 with the same release signature upgrades both the app and companion.

Release builds are signed with the LeakCode release key. The embedded
companion APK is signed with the same key. If a differently signed debug copy
is installed, uninstall it first.

After installing, chat works immediately. For exit rotation, open the optional
engine setup (or Settings > Connection & recovery), install the lane companion
or embedded Termux fallback, tap *Allow WARP VPN (system prompt)* and accept
Android's VPN dialog, then start the lane. Shizuku Protect is optional.

## Known limits

- The APK is large (roughly 127 MB and up) because the full universal Termux
  APK is embedded as the fallback runtime, plus the small companion APK.
- The companion lane is arm64-only (`libzapplane.so`). Use the Termux fallback
  on devices where it cannot run.
- Both app and companion must come from the same signed release so the signature
  permission and install upgrade work.
- The built-in Free endpoint is keyless and can enforce its own IP/account
  usage window. A fresh exit may not bypass it if the provider meters the
  account or region; use your own provider/API key for guaranteed access.
- WARP rotation requires Android VPN consent and a running lane. If another
  app already occupies `127.0.0.1:41988`, stop that lane first or expect
  LeakCode to treat it as the running lane.
- Shizuku Protect requires the Shizuku app and its server running. LeakCode
  never bundles Shizuku.
- The local WebUI is loopback-only and stops when the app's ViewModel is
  cleared.
- Setup QR never transfers API keys; add keys locally on the destination device.
- The update checker reports and links to GitHub only; manual download and
  verification are required.
- No export/import or cloud sync for chats, no tool execution or bundled agent
  engine, and in-flight holds do not resume after the app process is killed.
- Chat is single-flight (no steer or queue setting yet).
