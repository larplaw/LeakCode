# LeakCode — Blueprint

**App by @smugglingbitcoins (Discord) · @larplaw (GitHub)**

Android client for a coding agent, built around a **provider-failover recovery engine**
with a black-glass red/white UI. No leaked keys, no shared credentials: use the
built-in keyless **Free** models or bring your own key to any OpenAI-compatible
provider. The current V2 app routes provider calls through a companion-first
loopback lane (embedded Termux fallback), rotates exits with fresh Cloudflare
WARP/WireGuard, custom proxy, Tor or clean modes, and exposes a token-gated
loopback WebUI (see `docs/ROTATOR.md`).

---

## 1. Product summary

| | |
|---|---|
| Platform | Android 8.0+ (API 26), Kotlin + Jetpack Compose |
| Transport | Companion lane service (`dev.leakcode.lane`) on `127.0.0.1:41988` with embedded Termux fallback; direct provider calls when the lane is off |
| Core differentiator | A recovery engine that classifies every failure and reacts correctly instead of showing a red error |
| Providers | Built-in keyless Free catalog (OpenCode inference endpoint) plus user-added BYOK/custom OpenAI-compatible profiles in failover order |
| Local surfaces | Token-gated loopback WebUI (`127.0.0.1:41990`), setup QR import/share (no keys), GitHub release update check, AMOLED and UI-scale display controls |
| Telemetry | None. Session transcripts stay in the app's local JSON archive; provider profiles/keys stay in encrypted prefs. |

Current implementation snapshot: streaming chat with Stop/cancel, searchable
model sheet (Free catalog + favorites + BYOK presets + custom id), multi-provider
profiles/failover, two-stage proof, compaction, hold/resume within the process,
exit rotation with companion/Termux lane modes and fresh WARP/WireGuard, Shizuku
Protect, guard counters, setup QR, loopback WebUI, update check, display
preferences, and up to 50 persisted chat sessions. Not implemented yet: tool
calls, Room persistence, export/import, process-death turn resume, hosted server
engine split, steer/queue during a turn.

### Explicit non-goals

Written into the README so nobody expects otherwise:

- No bundled or harvested API keys. The built-in Free endpoint is OpenCode's
  public keyless inference endpoint; BYOK keys are supplied by the user.
- No multi-account rotation on a single provider.
- No MITM of TLS, no gate proxy.

Exit rotation **is** in scope as of the rotator milestone: on a Clock wall the
engine asks `core/rotator` for a fresh exit, burns the metered one, and retries
the same provider (see `docs/ROTATOR.md`). `RecoveryEngine` still has no network
or routing code — it only returns `Decision.Rotate`; the runner owns the call.
A committed proxy route that fails with `Wall.Down` restores direct and retries
the same provider once.

---

## 2. What we borrow, and from whom

| Idea | Source | License | How we use it |
|---|---|---|---|
| Staged pipeline where each stage must prove itself | ZappCode (design) | n/a, reimplemented | Health checks before a turn, not after |
| Two-stage proof: candidate, then through the real path | opencode-infinite | MIT | **Probe** a provider cheaply, then confirm with a 1-token completion |
| Cheap supply generation decoupled from expensive proof | ZappCode (design) | n/a | Probe pool refreshes while idle; turns only consume proven entries |
| Wall taxonomy: clock vs size vs identity | both | MIT / design | clock / size / down / auth |
| `wakeAt` written at classification time | ZappCode (design) | n/a | Invariant R2 below |
| Steer vs Queue while a turn is running | both | MIT / design | Future UX target; current chat is single-flight with Stop |
| Compaction at the engine's own ceiling | both | MIT / design | 85% of the provider's stated window |
| Device-code sign-in UX | ZappCode (design) | n/a | For optional cloud sync of *settings only* |

About screen must carry: MIT attribution to jeko / Richard-NDC / S1lent for
`opencode-infinite`, and a "UX inspired by ZappCode" line.

---

## 3. Architecture

```
┌────────────────────────── Android app (Compose) ──────────────────────────┐
│  Chat  ·  Sessions  ·  Providers  ·  Settings  ·  About                    │
│                                                                            │
│  ┌────────────────────────── AgentCore ─────────────────────────┐          │
│  │  TurnRunner ── RecoveryEngine ── Compactor ── ToolHost       │          │
│  │        │              │                                      │          │
│  │        └── ProviderRegistry ── health pool ── circuit breaker │          │
│  └──────────────────────────────────────────────────────────────┘          │
│           │                              │                                 │
│   JSON ConversationStore (sessions)   EncryptedSharedPreferences (profiles)  │
└───────────┼────────────────────────────────────────────────────────────────┘
            │
   Direct HTTPS/SSE to configured provider endpoints (Free or BYOK)
   [future] Hosted remote server / local Termux engine
```

**Hard boundary:** `RecoveryEngine` may only *choose a provider, wait, compact, or
stop*. It has no API to mutate network routing. That is enforced by the module's
interface, not by discipline — see §6.

---

## 4. Module layout

Current app and companion modules:
```
app/src/main/java/dev/leakcode/
  MainActivity.kt, ui/WelcomeScreen.kt
  ui/chat/                  ChatScreen, ChatViewModel, ProviderDialog, MessageContent
  ui/search/SearchScreen.kt cross-session search
  ui/settings/              SettingsScreen (effects + provider/failover list + About)
  ui/theme/, ui/effects/    black-glass theme, icons, glass fields, seasonal effects
  core/agent/               TurnRunner (recovery loop, proof, compaction, failover, rotate, cancel)
  core/recovery/            RecoveryEngine, Classifier, HealthPool, Breaker, Decision/Wall/TurnState
  core/compact/             TokenEstimator, HistoryCompactor
  core/provider/            ProviderAdapter, OpenAiCompatAdapter, FreeModels, ProviderProfiles
  core/rotator/             Rotator, ProxyRotator, BurnedSet, TraceParser, ProxyFeed
  core/session/             ConversationStore (JSON session archive)
  core/settings/            DisplayPolicy (AMOLED and UI-scale rules)
  core/qr/                  QrSetup payload codec and QrSharing PNG/share
  core/update/              UpdateChecker (GitHub latest release, no auto-install)
  core/webui/               loopback HTTP server, token gate, snapshot models, foreground service
  docs/BLUEPRINT.md         this file
lane-companion/             same-signature dev.leakcode.lane foreground lane service (arm64 libzapplane.so)
```
Future design modules (hosted server, extra provider protocols, tool host, Room
store) are not present yet.

---

## 5. Data model

**Current implementation:** sessions/messages are serialized as JSON DTOs
(`SessionArchive`/`StoredSession`/`StoredItem`) by `ConversationStore` into
`files/conversations.json` (newest 50 kept, temp-file + rename writes), and
provider profiles (`ProviderProfile`: id, name, baseUrl, modelId, apiKey,
failover order) live in `EncryptedSharedPreferences` under `providers_json`.
There is no Room database or export/import yet.

Future Room target:

```kotlin
@Entity data class Provider(
  @PrimaryKey val id: String,          // "openrouter", "groq", ...
  val baseUrl: String,
  val modelId: String,
  val contextWindow: Int,
  val priority: Int,                   // failover order
  val enabled: Boolean,
  val keyAlias: String                 // Keystore alias, never the key
)

@Entity data class Turn(
  @PrimaryKey val id: String,
  val sessionId: String,
  val providerId: String,
  val state: TurnState,                // RUNNING, HELD, COMPACTING, FAILED, DONE
  val wakeAt: Long,                    // ms epoch, 0 when not held
  val attempts: Int,
  val failovers: Int,
  val compactions: Int,
  val createdAt: Long
)

@Entity data class UsageEvent(
  @PrimaryKey(autoGenerate = true) val id: Long,
  val providerId: String,
  val wall: String,                    // CLOCK | SIZE | DOWN | AUTH | POLICY | FATAL | NONE
  val retryAfterMs: Long,
  val at: Long
)
```

Keys live **only** in `EncryptedSharedPreferences` / Keystore (today the whole
provider profile list is encoded there). The JSON session archive never sees a
key; export is not implemented yet.

---

## 6. Recovery engine — the core

### 6.1 Interface (the boundary)

```kotlin
interface RecoveryEngine {
  suspend fun onTurnStart(turn: Turn): Decision
  suspend fun onFailure(turn: Turn, wall: Wall): Decision
  suspend fun onUserSend(turn: Turn, prompt: String): Decision
  fun wallClock(turn: Turn): HoldInfo?
}

sealed interface Decision {
  data class Proceed(val providerId: String) : Decision
  data class Hold(val until: Long, val reason: String) : Decision
  data class CompactThenRetry(val sessionId: String) : Decision
  data class Failover(val providerId: String) : Decision
  data class Blocked(val reason: BlockReason) : Decision   // needs-auth, policy
  data class Failed(val wall: Wall) : Decision
}
```

There is no `setProxy` or `bumpIdentity` member. Exit rotation is expressed only
as `Decision.Rotate(providerId, wall)`; the runner executes it through
`core/rotator/Rotator` (see `docs/ROTATOR.md`).

### 6.2 Wall taxonomy

```kotlin
sealed interface Wall {
  data class Clock(val retryAfterMs: Long) : Wall        // 429 with a stated window
  data object Size : Wall                                // context / 413 / too long
  data class Down(val status: Int) : Wall                // 5xx, reset, empty stream
  data object Unauthorized : Wall                         // 401 / 403
  data class Policy(val message: String) : Wall           // content refusal, do not retry
  data class Fatal(val cause: Throwable) : Wall
}
```

`Clock` is scoped to the **provider account** that produced it. The hold record carries
`(providerId, wakeAt)`, never a global timestamp.

### 6.3 Classification order

Order is load-bearing; each early branch prevents a specific failure mode.

| # | Test | Wall | Why first |
|---|---|---|---|
| 1 | HTTP 401 / 403 | `Unauthorized` | Retrying burns the token; stop and ask |
| 2 | Body matches content refusal | `Policy` | Never auto-retry a refusal |
| 3 | 413 / "context length" / "too long" | `Size` | Must compact, not wait |
| 4 | 429 | `Clock` | Extract the window |
| 5 | 429 with no window | `Clock(60s)` | Default, never zero |
| 6 | 5xx, `ECONNRESET`, stream closed with 0 tokens | `Down` | Failover candidate |
| 7 | else | `Fatal` | Surface it |

Clock extraction order: `Retry-After` header → `retry_after` / `retry_after_ms` body →
provider regex → 60s default.

**Clock vs failover rule:** if `retryAfterMs > 15 min`, treat as a clock and hold.
Failing over into a second 40-minute wall multiplies the wait instead of shortening it.
If `retryAfterMs <= 15 min`, a healthy next provider may take the turn instead — the
recovery engine wins either way, the user just sees a spinner that resolves.

### 6.4 Invariants

These are the ones that cost the reference projects multiple releases to learn.

- **R1 — no send into a known wall.** `onTurnStart` returns `Hold` if `wakeAt > now`.
- **R2 — `wakeAt` is written at classification time**, before any other return path.
  Never after logging, never after UI update.
- **R3 — user sends are never gated.** Only the scheduled resume consults `wakeAt`.
  A human message during a hold cancels the resume and goes out immediately.
- **R4 — resume is idempotent.** One timer per `sessionId`; scheduling again replaces it.
- **R5 — one compaction per turn** (`compactions <= 1`). A second attempt means the
  ceiling was misconfigured; fail loudly instead of looping.
- **R6 — failovers are bounded** by `providers.size - 1`.
- **R7 — proof is a real 1-token completion, never mid-stream.** The runner calls
  `adapter.prove(...)` on an unproven provider before sending the turn; the
  OpenAiCompat adapter sends `POST /chat/completions` with `max_tokens=1` and
  classifies failures as a Wall. Keyless Free gateways therefore do not need
  `GET /models`. A failed proof follows the normal rotation/failover/block
  path with a single strike.
- **R8 — proof is stored with its subject.** A proven provider is cached against
  `(providerId, modelId, keyAlias)`. `keyAlias` is a stamp of the profile id,
  endpoint, and key hash, so editing endpoint/key/model invalidates the proof.
- **R9 — rotate before waiting, but bound it.** A Clock wall returns
  `Decision.Rotate` while `rotations < maxRotationsPerTurn` (2 in the app,
  matching ZappCode's `FREE_WALL_HOPS_MAX`). The metered exit is burned by IP,
  `/64` bucket and `/48` family (IPv4: `/24`, `/16`), the new exit is proven
  through the routed client before the retry, and a failed rotation restores
  direct then falls back to `onRotateFailed` (hold / failover).
  `maxRotationsPerTurn = 0` disables rotation. A dead PROXY route that yields
  `Wall.Down` restores direct and retries the same provider once; direct Down
  is never retried on the same provider.

### 6.5 Turn sequence

```kotlin
suspend fun run(prompt: String, sessionId: String) {
  val turn = createTurn(sessionId, provider = healthPool.best())

  maybeCompactBeforeSend(turn, prompt)          // S1

  while (true) {
    when (val d = engine.onTurnStart(turn)) {   // R1
      is Hold    -> { renderHold(d); scheduleResume(turn, d.until); return }
      is Blocked -> { renderBlocked(d); return }
      is Failed  -> { renderFailed(d); return }
      is Proceed -> {}
      is CompactThenRetry -> { compact(turn); continue }
      is Failover -> { turn.provider = d.providerId; continue }
    }

    val outcome = try { provider(turn.provider).send(prompt, sessionId) }
                  catch (t: Throwable) { Outcome.Network(t) }

    when (outcome) {
      is Outcome.Done      -> { finish(turn); healthPool.markProven(turn.provider); return }
      is Outcome.Streamed  -> { finish(turn); healthPool.markProven(turn.provider); return }
      is Outcome.Network   -> engine.onFailure(turn, Down(0)).apply(turn)
      is Outcome.Http      -> engine.onFailure(turn, classify(outcome)).apply(turn)
    }
    // .apply(turn) either continues the loop, holds, or returns
  }
}
```

`apply(turn)` is the only place `wakeAt`, `attempts`, `failovers`, `compactions`
are mutated — one mutator, one place to audit.

### 6.6 Health pool (the legit "warm reserve")

Maps directly onto the "cheap supply / expensive proof" idea:

- **Parked** — configured, not yet probed. Free to add.
- **Probing** — one `GET /models` (or equivalent, ~50 ms). Never during a stream.
- **Proven** — probe passed *and* a 1-token completion succeeded. Stored with
  `(providerId, modelId, keyAlias)` and a TTL (`10 min`, or until a failure).
- **Cooling** — failed; skipped for `breakerBackoff`.

`best()` = highest-priority proven provider; if none proven, highest-priority parked
(and the turn pays the proof cost).

### 6.7 Circuit breaker

```
failure → strikes++
if strikes >= 3 within 5 min → state = COOLING for min(2^n minutes, 30 min)
success → strikes = 0, state = PROVEN
```

A provider in `COOLING` is never chosen. This is what stops "provider down for an hour"
from turning into a retry storm that looks like abuse.

### 6.8 Compaction (current implementation)

- Budget = `contextWindow * 0.85`, computed from the profile's declared window by
  `OpenAiCompatAdapter.contextWindowFor` (Free catalog, preset catalog, or 128k
  conservative fallback for custom ids/models).
- Token estimate = `chars / 3.6` with a 10% pad (`TokenEstimator`).
- Strategy: deterministic sliding-window trimming (`HistoryCompactor`). It drops
  the oldest messages and returns the newest contiguous suffix that fits ~60% of
  the window, so the retry does not immediately cross 85% again. If no multi-message
  suffix fits, it keeps the newest message only when that strictly reduces the
  estimate; an oversized single message cannot compact and fails honestly with
  `Wall.Size`.
- Trigger points: before send when the ratio reaches 85% (S1), and on a `Size`
  wall, bounded by R5 (one compaction per turn).
- The runner retries with the reduced history and `ChatViewModel` trims the same
  older rows from the visible transcript, so UI, next turn, and retry agree.
- On failover, the context ratio is recomputed against the target provider's
  window; if that requires compaction before sending, the failover target stays
  pinned through the compaction retry.
- LLM-generated summaries and tool-result retention are not implemented yet.

### 6.9 Steer vs Queue (future; current chat is single-flight)

- Default **Steer** (planned): a message typed during a running turn is appended to the live turn.
- **Queue** (planned setting): appended after the turn completes.
- Turns started *by the engine* (resume after hold, post-compaction retry, relaunch)
  are always marked live, so a typed message steers instead of cancelling.
- Current behavior: while a turn is busy the send control becomes **Stop** and
  `send` ignores new prompts; there is no steer/queue setting yet.

---

## 7. Provider adapters

Current interface (`core/provider/ProviderAdapter.kt`):

```kotlin
interface ProviderAdapter {
  val id: String
  val defaultBaseUrl: String
  val curatedModels: List<ModelInfo>
  suspend fun probe(config: ProviderConfig, apiKey: String): Boolean     // cheap
  suspend fun verify(config: ProviderConfig, apiKey: String): Boolean    // 1-token
  suspend fun prove(config: ProviderConfig, apiKey: String): Wall?       // null = proven
  fun classify(status: Int, headers: Map<String, String>, body: String?): Wall
  fun send(config: ProviderConfig, apiKey: String, messages: List<ChatMessage>):
      Flow<ProviderEvent>        // Delta, Thinking, Done, Failed
}
```

`OpenAiCompatAdapter` covers the built-in keyless Free endpoint plus OpenRouter,
Groq, DeepSeek, Cerebras, Together presets and any custom OpenAI-compatible base
URL. `send` is a cancellable `channelFlow` around an OkHttp `Call` (Stop cancels
the call and SSE read). `Authorization` is omitted for the Free endpoint (even if
a stored key exists) and for blank-key local/custom endpoints. Gemini, Anthropic,
and dedicated local adapters are future work.

Each adapter owns its `classify` override (via the shared `Classifier`) — provider
429 bodies are all different, and this is where most "it doesn't recover" bugs live.

---

## 8. UI surfaces (current)

| Surface | Contents |
|---|---|
| **Chat** | streaming transcript with thinking/rendering, status/hold line, latency/online chips, Stop button while busy, rotate action, model sheet |
| **Model sheet** | searchable Free catalog (10 live keyless models, retired ids forwarded to the default), favorites, recent (last 5), BYOK preset groups, custom model id; picks promote matching provider profiles or demote the previous primary to failover |
| **Sessions drawer** | saved session list with title/time/current marker, New chat, select, per-session Delete, Clear current chat |
| **Search** | full-screen live search across the active transcript and every saved session; tapping a hit opens that session |
| **Settings** | Flat section pages: Preferences (layout, tab position, Enter key, thinking/footer, auto-continue, haptics), Appearance (font size 12-16, glass effect, AMOLED black, UI scale 0.85x-1.20x, wrap code, effects), Providers, Models, Commands, Setup QR, Local WebUI, Performance, LeakCode Access, Engine & recovery (optional lane pairing, companion first, Termux fallback, WARP consent, Shizuku Protect), About with update check and attribution |
| **Local WebUI** | Loopback-only `127.0.0.1:41990` dashboard; token gate on every API call, active transcript and sessions, send/new/select, rotate, clear lockout, refresh; strict CSP, no keys |
| **About/Credits** | app authors, MIT attribution (`opencode-infinite`: jeko, Richard-NDC, S1lent), "UX inspired by ZappCode (@urzappy)", keyless Free note, GitHub release update check |

The status line is the main recovery feedback: it names the provider and countdown
while held, reports failover/rotation/compact events, and surfaces honest walls on
failure. Steer/queue, tool cards, diff rows, and permission cards are future work.

---

## 9. Security

- Provider profiles (including API keys) live in Android Keystore-backed
  `EncryptedSharedPreferences` (`providers_json`); legacy single-provider keys are
  removed after migration. Keys never enter the session JSON file or logs.
- The built-in Free endpoint never receives an `Authorization` header, even if a
  key was left in prefs; blank-key BYOK/local endpoints also omit auth.
- Session transcripts are stored unencrypted in app-private `files/conversations.json`
  (no export/import yet). Export, app lock, and a logcat redaction filter are not
  implemented yet.
- No telemetry. App traffic goes to provider base URLs, the Cloudflare WARP
  registration/trace endpoints when rotation runs, selected lane exits, the
  loopback lane, the loopback WebUI, and `api.github.com` only when the user taps
  Check for updates.
- Setup QR payloads carry provider name, endpoint and model id only; API keys
  and lane/WARP secrets are never encoded. Local WebUI binds only `127.0.0.1`
  and requires a random per-install token for API routes.
- Release builds enable minification/shrinking and are signed in CI with the release keystore (stored as GitHub Actions secrets, never in the repo); CI publishes the signed APK to GitHub Releases. The companion APK is signed with the same key and its lane service requires the signature permission `dev.leakcode.lane.permission.DRIVE`.

---

## 10. Milestones

| M | Deliverable | Done when | Current state |
|---|---|---|---|
| M0 | Skeleton + branding | App installs, icon/splash/banner in place, About shows credits | Done (adaptive icon/banner/splash; black-glass theme) |
| M1 | Single provider, streaming chat | A turn streams end-to-end | Done streaming + Stop; no tool cards/tool execution yet |
| M2 | Classifier + hold/resume | 429 with `Retry-After` holds and auto-resumes, survives process death | Hold/resume within the process done; TurnState is in-memory, process-death resume (Room) not yet |
| M3 | Failover + health pool + breaker | Kill provider A mid-turn; turn completes on B; A cools down | Engine/runner + multi-provider Settings/failover order done; verified by JVM tests |
| M4 | Compaction | Session crosses 85% and keeps going without `Size` failure | Done via sliding-window `HistoryCompactor`; no LLM summary yet |
| M5 | Sessions, export/import, steer/queue | Round-trip export; steer/queue | Partial: 50-session local JSON archive, cross-session search, new/delete/clear; no export/import or steer/queue |
| M6 | Local mode (companion lane + Termux fallback) | First-run bootstrap installs and starts engine | Done: companion-first lane, embedded Termux fallback, WARP/WireGuard and lane modes |
| M7 | Polish: update check, notifications, app lock | Ship | Partial: theme/display controls, QR setup, loopback WebUI, GitHub update check, foreground notifications; app lock not done |

---

## 11. Branding assets

Source: the two supplied images (red **L** with Santa hat; full "LeakCode" wordmark).

| Asset | Derivation |
|---|---|
| `ic_launcher` adaptive | foreground = cropped L+hat on transparent; background `#000000` |
| `ic_launcher_monochrome` | silhouette of L only, hat dropped |
| Play icon | 512×512, L+hat centred, 30% padding |
| Feature graphic | 1024×500 from the wordmark, black field |
| Splash | centred logo on `#000000`, no text |
| In-app header | wordmark at 32dp on black |
| Notification icon | white L silhouette, 24dp |

Palette: `#E8112D` (brand red), `#FFFFFF`, `#000000`.

---

## 12. Decisions (resolved 2026-12-21)

1. **Default mode — Companion lane first, Termux fallback, direct when off.**
   V2 starts the same-signature companion lane in its own UID when available;
   if it cannot be installed or run, the embedded universal Termux APK is the
   fallback. Provider calls go through the lane when rotation/engine routing is
   active; LeakCode's own sockets stay direct because the WARP tunnel includes
   only the lane UID(s).

2. **Model selection — built-in keyless Free catalog + curated BYOK presets + free-text override.**
   Built-in Free models (10 zero-cost OpenCode inference models from the live catalog, default
   `deepseek-v4.1-flash-free`) need no API key and never receive an auth header.
   BYOK presets ship curated model lists with window sizes; the model sheet and
   provider dialog also accept any custom model id, using a conservative 128k
   context window. Selecting a model promotes a profile serving that endpoint
   (keeping its saved key) or adds a new primary and demotes the old primary to
   failover. Failover order is the ordered profile list in Settings.
   - Implication for the health pool: `modelId` and the profile key/endpoint stamp
     are part of `proofKey` (R8), so editing any of them invalidates its proof.
   - Implication for compaction: a custom model's window falls back to 128k,
     never to "unlimited".

3. **ToolHost scope** — still open; shell/file/tool execution is not implemented
   in the current chat client.

4. **Name risk** — still open; "LeakCode" reads as credential theft to store
   reviewers. Keep as the in-community name; ship under a neutral store title if
   it gets flagged.

5. **Keys and Free models** — the app ships no keys. Built-in Free models use
   OpenCode's keyless public endpoint, whose limits are per exit address; BYOK
   keys are optional and stored only in Keystore-backed encrypted prefs.
