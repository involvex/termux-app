# Share draft — InVxTermux next release

Do **not** post publicly from the agent. Edit and publish yourself if you want.

## One-liner

InVxTermux v0.211.14 modernizes shared storage for Android 15: All files access
stays the supported path, legacy `READ`/`WRITE` permissions are capped, and
backup plus `~/storage` wait on a writable grant.

## Short post

InVxTermux (unofficial Termux fork) **v0.211.14**:

- **Storage model**: on Android 11+, grant All files access
  (`MANAGE_EXTERNAL_STORAGE`). Legacy `READ_EXTERNAL_STORAGE` is capped at
  API 32 and `WRITE_EXTERNAL_STORAGE` at API 29. Android 10 keeps the legacy
  grant and `requestLegacyExternalStorage`, because All files access does not
  exist there
- Permission checks: API below 30 uses the legacy storage permissions; API 30+
  uses `Environment.isExternalStorageManager()`
- After an update, run `termux-setup-storage` and grant All files access so
  `~/storage/*` symlinks are recreated
- `~/storage/shared` stays browse/sync only (**noexec**). Keep runnable
  projects in `~/repos`. The shell keeps direct `/storage/emulated/0` access
  when All files access is granted
- Settings → Backup and diagnostics export require All files access plus a
  writable shared-storage probe

Read: https://involvex.github.io/termux-app/
Docs: [install](https://involvex.github.io/termux-app/install/) ·
[troubleshooting](https://involvex.github.io/termux-app/troubleshooting/) ·
[workflow](https://involvex.github.io/termux-app/workflow/)
Repo: https://github.com/involvex/termux-app
Release: https://github.com/involvex/termux-app/releases/tag/v0.211.14

## Notes

- Android 10 has no All files access screen. Grant the legacy storage
  permission when `termux-setup-storage` asks.
- If Backup or diagnostics cannot write, grant All files access and confirm
  `~/storage/shared` is writable, then retry.
- Release APKs use the public Termux-style test key. Install only from this
  repository’s GitHub Releases. Mixed sources fail with
  `INSTALL_FAILED_SHARED_USER_INCOMPATIBLE`.
- Do not post this draft from an agent.
