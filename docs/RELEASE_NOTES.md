# LeakCode v1.1.0

LeakCode v1.1.0 is the embedded-Termux, embedded-WARP release. It keeps the
keyless Free model chat from v1.0.0 and adds the ZappCode-style exit rotation
stack, OpenCode Unlimited auto-recovery, and Shizuku Protect.

## Highlights

- **Engine-first onboarding.** First launch opens on a standard-user card,
  then a pairing gate modeled on ZappCode. LeakCode embeds and installs Termux,
  requests `RUN_COMMAND`, copies the one-line external-apps setup, pairs
  Shizuku and applies Protect, requests WARP VPN consent, and starts the lane
  with a fresh WARP exit. Chat unlocks only after Termux, the lane, Shizuku
  Protect and WARP consent are paired, so the app no longer drops you into a
  chat before its engine is ready. The gate returns automatically if the lane
  or pairing drops later.
- **OpenCode Unlimited recovery.** A master switch plus granular toggles for
  auto-continue on token exhaustion (`finish_reason=length`), auto-resume after
  a wall, rotation on usage limits, fresh WARP first, and Shield.
- **Auto-continue.** When a model stops at its output limit, LeakCode sends
  `continue` automatically (bounded to 4 times) so long answers keep going.
- **Auto-resume.** After a final wall (429, free usage limit, exhausted
  failover, or transport failure), LeakCode clears client lockout state and
  lane flags, backs off on the wall ladder (15s, 30s, 60s, 120s, 240s, capped
  at 5 minutes), rotates the exit when the lane is up, and sends `continue`.
- **Embedded Termux.** The full Termux APK (113.9 MB, all ABIs) ships inside the
  app, staged and SHA-256 verified, installed through FileProvider. Termux's
  `RUN_COMMAND` relay starts and updates the lane from inside the app.
- **Embedded lane proxy.** The `zapp_lane` arm64 binary is served from a
  loopback-only payload server to Termux and runs on `127.0.0.1:41988`.
  Provider requests route through it so Termux's sockets ride LeakCode's
  WireGuard tunnel.
- **Fresh Cloudflare WARP rotation.** Registers a fresh keyless WARP peer with
  `api.cloudflareclient.com/v0a2302`, builds a WireGuard config that includes
  only `com.termux`, brings the tunnel up through WireGuard's `GoBackend`, and
  proves the new exit through the lane proxy trace. Old registrations are
  deleted after the new exit is proven; failures roll back cleanly.
- **Lane modes.** Egress mode picker with `warp`, `custom` (SOCKS5 or HTTP
  proxy), `tor`, and `clean`. Mode changes are written to
  `~/.zapp/lane/egress_mode.json` and poked through a lane CONNECT so the lane
  reloads immediately. Switching away from WARP brings the tunnel down so
  custom/Tor/clean exits do not silently ride WARP.
- **Connection and recovery card.** Live status for lane, exit IP, WARP
  tunnel, VPN consent, Termux install, RUN_COMMAND permission, and Shizuku.
  Buttons walk through install Termux, allow relay, enable external apps,
  allow WARP VPN, start or restart lane, allow Shizuku, and run Protect.
- **Shizuku Protect.** Binds the Shizuku user service (`IUserService` with
  explicit transaction IDs) and runs ZappCode's Protect command set: disable
  Transsion power killers (RMS only with Shield), whitelist LeakCode and Termux
  from Doze, set active standby bucket, and allow background activity.
- **Free model fixes.** The OpenAI-compatible adapter now handles non-stream
  JSON responses and emits finish reasons, so free endpoints that ignore
  `stream: true` still work and token exhaustion is detected.

## Install

1. Download `LeakCode-v1.1.0.apk` from this release.
2. Allow installs from unknown apps for your browser or file manager.
3. Install on Android 8.0 or newer (`dev.leakcode`).

If you previously installed a debug build signed with a different key, uninstall
it first. Release builds are signed with the LeakCode release key.

After installing, the app walks through the pairing gate in order:

1. Install Termux (uninstall any other Termux first).
2. Allow relay (grant Termux RUN_COMMAND).
3. Copy and paste the one-line external-apps setup in Termux, then come back.
4. Pair Shizuku and apply Protect (or install/start Shizuku if needed).
5. Allow WARP VPN (Android VPN consent dialog).
6. Start the engine; the lane comes up and a fresh WARP exit is proved.
7. Tap Continue to chat once every step is paired.

The same controls remain in Settings > Connection & recovery for re-pairing.

## Known limits

- The APK is large (roughly 130 MB or more) because the full universal Termux
  APK is embedded. This is intentional so Termux installs offline with no Play
  Store dependency.
- Shizuku Protect requires the Shizuku app and its server running. LeakCode
  never bundles Shizuku.
- WARP rotation requires Android VPN consent. Fresh WARP registration uses
  Cloudflare's keyless API and may be rate limited.
- Tor mode uses the lane's built-in Tor support; the first circuit can take
  several seconds.
- No export/import or cloud sync for chats, no tool execution or bundled agent
  engine, and holds/turns do not resume after the app process is killed.
- Chat is single-flight (no steer or queue setting yet).
