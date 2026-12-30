package com.invapp.app;

import com.invapp.shared.termux.TermuxConstants;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ScreenOcrTileServiceTest {

    @Test
    public void delays_haveExpectedDefaults() {
        assertEquals(10_000, ScreenOcrTileService.CAPTURE_DELAY_MS);
        assertEquals(3_000, ScreenOcrTileService.SCREENSHOT_DELAY_MS);
    }

    @Test
    public void captureScript_runsOcrHelperWithWidgetDelay() {
        String script = ScreenOcrTileService.buildCaptureScript();
        assertTrue(script.contains("td-screen-ocr"));
        assertTrue(script.contains("SCREEN_OCR_DELAY"));
        assertTrue(script.contains("sleep \"$delay\""));
        assertTrue(script.contains("SCREENSHOT_DELAY_MS"));
    }

    @Test
    public void termuxEnv_setsPrefixAndScreenshotDelay() {
        ProcessBuilder pb = new ProcessBuilder("true");
        ScreenOcrTileService.putTermuxNativeEnv(pb);
        assertEquals(TermuxConstants.TERMUX_PREFIX_DIR_PATH, pb.environment().get("PREFIX"));
        assertEquals(TermuxConstants.TERMUX_HOME_DIR_PATH, pb.environment().get("HOME"));
        assertEquals(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, pb.environment().get("PATH"));
        assertEquals(TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH,
            pb.environment().get("LD_LIBRARY_PATH"));
        assertEquals(Long.toString(ScreenOcrTileService.SCREENSHOT_DELAY_MS),
            pb.environment().get("SCREENSHOT_DELAY_MS"));
    }
}
