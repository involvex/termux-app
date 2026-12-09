# Share draft — InVxTermux Phase 34 (dev tools docs)

Do **not** post publicly from the agent. Edit and publish yourself if you want.

## One-liner

InVxTermux now documents the on-demand `td-pg`, Kilo, and Cline helpers in-app
(Help) and on the docs site — same glibc-wrapper path as OpenCode.

## Short post

InVxTermux (unofficial Termux fork) shipped docs for the optional phone-side
tooling a lot of people already have seeded:

- `td-pg` — PostgreSQL lifecycle under `$PREFIX`
- `td-kilo-setup` / `kilo` — Kilo Code CLI (v7.x, glibc + DNS shim)
- `td-cline-setup` / `cline` — Cline CLI with patchelf’d interpreter

Read: https://involvex.github.io/termux-app/dev-tools/
Repo: https://github.com/involvex/termux-app

## Notes

- OpenCode / Preview AI path unchanged (`td-ai`).
- Latest published GitHub release may still lag `versionName` on master —
  check Releases before linking an APK.
