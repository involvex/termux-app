package com.invapp.shared.termux.shell.command.environment;

import android.content.Context;

import androidx.annotation.NonNull;

import com.invapp.shared.errors.Error;
import com.invapp.shared.file.FileUtils;
import com.invapp.shared.logger.Logger;
import com.invapp.shared.shell.command.ExecutionCommand;
import com.invapp.shared.shell.command.environment.AndroidShellEnvironment;
import com.invapp.shared.shell.command.environment.ShellEnvironmentUtils;
import com.invapp.shared.shell.command.environment.ShellCommandShellEnvironment;
import com.invapp.shared.termux.TermuxBootstrap;
import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.termux.shell.TermuxShellUtils;

import android.system.Os;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.HashMap;

/**
 * Environment for Termux.
 */
public class TermuxShellEnvironment extends AndroidShellEnvironment {

    private static final String LOG_TAG = "TermuxShellEnvironment";

    /** Environment variable for the termux {@link TermuxConstants#TERMUX_PREFIX_DIR_PATH}. */
    public static final String ENV_PREFIX = "PREFIX";

    /**
     * Environment variables read by {@code termux-exec} 2.x (shipped in newer
     * Termux bootstraps). Without {@code TERMUX__PREFIX}, {@code libtermux-exec}
     * defaults to {@code /data/data/com.termux/files/usr} and calls
     * {@code syscall(execve, "/system/bin/linker64", ["sh", "/data/data/com.termux/files/usr/bin/sh", ...])},
     * bypassing {@code LD_PRELOAD} and breaking every {@code dpkg} hook
     * ({@code unable to open file "/data/data/com.termux/files/usr/bin/sh"}).
     */
    public static final String ENV_TERMUX_EXEC_PREFIX = "TERMUX__PREFIX";
    public static final String ENV_TERMUX_LEGACY_DATA_DIR = "TERMUX_APP__LEGACY_DATA_DIR";

    /** Filename of the path-redirector library installed under {@code $PREFIX/lib}. */
    public static final String REDIRECTOR_LIB_NAME = "libinvapp-redirector.so";

    /**
     * Bun-only seccomp shim: turns Android SIGSYS (openat2/fchmodat2) into ENOSYS.
     * Must not be combined with the path redirector in Bun's LD_PRELOAD.
     */
    public static final String BUN_SECCOMP_LIB_NAME = "libinvapp-bun-seccomp.so";

    /**
     * Absolute path where the redirector is installed inside the Termux prefix.
     * Must live under {@code $PREFIX} so Termux ELFs can LD_PRELOAD it (Android
     * linker namespaces often block preloading from the APK {@code nativeLibraryDir}).
     */
    public static final String REDIRECTOR_PREFIX_LIB_PATH =
        TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH + "/" + REDIRECTOR_LIB_NAME;

    public static final String BUN_SECCOMP_PREFIX_LIB_PATH =
        TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH + "/" + BUN_SECCOMP_LIB_NAME;

    public TermuxShellEnvironment() {
        super();
        shellCommandShellEnvironment = new TermuxShellCommandShellEnvironment();
    }


    /** Init {@link TermuxShellEnvironment} constants and caches. */
    public synchronized static void init(@NonNull Context currentPackageContext) {
        TermuxAppShellEnvironment.setTermuxAppEnvironment(currentPackageContext);
    }

    /**
     * Copy {@code libinvapp-redirector.so} from the APK native lib dir into
     * {@code $PREFIX/lib} so shell/dpkg processes can preload it, and ensure
     * {@code $PREFIX/bin/login} keeps it first in {@code LD_PRELOAD} (stock
     * login overwrites preload with termux-exec only).
     */
    public synchronized static void installRedirectorIntoPrefix(@NonNull Context context) {
        if ("com.termux".equals(TermuxConstants.TERMUX_PACKAGE_NAME)) {
            return;
        }
        if (!FileUtils.directoryFileExists(TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH, false)) {
            // Prefix not bootstrapped yet.
            return;
        }

        String nativeLibDir = context.getApplicationInfo().nativeLibraryDir;
        File src = new File(nativeLibDir, REDIRECTOR_LIB_NAME);
        File dest = new File(REDIRECTOR_PREFIX_LIB_PATH);
        if (!src.exists()) {
            // Keep seeding login/pkg-heal below: a missing redirector copy must
            // not leave dpkg.cfg pointing at an unseeded invapp-pkg-heal.
            Logger.logError(LOG_TAG, "Redirector not found in APK native libs: " + src.getAbsolutePath());
        } else {
            // Refresh when missing or APK copy is newer (app update).
            boolean needsCopy = !dest.exists()
                || dest.length() != src.length()
                || dest.lastModified() < src.lastModified();
            if (needsCopy) {
                Error error = FileUtils.copyRegularFile("invapp-redirector", src.getAbsolutePath(),
                    dest.getAbsolutePath(), false);
                if (error != null) {
                    Logger.logErrorExtended(LOG_TAG, "Failed to install redirector into prefix\n" + error);
                } else {
                    try {
                        //noinspection OctalInteger
                        Os.chmod(dest.getAbsolutePath(), 0755);
                    } catch (Exception e) {
                        Logger.logStackTraceWithMessage(LOG_TAG, "Failed to chmod redirector in prefix", e);
                    }
                    Logger.logInfo(LOG_TAG, "Installed redirector to " + dest.getAbsolutePath());
                }
            }
        }

        installNativeLibIntoPrefix(context, BUN_SECCOMP_LIB_NAME, BUN_SECCOMP_PREFIX_LIB_PATH,
            "invapp-bun-seccomp");

        // Kernel shebang lookup ignores LD_PRELOAD. pkg/dpkg can restore the
        // stock com.termux login script; rewrite it before any session exec.
        healLoginScriptStockPackagePaths();
        patchLoginScriptToPreserveRedirector();
        installPackageManagerPathOverrides();
    }

    /**
     * Rewrite leftover {@code com.termux} package-id paths to
     * {@link TermuxConstants#TERMUX_PACKAGE_NAME}. Keeps the stock TermuxAm
     * Java package {@code com.termux.termuxam} intact, matching bootstrap extract.
     */
    @NonNull
    public static String rewriteStockTermuxPackagePaths(@NonNull String text) {
        String oldPkg = "com.termux";
        String newPkg = TermuxConstants.TERMUX_PACKAGE_NAME;
        if (oldPkg.equals(newPkg) || !text.contains(oldPkg)) {
            return text;
        }
        String marker = "\0INVAPP_TERMUXAM\0";
        return text.replace(oldPkg + ".termuxam", marker)
            .replace(oldPkg, newPkg)
            .replace(marker, oldPkg + ".termuxam");
    }

    /**
     * Repair {@code $PREFIX/bin/login} after {@code pkg}/{@code dpkg} writes the
     * stock script. Safe to call on every session env setup.
     */
    public synchronized static void healLoginScriptStockPackagePaths() {
        if ("com.termux".equals(TermuxConstants.TERMUX_PACKAGE_NAME)) {
            return;
        }
        healLoginScriptFile(new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/login"));
    }

    /**
     * @return {@code true} when the file was rewritten
     */
    public static boolean healLoginScriptFile(@NonNull File loginFile) {
        if (!loginFile.isFile()) {
            return false;
        }
        try (java.io.FileInputStream in = new java.io.FileInputStream(loginFile)) {
            byte[] magic = new byte[4];
            int n = in.read(magic);
            if (n == 4 && magic[0] == 0x7f && magic[1] == 'E' && magic[2] == 'L' && magic[3] == 'F') {
                return false;
            }
        } catch (Exception e) {
            return false;
        }

        // Plain IO so session heal stays hermetic in unit tests (no android.util.Log).
        String original;
        try (java.io.FileInputStream in = new java.io.FileInputStream(loginFile);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            original = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return false;
        }

        String rewritten = rewriteStockTermuxPackagePaths(original);
        if (rewritten.equals(original)) {
            return false;
        }

        try (java.io.FileOutputStream out = new java.io.FileOutputStream(loginFile)) {
            out.write(rewritten.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
        try {
            //noinspection OctalInteger
            Os.chmod(loginFile.getAbsolutePath(), 0700);
        } catch (Exception ignored) {
        }
        return true;
    }

    /** Copy an APK {@code jniLibs} shared object into {@code $PREFIX/lib}. */
    private static void installNativeLibIntoPrefix(@NonNull Context context,
            @NonNull String libName, @NonNull String destPath, @NonNull String label) {
        String nativeLibDir = context.getApplicationInfo().nativeLibraryDir;
        File src = new File(nativeLibDir, libName);
        File dest = new File(destPath);
        if (!src.exists()) {
            Logger.logWarn(LOG_TAG, label + " not found in APK native libs: " + src.getAbsolutePath());
            return;
        }
        boolean needsCopy = !dest.exists()
            || dest.length() != src.length()
            || dest.lastModified() < src.lastModified();
        if (!needsCopy) {
            return;
        }
        Error error = FileUtils.copyRegularFile(label, src.getAbsolutePath(),
            dest.getAbsolutePath(), false);
        if (error != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to install " + label + " into prefix\n" + error);
            return;
        }
        try {
            //noinspection OctalInteger
            Os.chmod(dest.getAbsolutePath(), 0755);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to chmod " + label + " in prefix", e);
        }
        Logger.logInfo(LOG_TAG, "Installed " + label + " to " + dest.getAbsolutePath());
    }

    /**
     * Stock apt/dpkg ELFs embed {@code /data/data/com.termux/...} directory paths.
     * Drop-in config overrides point them at this app's real prefix/cache so
     * {@code apt update} does not exec methods under the inaccessible com.termux tree.
     */
    private synchronized static void installPackageManagerPathOverrides() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        String dataRoot = TermuxConstants.TERMUX_INTERNAL_PRIVATE_APP_DATA_DIR_PATH;
        String aptConfDir = prefix + "/etc/apt/apt.conf.d";
        String dpkgCfgDir = prefix + "/etc/dpkg/dpkg.cfg.d";
        String cacheApt = dataRoot + "/cache/apt";
        String logApt = prefix + "/var/log/apt";

        FileUtils.createDirectoryFile(aptConfDir);
        FileUtils.createDirectoryFile(dpkgCfgDir);
        FileUtils.createDirectoryFile(cacheApt + "/archives/partial");
        FileUtils.createDirectoryFile(prefix + "/var/lib/apt/lists/partial");
        FileUtils.createDirectoryFile(logApt);

        String aptConf = buildAptPrefixOverrideConf(prefix, cacheApt, logApt);

        String aptConfPath = aptConfDir + "/00invapp-prefix";
        Error aptErr = FileUtils.writeTextToFile("apt.conf.d/00invapp-prefix", aptConfPath,
            Charset.defaultCharset(), aptConf, false);
        if (aptErr != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to write apt path overrides\n" + aptErr);
        }

        installPkgHealScript(prefix);
        removeStaleHermesAptHook(prefix);

        String dpkgConf = ""
            + "# Managed by termux-app fork — override compiled-in com.termux admindir\n"
            + "admindir " + prefix + "/var/lib/dpkg\n"
            + "post-invoke " + buildDpkgPostInvokeCommand(prefix) + "\n";
        String dpkgConfPath = dpkgCfgDir + "/00invapp-prefix";
        Error dpkgErr = FileUtils.writeTextToFile("dpkg.cfg.d/00invapp-prefix", dpkgConfPath,
            Charset.defaultCharset(), dpkgConf, false);
        if (dpkgErr != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to write dpkg path overrides\n" + dpkgErr);
        } else {
            Logger.logInfo(LOG_TAG, "Installed apt/dpkg path overrides for "
                + TermuxConstants.TERMUX_PACKAGE_NAME);
        }

        // apt clears LD_PRELOAD before spawning apt-key/gpgv, but still passes
        // com.termux temp paths in argv — re-enable redirector inside those tools.
        patchBinaryWrapperForRedirector(prefix + "/bin/apt-key", true);
        patchBinaryWrapperForRedirector(prefix + "/bin/gpgv", false);
        patchBinaryWrapperForRedirector(prefix + "/lib/apt/methods/gpgv", false);
        patchBinaryWrapperForRedirector(prefix + "/lib/apt/methods/http", false);
        // apt/pkg → dpkg: keep redirector loaded so maintainer scripts in tmp.ci get shebang fixes.
        patchBinaryWrapperForRedirector(prefix + "/bin/apt", false);
        patchBinaryWrapperForRedirector(prefix + "/bin/apt-get", false);
        patchBinaryWrapperForRedirector(prefix + "/bin/pkg", true);
        // Keep redirector loaded in dpkg so execve can rewrite maintainer-script shebangs.
        patchBinaryWrapperForRedirector(prefix + "/bin/dpkg", false);
        // sshd clears LD_* for sessions; keep preload on the daemon so execve can reinject.
        patchBinaryWrapperForRedirector(prefix + "/bin/sshd", false);

        fixDpkgMaintainerScripts(prefix);
        normalizeDpkgDatabaseToStockPaths(prefix);
        fixStockTermuxPathsInPrefixConfigs(prefix);
        installSshSessionEnvOverrides(prefix);
        repairTermuxAmLauncher(prefix);
    }

    /**
     * Same-session heal after {@code dpkg} unpacks stock {@code login} or the
     * proot ELF. Uses {@code /system/bin/sh} so a mid-upgrade Termux bash is
     * not required. Must not embed the stock package id as plain ASCII: the
     * path redirector rewrites that token even inside scripts.
     */
    /**
     * dpkg {@code post-invoke} command that can never fail the dpkg run: a
     * missing/unreadable heal script or a 127 inside it must not wedge every
     * later {@code apt}/{@code pkg} transaction (exit 32512 loop). The heal is
     * best-effort; Java session setup also heals login/proot paths.
     */
    @NonNull
    public static String buildDpkgPostInvokeCommand(@NonNull String prefix) {
        String heal = prefix + "/libexec/invapp-pkg-heal";
        return "/system/bin/sh -c '[ -f \"" + heal + "\" ] && /system/bin/sh \"" + heal
            + "\"; exit 0'";
    }

    @NonNull
    public static String buildPkgHealScript(@NonNull String prefix) {
        return "#!/system/bin/sh\n"
            + "# Managed by termux-app fork — rewrap proot and heal login after pkg/dpkg\n"
            + "PREFIX=\"" + prefix + "\"\n"
            // Keep /system/bin first: dpkg runs this hook without LD_LIBRARY_PATH,
            // so Termux coreutils (cp/mv/cat/rm) fail to link libandroid-support.so.
            + "export PATH=\"/system/bin:/system/xbin:$PREFIX/bin\"\n"
            + "LOGIN=\"$PREFIX/bin/login\"\n"
            + "if [ -f \"$LOGIN\" ]; then\n"
            + "  IFS= read -r _line < \"$LOGIN\" || true\n"
            + "  case \"$_line\" in\n"
            + "    '#!'*)\n"
            + "      _interp=${_line#\\#!}\n"
            + "      _interp=${_interp%% *}\n"
            + "      if [ ! -x \"$_interp\" ]; then\n"
            + "        _tmp=\"$LOGIN.invapp-heal\"\n"
            + "        {\n"
            + "          printf '%s\\n' \"#!$PREFIX/bin/sh\"\n"
            + "          _first=1\n"
            + "          while IFS= read -r _l || [ -n \"$_l\" ]; do\n"
            + "            if [ \"$_first\" = 1 ]; then _first=0; continue; fi\n"
            + "            printf '%s\\n' \"$_l\"\n"
            + "          done\n"
            + "        } < \"$LOGIN\" > \"$_tmp\" && cat \"$_tmp\" > \"$LOGIN\" && rm -f \"$_tmp\"\n"
            + "        chmod 700 \"$LOGIN\" 2>/dev/null || true\n"
            + "      fi\n"
            + "      ;;\n"
            + "  esac\n"
            + "fi\n"
            + "_p=\"$PREFIX/bin/proot\"\n"
            + "_real=\"$PREFIX/libexec/proot-bin\"\n"
            + "_wrap=\"$PREFIX/libexec/invapp-proot-wrapper\"\n"
            + "mkdir -p \"$PREFIX/libexec\" \"$PREFIX/tmp/proot\" 2>/dev/null || true\n"
            + "if [ -f \"$_p\" ]; then\n"
            + "  IFS= read -r _pline < \"$_p\" || true\n"
            + "  case \"$_pline\" in\n"
            + "    '#!'*) ;;\n"
            + "    *)\n"
            + "      mv -f \"$_p\" \"$_real\" 2>/dev/null || cp -f \"$_p\" \"$_real\" || true\n"
            + "      ;;\n"
            + "  esac\n"
            + "fi\n"
            + "if [ -x \"$_real\" ] && [ -f \"$_wrap\" ]; then\n"
            + "  cp -f \"$_wrap\" \"$_p\" && chmod 700 \"$_p\" 2>/dev/null || true\n"
            + "elif [ -f \"$_p\" ]; then\n"
            + "  _body=$(cat \"$_p\" 2>/dev/null)\n"
            + "  case \"$_body\" in\n"
            + "    *INVAPP_PROOT_WRAPPER=1*)\n"
            + "      rm -f \"$_p\" 2>/dev/null || true\n"
            + "      ;;\n"
            + "  esac\n"
            + "fi\n"
            + "exit 0\n";
    }

    private synchronized static void installPkgHealScript(String prefix) {
        FileUtils.createDirectoryFile(prefix + "/libexec");
        String path = prefix + "/libexec/invapp-pkg-heal";
        Error err = FileUtils.writeTextToFile("libexec/invapp-pkg-heal", path,
            Charset.defaultCharset(), buildPkgHealScript(prefix), false);
        if (err != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to write pkg heal script\n" + err);
            return;
        }
        try {
            //noinspection OctalInteger
            Os.chmod(path, 0700);
        } catch (Exception ignored) {
        }
    }

    /**
     * Drop a leftover {@code 99ivx-hermes} apt Post-Invoke hook when Hermes is gone.
     * {@code ivx-hermes-setup} writes the hook on install and older builds never
     * removed it, so every later {@code apt}/{@code pkg} run invoked
     * {@code --heal-only}. Keep the hook while the payload directory or the
     * dpkg package still exists. Unreadable {@code dpkg/status} keeps the hook.
     */
    public static void removeStaleHermesAptHook(@NonNull String prefix) {
        File hook = new File(prefix, "etc/apt/apt.conf.d/99ivx-hermes");
        if (!hook.isFile()) {
            return;
        }
        if (new File(prefix, "lib/hermes-agent").exists()) {
            return;
        }
        File status = new File(prefix, "var/lib/dpkg/status");
        if (status.isFile() && dpkgStatusHasHermesAgent(status)) {
            return;
        }
        if (!hook.delete() && hook.exists()) {
            Logger.logError(LOG_TAG, "Failed to remove stale Hermes apt hook at " + hook.getAbsolutePath());
        }
    }

    /**
     * @return {@code true} when {@code status} lists {@code Package: hermes-agent},
     *         or when the file cannot be read (keep the apt hook).
     */
    static boolean dpkgStatusHasHermesAgent(@NonNull File statusFile) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(statusFile), Charset.defaultCharset()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if ("Package: hermes-agent".equals(line)) {
                    return true;
                }
            }
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * Stock {@code $PREFIX/bin/am} launches TermuxAm via app_process using the
     * APK identity {@code com.termux}, which fails with Permission Denial on a
     * renamed package id. Prefer the in-app {@code termux-am} socket server
     * (runs as this app) and keep {@code am.apk} only as fallback docs.
     */
    private synchronized static void repairTermuxAmLauncher(String prefix) {
        String amPath = prefix + "/bin/am";
        File amFile = new File(amPath);
        String termuxAmPath = prefix + "/bin/termux-am";
        if (!new File(termuxAmPath).isFile()) {
            return;
        }

        String wrapper = "#!/data/data/" + TermuxConstants.TERMUX_PACKAGE_NAME
            + "/files/usr/bin/sh\n"
            + "# Managed by termux-app fork — route am through termux-am socket\n"
            + "# (stock TermuxAm APK always identifies as com.termux).\n"
            + "PREFIX=\"/data/data/" + TermuxConstants.TERMUX_PACKAGE_NAME + "/files/usr\"\n"
            + "export PATH=\"$PREFIX/bin${PATH:+:$PATH}\"\n"
            + "export LD_LIBRARY_PATH=\"$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\"\n"
            + "export LD_PRELOAD=\"$PREFIX/lib/" + REDIRECTOR_LIB_NAME
            + "${LD_PRELOAD:+:$LD_PRELOAD}\"\n"
            + "if [ -x \"$PREFIX/bin/termux-am\" ] && [ -x \"$PREFIX/bin/bash\" ]; then\n"
            + "\texec \"$PREFIX/bin/bash\" \"$PREFIX/bin/termux-am\" \"$@\"\n"
            + "fi\n"
            + "echo \"termux-am not available; cannot run am on renamed package id\" 1>&2\n"
            + "exit 127\n";

        StringBuilder contents = new StringBuilder();
        Error readError = FileUtils.readTextFromFile("am", amPath, Charset.defaultCharset(),
            contents, true);
        if (readError == null && contents.toString().contains("route am through termux-am socket")) {
            return;
        }

        // Preserve original launcher beside the wrapper once.
        File realFile = new File(amPath + ".termuxam");
        if (amFile.isFile() && !realFile.exists()
            && contents.toString().contains("app_process")) {
            FileUtils.moveRegularFile("am", amPath, realFile.getAbsolutePath(), false);
        }

        Error writeError = FileUtils.writeTextToFile("am", amPath, Charset.defaultCharset(),
            wrapper, false);
        if (writeError != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to wrap am via termux-am\n" + writeError);
            return;
        }
        try {
            //noinspection OctalInteger
            Os.chmod(amPath, 0700);
        } catch (Exception ignored) {
        }
        Logger.logInfo(LOG_TAG, "Wrapped am to use termux-am socket server");
    }

    /**
     * Rewrite leftover {@code com.termux} paths in prefix text configs (profile,
     * sshd_config, bashrc, …) so login shells and OpenSSH do not reference the
     * inaccessible stock Termux data directory.
     */
    private synchronized static void fixStockTermuxPathsInPrefixConfigs(String prefix) {
        String[] relativePaths = new String[] {
            "etc/profile",
            "etc/bash.bashrc",
            "etc/ssh/sshd_config",
            "etc/ssh/ssh_config",
        };
        String oldPkg = "com.termux";
        String newPkg = TermuxConstants.TERMUX_PACKAGE_NAME;
        int fixed = 0;
        for (String relative : relativePaths) {
            File file = new File(prefix + "/" + relative);
            if (!file.isFile()) {
                continue;
            }
            StringBuilder contents = new StringBuilder();
            Error readError = FileUtils.readTextFromFile(relative, file.getAbsolutePath(),
                Charset.defaultCharset(), contents, true);
            if (readError != null) {
                continue;
            }
            String text = contents.toString();
            if (!text.contains(oldPkg)) {
                continue;
            }
            String patched = text.replace(oldPkg, newPkg);
            Error writeError = FileUtils.writeTextToFile(relative, file.getAbsolutePath(),
                Charset.defaultCharset(), patched, false);
            if (writeError != null) {
                Logger.logErrorExtended(LOG_TAG, "Failed to fix " + relative + "\n" + writeError);
                continue;
            }
            fixed++;
        }
        // profile.d snippets ship with hardcoded stock paths too.
        File profileD = new File(prefix + "/etc/profile.d");
        File[] snippets = profileD.listFiles();
        if (snippets != null) {
            for (File file : snippets) {
                if (!file.isFile() || !file.getName().endsWith(".sh")) {
                    continue;
                }
                StringBuilder contents = new StringBuilder();
                Error readError = FileUtils.readTextFromFile(file.getName(), file.getAbsolutePath(),
                    Charset.defaultCharset(), contents, true);
                if (readError != null) {
                    continue;
                }
                String text = contents.toString();
                if (!text.contains(oldPkg)) {
                    continue;
                }
                Error writeError = FileUtils.writeTextToFile(file.getName(), file.getAbsolutePath(),
                    Charset.defaultCharset(), text.replace(oldPkg, newPkg), false);
                if (writeError == null) {
                    fixed++;
                }
            }
        }
        if (fixed > 0) {
            Logger.logInfo(LOG_TAG, "Rewrote com.termux paths in " + fixed
                + " prefix config file(s)");
        }
    }

    /**
     * Drop-in sshd config so sessions get a usable HOME/PREFIX even when clients
     * do not forward environment. LD_* is still reinjected by the redirector on
     * execve; SetEnv covers HOME/PREFIX for tools that only read those.
     */
    private synchronized static void installSshSessionEnvOverrides(String prefix) {
        String confDir = prefix + "/etc/ssh/sshd_config.d";
        FileUtils.createDirectoryFile(confDir);
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        String usr = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        String conf = ""
            + "# Managed by termux-app fork — OpenSSH session paths for renamed package id\n"
            + "SetEnv HOME=" + home + "\n"
            + "SetEnv PREFIX=" + usr + "\n"
            + "SetEnv PATH=" + usr + "/bin\n"
            + "SetEnv LD_LIBRARY_PATH=" + usr + "/lib\n"
            + "SetEnv LD_PRELOAD=" + REDIRECTOR_PREFIX_LIB_PATH + "\n";
        String confPath = confDir + "/00invapp-session-env.conf";
        Error err = FileUtils.writeTextToFile("sshd_config.d/00invapp-session-env.conf", confPath,
            Charset.defaultCharset(), conf, false);
        if (err != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to write sshd session env overrides\n" + err);
        }
    }

    /**
     * Rewrite leftover {@code com.termux} paths in dpkg maintainer scripts under
     * {@code var/lib/dpkg/info/} and in-flight {@code var/lib/dpkg/tmp.ci/} (unpack).
     */
    private synchronized static void fixDpkgMaintainerScripts(String prefix) {
        if (healDpkgInfoFormatFile(prefix)) {
            Logger.logInfo(LOG_TAG, "Restored dpkg info/format to \"1\"");
        }
        int fixed = fixDpkgScriptsInDirectory(new File(prefix + "/var/lib/dpkg/info"), prefix);
        fixed += fixDpkgScriptsInDirectory(new File(prefix + "/var/lib/dpkg/tmp.ci"), prefix);
        if (fixed > 0) {
            Logger.logInfo(LOG_TAG, "Patched " + fixed + " dpkg maintainer script file(s)");
        }
    }

    /**
     * Existing prefixes may already have InVx paths in {@code status} / lists.
     * Put those strings back on {@code com.termux} so the next {@code Replaces}
     * upgrade can take over {@code libcrypto.so.3}.
     */
    private synchronized static void normalizeDpkgDatabaseToStockPaths(@NonNull String prefix) {
        int fixed = 0;
        fixed += normalizeDpkgMetadataFile(new File(prefix + "/var/lib/dpkg/status"));
        fixed += normalizeDpkgMetadataFile(new File(prefix + "/var/lib/dpkg/available"));
        File triggers = new File(prefix + "/var/lib/dpkg/triggers");
        File[] triggerFiles = triggers.listFiles();
        if (triggerFiles != null) {
            for (File file : triggerFiles) {
                if (file.isFile()) {
                    fixed += normalizeDpkgMetadataFile(file);
                }
            }
        }
        if (fixed > 0) {
            Logger.logInfo(LOG_TAG, "Normalized " + fixed
                + " dpkg database file(s) back to stock com.termux paths");
        }
    }

    private static int normalizeDpkgMetadataFile(@NonNull File file) {
        if (!file.isFile()) {
            return 0;
        }
        StringBuilder contents = new StringBuilder();
        Error readError = FileUtils.readTextFromFile(file.getName(), file.getAbsolutePath(),
            Charset.defaultCharset(), contents, true);
        if (readError != null) {
            return 0;
        }
        String text = contents.toString();
        String patched = normalizeDpkgPathMetadataToStock(text);
        if (patched.equals(text)) {
            return 0;
        }
        Error writeError = FileUtils.writeTextToFile(file.getName(), file.getAbsolutePath(),
            Charset.defaultCharset(), patched, false);
        if (writeError != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to normalize " + file.getName()
                + "\n" + writeError);
            return 0;
        }
        return 1;
    }

    /**
     * Restore {@code $PREFIX/var/lib/dpkg/info/format} when missing or corrupted
     * (e.g. older helpers prepended a shebang). dpkg expects exactly {@code 1}
     * plus a newline. Prefer {@code ivx-fix-dpkg-scripts} on device.
     *
     * @return {@code true} when the file was written
     */
    static boolean healDpkgInfoFormatFile(@NonNull String prefix) {
        File format = new File(prefix + "/var/lib/dpkg/info/format");
        StringBuilder contents = new StringBuilder();
        if (format.isFile()) {
            Error readError = FileUtils.readTextFromFile("format", format.getAbsolutePath(),
                Charset.defaultCharset(), contents, true);
            if (readError == null && isValidDpkgInfoFormat(contents.toString())) {
                return false;
            }
        }
        File infoDir = format.getParentFile();
        if (infoDir != null && !infoDir.isDirectory() && !infoDir.mkdirs()) {
            Logger.logError(LOG_TAG, "Cannot create " + infoDir);
            return false;
        }
        Error writeError = FileUtils.writeTextToFile("format", format.getAbsolutePath(),
            Charset.defaultCharset(), "1\n", false);
        if (writeError != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to heal info/format\n" + writeError);
            return false;
        }
        return true;
    }

    /** {@code true} when text is exactly {@code 1} with optional trailing newline. */
    public static boolean isValidDpkgInfoFormat(@NonNull String text) {
        String trimmed = text.replace("\r\n", "\n").replace('\r', '\n');
        return "1".equals(trimmed) || "1\n".equals(trimmed);
    }

    /**
     * Strip a leading {@code #!} shebang line left by older dpkg-fix helpers
     * on non-script dpkg info files ({@code *.triggers}, {@code *.list}, …).
     * Prefer matching {@code #!$PREFIX/bin/sh}, but any {@code #!…\\n} counts —
     * glued shebang+body is what triggers dpkg's
     * {@code too-long line or missing newline}.
     */
    @NonNull
    public static String stripAccidentalDpkgShebang(@NonNull String text, @NonNull String prefix) {
        String marker = "#!" + prefix + "/bin/sh\n";
        String markerCr = "#!" + prefix + "/bin/sh\r\n";
        if (text.startsWith(marker)) {
            return text.substring(marker.length());
        }
        if (text.startsWith(markerCr)) {
            return text.substring(markerCr.length());
        }
        if (text.startsWith("#!")) {
            int nl = text.indexOf('\n');
            if (nl >= 0) {
                return text.substring(nl + 1);
            }
            // Shebang with no newline at all — drop the whole line.
            return "";
        }
        return text;
    }

    /**
     * Line-oriented dpkg info metadata ({@code *.triggers}, {@code *.list}, …)
     * that must end with a newline and must never start with a shebang.
     */
    public static boolean isDpkgLineMetaFileName(@NonNull String fileName) {
        return fileName.endsWith(".triggers")
            || fileName.endsWith(".list")
            || fileName.endsWith(".conffiles")
            || fileName.endsWith(".md5sums")
            || fileName.endsWith(".shlibs")
            || fileName.endsWith(".symbols")
            || fileName.endsWith(".templates");
    }

    /**
     * Path-bearing dpkg metadata that must stay on the stock {@code com.termux}
     * namespace so {@code Replaces} takeover matches new repo debs.
     */
    public static boolean isDpkgStockPathMetaFileName(@NonNull String fileName) {
        return isDpkgLineMetaFileName(fileName)
            || "status".equals(fileName)
            || "available".equals(fileName);
    }

    /**
     * apt drop-in that points compiled-in {@code /usr} helpers at this prefix.
     * Includes {@code Dir::Bin::ischroot} so apt does not exec
     * {@code /usr/bin/ischroot} (termux-exec rewrites that to the stock prefix).
     */
    @NonNull
    public static String buildAptPrefixOverrideConf(@NonNull String prefix,
            @NonNull String cacheApt, @NonNull String logApt) {
        return ""
            + "// Managed by termux-app fork — override compiled-in com.termux paths\n"
            + "Dir::State \"" + prefix + "/var/lib/apt\";\n"
            + "Dir::State::status \"" + prefix + "/var/lib/dpkg/status\";\n"
            + "Dir::Cache \"" + cacheApt + "\";\n"
            + "Dir::Etc \"" + prefix + "/etc/apt\";\n"
            + "Dir::Log \"" + logApt + "\";\n"
            + "Dir::Bin::methods \"" + prefix + "/lib/apt/methods\";\n"
            + "Dir::Bin::solvers:: \"" + prefix + "/lib/apt/solvers\";\n"
            + "Dir::Bin::planners:: \"" + prefix + "/lib/apt/planners\";\n"
            + "Dir::Bin::dpkg \"" + prefix + "/bin/dpkg\";\n"
            + "Dir::Bin::apt-key \"" + prefix + "/bin/apt-key\";\n"
            + "Dir::Bin::gpgv \"" + prefix + "/bin/gpgv\";\n"
            + "Dir::Bin::gzip \"" + prefix + "/bin/gzip\";\n"
            + "Dir::Bin::bzip2 \"" + prefix + "/bin/bzip2\";\n"
            + "Dir::Bin::xz \"" + prefix + "/bin/xz\";\n"
            + "Dir::Bin::lz4 \"" + prefix + "/bin/lz4\";\n"
            + "Dir::Bin::zstd \"" + prefix + "/bin/zstd\";\n"
            + "Dir::Bin::lzma \"" + prefix + "/bin/xz\";\n"
            + "Dir::Bin::ischroot \"" + prefix + "/bin/ischroot\";\n"
            + "DPkg::Path \"" + prefix + "/bin\";\n";
    }

    /**
     * Rewrite this fork's package id back to stock {@code com.termux} in dpkg
     * path metadata. Filesystem ops still land in the real prefix via the
     * LD_PRELOAD redirector.
     */
    @NonNull
    public static String normalizeDpkgPathMetadataToStock(@NonNull String text) {
        String newPkg = TermuxConstants.TERMUX_PACKAGE_NAME;
        if ("com.termux".equals(newPkg) || !text.contains(newPkg)) {
            return text;
        }
        return text.replace(newPkg, "com.termux");
    }

    /**
     * Patch stock Termux package-id paths in a maintainer script body. Used when
     * rewriting {@code tmp.ci/preinst} before dpkg executes it (redirector may be absent).
     */
    @NonNull
    public static String patchDpkgMaintainerScriptText(@NonNull String text, @NonNull String prefix) {
        return patchDpkgMaintainerScriptText(text, prefix, "");
    }

    /** Basename filter matching dpkg maintainer scripts (not {@code format}/lists). */
    public static boolean isDpkgMaintainerScriptFileName(@NonNull String fileName) {
        if ("preinst".equals(fileName) || "postinst".equals(fileName)
            || "prerm".equals(fileName) || "postrm".equals(fileName)
            || "config".equals(fileName)) {
            return true;
        }
        return fileName.endsWith(".preinst") || fileName.endsWith(".postinst")
            || fileName.endsWith(".prerm") || fileName.endsWith(".postrm")
            || fileName.endsWith(".config");
    }

    @NonNull
    public static String patchDpkgMaintainerScriptText(@NonNull String text, @NonNull String prefix,
            @NonNull String fileName) {
        if ("format".equals(fileName)) {
            return isValidDpkgInfoFormat(text) ? text : "1\n";
        }
        String oldPkg = "com.termux";
        String newPkg = TermuxConstants.TERMUX_PACKAGE_NAME;
        boolean maint = isDpkgMaintainerScriptFileName(fileName);
        // Empty fileName = generic body patch (2-arg API / tests): rewrite paths
        // and #!/bin/sh|bash, but never prepend a shebang.
        boolean genericBody = fileName.isEmpty();
        if (!maint && !genericBody) {
            String stripped = stripAccidentalDpkgShebang(text, prefix);
            boolean lineMeta = isDpkgLineMetaFileName(fileName);
            boolean isList = fileName.endsWith(".list");
            // *.list blank lines → dpkg "contains empty filename".
            if (isList) {
                stripped = stripEmptyDpkgListLines(stripped);
            }
            boolean needsNewline = lineMeta
                && !stripped.isEmpty() && !stripped.endsWith("\n");
            // Irreparable triggers: empty after shebang strip (incl. glued #!).
            if (fileName.endsWith(".triggers") && isCorruptDpkgTriggersBody(stripped)) {
                return "";
            }
            // Keep list/conffile/md5sums/triggers on stock com.termux paths so
            // dpkg Replaces matches new debs. Existing prefixes may already have
            // this fork's package id — normalize those back to stock.
            String patched = stripped;
            if (isDpkgStockPathMetaFileName(fileName) && patched.contains(newPkg)) {
                patched = patched.replace(newPkg, oldPkg);
            }
            if (!needsNewline && patched.equals(text)) {
                return text;
            }
            if (needsNewline && !patched.endsWith("\n")) {
                patched = patched + "\n";
            }
            return patched;
        }
        boolean needsNewline = isDpkgLineMetaFileName(fileName)
            && !text.isEmpty() && !text.endsWith("\n");
        boolean needsShebang = maint && !text.isEmpty() && !text.startsWith("#!");
        if (!text.contains(oldPkg)
            && !text.startsWith("#!/bin/sh")
            && !text.startsWith("#!/bin/bash")
            && !needsNewline
            && !needsShebang) {
            return text;
        }
        String patched = text;
        if (needsShebang) {
            patched = "#!" + prefix + "/bin/sh\n" + patched;
        }
        patched = patched.replace(oldPkg, newPkg);
        if (patched.startsWith("#!/bin/sh\n") || patched.startsWith("#!/bin/sh\r\n")) {
            patched = "#!" + prefix + "/bin/sh" + patched.substring("#!/bin/sh".length());
        } else if (patched.startsWith("#!/bin/bash\n") || patched.startsWith("#!/bin/bash\r\n")) {
            patched = "#!" + prefix + "/bin/bash" + patched.substring("#!/bin/bash".length());
        }
        if (needsNewline && !patched.endsWith("\n")) {
            patched = patched + "\n";
        }
        return patched;
    }

    /**
     * {@code true} when a {@code *.triggers} body cannot be healed in place
     * (empty after shebang strip, or still starts with {@code #!}). Missing
     * trailing newlines are healed separately — not treated as corrupt.
     */
    public static boolean isCorruptDpkgTriggersBody(@NonNull String text) {
        if (text.isEmpty()) {
            return true;
        }
        return text.startsWith("#!");
    }

    /**
     * Remove blank lines from a dpkg {@code *.list} body. dpkg treats every
     * line as a path and aborts with {@code contains empty filename} on an
     * empty line (often an extra trailing newline from a failed healer probe).
     * Keeps a single trailing newline when any path remains; empty input stays
     * empty (do not delete the file — unlike irreparable {@code *.triggers}).
     */
    @NonNull
    public static String stripEmptyDpkgListLines(@NonNull String text) {
        if (text.isEmpty()) {
            return text;
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder out = new StringBuilder(normalized.length());
        int start = 0;
        int len = normalized.length();
        boolean wrote = false;
        while (start <= len) {
            int nl = normalized.indexOf('\n', start);
            String line;
            if (nl < 0) {
                line = normalized.substring(start);
                start = len + 1;
            } else {
                line = normalized.substring(start, nl);
                start = nl + 1;
            }
            if (line.isEmpty()) {
                continue;
            }
            if (wrote) {
                out.append('\n');
            }
            out.append(line);
            wrote = true;
        }
        if (!wrote) {
            return "";
        }
        out.append('\n');
        return out.toString();
    }

    private static int fixDpkgScriptsInDirectory(@NonNull File dir, @NonNull String prefix) {
        File[] files = dir.listFiles();
        if (files == null) {
            return 0;
        }
        int fixed = 0;
        for (File file : files) {
            if (!file.isFile()) {
                continue;
            }
            String name = file.getName();
            StringBuilder contents = new StringBuilder();
            Error readError = FileUtils.readTextFromFile(name, file.getAbsolutePath(),
                Charset.defaultCharset(), contents, true);
            if (readError != null) {
                continue;
            }
            String text = contents.toString();
            String patched = patchDpkgMaintainerScriptText(text, prefix, name);
            if (patched.equals(text)) {
                continue;
            }
            // Empty patch for corrupt *.triggers → delete so the next unpack
            // recreates a clean file (matches ivx-fix-dpkg-scripts).
            if (patched.isEmpty() && name.endsWith(".triggers")) {
                if (file.delete()) {
                    fixed++;
                }
                continue;
            }
            Error writeError = FileUtils.writeTextToFile(name, file.getAbsolutePath(),
                Charset.defaultCharset(), patched, false);
            if (writeError != null) {
                Logger.logErrorExtended(LOG_TAG, "Failed to fix " + name + "\n" + writeError);
                continue;
            }
            if (isDpkgMaintainerScriptFileName(name)) {
                try {
                    //noinspection OctalInteger
                    Os.chmod(file.getAbsolutePath(), 0700);
                } catch (Exception ignored) {
                }
            }
            fixed++;
        }
        return fixed;
    }

    /**
     * Ensure a bin tool re-exports the path redirector in LD_PRELOAD.
     * For shell scripts, inject after the shebang. For ELF binaries, replace the
     * file with a small shell wrapper that preloads then execs {@code .real}.
     */
    private synchronized static void patchBinaryWrapperForRedirector(String absolutePath, boolean isShellScriptHint) {
        File target = new File(absolutePath);
        if (!target.exists()) {
            return;
        }

        String markerBegin = "# --- invapp-redirector LD_PRELOAD (managed by app) ---";
        String markerEnd = "# --- end invapp-redirector LD_PRELOAD ---";
        String libDir = TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH;
        String preloadExport = "export LD_PRELOAD=\"" + REDIRECTOR_PREFIX_LIB_PATH
            + "${LD_PRELOAD:+:$LD_PRELOAD}\"\n";
        String libPathExport = "export LD_LIBRARY_PATH=\"" + libDir
            + "${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\"\n";
        String termuxExecExport = "export " + ENV_TERMUX_EXEC_PREFIX + "=\""
            + TermuxConstants.TERMUX_PREFIX_DIR_PATH + "\"\n"
            + "\texport " + ENV_TERMUX_LEGACY_DATA_DIR + "=\""
            + TermuxConstants.TERMUX_INTERNAL_PRIVATE_APP_DATA_DIR_PATH + "\"\n";
        String injectBlock = markerBegin + "\n"
            + "if [ -f \"" + REDIRECTOR_PREFIX_LIB_PATH + "\" ]; then\n"
            + "\t" + libPathExport
            + "\t" + preloadExport
            + "\t" + termuxExecExport
            + "fi\n"
            + markerEnd + "\n";

        boolean treatAsScript = isShellScriptHint;
        try (java.io.FileInputStream in = new java.io.FileInputStream(target)) {
            byte[] hdr = new byte[2];
            if (in.read(hdr) == 2 && hdr[0] == '#' && hdr[1] == '!') {
                treatAsScript = true;
            } else if (hdr[0] == 0x7f && hdr[1] == 'E') {
                treatAsScript = false;
            }
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed reading " + absolutePath, e);
            return;
        }

        if (treatAsScript) {
            StringBuilder contents = new StringBuilder();
            Error readError = FileUtils.readTextFromFile(target.getName(), absolutePath,
                Charset.defaultCharset(), contents, false);
            if (readError != null) {
                Logger.logErrorExtended(LOG_TAG, "Failed to read " + absolutePath + "\n" + readError);
                return;
            }
            String text = contents.toString();
            int prevBegin = text.indexOf(markerBegin);
            if (prevBegin >= 0) {
                int prevEnd = text.indexOf(markerEnd, prevBegin);
                if (prevEnd >= 0) {
                    text = text.substring(0, prevBegin)
                        + text.substring(prevEnd + markerEnd.length());
                    if (text.startsWith("\n", prevBegin)) {
                        text = text.substring(0, prevBegin) + text.substring(prevBegin + 1);
                    }
                }
            }
            int afterShebang = 0;
            if (text.startsWith("#!")) {
                int nl = text.indexOf('\n');
                afterShebang = nl >= 0 ? nl + 1 : text.length();
            }
            String patched = text.substring(0, afterShebang) + injectBlock + text.substring(afterShebang);
            Error writeError = FileUtils.writeTextToFile(target.getName(), absolutePath,
                Charset.defaultCharset(), patched, false);
            if (writeError != null) {
                Logger.logErrorExtended(LOG_TAG, "Failed to patch " + absolutePath + "\n" + writeError);
                return;
            }
        } else {
            // ELF: move aside and wrap.
            String realPath = absolutePath + ".real";
            File realFile = new File(realPath);
            if (!realFile.exists()) {
                Error moveErr = FileUtils.moveRegularFile(target.getName(), absolutePath, realPath, false);
                if (moveErr != null) {
                    Logger.logErrorExtended(LOG_TAG, "Failed to move " + absolutePath + " for wrapper\n" + moveErr);
                    return;
                }
            } else if (target.exists() && !isManagedWrapper(absolutePath, markerBegin)) {
                // Already have .real; refresh wrapper only.
            }
            if (realFile.isFile() && !realFile.canExecute()) {
                try {
                    //noinspection OctalInteger
                    Os.chmod(realPath, 0700);
                } catch (Exception ignored) {
                }
            }
            String wrapper = "#!/data/data/" + TermuxConstants.TERMUX_PACKAGE_NAME
                + "/files/usr/bin/sh\n"
                + injectBlock
                + "exec \"" + realPath + "\" \"$@\"\n";
            Error writeError = FileUtils.writeTextToFile(target.getName() + "-wrapper", absolutePath,
                Charset.defaultCharset(), wrapper, false);
            if (writeError != null) {
                Logger.logErrorExtended(LOG_TAG, "Failed to write wrapper for " + absolutePath + "\n" + writeError);
                return;
            }
        }

        try {
            //noinspection OctalInteger
            Os.chmod(absolutePath, 0700);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to chmod " + absolutePath, e);
        }
        Logger.logInfo(LOG_TAG, "Ensured redirector preload in " + absolutePath);
    }

    private static boolean isManagedWrapper(String absolutePath, String markerBegin) {
        StringBuilder contents = new StringBuilder();
        Error readError = FileUtils.readTextFromFile("wrapper-check", absolutePath,
            Charset.defaultCharset(), contents, true);
        return readError == null && contents.toString().contains(markerBegin);
    }

    /**
     * Stock {@code login} sets {@code LD_PRELOAD} to termux-exec alone (or unsets it),
     * which drops our path redirector. Re-inject the redirector immediately before
     * {@code exec "$SHELL"} so bash/dpkg keep seeing {@code /data/data/com.termux} → real prefix.
     */
    private synchronized static void patchLoginScriptToPreserveRedirector() {
        String loginPath = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/login";
        File loginFile = new File(loginPath);
        if (!loginFile.isFile()) {
            return;
        }

        String markerBegin = "# --- invapp-redirector LD_PRELOAD (managed by app) ---";
        String markerEnd = "# --- end invapp-redirector LD_PRELOAD ---";
        String libDir = TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH;
        String injectBlock = markerBegin + "\n"
            + "if [ -f \"" + REDIRECTOR_PREFIX_LIB_PATH + "\" ]; then\n"
            + "\texport LD_LIBRARY_PATH=\"" + libDir + "${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\"\n"
            + "\texport LD_PRELOAD=\"" + REDIRECTOR_PREFIX_LIB_PATH + "${LD_PRELOAD:+:$LD_PRELOAD}\"\n"
            + "\texport HOME=\"" + TermuxConstants.TERMUX_HOME_DIR_PATH + "\"\n"
            + "\texport PREFIX=\"" + TermuxConstants.TERMUX_PREFIX_DIR_PATH + "\"\n"
            + "\texport " + ENV_TERMUX_EXEC_PREFIX + "=\"" + TermuxConstants.TERMUX_PREFIX_DIR_PATH + "\"\n"
            + "\texport " + ENV_TERMUX_LEGACY_DATA_DIR + "=\"" + TermuxConstants.TERMUX_INTERNAL_PRIVATE_APP_DATA_DIR_PATH + "\"\n"
            + "fi\n"
            + markerEnd + "\n";

        StringBuilder contents = new StringBuilder();
        Error readError = FileUtils.readTextFromFile("login", loginPath, Charset.defaultCharset(),
            contents, false);
        if (readError != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to read login script\n" + readError);
            return;
        }

        String text = contents.toString();
        // Remove a previous managed block so upgrades stay idempotent.
        int prevBegin = text.indexOf(markerBegin);
        if (prevBegin >= 0) {
            int prevEnd = text.indexOf(markerEnd, prevBegin);
            if (prevEnd >= 0) {
                text = text.substring(0, prevBegin)
                    + text.substring(prevEnd + markerEnd.length());
                // Drop a single leftover newline after removal.
                if (text.startsWith("\n", prevBegin)) {
                    text = text.substring(0, prevBegin) + text.substring(prevBegin + 1);
                } else if (text.startsWith("\r\n", prevBegin)) {
                    text = text.substring(0, prevBegin) + text.substring(prevBegin + 2);
                }
            }
        }

        String execNeedle = "if [ -n \"$TERM\" ]; then";
        int execAt = text.lastIndexOf(execNeedle);
        if (execAt < 0) {
            // Older login scripts may only have a single exec line.
            execNeedle = "exec \"$SHELL\"";
            execAt = text.lastIndexOf(execNeedle);
        }
        if (execAt < 0) {
            Logger.logWarn(LOG_TAG, "login script has no shell exec block; skipping redirector patch");
            return;
        }

        // Find start of the line containing the needle.
        int lineStart = text.lastIndexOf('\n', execAt - 1) + 1;
        String patched = text.substring(0, lineStart) + injectBlock + text.substring(lineStart);
        if (patched.equals(contents.toString())) {
            return;
        }

        Error writeError = FileUtils.writeTextToFile("login", loginPath, Charset.defaultCharset(),
            patched, false);
        if (writeError != null) {
            Logger.logErrorExtended(LOG_TAG, "Failed to patch login script\n" + writeError);
            return;
        }
        try {
            //noinspection OctalInteger
            Os.chmod(loginPath, 0700);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed to chmod patched login", e);
        }
        Logger.logInfo(LOG_TAG, "Patched login to keep invapp-redirector in LD_PRELOAD");
    }

    /** Init {@link TermuxShellEnvironment} constants and caches. */
    public synchronized static void writeEnvironmentToFile(@NonNull Context currentPackageContext) {
        installRedirectorIntoPrefix(currentPackageContext);
        HashMap<String, String> environmentMap = new TermuxShellEnvironment().getEnvironment(currentPackageContext, false);
        String environmentString = ShellEnvironmentUtils.convertEnvironmentToDotEnvFile(environmentMap);

        // Write environment string to temp file and then move to final location since otherwise
        // writing may happen while file is being sourced/read
        Error error = FileUtils.writeTextToFile("termux.env.tmp", TermuxConstants.TERMUX_ENV_TEMP_FILE_PATH,
            Charset.defaultCharset(), environmentString, false);
        if (error != null) {
            Logger.logErrorExtended(LOG_TAG, error.toString());
            return;
        }

        error = FileUtils.moveRegularFile("termux.env.tmp", TermuxConstants.TERMUX_ENV_TEMP_FILE_PATH, TermuxConstants.TERMUX_ENV_FILE_PATH, true);
        if (error != null) {
            Logger.logErrorExtended(LOG_TAG, error.toString());
        }
    }

    /** Get shell environment for Termux. */
    @NonNull
    @Override
    public HashMap<String, String> getEnvironment(@NonNull Context currentPackageContext, boolean isFailSafe) {

        // Termux environment builds upon the Android environment
        HashMap<String, String> environment = super.getEnvironment(currentPackageContext, isFailSafe);

        HashMap<String, String> termuxAppEnvironment = TermuxAppShellEnvironment.getEnvironment(currentPackageContext);
        if (termuxAppEnvironment != null)
            environment.putAll(termuxAppEnvironment);

        HashMap<String, String> termuxApiAppEnvironment = TermuxAPIShellEnvironment.getEnvironment(currentPackageContext);
        if (termuxApiAppEnvironment != null)
            environment.putAll(termuxApiAppEnvironment);

        environment.put(ENV_HOME, TermuxConstants.TERMUX_HOME_DIR_PATH);
        environment.put(ENV_PREFIX, TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        environment.put(ENV_TERMUX_EXEC_PREFIX, TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        environment.put(ENV_TERMUX_LEGACY_DATA_DIR, TermuxConstants.TERMUX_INTERNAL_PRIVATE_APP_DATA_DIR_PATH);

        // If failsafe is not enabled, then we keep default PATH and TMPDIR so that system binaries can be used
        if (!isFailSafe) {
            environment.put(ENV_TMPDIR, TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH);

            // Path redirector: map hardcoded /data/data/com.termux → real package data dir.
            // Prefer $PREFIX/lib copy — APK nativeLibraryDir is often blocked as LD_PRELOAD
            // for executables under $PREFIX (Android linker namespaces).
            installRedirectorIntoPrefix(currentPackageContext);
            String nativeLibDir = currentPackageContext.getApplicationInfo().nativeLibraryDir;
            File prefixRedirector = new File(REDIRECTOR_PREFIX_LIB_PATH);
            String redirectorLib = prefixRedirector.exists()
                ? prefixRedirector.getAbsolutePath()
                : (nativeLibDir + "/" + REDIRECTOR_LIB_NAME);
            String existingPreload = environment.get("LD_PRELOAD");
            if (existingPreload != null && !existingPreload.isEmpty()) {
                environment.put("LD_PRELOAD", redirectorLib + ":" + existingPreload);
            } else {
                environment.put("LD_PRELOAD", redirectorLib);
            }

            if (TermuxBootstrap.isAppPackageVariantAPTAndroid5()) {
                // Termux in android 5/6 era shipped busybox binaries in applets directory
                environment.put(ENV_PATH, TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + ":" + TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/applets");
                environment.put(ENV_LD_LIBRARY_PATH, TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH);
            } else {
                // Include Bun global bin (~/.bun/bin) — bun pm bin -g warns when missing.
                environment.put(ENV_PATH,
                    TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + ":"
                        + TermuxConstants.TERMUX_HOME_DIR_PATH + "/.bun/bin");
                // Stock Termux Android 7+ binaries embed DT_RUNPATH for /data/data/com.termux/.../lib.
                // Official Termux can leave LD_LIBRARY_PATH unset; renamed forks cannot in-place
                // patch ELF when the package name length differs, so the dynamic linker still
                // searches the com.termux RUNPATH and fails with "library ... not found".
                // Point LD_LIBRARY_PATH at the real prefix lib dir to fix that.
                if (!"com.termux".equals(TermuxConstants.TERMUX_PACKAGE_NAME)) {
                    environment.put(ENV_LD_LIBRARY_PATH, TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH);
                } else {
                    environment.remove(ENV_LD_LIBRARY_PATH);
                }
            }

            // Keep Bun / npm caches and installs inside the exec-capable app prefix,
            // never under /storage/emulated/0 (noexec → "Permission denied").
            environment.put("BUN_INSTALL", TermuxConstants.TERMUX_PREFIX_DIR_PATH);
            environment.put("BUN_INSTALL_BIN", TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
            environment.put("BUN_INSTALL_CACHE_DIR",
                TermuxConstants.TERMUX_HOME_DIR_PATH + "/.bun/install/cache");
            environment.put("BUN_TMPDIR", TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH);
            environment.put("XDG_CACHE_HOME",
                TermuxConstants.TERMUX_HOME_DIR_PATH + "/.cache");
            environment.put("npm_config_cache",
                TermuxConstants.TERMUX_HOME_DIR_PATH + "/.npm");
            environment.put("npm_config_prefix",
                TermuxConstants.TERMUX_PREFIX_DIR_PATH);
            // Stock Termux node/openssl are compiled with PREFIX=/data/data/com.termux/...
            // Point at this fork's TLS files so node/npm work even when a child
            // clears LD_PRELOAD (bunx → npm pack → node).
            environment.put("OPENSSL_CONF",
                TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/etc/tls/openssl.cnf");
            environment.put("SSL_CERT_FILE",
                TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/etc/tls/cert.pem");
            environment.put("NODE_EXTRA_CA_CERTS",
                TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/etc/tls/cert.pem");
            // Do NOT set npm_config_platform/os here — npm treats npm_config_* as
            // config keys and warns "Unknown env config platform". Android platform
            // hints stay in the Bun wrapper only (TermuxBunInstaller).
        }

        return environment;
    }


    @NonNull
    @Override
    public String getDefaultWorkingDirectoryPath() {
        File repos = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, "repos");
        if (!repos.exists()) {
            //noinspection ResultOfMethodCallIgnored
            repos.mkdirs();
        }
        if (repos.isDirectory() && repos.canRead()) {
            return repos.getAbsolutePath();
        }
        return TermuxConstants.TERMUX_HOME_DIR_PATH;
    }

    @NonNull
    @Override
    public String getDefaultBinPath() {
        return TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;
    }

    @NonNull
    @Override
    public String[] setupShellCommandArguments(@NonNull String executable, String[] arguments) {
        return TermuxShellUtils.setupShellCommandArguments(executable, arguments);
    }

}
