package com.invapp.app.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Process;
import android.os.UserHandle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Loads launchable apps and default dock targets. Call off the UI thread. */
public final class LauncherAppCatalog {

    private LauncherAppCatalog() {}

    /**
     * Hide this package's HOME alias / graphical home from the drawer grid.
     * The terminal activity stays listed so it can be pinned.
     */
    public static boolean shouldShowInDrawer(@Nullable String packageName,
                                             @Nullable String className,
                                             @Nullable String ownPackage) {
        if (packageName == null || className == null) {
            return false;
        }
        if (ownPackage != null && ownPackage.equals(packageName)) {
            if (className.endsWith(".HomeLauncherActivity")
                || className.endsWith(".LauncherHomeActivity")
                || className.endsWith(".HomeActivity")) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    public static List<LauncherAppEntry> loadLaunchableApps(@NonNull Context context) {
        PackageManager pm = context.getPackageManager();
        String ownPackage = context.getPackageName();
        List<LauncherAppEntry> out = new ArrayList<>();

        LauncherApps launcherApps = (LauncherApps) context.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        if (launcherApps != null) {
            UserHandle user = Process.myUserHandle();
            List<LauncherActivityInfo> activities =
                launcherApps.getActivityList(null, user);
            if (activities != null) {
                for (android.content.pm.LauncherActivityInfo info : activities) {
                    ComponentName cn = info.getComponentName();
                    if (cn == null) {
                        continue;
                    }
                    if (!shouldShowInDrawer(cn.getPackageName(), cn.getClassName(), ownPackage)) {
                        continue;
                    }
                    CharSequence labelCs = info.getLabel();
                    String label = labelCs != null ? labelCs.toString() : cn.getPackageName();
                    out.add(new LauncherAppEntry(label, cn.getPackageName(), cn.getClassName(),
                        info.getIcon(0)));
                }
            }
        }

        if (out.isEmpty()) {
            Intent launcher = new Intent(Intent.ACTION_MAIN);
            launcher.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);
            for (ResolveInfo ri : resolved) {
                ActivityInfo ai = ri.activityInfo;
                if (ai == null) {
                    continue;
                }
                if (!shouldShowInDrawer(ai.packageName, ai.name, ownPackage)) {
                    continue;
                }
                CharSequence labelCs = ri.loadLabel(pm);
                String label = labelCs != null ? labelCs.toString() : ai.packageName;
                out.add(new LauncherAppEntry(label, ai.packageName, ai.name, ri.loadIcon(pm)));
            }
        }

        final Collator collator = Collator.getInstance(Locale.getDefault());
        Collections.sort(out, new Comparator<LauncherAppEntry>() {
            @Override
            public int compare(LauncherAppEntry a, LauncherAppEntry b) {
                return collator.compare(a.label, b.label);
            }
        });
        return out;
    }

    @NonNull
    public static List<LauncherDockPin> defaultDock(@NonNull Context context) {
        List<LauncherDockPin> pins = new ArrayList<>();
        pins.add(LauncherDockPin.terminal());
        addResolved(context, pins, dialIntent(), "Phone");
        addResolved(context, pins, smsIntent(), "Messages");
        addResolved(context, pins, browserIntent(), "Browser");
        while (pins.size() < LauncherDockPin.MAX_PINS) {
            pins.add(LauncherDockPin.empty());
        }
        return pins;
    }

    @NonNull
    public static List<LauncherDockPin> loadDock(@NonNull Context context) {
        List<LauncherDockPin> stored = LauncherDockPin.parseList(LauncherPrefs.getDockSerialized(context));
        if (stored.isEmpty()) {
            stored = defaultDock(context);
            LauncherPrefs.setDockSerialized(context, LauncherDockPin.serializeList(stored));
        }
        while (stored.size() < LauncherDockPin.MAX_PINS) {
            stored.add(LauncherDockPin.empty());
        }
        if (stored.size() > LauncherDockPin.MAX_PINS) {
            stored = new ArrayList<>(stored.subList(0, LauncherDockPin.MAX_PINS));
        }
        boolean hasTerminal = false;
        for (LauncherDockPin pin : stored) {
            if (pin.isTerminal()) {
                hasTerminal = true;
                break;
            }
        }
        if (!hasTerminal) {
            stored.set(0, LauncherDockPin.terminal());
        }
        return stored;
    }

    public static void saveDock(@NonNull Context context, @NonNull List<LauncherDockPin> pins) {
        LauncherPrefs.setDockSerialized(context, LauncherDockPin.serializeList(pins));
    }

    private static void addResolved(@NonNull Context context,
                                    @NonNull List<LauncherDockPin> pins,
                                    @NonNull Intent intent,
                                    @NonNull String fallbackLabel) {
        if (pins.size() >= LauncherDockPin.MAX_PINS) {
            return;
        }
        PackageManager pm = context.getPackageManager();
        ResolveInfo ri = pm.resolveActivity(intent, 0);
        if (ri == null || ri.activityInfo == null) {
            return;
        }
        ActivityInfo ai = ri.activityInfo;
        if (!shouldShowInDrawer(ai.packageName, ai.name, context.getPackageName())
            && context.getPackageName().equals(ai.packageName)) {
            return;
        }
        CharSequence labelCs = ri.loadLabel(pm);
        String label = labelCs != null && labelCs.length() > 0 ? labelCs.toString() : fallbackLabel;
        pins.add(new LauncherDockPin(LauncherDockPin.KIND_APP, ai.packageName, ai.name, label));
    }

    @NonNull
    private static Intent dialIntent() {
        return new Intent(Intent.ACTION_DIAL);
    }

    @NonNull
    private static Intent smsIntent() {
        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("smsto:"));
        return intent;
    }

    @NonNull
    private static Intent browserIntent() {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(Uri.parse("http://"));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        return intent;
    }
}
