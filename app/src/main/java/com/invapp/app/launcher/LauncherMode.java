package com.invapp.app.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;

import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.termux.settings.properties.TermuxAppSharedProperties;

/** Enables or disables the HOME activity-alias from Settings and properties. */
public final class LauncherMode {

    private static final String LOG_TAG = "LauncherMode";

    private LauncherMode() {}

    public static boolean isEnabled(@NonNull Context context) {
        boolean propertiesEnabled = false;
        try {
            TermuxAppSharedProperties properties = TermuxAppSharedProperties.getProperties();
            if (properties != null) {
                propertiesEnabled = properties.isHomeLauncherEnabled();
            }
        } catch (Exception e) {
            Logger.logVerbose(LOG_TAG, "Properties not ready for launcher check: " + e.getMessage());
        }
        return LauncherPrefs.isEnabled(context, propertiesEnabled);
    }

    public static void applyComponentState(@NonNull Context context) {
        boolean enabled = isEnabled(context);
        Logger.logVerbose(LOG_TAG, "Setting " + TermuxConstants.TERMUX_APP.HOME_LAUNCHER_ACTIVITY_CLASS_NAME
            + " component state to " + enabled);
        // This alias ships with android:enabled="false", so DEFAULT still means off.
        try {
            PackageManager pm = context.getPackageManager();
            ComponentName alias = new ComponentName(context.getPackageName(),
                TermuxConstants.TERMUX_APP.HOME_LAUNCHER_ACTIVITY_CLASS_NAME);
            pm.setComponentEnabledSetting(alias,
                enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed to set HOME alias state: " + e.getMessage());
        }
    }

    public static void applyComponentStateAsync(@NonNull final Context context) {
        final Context app = context.getApplicationContext();
        new Thread() {
            @Override
            public void run() {
                applyComponentState(app);
            }
        }.start();
    }
}
