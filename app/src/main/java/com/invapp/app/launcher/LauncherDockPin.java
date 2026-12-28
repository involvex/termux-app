package com.invapp.app.launcher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** One persisted dock slot. {@link #KIND_TERMINAL} opens {@code TermuxActivity}. */
public final class LauncherDockPin {

    public static final String KIND_TERMINAL = "terminal";
    public static final String KIND_APP = "app";
    public static final String KIND_EMPTY = "empty";

    public static final int MAX_PINS = 5;

    @NonNull
    public final String kind;
    @NonNull
    public final String packageName;
    @NonNull
    public final String className;
    @NonNull
    public final String label;

    public LauncherDockPin(@NonNull String kind,
                           @Nullable String packageName,
                           @Nullable String className,
                           @Nullable String label) {
        this.kind = kind;
        this.packageName = packageName != null ? packageName : "";
        this.className = className != null ? className : "";
        this.label = label != null ? label : "";
    }

    @NonNull
    public static LauncherDockPin terminal() {
        return new LauncherDockPin(KIND_TERMINAL, "", "", "Terminal");
    }

    @NonNull
    public static LauncherDockPin empty() {
        return new LauncherDockPin(KIND_EMPTY, "", "", "");
    }

    public boolean isTerminal() {
        return KIND_TERMINAL.equals(kind);
    }

    public boolean isEmpty() {
        return KIND_EMPTY.equals(kind) || (!isTerminal() && packageName.isEmpty());
    }

    @NonNull
    public String serialize() {
        return escape(kind) + "|" + escape(packageName) + "|" + escape(className) + "|" + escape(label);
    }

    @Nullable
    public static LauncherDockPin parse(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        String[] parts = splitEscaped(raw);
        if (parts.length < 1 || parts[0].isEmpty()) {
            return null;
        }
        String kind = parts[0];
        String pkg = parts.length > 1 ? parts[1] : "";
        String cls = parts.length > 2 ? parts[2] : "";
        String label = parts.length > 3 ? parts[3] : "";
        if (!KIND_TERMINAL.equals(kind) && !KIND_APP.equals(kind) && !KIND_EMPTY.equals(kind)) {
            return null;
        }
        return new LauncherDockPin(kind, pkg, cls, label);
    }

    @NonNull
    public static String serializeList(@Nullable List<LauncherDockPin> pins) {
        if (pins == null || pins.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int n = Math.min(pins.size(), MAX_PINS);
        for (int i = 0; i < n; i++) {
            LauncherDockPin pin = pins.get(i);
            if (pin == null) {
                pin = empty();
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(pin.serialize());
        }
        return sb.toString();
    }

    @NonNull
    public static List<LauncherDockPin> parseList(@Nullable String raw) {
        List<LauncherDockPin> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            return out;
        }
        String[] lines = raw.split("\n", -1);
        for (String line : lines) {
            if (out.size() >= MAX_PINS) {
                break;
            }
            LauncherDockPin pin = parse(line);
            if (pin != null) {
                out.add(pin);
            }
        }
        return out;
    }

    @NonNull
    private static String escape(@NonNull String value) {
        return value.replace("\\", "\\\\").replace("|", "\\|").replace("\n", "\\n");
    }

    @NonNull
    private static String[] splitEscaped(@NonNull String raw) {
        List<String> parts = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (escaped) {
                if (c == 'n') {
                    cur.append('\n');
                } else {
                    cur.append(c);
                }
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '|') {
                parts.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        parts.add(cur.toString());
        return parts.toArray(new String[0]);
    }
}
