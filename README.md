# LeakCode

**App by @smugglingbitcoins (Discord) · @larplaw (GitHub)**

Android client for a coding agent built around a provider-failover recovery engine,
in a black-glass red/white theme. It works out of the box with built-in keyless
**Free** models on OpenCode's inference endpoint, or bring your own keys to any
OpenAI-compatible provider.

> Recovery means: classify the wall, rotate the exit, compact context, hold the
> prompt, or fail over to another configured provider. LeakCode ships no keys and
> never rotates identities. See `docs/ROTATOR.md` and `docs/BLUEPRINT.md`.

---

## Status

What the current debug APK implements:

| Area | State |
|---|---|
| Built-in Free models | **Done** — 56 keyless models from OpenCode's `opencode.ai/inference/openai/v1` catalog, default `deepseek-v4.1-flash-free`; no `Authorization` header is sent |
| BYOK / custom providers | **Done** — OpenRouter, Groq, DeepSeek, Cerebras, Together presets plus custom base URL/model; API key optional for local servers; keys in Keystore-backed encrypted prefs |
| Streaming chat + recovery | **Done** — SSE streaming, two-stage proof, classified walls (Clock/Size/Down/Unauthorized/Policy/Fatal), hold/resume, failover across the ordered provider list |
| Compaction | **Done** — 85% trigger and `Size` retry use deterministic sliding-window trimming (`HistoryCompactor`) to ~60% of the active model's window |
| Stop / cancel | **Done** — Stop button during a turn cancels the OkHttp call, keeping partial streamed text |
| Exit rotator | **Done (proxy lists)** — on a Clock wall burn the metered exit, rotate through public HTTP proxy lists, prove through the routed client, retry the same provider; dead routes restore direct |
| Sessions | **Done (local JSON)** — conversations auto-save to `files/conversations.json` (newest 50, atomic temp-file replace); drawer lists sessions with New chat / Clear / Delete; search spans every saved session |
| Multi-provider failover UI | **Done** — Settings → Models & provider lists the failover order with Add, Edit, Up, Down, Make primary, Remove; model picker promotes matching profiles and preserves failover keys |
| Black-glass UI | **Done** — black glass, brand red/white, red L branding, gentle seasonal effects with Performance mode fallback |

Not yet implemented (not claimed as working):

- **WARP/WireGuard or Tor exit lanes.** The rotator uses public HTTP proxy lists only.
- **Export/import or cloud sync of sessions.** Local JSON archive only.
- **Process-death turn resume.** `TurnState` lives in an in-memory `TurnStore`; chat transcripts persist, active holds/turns do not.
- **Tool execution, hosted agent server, or local Termux engine.** Chat currently sends conversations directly to the selected provider.
- **Separate Providers screen, live breaker inspector, or steer/queue settings.** Multi-provider management lives in Settings; chat is single-flight.

## Using LeakCode

- **First launch:** the app starts on the built-in keyless Free model; no key is needed.
- **Model picker:** tap the model row to search and switch between the Free catalog,
  favorites, BYOK preset catalogs, and a custom model id for the current endpoint.
- **Providers:** Settings → Models & provider → *Primary provider settings* edits the
  primary endpoint/model/key. *Add provider* appends a failover profile; row actions
  reorder or remove it (at least one provider is always kept). The primary serves new
  turns; a Down wall fails over down the list.
- **Sessions:** open the navigation drawer for saved chats, *New chat*, *Clear current
  chat*, and per-session Delete. Search from the top bar searches all saved sessions.
- **Stop:** while a reply is streaming, the send button becomes Stop and aborts the request.
- **Exit rotation:** on by default; toggle it in the provider dialog under *Rotate exit
  on a metered wall*. The top-bar action rotates manually. Free usage limits are tied
  to the exit address, so a 429/Clock wall rotates the exit or holds until the stated
  window when rotation is disabled.

## Layout

```
docs/BLUEPRINT.md              full design, invariants, milestones
docs/ROTATOR.md                exit-rotator design and parity notes
app/src/main/java/dev/leakcode/
  MainActivity.kt              hosts the app
  ui/chat/ChatScreen.kt        chat, model sheet, drawer, tabs
  ui/chat/ChatViewModel.kt     wiring: profiles, runner, sessions, settings
  ui/chat/ProviderDialog.kt    provider add/edit dialog
  ui/search/SearchScreen.kt    cross-session search
  ui/settings/SettingsScreen.kt settings, provider list/failover order, credits
  ui/theme/                    black-glass theme, icons, glass text fields
  ui/effects/                  seasonal effects and performance gating
  core/recovery/               RecoveryEngine, Classifier, HealthPool, Breaker, Wall
  core/rotator/                Rotator, ProxyRotator, BurnedSet, TraceParser, ProxyFeed
  core/provider/               ProviderAdapter, OpenAiCompatAdapter, FreeModels, ProviderProfiles
  core/compact/                TokenEstimator, HistoryCompactor
  core/session/                ConversationStore (JSON session archive)
  core/agent/TurnRunner.kt     decision loop, proof, compaction, failover, rotation, cancel
```

## Build

Gradle wrapper (8.9) is committed. With JDK 17 and the Android SDK installed:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

CI (`.github/workflows/android-debug.yml`) runs the same command on pushes to
`master` and uploads the debug APK artifact. Unit tests are pure JVM and use
MockWebServer for SSE/auth/cancel behavior, so no device is required.

## Credits

- MIT attribution: **jeko**, **Richard-NDC**, **S1lent** — `opencode-infinite`
  (wall taxonomy, staged proof, and the proxy-list rotation flow this rotator ports).
- UX and `/64` hop mechanics inspired by **ZappCode** by @urzappy (design only;
  no ZappCode code is used). See `docs/ROTATOR.md`.
- App: **@smugglingbitcoins**, **@larplaw**.
