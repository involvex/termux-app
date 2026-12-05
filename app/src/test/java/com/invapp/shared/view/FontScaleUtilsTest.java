package com.invapp.shared.view;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;

import com.invapp.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FontScaleUtilsTest {

    @Test
    public void textZoomPercent_tracksFontScale() {
        Context ctx = contextWithFontScale(1f);
        assertEquals(100, FontScaleUtils.textZoomPercent(ctx));

        ctx = contextWithFontScale(2f);
        assertEquals(200, FontScaleUtils.textZoomPercent(ctx));

        ctx = contextWithFontScale(0.85f);
        assertEquals(85, FontScaleUtils.textZoomPercent(ctx));
    }

    @Test
    public void bodyTextSizePx_honorsTwelveSpFloorAtDoubleScale() {
        Context base = contextWithFontScale(1f);
        Context doubled = contextWithFontScale(2f);
        int at1x = FontScaleUtils.bodyTextSizePx(base);
        int at2x = FontScaleUtils.bodyTextSizePx(doubled);
        assertTrue(at1x > 0);
        assertEquals(at1x * 2, at2x);
    }

    @Test
    public void terminalDefaultFontSizes_useSpSoMinGrowsWithFontScale() {
        Context base = contextWithFontScale(1f);
        Context doubled = contextWithFontScale(2f);
        int[] sizes1 = TermuxAppSharedPreferences.getDefaultFontSizes(base);
        int[] sizes2 = TermuxAppSharedPreferences.getDefaultFontSizes(doubled);
        // [0]=default, [1]=min — min must track ~12sp (fontScale aware).
        assertEquals(sizes1[0], sizes1[1]);
        assertTrue(sizes2[1] >= sizes1[1] * 2 - 2);
        assertTrue(sizes2[1] <= sizes1[1] * 2 + 2);
    }

    private static Context contextWithFontScale(float fontScale) {
        Context app = RuntimeEnvironment.getApplication();
        Configuration configuration = new Configuration(app.getResources().getConfiguration());
        configuration.fontScale = fontScale;
        // Keep density stable so SP vs DIP differences are attributable to fontScale.
        DisplayMetrics metrics = new DisplayMetrics();
        metrics.setTo(app.getResources().getDisplayMetrics());
        return app.createConfigurationContext(configuration);
    }
}
