package com.invapp.app;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.invapp.BuildConfig;
import com.invapp.app.launcher.LauncherMode;
import com.invapp.app.utils.AiSessionHelper;
import com.invapp.shared.errors.Error;
import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxBootstrap;
import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.termux.crash.TermuxCrashUtils;
import com.invapp.shared.termux.file.TermuxFileUtils;
import com.invapp.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.invapp.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.invapp.shared.termux.shell.command.environment.TermuxShellEnvironment;
import com.invapp.shared.termux.shell.am.TermuxAmSocketServer;
import com.invapp.shared.termux.shell.TermuxShellManager;
import com.invapp.shared.termux.theme.TermuxThemeUtils;

public class TermuxApplication extends Application {

    private static final String LOG_TAG = "TermuxApplication";

    /** Count of started activities; 0 means the UI is fully backgrounded. */
    private int mStartedActivityCount;

    public void onCreate() {
        super.onCreate();

        Context context = getApplicationContext();

        // Set crash handler for the app
        TermuxCrashUtils.setDefaultCrashHandler(this);

        registerActivityLifecycleCallbacks(new AiBackgroundLifecycleCallbacks());

        // Set log config for the app
        setLogConfig(context);

        Logger.logDebug("Starting Application");

        // Set TermuxBootstrap.TERMUX_APP_PACKAGE_MANAGER and TermuxBootstrap.TERMUX_APP_PACKAGE_VARIANT
        TermuxBootstrap.setTermuxPackageManagerAndVariant(BuildConfig.TERMUX_PACKAGE_VARIANT);

        // Init app wide SharedProperties loaded from termux.properties
        TermuxAppSharedProperties properties = TermuxAppSharedProperties.init(context);

        LauncherMode.applyComponentStateAsync(context);

        // Init app wide shell manager
        TermuxShellManager shellManager = TermuxShellManager.init(context);

        // Set NightMode.APP_NIGHT_MODE
        TermuxThemeUtils.setAppNightMode(properties.getNightMode());

        // Check and create termux files directory. If failed to access it like in case of secondary
        // user or external sd card installation, then don't run files directory related code
        Error error = TermuxFileUtils.isTermuxFilesDirectoryAccessible(this, true, true);
        boolean isTermuxFilesDirectoryAccessible = error == null;
        if (isTermuxFilesDirectoryAccessible) {
            Logger.logInfo(LOG_TAG, "Termux files directory is accessible");

            // Restore host bash/libs if a guest extract overwrote $PREFIX, then
            // libcrypto.so.3, before helpers that might exec Termux rm/id.
            PrefixClobberHealer.healIfNeeded();
            OpenSsl3CompatHealer.healIfNeeded();

            error = TermuxFileUtils.isAppsTermuxAppDirectoryAccessible(true, true);
            if (error != null) {
                Logger.logErrorExtended(LOG_TAG, "Create apps/termux-app directory failed\n" + error);
                return;
            }

            // Install default hacker theme (colors + night-mode) when missing.
            TermuxHackerThemeInstaller.installDefaultsIfMissing(context);

            // Install official Android Bun into $PREFIX/bin when missing/outdated.
            TermuxBunInstaller.installIfNeeded(context);

            // Seed ~/.shortcuts templates for Termux:Widget (idempotent).
            WidgetScriptsInstaller.installDefaultsIfMissing(context);

            // Seed ~/bin/termux-file-editor for share → Edit (FileReceiver).
            TermuxFileEditorInstaller.installDefaultsIfMissing(context);

            // Seed $PREFIX/bin/td-resource-* one-click helpers (Ultra-inspired, no tmux).
            ResourceScriptsInstaller.installIfNeeded(context);

            // Seed $PREFIX/lib/invapp/commons.sh + bootstrap + profile.d hook.
            ShellLibraryInstaller.installIfNeeded(context);

            // Seed ivx-configure / ivx-doctor + login banner hook + completions.
            IvxConfigureInstaller.installIfNeeded(context);

            // Setup termux-am-socket server
            TermuxAmSocketServer.setupTermuxAmSocketServer(context);
        } else {
            Logger.logErrorExtended(LOG_TAG, "Termux files directory is not accessible\n" + error);
        }

        // Init TermuxShellEnvironment constants and caches after everything has been setup including termux-am-socket server
        TermuxShellEnvironment.init(this);

        if (isTermuxFilesDirectoryAccessible) {
            TermuxShellEnvironment.writeEnvironmentToFile(this);
        }

        // Re-apply night mode after possible termux.properties update.
        if (isTermuxFilesDirectoryAccessible && properties != null) {
            properties.loadTermuxPropertiesFromDisk();
            TermuxThemeUtils.setAppNightMode(properties.getNightMode());
        }
    }

    public static void setLogConfig(Context context) {
        Logger.setDefaultLogTag(TermuxConstants.TERMUX_APP_NAME);

        // Load the log level from shared preferences and set it to the {@link Logger.CURRENT_LOG_LEVEL}
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(context);
        if (preferences == null) return;
        preferences.setLogLevel(null, preferences.getLogLevel());
    }

    /**
     * FEAT-010b: detect true app-background (all activities stopped), not
     * TermuxActivity → Preview transitions.
     */
    private final class AiBackgroundLifecycleCallbacks implements ActivityLifecycleCallbacks {
        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {}

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            mStartedActivityCount++;
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {}

        @Override
        public void onActivityPaused(@NonNull Activity activity) {}

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            mStartedActivityCount--;
            if (mStartedActivityCount <= 0) {
                mStartedActivityCount = 0;
                AiSessionHelper.maybeStopOnBackground(TermuxApplication.this);
            }
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {}
    }

}
