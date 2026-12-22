# LeakCode

**App by @smugglingbitcoins (Discord) and @larplaw (GitHub)**

Android client for a coding agent built around a provider-failover recovery
engine, in a black-glass red and white theme. It works out of the box with
built-in keyless **Free** models on OpenCode's inference endpoint, or bring your
own keys to any OpenAI-compatible provider.

> Recovery means: classify the wall, compact context, rotate the exit, hold the
> prompt, or fail over to another configured provider. LeakCode ships no keys
> and never rotates identities.

---

## Download

**[Download the latest release APK](https://github.com/larplaw/LeakCode/releases/latest)**

The current release is **v1.0.0**, a signed release APK for Android 8.0+ (API 26+).
You can also browse the [Releases](https://github.com/larplaw/LeakCode/releases)
page for release notes and assets.

1. Download `LeakCode-v1.0.0.apk`.
2. Allow installs from unknown apps for your browser or file manager.
3. Install it on your Android device. Package name: `dev.leakcode`.

If you previously installed a debug or locally built copy signed with another
key, uninstall it first. Release builds use the LeakCode release key.

---

## What it does

| Area | State |
|---|---|
| Built-in Free models | 56 keyless models from OpenCode's `opencode.ai/inference/openai/v1` catalog; default `deepseek-v4.1-flash-free`; no `Authorization` header is sent |
| BYOK and custom providers | OpenRouter, Groq, DeepSeek, Cerebras, Together presets plus any custom OpenAI-compatible base URL/model; keys are optional for local servers; keys stay in Keystore-backed encrypted preferences |
| Streaming chat and recovery | SSE streaming, two-stage proof, classified walls (Clock, Size, Down, Unauthorized, Policy, Fatal), hold and resume, failover across the ordered provider list |
| Compaction | 85 percent trigger and `Size` retry use deterministic sliding-window trimming to about 60 percent of the active model's window; failover recomputes the ratio for the target provider's window |
| Stop and cancel | The send button becomes Stop during a reply and cancels the OkHttp call, keeping partial text |
| Exit rotator | On a Clock wall, burn the metered exit, rotate through public HTTP proxy lists, prove the candidate through the routed client, and retry the same provider; dead proxy routes restore direct |
| Sessions | Auto-save to app-private `files/conversations.json` (newest 50, atomic replace); drawer lists chats with New chat, Clear current chat, and Delete; search spans every saved session |
| Multi-provider management | Settings lists providers in failover order with Add, Edit, Up, Down, Make primary, and Remove; the model picker promotes a matching profile and preserves its key |
| Interface | Black glass, brand red and white, red L branding, gentle seasonal effects with a Performance mode fallback |

### Using LeakCode

- **First launch:** the app starts on the built-in keyless Free model. No key is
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
- **Exit rotation:** on by default. Toggle it in the provider dialog under
  *Rotate exit on a metered wall*. The top-bar action rotates manually. Free
  usage limits are tied to the exit address, so a 429 or Clock wall rotates the
  exit or holds until the stated window when rotation is disabled.

### Not implemented yet

These are not claimed as working:

- **WARP/WireGuard or Tor exit lanes.** The rotator uses public HTTP proxy lists
  only.
- **Export/import or cloud sync of sessions.** The archive is local JSON only.
- **Process-death turn resume.** `TurnState` is in memory; chat transcripts
  persist, active holds and in-flight turns do not.
- **Tool execution, a hosted agent server, or a bundled local engine.** Chat
  sends conversations directly to the selected provider.
- **Steer or queue during a turn.** Chat is single-flight.
- **Separate Providers screen or live breaker inspector.** Provider management
  lives in Settings.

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
  OpenCode inference endpoint, and the public HTTP proxy lists used by the exit
  rotator. Custom endpoints may use HTTP (for example a local server); prefer
  HTTPS for remote providers.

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
  core/recovery/               RecoveryEngine, Classifier, HealthPool, Breaker, Wall
  core/rotator/                Rotator, ProxyRotator, BurnedSet, TraceParser, ProxyFeed
  core/provider/               ProviderAdapter, OpenAiCompatAdapter, FreeModels, ProviderProfiles
  core/compact/                TokenEstimator, HistoryCompactor
  core/session/                ConversationStore (JSON session archive)
  core/agent/TurnRunner.kt     decision loop, proof, compaction, failover, rotation, cancel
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
