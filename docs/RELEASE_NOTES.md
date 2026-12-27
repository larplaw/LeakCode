# LeakCode v2.1.0

LeakCode v2.1.0 is the UI redesign: flat, dense, monospace and tabbed, with a
red theme, Lucide line icons, a glass follow-up, flat settings pages and a
single column local WebUI. The Free model catalog now matches the live endpoint
so the picker only lists models that exist.

## Redesigned UI

- **Theme and icons.** Red on near-black palette, bundled JetBrains Mono,
  square-cornered flat surfaces, 48dp touch targets and Lucide line icons as
  vector drawables with their license notice. Material filled icons are gone.
- **Tabs.** Sessions button, scrollable session tabs and new chat button on
  top. Tabs show a spinner while generating, a red dot for unread and a red x
  when the last reply failed. The x closes the tab only and offers
  "Tab closed - Undo"; it never deletes the session. Open tabs, order and the
  active tab survive restart. Tapping the active tab or long-pressing any tab
  opens Pin, Share, Close others, Clear, Delete and Rename.
- **Chat.** Your message is a surface block with a 3dp red left bar. Replies
  are plain full width text with a compact footer (red square, model, duration
  when tracked). Thinking rows collapse to "> Thinking" and expand on tap.
  Long-press a message for Copy and Share. Code blocks have a header with
  language, wrap and copy, plus sideways scrolling. Markdown supports compact
  headings, lists, quotes, tables that scroll sideways and underlined red
  links. Errors show the circle-x mark, "Error", the plain reason and Retry.
- **Composer.** Pinned glass composer with a red left bar, 1 to 6 lines, a
  separate draft per tab, model and provider row, Send / Stop button, and a
  filtered slash command list (`/new`, `/sessions`, `/models`, `/providers`,
  `/settings`, `/share`, `/clear`). The composer stays above the keyboard.
- **Sessions drawer.** Search entry, Pinned / Today / Yesterday / date groups,
  short times, active row red bar, per-session actions, Settings row and
  version number.
- **Model picker.** Tall sheet with search focused. Groups: Favorites, Recent
  (last 5), Free models, provider presets and Custom model. Rows show the
  current dot, model name, a single "free" tag and favorite star.
- **Settings.** Full screen section list where every section opens its own
  flat page: Preferences, Appearance, Providers, Models, Commands, Setup QR,
  Local WebUI, Performance, LeakCode Access, Engine & recovery and About.
- **Local WebUI.** Same palette and monospace font, session tabs on top, one
  centered column, pinned composer with Send inside, Enter sends and
  Shift+Enter adds a line. Messages update incrementally and the page only
  scrolls when you are already near the bottom.

## Glass follow-up

- Static near-black backdrop with two soft red glows (18% top right, 10%
  bottom left).
- Haze backdrop blur (20dp, 65% #141414 tint, light noise) on the tab strip,
  composer, drawer, bottom sheets, command list, dialogs and toasts. Messages
  scroll underneath the tabs and composer with padding so nothing is hidden.
- Hairline glass borders with the vertical white edge gradient and red 60%
  focused edges. Panels and dialogs use 12dp corners, rows and code blocks
  8dp, tabs 10dp Chrome-style shapes. The active tab is glass with a thin red
  top edge; inactive tabs are transparent with vertical dividers.
- Solid 92% #141414 fallback on Android below 12L, with the `Glass effect`
  switch in Appearance, Performance mode, or low-RAM devices. Turning glass off
  gives the clean solid version with the same borders and layout.
- Your messages and code blocks stay plain translucent fill (no blur).

## Models and recovery fixes

- **Live Free catalog.** The built-in catalog now lists the 10 free models the
  endpoint actually serves: `big-pickle`, `mimo-v2.6-flash-free`,
  `deepseek-v4.1-flash-free` (default), `iceman-free`,
  `nemotron-3.5-super-vl-free`, `jev-1.13-free`,
  `nemotron-3.5-lightning-free`, `hy4-flash-free`, `muse-ember-1.1-free` and
  `flint-v1.1-free`. Removed ids saved in old profiles and favorites forward
  to the default instead of sending a dead model id.
- **Lane pairing stays optional.** Chat and BYOK calls go direct without the
  lane; pairing it is only needed for exit rotation. No Shizuku or Protect
  requirement.
- **Carried from v2.0.2.** Usage-limit holds are explained in chat with the
  provider countdown and the ways out, WARP VPN consent uses Android's system
  flow, and Settings keeps connection status fresh while open.

## Install

1. Download `LeakCode-v2.1.0.apk` from this release.
2. Allow installs from unknown apps for your browser or file manager.
3. Install on Android 8.0 or newer (`dev.leakcode`). Installing over v2.0.0,
   v2.0.1 or v2.0.2 with the same release signature upgrades both the app and
   companion.

Release builds are signed with the LeakCode release key. The embedded
companion APK is signed with the same key. If a differently signed debug copy
is installed, uninstall it first.

After installing, chat works immediately with Free models or your own provider
key. For exit rotation, open Settings > Engine & recovery, install the lane
companion or embedded Termux fallback, tap *Allow WARP VPN* and accept
Android's VPN dialog, then start the lane. Shizuku Protect stays optional.

## Known limits

- The APK is large (roughly 121 MB and up) because the full universal Termux
  APK is embedded as the fallback runtime, plus the small companion APK.
- The companion lane is arm64-only (`libzapplane.so`). Use the Termux fallback
  on devices where it cannot run.
- Both app and companion must come from the same signed release so the
  signature permission and install upgrade work.
- The built-in Free endpoint is keyless and enforces its own address/usage
  window. When that limit is hit, chat explains the hold and can rotate exits
  through the lane, or you can add your own provider/API key for guaranteed
  access.
- WARP rotation requires Android VPN consent and a running lane. If another
  app already occupies `127.0.0.1:41988`, stop that lane first or expect
  LeakCode to treat it as the running lane.
- Shizuku Protect requires the Shizuku app and its server running. LeakCode
  never bundles Shizuku.
- The local WebUI is loopback-only and stops when the app's ViewModel is
  cleared.
- Setup QR never transfers API keys; add keys locally on the destination device.
- The update checker reports and links to GitHub only; manual download and
  verification are required.
- No export/import or cloud sync for chats, no tool execution or bundled agent
  engine, and in-flight holds do not resume after the app process is killed.
- Chat is single-flight (no steer or queue setting yet).
- Glass blur needs Android 12L (API 32) or newer. Below that, with glass off
  or with Performance mode on, panels use the solid fallback.
