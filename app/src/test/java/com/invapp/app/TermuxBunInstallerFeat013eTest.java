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
 * Phase 39 / FEAT-013e: {@code td-resource-*} helpers live in
 * {@code assets/invapp/bin/} with the portable {@code #!@BASH@} marker
 * (device install via {@link TermuxBunInstaller#assetWithBashShebang}).
 * Container {@code seed.sh} skips them so the image does not grow Android
 * proot / LiteRT helpers.
 */
public class TermuxBunInstallerFeat013eTest {

    private static final String[] SHELL_HELPERS = {
        "invapp/bin/td-resource",
        "invapp/bin/td-resource-linux",
        "invapp/bin/td-resource-python",
        "invapp/bin/td-resource-qemu",
        "invapp/bin/td-resource-bun",
        "invapp/bin/td-resource-ai",
        "invapp/bin/td-resource-litert-lm",
    };

    @Test
    public void feat013eHelpers_usePortableShebang() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertTrue(asset + " must start with #!@BASH@",
                body.startsWith("#!@BASH@"));
        }
    }

    @Test
    public void feat013eHelpers_sourceSharedEnv() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertTrue(asset + " must source env.sh",
                body.contains("env.sh"));
        }
    }

    @Test
    public void feat013eHelpers_doNotHardcodeForkPrefixShebang() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertFalse(asset + " must not hardcode the InVx prefix shebang",
                body.contains("#!/data/data/com.involvex.termux_app/files/usr/bin/bash"));
            assertFalse(asset + " must not hardcode the stock Termux prefix shebang",
                body.contains("#!/data/data/com.termux/files/usr/bin/bash"));
        }
    }

    @Test
    public void feat013eHelpers_keepRedirectorPreload() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertTrue(asset + " must preload the path redirector when present",
                body.contains("libinvapp-redirector.so"));
            assertFalse(asset + " must not unset LD_PRELOAD",
                body.contains("unset LD_PRELOAD"));
        }
    }

    @Test
    public void installer_noLongerEmbedsJavaLiterals() {
        String installer = readJava("ResourceScriptsInstaller.java");
        assertFalse(installer.contains("images.linuxcontainers.org"));
        assertFalse(installer.contains("litert-lm-api"));
        assertFalse(installer.contains("static String linuxBody"));
        assertFalse(installer.contains("static String litertBody"));
        assertTrue(installer.contains("assetWithBashShebang"));
        assertTrue(installer.contains("resourceAsset"));
    }

    @Test
    public void seedSh_skipsDeviceOnlyResourceHelpers() {
        String seed = read("invapp/seed.sh");
        assertTrue(seed.contains("td-resource|td-resource-*"));
        assertTrue(seed.contains("continue"));
    }

    @Test
    public void linuxHelper_keepsPrefixClobberGuards() {
        String body = read("invapp/bin/td-resource-linux");
        assertTrue(body.contains("-b $ROOTFS/$_d:/$_d"));
        assertTrue(body.contains("refusing to extract into PREFIX"));
        assertTrue(body.contains("env LD_PRELOAD= LD_LIBRARY_PATH="));
        assertTrue(body.contains("extract overwrote host bash"));
    }

    private static String readJava(String fileName) {
        String[] roots = {
            "src/main/java/com/invapp/app",
            "app/src/main/java/com/invapp/app",
            "../app/src/main/java/com/invapp/app"
        };
        for (String root : roots) {
            File file = new File(root, fileName);
            if (file.isFile()) {
                try {
                    return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    fail("cannot read " + file + ": " + e.getMessage());
                }
            }
        }
        fail("java source not found: " + fileName);
        return null;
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
