package com.invapp.shared.view;

import android.content.Context;
import android.content.res.Configuration;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.NonNull;

/**
 * System font-scale helpers (FEAT-022b). Body UI keeps a {@link #MIN_BODY_SP} floor;
 * WebView preview of live sites stays at 100% zoom so app CSS is not double-scaled.
 */
public final class FontScaleUtils {

    /** Phase 24 / FEAT-022 body text floor (sp). */
    public static final float MIN_BODY_SP = 12f;

    private FontScaleUtils() {}

    /** Current {@link Configuration#fontScale}, or {@code 1f} if unset/invalid. */
    public static float fontScale(@NonNull Context context) {
        Configuration configuration = context.getResources().getConfiguration();
        float scale = configuration.fontScale;
        return scale > 0f ? scale : 1f;
    }

    /**
     * Pixel size of {@link #MIN_BODY_SP} at the current system font scale
     * ({@link TypedValue#COMPLEX_UNIT_SP}).
     */
    public static int bodyTextSizePx(@NonNull Context context) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            MIN_BODY_SP,
            context.getResources().getDisplayMetrics()));
    }

    /**
     * WebView {@code textZoom} percent matching system font scale (100 = default).
     * Clamped to a sane range so extreme OEM values do not blank the page.
     */
    public static int textZoomPercent(@NonNull Context context) {
        int zoom = Math.round(100f * fontScale(context));
        if (zoom < 50) {
            return 50;
        }
        if (zoom > 300) {
            return 300;
        }
        return zoom;
    }

    /** Apply the body floor as scalable SP on a {@link TextView}. */
    public static void applyBodyTextSize(@NonNull TextView view) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, MIN_BODY_SP);
    }
}
