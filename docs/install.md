# Install

Install **only** from this fork’s
[GitHub Releases](https://github.com/involvex/termux-app/releases)
(first release: **v0.200.0**).

In the app, drawer **Help** opens these docs offline (no network). Preview
error pages also link to Troubleshooting.

## Which APK?

For Android **7+**, pick an `apt-android-7` build:

| File fragment | Use when |
|---|---|
| `arm64-v8a` | Most modern phones |
| `armeabi-v7a` | Older 32-bit ARM |
| `x86_64` / `x86` | Emulators |
| `universal` | One APK for all ABIs (larger) |

Ignore `apt-android-5` unless you are on Android 5/6 (no package updates).

## Signing note

CI attaches **debug** APKs signed with a **public test key**. Anyone can forge
updates with that key — only install from
[`involvex/termux-app`](https://github.com/involvex/termux-app) if you trust that
source.

Before switching from another Termux / InVxTermux build:

1. Back up if needed ([Termux wiki: Backing up](https://wiki.termux.com/wiki/Backing_up_Termux))
2. Uninstall **all** related apps that share the same `sharedUserId` / signature set
3. Install the new APK

## Phone launcher (optional)

InVxTermux can be your Android Home app. It is **off by default**. Enable
**Settings → InVxTermux → Phone launcher**, then pick InVxTermux as the Home
app. Details: [Phone launcher](launcher.md).

## Not on F-Droid / Play

This fork is **not** published on F-Droid or Google Play. Official Termux from
other stores is a different package id and will not share data with InVxTermux.

## Plugins (API / Widget)

InVxTermux uses `sharedUserId` / package family `com.involvex.termux_app*`.
Plugins must be built for **this** package id and signed with the **same** key
as the main app.

Each GitHub Release attaches **separate** plugin APKs (same workflow as the
main app: `attach_debug_apks_to_release.yml`). Root `./gradlew assembleDebug`
builds them too, but they are **not** inside the main APK — install each
plugin you need.

| Plugin | Package id | Release asset (example `v0.211.2`) |
|---|---|---|
| Termux:API | `com.involvex.termux_app.api` | `termux-api_vX.Y.Z-github-debug.apk` (use **0.53.1+** for Android 11+ `termux-toast` crash fix) |
| Termux:Widget | `com.involvex.termux_app.widget` | `termux-widget_vX.Y.Z-github-debug.apk` |
| InVx Terminal Widget | `com.involvex.termux_app.terminalwidget` | `termux-terminal-widget_vX.Y.Z-github-debug.apk` |

Local outputs after `assembleDebug`:

- `termux-api/build/outputs/apk/debug/termux-api-debug.apk`
- `termux-widget/build/outputs/apk/debug/*.apk`
- `termux-terminal-widget/build/outputs/apk/debug/*.apk`

Clipboard / TTS from the shell needs both:

1. Termux:API APK installed (same signature)
2. `pkg install termux-api` (CLI scripts under `$PREFIX/bin`)

### Widget one-tap scripts

On first launch the app seeds templates under `~/.shortcuts` (and
`~/.shortcuts/tasks/`):

| Script | Role |
|---|---|
| `clipboard-speak` | `termux-clipboard-get` → `termux-tts-speak` |
| `clipboard-to-file` | Append clipboard to `~/repos/clipboard.txt` |
| `git-pull-repos` | `td-sync` (fetch + ff-only; skips dirty) across `~/repos` |
| `screen-ocr` | Capture/OCR screenshot → clipboard (`td-screen-ocr`, needs `tesseract`) |
| `camera-photo` | `termux-camera-photo` → `~/repos/camera-last.jpg` (optional catalog) |
| `wifi-info` | `termux-wifi-connectioninfo` → clipboard + toast (optional) |
| `battery-status` | `termux-battery-status` → clipboard + toast (optional) |
| `torch-toggle` | `termux-torch` on/off (optional) |
| `share-clipboard` | Clipboard → `termux-share` (optional) |
| `open-settings` | `am start` Android Settings (optional) |
| `vibrate` | `termux-vibrate` short pulse (optional) |
| `volume-info` | `termux-volume` → clipboard (optional) |
| `location` | `termux-location` → clipboard + toast (optional) |
| `telephony-info` | `termux-telephony-deviceinfo` → clipboard (optional) |
| `stop-ai` | Stop OpenCode on `:4000` (optional) |
| `td-upgrade` | `pkg` + OpenCode refresh + Grok update/rewrap + Bun stamp (optional) |
| `stop-agent-worker` | Stop Cursor `agent worker` + wake-unlock (optional) |
| `tasks/td-ai` | Background: start OpenCode via `td-ai` (skips if already healthy) |
| `tasks/agent-worker` | Runs `grok-setup` (Grok Build; Cursor My Machines retired) |

Defaults seed on first launch; optional scripts install via the Widget scripts
picker.

`screen-ocr` / `td-screen-ocr` prefers `termux-screenshot` (Termux:API
MediaProjection consent dialog, then PNG under `~/repos/screen-ocr/`), then
falls back to the newest image under `~/storage/.../Screenshots` (run
`termux-setup-storage` first). Install OCR with `pkg install tesseract`
(includes **eng** traineddata). Other languages: copy
`<lang>.traineddata` into `$PREFIX/share/tessdata` (see
https://github.com/tesseract-ocr/tessdata); override with `OCR_LANG=deu`.
Toasts hint when tesseract or the lang pack is missing. Termux:X11 is **not**
required (and does not help) for this flow.

On Android 7+, add the **Screen OCR** Quick Settings tile (edit tiles →
InVxTermux). Grant MediaProjection consent once with `termux-screenshot`, then
tap the tile, close the shade, and switch apps within the 10s
`SCREEN_OCR_DELAY` window (same delay as the `screen-ocr` widget).

Upstream-ready CLI twin for packages:
[`contrib/termux-api-package/scripts/termux-screenshot.in`](https://github.com/involvex/termux-app/blob/master/contrib/termux-api-package/scripts/termux-screenshot.in).

Manage them from **Settings → InVxTermux → Widget scripts** (install / reset +
API/Widget/`termux-api` status) or the right-drawer **Widget scripts** button
(install + **Run once** in the current session).

Tapping a home-screen shortcut always shows a short **Running: name** toast.
Script start/end feedback uses `termux-toast` when Termux:API APK +
`pkg install termux-api` are present.

Install the **Termux:Widget** APK from `:termux-widget` (same signature /
`sharedUserId` as the main app). Stock F-Droid `com.termux.widget` will not
install. After install, add the home-screen widget and tap a script; open
Termux:Widget once and refresh if new files do not appear.

Build locally: `./gradlew :termux-widget:assembleDebug`

### InVx Terminal Widget (command output)

Separate APK from `:termux-terminal-widget` (based on gardockt’s Termux Terminal
Widget). Install beside InVxTermux, grant **RUN_COMMAND**, open the app once to
start the foreground service, then add the widget and set a shell command.
This does **not** replace classic Termux:Widget / `~/.shortcuts`.

Intent package names and paths differ from stock Termux — see
[RUN_COMMAND API](run-command.md) (includes a copy-paste block for AI agents).

**Minimum Android version:** this module declares `minSdk 24`, while the main
app and the other plugins target `minSdk 21` (Android 5/6). On Android 5–6 the
classic Termux:Widget or the drawer's workflow bar is the supported path;
the command-output widget will not install there. This difference is
intentional (the gardockt-derived remote views need API 24) and is documented
here rather than silently aligned.

Build locally: `./gradlew :termux-terminal-widget:assembleDebug`

## Android 15 (`targetSdk` 35)

The app and plugins target **API 35**. On Android 15+, Help, Settings, Preview,
the phone launcher, Report, and the plugin main screens draw edge-to-edge and
pad for the status bar, navigation bar, and IME. The terminal keeps the Phase 25
`ADJUST_RESIZE` keyboard path via a target-35 edge-to-edge opt-out on
`TermuxActivity` (Android 16 ignores that opt-out only when an app targets
API 36).

Shared storage uses All files access (`MANAGE_EXTERNAL_STORAGE`) on Android 11+.
Legacy `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` are capped at API 32
and 29. Android 10 still needs the legacy grant (and
`requestLegacyExternalStorage`) because All files access does not exist there.
After an update, run `termux-setup-storage` and grant All files access so
`~/storage/*` symlinks are recreated. `~/storage/shared` stays browse/sync only
(**noexec**); keep runnable projects in `~/repos`.

## Build from source

JDK 17, Android SDK (compile 36, target 35), NDK `29.0.14206865`:

```bash
./gradlew assembleDebug
```

See [README](https://github.com/involvex/termux-app#building) and `AGENTS.md` in
the repo.
