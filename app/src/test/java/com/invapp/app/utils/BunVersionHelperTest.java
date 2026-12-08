package com.invapp.app.utils;

import com.invapp.BuildConfig;
import com.invapp.app.TermuxBunInstaller;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class BunVersionHelperTest {

    private static final Pattern VERSION_FIELD = Pattern.compile(
        "\"version\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ARTIFACT_KEY = Pattern.compile(
        "\"(bun-linux-[^\"]+-android\\.zip)\"\\s*:");

    @Test
    public void isMismatch_detectsStampVsBundled() {
        assertTrue(BunVersionHelper.isMismatch("1.4.3", "1.4.3", "1.4.4"));
        assertFalse(BunVersionHelper.isMismatch("1.4.4", "1.4.4", "1.4.4"));
    }

    @Test
    public void isMismatch_detectsRunningVsStamp() {
        assertTrue(BunVersionHelper.isMismatch("1.4.4", "1.3.0", "1.4.4"));
        assertFalse(BunVersionHelper.isMismatch(null, null, "1.4.4"));
    }

    @Test
    public void collect_readsStampFile() throws Exception {
        File dir = new File(System.getProperty("java.io.tmpdir"),
            "bun-version-test-" + System.nanoTime());
        File stampDir = new File(dir, "var/lib/invapp");
        assertTrue(stampDir.mkdirs());
        File stamp = new File(stampDir, "bun.version");
        try (FileOutputStream out = new FileOutputStream(stamp)) {
            out.write("1.4.4".getBytes(StandardCharsets.UTF_8));
        }
        File libexecDir = new File(dir, "libexec");
        assertTrue(libexecDir.mkdirs());
        File bun = new File(libexecDir, "bun");
        assertTrue(bun.createNewFile());
        bun.setExecutable(true);

        BunVersionHelper.Report report = BunVersionHelper.collect(dir.getAbsolutePath(), "1.4.4");
        assertEquals("1.4.4", report.bundledExpected);
        assertEquals("1.4.4", report.stamped);
        assertTrue(report.libexecPresent);
        assertFalse(report.mismatch);

        // cleanup
        //noinspection ResultOfMethodCallIgnored
        bun.delete();
        //noinspection ResultOfMethodCallIgnored
        stamp.delete();
        //noinspection ResultOfMethodCallIgnored
        stampDir.delete();
        //noinspection ResultOfMethodCallIgnored
        libexecDir.delete();
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    @Test
    public void readStamp_missingFile() {
        assertNull(BunVersionHelper.readStamp(new File("/no/such/bun.version")));
    }

    /**
     * FEAT-006b: {@code bun-versions.json} must drive {@link BuildConfig#BUNDLED_BUN_VERSION}
     * and the installer alias — no reintroduced hardcode.
     */
    @Test
    public void bundledPin_matchesBunVersionsJson() throws Exception {
        File manifest = new File("bun-versions.json");
        if (!manifest.isFile()) {
            manifest = new File("app/bun-versions.json");
        }
        assertTrue("bun-versions.json missing (cwd=" + new File(".").getAbsolutePath() + ")",
            manifest.isFile());

        String json = new String(Files.readAllBytes(manifest.toPath()),
            StandardCharsets.UTF_8);
        Matcher versionMatch = VERSION_FIELD.matcher(json);
        if (!versionMatch.find()) {
            fail("bun-versions.json missing \"version\" field");
        }
        String jsonVersion = versionMatch.group(1);

        assertEquals(jsonVersion, BuildConfig.BUNDLED_BUN_VERSION);
        assertEquals(jsonVersion, TermuxBunInstaller.BUNDLED_BUN_VERSION);

        Matcher artifacts = ARTIFACT_KEY.matcher(json);
        assertTrue(artifacts.find());
        String first = artifacts.group(1);
        assertTrue(artifacts.find());
        String second = artifacts.group(1);
        assertTrue(first.contains("aarch64") || second.contains("aarch64"));
        assertTrue(first.contains("x64") || second.contains("x64"));
        assertFalse(artifacts.find());
    }
}
