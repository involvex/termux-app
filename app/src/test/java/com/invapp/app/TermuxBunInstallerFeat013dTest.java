package com.invapp.app;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Phase 38: {@code td-pg} / Kilo / Cline helpers live in {@code assets/invapp/bin/}
 * with the portable {@code #!@BASH@} marker (device install via
 * {@link TermuxBunInstaller#assetWithBashShebang}).
 */
public class TermuxBunInstallerFeat013dTest {

    private static final String[] SHELL_HELPERS = {
        "invapp/bin/td-pg",
        "invapp/bin/td-kilo-setup",
        "invapp/bin/kilo",
        "invapp/bin/td-cline-setup",
        "invapp/bin/cline",
    };

    private static final String[] RETIRED_TOP_LEVEL_ASSETS = {
        "td-pg.sh",
        "td-kilo-setup",
        "kilo",
        "td-cline-setup",
        "cline",
    };

    @Test
    public void feat013dHelpers_usePortableShebang() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertTrue(asset + " must start with #!@BASH@",
                body.startsWith("#!@BASH@"));
        }
    }

    @Test
    public void feat013dHelpers_sourceSharedEnv() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertTrue(asset + " must source env.sh",
                body.contains("env.sh"));
        }
    }

    @Test
    public void feat013dHelpers_doNotHardcodeForkPrefixShebang() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertFalse(asset + " must not hardcode the InVx prefix shebang",
                body.contains("#!/data/data/com.involvex.termux_app/files/usr/bin/bash"));
            assertFalse(asset + " must not hardcode the stock Termux prefix shebang",
                body.contains("#!/data/data/com.termux/files/usr/bin/bash"));
        }
    }

    @Test
    public void retiredTopLevelAssets_areGone() {
        for (String asset : RETIRED_TOP_LEVEL_ASSETS) {
            assertFalse("retired top-level asset still present: " + asset,
                assetExists(asset));
        }
    }

    @Test
    public void kiloAndClineWrappers_keepEmptyPreloadAndDnsShim() {
        assertWrapperContract(read("invapp/bin/kilo"), "kilo");
        assertWrapperContract(read("invapp/bin/cline"), "cline");
    }

    @Test
    public void kiloSetup_stillRewritesPrefixBinKilo() {
        String body = read("invapp/bin/td-kilo-setup");
        assertTrue(body.contains("_install_wrappers"));
        assertTrue(body.contains("$PREFIX/bin/kilo"));
        assertTrue(body.contains("export LD_PRELOAD="));
        assertTrue(body.contains("--preload"));
        assertTrue(body.contains("~/.kilo/bin") || body.contains("$HOME/.kilo/bin/kilo"));
    }

    private static void assertWrapperContract(String body, String name) {
        assertTrue(name + " must clear LD_PRELOAD",
            body.contains("export LD_PRELOAD="));
        assertTrue(name + " must load the DNS shim via ld-linux --preload",
            body.contains("--preload"));
        assertFalse(name + " must not put the DNS shim in LD_PRELOAD",
            body.contains("LD_PRELOAD=$PREFIX/lib/libinvapp-opencode-shim.so")
                || body.contains("LD_PRELOAD=\"$OC_SHIM\"")
                || body.contains("LD_PRELOAD=$OC_SHIM"));
    }

    private static boolean assetExists(String asset) {
        String[] roots = {"src/main/assets", "app/src/main/assets", "../app/src/main/assets"};
        for (String root : roots) {
            if (new File(root, asset).isFile()) {
                return true;
            }
        }
        return false;
    }

    private static String read(String asset) {
        String[] roots = {"src/main/assets", "app/src/main/assets", "../app/src/main/assets"};
        for (String root : roots) {
            File file = new File(root, asset);
            if (file.isFile()) {
                try {
                    return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    fail("cannot read " + file + ": " + e.getMessage());
                }
            }
        }
        fail("asset not found: " + asset);
        return null;
    }
}
