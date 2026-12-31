# Share draft — InVxTermux next release

Do **not** post publicly from the agent. Edit and publish yourself if you want.

## One-liner

InVxTermux v0.211.13 adds an opt-in phone launcher, targets Android 15
(`targetSdk` 35), ships a Screen OCR Quick Settings tile, and reseeds
`td-resource-*` from the shared asset tree.

## Short post

InVxTermux (unofficial Termux fork) **v0.211.13**:

- Opt-in **Phone launcher**: Settings → Phone launcher enables a HOME alias
  with wallpaper, dock, swipe-up app drawer, and widgets. The app icon still
  opens the terminal
- **targetSdk 35**: Help, Settings, Preview, launcher, Report, and plugin
  screens pad Android 15 system-bar and IME insets. The terminal keeps the
  Phase 25 keyboard path via a `TermuxActivity` edge-to-edge opt-out
- **Screen OCR** Quick Settings tile (Android 7+): same
  `SCREEN_OCR_DELAY` / `SCREENSHOT_DELAY_MS` path as the `screen-ocr` widget.
  Grant MediaProjection consent once with `termux-screenshot`, then tap the
  tile
- `td-resource-*` helpers now live in `assets/invapp/bin/`. Reopen the app
  to reseed. Container images still skip these Android / proot helpers
- Linux guest extract binds guest `/usr` (and sibling dirs) back into the
  rootfs so usrmerge symlinks cannot overwrite host bash / coreutils / OpenSSL

Read: https://involvex.github.io/termux-app/
Docs: [launcher](https://involvex.github.io/termux-app/launcher/) ·
[install](https://involvex.github.io/termux-app/install/) ·
[troubleshooting](https://involvex.github.io/termux-app/troubleshooting/)
Repo: https://github.com/involvex/termux-app
Release: https://github.com/involvex/termux-app/releases/tag/v0.211.13

## Notes

- Phone launcher stays off until you opt in and pick InVxTermux as the Home
  app. Turn the switch off, then pick another Home app to leave.
- QS tile capture needs one-time MediaProjection consent. Closing the shade
  does not cancel the 10s wait.
- If a previous `td-resource-linux` run already clobbered the prefix, reopen
  the app so `PrefixClobberHealer` restores bootstrap host files, then
  `pkg install -f coreutils bash openssl`.
- Release APKs use the public Termux-style test key. Install only from this
  repository’s GitHub Releases.
- Do not post this draft from an agent.
