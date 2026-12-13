# Share draft — InVxTermux Phase 35 (Grok Build)

Do **not** post publicly from the agent. Edit and publish yourself if you want.

## One-liner

InVxTermux now seeds `grok-setup` so xAI Grok Build runs on-device (static musl
+ Termux DNS patch) without relying on `curl | bash` alone.

## Short post

InVxTermux (unofficial Termux fork) shipped on-device Grok Build setup:

- `grok-setup` — official unified `agent-host` download + `/sdcard/.grokdns` DNS patch
- Launchers: `grok` / `agent` / `agent-host` (after `termux-setup-storage`)
- Auth: `grok login` or `XAI_API_KEY`
- OpenCode / Preview AI path unchanged (`td-ai` on `:4000`)

Read: https://involvex.github.io/termux-app/grok/
Repo: https://github.com/involvex/termux-app

## Notes

- `cursor-agent-setup` is a deprecated shim → `grok-setup`.
- After stock `grok update`, re-run `grok-setup --wrap-only` (or `td-upgrade`).
- Check [Releases](https://github.com/involvex/termux-app/releases) for **v0.211.10**
  before linking an APK.
