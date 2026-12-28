package com.invapp.app.launcher;

import android.content.ComponentName;
import android.content.pm.PackageManager;

import com.invapp.shared.termux.TermuxConstants;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LauncherModeTest {

    @Test
    public void homeAliasDisabledWhenLauncherPrefOff() {
        android.content.Context ctx = RuntimeEnvironment.getApplication();
        assertFalse(LauncherPrefs.isSettingsEnabled(ctx));
        LauncherMode.applyComponentState(ctx);
        ComponentName alias = new ComponentName(
            ctx.getPackageName(),
            TermuxConstants.TERMUX_APP.HOME_LAUNCHER_ACTIVITY_CLASS_NAME);
        int state = ctx.getPackageManager().getComponentEnabledSetting(alias);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state);
    }

    @Test
    public void applyComponentState_enablesAliasWhenSettingsOn() {
        android.content.Context ctx = RuntimeEnvironment.getApplication();
        LauncherPrefs.setEnabledFromSettings(ctx, true);
        LauncherMode.applyComponentState(ctx);
        ComponentName alias = new ComponentName(
            ctx.getPackageName(),
            TermuxConstants.TERMUX_APP.HOME_LAUNCHER_ACTIVITY_CLASS_NAME);
        int state = ctx.getPackageManager().getComponentEnabledSetting(alias);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state);

        LauncherPrefs.setEnabledFromSettings(ctx, false);
        LauncherMode.applyComponentState(ctx);
        state = ctx.getPackageManager().getComponentEnabledSetting(alias);
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state);
    }
}
