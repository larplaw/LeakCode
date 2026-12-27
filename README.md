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

The current release is **v2.1.0**, a signed release APK for Android 8.0+ (API 26+).
You can also browse the [Releases](https://github.com/larplaw/LeakCode/releases)
page for release notes and assets.

1. Download `LeakCode-v2.1.0.apk`.
2. Allow installs from unknown apps for your browser or file manager.
3. Install it on your Android device. Package name: `dev.leakcode`.

The release APK is large (roughly 127 MB and up) because the full universal
Termux APK is embedded as the fallback lane runtime, along with the small
same-signature lane companion APK. Both install offline with no Play Store
dependency.

If you previously installed a debug or locally built copy signed with another
key, uninstall it first. Release builds use the LeakCode release key.

---

## What it does

| Area | State |
|---|---|
| Built-in Free models | 10 live keyless models from OpenCode's `opencode.ai/inference/openai/v1` catalog; default `deepseek-v4.1-flash-free`; no `Authorization` header is sent; handles SSE and non-stream JSON replies; retired model ids forward to the default |
| BYOK and custom providers | OpenRouter, Groq, DeepSeek, Cerebras, Together presets plus any custom OpenAI-compatible base URL/model; keys are optional for local servers; keys stay in Keystore-backed encrypted preferences |
| Streaming chat and recovery | SSE streaming, finish-reason detection, two-stage proof, classified walls (Clock, Size, Down, Unauthorized, Policy, Fatal), hold and resume, failover across the ordered provider list |
| LeakCode Access | Local access is always on: auto-continue on `finish_reason=length` (up to 4 times), auto-resume after a wall, rotate on usage limits, fresh WARP first, Shield, and live guard counters (strikes, repairs, last decision). No account, no subscription, no payment |
| Companion lane (preferred) | A small same-signature companion app (`dev.leakcode.lane`) runs `libzapplane.so` in its own UID foreground service on `127.0.0.1:41988`, protected by the signature permission `dev.leakcode.lane.permission.DRIVE` |
| Embedded Termux fallback | Full universal Termux APK (113.9 MB) embedded, SHA-256 verified and installed via FileProvider; `RUN_COMMAND` starts the `zapp_lane` arm64 binary as the fallback when the companion cannot be installed |
| WARP exit rotation | Fresh Cloudflare WARP registration plus WireGuard tunnel for the installed lane UID(s) only (companion preferred, Termux fallback), proved through the lane trace; fallback through custom SOCKS5/HTTP proxy, Tor, and clean direct; dead routes restore direct |
| Local WebUI | Foreground service bound only to `127.0.0.1:41990` with a random 48-hex token; view active chat, send messages, start/select chats, rotate exit, clear lockout, refresh state. Token can be copied from Settings |
| Setup QR | Share or scan setup QR codes carrying provider names, endpoints and model ids only. API keys, WARP credentials and lane secrets are never included |
| Updates | Settings checks `github.com/larplaw/LeakCode` releases with a numeric version compare and opens the release page; it never downloads or installs an APK automatically |
| Display | AMOLED black switch and 85%-120% UI scale applied immediately across chat, setup and settings |
| Shizuku Protect | Optional Shizuku user-service shell runs Protect: disable Transsion power killers (RMS only with Shield), whitelist LeakCode and the lane runtime from Doze, active standby bucket, allow background activity. Never required for chat or engine setup |
| Compaction | 85 percent trigger and `Size` retry use deterministic sliding-window trimming to about 60 percent of the active model's window; failover recomputes the ratio for the target provider's window |
| Stop and cancel | The send button becomes Stop during a reply and cancels the OkHttp call, keeping partial text |
| Sessions | Auto-save to app-private `files/conversations.json` (newest 50, atomic replace); drawer lists chats with New chat, Clear current chat, and Delete; search spans every saved session |
| Multi-provider management | Settings lists providers in failover order with Add, Edit, Up, Down, Make primary, and Remove; the model picker promotes a matching profile and preserves its key |
| Interface | Red on near-black monospace theme with bundled JetBrains Mono, Lucide line icons, sessions tabs and drawer, slash commands, model picker with favorites and recent, flat settings pages, Haze glass panels (20dp blur, 65% tint, hairline borders) with a solid fallback and a Glass effect switch in Appearance, gentle seasonal effects with a Performance mode fallback |

### Using LeakCode

- **First launch, chat works immediately:** a standard-user card opens first,
  then the optional engine setup screen. Chat and your selected provider work
  without the engine; tap *Continue to chat* at any time. If you want exit
  rotation, that screen can stage the small same-signature companion lane APK
  (with the embedded universal Termux APK as fallback), pair Termux
  `RUN_COMMAND` only for that fallback, grant WARP VPN consent for WARP
  rotation, and start the lane on `127.0.0.1:41988`. Shizuku Protect is
  optional and never blocks chat; install and start Shizuku only if you want
  its background keep-alive. Starting the lane does not register a fresh WARP
  exit during onboarding; that stays deferred to the first wall or a manual
  rotate.
- **Chat:** the app starts on the built-in keyless Free model. No key is
  required for Free models.
- **Model picker:** tap the model row to search and switch between the Free
  catalog, favorites, BYOK preset catalogs, and a custom model id for the current
  endpoint.
- **Providers:** Settings > Providers lists providers in failover order with the
  primary tag. Add provider appends a failover profile; edit changes name,
  endpoint, model, and key with inline validation and a masked API key. Row
  actions reorder or remove it; at least one provider is always kept. The
  primary serves new turns. A Down wall fails over down the list.
- **Sessions and tabs:** the top strip holds the sessions button, one tab per
  open session, and + for a new chat. Closing a tab only closes the tab and
  offers Undo; sessions stay saved until you delete them. Open tabs, their
  order, and the active tab survive restart. Open the drawer for search,
  Pinned / Today / Yesterday / date groups, New chat, Clear, Delete, Rename,
  Pin and Share. Settings and the version number sit at the bottom of the
  drawer. Sidebar layout in Preferences hides the tab strip.
- **Interface:** Settings > Preferences covers layout, tab position, Enter key,
  thinking, model footer, auto-continue, and haptics. Appearance covers font
  size 12-16, Glass effect, AMOLED black, UI scale, wrap code, reduce motion,
  and holiday effects. Long-press a message for Copy or Share. Type `/` in the
  composer for the filtered command list (`/new`, `/sessions`, `/models`,
  `/providers`, `/settings`, `/share`, `/clear`).
- **Stop:** while a reply is streaming, the send button becomes Stop and aborts
  the request.
- **LeakCode Access:** Settings > LeakCode Access shows the local access state,
  guard strikes/repairs, and the recovery switches: auto-continue, auto-resume,
  rotation on usage limits, fresh WARP first, Shield, and the egress mode
  (`warp`, `custom`, `tor`, `clean`). Custom mode takes a `host:port` proxy and
  SOCKS5 or HTTP type. Clearing lockout also cancels pending auto-resume and
  auto-continue jobs.
- **Lane pairing:** Settings > Engine & recovery has Install lane companion,
  Allow WARP VPN, Start / restart lane, plus the Termux fallback actions
  (Install Termux, Allow relay, Enable external apps) and Shizuku Protect.
  Pairing is optional and only needed for exit rotation. Uninstall any other
  Termux before installing the fallback because it uses the `com.termux`
  package. If the lane or pairing drops later, chat keeps working directly and
  the lane can be restarted here or finished during a later session. Shizuku
  Protect is optional here and remains a manual action.
- **Setup QR:** Settings > Setup QR shares the current provider setup as a QR
  image or opens the camera scanner to import one. Imported providers have no
  keys; add keys locally if a provider needs one. Keys are never put in a QR
  payload.
- **Local WebUI:** Settings > Local WebUI starts a foreground loopback server
  and shows the token. Open the dashboard on the same device, or copy the
  token into another local browser tab at `http://127.0.0.1:41990/`. The
  dashboard only listens on loopback and requires the token for API calls.
- **Updates:** Settings > About > Check for updates reads the latest LeakCode
  GitHub release. It does not auto-install; Open releases opens the release
  page for manual verification and download.
- **Exit rotation:** on by default while LeakCode Access is on. The top-bar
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
- **Live breaker inspector.** Provider management lives in Settings > Providers.
- **Bundled Shizuku.** Protect requires the Shizuku app and its server running;
  LeakCode only binds the user service after you grant permission.
- **Automatic APK download or installation.** The update checker only reports
  and links to the GitHub release.
- **Remote WebUI access.** The dashboard binds only to `127.0.0.1`.
- **API keys in setup QR codes.** That is intentionally unsupported.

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
- Setup QR payloads contain only provider name, endpoint and model id. They
  never include API keys or lane/WARP secrets. QR sharing uses Android's chooser
  and a FileProvider URI for the generated PNG.
- The local WebUI binds only `127.0.0.1`, requires a random per-install token for
  every API call, sets a strict content security policy on its page, and contains
  no API keys or WARP private keys in its snapshots. The token is kept in
  app-private preferences.
- Network traffic goes to your configured provider endpoints, the built-in
  OpenCode inference endpoint, Cloudflare's WARP registration API and trace
  endpoint when fresh WARP rotation runs, the lane's Tor/custom exits when you
  select them, the local loopback lane at `127.0.0.1:41988`, the local WebUI at
  `127.0.0.1:41990`, and `api.github.com` only when you tap Check for updates.
  Custom endpoints may use HTTP (for example a local server); prefer HTTPS for
  remote providers.
- The companion APK is signed with the same release key as LeakCode. Its lane
  service requires the signature permission `dev.leakcode.lane.permission.DRIVE`.
  The embedded lane binary and Termux fallback are served from loopback-only
  payloads. Fresh WARP credentials live in app-private preferences; old
  registrations are deleted after a new exit is proven.

---

## Build

Requirements: JDK 17 and the Android SDK (compile SDK 35). The Gradle wrapper
(8.9) is committed.

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

`:app:assembleRelease` also builds the `:lane-companion` release APK and embeds
it as `assets/companion/lane.apk`; the embedded Termux fallback is committed as
three asset parts. Unit tests are pure JVM and use MockWebServer for SSE, auth,
proof, cancel, update and WebUI protocol behavior, so no device is needed.

Release builds are signed only when the signing environment variables are set.
Without them `assembleRelease` writes unsigned APKs. Both app and companion read
the same variables.

| Variable | Purpose |
|---|---|
| `LEAKCODE_RELEASE_STORE_FILE` | Absolute path to the release keystore (PKCS12/JKS). Do not commit it. |
| `LEAKCODE_RELEASE_STORE_PASSWORD` | Keystore password |
| `LEAKCODE_RELEASE_KEY_ALIAS` | Signing key alias |
| `LEAKCODE_RELEASE_KEY_PASSWORD` | Key password |

CI (`.github/workflows/android-release.yml`) runs the unit tests, builds the
signed release APK with repository secrets, verifies the app signature, uploads
the APK artifact, and publishes or updates the GitHub Release on pushes to
`master`.

---

## Layout

```
docs/BLUEPRINT.md              full design, invariants, milestones
docs/ROTATOR.md                exit rotator design and lane notes
docs/RELEASE_NOTES.md          release notes for the published APK
THIRD_PARTY_NOTICES.md         opencode-infinite MIT attribution
lane-companion/                same-signature dev.leakcode.lane APK module
app/src/main/java/dev/leakcode/
  MainActivity.kt              hosts the app and applies display settings
  ui/chat/ChatScreen.kt        chat, model sheet, drawer, tabs, QR scanner
  ui/chat/ChatViewModel.kt     wiring: profiles, runner, sessions, WebUI hub, guard
  ui/chat/ProviderDialog.kt    provider add/edit dialog
  ui/search/SearchScreen.kt    cross-session search
  ui/settings/SettingsScreen.kt flat settings pages (Preferences, Appearance, Providers, Models, Commands, QR, WebUI, Performance, Access, Engine, About)
  ui/theme/                    theme tokens, Haze glass panels, controls, icons, glass text fields
  ui/effects/                  seasonal effects and performance gating
  core/recovery/               RecoveryEngine, Classifier, HealthPool, Breaker, Wall, WallCore, LockoutStore
  core/rotator/                Rotator, ProxyRotator, LaneRotator, BurnedSet, TraceParser, ProxyFeed
  core/egress/                 Companion lane client, embedded Termux relay, payload server, lane manager, Cloudflare WARP register, WireGuard config, WarpController
  core/shizuku/                ShizukuShell, UserServiceHost, Protect, ProtectCommands, IUserService AIDL
  core/provider/               ProviderAdapter, OpenAiCompatAdapter, FreeModels, ProviderProfiles
  core/compact/                TokenEstimator, HistoryCompactor
  core/session/                ConversationStore (JSON session archive)
  core/settings/               DisplayPolicy (AMOLED/UI scale rules)
  core/qr/                     QrSetup codec and QrSharing image/share
  core/update/                 UpdateChecker (GitHub latest release)
  core/webui/                  loopback WebUI server, HTTP gate, models, foreground service
  core/agent/TurnRunner.kt     decision loop, proof, compaction, failover, rotation, cancel, continuation
  src/main/assets/termux/      embedded universal Termux APK split into 3 parts
  src/main/assets/lane/        embedded zapp_lane arm64 binary
  src/main/assets/webui.html   local WebUI page
```

---

## Credits

- **opencode-infinite** (MIT): **jeko**, **Richard-NDC**, **S1lent** for the wall
  taxonomy, staged proof flow, and public proxy-list rotation ideas this engine
  ports. See `THIRD_PARTY_NOTICES.md`.
- **ZappCode** by @urzappy for UX, lane and `/64` hop inspiration and the bundled
  lane payload. ZappCode payment URLs, payment QR assets and signing keys are not
  included in LeakCode. See `docs/ROTATOR.md`.
- App: **@smugglingbitcoins** and **@larplaw**.

## License

LeakCode is released under the MIT License. See `LICENSE`.
