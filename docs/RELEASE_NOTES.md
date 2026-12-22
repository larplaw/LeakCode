# LeakCode v1.0.0

The first full release of the LeakCode Android client, built as a signed release
APK.

## Highlights

- Built-in keyless Free models on OpenCode's inference endpoint, with
  `deepseek-v4.1-flash-free` as the default. No API key or Authorization header
  is sent for Free models.
- Add your own OpenAI-compatible providers (OpenRouter, Groq, DeepSeek,
  Cerebras, Together presets, or any custom endpoint). Keys stay in
  Keystore-backed encrypted preferences.
- Ordered multi-provider failover: reorder, edit, add, remove, or promote any
  provider to primary in Settings. The model picker can promote an existing
  profile without losing its saved key.
- Recovery engine with classified walls (Clock, Size, Down, Unauthorized,
  Policy, Fatal), hold and resume, two-stage proof, and bounded exit rotation
  through public HTTP proxy lists. A dead proxy route restores direct and
  retries the same provider.
- Sliding-window compaction at 85 percent of the active model's context window,
  including after failover to a provider with a smaller window.
- Stop button cancels an in-flight stream and keeps the partial reply.
- Local JSON session archive (newest 50 chats) with a drawer, new chat, clear
  current chat, per-session delete, and cross-session search.
- Black-glass red and white interface with optional seasonal effects and a
  Performance mode.

## Install

1. Download `LeakCode-v1.0.0.apk` from this release.
2. Allow installs from unknown apps for your browser or file manager.
3. Install on Android 8.0 or newer (`dev.leakcode`).

If you previously installed a debug build signed with a different key, uninstall
it first. Release builds are signed with the LeakCode release key.

## Known limits

- WARP/WireGuard and Tor exit lanes are not implemented; the rotator uses public
  HTTP proxy lists only.
- No export/import or cloud sync for chats, no tool execution or bundled agent
  engine, and holds/turns do not resume after the app process is killed.
- Chat is single-flight (no steer or queue setting yet).
