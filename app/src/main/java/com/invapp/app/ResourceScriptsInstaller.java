package com.invapp.app;

import android.content.Context;
import android.system.Os;

import androidx.annotation.NonNull;

import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Seeds one-click resource helpers under {@code $PREFIX/bin} (Ultra-inspired,
 * InVx-adapted). No tmux, no baked AVNC, no 1.2G auto-downloads.
 *
 * <p>Scripts live in {@code assets/invapp/bin/} (Phase 39 / FEAT-013e):
 * {@code td-resource-linux} (proot Ubuntu/Debian),
 * {@code td-resource-python}, {@code td-resource-qemu} (native pkgs only),
 * {@code td-resource-bun}, {@code td-resource-ai} (opencode/agent health),
 * {@code td-resource-litert-lm} (on-device LLM: LiteRT-LM CLI + native
 * Android engine wheel), {@code td-resource} (catalog lister).
 *
 * <p>Helpers preserve {@code libinvapp-redirector.so} via
 * {@code LD_PRELOAD} (never bare {@code unset} at top level). The generated
 * container runner ({@code ~/debian-container/run.sh}) clears it with
 * {@code LD_PRELOAD=} (empty — not unset) plus {@code PROOT_LOADER} so the
 * path redirector does not reinject into guest execve.
 *
 * <p>These helpers are device-only. Container {@code seed.sh} skips them:
 * the image already is a Linux rootfs and has no Android proot / LiteRT path.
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

    /** Asset path under {@code assets/} for a helper id. */
    @NonNull
    public static String resourceAsset(@NonNull String id) {
        return "invapp/bin/" + id;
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
        String bash = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash";
        int n = 0;
        for (String id : allScriptIds()) {
            String body = TermuxBunInstaller.assetWithBashShebang(
                context, resourceAsset(id), bash);
            if (writeExec(scriptFile(id), body)) {
                n++;
            }
        }
        installBashCompletions(TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        Logger.logInfo(LOG_TAG, "Installed/refresh resource helpers (" + n + ")");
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
