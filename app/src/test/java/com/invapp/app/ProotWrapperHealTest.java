package com.invapp.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class ProotWrapperHealTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void relocateProotElfIfNeeded_movesBinElfToLibexec() throws Exception {
        File prefix = tempFolder.newFolder("usr");
        File bin = new File(prefix, "bin");
        File libexec = new File(prefix, "libexec");
        assertTrue(bin.mkdirs());
        assertTrue(libexec.mkdirs());
        File binProot = new File(bin, "proot");
        File realProot = new File(libexec, "proot-bin");
        writeElf(binProot);

        assertTrue(TermuxBunInstaller.relocateProotElfIfNeeded(
            binProot, realProot, prefix.getAbsolutePath()));
        assertTrue(realProot.isFile());
        assertTrue(TermuxBunInstaller.hasRealProotElf(realProot));
        assertFalse(binProot.isFile());
    }

    @Test
    public void removeProotStubIfNoElf_dropsWrapperWithoutRealBinary() throws Exception {
        File prefix = tempFolder.newFolder("usr-stub");
        File binProot = new File(prefix, "proot");
        File realProot = new File(prefix, "proot-bin");
        Files.write(binProot.toPath(),
            "#!/system/bin/sh\n# INVAPP_PROOT_WRAPPER=1\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(TermuxBunInstaller.isInvappProotWrapper(binProot));
        assertTrue(TermuxBunInstaller.removeProotStubIfNoElf(binProot, realProot));
        assertFalse(binProot.exists());
    }

    @Test
    public void removeProotStubIfNoElf_keepsWrapperWhenElfPresent() throws Exception {
        File prefix = tempFolder.newFolder("usr-real");
        File binProot = new File(prefix, "proot");
        File realProot = new File(prefix, "proot-bin");
        Files.write(binProot.toPath(),
            "#!/system/bin/sh\n# INVAPP_PROOT_WRAPPER=1\n".getBytes(StandardCharsets.UTF_8));
        writeElf(realProot);
        assertFalse(TermuxBunInstaller.removeProotStubIfNoElf(binProot, realProot));
        assertTrue(binProot.isFile());
    }

    private static void writeElf(File file) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(new byte[] {0x7f, 'E', 'L', 'F', 1, 1, 1, 0});
        }
    }
}
