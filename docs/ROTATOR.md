# LeakCode — Exit Rotator

**App by @smugglingbitcoins (Discord) · @larplaw (GitHub)**

The recovery engine in `core/recovery` decides *what to do* when a provider
answers with a wall. The rotator in `core/rotator` is the tool it reaches for on
a **Clock** wall: the provider metered the exit address, so we burn that exit,
bring up a fresh one, prove it carries a request, and retry the same provider.

Reference implementations read for this module:

- **opencode-infinite** (MIT — jeko, Richard-NDC, S1lent): `plugin/sidecar/src/rotate.rs`,
  `state.rs`, `gate.rs`, `warp_direct.rs`, `tor.rs`.
- **ZappCode** (closed source, design only — @urzappy): the decompiled
  `com.zapp.net.guard` package — `RotationEngine`, `WarpPool`, `CloudflareRegister`,
  `WallPause`.

No code from ZappCode is copied; its mechanisms were reimplemented from the
decompiled behaviour notes. The opencode-infinite pieces that are ported
(proxy-list normalisation, burn rules, trace/prove/commit flow) keep the MIT
attribution in the About text.

---

## 1. How the two references rotate

| Step | opencode-infinite | ZappCode | LeakCode now |
|---|---|---|---|
| Trigger | `provider.free-limit` event / retry hook | Quota-wall body signatures (`free usage limit reached`, `quota exceeded`, …) | `Wall.Clock` from `Classifier` (429 or the same quota-wall body signatures on any HTTP status) |
| Exit source | WARP direct (free registration + wireproxy), WARP app CLI, public proxy lists, Tor | Pool of registered WARP profiles (spare identities) | Public HTTP proxy lists (5 feeds, cap 400) |
| Burn | Last exit IP, up to 200, persisted | IPv6 /64 and /48 family, per day, up to 200 | `/64` or `/24` bucket + `/48` or `/16` family, 200 entries, 24 h TTL |
| Probe | `GET cloudflare.com/cdn-cgi/trace` through candidate proxy, 8 s timeout, batches of 24 | Egress measured through the tunnel: v4, v6 /64, edge colo | `ProxyRotator.traceVia` → `TraceParser` |
| Gate proof | Trace again through the real forward-proxy gate (`127.0.0.1:18131`), 3 tries | Same measurement after the hop, before the identity is considered landed | `traceWith(rotator.client)` — the routed OkHttp client every provider call uses, 3 tries |
| Commit | Refuse direct exit, burned exit, previous exit; restore snapshot on failure | Pool spare swapped in only when fresh; `WallPause` after two wall hops | `commit` → `Route(PROXY, …)`; evicts pooled connections; restores previous route on failure |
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

### What is not ported yet

- **WARP / WireGuard tunnel.** opencode-infinite's `warp_direct.rs` registers a
  free Cloudflare WARP profile over HTTPS (`POST https://api.cloudflareclient.com/v0a2158/reg`,
  X25519 keypair, WireGuard interface/peer config) and runs `wireproxy` on
  loopback as an HTTP proxy; ZappCode keeps a pool of such registrations as
  spare identities and hops `/64` by swapping the tunnel. LeakCode has no
  WireGuard stack or `VpnService` yet, so `Route` is ready for a `WARP` kind
  once local mode lands. ZappCode's registration call is
  `POST https://api.cloudflareclient.com/v0a2302/reg` with a base64 X25519 public
  key, `tos` timestamp, `model: PC`, `serial_number`; the response carries the
  assigned `v4`/`v6`, peer public key, endpoint and advertised ports.
- **Tor lane.** opencode-infinite isolates circuits by SOCKS username
  (`socks5h://oi<n>:x@127.0.0.1:19050`), which needs a Tor daemon.
- **Edge re-roll.** ZappCode re-rolls the Cloudflare edge for a new `/64`
  (`edge_reroll`, 1.5 s TTL). Only relevant once WARP is in.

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

Rotation is on by default in `ChatViewModel` (`rotation_enabled` pref) and
can be toggled in Settings → Primary provider settings (also reachable from the
Chat model/provider dialog; turning it off restores the direct route). The
top-bar **Rotate** action calls `ProxyRotator.rotate()` directly and reports the
new exit or the failure reason in the status card. The resolved exit and proxy
host are never written to logs.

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
header), proof walls, and prompt cancellation of a slow SSE stream.
