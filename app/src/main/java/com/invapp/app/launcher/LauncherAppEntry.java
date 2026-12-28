package com.invapp.app.launcher;

import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/** One launchable app row for the drawer / dock picker. */
public final class LauncherAppEntry {

    @NonNull
    public final String label;
    @NonNull
    public final String packageName;
    @NonNull
    public final String className;
    @Nullable
    public final Drawable icon;

    public LauncherAppEntry(@NonNull String label,
                            @NonNull String packageName,
                            @NonNull String className,
                            @Nullable Drawable icon) {
        this.label = label;
        this.packageName = packageName;
        this.className = className;
        this.icon = icon;
    }

    public boolean matchesQuery(@Nullable String query) {
        if (query == null) {
            return true;
        }
        String q = query.trim().toLowerCase(Locale.getDefault());
        if (q.isEmpty()) {
            return true;
        }
        return label.toLowerCase(Locale.getDefault()).contains(q)
            || packageName.toLowerCase(Locale.ROOT).contains(q);
    }
}
