package com.invapp.app.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Isolated prefs for the opt-in graphical phone launcher.
 *
 * <p>Settings wins after the user toggles in-app. Until then,
 * {@code enable-home-screen-launcher=true} in {@code termux.properties} can
 * enable the HOME alias.
 */
public final class LauncherPrefs {

    public static final String KEY_ENABLED = "phone_launcher_enabled";
    public static final String KEY_USER_SET = "phone_launcher_user_set";
    public static final String KEY_DOCK = "phone_launcher_dock";
    public static final String KEY_WIDGETS = "phone_launcher_widgets";

    private static final String PREFS = "invapp_launcher";

    private LauncherPrefs() {}

    /**
     * Pure logic: Settings wins after the user toggles; otherwise Settings OR
     * {@code termux.properties} enables the HOME component. Default is off.
     */
    public static boolean isEffectivelyEnabled(boolean settingsEnabled,
                                               boolean settingsUserSet,
                                               boolean propertiesEnabled) {
        if (settingsUserSet) {
            return settingsEnabled;
        }
        return settingsEnabled || propertiesEnabled;
    }

    public static boolean isEnabled(@NonNull Context context, boolean propertiesEnabled) {
        SharedPreferences prefs = prefs(context);
        return isEffectivelyEnabled(
            prefs.getBoolean(KEY_ENABLED, false),
            prefs.getBoolean(KEY_USER_SET, false),
            propertiesEnabled);
    }

    public static boolean isSettingsEnabled(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static boolean isUserSet(@NonNull Context context) {
        return prefs(context).getBoolean(KEY_USER_SET, false);
    }

    /** Persist an explicit Settings toggle. Settings then wins over properties. */
    public static void setEnabledFromSettings(@NonNull Context context, boolean enabled) {
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_USER_SET, true)
            .apply();
    }

    @NonNull
    public static String getDockSerialized(@NonNull Context context) {
        String raw = prefs(context).getString(KEY_DOCK, "");
        return raw != null ? raw : "";
    }

    public static void setDockSerialized(@NonNull Context context, @Nullable String serialized) {
        prefs(context).edit().putString(KEY_DOCK, serialized != null ? serialized : "").apply();
    }

    @NonNull
    public static List<Integer> getWidgetIds(@NonNull Context context) {
        return parseWidgetIds(prefs(context).getString(KEY_WIDGETS, ""));
    }

    public static void setWidgetIds(@NonNull Context context, @NonNull List<Integer> ids) {
        prefs(context).edit().putString(KEY_WIDGETS, serializeWidgetIds(ids)).apply();
    }

    @NonNull
    public static String serializeWidgetIds(@Nullable List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            Integer id = ids.get(i);
            if (id == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id.intValue());
        }
        return sb.toString();
    }

    @NonNull
    public static List<Integer> parseWidgetIds(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String[] parts = raw.split(",");
        List<Integer> out = new ArrayList<>();
        for (String part : parts) {
            if (part == null) {
                continue;
            }
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                out.add(Integer.parseInt(trimmed));
            } catch (NumberFormatException ignored) {
                // Skip corrupt tokens.
            }
        }
        return out;
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
