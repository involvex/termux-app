package com.invapp.app.launcher;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LauncherDockPinTest {

    @Test
    public void serializeParse_roundTripWithEscapes() {
        LauncherDockPin pin = new LauncherDockPin(
            LauncherDockPin.KIND_APP, "com.example", "com.example.Main", "A|B\\C");
        LauncherDockPin parsed = LauncherDockPin.parse(pin.serialize());
        assertNotNull(parsed);
        assertEquals(LauncherDockPin.KIND_APP, parsed.kind);
        assertEquals("com.example", parsed.packageName);
        assertEquals("com.example.Main", parsed.className);
        assertEquals("A|B\\C", parsed.label);
    }

    @Test
    public void parseList_keepsTerminalAndCapsAtMax() {
        String raw = LauncherDockPin.serializeList(Arrays.asList(
            LauncherDockPin.terminal(),
            new LauncherDockPin(LauncherDockPin.KIND_APP, "pkg", "cls", "App"),
            LauncherDockPin.empty()));
        List<LauncherDockPin> pins = LauncherDockPin.parseList(raw);
        assertEquals(3, pins.size());
        assertTrue(pins.get(0).isTerminal());
        assertEquals("App", pins.get(1).label);
        assertTrue(pins.get(2).isEmpty());
        assertNull(LauncherDockPin.parse(""));
        assertNull(LauncherDockPin.parse("unknown|a|b|c"));
    }

    @Test
    public void drawerFilter_hidesHomeAliasKeepsTerminal() {
        String own = "com.involvex.termux_app";
        assertFalse(LauncherAppCatalog.shouldShowInDrawer(
            own, "com.invapp.app.HomeLauncherActivity", own));
        assertFalse(LauncherAppCatalog.shouldShowInDrawer(
            own, "com.invapp.app.launcher.LauncherHomeActivity", own));
        assertTrue(LauncherAppCatalog.shouldShowInDrawer(
            own, "com.invapp.app.TermuxActivity", own));
        assertTrue(LauncherAppCatalog.shouldShowInDrawer(
            "com.android.chrome", "com.google.android.apps.chrome.Main", own));
        assertFalse(LauncherAppCatalog.shouldShowInDrawer(null, "x", own));
    }

    @Test
    public void drawerQuery_matchesLabelAndPackage() {
        LauncherAppEntry chrome = new LauncherAppEntry(
            "Chrome", "com.android.chrome", "com.android.chrome.Main", null);
        assertTrue(chrome.matchesQuery(null));
        assertTrue(chrome.matchesQuery("  "));
        assertTrue(chrome.matchesQuery("chr"));
        assertTrue(chrome.matchesQuery("ANDROID.CHROME"));
        assertFalse(chrome.matchesQuery("firefox"));
    }
}
