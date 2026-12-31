# InVxTermux — Feature Suggestions Report

> Generated: 2026-09-22 · Updated: 2026-12-31 (Phases 39–42 shipped in v0.211.13; Phase 43 storage rewrite implemented) · Scope: `com.involvex.termux_app`
> Pillars: Terminal-first · PC ↔ phone (`~/repos`) · Preview (`127.0.0.1`) · AI CLI (`td-ai` → OpenCode `:4000`)
> Non-goals respected: no full in-app IDE / multi-tab browser, no public tunnels by default, no per-npm wrappers.
> Sources: `README.md`, `ROADMAP.md`, `AGENTS.md`, `docs/*.md`, `app/build.gradle`, `app/src/main/java/com/invapp/...`, `terminal-emulator`, `termux-shared`, `termux-api`.

## Feature Suggestions Report

### Done (Phase 17–20 / earlier)

| ID | Status | Notes |
|----|--------|-------|
| FEAT-002 | **done** | Recent/starred ports, 3s auto-scan, swipe-refresh — `PreviewPortPrefs` / `LocalhostPreviewActivity` |
| FEAT-003 | **done (Phase 18)** | Error page + Scan/Reload/LAN/QR actions + error detail |
| FEAT-004 | **done (Phase 17)** | QR LAN via ZXing encoder; live Wi-Fi IP watcher still optional |
| FEAT-005 | **done (Phase 18)** | Settings AI Doctor (status, repair, host, version pin) |
| FEAT-006 | **done (Phase 19)** | Settings Bun card + `bun-version` / `bun-upgrade --check` (APK-only update) |
| FEAT-007 | **done (Phase 17)** | Git badges + branch sheet + safe pull + `td-sync` |
| FEAT-008 | **done (Phase 20, narrowed)** | `SessionSnapshot` cwd/title + Restore snackbar (fresh shells; no pty replay) |
| FEAT-009 | **done (Phase 21)** | Settings → Backup zip (repos manifest, ~/.termux, shortcuts, prefs; secrets opt-in) |
| FEAT-010 | **done (Phase 20, narrowed)** | Loopback default + Copy LAN/QR confirm; biometric/auto-stop deferred |
| FEAT-011 | **done** | Copy/export last error in workflow More menu |
| FEAT-012 | **done (Phase 19)** | Preferred-ports Settings + background notification + deep-link Preview |
| FEAT-013 | **done (Phase 7)** | `td-scaffold` already seeds README/.gitignore, `react-ts` default, `--here` / `--no-install` |
| FEAT-014 | **done (Phase 22)** | Console sheet + logcat (gated) + desktop UA; Clear data already shipped |
| FEAT-017 | **done (Phase 19)** | Widget Run… args/env dialog + optional `td-dev` catalog |
| FEAT-023 | **done (Phase 22)** | Settings → Debugging → Export diagnostics zip (no secrets) |
| FEAT-024 | **done (Phase 22, narrowed)** | Offline Markwon Help + Preview error Help → troubleshooting |
| FEAT-026 | **done (Phase 23)** | `ivx-setup` / `ivx-fix` / doctor PATH / `ivx-backup`+`ivx-restore` |
| FEAT-027 | **done (Phase 23)** | OpenCode TUI `--server`/`:4000` or `--standalone`; `libacl` proot-libs |
| FEAT-001 | **done (Phase 25 + 41)** | `targetSdk` 35 + FGS `specialUse` + edge-to-edge / IME insets |
| FEAT-015 | **done (Phase 24)** | Theme picker + font stepper |
| FEAT-016 | **done (Phase 24)** | Visual extra-keys editor (drag / presets / import) |
| FEAT-018 | **done (Phase 26)** | First-launch setup checklist wizard |
| FEAT-019 | **done (Phase 27)** | `commons-io:2.5` pin restored; Gradle Dependabot grouped minor/patch |
| FEAT-021 | **done (Phase 27, narrowed)** | Channel sound/vibrate/lights on O+; widget `onRestored` prefs migrate |

### High Priority Suggestions

| ID | Category | Description | Impact | Effort |
|----|----------|-------------|--------|--------|
| FEAT-001b | Storage | **done (Phase 43)** modernize scoped storage, keep All files access + `~/storage` symlinks | High | Medium |

### Medium Priority Suggestions

| ID | Category | Description | Impact | Effort |
|----|----------|-------------|--------|--------|
| FEAT-020 | Emulator | xterm conformance (ECH / DECOM / DECSET 45 / unassigned→U+FFFD) — **done Phase 29+36** | Medium | High |
| FEAT-022 | Accessibility/i18n | Phase 30 done (022a/b/c) — no locale packs until translators | Medium | Medium |

### Low Priority Suggestions

| ID | Category | Description | Impact | Effort |
|----|----------|-------------|--------|--------|
| FEAT-004b | LAN share | Live Wi-Fi IP watcher for Copy LAN / QR — **done Phase 31** | Low | Medium |
| FEAT-010b | AI lifecycle | Opt-in Stop-AI-on-background — **done Phase 31** | Low | Medium |
| FEAT-006b / FEAT-019b | Toolchain | Bun version/checksum single source + quarterly platform cadence — **done Phase 32** | Low | Medium |
| FEAT-013c | Container parity | Finish Java-literal → `assets/invapp/bin/` helper migration — **done Phase 33** | Low | Medium |
| DOC-03 | Docs | Document `td-pg` / `kilo` / `cline` tooling — **done Phase 34** | Low | Low |
| FEAT-025 | Tunnels (opt-in) | **Parked / non-goal** — Tailscale/Cloudflared guard-railed share; only on explicit demand | Low | High |

---

## Details

### FEAT-001 — Target SDK 28 → 35 + edge-to-edge (Confidence: 95%) — **done Phase 25 + 41**
- **Shipped:** `targetSdk 35`, FGS `specialUse`, `POST_NOTIFICATIONS`, immutable PendingIntents, edge-to-edge + IME insets, OnBackPressedDispatcher. Legacy storage flags kept for minSdk 21; scoped-storage still relies on `termux-setup-storage` / MANAGE_EXTERNAL_STORAGE where granted.
- **Phase 41:** shared property bump to 35; Help / Report / TextIO / plugin main screens pad Android 15 system-bar and IME insets; `TermuxActivity` keeps the Phase 25 keyboard path with a target-35 edge-to-edge opt-out.
- **Still deferred:** biometric lock. Storage-model rewrite shipped as Phase 43 (keep All files access; cap legacy permissions).

### FEAT-002 — Preview history + favorites + auto-scan (Confidence: 90%)
- **Shipped:** `PreviewPortPrefs` persists `recent_ports` / `starred_ports` (max 8)
  and orders chips starred → listening → recent; stale "Current" text below is
  retained as the original suggestion record only.
- **Files:** `app/.../activities/LocalhostPreviewActivity.java:137-184`, `app/.../utils/LocalhostPortScanner.java`, `app/.../utils/PreferredPortWatcher.java`, `res/layout/activity_localhost_preview.xml`.
- **Current:** Manual port field + Scan button + one-shot chips; `onResume` rescans once. No memory of last ports.
- **Suggestion:**
  - Persist `recent_ports` (max 8) + `starred_ports` in `SharedPreferences`; render starred first with ★ toggle on long-press (keep long-press-Copy-LAN via double-action sheet: Copy LAN / Star / Forget).
  - Poll `scanListeningPorts()` every 3s while resumed (existing `mScanExecutor`), diff + animate only on change; add swipe-to-refresh + auto-load lowest new port with snackbar (reuse `PreferredPortWatcher` logic).
  - Remember per-repo default port: read `vite.config.*` / `package.json dev --port` when launched from drawer Repo context.
- **Effort:** Low — all helpers exist.

### FEAT-003 — Preview error page with fix hints (Confidence: 88%)
- **Files:** `LocalhostPreviewActivity.java:91-104,269-272`.
- **Current:** `WebView.loadUrl("http://127.0.0.1:"+port+"/")`; external URLs just toast `msg_preview_only_localhost`. Blank page on refused.
- **Suggestion:** Override `onReceivedError` / `onReceivedHttpError` → local `preview_error.html` asset explaining: (1) is `bun run dev` running? (2) bound on `127.0.0.1` vs `0.0.0.0`? (3) try Scan / Reload / Copy LAN check; buttons: Scan, Reload, Copy LAN, Open `td-dev` cheat-sheet. Preserve path+query when switching ports (`/foo?bar=1` shouldn't reset to `/`).
- **Example:**
  ```java
  @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
      if (r.isForMainFrame()) v.loadDataWithBaseURL(null, renderErrorHtml(port, e), "text/html", "utf-8", null);
  }
  ```

### FEAT-004 — QR-code LAN share (Confidence: 85%)
- **Shipped:** ZXing QR dialog + `QrCodeHelperTest`, wildcard-bind gate, first-use
  confirm and "same Wi-Fi only" caption are in `LocalhostPreviewActivity`.
  Only the live Wi-Fi IP watcher remains — see FEAT-004b / Phase 31.
- **Files:** `app/.../utils/LanShareHelper.java`, `LocalhostPreviewActivity.java:194-236`, `com.invapp.shared.interact.ShareUtils`.
- **Current:** Copy LAN clipboard only when `isWildcardListen(port)`; `mLanHint` shows IP.
- **Suggestion:** Add QR dialog (ZXing core, no new permission) rendering `http://<wifi-ip>:<port>/` + IP + port + wildcard status. Live-watch Wi-Fi IP (NetworkCallback) and invalidate QR on change. Keep loopback-only WebView — QR is for *other devices*. Never auto-expose; keep firewall/VPN warning from `docs/ai.md:42`.
- **Security:** Show explicit "Only same Wi-Fi, no public tunnel" caption; hide QR when bind is loopback-only.

### FEAT-005 — AI setup wizard (Confidence: 92%)
- **Files:** `app/.../utils/AiSessionHelper.java`, `app/.../TermuxBunInstaller.java` (seeds `opencode-setup`, `td-ai`, `opencode-fix-net`), `docs/ai.md`, `WidgetScriptsInstaller.java`.
- **Current:** Drawer AI probes MISSING/INSTALLED/READY via `GET /global/health`; shell scripts handle glibc + `ld-linux --preload` shim + CA/DNS seeding. Users still hit LIBC/DNS/postinstall stub issues.
- **Suggestion:** Settings → AI screen with: (1) Status card (binary path, version, health, shim present, CA present), (2) `OPENCODE_VERSION` pin field + `OPENCODE_HOST` toggle (`0.0.0.0` vs `127.0.0.1`), (3) Run checks button (`getent hosts models.opencode.ai` under glibc, `cert.pem` link, stub detection via `isLikelyOpenCodeStub`), (4) one-tap Repair (re-run `opencode-setup` without wiping `~/.config/opencode`). Surface `extractLastErrorSnippet` output here.
- **Why high:** Biggest support burden in `docs/ai.md:59-99` + `troubleshooting.md`.

### FEAT-006 — Bun update checker (Confidence: 87%)
- **Files:** `app/build.gradle:264-315` (`downloadBunBootstraps`, pinned `1.4.5`), `app/.../TermuxBunInstaller.java`, `docs/troubleshooting.md:5`.
- **Current:** Bun baked via `.incbin` zips, SHA-verified at build; no in-app update path. Users must not use `bun.sh/install` (glibc SIGSYS).
- **Suggestion:** `bun-version` + `bun-upgrade --check` shell helper: query `oven-sh/bun` releases, compare to `$PREFIX/libexec/bun --version`, warn if glibc binary detected, point to next APK release (don't self-replace `.incbin`). In-app Settings card shows bundled vs running version + "Update via APK" link. Prevents signal-31 regressions from stray installs.
- **Maintainability:** Keep checksums in one `bun-versions.json` consumed by Gradle + helper.

### FEAT-007 — Git status + branch picker + safe pull (Confidence: 84%)
- **Files:** `app/.../utils/WorkflowHelper.java:25-27`, `WorkflowBarHelper.java`, widget `git-pull-repos`.
- **Current:** Quick bar injects `git pull\n`, `bun install\n`, `bun run dev\n`; repo picker lists `~/repos`; `package.json` script sheet exists.
- **Suggestion:**
  - Repo row shows `git -c color.ui=false status --porcelain=v1 -b` badge (dirty count, ahead/behind, branch).
  - Branch sheet (`git branch -vv`, filter input) + safe pull (`--ff-only`, stash prompt if dirty) reusing toast/error snippet pipeline.
  - `td-sync` helper: loop `~/repos/*` → fetch + ff-only pull, summary for widget `git-pull-repos`.
- **Perf:** Run git off UI thread (already pattern in `mScanExecutor`); cache status 10s.

### FEAT-008 — Session persist + crash recovery (Confidence: 80%) — **done Phase 20 (narrowed)**
- **Shipped:** `SessionSnapshot` (`invapp_session_snapshot`) persists cwd+title; cold-start snackbar **Restore N** → fresh shells via `createTermuxSession`. No pty/scrollback replay. Skips RUN/failsafe/`auto_start_console`.

### FEAT-009 — One-tap backup / restore (Confidence: 86%) — **done Phase 21**
- **Shipped:** Settings → Backup (`BackupHelper` / `BackupPreferencesFragment`); zip under `~/storage/shared/InVxTermux/`; secrets opt-in; widget Auto Backup rules tightened. Main app stays `allowBackup="false"`.

### FEAT-010 — LAN exposure guard + lock (Confidence: 83%) — **done Phase 20 (narrowed)**
- **Shipped:** `AiPrefs` / `opencode-server` default `127.0.0.1`; Copy LAN / QR LAN first-use confirm + don’t-ask-again. **Deferred:** biometric/app lock, auto-Stop-AI on background.

### FEAT-011 — Copy-last-error + transcript export (Confidence: 90%)
- **Shipped:** `TermuxActivity` exposes both "Copy last error" and
  "Export last error" (`~/repos/.td/last-error.md`, `:1302`);
  `AiSessionHelper.extractLastErrorSnippet()` is covered by tests.
- **Files:** `AiSessionHelper.java:370-422` (`extractLastErrorSnippet`, `ERROR_LINE` regex), `PreferredPortWatcher`.
- **Current:** Regex + snackbar exists but buried.
- **Suggestion:** Promote to drawer overflow "Copy last error" + "Export transcript" (`~/repos/.td/last-error.md` with cwd, cmd, port, health). Add provider-error patterns (`AI_APICallError`, `Failed to fetch models.dev`, `EADDRINUSE`, `getifaddrs`) to regex. One-tap paste target = OpenCode Preview.
- **Effort:** Low — helper already tested.

### FEAT-012 — Configurable preferred ports (Confidence: 82%)
- **Files:** `PreferredPortWatcher.java`, `WorkflowHelper.java:34` (`VITE_DEFAULT_PORT=5173`), `LocalhostPortScanner.java`.
- **Current:** Hardcoded preferred set (5173, 4096, …).
- **Suggestion:** Settings multi-input (e.g. `5173,3000,8080,4096`) + per-template defaults (Vite 5173, Expo 8081, Astro 4321). Notify via notification channel (not only snackbar) when a watched port appears while app backgrounded — with Preview deep-link.
- **Perf:** Keep scan off UI thread; debounce 2s.

### FEAT-013 — Scaffold hardening (Confidence: 85%)
- **Files:** `WorkflowHelper.java:48-52` (`VITE_TEMPLATES`), `TermuxBunInstaller.java` (`td-scaffold`), drawer New… sheet.
- **Current:** `vanilla/react/vue/vanilla-ts + pwa/pwa-react`, `0.0.0.0:5173`.
- **Suggestion:** Default `react-ts` (not `vanilla`) for real apps; seed `.gitignore` (node_modules/dist), `README.md` with Preview/LAN steps, `vite.config` host/port pinned; cache `create-vite` tarball under `$PREFIX/var/td-cache` for offline retry; add `--here` (scaffold in cwd) + `--no-install` flags. Validate name (no spaces, no `/storage` noexec path).
- **Non-goal guard:** No native/Capacitor packaging — PWA build stays the path.

### FEAT-014 — WebView diagnostics (Confidence: 78%) — **done Phase 22**
- **Shipped:** Settings → Show Preview console + Desktop site; console sheet + Debug logcat when on; Clear data already present.

### FEAT-015 — Theme + font controls (Confidence: 75%) — **done Phase 24**
- **Files:** `TermuxHackerThemeInstaller.java`, `~/.termux/colors.properties`, `TerminalViewPreferencesFragment.java`.
- **Current:** Hacker green-on-black v1/v2; green-bar `ls` clash fixed in v2 but still one theme.
- **Suggestion:** Theme picker (Hacker / Matcha / Paper / System) writing `colors.properties` + `font.ttf` size stepper + pinch-to-zoom in terminal (scale `TerminalView` text, persist). Preview theme before apply; "Reset to Hacker v2" escape hatch.
- **A11y:** Honor system font-scale minimum 12sp.

### FEAT-016 — Visual extra-keys editor (Confidence: 72%) — **done Phase 24**
- **Files:** `ExtraKeysBarHelper.java`, `TermuxTerminalExtraKeys.java`, `~/.termux/termux.properties` (`extra-keys` writer).
- **Current:** 2-row nav + swipe workflow page; Customize via list.
- **Suggestion:** Drag-reorder grid + live preview + import/export JSON (`~/storage/shared/InVxTermux/keys/*.json`). Keep quoted `extra-keys` writer; validate syntax before save; preset: Minimal / Bun Dev / AI.
- **Maintainability:** Isolate writer for upstream merge ease (per `AGENTS.md §4`).

### FEAT-017 — Widget run-with-args (Confidence: 76%)
- **Files:** `WidgetScriptsInstaller.java`, `WidgetScriptsUi.java`, `~/.shortcuts/*`, `docs/install.md:55-106`.
- **Current:** Seed + picker + Run once; tap shows Running toast.
- **Suggestion:** Run-once dialog with args field (`$1…`) + env (`PORT=…`) for `td-dev`/`td-ai` tasks; add `stop-ai` + `preview-5173` to optional catalog; surface missing-prereq hints (Widget APK / API APK / `pkg termux-api` / `tesseract`) inline, not just toast.
- **Security:** Quote args via existing `shellSingleQuote`; block `;|&$()` injection in args field.

### FEAT-018 — First-launch wizard (Confidence: 81%) — **done Phase 26**
- **Shipped:** Skippable 4-step checklist (storage / `~/repos` / Preview / AI); re-run from Help or Settings → Setup checklist.

### FEAT-019 — Dependency + NDK hygiene (Confidence: 88%) — **done Phase 27 (narrowed)**
- **Shipped:** Restored `commons-io:2.5` pin (2.14 had drifted past the minSdk-21 `Path` cap); Gradle Dependabot with grouped minor/patch, AGP major ignored, `commons-io` >2.5 ignored. `dependency-submission.yml` already present.
- **Deferred (quarterly):** AGP / compileSdk / NDK bumps that need an all-ABI bootstrap rebuild.

### FEAT-020 — Emulator conformance (Confidence: 70%) — **done Phase 29 (020a/b/c) + Phase 36 (020d)**
- **Shipped:** ECH clears attrs; DECCARA/DECRARA honor DECOM; DECSET 45 reverse wrap (default off, needs DECAWM).
- **Shipped (020d):** `TerminalRow.setChar` maps `UNASSIGNED`/`SURROGATE` → `U+FFFD` before width; ATE #145 + `WcWidthTest.testUnassignedNotCombining`.
- **Parked:** cursor thread sync (`:3426`).
- **Files:** `terminal-emulator/.../TerminalEmulator.java`, `TerminalRow.java`, `src/test/...`.

### FEAT-021 — Deprecated API sweep (Confidence: 90%) — **done Phase 27 (narrowed)**
- **Shipped:** `NotificationUtils` maps sound/vibrate/lights onto the channel on API 26+ and keeps `setDefaults` only below O; crash/plugin channels pass `NOTIFICATION_MODE_VIBRATE`. Terminal Widget `onRestored` migrates SharedPreferences keys old→new id.
- **Already done earlier:** `OnBackPressedDispatcher` (Phase 25). FGS / Preview channels stay silent via the 4-arg `setupNotificationChannel` overload.

### FEAT-022 — Accessibility + i18n (Confidence: 74%)
- **Files:** `res/values/strings.xml`, drawer layouts, `ExtraKeysView.java`, `WidgetScriptsUi.java`, `WorkflowHelper.java`.
- **022a (done, PR #45):** TalkBack labels + 48dp targets; extra-keys haptic.
- **022b (done, PR #46):** `FontScaleUtils`; Preview error `textZoom`; terminal SP floor.
- **022c (done, PR #47):** `translatable="false"` audit; no `de`/`zh` until contributors.
- **Test:** StringsTranslatableAuditTest + spot-check CLI bar labels unchanged.

### FEAT-023 — One-tap diagnostics bundle (Confidence: 87%) — **done Phase 22**
- **Shipped:** Settings → Debugging → Export diagnostics zip under `InVxTermux/diag-*.zip` (report + versions + AI stamps; consent; no secrets).

### FEAT-024 — Offline help + search (Confidence: 79%) — **done Phase 22 (narrowed)**
- **Shipped:** Markwon `HelpActivity` + `assets/help/` subset; filter; Preview error Help → troubleshooting.

### FEAT-025 — Opt-in tunnels (explicit non-goal, guard-railed) (Confidence: 60%)
- **Files:** `LanShareHelper.java`, `ROADMAP.md:151-155` (Non-goals).
- **Current:** No public tunnels by default (correct).
- **Suggestion:** *Only if demanded:* settings-gated (`Enable public share — I understand risks`) that shells to user-installed `cloudflared`/`tailscale` with loopback guard + auto-stop on app exit + prominent banner. Never baked default. Prefer Tailscale (identity) over random public URLs.
- **Security:** Requires explicit opt-in + warning + audit log; default stays LAN-only.

---

## Security, Performance, Maintainability — Cross-cutting Notes

- **Security:** Keep Preview loopback-only (`isAllowedLoopbackUrl`), keep `LD_PRELOAD=` empty for glibc wrappers (never `unset`, never shim in `LD_PRELOAD`), keep `sharedUserId com.invapp` + same-signature plugin set, keep `RUN_COMMAND` allowlist + FQCN KeepAlive (`termux-api-start`), redact `Verbose` PII, validate `td-clone`/`td-scaffold` names + widget args quoting.
- **Performance:** Port scan + git status + AI health off UI thread (existing `mScanExecutor` pattern); reuse buffers in draw/input hot paths; `StringBuilder` over concat; `-Werror`-clean native; `LOAD_NO_CACHE` only in Preview, not globally.
- **Maintainability:** All shared constants via `TermuxConstants` (no hardcoded `com.termux`/`com.invapp` paths — PRs rejected per `AGENTS.md`); keep Preview/Bun/bootstrap isolated for upstream merges; small focused classes; Robolectric for Android logic; `./gradlew test lint` clean; Conventional Commits (`Added|Changed|Deprecated|Removed|Fixed|Security`) + semver validation.

## Suggested Next Steps (for maintainers)

> Phases 1–42 are **shipped** (through `v0.211.13`: FEAT-013e `td-resource-*`
> seed-tree parity, opt-in phone launcher, `targetSdk` 35, Screen OCR QS
> tile). Phase 43 (storage rewrite) is implemented; parked items sit under
> `ROADMAP.md` `Now` → Parked. This file is the detail register
> for FEAT ids, not the release schedule.

### Shipped in `0.211.x`

- Phase 24: theme picker + font stepper (FEAT-015); visual extra-keys editor (FEAT-016)
- Phase 25: `targetSdk 34` + edge-to-edge / FGS types / `POST_NOTIFICATIONS` (FEAT-001)
- Phase 41: `targetSdk 35` + Android 15 inset padding on Help / plugin screens (FEAT-001)
- Phase 26: first-launch setup checklist (FEAT-018)
- Phase 27: `commons-io:2.5` pin + Gradle Dependabot grouped minor/patch (FEAT-019);
  channel notification defaults on O+ and widget `onRestored` prefs migration (FEAT-021)
- Patches: PendingIntent `FLAG_IMMUTABLE`, IME insets, Termux:API toast NPE, plugin APK docs

### Phase 29 (shipped in `0.211.6`)

- FEAT-020a/b/c: ECH attr clear, DECOM rect coords, DECSET 45 reverse-wrap.
- Parked then: FEAT-020d unassigned width; cursor thread sync.

### Phase 30 (shipped in `0.211.7`)

- FEAT-022a/b/c: TalkBack pass, system font scale 200%, string audit
  (`translatable="false"` markers; no locale packs until translators).

### Phase 31 (shipped in `0.211.8`)

- FEAT-004b: Preview `NetworkCallback` refreshes LAN hint / invalidates QR on IP change.
- FEAT-010b: AI Doctor opt-in Stop-AI-on-background (skips while agent-worker runs).

### Phase 32 (shipped in `0.211.8`)

- FEAT-006b: `app/bun-versions.json` → Gradle download + `BuildConfig.BUNDLED_BUN_VERSION`.
- FEAT-019b: quarterly AGP / compileSdk / NDK checklist in `AGENTS.md`.

### Phase 33 (shipped in `0.211.9`)

- FEAT-013c: remaining Java-literal helpers → `assets/invapp/`; offline
  `create-vite` cache under `$PREFIX/var/td-cache`.
- FEAT-013d (Phase 38): `td-pg` / Kilo / Cline top-level assets →
  `assets/invapp/bin/` so device and container share one seed tree.
- FEAT-013e (Phase 39): `td-resource-*` Java literals →
  `assets/invapp/bin/`. Device install via `ResourceScriptsInstaller`;
  container `seed.sh` skips them. Shipped in `v0.211.13` with the
  launcher, `targetSdk` 35, and Screen OCR QS tile.

### Phase 34 (shipped in `0.211.9`)

- DOC-03: `docs/dev-tools.md` + Help / MkDocs / README for `td-pg`, Kilo, Cline.

### Phase 35 (shipped in `0.211.10`)

- Grok Build: `grok-setup` (unified agent-host + `/sdcard/.grokdns` patch);
  `cursor-agent-setup` shim; Help/docs `grok.md`; OpenCode Preview path unchanged.

### Phase 36 (shipped in `0.211.11`)

- Unassigned/surrogate → U+FFFD in `TerminalRow.setChar`; ATE #145 assertions
  restored; `WcWidthTest.testUnassignedNotCombining`.

### Phase 37 (shipped in `0.211.11`)

- OpenCode `opencode-setup` uses the official `cli-rs-v*` linux-gnu pair
  (bundled server + `opencode-native` Rust TUI). Also: dpkg healer no longer
  writes blank `*.list` lines.

1. Phase 43 storage rewrite is implemented. Still parked: biometric lock,
   FEAT-025 tunnels, cursor thread sync.

## Appendix — Where to Implement

| Area | Entry files |
|------|-------------|
| Preview | `app/.../activities/LocalhostPreviewActivity.java`, `utils/LocalhostPortScanner.java`, `utils/LanShareHelper.java`, `utils/PreferredPortWatcher.java` |
| AI | `utils/AiSessionHelper.java`, `utils/WorkflowHelper.java` (`AI_PREVIEW_PORT`, `aiHealthUrl`), `TermuxBunInstaller.java` (`opencode-setup`, `td-ai`, `td-screen-ocr`) |
| Workflow | `utils/WorkflowHelper.java`, `utils/WorkflowBarHelper.java`, `utils/ExtraKeysBarHelper.java`, drawer in `TermuxActivity.java` |
| Widgets | `WidgetScriptsInstaller.java`, `WidgetScriptsUi.java`, `~/.shortcuts` templates, `:termux-widget`, `:termux-terminal-widget` |
| Terminal | `terminal-view/`, `terminal-emulator/.../TerminalEmulator.java`, `TermuxTerminalExtraKeys.java` |
| Platform | `app/build.gradle`, `gradle.properties`, `AndroidManifest.xml`, `termux-shared/.../TermuxConstants.java` |
| Docs | `docs/workflow.md`, `docs/ai.md`, `docs/troubleshooting.md`, `docs/install.md`, `ROADMAP.md` |
