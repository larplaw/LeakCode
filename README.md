# LeakCode

**App by @smugglingbitcoins (Discord) and @larplaw (GitHub)**

Android client for a coding agent built around a provider-failover recovery
engine, in a black-glass red and white theme. It works out of the box with
built-in keyless **Free** models on OpenCode's inference endpoint, or bring your
own keys to any OpenAI-compatible provider.

> Recovery means: classify the wall, compact context, rotate the exit, hold the
> prompt, or fail over to another configured provider. LeakCode ships no API
> keys; optional fresh Cloudflare WARP registrations are created on-device when
> it rotates an exit and are deleted after the new exit is proven.

---

## Download

**[Download the latest release APK](https://github.com/larplaw/LeakCode/releases/latest)**

The current release is **v1.1.0**, a signed release APK for Android 8.0+ (API 26+).
You can also browse the [Releases](https://github.com/larplaw/LeakCode/releases)
page for release notes and assets.

1. Download `LeakCode-v1.1.0.apk`.
2. Allow installs from unknown apps for your browser or file manager.
3. Install it on your Android device. Package name: `dev.leakcode`.

The release APK is large (roughly 130 MB or more) because the full universal
Termux APK is embedded so Termux installs offline with no Play Store dependency.

If you previously installed a debug or locally built copy signed with another
key, uninstall it first. Release builds use the LeakCode release key.

---

## What it does

| Area | State |
|---|---|
| Built-in Free models | 56 keyless models from OpenCode's `opencode.ai/inference/openai/v1` catalog; default `deepseek-v4.1-flash-free`; no `Authorization` header is sent; handles SSE and non-stream JSON replies |
| BYOK and custom providers | OpenRouter, Groq, DeepSeek, Cerebras, Together presets plus any custom OpenAI-compatible base URL/model; keys are optional for local servers; keys stay in Keystore-backed encrypted preferences |
| Streaming chat and recovery | SSE streaming, finish-reason detection, two-stage proof, classified walls (Clock, Size, Down, Unauthorized, Policy, Fatal), hold and resume, failover across the ordered provider list |
| OpenCode Unlimited | Master switch plus auto-continue on `finish_reason=length` (up to 4 times), auto-resume after a wall, rotate on usage limits, fresh WARP first, and Shield. Auto-resume clears lockout state, backs off on ZappCode's wall ladder (15s to 240s), rotates, and sends `continue` |
| Embedded Termux and lane | Full universal Termux APK (113.9 MB) embedded, SHA-256 verified and installed via FileProvider; `zapp_lane` arm64 binary served over loopback to Termux and started through `RUN_COMMAND`; lane listens on `127.0.0.1:41988` |
| Exit rotation | Fresh Cloudflare WARP registration plus WireGuard tunnel for `com.termux` only, proved through the lane trace; fallback ladder of custom SOCKS5/HTTP proxy, Tor, and clean direct. Mode changes poke the lane to reload immediately; dead routes restore direct |
| Shizuku Protect | Optional Shizuku user-service shell runs Protect: disable Transsion power killers (RMS only with Shield), whitelist LeakCode and Termux from Doze, active standby bucket, allow background activity |
| Compaction | 85 percent trigger and `Size` retry use deterministic sliding-window trimming to about 60 percent of the active model's window; failover recomputes the ratio for the target provider's window |
| Stop and cancel | The send button becomes Stop during a reply and cancels the OkHttp call, keeping partial text |
| Sessions | Auto-save to app-private `files/conversations.json` (newest 50, atomic replace); drawer lists chats with New chat, Clear current chat, and Delete; search spans every saved session |
| Multi-provider management | Settings lists providers in failover order with Add, Edit, Up, Down, Make primary, and Remove; the model picker promotes a matching profile and preserves its key |
| Interface | Black glass, brand red and white, red L branding, gentle seasonal effects with a Performance mode fallback |

### Using LeakCode

- **First launch, pair the engine first:** a standard-user card opens first,
  then the pairing gate checks the engine. LeakCode stages and installs its
  embedded Termux APK, asks for Termux `RUN_COMMAND`, copies the one-line
  external-apps setup, pairs Shizuku and applies Protect, asks for WARP VPN
  consent, and starts the lane with a fresh WARP exit. Chat unlocks only when
  Termux, the lane, Shizuku Protect and (while WARP rotation is on) VPN consent
  are all paired, so free models, rotation and auto-resume work from the first
  message.
- **Chat:** the app starts on the built-in keyless Free model. No key is
  required for Free models.
- **Model picker:** tap the model row to search and switch between the Free
  catalog, favorites, BYOK preset catalogs, and a custom model id for the current
  endpoint.
- **Providers:** Settings > Models & provider > *Primary provider settings* edits
  the primary endpoint, model, and key. *Add provider* appends a failover
  profile. Row actions reorder or remove it; at least one provider is always
  kept. The primary serves new turns. A Down wall fails over down the list.
- **Sessions:** open the navigation drawer for saved chats, *New chat*, *Clear
  current chat*, and per-session Delete. The search action in the top bar
  searches the active transcript and all saved sessions.
- **Stop:** while a reply is streaming, the send button becomes Stop and aborts
  the request.
- **OpenCode Unlimited:** Settings > OpenCode Unlimited controls auto-continue,
  auto-resume, rotation on usage limits, fresh WARP first, Shield, and the
  egress mode (`warp`, `custom`, `tor`, `clean`). Custom mode takes a
  `host:port` proxy and SOCKS5 or HTTP type.
- **Connection setup:** the same steps live in Settings > Connection & recovery
  for re-pairing later: Install Termux, Allow relay, Enable external apps,
  Allow WARP VPN, Start / restart lane, then Allow Shizuku and Protect device.
  Uninstall any other Termux first because the embedded installer uses the same
  `com.termux` package. If the lane, Termux pairing or Shizuku drops later,
  LeakCode returns to the pairing gate until the engine is live again.
- **Exit rotation:** on by default while OpenCode Unlimited is on. The top-bar
  action rotates manually. Free usage limits are tied to the exit address, so a
  429 or Clock wall rotates through fresh WARP, custom, Tor, and clean exits,
  then holds or auto-resumes.

### Not implemented yet

These are not claimed as working:

- **Export/import or cloud sync of sessions.** The archive is local JSON only.
- **Process-death turn resume.** `TurnState` is in memory; chat transcripts
  persist, active holds and in-flight turns do not.
- **Tool execution, a hosted agent server, or a bundled local engine.** Chat
  sends conversations directly to the selected provider.
- **Steer or queue during a turn.** Chat is single-flight.
- **Separate Providers screen or live breaker inspector.** Provider management
  lives in Settings.
- **Bundled Shizuku.** Protect requires the Shizuku app and its server running;
  LeakCode only binds the user service after you grant permission.

---

## Privacy and security

- LeakCode ships no API keys and uses no telemetry.
- The built-in Free endpoint never receives an `Authorization` header, even if
  a key was left in preferences. Blank-key BYOK and local endpoints also omit
  auth.
- Provider profiles and API keys are stored in Keystore-backed
  `EncryptedSharedPreferences`. Legacy single-provider keys are migrated and
  removed.
- Chat transcripts are stored unencrypted in app-private
  `files/conversations.json`. No backup is allowed (`android:allowBackup="false"`).
  Export, import, and app lock are not implemented.
- Network traffic goes to your configured provider endpoints, the built-in
  OpenCode inference endpoint, Cloudflare's WARP registration API and trace
  endpoint when fresh WARP rotation runs, the lane's Tor/custom exits when you
  select them, and the local loopback lane at `127.0.0.1:41988`. Custom
  endpoints may use HTTP (for example a local server); prefer HTTPS for remote
  providers.
- The lane binary is served from a loopback-only payload server on a random
  port with a 60 second lifetime and at most 8 connections. Fresh WARP
  credentials live in app-private preferences; old registrations are deleted
  after a new exit is proven.

---

## Build

Requirements: JDK 17 and the Android SDK (compile SDK 35). The Gradle wrapper
(8.9) is committed.

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

Unit tests are pure JVM and use MockWebServer for SSE, auth, proof, and cancel
behavior, so no device is needed.

Release builds are signed only when the signing environment variables are set.
Without them `assembleRelease` writes an unsigned APK.

| Variable | Purpose |
|---|---|
| `LEAKCODE_RELEASE_STORE_FILE` | Absolute path to the release keystore (PKCS12/JKS). Do not commit it. |
| `LEAKCODE_RELEASE_STORE_PASSWORD` | Keystore password |
| `LEAKCODE_RELEASE_KEY_ALIAS` | Signing key alias |
| `LEAKCODE_RELEASE_KEY_PASSWORD` | Key password |

CI (`.github/workflows/android-release.yml`) runs the unit tests, builds the
signed release APK with repository secrets, verifies the signature, uploads the
APK artifact, and publishes or updates the GitHub Release on pushes to
`master`.

---

## Layout

```
docs/BLUEPRINT.md              full design, invariants, milestones
docs/ROTATOR.md                exit rotator design and parity notes
docs/RELEASE_NOTES.md          release notes for the published APK
THIRD_PARTY_NOTICES.md         opencode-infinite MIT attribution
app/src/main/java/dev/leakcode/
  MainActivity.kt              hosts the app
  ui/chat/ChatScreen.kt        chat, model sheet, drawer, tabs
  ui/chat/ChatViewModel.kt     wiring: profiles, runner, sessions, settings
  ui/chat/ProviderDialog.kt    provider add/edit dialog
  ui/search/SearchScreen.kt    cross-session search
  ui/settings/SettingsScreen.kt settings, provider list and failover order, credits
  ui/theme/                    black-glass theme, icons, glass text fields
  ui/effects/                  seasonal effects and performance gating
  core/recovery/               RecoveryEngine, Classifier, HealthPool, Breaker, Wall, WallCore, LockoutStore
  core/rotator/                Rotator, ProxyRotator, LaneRotator, BurnedSet, TraceParser, ProxyFeed
  core/egress/                 Embedded Termux relay, payload server, lane manager, Cloudflare WARP register, WireGuard config, WarpController
  core/shizuku/                ShizukuShell, UserServiceHost, Protect, ProtectCommands, IUserService AIDL
  core/provider/               ProviderAdapter, OpenAiCompatAdapter, FreeModels, ProviderProfiles
  core/compact/                TokenEstimator, HistoryCompactor
  core/session/                ConversationStore (JSON session archive)
  core/agent/TurnRunner.kt     decision loop, proof, compaction, failover, rotation, cancel, continuation
  src/main/assets/termux/      embedded universal Termux APK split into 3 parts
  src/main/assets/lane/        embedded zapp_lane arm64 binary
```

---

## Credits

- **opencode-infinite** (MIT): **jeko**, **Richard-NDC**, **S1lent** for the wall
  taxonomy, staged proof flow, and public proxy-list rotation ideas this engine
  ports. See `THIRD_PARTY_NOTICES.md`.
- **ZappCode** by @urzappy for UX and `/64` hop mechanics inspiration (design
  only; no ZappCode code is used). See `docs/ROTATOR.md`.
- App: **@smugglingbitcoins** and **@larplaw**.

## License

LeakCode is released under the MIT License. See `LICENSE`.
