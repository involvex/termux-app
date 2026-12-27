# Share draft — InVxTermux next release

Do **not** post publicly from the agent. Edit and publish yourself if you want.

## One-liner

InVxTermux next release stops linux guest extracts from clobbering the host
prefix, hardens the path redirector, and seeds `td-resource-*` from the shared
asset tree (device-only; the container still omits them).

## Short post

InVxTermux (unofficial Termux fork) is preparing the next release after
**v0.211.12**:

- Linux guest extract binds guest `/usr` (and sibling dirs) back into the
  rootfs so usrmerge symlinks cannot overwrite host bash / coreutils / OpenSSL
- Path redirector: avoid undefined `mode_t` reads from variadic args
- `td-resource-*` helpers now live in `assets/invapp/bin/` (same seed tree as
  the other `td-*` tools). Reopen the app to reseed. Container images still
  skip these Android / proot helpers

Read: https://involvex.github.io/termux-app/troubleshooting/
Repo: https://github.com/involvex/termux-app

## Notes

- If a previous `td-resource-linux` run already clobbered the prefix, reopen
  the app so `PrefixClobberHealer` restores bootstrap host files, then
  `pkg install -f coreutils bash openssl`.
- Check [Releases](https://github.com/involvex/termux-app/releases) for the
  next tag before linking an APK.
- Do not post this draft from an agent.
