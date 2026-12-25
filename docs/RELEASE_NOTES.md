# LeakCode v2.0.0

LeakCode v2.0.0 is the companion-lane, local-dashboard release. It keeps the
keyless Free model chat, provider failover, exit rotation, LeakCode Access
recovery and Shizuku Protect from the previous release, and adds a smaller same-signature
lane runtime, a loopback WebUI, setup QR sharing, a release update check,
display controls, and safer auto-job cancellation.

## Highlights

- **Companion lane first.** A small same-signature companion APK
  (`dev.leakcode.lane`) runs `libzapplane.so` in its own UID foreground service
  on `127.0.0.1:41988`. LeakCode starts and configures it through the signature
  permission `dev.leakcode.lane.permission.DRIVE`. The WARP WireGuard tunnel
  includes only the installed lane UID(s), so LeakCode's own sockets stay direct.
  The embedded universal Termux APK remains the fallback when the companion
  cannot be installed.
- **Companion onboarding.** First-run pairing stages the bundled companion APK,
  asks for install permission when needed, and continues automatically after
  install. Termux fallback controls stay available in Settings > Connection &
  recovery.
- **LeakCode Access status.** Settings replaces subscription-style wording with
  local Access status and live guard counters (strikes, repairs, last decision).
  Recovery switches cover auto-continue, auto-resume, rotate on usage limits,
  fresh WARP first, Shield, and egress modes. There are no payment links, payment
  QR assets, accounts or subscriptions.
- **Auto-job cancellation.** Clearing a lockout, stopping an active turn, or
  clearing the ViewModel now cancels pending auto-resume and auto-continue jobs
  and resets pending flags, so old timers cannot fire after a manual action.
- **Local WebUI.** A foreground service binds only to `127.0.0.1:41990` with a
  random per-install token. The dashboard can view the active transcript,
  sessions and status, send messages, start a chat, select a session, rotate the
  exit, clear lockout and refresh. Every API call requires the token. It serves
  no API keys or WARP private keys.
- **Setup QR.** Share the current provider setup as a QR image or scan a setup
  QR with the bundled camera scanner. Payloads carry provider name, endpoint and
  model id only; API keys are never included. Imported providers start keyless.
- **GitHub update check.** Settings > About checks the latest
  `larplaw/LeakCode` GitHub release with a numeric version comparison and opens
  the release page. It never downloads or installs an APK automatically.
- **Display controls.** An AMOLED black switch and 0.85x-1.20x UI scale apply
  immediately across chat, setup and settings without a restart.
- **Exit rotation.** Fresh Cloudflare WARP registration and WireGuard tunnel for
  the installed lane UID(s), proved through the lane; fallback ladder of custom
  SOCKS5/HTTP, Tor and clean direct. Mode changes poke the lane to reload
  immediately; dead routes restore direct. The bundled lane is shared by the
  companion and the Termux fallback.
- **Keep from the previous release.** Keyless Free models, BYOK/custom providers, streaming
  chat and Stop, auto-continue up to four times, auto-resume with wall-ladder
  backoff, compaction, multi-provider failover, local session archive and search,
  Shizuku Protect, and guard observability.

## Install

1. Download `LeakCode-v2.0.0.apk` from this release.
2. Allow installs from unknown apps for your browser or file manager.
3. Install on Android 8.0 or newer (`dev.leakcode`).

If you previously installed a debug build signed with a different key, uninstall
it first. Release builds are signed with the LeakCode release key. The embedded
companion APK is signed with the same key.

After installing, the pairing gate walks through:

1. Install lane companion (preferred), or use Install Termux fallback.
2. Allow lane pairing; Termux fallback also needs `RUN_COMMAND` and external
   apps enabled.
3. Pair Shizuku and apply Protect (or install/start Shizuku if needed).
4. Allow WARP VPN when WARP rotation is on.
5. Start the lane; the engine comes up on `127.0.0.1:41988` with a proved exit.
6. Tap Continue to chat once every required step is paired.

The same controls remain in Settings > Connection & recovery for re-pairing.
Settings is also where Display, LeakCode Access, Setup QR, Local WebUI and
About/updates live.

## Known limits

- The APK is large (roughly 127 MB and up) because the full universal Termux
  APK is embedded as the fallback runtime, plus the small companion APK. This is
  intentional so the lane installs offline with no Play Store dependency.
- The companion lane is arm64-only (`libzapplane.so`). Use the Termux fallback
  on devices where it cannot run.
- Both app and companion must come from the same signed release so the signature
  permission and install upgrade work. Uninstall an older differently signed
  copy first.
- The local WebUI is loopback-only. It is not a remote dashboard and stops when
  the app's ViewModel is cleared.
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
