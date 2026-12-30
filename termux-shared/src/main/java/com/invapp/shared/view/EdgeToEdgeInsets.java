package com.invapp.shared.view;

import android.app.Activity;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Applies Android 15 edge-to-edge system-bar and IME padding to an activity's
 * content root. Call after {@link Activity#setContentView(int)}.
 *
 * <p>Activities that already pad insets themselves (Settings, Preview, the
 * phone launcher) must not call this. {@code TermuxActivity} keeps the Phase 25
 * decor-fitting keyboard path and opts the terminal theme out of enforced
 * edge-to-edge while {@code targetSdk} is 35.
 */
public final class EdgeToEdgeInsets {

    private EdgeToEdgeInsets() {}

    /**
     * Draw behind the system bars and pad {@code android.R.id.content} so
     * toolbars and lists stay clear of the status bar, navigation bar, display
     * cutout, and IME.
     */
    public static void applySystemBarsAndIme(@NonNull Activity activity) {
        if (activity.getWindow() == null) {
            return;
        }
        if (activity instanceof AppCompatActivity) {
            EdgeToEdge.enable((AppCompatActivity) activity);
        } else {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
        }
        final View content = activity.findViewById(android.R.id.content);
        if (content == null) {
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            v.setPadding(
                paddingLeft(insets),
                paddingTop(insets),
                paddingRight(insets),
                paddingBottom(insets));
            return insets;
        });
        ViewCompat.requestApplyInsets(content);
    }

    static int paddingLeft(@NonNull WindowInsetsCompat insets) {
        return barAndCutout(insets).left;
    }

    static int paddingTop(@NonNull WindowInsetsCompat insets) {
        return barAndCutout(insets).top;
    }

    static int paddingRight(@NonNull WindowInsetsCompat insets) {
        return barAndCutout(insets).right;
    }

    static int paddingBottom(@NonNull WindowInsetsCompat insets) {
        Insets bars = barAndCutout(insets);
        Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
        return Math.max(bars.bottom, ime.bottom);
    }

    @NonNull
    private static Insets barAndCutout(@NonNull WindowInsetsCompat insets) {
        return insets.getInsets(
            WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
    }
}
