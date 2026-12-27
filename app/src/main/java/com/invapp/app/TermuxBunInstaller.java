package com.invapp.app;

import android.content.Context;
import android.system.Os;

import androidx.annotation.NonNull;

import com.invapp.BuildConfig;
import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxConstants;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Installs the official Android Bun binary and a single {@code $PREFIX/bin/bun}
 * wrapper.
 *
 * <p>Real binary lives at {@code $PREFIX/libexec/bun}. The {@code bin/bun}
 * wrapper drops a bare path-redirector-only preload and instead loads
 * {@code libinvapp-bun-seccomp.so} (+ redirector for {@code #!/usr/bin/env}
 * shebang rewrite so bunx/package bins work). Sets OPENSSL + Android
 * {@code --os}/{@code --cpu} install filters.
 *
 * <p>Uses oven-sh {@code bun-linux-*-android.zip} (Bionic PIE), not glibc Linux
 * builds.
 */
public final class TermuxBunInstaller {

    private static final String LOG_TAG = "TermuxBunInstaller";

    /**
     * APK-bundled Bun pin from {@code app/bun-versions.json} via
     * {@link BuildConfig#BUNDLED_BUN_VERSION} (FEAT-006b).
     */
    public static final String BUNDLED_BUN_VERSION = BuildConfig.BUNDLED_BUN_VERSION;

    private static final String LIBEXEC_REL = "libexec/bun";

    private TermuxBunInstaller() {}

    /**
     * Extract bundled Bun into the Termux prefix when missing or outdated.
     * Safe to call on every app start; refreshes wrappers even when current.
     */
    public static void installIfNeeded(@NonNull Context context) {
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!binDir.isDirectory()) {
            Logger.logWarn(LOG_TAG, "Prefix bin missing; skip Bun install");
            return;
        }

        File libexecDir = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, "libexec");
        File bunReal = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, LIBEXEC_REL);
        File stamp = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH,
            "var/lib/invapp/bun.version");

        boolean realOk = bunReal.isFile() && bunReal.canExecute()
            && isAndroidBunBinary(bunReal);
        if (realOk && stamp.isFile()) {
            try {
                if (BUNDLED_BUN_VERSION.equals(readStamp(stamp))) {
                    installShellHelpers(context);
                    installOpencodeShimFromAssets(context);
                    installLitertGlStubsFromAssets(context);
                    ensureWorkspaceDirs();
                    return;
                }
            } catch (Exception ignored) {
                // Reinstall below.
            }
        }

        if (bunReal.isFile() && !isAndroidBunBinary(bunReal)) {
            Logger.logWarn(LOG_TAG,
                "Replacing non-Android Bun at " + bunReal
                    + " (curl|bash glibc builds → required file not found / SIGSYS 31)");
        }

        byte[] zipBytes;
        try {
            zipBytes = loadZipBytes();
        } catch (UnsatisfiedLinkError e) {
            Logger.logWarn(LOG_TAG, "libinvapp-bun not loaded: " + e.getMessage());
            return;
        }
        if (zipBytes == null || zipBytes.length == 0) {
            Logger.logInfo(LOG_TAG,
                "No bundled Bun for this ABI (need aarch64 or x86_64)");
            return;
        }

        try {
            if (!libexecDir.exists() && !libexecDir.mkdirs()) {
                Logger.logWarn(LOG_TAG, "Could not create " + libexecDir);
            }

            File staging = new File(libexecDir, "bun.new");
            if (staging.exists() && !staging.delete()) {
                Logger.logWarn(LOG_TAG, "Could not delete old staging bun");
            }

            boolean extracted = false;
            try (ZipInputStream zip = new ZipInputStream(
                    new ByteArrayInputStream(zipBytes))) {
                ZipEntry entry;
                byte[] buffer = new byte[8192];
                while ((entry = zip.getNextEntry()) != null) {
                    String name = entry.getName();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    if (!name.endsWith("/bun") && !name.equals("bun")) {
                        continue;
                    }
                    try (FileOutputStream out = new FileOutputStream(staging)) {
                        int n;
                        while ((n = zip.read(buffer)) != -1) {
                            out.write(buffer, 0, n);
                        }
                    }
                    extracted = true;
                    break;
                }
            }

            if (!extracted || !staging.isFile()) {
                Logger.logError(LOG_TAG, "Bun binary not found inside bundled zip");
                //noinspection ResultOfMethodCallIgnored
                staging.delete();
                return;
            }

            //noinspection OctalInteger
            Os.chmod(staging.getAbsolutePath(), 0700);
            if (bunReal.exists() && !bunReal.delete()) {
                Logger.logWarn(LOG_TAG, "Could not replace existing libexec bun");
            }
            if (!staging.renameTo(bunReal)) {
                throw new RuntimeException("Failed to move bun into libexec");
            }

            // Remove legacy ELF that used to live at $PREFIX/bin/bun.
            File legacyBin = new File(binDir, "bun");
            if (legacyBin.isFile() && isAndroidBunBinary(legacyBin)) {
                //noinspection ResultOfMethodCallIgnored
                legacyBin.delete();
            }

            File stampDir = stamp.getParentFile();
            if (stampDir != null && !stampDir.exists() && !stampDir.mkdirs()) {
                Logger.logWarn(LOG_TAG, "Could not create stamp directory");
            }
            try (FileOutputStream out = new FileOutputStream(stamp)) {
                out.write(BUNDLED_BUN_VERSION.getBytes(
                    java.nio.charset.StandardCharsets.UTF_8));
            }

            Logger.logInfo(LOG_TAG,
                "Installed Bun " + BUNDLED_BUN_VERSION + " → " + bunReal);

            ensureWorkspaceDirs();
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Bun install failed", e);
        }

        installShellHelpers(context);
        installOpencodeShimFromAssets(context);
        installLitertGlStubsFromAssets(context);
    }

    /**
     * Ships a prebuilt glibc {@code LD_PRELOAD} shim so OpenCode can resolve DNS
     * without {@code gcc-glibc}. Stock glibc hardcodes {@code /data/data/com.termux}
     * paths; the shim intercepts {@code gethostbyname2}/{@code getaddrinfo} and
     * queries 8.8.8.8 directly (and-code instead uses musl OpenCode under proot).
     */
    private static void installOpencodeShimFromAssets(@NonNull Context context) {
        String abi = android.os.Build.SUPPORTED_ABIS.length > 0
            ? android.os.Build.SUPPORTED_ABIS[0] : "";
        String asset;
        if ("arm64-v8a".equals(abi) || "aarch64".equals(abi)) {
            asset = "opencode/libinvapp-opencode-shim-aarch64.so";
        } else if ("x86_64".equals(abi)) {
            // Built on demand via opencode-setup when gcc-glibc is present.
            return;
        } else {
            return;
        }
        File libDir = new File(TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH);
        File dest = new File(libDir, "libinvapp-opencode-shim.so");
        try {
            if (!libDir.exists() && !libDir.mkdirs()) {
                Logger.logWarn(LOG_TAG, "Could not create " + libDir);
                return;
            }
            try (java.io.InputStream in = context.getAssets().open(asset);
                 FileOutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            }
            //noinspection OctalInteger
            Os.chmod(dest.getAbsolutePath(), 0755);
            Logger.logInfo(LOG_TAG, "Installed OpenCode DNS shim → " + dest);
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "OpenCode shim asset install failed: " + e.getMessage());
        }
    }

    /**
     * Ships no-op EGL/GLES stubs so the LiteRT-LM native engine can be loaded.
     *
     * <p>{@code litert-lm-api} (every Android wheel, 0.14 → 0.18) links
     * {@code libGLESv2.so}, {@code libEGL.so} and {@code libGLESv3.so}. The
     * system {@code libGLESv3.so} has an undefined reference to
     * {@code android::egl_get_connection()}, a <em>vendor</em> libEGL symbol an
     * app process cannot resolve, so {@code dlopen()} of the engine dies with
     * {@code cannot locate symbol "_ZN7android18egl_get_connectionEv"}. The CPU
     * backend never calls GL, so stubs with the system SONAMEs resolve the
     * engine's references and the loader stops pulling in the graphics stack.
     *
     * <p>Installed to {@code $PREFIX/lib/litert-lm-gl/} (never
     * {@code $PREFIX/lib}, where every process would see them) and preloaded by
     * the {@code litert-lm} wrapper only.
     */
    private static void installLitertGlStubsFromAssets(@NonNull Context context) {
        String abi = android.os.Build.SUPPORTED_ABIS.length > 0
            ? android.os.Build.SUPPORTED_ABIS[0] : "";
        String assetDir;
        if ("arm64-v8a".equals(abi) || "aarch64".equals(abi)) {
            assetDir = "arm64-v8a";
        } else if ("x86_64".equals(abi)) {
            assetDir = "x86_64";
        } else {
            return; // 32-bit ABIs have no litert-lm-api wheel.
        }
        File destDir = new File(TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH,
            "litert-lm-gl");
        for (String soname : new String[] {"libEGL.so", "libGLESv2.so", "libGLESv3.so"}) {
            File dest = new File(destDir, soname);
            if (!ShellLibraryInstaller.writeAssetToFile(
                    context, "litert-lm-gl/" + assetDir + "/" + soname, dest, 0644)) {
                Logger.logWarn(LOG_TAG, "LiteRT-LM GL stub install failed: " + soname);
            }
        }
    }

    private static void ensureWorkspaceDirs() {
        ensureDir(new File(TermuxConstants.TERMUX_HOME_DIR_PATH,
            ".bun/install/cache"));
        ensureDir(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".bun/bin"));
        ensureDir(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cache"));
        ensureDir(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".npm"));
        ensureDir(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, "repos"));
    }

    /**
     * Writes {@code $PREFIX/bin/bun} and {@code bunx} wrappers. No per-package
     * helpers — all CLIs go through the single shim.
     */
    private static void installShellHelpers(@NonNull Context context) {
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!binDir.isDirectory()) {
            return;
        }
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        String bash = prefix + "/bin/bash";

        // Drop obsolete per-package helper if present from earlier builds.
        File oldCreateExpo = new File(binDir, "create-expo");
        if (oldCreateExpo.isFile()) {
            //noinspection ResultOfMethodCallIgnored
            oldCreateExpo.delete();
        }

        // bun wrapper is now shared with the container: assets/invapp/bin/bun.
        // It sources env.sh (PREFIX/HOME/etc.), loads the seccomp + redirector
        // shims only when present (device), and forces Android --os/--cpu. On the
        // device the portable #!@BASH@ shebang is resolved here to the app's bash,
        // identical to the previous "#!" + bash inline form. The real binary is
        // unchanged ($PREFIX/libexec/bun).
        writeExec(new File(binDir, "bun"),
                assetWithBashShebang(context, "invapp/bin/bun", bash));

        // bunx must run package bins under Bun. Stock `bun x` execs the bin
        // shebang (#!/usr/bin/env node); without node that exits 127 and often
        // prints nothing — the "silent fail" users hit for create-vite / serve.
        writeExec(new File(binDir, "bunx"),
                assetWithBashShebang(context, "invapp/bin/bunx", bash));

        // Provide `node` → bun when nodejs package is not installed so
        // #!/usr/bin/env node scripts (npm bins, bunx children) actually run.
        ensureNodeBunShim(context, binDir, bash);

        // Relocate ELF proot → libexec/proot-bin and seed fork-safe wrapper so
        // proot-distro / pd / td-resource-linux do not ENOENT guest bash under
        // the path redirector.
        ensureProotWrapper(context, bash);

        writeExec(new File(binDir, "bun-doctor"),
                assetWithBashShebang(context, "invapp/bin/bun-doctor", bash));
        writeExec(new File(binDir, "bun-version"),
                assetWithBashShebang(context, "invapp/bin/bun-version", bash));
        writeExec(new File(binDir, "bun-upgrade"),
                assetWithBashShebang(context, "invapp/bin/bun-upgrade", bash));

        // OpenCode native TUI bootstrap (optional AI CLI → Preview).
        // Do NOT bun-install opencode-ai: bare libexec/bun hits SIGSYS (seccomp),
        // and bun's global bin is a JS stub that demands postinstall. Fetch the
        // official opencode-native linux-gnu tarball (server + Rust TUI) from
        // anomalyco/opencode cli-rs releases, then wrap with ld-linux.
        // Version resolves live via GitHub cli-rs-v* tags (fallback 0.1.0-preview.8);
        // OPENCODE_VERSION / --version pin the native client, not OpenCode 2.x.
        // glibc lives in glibc-repo (not tur-repo); trusted=yes for apt-key flakes.
        writeExec(new File(binDir, "opencode-setup"),
                assetWithBashShebang(context, "invapp/bin/opencode-setup", bash));

        // Fast path: rebuild DNS shim + seed resolv/CA without re-downloading OpenCode.
        writeExec(new File(binDir, "opencode-fix-net"),
                assetWithBashShebang(context, "invapp/bin/opencode-fix-net", bash));

        // OpenJDK 17 via pkg (FEAT-013c: shared assets). Not embedded in the APK
        // (~96 MiB deb/arch). Device path uses recover/repack; container path is
        // plain `pkg install openjdk-17` (see assets + docker/README.md).
        writeExec(new File(binDir, "td-jdk-setup"),
                assetWithBashShebang(context, "invapp/bin/td-jdk-setup", bash));
        writeExec(new File(binDir, "invapp-openjdk-recover"),
                assetWithBashShebang(context, "invapp/bin/invapp-openjdk-recover", bash));
        writeExec(new File(binDir, "invapp-openjdk-repack-install"),
                assetWithBashShebang(context, "invapp/bin/invapp-openjdk-repack-install", bash));
        writeExec(new File(binDir, "jdk-doctor"),
                assetWithBashShebang(context, "invapp/bin/jdk-doctor", bash));

        // ivx-fix-dpkg-scripts (+ invapp- alias) seeded by IvxConfigureInstaller.

        // Bundled OpenCode server helper (default 127.0.0.1:4000).
        // Replaces legacy opencode-v2-server; td-ai is a thin alias.
        // See assets/invapp/bin/opencode-server + docs/ai.md.
        writeExec(new File(binDir, "opencode-server"),
                assetWithBashShebang(context, "invapp/bin/opencode-server", bash));
        writeExec(new File(binDir, "td-ai"),
                assetWithBashShebang(context, "invapp/bin/td-ai", bash));
        writeExec(new File(binDir, "td-ai-stop"),
                assetWithBashShebang(context, "invapp/bin/td-ai-stop", bash));
        // Drop broken upstream-style shims that point at ~/.opencode/bin.
        for (String legacy : new String[] {
            "opencode-v2", "opencode-v2-server"
        }) {
            File stale = new File(binDir, legacy);
            if (stale.exists() && !stale.delete()) {
                // best-effort; opencode-server also removes these on start
            }
            File bunStale = new File(new File(home, ".bun/bin"), legacy);
            if (bunStale.exists()) {
                //noinspection ResultOfMethodCallIgnored
                bunStale.delete();
            }
        }

        // Grok Build (static musl agent-host + /sdcard/.grokdns DNS patch).
        // Never curl|bash the stock installer alone — DNS stays broken on Termux.
        // cursor-agent-setup remains a deprecated shim → grok-setup.
        writeExec(new File(binDir, "grok-setup"),
                assetWithBashShebang(context, "invapp/bin/grok-setup", bash));
        writeExec(new File(binDir, "cursor-agent-setup"),
                assetWithBashShebang(context, "invapp/bin/cursor-agent-setup", bash));

        writeExec(new File(binDir, "td-agent-worker"),
                assetWithBashShebang(context, "invapp/bin/td-agent-worker", bash));

        writeExec(new File(binDir, "td-upgrade"),
                assetWithBashShebang(context, "invapp/bin/td-upgrade", bash));

        // Dev-server helper: clear errors + Preview/LAN hints before bun run.
        // Shared with the container via invapp/bin/td-dev; branches UX on
        // INVAPP_ON_DEVICE (env.sh) so phones show the drawer/Preview path and
        // containers show the docker host path from a single asset.
        writeExec(new File(binDir, "td-dev"),
                assetWithBashShebang(context, "invapp/bin/td-dev", bash));
        // PC ↔ phone: fetch + ff-only pull every ~/repos git tree (widget + bar).
        writeExec(new File(binDir, "td-sync"),
                assetWithBashShebang(context, "invapp/bin/td-sync", bash));

        // Optional Kali NetHunter via Termux udocker + TigerVNC (device-only).
        // `td-udocker-setup` pulls/creates; `td-nethunter-setup` adds the desktop;
        // `td-nethunter` starts VNC on 127.0.0.1:5901 for AVNC/KeX (no noVNC).
        writeExec(new File(binDir, "td-udocker-setup"),
                assetWithBashShebang(context, "invapp/bin/td-udocker-setup", bash));
        writeExec(new File(binDir, "td-udocker"),
                assetWithBashShebang(context, "invapp/bin/td-udocker", bash));
        writeExec(new File(binDir, "td-nethunter-setup"),
                assetWithBashShebang(context, "invapp/bin/td-nethunter-setup", bash));
        writeExec(new File(binDir, "td-nethunter"),
                assetWithBashShebang(context, "invapp/bin/td-nethunter", bash));
        writeExec(new File(binDir, "td-nethunter-debug"),
                assetWithBashShebang(context, "invapp/bin/td-nethunter-debug", bash));
        // Alias → td-udocker (kept for muscle memory after proot-distro → udocker).
        writeExec(new File(binDir, "td-guest"),
                assetWithBashShebang(context, "invapp/bin/td-guest", bash));
        // Friendly entry points: Ubuntu/Debian (+ optional VNC :5902) and Kali
        // NetHunter (kali.download — not `pd install kali*`).
        writeExec(new File(binDir, "td-proot-linux"),
                assetWithBashShebang(context, "invapp/bin/td-proot-linux", bash));
        writeExec(new File(binDir, "td-proot-nethunter"),
                assetWithBashShebang(context, "invapp/bin/td-proot-nethunter", bash));

        // Vite golden-path scaffold under ~/repos (FEAT-013c: shared assets).
        // pwa / pwa-react overlay vite-plugin-pwa; offline create-vite cache
        // under $PREFIX/var/td-cache. UX hints branch on INVAPP_ON_DEVICE.
        File libexecDir = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, "libexec");
        ensureDir(libexecDir);
        // PWA helper is JS (no #!@BASH@); seed executable bytes from the shared asset.
        ShellLibraryInstaller.writeAssetToFile(context,
                "invapp/libexec/invapp-vite-pwa.mjs",
                new File(libexecDir, "invapp-vite-pwa.mjs"),
                0700);
        writeExec(new File(binDir, "td-scaffold"),
                assetWithBashShebang(context, "invapp/bin/td-scaffold", bash));
        writeExec(new File(binDir, "td-clone"),
                assetWithBashShebang(context, "invapp/bin/td-clone", bash));

        // KeepAliveService: applicationId ≠ Java package — FQCN via
        // @KEEPALIVE_COMPONENT@ (substituted in assetWithBashShebang).
        writeExec(new File(binDir, "termux-api-start"),
                assetWithBashShebang(context, "invapp/bin/termux-api-start", bash));
        writeExec(new File(binDir, "termux-api-stop"),
                assetWithBashShebang(context, "invapp/bin/termux-api-stop", bash));

        // MediaProjection screenshot + OCR (FEAT-013c: shared assets).
        // Container seed stubs via INVAPP_ON_DEVICE → td-android-only.
        writeExec(new File(binDir, "termux-screenshot"),
                assetWithBashShebang(context, "invapp/bin/termux-screenshot", bash));
        writeExec(new File(binDir, "td-screen-ocr"),
                assetWithBashShebang(context, "invapp/bin/td-screen-ocr", bash));

        // PostgreSQL / Kilo / Cline helpers (Phase 38: shared invapp/bin assets).
        // Previously seeded from top-level APK assets by ShellLibraryInstaller.
        writeExec(new File(binDir, "td-pg"),
                assetWithBashShebang(context, "invapp/bin/td-pg", bash));
        writeExec(new File(binDir, "td-kilo-setup"),
                assetWithBashShebang(context, "invapp/bin/td-kilo-setup", bash));
        writeExec(new File(binDir, "kilo"),
                assetWithBashShebang(context, "invapp/bin/kilo", bash));
        writeExec(new File(binDir, "td-cline-setup"),
                assetWithBashShebang(context, "invapp/bin/td-cline-setup", bash));
        writeExec(new File(binDir, "cline"),
                assetWithBashShebang(context, "invapp/bin/cline", bash));

        installBashCompletions(prefix);
        ensureWorkspaceDirs();
        repairPrefixBinPermissions();
    }

    /**
     * Installs {@code $PREFIX/etc/profile.d/invapp-completions.sh} and static
     * completers under {@code $PREFIX/etc/bash_completion.d/}. Does not touch
     * {@code ~/.bashrc}. Open a new session after install.
     */
    static void installBashCompletions(@NonNull String prefix) {
        File profileD = new File(prefix, "etc/profile.d");
        File completionD = new File(prefix, "etc/bash_completion.d");
        ensureDir(profileD);
        ensureDir(completionD);

        String hook = ""
            + "# invapp-completions — sourced by login shells via profile.d\n"
            + "[ -n \"${BASH_VERSION-}\" ] || return 0\n"
            + "shopt -q progcomp 2>/dev/null || shopt -s progcomp 2>/dev/null || true\n"
            + "if [ -f \"$PREFIX/share/bash-completion/bash_completion\" ]; then\n"
            + "  # shellcheck source=/dev/null\n"
            + "  . \"$PREFIX/share/bash-completion/bash_completion\"\n"
            + "elif [ -f \"$PREFIX/etc/bash_completion\" ]; then\n"
            + "  # shellcheck source=/dev/null\n"
            + "  . \"$PREFIX/etc/bash_completion\"\n"
            + "fi\n"
            + "for _invapp_comp in \"$PREFIX/etc/bash_completion.d\"/*.bash \"$PREFIX/etc/bash_completion.d\"/*.sh; do\n"
            + "  [ -f \"$_invapp_comp\" ] || continue\n"
            + "  # shellcheck source=/dev/null\n"
            + "  . \"$_invapp_comp\"\n"
            + "done\n"
            + "unset _invapp_comp\n";
        writeTextFile(new File(profileD, "invapp-completions.sh"), hook);

        writeTextFile(new File(completionD, "invapp-bun.bash"), bunCompletionScript());
        writeTextFile(new File(completionD, "invapp-pkg.bash"), pkgCompletionScript());
        writeTextFile(new File(completionD, "invapp-npm.bash"), npmCompletionScript());
        writeTextFile(new File(completionD, "invapp-gh.bash"), ghCompletionScript());
        writeTextFile(new File(completionD, "invapp-git.bash"), gitCompletionScript());
    }

    @NonNull
    static String bunCompletionScript() {
        return ""
            + "# invapp bun completions (subset; regenerate with: bun completions bash)\n"
            + "_invapp_bun() {\n"
            + "  local cur=\"${COMP_WORDS[COMP_CWORD]}\"\n"
            + "  local cmds=\"run test install i add remove rm update create x exec init help --version --help\"\n"
            + "  if [ \"$COMP_CWORD\" -eq 1 ]; then\n"
            + "    COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") )\n"
            + "    return\n"
            + "  fi\n"
            + "  case \"${COMP_WORDS[1]}\" in\n"
            + "    run|test|x|exec) COMPREPLY=( $(compgen -f -- \"$cur\") ) ;;\n"
            + "    *) COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") ) ;;\n"
            + "  esac\n"
            + "}\n"
            + "complete -F _invapp_bun bun 2>/dev/null || true\n"
            + "complete -F _invapp_bun bunx 2>/dev/null || true\n";
    }

    @NonNull
    static String pkgCompletionScript() {
        return ""
            + "# invapp pkg completions\n"
            + "_invapp_pkg() {\n"
            + "  local cur=\"${COMP_WORDS[COMP_CWORD]}\"\n"
            + "  local cmds=\"install uninstall reinstall search list files show upgrade update clean hold unhold help\"\n"
            + "  if [ \"$COMP_CWORD\" -eq 1 ]; then\n"
            + "    COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") )\n"
            + "    return\n"
            + "  fi\n"
            + "  case \"${COMP_WORDS[1]}\" in\n"
            + "    install|uninstall|reinstall|search|files|show|hold|unhold)\n"
            + "      if command -v apt-cache >/dev/null 2>&1; then\n"
            + "        COMPREPLY=( $(apt-cache --no-generate pkgnames \"$cur\" 2>/dev/null) )\n"
            + "      else\n"
            + "        COMPREPLY=( $(compgen -W \"\" -- \"$cur\") )\n"
            + "      fi\n"
            + "      ;;\n"
            + "    *) COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") ) ;;\n"
            + "  esac\n"
            + "}\n"
            + "complete -F _invapp_pkg pkg 2>/dev/null || true\n";
    }

    @NonNull
    static String npmCompletionScript() {
        return ""
            + "# invapp npm completions (works with real npm or node shim)\n"
            + "_invapp_npm() {\n"
            + "  local cur=\"${COMP_WORDS[COMP_CWORD]}\"\n"
            + "  local cmds=\"install i uninstall remove rm run test start build publish pack link unlink outdated audit doctor help\"\n"
            + "  if [ \"$COMP_CWORD\" -eq 1 ]; then\n"
            + "    COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") )\n"
            + "    return\n"
            + "  fi\n"
            + "  case \"${COMP_WORDS[1]}\" in\n"
            + "    run|start|test|build) COMPREPLY=( $(compgen -f -- \"$cur\") ) ;;\n"
            + "    *) COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") ) ;;\n"
            + "  esac\n"
            + "}\n"
            + "complete -F _invapp_npm npm 2>/dev/null || true\n"
            + "complete -F _invapp_npm npx 2>/dev/null || true\n";
    }

    @NonNull
    static String ghCompletionScript() {
        return ""
            + "# invapp gh completions — prefer upstream when available\n"
            + "if command -v gh >/dev/null 2>&1; then\n"
            + "  if ! complete -p gh >/dev/null 2>&1; then\n"
            + "    eval \"$(gh completion -s bash 2>/dev/null)\" || true\n"
            + "  fi\n"
            + "fi\n"
            + "if ! complete -p gh >/dev/null 2>&1; then\n"
            + "  _invapp_gh() {\n"
            + "    local cur=\"${COMP_WORDS[COMP_CWORD]}\"\n"
            + "    local cmds=\"auth repo pr issue release gist api browse config help\"\n"
            + "    if [ \"$COMP_CWORD\" -eq 1 ]; then\n"
            + "      COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") )\n"
            + "    fi\n"
            + "  }\n"
            + "  complete -F _invapp_gh gh 2>/dev/null || true\n"
            + "fi\n";
    }

    @NonNull
    static String gitCompletionScript() {
        return ""
            + "# invapp git stub — skip if bash-completion already registered git\n"
            + "if complete -p git >/dev/null 2>&1; then\n"
            + "  return 0 2>/dev/null || true\n"
            + "fi\n"
            + "_invapp_git() {\n"
            + "  local cur=\"${COMP_WORDS[COMP_CWORD]}\"\n"
            + "  local cmds=\"status add commit push pull clone fetch checkout branch merge rebase log diff stash remote init help\"\n"
            + "  if [ \"$COMP_CWORD\" -eq 1 ]; then\n"
            + "    COMPREPLY=( $(compgen -W \"$cmds\" -- \"$cur\") )\n"
            + "    return\n"
            + "  fi\n"
            + "  COMPREPLY=( $(compgen -f -- \"$cur\") )\n"
            + "}\n"
            + "complete -F _invapp_git git 2>/dev/null || true\n";
    }

    private static void writeTextFile(@NonNull File dest, @NonNull String contents) {
        try {
            File parent = dest.getParentFile();
            if (parent != null) {
                ensureDir(parent);
            }
            File tmp = new File(dest.getAbsolutePath() + ".new");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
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
            Logger.logWarn(LOG_TAG, "Text install failed for " + dest + ": " + e.getMessage());
        }
    }

    /**
     * If {@code node} is missing (or is our previous shim), install a tiny
     * wrapper that execs Bun. Leaves a real {@code nodejs} package binary alone.
     */
    private static void ensureNodeBunShim(@NonNull Context context, @NonNull File binDir,
                                         @NonNull String bash) {
        File node = new File(binDir, "node");
        if (node.isFile() && !isInvappNodeShim(node)) {
            return;
        }
        // Content is shared with the container seed (assets/invapp/bin/node) so
        // the shim text lives in one place. The container ships real nodejs-lts
        // and seed.sh skips it, so this only lands on device when no real
        // nodejs package is present. isInvappNodeShim guards real node above.
        writeExec(node, assetWithBashShebang(context, "invapp/bin/node", bash));
    }

    private static boolean isInvappNodeShim(@NonNull File node) {
        try (FileInputStream in = new FileInputStream(node)) {
            byte[] buf = new byte[256];
            int n = in.read(buf);
            if (n <= 0) {
                return false;
            }
            String head = new String(buf, 0, n, java.nio.charset.StandardCharsets.UTF_8);
            return head.contains("invapp-bun-node-shim");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Relocate a freshly unpacked proot ELF and restore the fork-safe wrapper.
     * Safe to call on every session start; does not reinstall Bun.
     */
    public static void rewrapProotIfNeeded(@NonNull Context context) {
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!binDir.isDirectory()) {
            return;
        }
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        ensureProotWrapper(context, prefix + "/bin/bash");
    }

    /**
     * Keep a fork-safe {@code $PREFIX/bin/proot} wrapper in front of the Termux
     * ELF. Stock {@code proot} under the path redirector fails guest
     * {@code execve("/usr/bin/bash")} for proot-distro and friends.
     *
     * <p>On each seed: if {@code bin/proot} is an ELF (fresh {@code pkg install}),
     * move it to {@code libexec/proot-bin}; symlink host-only deps
     * ({@code libtalloc}, {@code libandroid-shmem}, …) into
     * {@code libexec/proot-libs} (narrow LD_LIBRARY_PATH for the host ELF);
     * rewrite the wrapper at {@code libexec/invapp-proot-wrapper}. The
     * {@code bin/proot} wrapper is installed only when a real ELF exists, so
     * {@code pd} can still {@code pkg install proot}.
     */
    private static void ensureProotWrapper(@NonNull Context context, @NonNull String bash) {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        File binProot = new File(prefix, "bin/proot");
        File libexecDir = new File(prefix, "libexec");
        File realProot = new File(libexecDir, "proot-bin");
        File wrapperTemplate = new File(libexecDir, "invapp-proot-wrapper");
        ensureDir(libexecDir);
        ensureProotLibs(prefix);

        relocateProotElfIfNeeded(binProot, realProot, prefix);

        String wrapper = assetWithBashShebang(context, "invapp/bin/proot", bash);
        writeExec(wrapperTemplate, wrapper);
        if (hasRealProotElf(realProot)) {
            writeExec(binProot, wrapper);
        } else {
            removeProotStubIfNoElf(binProot, realProot);
        }
    }

    /**
     * If {@code bin/proot} is an ELF, move it to {@code libexec/proot-bin}.
     * When the real ELF is still missing, copy from known package locations.
     *
     * @return {@code true} when {@code realProot} is an ELF afterwards
     */
    static boolean relocateProotElfIfNeeded(@NonNull File binProot, @NonNull File realProot,
            @NonNull String prefix) {
        if (binProot.isFile() && isElfFile(binProot)) {
            if (!moveOrCopyFile(binProot, realProot)) {
                Logger.logWarn(LOG_TAG, "Could not relocate proot ELF to " + realProot);
            }
        } else if (!hasRealProotElf(realProot)) {
            File[] candidates = {
                new File(prefix, "libexec/proot/proot"),
                new File(prefix, "lib/proot/proot"),
            };
            for (File c : candidates) {
                if (c.isFile() && isElfFile(c) && copyFile(c, realProot)) {
                    break;
                }
            }
        }
        return hasRealProotElf(realProot);
    }

    static boolean hasRealProotElf(@NonNull File realProot) {
        return realProot.isFile() && isElfFile(realProot);
    }

    /**
     * Drop a seeded wrapper that has no ELF so {@code command -v proot} is
     * false until {@code pkg install proot}.
     */
    static boolean removeProotStubIfNoElf(@NonNull File binProot, @NonNull File realProot) {
        if (hasRealProotElf(realProot) || !binProot.isFile()) {
            return false;
        }
        if (isElfFile(binProot)) {
            return false;
        }
        if (!isInvappProotWrapper(binProot)) {
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        return binProot.delete();
    }

    static boolean isInvappProotWrapper(@NonNull File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[512];
            int n = in.read(buf);
            if (n <= 0) {
                return false;
            }
            String head = new String(buf, 0, n, java.nio.charset.StandardCharsets.UTF_8);
            return head.contains("INVAPP_PROOT_WRAPPER=1");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Stage host-only shared libs for {@code proot-bin} without putting full
     * {@code $PREFIX/lib} on {@code LD_LIBRARY_PATH} (that breaks guest glibc).
     */
    private static void ensureProotLibs(@NonNull String prefix) {
        File libDir = new File(prefix, "lib");
        File prootLibs = new File(prefix, "libexec/proot-libs");
        ensureDir(prootLibs);
        if (!libDir.isDirectory()) {
            return;
        }
        // Host tar under `proot --link2symlink tar` (rootfs extract).
        final String[] prefixes = {
            "libtalloc.so",
            "libandroid-shmem.so",
            "libandroid-support.so",
            "libandroid-glob.so",
            "libacl.so",
        };
        File[] matches = libDir.listFiles((dir, name) -> {
            for (String p : prefixes) {
                if (name.equals(p) || name.startsWith(p + ".")) {
                    return true;
                }
            }
            // Also accept libtalloc.so.2 style where prefix already includes .so
            for (String p : prefixes) {
                if (name.startsWith(p)) {
                    return true;
                }
            }
            return false;
        });
        if (matches == null) {
            return;
        }
        for (File src : matches) {
            if (!src.exists()) {
                continue;
            }
            File dest = new File(prootLibs, src.getName());
            // Refresh every seed so pkg upgrades are picked up.
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            try {
                Os.symlink(src.getAbsolutePath(), dest.getAbsolutePath());
            } catch (Exception e) {
                if (!copyFile(src, dest)) {
                    Logger.logWarn(LOG_TAG, "proot-libs: could not stage " + src.getName());
                }
            }
        }
    }

    private static boolean isElfFile(@NonNull File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] magic = new byte[4];
            int n = in.read(magic);
            return n == 4
                && magic[0] == 0x7f
                && magic[1] == 'E'
                && magic[2] == 'L'
                && magic[3] == 'F';
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean moveOrCopyFile(@NonNull File from, @NonNull File to) {
        if (from.equals(to)) {
            return true;
        }
        //noinspection ResultOfMethodCallIgnored
        to.delete();
        if (from.renameTo(to)) {
            return true;
        }
        if (!copyFile(from, to)) {
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        from.delete();
        return true;
    }

    private static boolean copyFile(@NonNull File from, @NonNull File to) {
        try (FileInputStream in = new FileInputStream(from);
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            try {
                //noinspection OctalInteger
                Os.chmod(to.getAbsolutePath(), 0700);
            } catch (Exception ignored) {
            }
            return true;
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "copy " + from + " → " + to + ": " + e.getMessage());
            //noinspection ResultOfMethodCallIgnored
            to.delete();
            return false;
        }
    }

    /**
     * Some package files land without the execute bit (dpkg extract / noexec
     * quirks). {@code npm doctor} flags these; fix known PREFIX/bin entries.
     */
    private static void repairPrefixBinPermissions() {
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!binDir.isDirectory()) {
            return;
        }
        String[] names = {
            "am.termuxam", "ksu", "am", "login", "apt", "apt-get", "dpkg",
            "bun", "bunx", "node", "proot", "td-ai", "td-ai-stop", "opencode-server", "td-dev",
            "td-udocker-setup", "td-udocker", "td-guest",
            "td-nethunter-setup", "td-nethunter", "td-nethunter-debug",
            "td-proot-linux", "td-proot-nethunter",
            "td-scaffold", "td-clone",
            "td-jdk-setup", "invapp-openjdk-recover", "invapp-openjdk-repack-install",
            "jdk-doctor",
            "td-screen-ocr", "termux-screenshot", "termux-api-start", "termux-api-stop",
            "td-pg", "td-kilo-setup", "kilo", "kilocode", "td-cline-setup", "cline",
            "opencode-setup", "opencode-fix-net", "opencode", "opencode-cli",
            "opencode-native", "bun-doctor",
            "bun-version", "bun-upgrade",
            "td-resource", "td-resource-linux", "td-resource-python",
            "td-resource-qemu", "td-resource-bun", "td-resource-ai",
            "grok-setup", "cursor-agent-setup", "grok", "agent", "agent-host", "gork",
            "td-agent-worker", "td-upgrade",
            "ivx-configure", "ivx-doctor", "ivx-cleanup", "ivx-disk-analyze",
            "ivx-fix-dpkg-scripts", "invapp-fix-dpkg-scripts"
        };
        for (String name : names) {
            File f = new File(binDir, name);
            if (!f.isFile()) {
                continue;
            }
            try {
                //noinspection OctalInteger
                Os.chmod(f.getAbsolutePath(), 0700);
            } catch (Exception e) {
                Logger.logWarn(LOG_TAG, "chmod " + f + ": " + e.getMessage());
            }
        }
    }

    static boolean writeExec(@NonNull File dest, @NonNull String contents) {
        try {
            File tmp = new File(dest.getAbsolutePath() + ".new");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            //noinspection OctalInteger
            Os.chmod(tmp.getAbsolutePath(), 0700);
            if (dest.exists() && !dest.delete()) {
                // Symlink (old bunx→bun) or busy file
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
                return false;
            }
            return true;
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Helper install failed for " + dest + ": " + e.getMessage());
            return false;
        }
    }

    /**
     * KeepAliveService component: {@code applicationId.api}/{@code namespace}.api.KeepAliveService.
     * Substituted into assets that contain {@code @KEEPALIVE_COMPONENT@} so package
     * ids never hardcode in the seed tree.
     */
    @NonNull
    static String keepaliveComponent() {
        return TermuxConstants.TERMUX_API_PACKAGE_NAME + "/"
                + TermuxConstants.TERMUX_APP_JAVA_PACKAGE_NAME
                + ".api.KeepAliveService";
    }

    /**
     * Read a shell helper from app assets and resolve its portable
     * {@code #!@BASH@} shebang to this app's bash — the same value the inline
     * {@code "#!" + bash} literals resolved to before. The body is shared
     * verbatim with the container (seed.sh resolves the identical shebang to
     * {@code $PREFIX/bin/bash}). The asset sources env.sh, which preserves the
     * already-set package-specific PREFIX/HOME, so one file serves both runtimes.
     *
     * <p>Also substitutes {@code @KEEPALIVE_COMPONENT@} from {@link #keepaliveComponent()}
     * for Termux:API start/stop helpers (FEAT-013c).
     */
    @NonNull
    static String assetWithBashShebang(@NonNull Context context,
                                                 @NonNull String assetName,
                                                 @NonNull String bash) {
        try (InputStream in = context.getAssets().open(assetName);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            String content = new String(out.toByteArray(),
                    java.nio.charset.StandardCharsets.UTF_8);
            String marker = "#!@BASH@\n";
            if (content.startsWith(marker)) {
                content = "#!" + bash + "\n" + content.substring(marker.length());
            } else if (content.startsWith("#!@BASH@")) {
                content = "#!" + bash + "\n" + content.substring("#!@BASH@".length());
            }
            if (content.contains("@KEEPALIVE_COMPONENT@")) {
                content = content.replace("@KEEPALIVE_COMPONENT@", keepaliveComponent());
            }
            return content;
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Failed reading asset " + assetName
                    + ": " + e.getMessage());
            // Never let a missing asset silently remove bun — degrade to a loud exit.
            return "#!" + bash + "\n# missing asset " + assetName + " — reopen the app\nexit 127\n";
        }
    }

    private static void ensureDir(@NonNull File dir) {
        if (!dir.exists() && !dir.mkdirs()) {
            Logger.logWarn(LOG_TAG, "Could not create " + dir);
        }
    }

    /**
     * Official Android builds use the Bionic linker ({@code /system/bin/linker64} or
     * {@code linker}). glibc linux builds request {@code /lib/ld-linux-*.so.1}.
     */
    private static boolean isAndroidBunBinary(@NonNull File bunBin) {
        try (FileInputStream in = new FileInputStream(bunBin)) {
            byte[] head = new byte[4096];
            int n = in.read(head);
            if (n < 64) {
                return false;
            }
            if (head[0] != 0x7f || head[1] != 'E' || head[2] != 'L' || head[3] != 'F') {
                return false;
            }
            String probe = new String(head, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (probe.contains("/system/bin/linker")) {
                return true;
            }
            return !probe.contains("ld-linux") && !probe.contains("ld-musl");
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Could not inspect bun ELF: " + e.getMessage());
            return false;
        }
    }

    private static String readStamp(@NonNull File stamp) throws Exception {
        byte[] buf = new byte[(int) Math.min(stamp.length(), 64)];
        try (FileInputStream in = new FileInputStream(stamp)) {
            int n = in.read(buf);
            if (n <= 0) {
                return "";
            }
            return new String(buf, 0, n,
                java.nio.charset.StandardCharsets.UTF_8).trim();
        }
    }

    private static byte[] loadZipBytes() {
        System.loadLibrary("invapp-bun");
        return getZip();
    }

    private static native byte[] getZip();
}
