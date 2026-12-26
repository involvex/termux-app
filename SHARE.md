# Share draft — InVxTermux v0.211.11

Do **not** post publicly from the agent. Edit and publish yourself if you want.

## One-liner

InVxTermux v0.211.11 seeds the official OpenCode Rust TUI (`opencode-native`)
with the bundled server, maps unassigned terminal code points to U+FFFD, and
stops the dpkg healer from writing blank `*.list` lines.

## Short post

InVxTermux (unofficial Termux fork) is preparing **v0.211.11**:

- `opencode-setup` — official `cli-rs-v*` linux-gnu pair (server + Rust TUI);
  `$PREFIX/bin/opencode` dispatches CLI verbs to `opencode-cli`
- Terminal: unassigned / surrogate code points occupy one column as U+FFFD
- dpkg healer: no more empty filenames in `info/<pkg>.list` after a mid-upgrade
- Re-run `opencode-setup` or `td-upgrade` after updating; do **not** run
  `opencode-native update`

Read: https://involvex.github.io/termux-app/ai/
Repo: https://github.com/involvex/termux-app

## Notes

- Preview / drawer **AI** stay on `127.0.0.1:4000` (`td-ai`).
- After upgrade, existing OpenCode installs need `opencode-setup` (or AI Doctor
  Repair) so the wrapped Rust TUI pair is on disk.
- Check [Releases](https://github.com/involvex/termux-app/releases) for **v0.211.11**
  before linking an APK.
