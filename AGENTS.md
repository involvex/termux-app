# AGENTS.md — InVxTermux (`com.involvex.termux_app` fork)

> Agent operating guide for this repo. Source of truth for versions/commands is
> `gradle.properties`, `app/build.gradle`, `settings.gradle`, `README.md`,
> `ROADMAP.md`. No `CLAUDE.md` / `GEMINI.md` / `.github/copilot-instructions.md`
> exist — this file consolidates `README.md`, `ROADMAP.md`, `SECURITY.md`,
> `app/build.gradle`, and GitHub workflows.

## 1. Project Overview

**InVxTermux** is an unofficial fork of [Termux](https://termux.dev): an Android
terminal app + Linux environment. This repo (`involvex/termux-app`) holds the
**app UI + terminal emulation**. Packages installable *inside* the app live in
[`termux-packages`](https://github.com/termux/termux-packages) — do not add
package logic here. Docs: https://involvex.github.io/termux-app/

### Modules (`settings.gradle`)

| Module | Purpose | Namespace |
|--------|---------|-----------|
| `app` | Core app, bootstrap + Bun install, activities, drawer, Preview | `com.invapp` / appId `com.involvex.termux_app` |
| `termux-shared` | Shared constants/utils for app + plugins. **All shared code goes here** | `com.invapp.shared` |
| `terminal-view` | Terminal `View` widget | — |
| `terminal-emulator` | Emulator core + JNI (`src/main/jni/Android.mk`) | `com.invapp.emulator` |
| `termux-api` | Termux:API plugin integration | — |
| `termux-widget` | Classic `~/.shortcuts` Termux:Widget | `com.involvex.termux_app.widget` |
| `termux-terminal-widget` | Home-screen command-output widget (gardockt fork) | `com.involvex.termux_app.terminalwidget` |

Key shared entry points:

- `termux-shared/.../com/invapp/shared/termux/TermuxConstants.java` — package
  names, `$PREFIX`, forking guide (read its javadoc before renaming anything).
  `TERMUX_PACKAGE_NAME` = `applicationId` (`com.involvex.termux_app`);
  `TERMUX_APP_JAVA_PACKAGE_NAME` = AGP `namespace` (`com.invapp`) for class
  FQCNs (`RunCommandService`, `TermuxActivity`, …).
- `app/src/main/cpp/` — `termux-bootstrap.c` + `bun-bootstrap.c` with
  `.incbin` zips, built via `app/src/main/cpp/Android.mk` (`libinvapp-bun`,
  redirector `libinvapp-redirector.so`).
- `app/build.gradle` — version, variants, bootstrap/Bun download tasks.
- `docs/run-command.md` — RUN_COMMAND intent for this fork + **copy-paste
  agent brief** for other repos that drive the phone via `adb` / plugins.

### This fork — InVxTermux / Terminal Dev (`com.involvex.termux_app`)

Display name **InVxTermux**. Stay in terminal, develop on PC + phone against
same git remote, preview localhost servers on-device, optionally attach AI CLI.
See `ROADMAP.md`.

| Piece | Path / behavior |
|-------|-----------------|
| Package id | `com.involvex.termux_app` |
| Display name | `InVxTermux` |
| Path redirector | `LD_PRELOAD=$PREFIX/lib/libinvapp-redirector.so` maps hardcoded `/data/data/com.termux` → this prefix (apt/SSH/node); also rewrites `#!/usr/bin/env` shebangs (npm/npx) |
| Bun real binary | `$PREFIX/libexec/bun` — official `bun-linux-*-android.zip`, currently **1.4.5** |
| Bun wrapper | `$PREFIX/bin/bun` → drops path redirector, preloads `libinvapp-bun-seccomp.so` (SIGSYS→ENOSYS for `openat2`/`fchmodat2`), sets OPENSSL + `--os=android --cpu=…` on install/add/create |
| bunx | `$PREFIX/bin/bunx` → `bun x --bun` (avoids silent fail when `node` missing) |
| node shim | `$PREFIX/bin/node` → bun if `nodejs` package not installed |
| Default cwd | `~/repos` (exec-capable). `~/storage/shared` is browse/sync only (**noexec**). Android 11+ needs All files access (`termux-setup-storage`) |
| Preview | Drawer **Preview** → Scan + chips (loopback by default); any `http`/`https` URL in the bar/WebView; **Copy LAN** / **QR LAN** / long-press chip → `http://<wifi-ip>:<port>` when bound on `0.0.0.0` |
| Phone launcher | Opt-in **Settings → Phone launcher**. HOME alias opens graphical home (dock / drawer / widgets). App icon still opens the terminal. Docs: `docs/launcher.md` |
| AI helper | `opencode-setup` / `td-ai` → `opencode-server` → bundled OpenCode server on `:4000` (binds **`127.0.0.1`** by default; LAN via `OPENCODE_HOST=0.0.0.0` or AI Doctor). Skips `service start` by default (opt-in `OPENCODE_USE_SERVICE=1`); **foreground `opencode-cli serve`**. `$PREFIX/bin/opencode` dispatches CLI verbs to `opencode-cli`; otherwise the Rust TUI (`opencode-native`) attaches with `--server http://127.0.0.1:4000` when healthy, else `--standalone`. Preview uses `127.0.0.1`. Removes legacy `opencode-v2*` shims. Setup downloads official `opencode-native-<ver>-{aarch64,x86_64}-unknown-linux-gnu.tar.gz` from `anomalyco/opencode` `cli-rs-v*` (live lookup, fallback `0.1.0-preview.8`), verifies `SHA256SUMS`, keeps server + TUI together under `$PREFIX/libexec/opencode`, then `glibc` + ld-linux wrappers with **`LD_PRELOAD=` empty**, `OPENCODE_TS_BIN=$PREFIX/bin/opencode-cli`, and DNS shim via **`ld-linux --preload $PREFIX/lib/libinvapp-opencode-shim.so`**. Do **not** run `opencode-native update`. Drawer **AI** probes missing/installed/ready (`GET /api/info` + Basic auth); **Stop AI** / `opencode-server stop`. On-demand into `$PREFIX`, not baked into APK |
| Kilo CLI | `td-kilo-setup` → official `kilo-linux-{arm64,x64}*.tar.gz` from `Kilo-Org/kilocode` releases (**v7.x** `@kilocode/cli`; never v1.x stubs). Wrapper `$PREFIX/bin/kilo` uses same empty `LD_PRELOAD=` + `ld-linux --preload` DNS shim as OpenCode. Fallback pin `v7.8.32`; stamped v0/v1 forces reinstall. Setup also rewrites `$PREFIX/bin/kilo`/`kilocode` and replaces any raw glibc ELF at `~/.kilo/bin/kilo` (upstream PATH prepend) with a redirect — otherwise bash hits that ELF and fails with `cannot execute: required file not found`. Helpers live in `assets/invapp/bin/` (Phase 38) |
| Grok Build | `grok-setup` → official unified `agent-host-*-linux-*` (static musl; **never** rely on `curl\|bash` alone). Byte-patches `/etc/resolv.conf` → `/sdcard/.grokdns` (needs `termux-setup-storage`). Launchers `$PREFIX/bin/{grok,agent,agent-host,gork}` re-patch before exec. Auth: `grok login` or `XAI_API_KEY`. Pin `GROK_VERSION=…`; after `grok update` run `grok-setup --wrap-only`. `cursor-agent-setup` is a deprecated shim. Stack refresh: `td-upgrade` (pkg + opencode + grok rewrap + Bun stamp; no `bun upgrade`) |
| Dev server | `td-dev [script]` → `bun run` with Preview/LAN hints |
| Scaffold | `td-scaffold [name] [template]` → Vite under `~/repos` (host `0.0.0.0`); `pwa` / `pwa-react` add `vite-plugin-pwa` |
| Clone | `td-clone <url> [name] [--bun-i]` → git clone into `~/repos`; drawer **Clone…** |
| Sync | `td-sync` → fetch + ff-only pull every clean git repo under `~/repos` (drawer **td-sync** / widget `git-pull-repos`); Repos picker shows branch/dirty badges |
| NetHunter | Optional device-only: `td-proot-nethunter setup` / `td-nethunter-setup` downloads official **kali.download** NetHunter rootfs into `$PREFIX/var/td-udocker/rootfs/kali` + direct `proot` (not `udocker import` / not `pd install kali*` — Hub/`pd` often `execve(bash)` ENOENT on this fork). PC fallback: `docker save` → `td-udocker-setup --from-docker-save`. `td-proot-nethunter` → TigerVNC **`127.0.0.1:5901`** (AVNC/KeX). Ubuntu GUI: `td-proot-linux --gui` → **`:5902`**. Docs: `docs/nethunter.md` |
| File share → Edit | Seeds `~/bin/termux-file-editor` (nvim→vim→nano→less) for FileReceiver |
| Widget scripts | `~/.shortcuts` templates (defaults: `clipboard-speak`, `clipboard-to-file`, `git-pull-repos`, `screen-ocr`, `tasks/td-ai`; optional catalog: camera/wifi/battery/torch/share/settings/vibrate/volume/location/telephony/`stop-ai`/`td-upgrade`/`stop-agent-worker`/`tasks/agent-worker`); Settings / right drawer; matching Widget APK + API/`pkg install termux-api`. `screen-ocr` → `td-screen-ocr`. Android 7+ **Screen OCR** Quick Settings tile uses the same delay (`SCREEN_OCR_DELAY` / `SCREENSHOT_DELAY_MS`). **2-finger swipe down** (or Ctrl+Alt+T) opens Tools end drawer. Widget tap always shows **Running: name** toast |
| Workflow | Drawer quick bar (customizable + reorderable via **⋯**): defaults td-sync / bun i / bun run dev / Repos / Clone… / New… / AI; overflow has Run… / Stop AI / Customize / Reorder / Customize keys (also **Settings → Customize keybinds**; writes text-label `extra-keys` + `extra-keys-style=none`). Extra-keys: page 1 ESC/HOME/CTRL as text; swipe L/R for workflow page; end drawer = Tools. Long-press / Ctrl+Alt+M → actions bottom sheet. AI tap when ready opens Preview and may offer **Copy LAN** if `:4000` is wildcard-bound |
| Completions | App installs `$PREFIX/etc/profile.d/invapp-completions.sh` + `bash_completion.d` for bun/pkg/npm/gh/git. Prefer `pkg install bash-completion` for richer git. **New session** after update. Never edit `~/.bashrc` |
| Setup / banner | `ivx-configure` / **`ivx-setup`** (components: bun/opencode/kilo/agent/**hermes**/linux) / **`ivx-fix`** (dpkg/dns/opencode/kilo/hermes/paths) / `ivx-doctor` (incl. PATH/`~/.bashrc` dead entries) / **`ivx-backup`** / **`ivx-restore`** / `ivx-cleanup` / `ivx-disk-analyze` / `ivx-fix-dpkg-scripts` (+ `invapp-` alias) + login banner. Pure bash; never edits `~/.bashrc`. Art = pre-rendered pyfiglet **pixelfont** for "InvolveX" in `$PREFIX/lib/invapp/banner.sh`; hooks = `$PREFIX/etc/profile.d/invapp-banner.sh` + `invapp-network.sh`; config in `${XDG_CONFIG_HOME:-~/.config}/invapp/`; completions `$PREFIX/etc/bash_completion.d/ivx-<tool>.bash` + `invapp-ivx.bash`. Banner guarded by `BASH_VERSION` + interactive `$-` + `[ -t 1 ]` + `TERM!=dumb` + empty `SSH_ORIGINAL_COMMAND`. Reseeded every app start by `IvxConfigureInstaller`. Docs: `docs/configure.md` |
| Container | `app/src/main/assets/invapp/` = container twin of the seeded env (bun, `td-*`, configs, `~/.shortcuts`, opencode/cursor installers, `td-pg` / Kilo / Cline). Built by the `involvex/termux-docker` fork: `INVAPP_SRC=../termux-app/app/src/main/assets/invapp ./generate.sh --invapp` → `ghcr.io/involvex/termux-docker:<arch>`. Dropped vs APK: path redirector, bun seccomp shim, OpenCode DNS shim, fork-safe `proot` wrapper (`seed.sh` skips it). Kept: `--os=android` (prefix is bionic!) + Termux glibc wrappers. Details: `docker/README.md` |

**Do NOT "fix" these with more wrappers:**

- `Unknown signal 31 (SIGSYS)` — usually Android seccomp trapping Bun's
  `openat2`/`fchmodat2` during install (fixed via `libinvapp-bun-seccomp.so`),
  or a glibc/Linux Bun / `LD_PRELOAD`+path-redirector combo. Use bundled
  Android Bun; never `curl … bun.sh/install | bash`. If a Windows lockfile
  pinned `linux-*` natives, delete `node_modules` + lockfile and reinstall
  on the phone (`bun i` injects `--os=android`).
- `/usr/bin/env: bad interpreter` on `npm`/`npx` — redirector rewrites those
  shebangs; open a **new** session after update. Install Node with
  `pkg install nodejs` if `npm` is missing.
- Green-bar `ls` folders — hacker theme v1 ANSI blue→green clash. Fixed in v2;
  new session or replace `~/.termux/colors.properties`.
- `Permission denied` on `tsc`/bins — project under `/storage/emulated/0`
  (noexec). Keep runnable projects in `~/repos`.
- OpenSSL/node looking at `com.termux` — shell env + redirector cover it;
  don't hardcode new paths.
- Hermes Agent `Bundled interpreter missing` / `Refusing to replace foreign
  launcher` — official Termux deb nests tools under a stock-package path
  inside `$PREFIX/lib/hermes-agent/`. Plain `pkg install hermes-agent` then
  `hermes` triggers the path redirector's in-script rewrite, breaks the
  nested interpreter path, and replaces the postinst symlink with a regular
  file.   Use **`ivx-setup hermes-agent`** (or `ivx-hermes-setup`); reopen the
  app first so the redirector skip + helper are seeded. aarch64 canary only
  (~186 MB). The redirector must skip **both** `lib/hermes-agent/` and
  `$PREFIX/bin/hermes{,-agent,-acp}` (symlink path) — otherwise rename
  replaces the postinst symlink and expands nested stock paths on every
  exec.   Heal rewrites CLI shebangs to `$PREFIX/bin/sh` (not
  `/system/bin/sh`, which drops the redirector) and forces `PYTHON=$root/…`
  nested paths; the our→stock path sed must skip `#!` lines or run before
  the shebang write (otherwise it turns `$PREFIX/bin/sh` back into the stock
  interpreter). Launcher `LD_LIBRARY_PATH` keeps nested node/ffmpeg/runtime-libs
  first and appends `$PREFIX/lib` (host `ps`/`libproc2`, ICU fallback). The
  redirector must not rewrite `com.termux` inside `/lib/hermes-agent/` path
  components of env vars — otherwise `hermes dashboard` loses nested
  `libicui18n.so.79` at pnpm preinstall. Setup also `pkg install libicu` when
  missing. Do not install a competing wrapper at `$PREFIX/bin/hermes`.
  Heal after upgrades: `ivx-fix hermes`. The `99ivx-hermes` apt Post-Invoke
  hook is removed by `ivx-hermes-setup --uninstall` and by Java session
  cleanup when `$PREFIX/lib/hermes-agent` is gone and dpkg no longer lists
  `hermes-agent`. **Never** `rm -rf $PREFIX/lib/hermes-agent` with an older
  `libinvapp-redirector.so` loaded: `redirect_path()` previously rewrote
  relative `openat(dirfd, "usr")` calls to the real `$PREFIX`, causing `rm -rf`
  to recurse into and wipe host `$PREFIX/bin`; use `LD_PRELOAD= /system/bin/rm -rf`
  until running a build with the absolute-path-only redirector (`OLD_USER_PREFIX_LEN`
  fixed to `22`).
- `opencode-setup` / glibc `Permission denied` / `version LIBC not found` /
  postinstall / SIGSYS on setup — official `opencode-native` is a linux-glibc
  pair (server `opencode` + Rust TUI). Setup **downloads the official
  `cli-rs-v*` linux-gnu tarball** (live lookup, fallback `0.1.0-preview.8`;
  never `bun install -g opencode-ai`, never `opencode-native update`, never
  unpack into `~/.opencode/native`). Phones need the **aarch64** asset; the
  x86_64 tarball is for x86_64 only. It installs `glibc` and runs under
  `ld-linux` with **`LD_PRELOAD=`** (empty). Do not `unset LD_PRELOAD` (the
  path redirector reinjects when the key is absent). Do **not** put the DNS
  shim in `LD_PRELOAD` either — termux-exec will append
  `libinvapp-redirector.so` and you get `version \`LIBC' not found`; use
  `ld-linux --preload …/libinvapp-opencode-shim.so` instead. Never
  `PATH=$PREFIX/glibc/bin:$PATH` (breaks the shell). Never use stock `grun`
  alone on this package id without path fixups. `OPENCODE_TS_BIN` must stay
  `$PREFIX/bin/opencode-cli` so the TUI does not exec the raw sibling ELF.
- Grok Build `couldn't reach a Grok update source` / DNS `Try again` — static
  musl hardcodes `/etc/resolv.conf` (Termux has no usable one; `LD_PRELOAD`
  cannot help). Use `grok-setup` (never rely on
  `curl … grok.com/product/build/install.sh | bash` alone). Needs
  `termux-setup-storage` + `/sdcard/.grokdns` + 16-byte patch to
  `/sdcard/.grokdns`. After `grok update`, re-run `grok-setup --wrap-only`
  (or `td-upgrade`). `cursor-agent-setup` is only a shim → `grok-setup`.
- `opencode` prints “postinstall script was not run” — leftover bun JS stub.
  Re-run `opencode-setup` (removes the stub) or `rm -f $PREFIX/bin/opencode`
  then setup again.
- OpenCode “Cannot connect to API” / `Failed to fetch models.dev` /
  `models.opencode.ai` — if `curl` works but OpenCode fails, glibc DNS is
  broken: stock glibc hardcodes `/data/data/com.termux/.../glibc/etc/*`.
  Ensure `$PREFIX/lib/libinvapp-opencode-shim.so` exists (APK ships arm64),
  wrapper uses `--preload`, seed resolv/CA under `$PREFIX/glibc/etc`, export
  `SSL_CERT_FILE` / `NODE_EXTRA_CA_CERTS`. Ready check is
  `GET http://127.0.0.1:4000/api/info` (not `:5000/api`).
- Leftover `opencode-v2` / `opencode-v2-server` → missing `~/.opencode/bin/opencode`
  — remove those shims (`opencode-setup` / `opencode-server` do it) and use
  `$PREFIX/bin/opencode` + `opencode-server` / `td-ai` only.
- `getifaddrs returned an error` — non-fatal when binding `0.0.0.0`;
  never use `--mdns`. Default bind is already `127.0.0.1`; LAN is
  `OPENCODE_HOST=0.0.0.0 td-ai`. Firewall/VPN may block LAN clients;
  Preview defaults to loopback and can open any http(s) URL.
- `serve: error while loading shared libraries: serve` /
  `service.ensure` exit 127 — OpenCode `service start` looks for a
  native `serve` helper that does not exist under glibc/ld-linux on this
  fork. `opencode-server` / `td-ai` skip `service start` by default and
  run foreground `opencode-cli serve` (opt in: `OPENCODE_USE_SERVICE=1`).
- `CANNOT LINK EXECUTABLE "tar": library "libandroid-glob.so"` /
  `libacl.so` / `td-resource-linux: extract failed (no bin/sh)` — host
  `tar` under `proot --link2symlink` inherits the wrapper’s narrow
  `LD_LIBRARY_PATH=…/proot-libs`. Stage `libandroid-glob.so*` and
  `libacl.so*` into proot-libs (reopen app or
  `ln -sf $PREFIX/lib/lib{android-glob,acl}.so* $PREFIX/libexec/proot-libs/`),
  then re-run; setup also falls back to plain tar with `$PREFIX/lib`
  (hardlink Permission denied on Android is expected / non-fatal if
  `bin/sh` exists).
- Bare `opencode` TUI → `service.ensure` / `serve: … shared libraries` —
  re-run `opencode-setup` so `opencode` / `opencode-native` attach to `td-ai`
  on `:4000` (`--server`) or use `--standalone`. Do not rely on
  `opencode service start` or `opencode-native update`.
- Banner missing / duplicated / in the wrong place — the hook is
  `$PREFIX/etc/profile.d/invapp-banner.sh`, the renderer
  `$PREFIX/lib/invapp/banner.sh`, and the art is **pre-rendered** (no figlet,
  no python at login). It only prints for interactive bash on a tty with
  `TERM != dumb` and no `SSH_ORIGINAL_COMMAND`, so `bash -lc`, `RUN_COMMAND`
  widgets, scp and `ssh host cmd` are silent by design — do not "fix" that by
  dropping the `[ -t 1 ]` / `$-` guards. `ivx-configure banner preview` (uses
  `IVX_FORCE=1`) shows the banner even when disabled; `INVAPP_NO_BANNER=1`
  opts out per session. Never source it from `~/.bashrc`.
- `ivx-configure` / `ivx-doctor` missing after an update — they are reseeded by
  `IvxConfigureInstaller` on every app start (and by `TermuxInstaller` after a
  fresh bootstrap), so reopen the app or run `td-upgrade`. `PREFIX is not set`
  means it was run outside a Termux shell — the script derives `$PREFIX` from
  its own path only when the variable is absent.
- Banner shows mojibake / wraps — the built-in block art is UTF-8 and falls
  back on narrow terminals (`pixelfont` → `mini` → `plain`). Pin it with
  `ivx-configure banner style mini|plain`, or `banner color none` /
  `NO_COLOR=1` for no escapes at all (plain ASCII styles avoid the block glyphs
  entirely on exotic fonts).
- `ivx-configure banner text` wants `figlet` — custom art is the only path that
  needs it (`pkg install figlet`, or `--font-file`). Never ship or load a `.flf`
  font from the GPL font pack into the APK; only rendered output is embedded.
- Broken `~/.config/invapp/config` — the renderer ignores source errors, so
  login still prints. `ivx-configure doctor` names the syntax error and
  `ivx-configure reset` removes the config + custom art. Do not add parsing or
  a fallback config copy: user edits must win.
- Go `lookup … on [::1]:53` / `connection refused` — often **not** a bad
  `$PREFIX/etc/resolv.conf`. Termux `golang` hardcodes the stock package
  resolv path; Go opens it via raw syscall so LD_PRELOAD cannot rewrite it.
  `GODEBUG=netdns=cgo` is a no-op for **netgo-only** binaries (still
  `[::1]:53`). `proot` cannot exec Android ELF `go` (linkerconfig). Fix:
  `pkg install python` then `ivx-configure network go wrap` (also from
  `network dns fix`): byte-patch the stock-package resolv path inside
  `lib/go/bin/go` to same-length `…/files/r.conf`, copy resolv there, thin
  `$PREFIX/bin/go` launcher. Patch runs under `LD_PRELOAD=` (empty) and
  decodes the stock package id from base64 inside Python — the path
  redirector rewrites that package-id token even in scripts/argv
  (47→60). Never embed the stock id as plain ASCII in assets. Re-wrap
  after `pkg upgrade golang`. Keep `GOTOOLCHAIN=local`. Opt out of
  GODEBUG nudge: `IVX_GO_NETDNS=off`. **Not** fixed by free HTTP
  proxies or swapping `GOPROXY` alone.
- Go `module lookup disabled by GOPROXY=off` — DNS is fine; Go itself has
  fetch disabled (`go env GOPROXY` / often `go env -w`). Fix:
  `ivx-configure network goproxy preset google` (also `go env -w`), or
  `go env -u GOPROXY`.
- `screen-ocr` / screenshot OCR failing — needs Termux:API APK +
  `pkg install termux-api tesseract`, and usually `termux-setup-storage` for
  `--latest`. Eng lang pack ships with `tesseract`; other langs need
  `<lang>.traineddata` under `$PREFIX/share/tessdata` (toast hints this).
  Capture uses MediaProjection consent (not key injection, not Termux:X11).
  Optional OEM help: `adb shell appops set com.involvex.termux_app.api PROJECT_MEDIA allow`
  (and/or the main app id). If capture is denied, use `td-screen-ocr --latest`
  after a system screenshot. X11 does not capture the Android screen.
- `termux-api-start` / `KeepAliveService` “Not found” — stock short component
  `…api/.KeepAliveService` is wrong when applicationId ≠ Java package. Use
  seeded `$PREFIX/bin/termux-api-start` (FQCN) or reopen the app so helpers
  refresh; redirector also rewrites KeepAlive short forms.
- `gh` / wget `api.github.com/search/repositories?per_page=100` → **422** —
  GitHub Search requires a `q=` query. Not caused by InVxTermux seeding.
  Check `gh extension list`; fix or remove the extension/script that calls
  search without `q`.
- `openjdk-17` stuck / `java` dlopen / **Bad system call** — use Termux
  `openjdk-17` only (`td-jdk-setup` pulls `libandroid-shmem` + recommends).
  Not bundled in the APK (~96 MiB deb/arch). `jdk-doctor` + `docs/openjdk.md`.
- `tmp.ci/preinst: No such file or directory` on `pkg install` — deb
  maintainer script shebang is `#!/data/data/com.termux/.../sh`. Reopen app,
  `ivx-fix-dpkg-scripts` (alias `invapp-fix-dpkg-scripts`),
  `pkg install -f openjdk-17` (apt/dpkg/pkg need redirector wrappers from
  `TermuxShellEnvironment`).
- `dpkg: error: corrupt info database format file …/info/format` — older
  helpers prepended `#!$PREFIX/bin/sh` to **every** file under `info/`
  including `format` (dpkg expects exactly `1\n`). Reopen the app (session
  healer restores it) or run `ivx-fix-dpkg-scripts`, or manually:
  `printf '1\n' > "$PREFIX/var/lib/dpkg/info/format"`.
- `dpkg: too-long line or missing newline in …/info/<pkg>.triggers` — same
  older helpers (or a missing final newline) corrupt line-oriented metadata.
  `ivx-fix-dpkg-scripts` strips shebangs, appends newlines, and removes
  irreparable `*.triggers`. If unpack still fails: 
  `rm -f "$PREFIX/var/lib/dpkg/info/<pkg>.triggers" && pkg install -f <pkg>`.
- `dpkg: … contains empty filename` on `info/<pkg>.list` — blank line in the
  file list (a failed `tr`-based trailing-newline probe once appended an
  extra `\n` while OpenSSL libs were mid-upgrade). Reopen the app or run
  `ivx-fix-dpkg-scripts` (strips empty `*.list` lines). Do not delete the
  `.list` unless you will `pkg install -f <pkg>` immediately after.
- `dpkg: error executing hook …` with `error: unable to open file "/data/data/com.termux/files/usr/bin/sh"` (exit `256`/`32512`) — `libtermux-exec` 2.x reads `TERMUX__PREFIX` (and `TERMUX_APP__LEGACY_DATA_DIR`). When unset it defaults to stock `com.termux`, enables `system_linker_exec_mode`, and calls raw `syscall(execve, "/system/bin/linker64", ["sh", "/data/data/com.termux/files/usr/bin/sh", ...])`, which bypasses `LD_PRELOAD` and fails every `dpkg` `pre-invoke`/`post-invoke` hook. Keep `TERMUX__PREFIX` and `TERMUX_APP__LEGACY_DATA_DIR` exported in `TermuxShellEnvironment`, bin wrappers, `login`, `profile.d/invapp.sh`, and `redirector.c`'s `rewrite_envp_for_exec`.
- `unable to open file /data/data/com.termux/files/usr/bin/ischroot` —
  apt probes `Dir::Bin::ischroot` (`/usr/bin/ischroot`); termux-exec
  rewrites that to the stock prefix. `00invapp-prefix` now sets
  `Dir::Bin::ischroot` to `$PREFIX/bin/ischroot`, the redirector maps
  `/usr/…`, and `profile.d/invapp.sh` re-injects `LD_PRELOAD` after login.
- `CANNOT LINK … libcrypto.so.3` / `libssl.so.3` after OpenSSL 4 — Termux
  `openssl` 4.1.1 ships `.so.4`; older `coreutils`/`curl` need the
  `openssl3` compat package. On this fork `openssl3` can set up and still
  lose `.so.3`: bootstrap dpkg lists used to be rewritten to InVx paths
  while new debs write stock `com.termux` paths, so `Replaces` never
  takes over and OpenSSL 4 unpack deletes the SONAMEs. Keep
  `status`/`*.list`/`*.conffiles`/`*.md5sums` on stock paths (redirector
  maps filesystem ops). Reopen the app so the Java healer restores the
  libs, or wipe app data, then `apt full-upgrade`. Use `/system/bin/*`
  while Termux coreutils cannot link.
- `exec(…/bin/login): No such file or directory` after `pd` / `pkg` —
  app-exec of `$PREFIX/bin/login` uses the kernel shebang, which ignores
  `LD_PRELOAD`. `pkg` replacing `termux-tools` restores the stock
  `#!/data/data/com.termux/…/sh` line. New sessions rewrite leftover
  `com.termux` paths in `login` and remap a missing/stock interpreter to
  `$PREFIX/bin/sh`. Failsafe (`/system/bin/sh`) still works. Do not treat
  a seeded `$PREFIX/bin/proot` wrapper as installed proot unless
  `$PREFIX/libexec/proot-bin` exists.
- `pd run …` / `proot-distro` → `execve("/usr/bin/bash"): No such file or
  directory`, guest `libc.so` missing, or `unknown option '-e'` — stock
  `proot` under the path redirector breaks guest execve. The fork-safe
  `$PREFIX/bin/proot` wrapper (ELF at `$PREFIX/libexec/proot-bin`) must run
  with `LD_PRELOAD=` + **`LD_LIBRARY_PATH=$PREFIX/libexec/proot-libs`**
  (libtalloc + libandroid-shmem + libandroid-support symlinks only) +
  `PROOT_LOADER`, and shebang **`#!/system/bin/sh`** (not Termux bash).
  Full `$PREFIX/lib` on the proot process leaks into the guest (`libc.so`
  missing); empty path breaks host `proot-bin` (DT_RUNPATH still points at
  stock `com.termux`, redirector is cleared). Termux proot has no `-e/--env`.
  Host shell may still export `$PREFIX/lib` for bash. After `pkg reinstall
  proot`, reopen or start a new session (rewrappers relocate the ELF) or
  run a helper that calls `td_udocker_ensure_proot`. Incomplete
  rootfs: `pd reset <distro> && pd install <distro>`. Prefer
  `td-resource-linux` for Ubuntu/Debian and `td-nethunter*` for Kali.
- `td-resource-linux --run bash` → `cannot execute binary file`,
  `bad interpreter`, or `libandroid-support.so` not found — older runners
  used `#!/bin/bash`, or `/bin/bash --login bash` (ELF-as-script), or
  `env LD_LIBRARY_PATH= proot` with a bash-shebang wrapper. Reopen the app;
  `--run` rewrites `run.sh` (maps bare `bash`/`sh` → `/bin/bash --login`,
  calls `proot-bin` under cleared lib path).
- `CANNOT LINK` `libc.musl-*` / `libc.so.6` on host `rm`, `id`/`find` missing,
  `bad interpreter` on bash, then `exec(…/login)` ENOENT after
  `td-resource-linux` / `ivx-setup linux` — LXC rootfs tarballs ship absolute
  usrmerge symlinks (`/lib` → `/usr/lib`). Host `tar` follows them; with
  `LD_PRELOAD` set the redirector maps `/usr` onto `$PREFIX`, so guest
  bash/coreutils/openssl overwrite the host prefix. Extract now binds those
  guest dirs back into the rootfs and fallback tar uses `LD_PRELOAD=`.
  Reopen the app so `PrefixClobberHealer` restores bootstrap host files,
  then `pkg install -f coreutils bash openssl`. Do not extract a rootfs
  into `$PREFIX`.
- `litert-lm` → `cannot locate symbol "_ZN7android18egl_get_connectionEv"` /
  `egl_*` — every Android `litert-lm-api` wheel (0.14 → 0.18) hard-links
  `libEGL/libGLESv2/libGLESv3`, and the system `libGLESv3.so` needs a
  vendor-only libEGL symbol an app process cannot resolve, so the engine
  cannot even be `dlopen()`ed for `--help`. The APK ships no-op stubs in
  `$PREFIX/lib/litert-lm-gl/` (`assets/litert-lm-gl/<abi>/`, copied by
  `TermuxBunInstaller`); the generated `$PREFIX/bin/litert-lm` wrapper
  preloads them. Do **not** "fix" this by pinning another wheel version (all
  of them link the same GLs) or by installing a GPU driver: the CPU backend
  never calls GL, and `--backend=gpu` stays unsupported.
- `litert-lm import` → `AttributeError: module 'os' has no attribute 'link'` —
  Termux's Android `python3` is built without `os.link`, but `import` hardlinks
  the model into place. `td-resource-litert-lm` installs
  `invapp_android_compat.py` + `invapp-android.pth` into the venv's
  site-packages, giving a real `linkat()` with a copy fallback (`FileExistsError`
  kept). Re-run the installer after a `--reinstall`. Related: the venv must be
  created with `--without-pip --system-site-packages` — ensurepip's bundled
  wheels are stripped from the Termux package, and a failing ensurepip aborts
  venv creation *before* `--system-site-packages` is written, so the flag would
  silently stay false. pip itself comes from `pkg install python-pip`.
- Kali NetHunter / desktop — preferred path is **not** proot-distro. On demand:
  `td-nethunter-setup` downloads the official **kali.download** NetHunter
  rootfs (`nano`/`minimal`/`full`) into `$PREFIX/var/td-udocker/rootfs/kali`
  and runs it with **direct `proot`** (same images as KeX). Do **not** use
  `udocker import` for those tarballs on this fork — it re-extracts layers and
  fails (`while extracting image layer` / bash no execute bit). Hub
  `kalilinux/kali-rolling` pulls often fail on Android even with
  `--platform=linux/arm64` — prefer kali.download, or PC
  `docker save` → `td-udocker-setup --from-docker-save` (udocker path).
  `td-nethunter` starts VNC on **`127.0.0.1:5901`**; connect with
  **AVNC / RealVNC / KeX**. Shell: `td-udocker` (alias `td-guest`). Debug:
  `td-nethunter-debug`. Direct proot clears `LD_PRELOAD` only inside the
  guest call (`PROOT_LOADER` + `PROOT_TMP_DIR`); keep **`LD_PRELOAD`** set for
  host `udocker`. `TD_PROOT_KEEP_ALIVE=1` / `proot_killonexit = False` so Xvnc
  survives the launcher. Wrong verb or nested `kali-arm64/` not flattened →
  missing `/bin/sh` — use `--from-tar` (rootfs) or `--from-docker-save`.
  Stock `pd` / `proot-distro` works when the fork-safe `proot` wrapper is
  seeded (see execve note above); orphan trees under
  `$PREFIX/var/lib/proot-distro/` are still safe to delete. Termux:X11 is out
  of scope until a matching signed X11 APK exists. Docs: `docs/nethunter.md`.

## 2. Useful Commands

### Git / GitHub CLI

```bash
git status
git log --oneline -10
git checkout -b feature/description
git commit -m "Fixed(terminal): Fix cursor positioning bug"
git push origin feature/description
gh pr create --title "Description" --body "Details"
git --no-pager diff
```

### Gradle build / test / lint (Windows: use `gradlew.bat`)

```bash
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew :app:assembleDebug            # after Bun/bootstrap changes
./gradlew test                          # unit tests (JUnit + Robolectric)
./gradlew lint
./gradlew clean
./gradlew versionName                   # prints e.g. 0.200.0
./gradlew --refresh-dependencies
./gradlew assembleDebug -DTERMUX_PACKAGE_VARIANT=apt-android-7
```

Env vars honored by `app/build.gradle`:

| Var | Default | Effect |
|-----|---------|--------|
| `TERMUX_PACKAGE_VARIANT` | `apt-android-7` | `apt-android-7` (Android 7+) or `apt-android-5` (Android 5/6, deprecated) |
| `TERMUX_APP_VERSION_NAME` | `0.200.0` | Override `versionName` (must stay semver) |
| `TERMUX_APK_VERSION_TAG` | — | APK filename tag |
| `TERMUX_SPLIT_APKS_FOR_DEBUG_BUILDS` | `1` | Per-ABI APKs for debug |
| `TERMUX_SPLIT_APKS_FOR_RELEASE_BUILDS` | `0` | F-Droid needs single APK (#1904) |
| `JITPACK_NDK_VERSION` | `29.0.14206865` | Optional NDK override (legacy env name) |

Bootstrap/Bun tasks (run automatically via `preBuild`/`JavaCompile`/native
build deps; run manually to prefetch):

```bash
./gradlew :app:downloadBootstraps
./gradlew :app:downloadBunBootstraps
```

APK naming: `termux-app_<variant-or-tag>_<abi>.apk`
(`universal`, `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`).

### Debugging / device

```bash
adb devices
adb logcat
adb install -r termux-app_apt-android-7-debug_arm64-v8a.apk
# Inside Termux app:
logcat                 # realtime (Ctrl+C to stop)
logcat -d > logcat.txt # dump
```

In-app: Settings → `<APP_NAME>` → Debugging → Log Level (`Off`/`Normal`/
`Debug`/`Verbose`). Set for **both** Termux and the plugin (plugins send
intents; Termux executes). Revert to `Normal` after — `Verbose` may leak
private data + slows execution. `More` → `Report Issue` → `YES` auto-attaches
`stat` + logcat dump.

### Phone day-to-day (new session starts in `~/repos`)

```bash
cd ~/repos
git clone <url> myapp && cd myapp
bun install
bun run dev          # or bun run android / build
# Drawer → Preview → Scan → tap port (e.g. 3000)
ivx-configure        # banner, completions, packages, network DNS/proxy, doctor
ivx-configure network dns fix   # Go ::1:53 → public nameservers
ivx-doctor           # read-only health report (--strict, --network)
ivx-cleanup          # interactive remove: pkg / cargo / bun -g / npm -g / pip / uv
ivx-disk-analyze     # df/du: prefix, home, guests, large files
ivx-fix-dpkg-scripts # heal dpkg info/format + maintainer shebangs
td-ai                # OpenCode server on 127.0.0.1:4000 → Preview; TUI: opencode; LAN: OPENCODE_HOST=0.0.0.0
# Linux guests (optional, device-only):
# td-proot-linux                # Ubuntu shell (td-resource-linux)
# td-proot-linux --gui          # TigerVNC + XFCE/openbox → AVNC on :5902
# td-proot-nethunter setup      # kali.download rootfs (nano) + VNC; not pd/Hub
# td-proot-nethunter            # start VNC on 127.0.0.1:5901; --stop to kill
# td-udocker / td-guest         # interactive Kali root shell
# If host bash dies with libandroid-support/libreadline: export LD_LIBRARY_PATH=$PREFIX/lib
# Cursor cloud My Machines (optional):
# grok-setup && grok login && grok
# td-upgrade           # pkg + opencode + agent rewrap + Bun stamp
```

PC: same remote, normal git + bun. Pull on phone to continue. No Termux
package sync needed.

### Container (Docker/Podman)

```bash
# in a checkout of involvex/termux-docker (sibling of this repo)
INVAPP_SRC=../termux-app/app/src/main/assets/invapp ./generate.sh --invapp
TERMUX_ARCH=x86_64 ./generate.sh --invapp            # pick the ABI
TERMUX_DOCKER__INVAPP_WITH_AI=1 ./generate.sh --invapp   # bake in opencode + cursor agent

docker run -it ghcr.io/involvex/termux-docker:aarch64
docker run -it --rm -p 5173:5173 -p 4000:4000 ghcr.io/involvex/termux-docker:x86_64
docker run --rm ghcr.io/involvex/termux-docker:x86_64 td-info
# OR the root compose file (same working tree via docker/ bind mounts):
docker compose up -d && docker compose exec invtermux bash
```

`app/src/main/assets/invapp/` here owns the tooling; the fork owns rootfs generation. Keep
the two in sync when a `td-*` helper changes — see `docker/README.md`.

## 3. Technologies

Pin versions from `gradle.properties` + module `build.gradle` — do not bump
without testing bootstrap + all ABIs.

| Layer | Version / tool |
|-------|----------------|
| `minSdkVersion` | `21` (Android 5; 5–6 deprecated, no package updates) |
| `targetSdkVersion` | `35` |
| `compileSdkVersion` | `36` |
| AGP | `9.4.0` (`com.android.tools.build:gradle`, root `build.gradle`) |
| NDK | `29.0.14206865`, `ndk-build` (`Android.mk` per module) |
| JDK (build) | `17` (Android Studio Flamingo+) |
| Java compat | `1.8` + `coreLibraryDesugaring` (`desugar_jdk_libs:2.1.5`) |
| App version | `versionCode 226`, `versionName 0.211.14` (semver-enforced at build) |
| Bootstrap | `2026.12.27-r1+apt.android-7` (aarch64/arm/i686/x86_64, SHA-256 verified); android-5: `2022.04.28-r6` |
| Bun | Pin + SHA-256 in [`app/bun-versions.json`](app/bun-versions.json) (currently **1.4.5**); Gradle `downloadBunBootstraps` + `BuildConfig.BUNDLED_BUN_VERSION`; `.incbin` into `libinvapp-bun`, extracted by `TermuxBunInstaller` |
| Editor | 4-space, LF, UTF-8, final newline (`.editorconfig`); 2-space for `*.yaml` |

### Quarterly platform refresh (FEAT-019b)

Do **not** silently bump AGP / `compileSdk` / NDK / bootstrap via Dependabot alone.
About once a quarter (or when a security pin forces it), run this checklist and
land it as its own PR:

1. **Inventory** — note current AGP (`build.gradle`), `compileSdkVersion` /
   `ndkVersion` (`gradle.properties`), bootstrap version + SHA-256s
   (`app/build.gradle` `downloadBootstraps`), Bun pin
   (`app/bun-versions.json`).
2. **Propose bumps** — one theme per PR (AGP+SDK together is OK; Bun alone is
   OK). Update Dependabot ignores only when a major stays intentionally frozen
   (`commons-io` ≤2.5 while `minSdk` 21).
3. **Bootstrap rebuild** — after any NDK / ABI / bootstrap zip change, run
   `./gradlew :app:downloadBootstraps :app:downloadBunBootstraps` then
   `./gradlew :app:assembleDebug` for **all four ABIs** (or a universal +
   per-ABI smoke). Confirm `.incbin` zips still match checksums.
4. **Device smoke** — cold start, `bun --version` matches stamp, `td-ai` /
   Preview still healthy on one physical device.
5. **Docs** — sync this Technologies table, `README.md` Bun line, and
   `seed.sh` defaults when Bun pins move (container cannot read
   `bun-versions.json` at image-build time).

Never merge a platform bump that only updates the Gradle string without an
all-ABI assemble.

### Dependencies (current)

**`app`:** `annotation:1.11.0`, `core:1.13.1`, `drawerlayout:1.2.0`,
`preference:1.2.1`, `recyclerview:1.4.0`, `viewpager:1.1.0`,
`swiperefreshlayout:1.2.0`, `material:1.12.0` (1.14+ needs minSdk 23),
`guava:33.8.0-android` (+ `listenablefuture:9999.0-empty…`), ZXing
`core:3.6.0`, Markwon `4.6.2` (`core`, `ext-strikethrough`, `linkify`,
`recycler`). `androidx.core` stays **1.13.1** (1.17+ needs compileSdk 37).

**`termux-shared`:** `appcompat:1.6.1` (1.8+ needs minSdk 23), above
core/material/guava/markwon, plus `hiddenapibypass:6.1` (6.2 needs
compileSdk 37; Android 10+ hidden API), `window:1.1.0`, `commons-io:2.5` (**do not exceed 2.5** —
`java.nio.file.Path` missing on Android < 8; Dependabot `#2`/`#11`
dismissed `tolerable_risk`, revisit at minSdk 26),
`termux-am-library:v2.0.0`, `terminal-view`.

**Build classpath (root `build.gradle`, never shipped in APK):** buildscript
`constraints` + `subprojects` `resolutionStrategy.force` pin `jose4j:0.9.7`,
`jdom2:2.0.6.1`, `httpclient:4.5.14`, `commons-lang3:3.22.0`,
`bcprov-jdk18on:1.87`, `bcpkix-jdk18on:1.87` (covers AGP's per-module
`androidLintTool` copies + Robolectric's `bcprov` on the test classpath) and
`kotlin-gradle-plugin:2.5.0` (build-classpath pin; lint classpath resolves
`2.2.10` transitively; earlier Dependabot `#19` on 2.4.x was dismissed
`tolerable_risk` before that stable fix shipped). Guava force keeps
`-android` modules on `33.8.0-android`
and lint/test on `33.8.0-jre`.

**`terminal-emulator`:** `annotation:1.11.0` only + JNI, `abiFilters` all four.

**Tests:** `junit:4.13.2`, `robolectric:4.10` (`app`; 4.18+ drops SDK below 24),
`androidx.test.ext:junit:1.1.5` (`termux-shared`); `terminal-emulator` sets
`unitTests.returnDefaultValues=true`.

Native flags: `-std=c11 -Wall -Wextra -Werror -Os -fno-stack-protector
-Wl,--gc-sections`; `jniLibs.useLegacyPackaging true`; release uses
`proguard-android-optimize.txt` + `proguard-rules.pro` (`minifyEnabled true`,
`shrinkResources false` for reproducible builds); `lint { disable
'ProtectedPermissions' }`.

### CI/CD (`.github/workflows/`)

- `debug_build.yml` — per-commit debug APKs (Artifacts; login required).
- `run_tests.yml` — unit tests on PRs.
- `attach_debug_apks_to_release.yml` — attaches main app + plugin APKs
  (`termux-api_*`, `termux-widget_*`, `termux-terminal-widget_*`) to GitHub
  Releases (plugins once on the `apt-android-7` matrix leg).
- `docs.yml` — MkDocs → GitHub Pages (`https://involvex.github.io/termux-app/`).
- `gradle-wrapper-validation.yml`, `dependency-submission.yml`.
- Dependabot (`dependabot.yml`) for dependency bumps.
- **No JitPack publish** for this fork (libraries are not published).

### Project layout

```text
termux-app/
├── app/  # applicationId com.involvex.termux_app, Bootstrap/Bun, UI
│   └── src/main/{java/com/invapp,cpp/{Android.mk,*.c,*.S,bootstrap-*.zip,bun-*.zip}}
├── termux-shared/      # com.invapp.shared — constants/utils, no hardcodes elsewhere
├── terminal-view/      # View widget
├── terminal-emulator/  # core + src/main/jni/Android.mk
├── termux-api/         # API plugin
├── termux-widget/      # Classic ~/.shortcuts Termux:Widget
├── termux-terminal-widget/ # Command-output home widget (not classic Termux:Widget)
├── compose.yaml       # root-level dev-container definition (docker compose)
├── docker/            # container seed tree docs + bind-mount dirs; image built by involvex/termux-docker
├── .github/workflows/  # CI above + ISSUE_TEMPLATE/
├── fastlane/ docs/en/ site/  # store metadata, docs, sponsors page
└── build.gradle settings.gradle gradle.properties README.md ROADMAP.md AGENTS.md
```

## 4. Best Practices and Guidelines

### Commits — Conventional Commits + Keep a Changelog (enforced)

```text
<Type>[optional scope]: <Description in present tense, capital first letter>

[optional body]

[optional footer(s)]
```

- Allowed `<Type>` exactly (matches changelog headings): `Added`, `Changed`,
  `Deprecated`, `Removed`, `Fixed`, `Security`. Examples: `Added: Add foo`,
  `Added|Fixed: Add foo and fix bar`, `Fixed(terminal): Fix cursor bug`,
  `Changed!: Breaking API change` (`!` = breaking, highlighted in changelog).
- Space after `:` required. `create-conventional-changelog` generates the
  changelog — wrong types break it.
- One logical change per commit; PRs squash-merge with a clean message.

### Versioning — SemVer 2.0.0 (build-validated)

- Format `major.minor.patch(-prerelease)(+buildmetadata)`, always with patch:
  `0.200.0`, `0.201.0-beta.1`, never `v0.1`. Tag as `v0.200.0`.
- `app/build.gradle:validateVersionName()` fails the build on bad versions.
  - Keep `termux-shared`/`terminal-emulator` versions (`0.211.14`) in
    sync when cutting releases.

### Code style / quality

- `.editorconfig`: LF, UTF-8, 4 spaces (2 for YAML), final newline. Use
  Android Studio formatter; no wildcard imports; Android naming conventions.
- Java 8 compat — no `java.nio.file`/new APIs without desugaring; test on
  `minSdk 21` path.
- `@Nullable`/`@NonNull` (AndroidX) on all public APIs; fail fast with
  `IllegalArgumentException` on bad input.
- No hardcoded paths/package names/APK names outside `termux-shared`.
  Reference `TermuxConstants` (`$PREFIX`, `$HOME`, package, intents). PRs with
  hardcoded `com.termux`/`com.invapp` values **will not be accepted**.
- `termux-shared` additions: put app+plugin-shared code under
  `com.invapp.shared.termux`, general utils outside; honor/update
  `termux-shared/LICENSE.md` + third-party licenses.
- Handle errors gracefully: never swallow; log with correct level, surface
  user-actionable messages, keep `Verbose`-only PII out of `Normal` logs.
- Performance: avoid allocations in terminal draw/input hot paths, reuse
  buffers, prefer `StringBuilder`, offload I/O from UI thread; native code
  must stay `-Werror`-clean.
- Maintainability: small focused classes, no God activities; keep Preview /
  Bun / bootstrap logic isolated so upstream merges stay easy.

### Security (see `README.md` + `SECURITY.md` + https://termux.dev/security)

- GitHub APKs are signed with public test key `app/testkey_untrusted.jks`
  (`alias` / `xrj45yWGLbsO7W0v`, SHA256 `B6:DA:…:E1`). **Anyone can forge
  updates over them** — only install from trusted sources; never use the test
  key to impersonate upstream.
- `sharedUserId com.invapp` + same signature required across app + all plugins
  (API/Boot/Float/Styling/Tasker/Widget). Mixing sources → install failures
  (`INSTALL_FAILED_SHARED_USER_INCOMPATIBLE`). Switching source = uninstall
  all Termux APKs first (offer backup via https://wiki.termux.com/wiki/Backing_up_Termux).
- Review-sensitive: hardcoded paths, native/JNI changes, intent extras +
  `RUN_COMMAND` handling, storage `$PREFIX` traversal, WebView Preview
  (http/https any host; cleartext permitted for LAN/dev — no public tunnels by default).
- Dependencies via Dependabot; check advisories before bumping major versions.
- Report vulnerabilities privately per https://termux.dev/security, not as
  public issues.

### Plugins / build variants

- All plugins share signature; test plugin interop when touching
  `termux-shared`, intents, or permissions.
- **Termux:API** (`com.involvex.termux_app.api`) — `:termux-api` module; users also
  need `pkg install termux-api` for shell CLIs.
- **Termux:Widget** (`com.involvex.termux_app.widget`) — `:termux-widget`
  (classic `~/.shortcuts` one-tap scripts; same `sharedUserId` + test key).
  Stock `com.termux.widget` will not install. Main app seeds templates via
  `WidgetScriptsInstaller` (Settings / right drawer).
- **Termux:Styling** (`com.involvex.termux_app.styling`) — built from
  [`involvex/termux-styling`](https://github.com/involvex/termux-styling)
  (local `I:\dev\termux-styling`); same `sharedUserId` + test key as the
  main app. Stock `com.termux.styling` (F-Droid) will not install alongside
  this fork — dialog points at InVx Releases / the styling fork, not F-Droid.
- **InVx Terminal Widget** (`com.involvex.termux_app.terminalwidget`) —
  `:termux-terminal-widget` (gardockt fork): command-output home widget via
  `RUN_COMMAND` (not classic Termux:Widget).
- **RUN_COMMAND for agents / other projects:** never use stock `com.termux`
  names. Package `com.involvex.termux_app`, service class
  `com.invapp.app.RunCommandService`, extras prefix
  `com.involvex.termux_app.RUN_COMMAND_*`, files under
  `/data/data/com.involvex.termux_app/files`, cwd prefer `~/repos`, require
  `allow-external-apps=true`. Full schema + **copy-paste AGENTS block**:
  `docs/run-command.md` / https://involvex.github.io/termux-app/run-command/
  Agent skills (any project): `ivx-termux-setup` + `ivx-termux-api` under
  `skills/` (also install to `~/.agents/skills/`).
- Variants: `apt-android-7` (primary) vs `apt-android-5` (deprecated). Never
  mix bootstrap zips across variants — app crashes at startup
  (`TermuxBootstrap.PackageVariant`).

### Testing

- New functionality requires unit tests under `src/test/java/`.
- Run `./gradlew test` + `./gradlew lint` before pushing; fix all warnings
  from changed files. CI (`run_tests.yml`) gates PRs.
- Prefer Robolectric for Android-dependent logic; keep emulator/parser tests
  hermetic and fast.

### Contribution workflow

1. Branch from `master`: `feature/…` / `fix/…`.
2. Implement + tests; `./gradlew test lint`; format.
3. Conventional commit; push; `gh pr create`.
4. Fill template, link issues, attach `logcat.txt` for runtime bugs.
5. Address review; keep PR focused (app vs `termux-packages` repo!).

## 5. Development Workflow

### Setup

1. Android Studio Flamingo+, JDK 17, SDK API 24+ (compile 36), NDK
   `29.0.14206865`.
2. `git clone <this-fork> && cd termux-app`.
3. Open in Studio, let Gradle sync (downloads bootstrap + Bun zips with
   checksum verification).
4. Verify: `./gradlew :app:assembleDebug` + `./gradlew test`.

### Release (maintainers)

Preferred (Windows):

```powershell
.\scripts\release.ps1 -Bump patch -Yes            # bump, commit, tag, push, gh release
.\scripts\release.ps1 -Version 0.207.0 -Yes       # explicit version
.\scripts\release.ps1 -Bump patch -DryRun         # preview only
.\scripts\release.ps1 -Bump patch -Yes -WaitForApks 45   # poll CI APK attach
```

Manual:

1. Bump `versionName` (semver) + `versionCode`; sync library publish versions.
2. Tag `vX.Y.Z`; CI builds APKs; `attach_debug_apks_to_release.yml` attaches
   universal + per-ABI app APKs **and** Termux:API / Widget / Terminal Widget
   plugin APKs.
3. Update changelog (Keep a Changelog) + `README.md` latest-version line.
4. Play Store is a separate repo (`termux-play-store`) — report its issues
   there, not here.

## 6. Troubleshooting

| Symptom | Fix |
|---------|-----|
| Wrong-version build fail | `versionName` must be full semver in every `build.gradle` |
| Stale deps | `./gradlew clean` + `./gradlew --refresh-dependencies` |
| NDK fail | Match `ndkVersion` in `gradle.properties`; check `Android.mk` paths |
| Bootstrap missing/checksum | Let `downloadBootstraps` fetch from `termux-packages` releases; don't hand-place `$PREFIX` |
| Bun signal 31 / not found | Use bundled `$PREFIX/libexec/bun`; `downloadBunBootstraps`; never `bun.sh/install` on device |
| `Permission denied` bins | Move project to `~/repos` (shared storage is noexec) |
| Phantom kill `[signal 9]` (Android 12+) | OS phantom/excessive-CPU killer — see issue #2366; next cold start offers **Restore** snackbar for last cwds (no history) |
| Plugin install fail | Same-source APKs only (sharedUserId+signature); uninstall all, reinstall set |

## 7. Code Review Checklist

- [ ] Conventional commit type/scope correct, present tense, `!` if breaking
- [ ] Tests added/updated; `./gradlew test lint` clean
- [ ] No hardcoded paths/package names (uses `termux-shared`/`TermuxConstants`)
- [ ] Nullability annotations; errors handled, no PII in Normal logs
- [ ] No security holes (intents, traversal, WebView scope, test-key misuse)
- [ ] Perf: no hot-path allocations, I/O off UI thread, native `-Werror` clean
- [ ] Backward compat kept or breaking change explicit + docs updated
- [ ] Correct repo (app vs packages vs play-store); right issue template
- [ ] Semver version/tag consistent if release-related

## 8. Useful Links

- Upstream: https://github.com/termux/termux-app · Wiki: https://wiki.termux.com/wiki/
- This fork: https://github.com/involvex/termux-app · Docs: https://involvex.github.io/termux-app/
- Packages: https://github.com/termux/termux-packages · File layout: https://github.com/termux/termux-packages/wiki/Termux-file-system-layout
- `RUN_COMMAND` (this fork): https://involvex.github.io/termux-app/run-command/ · `docs/run-command.md` (agent copy-paste block) · Upstream wiki (stock `com.termux` names only): https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent · Libraries: https://github.com/termux/termux-app/wiki/Termux-Libraries
- Community: https://reddit.com/r/termux · Matrix: `#termux_termux:gitter.im`, `#termux_dev:gitter.im` · https://twitter.com/termuxdevs · support@termux.dev
- Security (this fork): [SECURITY.md](SECURITY.md) · Upstream: https://termux.dev/security
- Terminal refs: https://invisible-island.net/xterm/ctlseqs/ctlseqs.html · https://vt100.net/
- License: `LICENSE.md` (GPLv3 + exceptions) · `termux-shared/LICENSE.md`

## Current work

Phase 43 storage rewrite shipped on master for **v0.211.14**: All files
access stays the supported path, legacy `READ`/`WRITE` permissions are
capped, and `~/storage` plus backups wait on that grant. See
[ROADMAP.md](ROADMAP.md) `Now` for parked items (biometric lock, cursor
thread sync, FEAT-025 tunnels, FEAT-019b).
