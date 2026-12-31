# InVxTermux roadmap

Product direction for this Termux fork (`com.involvex.termux_app`, display name
**InVxTermux**): stay in the terminal, develop on PC and phone against the same
git remotes, preview local servers on-device, and optionally attach AI CLIs.

Docs: https://involvex.github.io/termux-app/ · Repo:
https://github.com/involvex/termux-app

> Unofficial fork of [termux/termux-app](https://github.com/termux/termux-app).
> Not affiliated with the Termux maintainers.

## Pillars

| Pillar | Intent |
|--------|--------|
| Terminal-first | git / bun / build stay in-session |
| PC ↔ phone | Same repo: push on PC, pull on phone under `~/repos` |
| Preview | In-app WebView for `http(s)://…` (scan chips → `127.0.0.1:<port>`) |
| AI CLI | e.g. `td-ai` → OpenCode web → Preview |

## Now

Open work, highest first. Done phases live under [Done](#done).

### Parked

- Biometric / app lock
- Cursor thread sync (`:3426`)
- FEAT-025 opt-in tunnels (parked non-goal — only on explicit demand)
- Quarterly platform refresh (FEAT-019b) when due: AGP / compileSdk / NDK /
  bootstrap / Bun pin as its own PR with an all-ABI rebuild
- Share draft for the next release — see `SHARE.md` (do not post from agents)

## Later

- Nothing queued beyond [Now](#now) and [Parked](#parked)

## Non-goals (for now)

- Full in-app IDE / multi-tab browser
- Reverse tunnels / public URLs by default
- Shipping every npm CLI as an app-managed wrapper

## Done

Shipped phases, oldest first.

### 1. Runtime (done)

- Bundled Android Bun (`$PREFIX/libexec/bun` + `$PREFIX/bin/bun` shim)
- Shim preloads `libinvapp-bun-seccomp.so` (Android seccomp SIGSYS→ENOSYS) and
  injects `--os=android` on install/add/create
- Redirector rewrites `#!/usr/bin/env` so stock `npm`/`npx` shebangs work
- Default cwd `~/repos` (exec); shared storage for browse/sync only

### 2. Preview (done)

- Drawer **Preview** → `LocalhostPreviewActivity`
- Port field + **Scan** → listening TCP chips (one-tap open)
- Any `http`/`https` navigation; cleartext permitted (LAN/dev); scan chips default to loopback

### 3. AI tools (done — bootstrap)

- `opencode-setup` — download official `opencode-native` linux-gnu tarball (Rust TUI + bundled server) + glibc wrappers
- `td-ai [port]` — install if needed, start OpenCode (now `opencode-server` / `opencode-cli serve`, default **4000**)
- Not baked into the APK; installs into the Termux prefix on demand

### 4. Workflow UX (done)

- Drawer snippets: `git pull`, `bun i`, `bun run dev`, **Repos**, **Run…**
- Default extra-keys row: pull / bun i / dev / repos (if user has not customized `extra-keys`)
- Snackbar when a preferred localhost port newly appears → open Preview
- Repo picker (`~/repos`) and `package.json` script run sheet

### 5. LAN share (done — opt-in)

- Preview **Copy LAN** / long-press port chip → clipboard `http://<wifi-ip>:<port>/`
- Only when the server listens on `0.0.0.0` / `::` (loopback-only binds explain how to fix)
- No public tunnels by default

### 6. Dev CLI reliability (done)

- `node` shim → Bun when `nodejs` pkg is absent (package bins with
  `#!/usr/bin/env node`)
- Bun preload = seccomp + redirector (SIGSYS fix **and** shebang rewrite for
  bunx children)
- `bunx` passes `--bun`; `td-dev [script]` for Preview/LAN hints; hardened `td-ai`
- [bun-termux-loader](https://github.com/kaan-escober/bun-termux-loader) is for
  glibc `bun build --compile` bundles — not needed for our official Android Bun

### 7. Vite golden path + AI session UX (done)

- `td-scaffold [name] [template]` — Vite app under `~/repos` (default
  `react-ts`; also `react`, `vue`, `vanilla-ts`, `pwa`, …) with `dev` on
  `0.0.0.0:5173` for Preview / Copy LAN; seeds `.gitignore` + README;
  flags `--here` / `--no-install`
- Drawer **New…** → name + template → runs `td-scaffold`
- Drawer **AI** → `td-ai` in the current session + open Preview on `:4000`
### 8. Vite-PWA scaffold (done)

- `td-scaffold [name] pwa` / `pwa-react` — create-vite base + `vite-plugin-pwa`
  (autoUpdate, basic manifest, same `0.0.0.0:5173` Preview / Copy LAN path)
- Drawer **New…** lists `pwa` and `pwa-react` alongside vanilla/react/vue
- Dev remains the golden path; `bun run build` produces a installable PWA
  for home-screen use (no Capacitor / native packaging)

### 9. AI session status + control (done)

- Drawer **AI** probes OpenCode: missing / installed / ready (listening on `:4000`)
- Start `td-ai` only when needed; if ready, jump straight to Preview
- Drawer **Stop AI** — SIGTERM listeners on `:4000` (+ `pkill` OpenCode fallback)
- Optional Snackbar: recent terminal error → copy for paste into OpenCode

### 10. Clone into ~/repos (done)

- `td-clone <git-url> [name] [--bun-i]` — clone under `~/repos` (name from URL if omitted);
  preloads path redirector so stock git works with this package id
- Drawer **Clone…** → URL + name + optional **bun install**
- Completes PC ↔ phone: push on desktop, clone/pull on phone

### 11. OpenCode postinstall + customizable quick bar (done)

- `opencode-setup` downloads official `opencode-native` linux-gnu tarball from
  `anomalyco/opencode` `cli-rs-v*` (live version lookup, fallback `0.1.0-preview.8`;
  keeps server + TUI together), then `glibc` +
  ld-linux wrappers (`LD_PRELOAD=` so the path redirector does not reinject;
  `OPENCODE_TS_BIN` points at `opencode-cli`)
- Drawer quick bar: fewer/taller defaults; **⋯** overflow; **Customize bar…**
  picks which actions appear; long-press **AI** stops OpenCode

### 12. Widget ~/.shortcuts templates (done — Phase 1)

- App seeds `clipboard-speak`, `clipboard-to-file`, `git-pull-repos`,
  `screen-ocr`, and `tasks/td-ai` under `~/.shortcuts` on first launch
- Settings + right-drawer picker: install / reset / status (Widget APK, API APK,
  `pkg termux-api`); **Run once** from the drawer

### 12b. Screenshot OCR + capture API (done)

- `$PREFIX/bin/td-screen-ocr` + widget `screen-ocr`: OCR → clipboard via
  `tesseract` + `termux-clipboard-set` (toasts hint missing eng/other lang packs)
- Prefers `$PREFIX/bin/termux-screenshot` (Termux:API `Screenshot` /
  MediaProjection consent → `~/repos/screen-ocr/latest.png`); falls back to
  newest file under Screenshots (`termux-setup-storage`)
- Upstream-ready CLI: `contrib/termux-api-package/scripts/termux-screenshot.in`
  (needs matching Java API before merge to termux-api-package)
- Termux:X11 is out of scope (does not capture the Android display)

### 12c. KeepAlive FQCN + Tools gesture + more API widgets (done)

- Seeded `termux-api-start` / `termux-api-stop` with KeepAlive FQCN; redirector
  rewrites short/broken KeepAlive components
- Two-finger swipe down / Ctrl+Alt+T opens Tools (end) drawer
- Optional widget catalog: camera-photo, wifi-info, battery-status,
  torch-toggle, share-clipboard, open-settings, vibrate, volume-info,
  location, telephony-info, stop-ai

### 12d. AI polish + release 0.202.0 (done)

- Drawer AI when already ready: snackbar **Copy LAN** if `:4000` is wildcard-bound
- `AiSessionHelper` ignores leftover bun JS `opencode` stubs; also finds
  `$PREFIX/libexec/opencode`
- `tasks/td-ai` exits early when `/global/health` is already healthy
- Optional `stop-ai` widget companion

### 12e. OpenJDK 17 helper (done — on-demand, not APK-bundled)

- `td-jdk-setup` — `pkg install` OpenJDK 17 with explicit Depends + Recommends
  (`libandroid-shmem`, `openjdk-17-x`, …) and `dpkg --configure -a` recovery
- `jdk-doctor` — PATH, JVM tree, pkg status
- Docs: [openjdk.md](docs/openjdk.md) — why embedding ~100 MiB/arch in the APK
  is deferred; mirrors `opencode-setup` on-demand model

### 13. InVx Terminal Widget module (done)

- `:termux-terminal-widget` — gardockt Termux Terminal Widget adapted for
  InVxTermux (`com.involvex.termux_app.terminalwidget`, local `termux-shared`,
  `RUN_COMMAND` for command-output home widgets)

### 14. Classic Termux:Widget module (done)

- `:termux-widget` — [involvex/termux-widget](https://github.com/involvex/termux-widget)
  adapted as `com.involvex.termux_app.widget` / `com.invapp.widget` with
  `sharedUserId` + same test key (one-tap `~/.shortcuts` scripts)

### 15. Docker / Podman container (done - Phase 1)

- [`involvex/termux-docker`](https://github.com/involvex/termux-docker) — fork
  of upstream `termux/termux-docker`; `generate.sh --invapp` layers this repo's
  `app/src/main/assets/invapp/` seed tree onto the generated rootfs
- Same helpers as the APK: `bun`, `bunx`, `td-dev`, `td-scaffold`, `td-clone`,
  `td-ai`, `td-upgrade`, `opencode-setup`, `cursor-agent-setup`, `td-info`,
  hacker `colors.properties`, `~/.shortcuts` templates
- Deliberately dropped (Android-only): path redirector, bun seccomp shim,
  OpenCode DNS shim. Deliberately kept: `--os=android` (the prefix is bionic
  even in a container) and the Termux `glibc` + `ld-linux` wrappers
- `arm` / `i686` images are base-only — bun publishes no 32-bit build, same as
  the APK. Docs: [`docs/docker.md`](docs/docker.md) · `docker/README.md`
- Follow-up: AI stack helpers (`opencode-setup`, `cursor-agent-setup`,
  `td-upgrade`, …) live under `app/src/main/assets/invapp/` (Phase 19).
  Scaffold/JDK/OCR moved in Phase 33; `td-pg` / Kilo / Cline moved in Phase 38.
  `td-resource-*` moved in Phase 39 (device-only; container `seed.sh` skips them)

### 16. First-run setup + login banner (done)

- `ivx-configure` — pure-bash TUI: appearance (banner style/colour/custom
  figlet art), shell completions (`git gh npm pnpm docker kubectl helm
  terraform deno tailscale cargo rustup just uv bun`), package groups
  (essentials / quality / build / network, no implicit `pkg update`), doctor,
  AI hints, reset. Flags: `--yes` / `--dry-run` / `--no-color`
- `ivx-doctor` — thin wrapper over `ivx-configure doctor [--strict] [--network]`,
  matching the `bun-doctor` / `jdk-doctor` convention
- Login banner — pre-rendered **pixelfont** art (pyfiglet output for
  “InvolveX”; the GPL `.flf` font is not shipped) rendered by
  `$PREFIX/lib/invapp/banner.sh` from `$PREFIX/etc/profile.d/`, with `plain` /
  `mini` / `small` fallbacks on narrow terminals and `NO_COLOR` support
- Hook guards keep automation byte-clean: `BASH_VERSION` + interactive `$-` +
  `[ -t 1 ]` + `TERM!=dumb` + no `SSH_ORIGINAL_COMMAND`; opt out per session
  (`INVAPP_NO_BANNER=1`) or permanently (`banner off`). Never edits
  `~/.bashrc` / `~/.profile`; zsh is documented-only
- User config stays user-owned in `${XDG_CONFIG_HOME:-~/.config}/invapp/`
  (`config`, `art.txt`); a broken config cannot break login
- Wired into the drawer: quick-bar catalog entry (`Setup`, opt-in) plus
  right-drawer **Setup**; `IvxConfigureInstaller` reseeds on every app start
  and after a fresh bootstrap; container `seed.sh` copies the same files
- Docs: [docs/configure.md](docs/configure.md)

### 17. PC ↔ phone Sync + Preview Share (done)

- Repos picker shows git badges (branch, dirty count, ahead/behind) via
  `git status --porcelain=v1 -b` (cached ~10s, off UI thread)
- Repo actions: Open / Safe pull (`--ff-only`, blocked when dirty) / Branches…
- Quick-bar **td-sync** (tap) + long-press for cwd `git pull --ff-only`;
  extra-keys PULL → `td-sync`
- `$PREFIX/bin/td-sync` — fetch + ff-only across `~/repos` (skips dirty);
  widget `git-pull-repos` prefers `td-sync`
- Preview **QR LAN** (ZXing encoder) beside Copy LAN; same wildcard-bind gate;
  caption “same Wi‑Fi only, no public tunnel”
- Quick-bar customize preserves user order; **Reorder…** (tap to move up)

### 18. Support UX — AI Doctor + Preview diagnostics (done)

- Settings → **AI Doctor**: status card (binary / shim / TLS cert / stub /
  `:4000` health), Run checks, Repair (`opencode-setup`), Start (`td-ai`),
  Open Preview, Stop AI; `OPENCODE_HOST` loopback toggle + optional
  `OPENCODE_VERSION` pin (shell env on inject)
- Drawer **⋯** → **AI Doctor…**; long-press **AI** → Stop / AI Doctor
- Preview error page: error code/description + tappable Scan / Reload /
  Copy LAN / QR LAN (`invapp://preview/…`); OpenCode hint when port is 4000
- TalkBack `contentDescription` on quick-bar + Preview toolbar
- Docs: `:4096` → `:4000` hygiene; [litert.md](docs/litert.md) for on-device LLM

### 19. Workflow polish + AI asset unification (done)

- Settings → **Bun**: stamp / APK pin / libexec status; `bun-version` +
  `bun-upgrade --check` (never `bun upgrade` / self-replace `.incbin`);
  **Update via APK** → GitHub Releases
- Preferred-port **notification** when a watched port appears while the app
  is backgrounded (toggle next to Preferred ports; deep-link Preview)
- Widget **Run…** dialog with safe args/env quoting; optional catalog
  `td-dev`
- Move `opencode-setup`, `opencode-fix-net`, `cursor-agent-setup`,
  `td-agent-worker`, `td-upgrade` from `TermuxBunInstaller` Java literals
  into `app/src/main/assets/invapp/bin/` (container seed parity)

### 20. Session continuity + safer LAN (done)

- **Session restore** after process death / Android 12+ phantom kill: persist
  cwd + title for interactive sessions (`SessionSnapshot`); cold start with no
  live sessions offers **Restore N** (fresh shells in last directories — no
  scrollback). Skip on RUN shortcut / failsafe / `auto_start_console`
- **OpenCode loopback by default**: `opencode-server` / `AiPrefs` default
  `127.0.0.1`; LAN is opt-in (`OPENCODE_HOST=0.0.0.0` or AI Doctor toggle)
- **Copy LAN / QR LAN** first-use confirm (same Wi‑Fi only, not a public
  tunnel) with don’t-ask-again

### 21. One-tap backup / restore (done)

- Settings → **Backup**: export `backup-YYYYMMDD.zip` to
  `~/storage/shared/InVxTermux/` (needs storage / `termux-setup-storage`)
- Zip contents: `repos-manifest.json` (name/url/branch — not `~/repos` trees),
  `~/.termux`, `~/.shortcuts`, workflow bar + extra-keys prefs
- Secrets (`.npmrc`, `.git-credentials`, OpenCode auth) omitted unless
  **Include secrets** is checked
- Restore overwrites those trees/prefs; offers `td-clone` for missing remotes
- Terminal-widget Auto Backup rules: explicit sharedpref include/exclude
  (main app stays `allowBackup="false"`)

### 22. See what’s wrong — offline Help + Preview console + diagnostics (done)

- **Help** (drawer / Preview error **Help**): Markwon offline docs from
  `assets/help/` (`install`, `workflow`, `ai`, `troubleshooting`, `configure`,
  `openjdk`, `cursor-agent`, `run-command`); title filter; in-app `invapp://help/…` links;
  external http(s) opens the browser. Gradle `copyHelpAssets` keeps assets in
  sync with `docs/`
- Settings → Preview: **Show Preview console** (sheet + Debug logcat;
  `WebContentsDebuggingEnabled` only while on) and **Desktop site** (UA toggle)
- Settings → Debugging → **Export diagnostics zip** →
  `~/storage/shared/InVxTermux/diag-YYYYMMDD-HHmm.zip` (report.md + versions +
  AI stamps; no secrets; consent dialog; Log Level unchanged)

### 23. CLI unification + extract / OpenCode TUI harden (done)

- **`ivx-setup`** — component TUI / flags (`bun` / `opencode` / `kilo` /
  `agent` / `hermes` / `linux` / packages); wraps existing installers; `td-*` stay
- **`ivx-fix`** — `dpkg` / `dns` / `opencode` / `kilo` / `hermes` / `paths`
- **`ivx-hermes-setup`** — official aarch64 canary apt + shebang /
  `LD_LIBRARY_PATH` heal on this PREFIX (redirector skips `lib/hermes-agent/`
  script + env nested-path rewrites; host `libicu` for dashboard)
- **`ivx-doctor`** — PATH / `~/.bashrc` dead-entry + `~/.kilo/bin` ELF shadow
  WARN (read-only; never edits bashrc)
- **`ivx-backup` / `ivx-restore`** — portable zip of `~/.termux`, shortcuts,
  repos manifest (Settings Backup still owns SharedPreferences)
- **OpenCode TUI** — `$PREFIX/bin/opencode` attaches to `:4000` via `--server`
  or falls back to `--standalone` (skips broken `service.ensure` / `serve`)
- **Extract** — stage `libacl.so*` (+ prior `libandroid-glob`) into
  `proot-libs` for `td-resource-linux`
- **Bun messaging** — `td-resource-bun` is read-only; APK pin only

### 24. Theme + extra-keys polish (done)

- **FEAT-015** — Settings theme picker (Hacker / Matcha / Paper / System) +
  font-size stepper (12sp floor); Reset to Hacker v2
- **FEAT-016** — Visual page-2 extra-keys editor (drag reorder, presets,
  import/export under `InVxTermux/keys/`); chrome only (no ExtraKeysView drag)

### 25. targetSdk 34 + edge-to-edge (done)

- `targetSdkVersion` 28 → **34** (`minSdk` 21 kept)
- `TermuxService` / `RunCommandService` `foregroundServiceType=specialUse` +
  `POST_NOTIFICATIONS` runtime ask; immutable notification PendingIntents
- Edge-to-edge + `WindowInsetsCompat` IME/fullscreen; OnBackPressedDispatcher
- Scoped storage: legacy flags kept for minSdk path; document target-34 behavior

### 26. First-launch setup checklist (done)

- **FEAT-018** — Skippable 4-step wizard (storage / ~/repos / Preview / AI);
  re-run from Help actions sheet or Settings → Setup checklist

### 27. Deps + deprecation hygiene (done)

- **FEAT-019** — Pin `commons-io` back to **2.5** (minSdk 21 / no `Path`); Gradle
  Dependabot grouped minor/patch (ignore AGP major + `commons-io` >2.5)
- **FEAT-021** — Notification channel sound/vibrate/lights on API 26+ (keep
  `setDefaults` below O); Terminal Widget `onRestored` migrates prefs by id

### 28. Backlog honesty + offline Help parity (done)

- **DOC-01** — Refresh `suggestions.md` to `v0.211.4`: reconcile stale "Details"
  entries (FEAT-002/004/011 shipped), move open work into the phased backlog,
  park FEAT-025 as a non-goal
- **DOC-01b** — `ivx-termux-setup` skill now requires explicit human confirmation
  for `allow-external-apps=true` + the RUN_COMMAND grant; "documented as TODO"
  is no longer a passing state
- **DOC-02** — Offline Help covers all 13 reader-facing `docs/` pages (adds
  `index`, `about`, `litert`, `nethunter`, `docker`) via `copyHelpAssets`,
  `HelpIndex` and `HelpIndexTest`; relative `*.md#anchor` links resolve through
  `invapp://help/<id>`
- **DOC-02b** — `docs/install.md` documents the intentional `minSdk 24` for
  `:termux-terminal-widget` (main app / other plugins stay at 21)
- Docs-only at land time; shipped to users in **v0.211.5** with Hermes

### 28b. Hermes Agent for this PREFIX (done — v0.211.5)

- **`ivx-setup hermes-agent`** / `ivx-hermes-setup` — official aarch64 canary
  apt + heal (no competing `$PREFIX/bin/hermes` wrapper)
- Redirector skips `lib/hermes-agent/` script/env rewrites and
  `$PREFIX/bin/hermes{,-agent,-acp}` symlink paths
- Shebang heal uses `$PREFIX/bin/sh` (not `/system/bin/sh`); nested
  `LD_LIBRARY_PATH` + host `libicu` for `hermes dashboard`
- `ivx-fix hermes` after upgrades; reopen the app so helpers reseed

### 29. Emulator conformance, one fix per PR (done — v0.211.6)

- **FEAT-020a** — ECH (`CSI X`) clears character attributes
  (`TerminalEmulator.java`) + `ControlSequenceIntroducerTest`
- **FEAT-020b** — DECOM origin applies to rectangular area operations
  (DECCARA/DECRARA) + `RectangularAreasTest`
- **FEAT-020c** — DECSET 45 reverse wraparound (default off; needs DECAWM)
  + `DecSetTest` / `CursorAndScreenTest`
- Parked (not blocking): cursor thread sync (`:3426`)

### 30. Accessibility + i18n base (done — v0.211.7)

- **FEAT-022a** — TalkBack pass (**done** — PR #45)
- **FEAT-022b** — System font scale 200% (**done** — PR #46): Preview error
  `textZoom`, terminal SP 12sp floor, Help/dialogs/console layout
- **FEAT-022c** — String audit (**done** — PR #47): `translatable="false"` on CLI
  tokens / symbols / brand / theme ids; extract session-unavailable label;
  gate test forbids premature `values-de`/`values-zh`

### 31. LAN freshness + AI lifecycle safety (done — v0.211.8)

- **FEAT-004b** — Live Wi-Fi IP watcher: `NetworkCallback` in Preview refreshes
  Copy LAN / QR hints and dismisses an open QR when the Wi‑Fi IP changes
  (`ACCESS_NETWORK_STATE` already declared); keep the wildcard-bind gate and
  first-use confirm
- **FEAT-010b** — Opt-in **Stop AI on background** (default off): AI Doctor
  toggle; only for a session this app started, and not while
  `td-agent-worker` runs. Biometric lock stays deferred

### 32. Toolchain single source of truth + cadence (done — v0.211.8)

- **FEAT-006b** — `app/bun-versions.json` for version + SHA-256 consumed by
  `downloadBunBootstraps` and exposed via `BuildConfig.BUNDLED_BUN_VERSION`;
  `TermuxBunInstaller.BUNDLED_BUN_VERSION` aliases BuildConfig;
  `BunVersionHelperTest` JSON↔BuildConfig parity check
- **FEAT-019b** — Quarterly AGP / compileSdk / NDK refresh checklist in
  `AGENTS.md` (all-ABI bootstrap rebuild required; no silent bumps)

### 33. Seed-tree parity + offline scaffold (done — v0.211.9)

- **FEAT-013c** — Move Java-literal helpers (`td-jdk-setup`,
  `invapp-openjdk-recover`, `invapp-openjdk-repack-install`, `jdk-doctor`,
  `invapp-vite-pwa.mjs`, `td-scaffold`, `td-clone`, `termux-api-start` /
  `termux-api-stop`, `termux-screenshot`, `td-screen-ocr`, legacy
  `create-expo` cleanup) into `assets/invapp/`; install via
  `assetWithBashShebang` / `writeExecutableAsset`; UX branches on
  `INVAPP_ON_DEVICE`; KeepAlive FQCN via `@KEEPALIVE_COMPONENT@`
- Cache `create-vite` tarballs under `$PREFIX/var/td-cache` for offline retry;
  `shell_lint.yml` + `TermuxBunInstallerFeat013cTest` gate the batch

### 34. Documentation parity for shipped tooling (done — v0.211.9)

- **DOC-03** — Document `td-pg` (PostgreSQL manager), `td-kilo-setup` / `kilo`
  and `td-cline-setup` / `cline` in `docs/dev-tools.md` + README "Features";
  offline Help page via `copyHelpAssets` / `HelpIndex` (`dev-tools`)
- MkDocs `--strict` and `HelpIndexTest` (14 pages) gate the batch

### 35. Grok Build setup (done — v0.211.10)

- **`grok-setup`** — downloads the official unified `agent-host-*-linux-*`
  (static musl), byte-patches `/etc/resolv.conf` → `/sdcard/.grokdns`
  (needs `termux-setup-storage`), seeds launchers
  `$PREFIX/bin/{grok,agent,agent-host,gork}`
- `cursor-agent-setup` remains a deprecated shim → `grok-setup`
- Drawer **AI** / Preview stay OpenCode (`td-ai` / `:4000`); Grok is a
  separate on-demand CLI path
- Docs / offline Help: `docs/grok.md` (replaces `cursor-agent.md`)

### 36. Unassigned character width (done — v0.211.11)

- **FEAT-020d** — `TerminalRow.setChar` maps `Character.UNASSIGNED` /
  `SURROGATE` to `UNICODE_REPLACEMENT_CHAR` (same as UTF-8 decode) so they
  occupy one column and never take the combining path; restores ATE #145
  assertions in `TerminalRowTest` + `WcWidthTest.testUnassignedNotCombining`
- Parked (not blocking): cursor thread sync (`:3426`); tunnels

### 37. OpenCode official Rust TUI (done — v0.211.11)

- **`opencode-setup`** downloads the official `anomalyco/opencode`
  `cli-rs-v*` linux-gnu tarball (bundled server + `opencode-native` Rust TUI)
- `$PREFIX/bin/opencode` dispatches CLI verbs to `opencode-cli`; the TUI
  attaches to `:4000` or `--standalone`. `--binary` of a single file seeds
  the checksum-verified pair
- Docs / offline Help: `docs/ai.md`. Do **not** run `opencode-native update`
- Also in **v0.211.11**: dpkg healer stops adding blank `*.list` lines

### 38. Seed-tree parity for PostgreSQL / Kilo / Cline (done — v0.211.12)

- **FEAT-013d** — Move `td-pg`, `td-kilo-setup` / `kilo`, and
  `td-cline-setup` / `cline` from top-level APK assets into
  `assets/invapp/bin/`; install via `assetWithBashShebang`; container
  `seed.sh` copies the same files. Portable `#!@BASH@` + `env.sh`.
  Keep Kilo/Cline `LD_PRELOAD=` empty + `ld-linux --preload` DNS shim.
  `td-kilo-setup` still rewrites `$PREFIX/bin/kilo` after install.
- Gate: `TermuxBunInstallerFeat013dTest` + `shell_lint.yml`

### 39. Seed-tree parity for `td-resource-*` (done — v0.211.13)

- **FEAT-013e** — Move `td-resource`, `td-resource-linux`,
  `td-resource-python`, `td-resource-qemu`, `td-resource-bun`,
  `td-resource-ai`, and `td-resource-litert-lm` from
  `ResourceScriptsInstaller` Java literals into `assets/invapp/bin/`.
  Portable `#!@BASH@` + `env.sh`; device install via
  `assetWithBashShebang`. Keep linux extract binds, empty
  `LD_PRELOAD=` fallback tar, and LiteRT GL stub / `os.link` shim.
- Container `seed.sh` skips `td-resource-*` (same as `proot`): the
  image already is a Linux rootfs and has no Android LiteRT path.
- Gate: `ResourceScriptsInstallerTest` + `TermuxBunInstallerFeat013eTest`
  + `shell_lint.yml`

### 40. Graphical phone launcher (done — v0.211.13)

- Opt-in HOME alias (`enable-home-screen-launcher` + Settings **Phone launcher**)
- Graphical home: wallpaper, dock (Terminal pin), swipe-up app drawer, widgets
- App icon still opens the terminal. Docs: `docs/launcher.md`

### 41. targetSdk 35 (done — v0.211.13)

- Bump shared `targetSdkVersion` 34 → 35. Keep `compileSdk` 36, `minSdk` 21
  (terminal-widget 24), AGP, NDK, bootstrap, and Bun pin
- Android 15: `specialUse` FGS may still start from `BOOT_COMPLETED`;
  Help / Report / TextIO / plugin main screens pad edge-to-edge insets;
  `TermuxActivity` opts out of enforced edge-to-edge so the Phase 25 IME
  path stays intact while targeting 35
- NDK 29 already 16 KB-aligns arm64/x86_64 shared libraries; verified after
  assemble. No bootstrap/Bun re-download

### 42. Screen OCR Quick Settings tile (done — v0.211.13)

- Android 7+ QS tile (`ScreenOcrTileService`) runs delayed `td-screen-ocr`
  with the same `SCREEN_OCR_DELAY` / `SCREENSHOT_DELAY_MS` contract as the
  `~/.shortcuts/screen-ocr` widget
- Capture work lives in a started `ScreenOcrCaptureService` so the 10s wait
  survives closing the shade. Grant MediaProjection consent once first
- Gate: `ScreenOcrTileServiceTest` + `WidgetScriptsInstallerTest`
- Docs: `docs/install.md`

### 43. Storage model rewrite (done — v0.211.14)

- Modernize shared storage for `targetSdk` 35 while keeping **All files access**
  (`MANAGE_EXTERNAL_STORAGE`) and `~/storage` symlinks as the supported path
- Cap legacy `READ_EXTERNAL_STORAGE` (`maxSdkVersion` 32) and
  `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion` 29). Keep
  `requestLegacyExternalStorage` for Android 10 devices, where All files
  access does not exist and a `targetSdk` 35 install would otherwise lose
  raw `/sdcard` path access
- Permission checks: API &lt; 30 uses legacy storage permissions; API 30+ uses
  `Environment.isExternalStorageManager()`
- `~/storage/shared` stays browse/sync only (**noexec**); `~/repos` stays the
  exec cwd. Shell keeps direct `/storage/emulated/0` access when All files
  access is granted
- Backup / diagnostics require All files access plus a writable shared-storage
  probe; `termux-setup-storage` still requests access and recreates
  `~/storage/*`

## Day-to-day usage

```bash
cd ~/repos
td-scaffold myapp react   # or: drawer → New… → pwa / pwa-react
td-sync                   # or: drawer → td-sync (ff-only; skips dirty)
td-dev                    # vite on :5173
# Drawer → Preview → Scan → 5173 · Copy LAN / QR LAN when on 0.0.0.0
```

```bash
# AI web UI in Preview (binds 127.0.0.1:4000 by default)
td-ai          # or: drawer → AI (skips start if :4000 already up)
# Preview opens on :4000
# LAN: OPENCODE_HOST=0.0.0.0 td-ai   # or AI Doctor → uncheck loopback
# drawer → Stop AI   # when done
```

```bash
# Clone from PC remote
td-clone https://github.com/org/app.git   # or: drawer → Clone…
# optional: --bun-i
td-dev
```

On desktop: same remote, normal git + bun. Pull on the phone to continue.
