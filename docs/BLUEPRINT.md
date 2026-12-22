# LeakCode — Blueprint

**App by @smugglingbitcoins (Discord) · @larplaw (GitHub)**

Android client for a coding agent, built around a **provider-failover recovery engine**.
No IP rotation, no leaked keys, no shared credentials: every request goes out on a key
the user owns, to a provider that allows it.

---

## 1. Product summary

| | |
|---|---|
| Platform | Android 8.0+ (API 26), Kotlin + Jetpack Compose |
| Two run modes | **Hosted** (phone talks to a remote agent server) and **Local** (bundled engine in Termux, ZappCode-style) |
| Core differentiator | A recovery engine that classifies every failure and reacts correctly instead of showing a red error |
| Accounts | User-supplied provider keys only, one account per provider |
| Telemetry | None. Keys never leave the device. |

### Explicit non-goals

Written into the README so nobody expects otherwise:

- No bundled or harvested API keys.
- No multi-account rotation on a single provider.
- No MITM of TLS, no gate proxy.

Exit rotation **is** in scope as of the rotator milestone: on a Clock wall the
engine asks `core/rotator` for a fresh exit, burns the metered one, and retries
the same provider (see `docs/ROTATOR.md`). `RecoveryEngine` still has no network
or routing code — it only returns `Decision.Rotate`; the runner owns the call.

---

## 2. What we borrow, and from whom

| Idea | Source | License | How we use it |
|---|---|---|---|
| Staged pipeline where each stage must prove itself | ZappCode (design) | n/a, reimplemented | Health checks before a turn, not after |
| Two-stage proof: candidate, then through the real path | opencode-infinite | MIT | **Probe** a provider cheaply, then confirm with a 1-token completion |
| Cheap supply generation decoupled from expensive proof | ZappCode (design) | n/a | Probe pool refreshes while idle; turns only consume proven entries |
| Wall taxonomy: clock vs size vs identity | both | MIT / design | clock / size / down / auth |
| `wakeAt` written at classification time | ZappCode (design) | n/a | Invariant R2 below |
| Steer vs Queue while a turn is running | both | MIT / design | Kept verbatim, it's good UX |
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
│   Room (sessions, messages, usage)   Keystore (API keys)                   │
└───────────┼────────────────────────────────────────────────────────────────┘
            │
   ┌────────┴─────────┐
   │  Hosted mode     │  HTTPS / SSE to a remote agent server
   │  Local mode      │  loopback to bundled engine running in Termux
   └──────────────────┘
```

**Hard boundary:** `RecoveryEngine` may only *choose a provider, wait, compact, or
stop*. It has no API to mutate network routing. That is enforced by the module's
interface, not by discipline — see §6.

---

## 4. Module layout

```
leakcode/
  app/                      Compose UI, navigation, DI
  core/model/               Session, Message, ToolCall, Diff, Wall, Turn
  core/agent/               TurnRunner, ToolHost, prompt assembly
  core/recovery/            RecoveryEngine, Classifier, HealthPool, Breaker
  core/compact/             Compactor, token accounting
  core/provider/            ProviderAdapter interface + adapters
    adapter-openai-compat/  OpenRouter, Groq, Together, DeepSeek, Cerebras
    adapter-gemini/
    adapter-anthropic/
    adapter-local/          Ollama / llama.cpp over loopback
  core/store/               Room entities + DAO, Keystore wrapper
  core/termux/              Local-mode bootstrap (bundled Termux, PTY)
  feature/chat/             streaming transcript, tool cards, diff rows
  feature/settings/
  docs/BLUEPRINT.md         this file
```

---

## 5. Data model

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

Keys live **only** in `EncryptedSharedPreferences` / Keystore. Room never sees a key.
Export redacts `keyAlias` and never includes `UsageEvent` bodies.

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
- **R7 — probe is cheap, spending is expensive.** Health probing happens only when no
  turn is streaming and fewer than `N` providers are proven.
- **R8 — proof is stored with its subject.** A proven provider is cached against
  `(providerId, modelId, keyAlias)`; changing any of the three invalidates the proof.
- **R9 — rotate before waiting, but bound it.** A Clock wall returns
  `Decision.Rotate` while `rotations < maxRotationsPerTurn` (2 in the app,
  matching ZappCode's `FREE_WALL_HOPS_MAX`). The metered exit is burned by IP,
  `/64` bucket and `/48` family (IPv4: `/24`, `/16`), the new exit is proven
  through the routed client before the retry, and a failed rotation falls back
  to `onRotateFailed` (hold / failover). `maxRotationsPerTurn = 0` disables it.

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

### 6.8 Compaction

- Budget = `contextWindow * 0.85`, computed from the adapter's declared window.
- Token estimate = provider tokenizer if available, else `chars / 3.6` with a 10% pad.
- Strategy: keep the system prompt, keep the last `K` turns verbatim, replace the middle
  with a rolling summary (`summarizePrior(transcript)`), keep all tool *results* that are
  referenced by a later turn.
- Trigger points: before send when over budget (S1), and on `Size` wall (bounded by R5).
- Never summarise a pending user prompt — the prompt is always sent verbatim.

### 6.9 Steer vs Queue

- Default **Steer**: a message typed during a running turn is appended to the live turn.
- **Queue** (setting): appended after the turn completes.
- Turns started *by the engine* (resume after hold, post-compaction retry, relaunch)
  are always marked live, so a typed message steers instead of cancelling.

---

## 7. Provider adapters

```kotlin
interface ProviderAdapter {
  val id: String
  val contextWindow: Int
  suspend fun probe(): Boolean                                  // cheap
  suspend fun verify(): Boolean                                 // 1-token completion
  fun classify(status: Int, headers: Headers, body: String?): Wall
  fun send(prompt: String, session: SessionSnapshot):
      Flow<ProviderEvent>        // Delta, ToolCall, ToolResult, Usage, Done
  fun countTokens(messages: List<Message>): Int
}
```

Ship order: OpenAI-compatible first (one adapter covers OpenRouter, Groq, Together,
DeepSeek, Cerebras), then Gemini, then Anthropic, then local (Ollama/llama.cpp).

Each adapter owns its `classify` override — provider 429 bodies are all different, and
this is where most "it doesn't recover" bugs live.

---

## 8. UI surfaces

| Surface | Contents |
|---|---|
| **Chat** | streaming transcript, *Thinking* block, *Working* indicator, tool cards, diff rows, permission cards, hold card with countdown |
| **Hold card** | "Free window on Groq — 12:40 left. Next: Cerebras." + *Use another provider now* |
| **Sessions** | list, resume, export/import JSON to `Download/LeakCode/` |
| **Providers** | add key, probe, reorder priority, per-provider window and model, breaker state |
| **Settings** | steer/queue, compaction ratio, breaker thresholds, theme |
| **About** | credits, MIT attribution, licence, "no telemetry" statement |

The hold card is the entire perceived magic. It must always say three things: which
provider, how long, and what happens next.

---

## 9. Security

- Keys in Android Keystore via `EncryptedSharedPreferences`; never in Room, never in logs.
- Logcat redaction filter on all `Authorization` headers.
- No `INTERNET` traffic except to provider base URLs and (optional) the user's own server.
- Export strips keys and auth state by default; importing requires re-entry.
- No debug build of release APK; release signed with a private key.
- Optional app lock (biometric) over the Providers screen.

---

## 10. Milestones

| M | Deliverable | Done when |
|---|---|---|
| M0 | Skeleton + branding | App installs, icon/splash/banner in place, About shows credits |
| M1 | Single provider, streaming chat | A turn streams end-to-end with tool cards |
| M2 | Classifier + hold/resume | Forced 429 with `Retry-After` holds and auto-resumes, survives process death |
| M3 | Failover + health pool + breaker | Kill provider A mid-turn; turn completes on B; A cools down |
| M4 | Compaction | 200-turn session crosses 85% and keeps going without a `Size` failure |
| M5 | Sessions, export/import, steer/queue | Round-trip a 50 MB export |
| M6 | Local mode (bundled Termux) | First-run bootstrap installs and starts the engine |
| M7 | Polish: update check, notifications, app lock | Ship |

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

1. **Default mode — Hosted first, Local opt-in.**
   Hosted is the out-of-the-box path: no ~500 MB bundle, no Termux bootstrap, no
   cold-start failures, and M2 (process-death recovery) and M3 (mid-turn failover)
   stay easy to test. Local mode sits behind *Settings → Advanced → Local engine*
   as a power-user toggle.
   - Implication for M6: Local is a separate module (`core/termux`) with its own
     first-run flow; it must never be on the default launch path.
   - Implication for onboarding: no "Install Termux" step in the default flow.

2. **Model selection — curated list + free-text override.**
   Each provider ships a curated list of known models with window sizes. The
   Providers screen also has an *Other / custom modelId* field that accepts any
   string and uses a conservative default context window (128k) until the user
   overrides it.
   - Implication for the health pool: `modelId` is part of `proofKey` (R8), so
     editing a custom id invalidates its proof automatically.
   - Implication for compaction: a custom model's window comes from the override,
     falling back to 128k, never to "unlimited".

3. **ToolHost scope** — still open; proposal: shell + file read/write/diff for M1,
   git operations as a later addition.

4. **Name risk** — still open; "LeakCode" reads as credential theft to store
   reviewers. Keep as the in-community name; ship under a neutral store title if
   it gets flagged.
