package com.invapp.shared.view;

import androidx.core.graphics.Insets;
import androidx.core.view.WindowInsetsCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EdgeToEdgeInsetsTest {

    @Test
    public void paddingUsesSystemBarsWhenImeHidden() {
        WindowInsetsCompat insets = new WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 48, 0, 24))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 0))
            .build();

        assertEquals(0, EdgeToEdgeInsets.paddingLeft(insets));
        assertEquals(48, EdgeToEdgeInsets.paddingTop(insets));
        assertEquals(0, EdgeToEdgeInsets.paddingRight(insets));
        assertEquals(24, EdgeToEdgeInsets.paddingBottom(insets));
    }

    @Test
    public void paddingBottomPrefersImeWhenKeyboardIsTallerThanNavBar() {
        WindowInsetsCompat insets = new WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(8, 40, 8, 20))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 320))
            .build();

        assertEquals(8, EdgeToEdgeInsets.paddingLeft(insets));
        assertEquals(40, EdgeToEdgeInsets.paddingTop(insets));
        assertEquals(8, EdgeToEdgeInsets.paddingRight(insets));
        assertEquals(320, EdgeToEdgeInsets.paddingBottom(insets));
    }
}
