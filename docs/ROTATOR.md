# LeakCode — Exit Rotator

**App by @smugglingbitcoins (Discord) · @larplaw (GitHub)**

The recovery engine in `core/recovery` decides *what to do* when a provider
answers with a wall. The rotator in `core/rotator` is the tool it reaches for on
a **Clock** wall: the provider metered the exit address, so we burn that exit,
bring up a fresh one, prove it carries a request, and retry the same provider.

Reference implementations read for this module:

- **opencode-infinite** (MIT — jeko, Richard-NDC, S1lent): `plugin/sidecar/src/rotate.rs`,
  `state.rs`, `gate.rs`, `warp_direct.rs`, `tor.rs`.
- **ZappCode** (closed source — @urzappy): the decompiled
  `com.zapp.net.guard` package — `RotationEngine`, `WarpPool`, `CloudflareRegister`,
  `WallPause` — and its bundled lane payload (`zapp_lane`).

V2 ports the rotation mechanisms into LeakCode's rotator and lane integration;
the bundled lane payload comes from ZappCode. ZappCode payment URLs, payment QR
assets and signing keys are not included. The opencode-infinite pieces that are
ported (proxy-list normalisation, burn rules, trace/prove/commit flow) keep the
MIT attribution in the About text.

---

## 1. How the two references rotate

| Step | opencode-infinite | ZappCode | LeakCode now |
|---|---|---|---|
| Trigger | `provider.free-limit` event / retry hook | Quota-wall body signatures (`free usage limit reached`, `quota exceeded`, …) | `Wall.Clock` from `Classifier` (429, the same quota-wall body signatures on any HTTP status, or an error payload carried inside a 200 JSON/SSE response) |
| Exit source | WARP direct (free registration + wireproxy), WARP app CLI, public proxy lists, Tor | Pool of registered WARP profiles (spare identities) | Companion/Termux lane with fresh Cloudflare WARP + WireGuard for the lane UID(s), plus custom SOCKS5/HTTP, Tor and clean modes; public proxy fallback |
| Burn | Last exit IP, up to 200, persisted | IPv6 /64 and /48 family, per day, up to 200 | `/64` or `/24` bucket + `/48` or `/16` family, 200 entries, 24 h TTL |
| Probe | `GET cloudflare.com/cdn-cgi/trace` through candidate proxy, 8 s timeout, batches of 24 | Egress measured through the tunnel: v4, v6 /64, edge colo | `ProxyRotator.traceVia` → `TraceParser`, or lane trace through the routed client |
| Gate proof | Trace again through the real forward-proxy gate (`127.0.0.1:18131`), 3 tries | Same measurement after the hop, before the identity is considered landed | `traceWith(rotator.client)` — the routed OkHttp client every provider call uses, 3 tries |
| Commit | Refuse direct exit, burned exit, previous exit; restore snapshot on failure | Pool spare swapped in only when fresh; `WallPause` after two wall hops | Lane mode/route commit, evicts pooled connections; restores previous/direct route on failure |
| Budget | `attempts` (default 15, clamp 1–60), `rotate` mutex (`begin_rotate`) | `FREE_WALL_HOPS_MAX = 2`, then pause (`WallPause`); register 429 → 6 min cooldown, register gap 2.5 s; Tor cooldown 75 s | `RecoveryConfig.maxRotationsPerTurn` (2), `rotateMutex` |
| Fallback | Next mode in AUTO; then hold | Tor lane, fallback repair, then hold | `onRotateFailed` → hold / failover; failed rotation restores direct; a dead proxy route restores direct and retries the same provider once |

### Why these behaviours exist

- **The wall belongs to the address, not the account.** ZappCode's `zapp_proxy.py`
  header says it plainly: the free tier decides by address; a fresh `/64` is a
  fresh allowance. So a 429/Clock wall gets a new exit *before* waiting out a
  40-minute window.
- **`/64` is the unit, `/48` is the family.** Two exits in the same `/64` share
  the same allowance. A `/48` that keeps producing walls is retired as a whole.
- **Burn before probing.** The exit that just earned the wall is spent; a rotation
  that hands it back is a rotation that did nothing. opencode-infinite burns the
  previous IP before testing candidates; ZappCode's `noteBurned`/`isFamilyBurned`
  does the same for buckets.
- **Prove through the real path.** A proxy answering a bare trace is necessary,
  not sufficient. opencode-infinite proves the candidate through its gate; ZappCode
  measures egress inside the tunnel. LeakCode proves it through `rotator.client`,
  the same OkHttp client, proxy selector and connection pool the adapter uses —
  so the proof exercises the exact route the retry will take.
- **Skip the direct exit.** Lists contain harvested entries that are dead or
  actually the phone's own connection. Comparing candidate IP and bucket against
  the direct trace drops both.
- **Bounded hops.** `2` fresh exits per turn, then fall back. Looping burns
  registrations/proxies and looks like abuse.
- **Never stay pinned to a dead route.** Rotation validates a candidate through
  the routed client before committing, and restores the previous/direct route on
  failure. Separately, if a committed PROXY route later fails with `Wall.Down`
  (transport failure/5xx), `TurnRunner` calls `rotator.restoreDirect()`, emits
  `RouteRestored`, and retries the same provider; direct failures still follow
  normal failover/strike rules so direct mode can never loop.

### Lane and WARP integration (V2)

- **Companion lane first.** `lane-companion` builds the same-signature
  `dev.leakcode.lane` APK. Its foreground service runs the arm64
  `libzapplane.so` in its own UID on `127.0.0.1:41988`, protected by the
  signature permission `dev.leakcode.lane.permission.DRIVE`. LeakCode's
  `CompanionLane` client starts the service and writes egress mode through it.
- **Termux fallback.** The embedded universal Termux APK remains the fallback.
  `LaneManager` serves `zapp_lane` from a loopback-only payload and starts it
  through Termux `RUN_COMMAND` when the companion is unavailable.
- **WARP / WireGuard.** `CloudflareRegister` mirrors ZappCode's registration
  request (`POST https://api.cloudflareclient.com/v0a2302/reg`, base64 X25519
  public key, `tos` timestamp, `model: PC`, `serial_number`) and
  `WarpConfigBuilder`/`WarpController` bring up WireGuard's `GoBackend` for only
  the installed lane UID(s). The new exit is proved through the lane trace before
  use; old registrations are deleted after proof and failed rotations roll back.
- **Lane modes.** `warp` (default isolated scope), `custom` (SOCKS5 or HTTP
  proxy), `tor` and `clean` are written to the lane's
  `~/.zapp/lane/egress_mode.json`; a lane CONNECT poke forces a reload so status
  reflects the new mode immediately. Switching away from WARP brings the tunnel
  down so non-WARP exits cannot leak through it.
- **Lane-owned behaviour.** Edge re-roll and proxy fallback logs stay inside the
  bundled lane binary; LeakCode reads `/__zapp/status` and does not alter lane
  bytes.
- **Reachable reload target.** `pokeLane` sends a real `CONNECT example.com:443`
  through the lane; probing a loopback target such as `127.0.0.1:1` did not make
  the lane reload `egress_mode.json`.
- **Lane start failures are typed.** `ensureLane()` returns `LaneStartResult`
  with `NONE`, `COMPANION_UNAVAILABLE`, `TERMUX_NOT_INSTALLED`,
  `TERMUX_PERMISSION`, `PAYLOAD`, `START_TIMEOUT` or `UNKNOWN` and an actionable
  message; rotation surfaces `LANE_UNAVAILABLE` separately from `VPN_CONSENT`
  and `NO_CLEAN_EXIT`, and the UI points at `Settings > Engine & recovery`.

### openhop evaluation (design reference only)

openhop (`0b97222`) was read from its local source archive before changing the
rotation design; none of its code was ported verbatim.

- **Default WARP, Tor as a fallback.** openhop stays on WARP and switches to Tor
  after a run of spent WARP exits, returning to WARP after the daily reset or
  after `TOR_AUTO_TRIES` spent Tor exits. LeakCode keeps its WARP-first ladder
  (fresh WARP → custom pool → Tor → clean/direct) and does not add a separate
  Tor-only state machine.
- **Tor rotation via `SIGNAL NEWNYM`.** openhop sends `SIGNAL NEWNYM` to Tor's
  control port (9051) and restarts its own Tor process. The bundled lane has no
  Tor control/newnym support: its `tor` mode only starts a circuit and falls
  back when Tor is unavailable. LeakCode therefore does not claim NEWNYM
  rotation; Tor is one ladder mode, and a used exit is skipped by the burned
  set.
- **Custom pool round-robin.** openhop advances `custom_proxy_index.txt` and
  bumps its egress epoch when switching nodes. The bundled lane reports
  `custom_pool_count=1` even for lists and accepts one `custom_proxy` per
  `egress_mode.json` write, so LeakCode splits the setting on comma, newline or
  semicolon (`CustomProxyPool`) and cycles it app-side in `LaneRotator`. The
  cursor advances only when the ladder reaches custom mode, and the chosen
  proxy is proven through the routed client before it is committed.
- **WARP rotation rejects burnt/repeated prefixes.** openhop skips the previous
  prefix and already-spent exits; LeakCode already rejects the previous exit
  and burned `/64` or `/48` buckets through `BurnedSet`.

---

## 2. Module map

```
core/rotator/Egress.kt       TraceParser — parses cdn-cgi/trace; bucket /64 or /24; family /48 or /16
core/rotator/ProxyFeed.kt    list URLs, line normaliser, dedupe + cap (from rotate.rs)
core/rotator/Rotator.kt      Rotator interface, RotatingProxySelector, BurnedSet, ProxyRotator
core/compact/TokenEstimator  chars/3.6 + 10% pad (was missing from the scaffold)
```

Integration:

```
Classifier.classify(429) → Wall.Clock
RecoveryEngine.onFailure(Clock)
    turns.rotations < maxRotationsPerTurn → Decision.Rotate(providerId, wall)
TurnRunner (Decision.Rotate)
    Rotator.rotate()  ── ok ──► turn.rotated(); emit Rotated; retry same provider
                      └ fail ─► (rotator restores direct) engine.onRotateFailed → Hold / Failover
TurnRunner send/proof failure
    Wall.Down while route == PROXY ──► rotator.restoreDirect(); emit RouteRestored; retry same provider once
    Wall.Down while route == DIRECT ──► normal strike + failover/failure rules
```

`RotatingProxySelector` replaces opencode-infinite's loopback gate: OkHttp calls
it for each new connection and gets `Proxy(endpoint)` or `Proxy.NO_PROXY` from
the current `Route`. Committing a route evicts the connection pool so no
keep-alive socket lingers on the old exit.

Invariants preserved:

- **R1/R2** unchanged: `wakeAt` is still recorded at classification time, before
  the rotation decision returns.
- **R3** unchanged: a human send clears the hold and goes out immediately.
- **R9** (rotation budget): a Clock wall asks for rotation first, at most
  `maxRotationsPerTurn` per turn (2 in the app, matching ZappCode's
  `FREE_WALL_HOPS_MAX`); 0 in `RecoveryConfig` means "rotation disabled", which
  is the default so engine tests and callers without a rotator behave as before.
  When rotation fails, the runner restores direct and asks `onRotateFailed` for
  the hold/failover fallback. Dead-proxy recovery after a `Down` does not spend a
  rotation: it restores direct and retries the same provider only when the
  current route is PROXY.

---

## 3. Usage

Rotation is on by default in `ChatViewModel` while LeakCode Access is on and
can be toggled in Settings → LeakCode Access. The top-bar **Rotate** action
calls the rotator directly and reports the new exit or the failure reason in the
status card. The companion lane (or Termux fallback) owns the loopback engine
and egress mode; the resolved exit and proxy host are never written to logs.
The local WebUI can rotate or clear lockout with its token, and clearing a
lockout cancels pending auto-resume/auto-continue jobs.

Tests (JVM, no device):

```
./gradlew :app:testDebugUnitTest --tests 'dev.leakcode.core.rotator.*' \
    --tests 'dev.leakcode.core.recovery.RotatorRecoveryTest' \
    --tests 'dev.leakcode.core.agent.RotatorTurnRunnerTest'
```

`RotatorCoreTest` covers trace parsing, `/64` and `/48` derivation (including
compressed IPv6), proxy line normalisation, dedupe/cap, and burn expiry/cap.
`RotatorRecoveryTest` covers the decision boundary and budget.
`RotatorTurnRunnerTest` covers Rotate → same-provider retry, failed rotation →
direct + hold/failover, dead-proxy `Down` → direct restore + same-provider retry,
and direct `Down` not retrying the same provider.
`OpenAiCompatAdapterTest` covers keyless Free requests (no `Authorization`
header), proof walls, 200 JSON/SSE error payloads classified as quota/clock or
server failures, and prompt cancellation of a slow SSE stream.
`LaneRotatorTest` covers typed lane-start and WARP failures, aggregation of the
whole ladder, custom pool round-robin, and the `VPN_CONSENT` vs
`LANE_UNAVAILABLE` distinction. `RecoveryTextTest` covers hold/auto-resume
wording and `CustomProxyPoolTest` covers pool parsing.
`EngineGateTest` and `WarpConfigTest` cover companion-first pairing and
multi-package WARP inclusion. `WebUiHttpTest`, `QrSetupTest`,
`UpdateCheckerTest` and `DisplayPolicyTest` cover the V2 local surfaces.
