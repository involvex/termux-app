# AI helper (OpenCode native TUI)

InVxTermux attaches the official [opencode-native](https://github.com/anomalyco/opencode/releases/tag/cli-rs-v0.1.0-preview.8)
Rust TUI and its bundled OpenCode server. Preview still opens the web UI on
**`:4000`**. Bind **`127.0.0.1` by default** (LAN opt-in: `OPENCODE_HOST=0.0.0.0`),
stable password, verify with
`curl -u opencode:<pw> http://127.0.0.1:4000/api/info` (must return
JSON `{data:...}`, not HTML). No mDNS; plain HTTP when you opt into LAN.

Do **not** keep `opencode-v2` / `opencode-v2-server` shims (they point at
`~/.opencode/bin` and break under this package id). Commands from
`opencode-setup`:

- `$PREFIX/bin/opencode` — dispatcher: CLI/server verbs go to `opencode-cli`, otherwise the Rust TUI
- `$PREFIX/bin/opencode-native` — Rust TUI (attaches to `:4000` or `--standalone`)
- `$PREFIX/bin/opencode-cli` — bundled server/CLI (`serve`, `auth`, `--version`)

Keep `$PREFIX/libexec/opencode/opencode` and `opencode-native` together.
Do **not** run `opencode-native update` — that would drop unwrapped linux ELFs.
Re-run `opencode-setup` (or `td-upgrade`) instead.

## Setup + start

```bash
opencode-setup          # once — official native linux-gnu tarball + glibc wrappers
td-ai                   # alias → opencode-server (127.0.0.1:4000)
# or: OPENCODE_HOST=0.0.0.0 td-ai   # LAN opt-in
# or: opencode-server [port]
# Preview → http://127.0.0.1:4000/
opencode                # Rust TUI; attaches to :4000 when td-ai is healthy
opencode-server stop    # or: td-ai-stop / drawer → Stop AI
```

Drawer → **AI** probes missing / installed / ready (`GET /api/info` with
Basic auth, falling back to V1 `GET /global/health`); starts only when
needed; opens Preview **after** health succeeds.
Long-press **AI** → Stop / **AI Doctor…**; drawer **Stop AI** or Settings →
**AI Doctor** also stop the service on `:4000`. AI Doctor shows binary/shim/CA
status, Repair (`opencode-setup`), host bind, and optional version pin.

Optional pin: `OPENCODE_VERSION=0.1.0-preview.8 opencode-setup` (or AI Doctor → pin)
(empty = live lookup of the newest GitHub `cli-rs-v*` release,
fallback `0.1.0-preview.8`). The pin is the **native client** version, not
OpenCode 2.x. A leftover `2.0.6` pin is rejected.
Flags: `opencode-setup --version 0.1.0-preview.8`,
`opencode-setup --binary /path/to/unpacked-or-tarball|single-opencode-binary`.
A single binary is seeded into the matching `cli-rs-v` release pair,
so the missing half is still installed (checksum-verified).
Phones use `aarch64-unknown-linux-gnu`; x86_64 emulators use
`x86_64-unknown-linux-gnu`.

## Endpoints (`:4000` loopback; Preview also accepts a pasted URL)

| URL | Purpose |
|-----|---------|
| `http://127.0.0.1:4000/` | Web UI (Preview) |
| `http://127.0.0.1:4000/api/info` | `{ data: ... version }` (Basic `opencode:<password>`) |
| `http://127.0.0.1:4000/global/health` | V1 `{ healthy: true, version }` fallback |
| `http://127.0.0.1:4000/doc` | OpenAPI 3.1 |

Preview accepts a bare port (`4000`), `host:port`, or a full loopback URL
(`http://127.0.0.1:4000/path`). Non-loopback hosts pasted there load the same
port locally and surface **Copy LAN** / **QR LAN** for the other device.

## Rules of thumb

- Setup downloads the official
  `opencode-native-<ver>-{aarch64,x86_64}-unknown-linux-gnu.tar.gz` from
  `anomalyco/opencode` `cli-rs-v*` releases, verifies `SHA256SUMS`, and
  installs both ELFs under `$PREFIX/libexec/opencode` — **not**
  `bun install -g opencode-ai`, **not** `~/.opencode/native`, and **not**
  piping an upstream install script (those lack the glibc/`ld-linux --preload`
  wrappers)
- Wrappers clear `LD_PRELOAD=` (empty) so termux-exec does **not** reinject
  Bionic `libinvapp-redirector.so` (that causes `version \`LIBC' not found`
  under glibc). The DNS shim is loaded with `ld-linux --preload` instead.
  `OPENCODE_TS_BIN` points at `$PREFIX/bin/opencode-cli` so the Rust TUI
  starts the wrapped server ELF
- **Never** `export PATH=$PREFIX/glibc/bin:$PATH` — those ELFs break the shell
  (`Permission denied` on `grep`/`ls`/`gcc`).
- Wrappers set `SSL_CERT_FILE` / `NODE_EXTRA_CA_CERTS` to Termux’s CA bundle
- Bind **`127.0.0.1`** by default. Opt in to LAN with
  `OPENCODE_HOST=0.0.0.0 td-ai` or Settings → **AI Doctor** → uncheck
  loopback, then drawer **Preview → Copy LAN / QR LAN** (first use confirms
  same-Wi‑Fi only). In-app Preview stays on `127.0.0.1:4000`. Never `--mdns`.
  Firewall/VPN may block LAN; `getifaddrs` log noise is non-fatal for bind.
- OpenCode is **not** baked into the APK; it installs into `$PREFIX` on demand
- Prefer **one** server: `td-ai` / `opencode-server` runs foreground
  `opencode-cli serve`. Do not also start a second copy from the TUI.

If you see a leftover “postinstall script was not run” stub:

```bash
rm -f $PREFIX/bin/opencode $PREFIX/bin/opencode-cli $PREFIX/bin/opencode-native \
  $PREFIX/bin/opencode-v2 $PREFIX/bin/opencode-v2-server
opencode-setup
```

### “Cannot connect to API” / Failed to fetch models.dev

If `curl` works but OpenCode cannot reach `models.dev` /
`models.opencode.ai`, glibc DNS is usually broken (stock glibc hardcodes
`/data/data/com.termux/.../glibc/etc/*`):

```bash
opencode-fix-net      # or: reopen app so setup reseeds CA/resolv + shim
ls -l $PREFIX/lib/libinvapp-opencode-shim.so
```

Ready check: `GET http://127.0.0.1:4000/api/info` (not `:5000/api`).
