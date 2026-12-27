package com.invapp.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.invapp.shared.termux.shell.command.environment.TermuxShellEnvironment;

import org.junit.Test;

public class DpkgMaintainerScriptFixTest {

    private static final String PREFIX =
        "/data/data/com.involvex.termux_app/files/usr";

    @Test
    public void rewritesComTermuxShebang() {
        String in = "#!/data/data/com.termux/files/usr/bin/bash\n"
            + "echo ok\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(in, PREFIX);
        assertTrue(out.startsWith("#!/data/data/com.involvex.termux_app/files/usr/bin/bash\n"));
        assertTrue(out.contains("echo ok"));
    }

    @Test
    public void prependsShebangWhenMissing() {
        String in = "if [ \"$#\" = \"3\" ]; then\n"
            + "  exit 0\n"
            + "fi\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(in, PREFIX, "preinst");
        assertTrue(out.startsWith("#!" + PREFIX + "/bin/sh\nif ["));
    }

    @Test
    public void rewritesBinShShebang() {
        String in = "#!/bin/sh\n"
            + "exit 0\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(in, PREFIX);
        assertEquals("#!" + PREFIX + "/bin/sh\n"
            + "exit 0\n", out);
    }

    @Test
    public void format_healsCorruptedShebang() {
        String corrupted = "#!" + PREFIX + "/bin/sh\n1\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            corrupted, PREFIX, "format");
        assertEquals("1\n", out);
    }

    @Test
    public void format_leavesValidAlone() {
        assertEquals("1\n",
            TermuxShellEnvironment.patchDpkgMaintainerScriptText("1\n", PREFIX, "format"));
        assertTrue(TermuxShellEnvironment.isValidDpkgInfoFormat("1"));
        assertTrue(TermuxShellEnvironment.isValidDpkgInfoFormat("1\n"));
        assertFalse(TermuxShellEnvironment.isValidDpkgInfoFormat("2\n"));
        assertFalse(TermuxShellEnvironment.isValidDpkgInfoFormat(
            "#!" + PREFIX + "/bin/sh\n1\n"));
    }

    @Test
    public void format_isNotMaintainerScript() {
        assertFalse(TermuxShellEnvironment.isDpkgMaintainerScriptFileName("format"));
        assertFalse(TermuxShellEnvironment.isDpkgMaintainerScriptFileName("foo.list"));
        assertFalse(TermuxShellEnvironment.isDpkgMaintainerScriptFileName("foo.md5sums"));
        assertTrue(TermuxShellEnvironment.isDpkgMaintainerScriptFileName("preinst"));
        assertTrue(TermuxShellEnvironment.isDpkgMaintainerScriptFileName("openjdk-17.preinst"));
    }

    @Test
    public void nonScript_stripsAccidentalShebang() {
        String damaged = "#!" + PREFIX + "/bin/sh\n"
            + "/data/data/com.termux/files/usr/bin/foo\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            damaged, PREFIX, "foo.list");
        assertFalse(out.startsWith("#!"));
        assertTrue(out.startsWith("/data/data/com.termux/files/usr/bin/foo\n"));
    }

    @Test
    public void stripAccidentalDpkgShebang_onlyPrefixSh() {
        String marker = "#!" + PREFIX + "/bin/sh\n1\n";
        assertEquals("1\n",
            TermuxShellEnvironment.stripAccidentalDpkgShebang(marker, PREFIX));
        assertEquals("hello",
            TermuxShellEnvironment.stripAccidentalDpkgShebang("hello", PREFIX));
    }

    @Test
    public void triggers_stripsShebangAndAddsNewline() {
        String damaged = "#!" + PREFIX + "/bin/sh\n"
            + "interest /data/data/com.termux/files/usr/share/applications";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            damaged, PREFIX, "desktop-file-utils.triggers");
        assertFalse(out.startsWith("#!"));
        assertTrue(out.endsWith("\n"));
        assertTrue(out.contains("com.termux/"));
        assertFalse(out.contains("com.involvex.termux_app"));
    }

    @Test
    public void triggers_gluedShebangIsCorruptEmpty() {
        String glued = "#!" + PREFIX + "/bin/sh"
            + "interest /usr/share/applications";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            glued, PREFIX, "desktop-file-utils.triggers");
        assertEquals("", out);
        assertTrue(TermuxShellEnvironment.isCorruptDpkgTriggersBody(""));
        assertTrue(TermuxShellEnvironment.isDpkgLineMetaFileName("pkg.triggers"));
    }

    @Test
    public void triggers_addsMissingTrailingNewline() {
        String body = "interest /usr/share/applications";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            body, PREFIX, "desktop-file-utils.triggers");
        assertEquals("interest /usr/share/applications\n", out);
    }

    @Test
    public void list_stripsBlankLinesFromDoubleTrailingNewline() {
        String damaged = "/data/data/com.termux/files/usr/bin/attr\n\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            damaged, PREFIX, "attr-glibc.list");
        assertEquals("/data/data/com.termux/files/usr/bin/attr\n", out);
        assertFalse(out.contains("\n\n"));
    }

    @Test
    public void list_normalizesInVxPathsBackToStock() {
        String damaged = "/data/data/com.involvex.termux_app/files/usr/lib/libcrypto.so.3\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            damaged, PREFIX, "openssl.list");
        assertEquals("/data/data/com.termux/files/usr/lib/libcrypto.so.3\n", out);
        assertEquals("/data/data/com.termux/files/usr/etc/tls/openssl.cnf",
            TermuxShellEnvironment.normalizeDpkgPathMetadataToStock(
                "/data/data/com.involvex.termux_app/files/usr/etc/tls/openssl.cnf"));
    }

    @Test
    public void conffiles_keepStockPaths() {
        String body = "/data/data/com.termux/files/usr/etc/tls/openssl.cnf\n";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            body, PREFIX, "openssl.conffiles");
        assertEquals(body, out);
        assertTrue(TermuxShellEnvironment.isDpkgStockPathMetaFileName("openssl.conffiles"));
        assertTrue(TermuxShellEnvironment.isDpkgStockPathMetaFileName("status"));
    }

    @Test
    public void aptPrefixOverride_setsIschrootUnderPrefix() {
        String conf = TermuxShellEnvironment.buildAptPrefixOverrideConf(
            PREFIX, "/data/data/com.involvex.termux_app/cache/apt", PREFIX + "/var/log/apt");
        assertTrue(conf.contains("Dir::Bin::ischroot \"" + PREFIX + "/bin/ischroot\";"));
        assertTrue(conf.contains("Dir::Bin::dpkg \"" + PREFIX + "/bin/dpkg\";"));
        assertFalse(conf.contains("Dir::Bin::ischroot \"/usr/bin/ischroot\";"));
    }

    @Test
    public void list_addsSingleTrailingNewlineWithoutBlank() {
        String body = "/usr/bin/attr";
        String out = TermuxShellEnvironment.patchDpkgMaintainerScriptText(
            body, PREFIX, "attr-glibc.list");
        assertEquals("/usr/bin/attr\n", out);
        assertFalse(out.contains("\n\n"));
    }

    @Test
    public void stripEmptyDpkgListLines_removesInteriorBlanks() {
        String in = "/a\n\n/b\n\n";
        assertEquals("/a\n/b\n",
            TermuxShellEnvironment.stripEmptyDpkgListLines(in));
        assertEquals("", TermuxShellEnvironment.stripEmptyDpkgListLines("\n\n"));
        assertEquals("/a\n", TermuxShellEnvironment.stripEmptyDpkgListLines("/a"));
    }
}
