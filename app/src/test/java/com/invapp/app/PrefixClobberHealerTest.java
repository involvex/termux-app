package com.invapp.app;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrefixClobberHealerTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void detectsGuestBashAndMuslLibcrypto() throws Exception {
        File prefix = tempFolder.newFolder("usr");
        File bin = new File(prefix, "bin");
        File lib = new File(prefix, "lib");
        assertTrue(bin.mkdirs());
        assertTrue(lib.mkdirs());
        write(new File(bin, "bash"), guestElf("ld-musl-x86_64.so.1"));
        write(new File(lib, "libcrypto.so.3"),
            "NEEDED libc.musl-x86_64.so.1".getBytes(StandardCharsets.US_ASCII));
        assertTrue(PrefixClobberHealer.isPrefixClobbered(prefix));
    }

    @Test
    public void detectsMissingCoreutilsWithExistingDpkgDb() throws Exception {
        File prefix = tempFolder.newFolder("usr-missing-rm");
        File bin = new File(prefix, "bin");
        File lib = new File(prefix, "lib");
        File dpkg = new File(prefix, "var/lib/dpkg");
        assertTrue(bin.mkdirs());
        assertTrue(lib.mkdirs());
        assertTrue(dpkg.mkdirs());
        write(new File(bin, "bash"), guestElf("/system/bin/linker64"));
        write(new File(bin, "ls"), guestElf("/system/bin/linker64"));
        write(new File(lib, "libcrypto.so.3"), "NEEDED libc.so".getBytes(StandardCharsets.US_ASCII));
        assertTrue("missing bin/rm must trigger bootstrap restore",
            PrefixClobberHealer.isPrefixClobbered(prefix));
        write(new File(bin, "rm"), guestElf("/system/bin/linker64"));
        assertFalse(PrefixClobberHealer.isPrefixClobbered(prefix));
    }

    @Test
    public void healthyHostPrefixIsNotClobbered() throws Exception {
        File prefix = tempFolder.newFolder("usr-ok");
        File bin = new File(prefix, "bin");
        File lib = new File(prefix, "lib");
        assertTrue(bin.mkdirs());
        assertTrue(lib.mkdirs());
        write(new File(bin, "bash"), guestElf("/system/bin/linker64"));
        write(new File(lib, "libcrypto.so.3"), "NEEDED libc.so".getBytes(StandardCharsets.US_ASCII));
        assertFalse(PrefixClobberHealer.isPrefixClobbered(prefix));
    }

    @Test
    public void restoreFromBootstrapZip_replacesGuestBash() throws Exception {
        File prefix = tempFolder.newFolder("usr-restore");
        File bin = new File(prefix, "bin");
        assertTrue(bin.mkdirs());
        File bash = new File(bin, "bash");
        write(bash, guestElf("ld-linux-x86-64.so.2"));
        assertTrue(PrefixClobberHealer.needsRestore(bash));

        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(zipBytes)) {
            zip.putNextEntry(new ZipEntry("bin/bash"));
            zip.write(guestElf("/system/bin/linker64"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("SYMLINKS.txt"));
            zip.write("placeholder←bin/placeholder\n".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertTrue(PrefixClobberHealer.restoreFromBootstrapZip(prefix, zipBytes.toByteArray()));
        byte[] restored = Files.readAllBytes(bash.toPath());
        String probe = new String(restored, StandardCharsets.ISO_8859_1);
        assertTrue(probe.contains("/system/bin/linker64"));
        assertFalse(probe.contains("ld-linux"));
    }

    private static byte[] guestElf(String interp) {
        byte[] magic = new byte[] {0x7f, 'E', 'L', 'F', 0, 1, 2, 3};
        byte[] rest = interp.getBytes(StandardCharsets.US_ASCII);
        byte[] out = new byte[magic.length + rest.length];
        System.arraycopy(magic, 0, out, 0, magic.length);
        System.arraycopy(rest, 0, out, magic.length, rest.length);
        return out;
    }

    private static void write(File file, byte[] bytes) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
    }
}
