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
 * Seeds the InVxTermux setup surface:
 *
 * <ul>
 *   <li>{@code $PREFIX/bin/ivx-configure} — banner / completions / packages /
 *       network / doctor / setup / fix menu (pure bash, no fzf/gum)</li>
 *   <li>{@code $PREFIX/bin/ivx-setup} — component installer
 *       ({@code ivx-configure setup})</li>
 *   <li>{@code $PREFIX/bin/ivx-hermes-setup} — Hermes Agent apt + shebang heal
 *       for this fork's PREFIX ({@code ivx-setup hermes-agent})</li>
 *   <li>{@code $PREFIX/bin/ivx-fix} — heal dpkg/dns/opencode/kilo/hermes/paths
 *       ({@code ivx-configure fix})</li>
 *   <li>{@code $PREFIX/bin/ivx-doctor} — thin wrapper for
 *       {@code ivx-configure doctor}, matching {@code bun-doctor} /
 *       {@code jdk-doctor}</li>
 *   <li>{@code $PREFIX/bin/ivx-backup} / {@code ivx-restore} — portable
 *       zip of {@code ~/.termux}, shortcuts, repos manifest</li>
 *   <li>{@code $PREFIX/bin/ivx-cleanup} — interactive cleanup for pkg / cargo /
 *       bun -g / npm -g / pip / uv tool</li>
 *   <li>{@code $PREFIX/bin/ivx-disk-analyze} — df/du disk report for prefix,
 *       home, guests, and large files</li>
 *   <li>{@code $PREFIX/bin/ivx-fix-dpkg-scripts} — heal dpkg {@code info/format}
 *       + patch maintainer scripts ({@code invapp-fix-dpkg-scripts} alias)</li>
 *   <li>{@code $PREFIX/lib/invapp/banner.sh} — pre-rendered pixelfont art +
 *       renderer, sourced by the login hook</li>
 *   <li>{@code $PREFIX/etc/profile.d/invapp-banner.sh} — interactive-only
 *       login banner hook (no {@code ~/.bashrc} edits)</li>
 *   <li>{@code $PREFIX/etc/profile.d/invapp-network.sh} — optional
 *       HTTP(S)/SOCKS/GOPROXY exports from user config</li>
 *   <li>{@code $PREFIX/etc/profile.d/invapp.sh} — restore prefix lib path and
 *       re-inject the path redirector after stock login</li>
 *   <li>{@code $PREFIX/etc/bash_completion.d/invapp-ivx.bash} — completions
 *       for the new commands</li>
 * </ul>
 *
 * <p>The exec helpers are rewritten on every app start (code, not user data,
 * like {@link ResourceScriptsInstaller}). User config lives in
 * {@code $XDG_CONFIG_HOME/invapp/} and is never touched here.
 */
public final class IvxConfigureInstaller {

    private static final String LOG_TAG = "IvxConfigureInstaller";

    /** Bumped when the seeded shell assets change in a user-visible way. */
    public static final String VERSION = "1.4.5";

    public static final String ASSET_CONFIGURE = "invapp/bin/ivx-configure";
    public static final String ASSET_SETUP = "invapp/bin/ivx-setup";
    public static final String ASSET_HERMES_SETUP = "invapp/bin/ivx-hermes-setup";
    public static final String ASSET_FIX = "invapp/bin/ivx-fix";
    public static final String ASSET_DOCTOR = "invapp/bin/ivx-doctor";
    public static final String ASSET_BACKUP = "invapp/bin/ivx-backup";
    public static final String ASSET_RESTORE = "invapp/bin/ivx-restore";
    public static final String ASSET_CLEANUP = "invapp/bin/ivx-cleanup";
    public static final String ASSET_DISK = "invapp/bin/ivx-disk-analyze";
    public static final String ASSET_FIX_DPKG = "invapp/bin/ivx-fix-dpkg-scripts";
    public static final String ASSET_FIX_DPKG_ALIAS = "invapp/bin/invapp-fix-dpkg-scripts";
    public static final String ASSET_BANNER = "invapp/banner.sh";
    public static final String ASSET_HOOK = "invapp/config/profile.d/invapp-banner.sh";
    public static final String ASSET_NETWORK_HOOK = "invapp/config/profile.d/invapp-network.sh";
    public static final String ASSET_ENV_HOOK = "invapp/config/profile.d/invapp.sh";
    public static final String ASSET_COMPLETION = "invapp/config/bash_completion.d/invapp-ivx.bash";

    public static final String BIN_CONFIGURE = "ivx-configure";
    public static final String BIN_SETUP = "ivx-setup";
    public static final String BIN_HERMES_SETUP = "ivx-hermes-setup";
    public static final String BIN_FIX = "ivx-fix";
    public static final String BIN_DOCTOR = "ivx-doctor";
    public static final String BIN_BACKUP = "ivx-backup";
    public static final String BIN_RESTORE = "ivx-restore";
    public static final String BIN_CLEANUP = "ivx-cleanup";
    public static final String BIN_DISK = "ivx-disk-analyze";
    public static final String BIN_FIX_DPKG = "ivx-fix-dpkg-scripts";
    public static final String BIN_FIX_DPKG_ALIAS = "invapp-fix-dpkg-scripts";

    private static final String LIB_BANNER_REL = "lib/invapp/banner.sh";
    private static final String HOOK_REL = "etc/profile.d/invapp-banner.sh";
    private static final String NETWORK_HOOK_REL = "etc/profile.d/invapp-network.sh";
    private static final String ENV_HOOK_REL = "etc/profile.d/invapp.sh";
    private static final String COMPLETION_REL = "etc/bash_completion.d/invapp-ivx.bash";
    private static final String STAMP_REL = "var/lib/invapp/ivx.version";

    private IvxConfigureInstaller() {}

    /** Installed version stamp, or {@code null} when never installed. */
    public static String version() {
        return VERSION;
    }

    @NonNull
    public static File configureFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_CONFIGURE);
    }

    @NonNull
    public static File setupFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_SETUP);
    }

    @NonNull
    public static File hermesSetupFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_HERMES_SETUP);
    }

    @NonNull
    public static File fixFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_FIX);
    }

    @NonNull
    public static File doctorFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_DOCTOR);
    }

    @NonNull
    public static File backupFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_BACKUP);
    }

    @NonNull
    public static File restoreFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_RESTORE);
    }

    @NonNull
    public static File cleanupFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_CLEANUP);
    }

    @NonNull
    public static File diskAnalyzeFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_DISK);
    }

    @NonNull
    public static File fixDpkgFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_FIX_DPKG);
    }

    @NonNull
    public static File fixDpkgAliasFile() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, BIN_FIX_DPKG_ALIAS);
    }

    @NonNull
    public static File bannerFile() {
        return new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, LIB_BANNER_REL);
    }

    @NonNull
    public static File hookFile() {
        return new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, HOOK_REL);
    }

    @NonNull
    public static File networkHookFile() {
        return new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, NETWORK_HOOK_REL);
    }

    @NonNull
    public static File envHookFile() {
        return new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, ENV_HOOK_REL);
    }

    @NonNull
    public static File completionFile() {
        return new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, COMPLETION_REL);
    }

    @NonNull
    public static File stampFile() {
        return new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, STAMP_REL);
    }

    /**
     * Seed/refresh the setup helpers. Idempotent and safe on every app start;
     * a missing prefix (before the bootstrap is unpacked) is a quiet no-op.
     */
    public static void installIfNeeded(@NonNull Context context) {
        File prefix = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!prefix.isDirectory() || !binDir.isDirectory()) {
            Logger.logWarn(LOG_TAG, "Prefix missing; skip ivx-configure install");
            return;
        }

        String bash = resolveBash(prefix);
        boolean ok = true;

        // Exec helpers: refreshed every start, like the td-resource scripts.
        ok &= TermuxBunInstaller.writeExec(configureFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_CONFIGURE, bash));
        ok &= TermuxBunInstaller.writeExec(setupFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_SETUP, bash));
        ok &= TermuxBunInstaller.writeExec(hermesSetupFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_HERMES_SETUP, bash));
        ok &= TermuxBunInstaller.writeExec(fixFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_FIX, bash));
        ok &= TermuxBunInstaller.writeExec(doctorFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_DOCTOR, bash));
        ok &= TermuxBunInstaller.writeExec(backupFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_BACKUP, bash));
        ok &= TermuxBunInstaller.writeExec(restoreFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_RESTORE, bash));
        ok &= TermuxBunInstaller.writeExec(cleanupFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_CLEANUP, bash));
        ok &= TermuxBunInstaller.writeExec(diskAnalyzeFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_DISK, bash));
        ok &= TermuxBunInstaller.writeExec(fixDpkgFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_FIX_DPKG, bash));
        ok &= TermuxBunInstaller.writeExec(fixDpkgAliasFile(),
            TermuxBunInstaller.assetWithBashShebang(context, ASSET_FIX_DPKG_ALIAS, bash));

        // Sourced/sidecar assets: 0644, same writer the shell library uses.
        ok &= ShellLibraryInstaller.writeAssetToFile(context, ASSET_BANNER, bannerFile());
        ok &= ShellLibraryInstaller.writeAssetToFile(context, ASSET_HOOK, hookFile());
        ok &= ShellLibraryInstaller.writeAssetToFile(context, ASSET_NETWORK_HOOK, networkHookFile());
        ok &= ShellLibraryInstaller.writeAssetToFile(context, ASSET_ENV_HOOK, envHookFile());
        ok &= ShellLibraryInstaller.writeAssetToFile(context, ASSET_COMPLETION, completionFile());

        if (!ok) {
            Logger.logWarn(LOG_TAG, "Partial ivx-configure install; will retry next start");
            return;
        }

        writeStamp();
        Logger.logInfo(LOG_TAG, "Installed ivx-configure " + VERSION);
    }

    @NonNull
    private static String resolveBash(@NonNull File prefix) {
        File bash = new File(prefix, "bin/bash");
        return bash.isFile() ? bash.getAbsolutePath() : "/system/bin/sh";
    }

    private static void writeStamp() {
        File stamp = stampFile();
        File dir = stamp.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            Logger.logWarn(LOG_TAG, "Could not create " + dir);
            return;
        }
        File tmp = new File(stamp.getAbsolutePath() + ".new");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write((VERSION + "\n").getBytes(StandardCharsets.UTF_8));
            //noinspection OctalInteger
            Os.chmod(tmp.getAbsolutePath(), 0644);
            if (stamp.exists() && !stamp.delete()) {
                Os.remove(stamp.getAbsolutePath());
            }
            if (!tmp.renameTo(stamp)) {
                Logger.logWarn(LOG_TAG, "Could not install " + stamp);
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Could not write version stamp: " + e.getMessage());
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }
}
