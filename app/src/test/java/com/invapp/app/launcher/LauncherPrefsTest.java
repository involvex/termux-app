package com.invapp.app.launcher;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LauncherPrefsTest {

    @Test
    public void defaultOff_propertiesOrSettingsEnable() {
        assertFalse(LauncherPrefs.isEffectivelyEnabled(false, false, false));
        assertTrue(LauncherPrefs.isEffectivelyEnabled(true, false, false));
        assertTrue(LauncherPrefs.isEffectivelyEnabled(false, false, true));
        assertTrue(LauncherPrefs.isEffectivelyEnabled(true, false, true));
    }

    @Test
    public void settingsWinsAfterUserToggle() {
        assertFalse(LauncherPrefs.isEffectivelyEnabled(false, true, true));
        assertTrue(LauncherPrefs.isEffectivelyEnabled(true, true, false));
    }

    @Test
    public void prefsDefaultOff_andSettingsTogglePersists() {
        android.content.Context ctx = RuntimeEnvironment.getApplication();
        assertFalse(LauncherPrefs.isSettingsEnabled(ctx));
        assertFalse(LauncherPrefs.isUserSet(ctx));
        assertFalse(LauncherPrefs.isEnabled(ctx, false));
        assertTrue(LauncherPrefs.isEnabled(ctx, true));

        LauncherPrefs.setEnabledFromSettings(ctx, true);
        assertTrue(LauncherPrefs.isUserSet(ctx));
        assertTrue(LauncherPrefs.isEnabled(ctx, false));

        LauncherPrefs.setEnabledFromSettings(ctx, false);
        assertFalse(LauncherPrefs.isEnabled(ctx, true));
    }

    @Test
    public void widgetIds_roundTripAndSkipCorrupt() {
        assertEquals("", LauncherPrefs.serializeWidgetIds(null));
        List<Integer> parsed = LauncherPrefs.parseWidgetIds("4, x, 9,");
        assertEquals(Arrays.asList(4, 9), parsed);
        assertEquals("4,9", LauncherPrefs.serializeWidgetIds(parsed));
    }
}
