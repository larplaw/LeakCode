# LeakCode

**App by @smugglingbitcoins (Discord) · @larplaw (GitHub)**

Android client for a coding agent, built around a provider-failover recovery engine.
Every request goes out on a key **you** own, to a provider that allows it.

> Recovery means: classify the wall, **rotate the exit**, compact, hold the prompt,
> or fail over to another provider of yours. LeakCode never bundles credentials or
> uses leaked keys. See `docs/ROTATOR.md` and `docs/BLUEPRINT.md`.

---

## Status

**M1 — single provider, streaming chat, recovery engine wired end-to-end.**
OpenAI-compatible adapter (OpenRouter, Groq, Together, DeepSeek, Cerebras, or any
custom base URL), SSE streaming, and `TurnRunner` executing the recovery loop.
Hosted-first; provider settings are entered in-app and stored in encrypted prefs.

| Milestone | State |
|---|---|
| M0 Skeleton + branding | done (vector placeholder icon; real assets via `branding/make_assets.py`) |
| M1 Single provider, streaming | **done** — adapter, runner, chat UI |
| M2 Classifier + hold/resume | engine + runner done; hold survives cancel, persistence across process death is M5 (Room) |
| **Exit rotator** | **done** — proxy-list exit rotation on Clock walls, burn rules, trace + routed-client proof (`docs/ROTATOR.md`); WARP tunnel is next |
| M3 Failover + health pool | engine + runner done; multi-provider UI lands with the Providers screen |
| M4 Compaction | todo |
| M5 Sessions, export | todo |
| M6 Local mode (Termux) | opt-in, todo |
| M7 Polish | todo |

## Decisions (2026-12-21)

1. **Default mode: Hosted.** Local (bundled Termux) is opt-in behind
   *Settings → Advanced → Local engine*. Keeps Play Store friction and cold-start
   failures off the default path, and keeps M2/M3 testable.
2. **Model selection: curated + free-text.** Curated list per provider, plus an
   `Other / custom modelId` field so the app never goes stale.

## Layout

```
docs/BLUEPRINT.md              full design, invariants, milestones
app/src/main/java/dev/leakcode/
  MainActivity.kt              hosts ChatScreen
  ui/theme/Theme.kt            black + brand red
  ui/chat/ChatScreen.kt        transcript, hold banner, provider dialog
  ui/chat/ChatViewModel.kt     wires adapter + runner, encrypted prefs
  core/recovery/               RecoveryEngine, Classifier, HealthPool, Breaker
  core/rotator/                Rotator, ProxyRotator, BurnedSet, TraceParser, ProxyFeed
  core/compact/                TokenEstimator
  core/provider/               ProviderAdapter, OpenAiCompatAdapter (SSE)
  core/agent/TurnRunner.kt     decision loop, two-stage proof, events
branding/make_assets.py        derives every icon/banner size from two source images
```

## Build

No Gradle wrapper is committed (this scaffold was authored on Termux). Pick one:

```bash
# with a local Gradle 8.9+
gradle wrapper --gradle-version 8.9 && ./gradlew :app:assembleDebug

# or open the folder in Android Studio and let it sync
```

Unit tests for the engine:

```bash
./gradlew :app:testDebugUnitTest
```

## Branding

Drop the two supplied images into `branding/source/`:

```
branding/source/logo.png     red L with Santa hat, transparent or white background
branding/source/banner.png   full "LeakCode" wordmark, black field
```

Then:

```bash
python3 branding/make_assets.py
```

It writes mipmaps, the 512 Play icon, the 1024×500 feature graphic, and the splash
bitmap. Without the sources the app still builds using a vector placeholder
(`res/drawable/ic_launcher_foreground.xml`).

## Credits

- MIT attribution: **jeko**, **Richard-NDC**, **S1lent** — `opencode-infinite`
  (wall taxonomy, staged proof, and the proxy-list rotation flow this rotator ports).
- UX and `/64` hop mechanics inspired by **ZappCode** by @urzappy (design only;
  no ZappCode code is used). See `docs/ROTATOR.md`.
- App: **@smugglingbitcoins**, **@larplaw**.
