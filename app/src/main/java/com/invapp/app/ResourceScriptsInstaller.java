package com.invapp.app;

import android.content.Context;
import android.system.Os;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Seeds one-click resource helpers under {@code $PREFIX/bin} (Ultra-inspired,
 * InVx-adapted). No tmux, no baked AVNC, no 1.2G auto-downloads.
 *
 * <p>Scripts: {@code td-resource-linux} (proot Ubuntu/Debian),
 * {@code td-resource-python}, {@code td-resource-qemu} (native pkgs only),
 * {@code td-resource-bun}, {@code td-resource-ai} (opencode/agent health),
 * {@code td-resource-litert-lm} (on-device LLM: LiteRT-LM CLI + native
 * Android engine wheel), {@code td-resource} (catalog lister).
 *
 * <p>Installer itself preserves {@code libinvapp-redirector.so} via
 * {@code LD_PRELOAD} (never bare {@code unset} at top level). The generated
 * container runner ({@code ~/debian-container/run.sh}) clears it with
 * {@code LD_PRELOAD=} (empty — not unset) plus {@code PROOT_LOADER} so the
 * path redirector does not reinject into guest execve.
 */
public final class ResourceScriptsInstaller {

    private static final String LOG_TAG = "ResourceScriptsInstaller";

    public static final String ID_LINUX = "td-resource-linux";
    public static final String ID_PYTHON = "td-resource-python";
    public static final String ID_QEMU = "td-resource-qemu";
    public static final String ID_BUN = "td-resource-bun";
    public static final String ID_AI = "td-resource-ai";
    public static final String ID_LITERT = "td-resource-litert-lm";
    public static final String ID_CATALOG = "td-resource";

    private ResourceScriptsInstaller() {}

    /** All helper ids seeded into {@code $PREFIX/bin}. Catalog stays last. */
    @NonNull
    public static String[] allScriptIds() {
        return new String[] {
            ID_LINUX, ID_PYTHON, ID_QEMU, ID_BUN, ID_AI, ID_LITERT, ID_CATALOG
        };
    }

    /** Absolute path of a helper under {@code $PREFIX/bin}. */
    @NonNull
    public static File scriptFile(@NonNull String id) {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, id);
    }

    /**
     * Refresh all helpers on every app start (bin helpers are code, not user
     * data — overwrite is safe). Also refreshes bash completions.
     */
    public static void installIfNeeded(@NonNull Context context) {
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!binDir.isDirectory()) {
            Logger.logWarn(LOG_TAG, "Prefix bin missing; skip resource install");
            return;
        }
        int n = 0;
        for (String id : allScriptIds()) {
            String body = scriptBody(id);
            if (body == null) {
                continue;
            }
            if (writeExec(scriptFile(id), body)) {
                n++;
            }
        }
        installBashCompletions(TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        Logger.logInfo(LOG_TAG, "Installed/refresh resource helpers (" + n + ")");
    }

    /** Shell body for an id, or null for unknown ids. */
    @Nullable
    public static String scriptBody(@NonNull String id) {
        switch (id) {
            case ID_LINUX:
                return linuxBody();
            case ID_PYTHON:
                return pythonBody();
            case ID_QEMU:
                return qemuBody();
            case ID_BUN:
                return bunBody();
            case ID_AI:
                return aiBody();
            case ID_LITERT:
                return litertBody();
            case ID_CATALOG:
                return catalogBody();
            default:
                return null;
        }
    }

    @NonNull
    static String header(@NonNull String id) {
        String bash = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash";
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        return ""
            + "#!" + bash + "\n"
            + "# invapp-resource: " + id + " (Ultra-inspired, InVx-adapted; no tmux)\n"
            + "set -e\n"
            + "PREFIX=\"" + prefix + "\"\n"
            + "HOME=\"" + home + "\"\n"
            + "export PATH=\"$PREFIX/bin:$HOME/.bun/bin:$PATH\"\n"
            + "export LD_LIBRARY_PATH=\"$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\"\n"
            + "REDIRECTOR_SO=\"$PREFIX/lib/libinvapp-redirector.so\"\n"
            + "[ -f \"$REDIRECTOR_SO\" ] && export LD_PRELOAD=\"$REDIRECTOR_SO${LD_PRELOAD:+:$LD_PRELOAD}\"\n"
            + "export TMPDIR=\"${TMPDIR:-$PREFIX/tmp}\"\n"
            + "mkdir -p \"$TMPDIR\"\n";
    }

    /** proot Ubuntu Noble/Jammy or Debian Bookworm into ~/debian-container. */
    @NonNull
    static String linuxBody() {
        return header(ID_LINUX)
            + "CONTAINER_DIR=\"$HOME/debian-container\"\n"
            + "ROOTFS=\"$CONTAINER_DIR/rootfs\"\n"
            + "RUN_SH=\"$CONTAINER_DIR/run.sh\"\n"
            + "usage() {\n"
            + "  echo \"usage: td-resource-linux [--run CMD...] [--reinstall]\" >&2\n"
            + "  echo \"  default: install Ubuntu Noble (fallback Jammy, Debian Bookworm) via proot\" >&2\n"
            + "  echo \"  --run: exec inside container via run.sh (fork-safe proot)\" >&2\n"
            + "  exit 2\n"
            + "}\n"
            + "# write_run_sh — Termux bash shebang (#!/bin/bash is missing on Android).\n"
            + "write_run_sh() {\n"
            + "  cat > \"$RUN_SH\" <<RUNEOF\n"
            + "#!$PREFIX/bin/bash\n"
            + "# generated by td-resource-linux — isolated proot runner\n"
            + "CONTAINER_DIR=\"\\$(cd \"\\$(dirname \"\\$0\")\" && pwd)\"\n"
            + "ROOTFS=\"\\$CONTAINER_DIR/rootfs\"\n"
            + "PROOT_TMP_DIR=\"\\${PROOT_TMP_DIR:-\\$CONTAINER_DIR/proot-tmp}\"\n"
            + "mkdir -p \"\\$PROOT_TMP_DIR\"\n"
            + "export PROOT_TMP_DIR PROOT_NO_SECCOMP=\"\\${PROOT_NO_SECCOMP:-1}\"\n"
            + "if [ -z \"\\${PROOT_LOADER:-}\" ]; then\n"
            + "  for _l in \"\\${PREFIX:-}/libexec/proot/loader\" \"\\${PREFIX:-}/lib/proot/loader\"; do\n"
            + "    [ -x \"\\$_l\" ] && export PROOT_LOADER=\"\\$_l\" && break\n"
            + "  done\n"
            + "fi\n"
            + "SHARED_HOME=\"\\${HOME:-}\"\n"
            + "EXTRA_BIND=\"\"\n"
            + "if [ -n \"\\$SHARED_HOME\" ] && [ -d \"\\$SHARED_HOME\" ]; then\n"
            + "  EXTRA_BIND=\"-b \\$SHARED_HOME:/root/shared\"\n"
            + "fi\n"
            + "# shellcheck disable=SC2086\n"
            + "# Empty LD_LIBRARY_PATH so guest glibc does not search Termux libs.\n"
            + "# --run bash must not become: /bin/bash --login bash (ELF-as-script).\n"
            + "if [ \\$# -eq 0 ]; then\n"
            + "  set -- /bin/bash --login\n"
            + "elif [ \\$# -eq 1 ] && { [ \"\\$1\" = bash ] || [ \"\\$1\" = sh ]; }; then\n"
            + "  set -- /bin/\"\\$1\" --login\n"
            + "fi\n"
            + "PROOT_REAL=\"\\${INVAPP_PROOT_BIN:-\\${PREFIX}/libexec/proot-bin}\"\n"
            + "[ -x \"\\$PROOT_REAL\" ] || PROOT_REAL=\"\\$(command -v proot)\"\n"
            + "PROOT_LIBS=\"\\${INVAPP_PROOT_LIBDIR:-\\${PREFIX}/libexec/proot-libs}\"\n"
            + "mkdir -p \"\\$PROOT_LIBS\"\n"
            + "for _pat in 'libtalloc.so*' 'libandroid-shmem.so*' 'libandroid-support.so*' 'libandroid-glob.so*' 'libacl.so*'; do\n"
            + "  for _t in \"\\${PREFIX}/lib\"/\\$_pat; do\n"
            + "    [ -e \"\\$_t\" ] || continue\n"
            + "    ln -sf \"\\$_t\" \"\\$PROOT_LIBS/\" 2>/dev/null || cp -f \"\\$_t\" \"\\$PROOT_LIBS/\" 2>/dev/null || true\n"
            + "  done\n"
            + "done\n"
            + "exec env LD_PRELOAD= LD_LIBRARY_PATH=\"\\$PROOT_LIBS\" PROOT_TMP_DIR=\"\\$PROOT_TMP_DIR\" \\\\\n"
            + "  PROOT_NO_SECCOMP=\"\\$PROOT_NO_SECCOMP\" \\${PROOT_LOADER:+PROOT_LOADER=\"\\$PROOT_LOADER\"} \\\\\n"
            + "  \"\\$PROOT_REAL\" --link2symlink -0 -r \"\\$ROOTFS\" -b /dev -b /proc -b /sys \\$EXTRA_BIND -w /root \\\\\n"
            + "  /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin LANG=C.UTF-8 \\\\\n"
            + "  \"\\$@\"\n"
            + "RUNEOF\n"
            + "  chmod 700 \"$RUN_SH\"\n"
            + "}\n"
            + "if [ \"${1-}\" = \"-h\" ] || [ \"${1-}\" = \"--help\" ]; then usage; fi\n"
            + "# --run passthrough uses the generated isolated runner.\n"
            + "if [ \"${1-}\" = \"--run\" ]; then\n"
            + "  shift\n"
            + "  if [ ! -d \"$ROOTFS\" ]; then echo \"td-resource-linux: container missing — run without args first\" >&2; exit 1; fi\n"
            + "  # Always refresh runner (shebang / LD_LIBRARY_PATH fixes from older seeds).\n"
            + "  write_run_sh\n"
            + "  # Host bash needs $PREFIX/lib; run.sh sets proot-libs only for the proot process.\n"
            + "  # Do not exec — restore host lib path after guest exits (avoids libreadline/\n"
            + "  # libandroid-support CANNOT LINK in the calling session).\n"
            + "  export LD_LIBRARY_PATH=\"$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\"\n"
            + "  \"$PREFIX/bin/bash\" \"$RUN_SH\" \"$@\"\n"
            + "  _ec=$?\n"
            + "  export LD_LIBRARY_PATH=\"$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\"\n"
            + "  exit \"$_ec\"\n"
            + "fi\n"
            + "if [ \"${1-}\" = \"--reinstall\" ]; then rm -rf \"$CONTAINER_DIR\"; shift; fi\n"
            + "if [ -f \"$RUN_SH\" ] && [ -f \"$ROOTFS/bin/bash\" ]; then\n"
            + "  write_run_sh\n"
            + "  echo \"Container present: $CONTAINER_DIR\"\n"
            + "  echo \"Run: td-resource-linux --run bash   (shares \\$HOME as /root/shared)\"\n"
            + "  exit 0\n"
            + "fi\n"
            + "PROOT_BIN=\"$PREFIX/bin/proot\"\n"
            + "PROOT_REAL=\"$PREFIX/libexec/proot-bin\"\n"
            + "_proot_ready=0\n"
            + "if [ -f \"$PROOT_REAL\" ] && head -c 4 \"$PROOT_REAL\" 2>/dev/null | od -An -tx1 | grep -q '7f 45 4c 46'; then\n"
            + "  _proot_ready=1\n"
            + "elif [ -f \"$PROOT_BIN\" ] && head -c 4 \"$PROOT_BIN\" 2>/dev/null | od -An -tx1 | grep -q '7f 45 4c 46'; then\n"
            + "  _proot_ready=1\n"
            + "fi\n"
            + "if [ \"$_proot_ready\" != 1 ]; then\n"
            + "  echo \"td-resource-linux: installing proot wget tar xz-utils…\"\n"
            + "  pkg install -y proot wget tar xz-utils || { echo \"pkg install failed\" >&2; exit 1; }\n"
            + "fi\n"
            + "for dep in tar xz dpkg; do\n"
            + "  if ! command -v \"$dep\" >/dev/null 2>&1; then\n"
            + "    echo \"td-resource-linux: installing proot wget tar xz-utils…\"\n"
            + "    pkg install -y proot wget tar xz-utils || { echo \"pkg install failed\" >&2; exit 1; }\n"
            + "    break\n"
            + "  fi\n"
            + "done\n"
            + "# guard: a pip 'proot' console script can shadow the ELF/wrapper at\n"
            + "# $PREFIX/bin. A real ELF, or the invapp wrapper *plus* libexec/proot-bin,\n"
            + "# is OK. A wrapper stub with no ELF is not an installed proot.\n"
            + "_proot_ok=0\n"
            + "if [ -f \"$PROOT_BIN\" ] && head -c 4 \"$PROOT_BIN\" 2>/dev/null | od -An -tx1 | grep -q '7f 45 4c 46'; then\n"
            + "  _proot_ok=1\n"
            + "elif [ -f \"$PROOT_BIN\" ] && head -20 \"$PROOT_BIN\" 2>/dev/null | grep -q 'INVAPP_PROOT_WRAPPER=1' \\\n"
            + "  && [ -f \"$PROOT_REAL\" ] && head -c 4 \"$PROOT_REAL\" 2>/dev/null | od -An -tx1 | grep -q '7f 45 4c 46'; then\n"
            + "  _proot_ok=1\n"
            + "fi\n"
            + "if [ \"$_proot_ok\" != 1 ]; then\n"
            + "  echo \"td-resource-linux: rogue 'proot' shim (pip?) — reinstalling proot\" >&2\n"
            + "  pkg reinstall -y proot 2>/dev/null || apt-get install -y --reinstall proot || { rm -f \"$PROOT_BIN\"; pkg install -y proot; }\n"
            + "fi\n"
            + "# Relocate fresh pkg ELF → libexec and restore wrapper (same as td_udocker_ensure_proot).\n"
            + "if [ -f \"$PROOT_BIN\" ] && head -c 4 \"$PROOT_BIN\" 2>/dev/null | od -An -tx1 | grep -q '7f 45 4c 46'; then\n"
            + "  mkdir -p \"$PREFIX/libexec\"\n"
            + "  mv -f \"$PROOT_BIN\" \"$PROOT_REAL\" 2>/dev/null || cp -f \"$PROOT_BIN\" \"$PROOT_REAL\"\n"
            + "  rm -f \"$PROOT_BIN\" 2>/dev/null || true\n"
            + "  if [ -f \"$PREFIX/libexec/invapp-proot-wrapper\" ]; then\n"
            + "    cp -f \"$PREFIX/libexec/invapp-proot-wrapper\" \"$PROOT_BIN\" && chmod 700 \"$PROOT_BIN\"\n"
            + "  fi\n"
            + "fi\n"
            + "\"$PROOT_BIN\" --version >/dev/null 2>&1 \\\n"
            + "  || { echo \"proot unusable — try: pip uninstall proot && pkg install -y -f proot && reopen the app\" >&2; exit 1; }\n"
            + "ARCH=$(dpkg --print-architecture 2>/dev/null || uname -m)\n"
            + "case \"$ARCH\" in\n"
            + "  aarch64|arm64) IMG_ARCH=arm64 ;;\n"
            + "  arm*|armhf) IMG_ARCH=armhf ;;\n"
            + "  x86_64|amd64) IMG_ARCH=amd64 ;;\n"
            + "  i*86) IMG_ARCH=i386 ;;\n"
            + "  *) echo \"unsupported arch: $ARCH\" >&2; exit 1 ;;\n"
            + "esac\n"
            + "# images.linuxcontainers.org keeps only recent builds, stored as\n"
            + "# images/<dist>/<release>/<arch>/default/<YYYYMMDD_HH:MM>/rootfs.tar.xz.\n"
            + "# The build id carries a time part, so guessing today's date can never\n"
            + "# hit — resolve the newest indexed build per candidate instead.\n"
            + "CANDIDATES=\"ubuntu/noble ubuntu/jammy debian/bookworm\"\n"
            + "TARBALL=\"$TMPDIR/rootfs.tar.xz\"\n"
            + "INDEX_JSON=\"$TMPDIR/lxc-images.json\"\n"
            + "INDEX_URL=\"https://images.linuxcontainers.org/streams/v1/images.json\"\n"
            + "if command -v curl >/dev/null 2>&1; then\n"
            + "  curl -fsSL --retry 2 --max-time 60 -o \"$INDEX_JSON\" \"$INDEX_URL\" || INDEX_JSON=\"\"\n"
            + "elif command -v wget >/dev/null 2>&1; then\n"
            + "  wget -q --timeout=60 -O \"$INDEX_JSON\" \"$INDEX_URL\" || INDEX_JSON=\"\"\n"
            + "else echo \"need curl or wget\" >&2; exit 127; fi\n"
            + "if [ -z \"$INDEX_JSON\" ] || [ ! -s \"$INDEX_JSON\" ]; then echo \"td-resource-linux: simplestreams index fetch failed\" >&2; exit 1; fi\n"
            + "OK=0\n"
            + "for cand in $CANDIDATES; do\n"
            + "  dist=${cand%%/*}; rel=${cand##*/}\n"
            + "  IMG_PATH=\"$(tr -d '\"' < \"$INDEX_JSON\" | grep -o \"images/$dist/$rel/$IMG_ARCH/default/[^ ]*rootfs.tar.xz\" | sort -r | head -1)\"\n"
            + "  [ -n \"$IMG_PATH\" ] || { echo \"no indexed build for $cand ($IMG_ARCH) — next…\" >&2; continue; }\n"
            + "  URL=\"https://images.linuxcontainers.org/$IMG_PATH\"\n"
            + "  echo \"Trying $dist/$rel ($IMG_ARCH)…\"\n"
            + "  echo \"  $URL\"\n"
            + "  if command -v curl >/dev/null 2>&1; then curl -fL --retry 2 -o \"$TARBALL\" \"$URL\" || continue\n"
            + "  else wget -O \"$TARBALL\" \"$URL\" || continue; fi\n"
            + "  if xz -t \"$TARBALL\" 2>/dev/null; then OK=1; DISTRO=\"$dist\"; break; fi\n"
            + "  echo \"checksum/verify failed for $cand — next…\" >&2\n"
            + "done\n"
            + "if [ \"$OK\" != 1 ]; then echo \"td-resource-linux: all images failed\" >&2; exit 1; fi\n"
            + "case \"$ROOTFS\" in\n"
            + "  \"$PREFIX\"|\"$PREFIX\"/*)\n"
            + "    echo \"td-resource-linux: refusing to extract into PREFIX\" >&2; exit 1 ;;\n"
            + "esac\n"
            + "mkdir -p \"$ROOTFS\"\n"
            + "# Bind guest top-level dirs back into ROOTFS so tar following absolute\n"
            + "# usrmerge symlinks (/lib → /usr/lib) cannot escape. LD_PRELOAD must stay\n"
            + "# empty: the redirector maps /usr → $PREFIX before proot sees the path.\n"
            + "ROOTFS_BINDS=\"\"\n"
            + "for _d in usr lib lib64 bin sbin etc var opt home root tmp boot srv; do\n"
            + "  mkdir -p \"$ROOTFS/$_d\"\n"
            + "  ROOTFS_BINDS=\"$ROOTFS_BINDS -b $ROOTFS/$_d:/$_d\"\n"
            + "done\n"
            + "# Fork-safe extract: empty LD_PRELOAD + PROOT_LOADER (redirector otherwise\n"
            + "# ENOENTs host tar under proot — same as td_udocker_extract_rootfs).\n"
            + "PROOT_TMP_DIR=\"$CONTAINER_DIR/proot-tmp\"\n"
            + "mkdir -p \"$PROOT_TMP_DIR\" \"$PREFIX/tmp\"\n"
            + "export PROOT_TMP_DIR\n"
            + "export PROOT_NO_SECCOMP=\"${PROOT_NO_SECCOMP:-1}\"\n"
            + "PROOT_LOADER=\"${PROOT_LOADER:-}\"\n"
            + "if [ -z \"$PROOT_LOADER\" ]; then\n"
            + "  for _l in \"$PREFIX/libexec/proot/loader\" \"$PREFIX/lib/proot/loader\"; do\n"
            + "    [ -x \"$_l\" ] && PROOT_LOADER=\"$_l\" && break\n"
            + "  done\n"
            + "fi\n"
            + "export PROOT_LOADER\n"
            + "# Stage host-tar deps into proot-libs (wrapper narrows LD_LIBRARY_PATH;\n"
            + "# without libandroid-glob/libacl, host tar dies: CANNOT LINK …).\n"
            + "PROOT_LIBS=\"${INVAPP_PROOT_LIBDIR:-$PREFIX/libexec/proot-libs}\"\n"
            + "mkdir -p \"$PROOT_LIBS\"\n"
            + "for _pat in 'libtalloc.so*' 'libandroid-shmem.so*' 'libandroid-support.so*' 'libandroid-glob.so*' 'libacl.so*'; do\n"
            + "  for _t in \"$PREFIX/lib\"/$_pat; do\n"
            + "    [ -e \"$_t\" ] || continue\n"
            + "    ln -sf \"$_t\" \"$PROOT_LIBS/\" 2>/dev/null || cp -f \"$_t\" \"$PROOT_LIBS/\" 2>/dev/null || true\n"
            + "  done\n"
            + "done\n"
            + "TAR_BIN=\"$(command -v tar)\"\n"
            + "echo \"Extracting ($DISTRO) → $ROOTFS …\"\n"
            + "if [ -n \"$PROOT_LOADER\" ]; then\n"
            + "  env LD_PRELOAD= PROOT_LOADER=\"$PROOT_LOADER\" \\\n"
            + "    PROOT_TMP_DIR=\"$PROOT_TMP_DIR\" PROOT_NO_SECCOMP=\"$PROOT_NO_SECCOMP\" \\\n"
            + "    proot --link2symlink $ROOTFS_BINDS \"$TAR_BIN\" -xJf \"$TARBALL\" -C \"$ROOTFS\" || true\n"
            + "else\n"
            + "  env LD_PRELOAD= PROOT_TMP_DIR=\"$PROOT_TMP_DIR\" \\\n"
            + "    PROOT_NO_SECCOMP=\"$PROOT_NO_SECCOMP\" \\\n"
            + "    proot --link2symlink $ROOTFS_BINDS \"$TAR_BIN\" -xJf \"$TARBALL\" -C \"$ROOTFS\" || true\n"
            + "fi\n"
            + "if [ ! -e \"$ROOTFS/bin/sh\" ] && [ ! -e \"$ROOTFS/usr/bin/bash\" ]; then\n"
            + "  echo \"td-resource-linux: proot extract incomplete — plain tar fallback\" >&2\n"
            + "  rm -rf \"$ROOTFS\"\n"
            + "  mkdir -p \"$ROOTFS\"\n"
            + "  # Clear LD_PRELOAD so a followed /usr symlink cannot land in $PREFIX.\n"
            + "  env LD_PRELOAD= LD_LIBRARY_PATH=\"$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\" \\\n"
            + "    \"$TAR_BIN\" -xJf \"$TARBALL\" -C \"$ROOTFS\" || true\n"
            + "fi\n"
            + "rm -f \"$TARBALL\"\n"
            + "if [ ! -e \"$ROOTFS/bin/sh\" ] && [ ! -e \"$ROOTFS/usr/bin/bash\" ]; then\n"
            + "  echo \"td-resource-linux: extract failed (no bin/sh)\" >&2\n"
            + "  exit 1\n"
            + "fi\n"
            + "if [ -f \"$PREFIX/bin/bash\" ] && grep -a -q -e ld-linux -e ld-musl \"$PREFIX/bin/bash\" 2>/dev/null; then\n"
            + "  echo \"td-resource-linux: extract overwrote host bash — reopen the app to restore\" >&2\n"
            + "  exit 1\n"
            + "fi\n"
            + "chmod +x \"$ROOTFS/bin/sh\" \"$ROOTFS/bin/bash\" \"$ROOTFS/usr/bin/bash\" 2>/dev/null || true\n"
            + "# sources.list per distro/arch (rm first: LXC ships some etc paths\n"
            + "# as dangling symlinks, which plain `>` cannot write through).\n"
            + "case \"$DISTRO\" in\n"
            + "  debian) rm -f \"$ROOTFS/etc/apt/sources.list\"; echo \"deb http://deb.debian.org/debian bookworm main\" > \"$ROOTFS/etc/apt/sources.list\" ;;\n"
            + "  *) case \"$IMG_ARCH\" in arm64|armhf) MIRROR=http://ports.ubuntu.com ;; *) MIRROR=http://archive.ubuntu.com/ubuntu ;; esac\n"
            + "     rm -f \"$ROOTFS/etc/apt/sources.list\"; printf '%s\\n' \"deb $MIRROR $rel main universe\" > \"$ROOTFS/etc/apt/sources.list\" ;;\n"
            + "esac\n"
            + "rm -f \"$ROOTFS/etc/resolv.conf\"\n"
            + "printf '%s\\n' 'nameserver 8.8.8.8' 'nameserver 1.1.1.1' > \"$ROOTFS/etc/resolv.conf\"\n"
            + "write_run_sh\n"
            + "echo \"OK: $CONTAINER_DIR\"\n"
            + "echo \"Enter: td-resource-linux --run bash\"\n";
    }

    /** Python env via pkg (no proot JDK confusion). */
    @NonNull
    static String pythonBody() {
        return header(ID_PYTHON)
            + "if [ \"${1-}\" = \"-h\" ] || [ \"${1-}\" = \"--help\" ]; then\n"
            + "  echo \"usage: td-resource-python [--venv NAME]\" >&2\n"
            + "  echo \"  installs pkg python, ensures pip, optional venv under ~/repos\" >&2\n"
            + "  exit 0\n"
            + "fi\n"
            + "VENV=\"${2-}\"\n"
            + "if [ \"${1-}\" = \"--venv\" ] && [ -z \"$VENV\" ]; then echo \"td-resource-python: --venv needs a name\" >&2; exit 2; fi\n"
            + "if ! command -v python >/dev/null 2>&1; then\n"
            + "  echo \"td-resource-python: pkg install python…\"\n"
            + "  pkg install -y python || exit 1\n"
            + "fi\n"
            + "python --version\n"
            + "if ! python -m pip --version >/dev/null 2>&1; then\n"
            + "  echo \"pip missing — pkg install python should include it; trying ensurepip…\" >&2\n"
            + "  python -m ensurepip --upgrade || true\n"
            + "fi\n"
            + "python -m pip --version || true\n"
            + "if [ \"${1-}\" = \"--venv\" ]; then\n"
            + "  mkdir -p \"$HOME/repos\"\n"
            + "  DEST=\"$HOME/repos/$VENV/.venv\"\n"
            + "  if [ -e \"$DEST\" ]; then echo \"venv exists: $DEST\"; exit 0; fi\n"
            + "  echo \"Creating venv: $DEST\"\n"
            + "  python -m venv \"$DEST\"\n"
            + "  echo \"Activate: source $DEST/bin/activate\"\n"
            + "  exit 0\n"
            + "fi\n"
            + "echo \"OK. Next: python -m pip install <pkg>   or: td-resource-python --venv myapp\"\n";
    }

    /** Native qemu packages only — no large image auto-download. */
    @NonNull
    static String qemuBody() {
        return header(ID_QEMU)
            + "if [ \"${1-}\" = \"-h\" ] || [ \"${1-}\" = \"--help\" ]; then\n"
            + "  echo \"usage: td-resource-qemu\" >&2\n"
            + "  echo \"  installs native qemu pkgs (no VM image download). Bring your own qcow2/iso.\" >&2\n"
            + "  exit 0\n"
            + "fi\n"
            + "echo \"td-resource-qemu: installing native qemu packages…\"\n"
            + "pkg install -y unstable-repo x11-repo 2>/dev/null || true\n"
            + "pkg install -y qemu-system-aarch64 qemu-utils genisoimage python curl wget openssh termux-api || exit 1\n"
            + "echo \"OK: $(qemu-system-aarch64 --version 2>/dev/null | head -1)\"\n"
            + "echo \"Next (manual): qemu-img create -f qcow2 ~/qemu-vm/disk.qcow2 20G\"\n"
            + "echo \"VNC view: use an external AVNC app or a web VNC in ~/repos + drawer Preview.\"\n";
    }

    /** Bun health + Android filter hints. */
    @NonNull
    static String bunBody() {
        return header(ID_BUN)
            + "REAL=\"$PREFIX/libexec/bun\"\n"
            + "echo \"real:    $REAL\"\n"
            + "echo \"wrapper: $PREFIX/bin/bun\"\n"
            + "ls -la \"$PREFIX/bin/bun\" \"$REAL\" \"$PREFIX/bin/bunx\" \"$PREFIX/bin/node\" 2>&1 || true\n"
            + "if [ ! -x \"$REAL\" ]; then\n"
            + "  echo \"bun: missing Android binary — reopen the app to reinstall\" >&2\n"
            + "  exit 127\n"
            + "fi\n"
            + "\"$PREFIX/bin/bun\" --version\n"
            + "echo \"node → $(command -v node 2>/dev/null || echo missing)\"\n"
            + "echo \"npm_config_os=${npm_config_os:-unset} npm_config_cpu=${npm_config_cpu:-unset}\"\n"
            + "echo \"Tip: bun install adds --os=android --cpu=arm64|x64 automatically via wrapper.\"\n"
            + "echo \"If a Windows lockfile pinned linux-* natives: rm -rf node_modules <lockfile> && bun i\"\n"
            + "echo \"Pin: APK-bundled Android Bun only — reopen the app to restore; never curl|bash bun.sh.\"\n"
            + "echo \"     td-resource-bun is read-only health (does not install or downgrade).\"\n"
            + "echo \"     bun-upgrade --check compares stamp; use a newer APK for upgrades.\"\n"
            + "echo \"Doctor: bun-doctor · ivx-doctor\"\n";
    }

    /** OpenCode / Grok Build health — hints only, no downloads. */
    @NonNull
    static String aiBody() {
        return header(ID_AI)
            + "echo \"== opencode ==\"\n"
            + "OC_BIN=$(find \"$PREFIX/libexec/opencode\" -type f -name opencode 2>/dev/null | head -1)\n"
            + "OC_NATIVE=$(find \"$PREFIX/libexec/opencode\" -type f -name opencode-native 2>/dev/null | head -1)\n"
            + "echo \"server:  ${OC_BIN:-missing (run opencode-setup)}\"\n"
            + "echo \"native:  ${OC_NATIVE:-missing (run opencode-setup)}\"\n"
            + "echo \"wrapper: $PREFIX/bin/opencode  (TUI)  $PREFIX/bin/opencode-cli  (server)\"\n"
            + "ls -la \"$PREFIX/bin/opencode\" \"$PREFIX/bin/opencode-cli\" \"$PREFIX/bin/opencode-native\" 2>&1 || true\n"
            + "ARCH_LD=\"ld-linux-aarch64.so.1\"\n"
            + "case \"$(uname -m)\" in x86_64|amd64) ARCH_LD=\"ld-linux-x86-64.so.2\" ;; esac\n"
            + "echo \"ld:      $PREFIX/glibc/lib/$ARCH_LD\"\n"
            + "[ -x \"$PREFIX/glibc/lib/$ARCH_LD\" ] || echo \"glibc missing — run opencode-setup\" >&2\n"
            + "echo \"shim:    $PREFIX/lib/libinvapp-opencode-shim.so\"\n"
            + "[ -f \"$PREFIX/lib/libinvapp-opencode-shim.so\" ] || echo \"shim missing — reopen app or run opencode-setup\" >&2\n"
            + "echo \"\"\n"
            + "echo \"== grok build ==\"\n"
            + "echo \"binary:  $HOME/.grok/bin/agent-host (run grok-setup)\"\n"
            + "ls -la \"$PREFIX/bin/grok\" \"$HOME/.grok/bin/agent-host\" 2>&1 || true\n"
            + "echo \"dns:     /sdcard/.grokdns (musl patch; termux-setup-storage)\"\n"
            + "[ -s /sdcard/.grokdns ] && grep -E '^nameserver' /sdcard/.grokdns || echo \"dns file missing — run grok-setup\" >&2\n"
            + "echo \"\"\n"
            + "echo \"Fixes: opencode-fix-net   # DNS/CA + shim rebuild\"\n"
            + "echo \"Serve: td-ai / opencode-server   # foreground serve :4000; Preview → http://127.0.0.1:4000/\"\n"
            + "echo \"TUI:   opencode / opencode-native   # attach to :4000 or --standalone\"\n"
            + "echo \"CLI:   opencode-cli   # serve / auth / --version\"\n"
            + "echo \"Grok:  grok-setup && grok login && grok   # after update: grok-setup --wrap-only\"\n"
            + "echo \"Chat API fail ('typo in the url or port'): rm -rf ~/.cache/opencode && opencode-fix-net && td-ai\"\n"
            + "echo \"Refresh: opencode-setup   # do not run opencode-native update\"\n";
    }

    /**
     * LiteRT-LM on-device LLM runtime (Google AI Edge cli + native engine).
     *
     * <p>Install strategy: pure-Python CLI wheel in a venv (pkg python), plus
     * Google's native {@code litert-lm-api} wheel tagged
     * {@code android_23_<abi>} — Termux pip never selects that platform tag and
     * {@code uv tool install} pulls a glibc python that dies under the path
     * remapper, so the wheel is resolved from the PyPI JSON index and extracted
     * manually into the venv's site-packages. Any further args are passed
     * through to {@code litert-lm}.
     *
     * <p>Graphics: every Android engine wheel links {@code libEGL.so},
     * {@code libGLESv2.so} and {@code libGLESv3.so}. The system
     * {@code libGLESv3.so} needs the vendor symbol
     * {@code android::egl_get_connection()}, which an app process cannot
     * resolve, so {@code dlopen()} of the engine fails outright — including for
     * {@code --help}. {@code $PREFIX/bin/litert-lm} is therefore a wrapper that
     * preloads the no-op stubs installed by the app at
     * {@code $PREFIX/lib/litert-lm-gl/}; the CPU backend never touches GL.
     */
    @NonNull
    static String litertBody() {
        return header(ID_LITERT)
            + "VENV=\"$HOME/litert-lm.venv\"\n"
            + "GL_DIR=\"$PREFIX/lib/litert-lm-gl\"\n"
            + "usage() {\n"
            + "  echo \"usage: td-resource-litert-lm [--reinstall] [litert-lm ARGS...]\" >&2\n"
            + "  echo \"  no args: install/refresh the LiteRT-LM CLI + native engine\" >&2\n"
            + "  echo \"  ARGS: passthrough to litert-lm (e.g. run --help)\" >&2\n"
            + "  echo \"  GPU is unsupported: the Android engine is run with --backend=cpu\" >&2\n"
            + "  exit 0\n"
            + "}\n"
            + "if [ \"${1-}\" = \"-h\" ] || [ \"${1-}\" = \"--help\" ]; then usage; fi\n"
            + "if [ \"${1-}\" = \"--reinstall\" ]; then rm -rf \"$VENV\"; shift; fi\n"
            + "export HF_HUB_DISABLE_XET=1\n"
            + "if [ $# -gt 0 ]; then\n"
            + "  [ -x \"$PREFIX/bin/litert-lm\" ] || { echo \"not installed yet — run without args first\" >&2; exit 1; }\n"
            + "  exec \"$PREFIX/bin/litert-lm\" \"$@\"\n"
            + "fi\n"
            // GL stubs come from the APK (TermuxBunInstaller copies them on
            // every app start); without them the engine cannot be dlopen()ed.
            + "if [ ! -f \"$GL_DIR/libEGL.so\" ] || [ ! -f \"$GL_DIR/libGLESv2.so\" ] \\\n"
            + "   || [ ! -f \"$GL_DIR/libGLESv3.so\" ]; then\n"
            + "  echo \"td-resource-litert-lm: GL stubs missing in $GL_DIR\" >&2\n"
            + "  echo \"  they ship in the APK — swipe InVxTermux away and reopen it, then re-run this\" >&2\n"
            + "  exit 1\n"
            + "fi\n"
            + "PY=python3\n"
            + "if ! command -v \"$PY\" >/dev/null 2>&1; then\n"
            + "  echo \"td-resource-litert-lm: pkg install python…\"\n"
            + "  pkg install -y python || { echo \"pkg install failed\" >&2; exit 1; }\n"
            + "  PY=python3\n"
            + "fi\n"
            + "if [ ! -x \"$VENV/bin/python\" ]; then\n"
            + "  echo \"td-resource-litert-lm: creating venv $VENV\"\n"
            // --without-pip + --system-site-packages, for two Termux quirks:
            // ensurepip's bundled wheels are stripped from the package, so the
            // pip bootstrap fails; and a failing bootstrap aborts venv creation
            // before --system-site-packages is written to pyvenv.cfg, leaving
            // the flag silently false. pip comes from pkg on Termux and the
            // venv inherits it through system site-packages.
            + "  \"$PY\" -m venv --without-pip --system-site-packages \"$VENV\" || true\n"
            + "  [ -x \"$VENV/bin/python\" ] || { echo \"venv creation failed\" >&2; exit 1; }\n"
            + "fi\n"
            + "PY_VENV=\"$VENV/bin/python\"\n"
            + "if ! \"$PY_VENV\" -m pip --version >/dev/null 2>&1; then\n"
            + "  echo \"td-resource-litert-lm: pip missing — installing python-pip, recreating the venv\"\n"
            + "  pkg install -y python-pip >/dev/null 2>&1 || pkg install -y pip >/dev/null 2>&1 || true\n"
            + "  rm -rf \"$VENV\"\n"
            + "  \"$PY\" -m venv --without-pip --system-site-packages \"$VENV\" || true\n"
            + "  [ -x \"$PY_VENV\" ] || { echo \"venv recreation failed\" >&2; exit 1; }\n"
            + "  \"$PY_VENV\" -m pip --version >/dev/null 2>&1 \\\n"
            + "    || { echo \"pip still missing — run: pkg install python-pip\" >&2; exit 1; }\n"
            + "fi\n"
            + "PY=\"$PY_VENV\"\n"
            // pip lives in the system site-packages here, so -U can fail to
            // uninstall it; never fatal.
            + "\"$PY\" -m pip install -q -U pip || true\n"
            + "\"$PY\" -m pip install -q --no-deps litert-lm\n"
            + "if ! \"$PY\" -m pip install -q -U click prompt_toolkit questionary typing-extensions huggingface_hub; then\n"
            + "  echo \"(huggingface_hub install failed — hf-xet has no Android (bionic) wheel; installing hub without it — downloads use plain HTTP)\"\n"
            + "  \"$PY\" -m pip install -q -U --no-deps huggingface_hub\n"
            + "  \"$PY\" -m pip install -q -U click prompt_toolkit questionary typing-extensions filelock fsspec packaging pyyaml requests tqdm\n"
            // huggingface_hub 2.x hard-requires httpx2 (pure-python httpx fork);
            // httpx is the older client. Both are pure python, so this lands.
            + "  \"$PY\" -m pip install -q -U httpx2 || \"$PY\" -m pip install -q -U httpx || true\n"
            + "fi\n"
            + "\"$PY\" -m pip install -q litert-lm-builder\n"
            + "echo \"td-resource-litert-lm: resolving native engine wheel (android_23/$(uname -m))\"\n"
            + "\"$PY\" <<'PYEOF' || { echo \"native engine setup failed — paste the output above back\" >&2; exit 1; }\n"
            + "import json, os, re, sys, tempfile, urllib.request, zipfile, sysconfig\n"
            + "site = sysconfig.get_paths()[\"purelib\"]\n"
            + "print(\"site-packages: \" + site)\n"
            + "arch = \"android_23_arm64_v8a\" if os.uname().machine == \"aarch64\" else \"android_23_x86_64\"\n"
            + "data = json.load(urllib.request.urlopen(\"https://pypi.org/pypi/litert-lm-api/json\"))\n"
            + "def ver_key(v):\n"
            + "    return [int(x) for x in re.findall(r\"\\d+\", v)]\n"
            + "url = None\n"
            + "for v in sorted(data[\"releases\"], key=ver_key, reverse=True):\n"
            + "    hit = [f for f in data[\"releases\"][v] if arch in f[\"filename\"] and f.get(\"url\")]\n"
            + "    if hit:\n"
            + "        url = hit[0][\"url\"]\n"
            + "        print(\"native engine: litert-lm-api \" + v)\n"
            + "        break\n"
            + "if not url:\n"
            + "    sys.exit(\"no \" + arch + \" wheel for litert-lm-api on PyPI\")\n"
            + "tmp = os.path.join(tempfile.gettempdir(), os.path.basename(url))\n"
            + "urllib.request.urlretrieve(url, tmp)\n"
            + "with zipfile.ZipFile(tmp) as z:\n"
            + "    for info in z.infolist():\n"
            + "        z.extract(info, site)\n"
            + "        mode = info.external_attr >> 16\n"
            + "        if mode:\n"
            + "            os.chmod(os.path.join(site, info.filename), mode)\n"
            + "os.remove(tmp)\n"
            + "import litert_lm\n"
            + "print(\"native engine import OK: \" + litert_lm.__file__)\n"
            + "PYEOF\n"
            // Termux's python3 for Android is built without os.link, but
            // `litert-lm import` hardlinks (or copies) the model into place and
            // calls os.link unconditionally -> AttributeError. Install a shim
            // module plus a .pth so every venv python gets it at startup; a real
            // linkat() is used when libc exports it, otherwise a copy.
            + "SITE=\"$(\"$PY\" -c 'import sysconfig; print(sysconfig.get_paths()[\"purelib\"])')\"\n"
            + "cat > \"$SITE/invapp_android_compat.py\" <<'PYCOMPAT'\n"
            + "# InVxTermux: Android python builds ship without os.link, but\n"
            + "# `litert-lm import` hardlinks a model into place. Provide os.link()\n"
            + "# via libc linkat(), falling back to a copy (slow but correct).\n"
            + "import errno\n"
            + "import os\n"
            + "\n"
            + "if not hasattr(os, \"link\"):\n"
            + "    def _invapp_link(src, dst, *, src_dir_fd=None, dst_dir_fd=None,\n"
            + "                     follow_symlinks=True):\n"
            + "        if isinstance(src, int) or isinstance(dst, int):\n"
            + "            raise NotImplementedError(\"os.link() with file descriptors\")\n"
            + "        if src_dir_fd is not None or dst_dir_fd is not None:\n"
            + "            raise NotImplementedError(\"os.link() with dir_fd\")\n"
            + "        err = 0\n"
            + "        try:\n"
            + "            import ctypes\n"
            + "            libc = ctypes.CDLL(\"libc.so\", use_errno=True)\n"
            + "            linkat = libc.linkat\n"
            + "            linkat.restype = ctypes.c_int\n"
            + "            linkat.argtypes = [ctypes.c_int, ctypes.c_char_p, ctypes.c_int,\n"
            + "                               ctypes.c_char_p, ctypes.c_int]\n"
            + "            if linkat(-100, os.fsencode(src), -100, os.fsencode(dst), 0) == 0:\n"
            + "                return\n"
            + "            err = ctypes.get_errno()\n"
            + "        except Exception:\n"
            + "            err = 0\n"
            + "        # Same contract as the real call: an existing target is an error,\n"
            + "        # everything else falls back to a copy (EXDEV/EPERM/no linkat()).\n"
            + "        if err == errno.EEXIST:\n"
            + "            raise FileExistsError(err, os.strerror(err), dst)\n"
            + "        import shutil\n"
            + "        shutil.copyfile(src, dst, follow_symlinks=follow_symlinks)\n"
            + "        shutil.copystat(src, dst, follow_symlinks=follow_symlinks)\n"
            + "\n"
            + "    os.link = _invapp_link\n"
            + "PYCOMPAT\n"
            + "printf 'import invapp_android_compat\\n' > \"$SITE/invapp-android.pth\"\n"
            // $PREFIX/bin/litert-lm is a wrapper, not a symlink to the venv
            // script: the engine needs the GL stubs preloaded, and users invoke
            // `litert-lm` directly. Existing non-wrapper files are left alone.
            + "if [ -e \"$PREFIX/bin/litert-lm\" ] && [ ! -L \"$PREFIX/bin/litert-lm\" ] \\\n"
            + "   && ! grep -q 'generated by td-resource-litert-lm' \"$PREFIX/bin/litert-lm\" 2>/dev/null; then\n"
            + "  echo \"td-resource-litert-lm: $PREFIX/bin/litert-lm exists and is not ours — not clobbering\" >&2\n"
            + "else\n"
            + "  cat > \"$PREFIX/bin/litert-lm.new\" <<WRAP\n"
            + "#!/system/bin/sh\n"
            + "# generated by td-resource-litert-lm — preloads no-op Android GL stubs so\n"
            + "# the native engine (liblitert-lm.so) can be dlopen()ed. See --help.\n"
            + "GL_DIR=\"$GL_DIR\"\n"
            + "if [ -f \"\\$GL_DIR/libEGL.so\" ]; then\n"
            + "  LD_PRELOAD=\"\\$GL_DIR/libEGL.so:\\$GL_DIR/libGLESv2.so:\\$GL_DIR/libGLESv3.so\\${LD_PRELOAD:+:\\$LD_PRELOAD}\"\n"
            + "  export LD_PRELOAD\n"
            + "fi\n"
            + "exec \"$VENV/bin/litert-lm\" \"\\$@\"\n"
            + "WRAP\n"
            + "  chmod 0700 \"$PREFIX/bin/litert-lm.new\"\n"
            + "  mv -f \"$PREFIX/bin/litert-lm.new\" \"$PREFIX/bin/litert-lm\"\n"
            + "fi\n"
            // Prove the shim is live: the .pth only takes effect in a new
            // interpreter, so this check would catch a stale/ignored file.
            + "if ! \"$PY\" -c 'import os, sys; sys.exit(0 if hasattr(os, \"link\") else 1)' >/dev/null 2>&1; then\n"
            + "  echo \"warning: os.link shim inactive — 'litert-lm import' would fail\" >&2\n"
            + "fi\n"
            // Hard requirement: --help exercises the native engine import, so a
            // pass here means commands can actually run.
            + "if ! \"$PREFIX/bin/litert-lm\" --help >/dev/null 2>&1; then\n"
            + "  echo \"litert-lm CLI failed to start — output:\" >&2\n"
            + "  \"$PREFIX/bin/litert-lm\" --help 2>&1 | tail -20 >&2\n"
            + "  echo \"  if this names a GL/EGL symbol, the stubs in $GL_DIR are stale — reopen the app\" >&2\n"
            + "  exit 1\n"
            + "fi\n"
            + "echo \"OK: LiteRT-LM ready — no uv, no proot: the engine is the native Android wheel.\"\n"
            + "echo \"Chat one-shot (CPU):\"\n"
            + "echo \"  litert-lm run --from-huggingface-repo=litert-community/gemma-4-E4B-it-litert-lm gemma-4-E4B-it.litertlm --backend=cpu --prompt='What is 2+2?'\"\n"
            + "echo \"  (models download multi-GB — check free space; --backend=gpu is unsupported: no GL driver here)\"\n"
            + "echo \"Import a downloaded model (os.link shim installed):\"\n"
            + "echo \"  litert-lm import <file>.litertlm\"\n"
            + "echo \"Also: litert-lm run <model> (chat) | litert-lm serve <model> (OpenAI-style)\"\n";
    }

    /** Catalog lister. */
    @NonNull
    static String catalogBody() {
        return header(ID_CATALOG)
            + "echo \"InVxTermux resources (Ultra-inspired, no tmux):\"\n"
            + "for h in td-resource-linux td-proot-linux td-proot-nethunter td-resource-python td-resource-qemu td-resource-bun td-resource-ai td-resource-litert-lm; do\n"
            + "  if command -v \"$h\" >/dev/null 2>&1; then st=\"ready\"; else st=\"missing (reopen app)\"; fi\n"
            + "  printf '  %-24s %s\\n' \"$h\" \"$st\"\n"
            + "done\n"
            + "echo \"Usage: <helper> --help\"\n"
            + "echo \"Linux GUI: td-proot-linux --gui  (VNC 127.0.0.1:5902)\"\n"
            + "echo \"Kali GUI:  td-proot-nethunter setup && td-proot-nethunter  (VNC :5901)\"\n";
    }

    static void installBashCompletions(@NonNull String prefix) {
        File completionD = new File(prefix, "etc/bash_completion.d");
        if (!completionD.isDirectory() && !completionD.mkdirs()) {
            Logger.logWarn(LOG_TAG, "Could not create " + completionD);
            return;
        }
        String body = ""
            + "# invapp td-resource completions\n"
            + "_invapp_td_resource() {\n"
            + "  local cur=\"${COMP_WORDS[COMP_CWORD]}\"\n"
            + "  local cmds=\"td-resource td-resource-linux td-resource-python td-resource-qemu td-resource-bun td-resource-ai td-resource-litert-lm\"\n"
            + "  if [ \"$COMP_CWORD\" -eq 1 ]; then\n"
            + "    COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") )\n"
            + "    return\n"
            + "  fi\n"
            + "  case \"${COMP_WORDS[1]}\" in\n"
            + "    td-resource-linux) COMPREPLY=( $(compgen -W \"--run --reinstall --help\" -- \"$cur\") ) ;;\n"
            + "    td-resource-python) COMPREPLY=( $(compgen -W \"--venv --help\" -- \"$cur\") ) ;;\n"
            + "    td-resource-litert-lm) COMPREPLY=( $(compgen -W \"--reinstall --help\" -- \"$cur\") ) ;;\n"
            + "    *) COMPREPLY=( $(compgen -W \"--help\" -- \"$cur\") ) ;;\n"
            + "  esac\n"
            + "}\n"
            + "for _c in td-resource td-resource-linux td-resource-python td-resource-qemu td-resource-bun td-resource-ai td-resource-litert-lm; do\n"
            + "  complete -F _invapp_td_resource \"$_c\" 2>/dev/null || true\n"
            + "done\n"
            + "unset _c\n";
        File dest = new File(completionD, "invapp-td-resource.bash");
        try {
            File tmp = new File(dest.getAbsolutePath() + ".new");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            //noinspection OctalInteger
            Os.chmod(tmp.getAbsolutePath(), 0644);
            if (dest.exists() && !dest.delete()) {
                try {
                    Os.remove(dest.getAbsolutePath());
                } catch (Exception e) {
                    Logger.logWarn(LOG_TAG, "Could not replace " + dest + ": " + e.getMessage());
                }
            }
            if (!tmp.renameTo(dest)) {
                Logger.logWarn(LOG_TAG, "Could not install " + dest);
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Completion install failed: " + e.getMessage());
        }
    }

    private static boolean writeExec(@NonNull File dest, @NonNull String contents) {
        try {
            File parent = dest.getParentFile();
            if (parent != null && !parent.isDirectory()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            File tmp = new File(dest.getAbsolutePath() + ".new");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(contents.getBytes(StandardCharsets.UTF_8));
            }
            //noinspection OctalInteger
            Os.chmod(tmp.getAbsolutePath(), 0700);
            if (dest.exists() && !dest.delete()) {
                try {
                    Os.remove(dest.getAbsolutePath());
                } catch (Exception e) {
                    Logger.logWarn(LOG_TAG, "replace " + dest + ": " + e.getMessage());
                }
            }
            if (!tmp.renameTo(dest)) {
                Logger.logWarn(LOG_TAG, "Could not install " + dest);
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return false;
            }
            return true;
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "write " + dest + ": " + e.getMessage());
            return false;
        }
    }
}
