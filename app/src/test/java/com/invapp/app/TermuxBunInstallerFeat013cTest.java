package com.invapp.app;

import com.invapp.shared.termux.TermuxConstants;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * FEAT-013c: remaining shell helpers live in {@code assets/invapp/} and use the
 * portable {@code #!@BASH@} marker (device install via
 * {@link TermuxBunInstaller#assetWithBashShebang}).
 */
public class TermuxBunInstallerFeat013cTest {

    private static final String[] SHELL_HELPERS = {
        "invapp/bin/td-jdk-setup",
        "invapp/bin/invapp-openjdk-recover",
        "invapp/bin/invapp-openjdk-repack-install",
        "invapp/bin/jdk-doctor",
        "invapp/bin/td-scaffold",
        "invapp/bin/td-clone",
        "invapp/bin/termux-api-start",
        "invapp/bin/termux-api-stop",
        "invapp/bin/termux-screenshot",
        "invapp/bin/td-screen-ocr",
    };

    @Test
    public void feat013cHelpers_usePortableShebang() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertTrue(asset + " must start with #!@BASH@",
                body.startsWith("#!@BASH@"));
        }
    }

    @Test
    public void feat013cHelpers_sourceSharedEnv() {
        for (String asset : SHELL_HELPERS) {
            String body = read(asset);
            assertTrue(asset + " must source env.sh",
                body.contains("env.sh"));
        }
    }

    @Test
    public void keepalivePlaceholder_andComponentResolution() {
        String start = read("invapp/bin/termux-api-start");
        String stop = read("invapp/bin/termux-api-stop");
        assertTrue(start.contains("@KEEPALIVE_COMPONENT@"));
        assertTrue(stop.contains("@KEEPALIVE_COMPONENT@"));
        assertFalse("asset must not hardcode API applicationId",
            start.contains(TermuxConstants.TERMUX_API_PACKAGE_NAME));

        String component = TermuxBunInstaller.keepaliveComponent();
        assertTrue(component.startsWith(TermuxConstants.TERMUX_API_PACKAGE_NAME + "/"));
        assertTrue(component.endsWith(
            TermuxConstants.TERMUX_APP_JAVA_PACKAGE_NAME + ".api.KeepAliveService"));

        // Simulate install-time substitution (same replace as assetWithBashShebang).
        String resolved = start.replace("@KEEPALIVE_COMPONENT@", component);
        assertFalse(resolved.contains("@KEEPALIVE_COMPONENT@"));
        assertTrue(resolved.contains("am startservice -n " + component));
    }

    @Test
    public void containerPaths_branchOnInvappOnDevice() {
        assertTrue(read("invapp/bin/td-jdk-setup").contains("INVAPP_ON_DEVICE"));
        assertTrue(read("invapp/bin/invapp-openjdk-recover").contains("INVAPP_ON_DEVICE"));
        assertTrue(read("invapp/bin/invapp-openjdk-repack-install")
            .contains("INVAPP_ON_DEVICE"));
        assertTrue(read("invapp/bin/termux-api-start").contains("td-android-only"));
        assertTrue(read("invapp/bin/termux-api-stop").contains("td-android-only"));
        assertTrue(read("invapp/bin/termux-screenshot").contains("td-android-only"));
        assertTrue(read("invapp/bin/td-screen-ocr").contains("td-android-only"));
        assertTrue(read("invapp/bin/td-scaffold").contains("INVAPP_ON_DEVICE"));
        assertTrue(read("invapp/bin/td-clone").contains("INVAPP_ON_DEVICE"));
    }

    @Test
    public void tdScaffold_hasOfflineCreateViteCache() {
        String body = read("invapp/bin/td-scaffold");
        assertTrue(body.contains("var/td-cache"));
        assertTrue(body.contains("create-vite.tgz"));
        assertTrue(body.contains("create-vite@latest")
            || body.contains("create-vite"));
    }

    @Test
    public void openjdkRepack_doesNotEmbedStockPackageAscii() {
        String body = read("invapp/bin/invapp-openjdk-repack-install");
        assertFalse("must not embed stock package id as plain ASCII",
            body.contains("com.termux"));
        assertTrue("must decode stock id from base64",
            body.contains("Y29tLnRlcm11eA=="));
    }

    @Test
    public void vitePwaAsset_exists() {
        String body = read("invapp/libexec/invapp-vite-pwa.mjs");
        assertTrue(body.contains("VitePWA"));
        assertTrue(body.contains("0.0.0.0"));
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
