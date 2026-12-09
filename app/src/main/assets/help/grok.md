# Grok Build CLI

Run [xAI Grok Build](https://docs.grok.com/build/agents-window/help/getting-started/install)
(`grok` / `agent-host`) on-device. Drawer **AI** / Preview stay OpenCode
(`td-ai`). This is a separate CLI path (local TUI + agent-host).

Cursor Agent / My Machines (`td-agent-worker start`) is **retired** — use
`grok-setup` instead. The old `cursor-agent-setup` name is a deprecated shim.

## Why not `curl | bash` alone?

The official Linux aarch64/x86_64 artifact is a **static musl** binary (no
glibc / `ld-linux` needed). Stock install works far enough to run
`--version`, then **DNS fails**:

```text
Error: couldn't reach a Grok update source:
  … dns error: failed to lookup address information: Try again
```

Musl hardcodes the 16-byte path `/etc/resolv.conf`, which Termux cannot
provide (`/etc` → `/system/etc`). Static binaries ignore `LD_PRELOAD`, so the
OpenCode glibc DNS shim cannot help.

`grok-setup` downloads the official unified feed, then byte-patches that
string to `/sdcard/.grokdns` (also 16 bytes) and seeds public nameservers.

## Setup

```bash
termux-setup-storage      # once — needed for /sdcard/.grokdns
grok-setup                # unified agent-host download + DNS patch + launchers
grok --version
grok login                # or: export XAI_API_KEY=…
grok                      # TUI
```

Optional pin: `GROK_VERSION=2.0.15 grok-setup`  
Channel: `GROK_CHANNEL=alpha grok-setup` (default `stable` → `cli/unified`)

After stock `grok update` (restores the unpatched resolv string):

```bash
grok-setup --wrap-only
# or:
td-upgrade
```

## Stack upgrade helper

```bash
td-upgrade
# pkg update/upgrade → opencode-setup → grok update + --wrap-only → Bun stamp
```

Bun stays **APK-bundled** — do not run `bun upgrade` on-device.

Optional widgets (Settings / drawer catalog): `td-upgrade`,
`tasks/agent-worker` (now runs `grok-setup`), `stop-agent-worker` (clears
leftover Cursor workers only).

## Rules of thumb

- Prefer `grok-setup` — never rely on
  `curl -fsSL https://grok.com/product/build/install.sh | bash` alone
- DNS file: `/sdcard/.grokdns` after `termux-setup-storage`
- Launchers: `$PREFIX/bin/{grok,agent,agent-host,gork}` re-patch before exec
- Layout: `~/.grok/downloads/agent-host-<ver>-linux-<arch>` behind
  `~/.grok/bin/agent-host`
- Outbound hosts: `x.ai`, `storage.googleapis.com` (update feed), plus Grok API

## Troubleshooting

### `couldn't reach a Grok update source` / DNS `Try again`

```bash
termux-setup-storage
printf 'nameserver 8.8.8.8\nnameserver 1.1.1.1\n' > /sdcard/.grokdns
grok-setup --wrap-only
# confirm patch:
strings "$(readlink -f "$HOME/.grok/bin/agent-host")" | grep -E 'resolv|grokdns'
# expect: /sdcard/.grokdns  (not /etc/resolv.conf)
```

Needs `python` for the byte-patcher (`pkg install python` if missing).

### Launcher missing after update

`grok update` rewrites `~/.grok/bin` only. Re-run `grok-setup --wrap-only` so
`$PREFIX/bin/grok` stays first on `PATH` and the DNS patch is reapplied.

### `cursor-agent-setup`

Still works as a shim → `grok-setup`. Prefer the new name.
