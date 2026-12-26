# Dev tools (PostgreSQL, Kilo, Cline)

Optional helpers seeded into `$PREFIX` for local databases and extra AI CLIs.
They are **on-demand** (not baked into the APK binary blob) — setup downloads
glibc-wrapped upstream builds the same way as OpenCode. The same scripts ship
in the container seed tree (`assets/invapp/bin/`).

Related: [AI (OpenCode)](ai.md) · [Grok Build](grok.md) ·
[ivx-configure](configure.md)

## PostgreSQL — `td-pg`

Manages a Termux `postgresql` install under `$PREFIX/var/lib/postgresql`
(data) and `$PREFIX/var/log/postgresql.log`.

```bash
pkg install postgresql
td-pg init
td-pg start
td-pg create mydb
td-pg shell          # psql
td-pg status
td-pg stop
```

| Command | Purpose |
|---------|---------|
| `init` | Initialize the data directory |
| `start` / `stop` / `restart` | Lifecycle |
| `status` | Running + data-dir check |
| `create` / `drop` / `list` | Databases |
| `shell` | Interactive `psql` |

Default port is **5432** (`PG_PORT` overrides). Install PostgreSQL with
`pkg` first — `td-pg` does not download the server package.

## Kilo CLI — `td-kilo-setup` / `kilo`

[Kilo Code](https://kilo.ai/) CLI (`@kilocode/cli` **v7.x**). Setup pulls the
official `kilo-linux-{arm64,x64}*.tar.gz` from GitHub releases, installs
`glibc`, and wraps `$PREFIX/bin/kilo` with empty `LD_PRELOAD=` +
`ld-linux --preload` DNS shim (same pattern as OpenCode).

```bash
td-kilo-setup            # or: ivx-setup kilo
kilo --help
ivx-fix kilo              # after upgrades / PATH shadow issues
```

Never install v1.x stubs. If bash hits a raw glibc ELF under `~/.kilo/bin/kilo`
(`cannot execute: required file not found`), re-run setup — it rewrites that
path to a redirect. Fallback pin: `v7.8.32`.

## Cline CLI — `td-cline-setup` / `cline`

[Cline](https://cline.bot/) CLI from the npm `@cline/cli-linux-*` package.
Setup installs glibc, patches the ELF interpreter with `patchelf` so daemon
subprocesses work, and wraps `$PREFIX/bin/cline` like the other linux tools.

```bash
td-cline-setup
cline --help
```

Use a **new session** after setup so PATH and wrappers refresh.

## Rules of thumb

- Prefer `ivx-setup` / `ivx-fix` when you already use the ivx TUI.
- Do **not** `curl | bash` upstream installers under Android Bun — you need
  the glibc + `ld-linux --preload` wrappers this fork seeds.
- Drawer **AI** / Preview stay OpenCode (`td-ai`). Kilo and Cline are separate
  terminal CLIs.
- `ivx-doctor` warns about dead `~/.bashrc` PATH entries and `~/.kilo/bin`
  ELF shadows; it never edits `~/.bashrc`.
