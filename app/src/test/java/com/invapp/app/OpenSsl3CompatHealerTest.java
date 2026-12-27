package com.invapp.app;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OpenSsl3CompatHealerTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void missingCompatLibs_detectsAbsentSonames() throws Exception {
        File prefix = tempFolder.newFolder("usr");
        assertTrue(OpenSsl3CompatHealer.missingCompatLibs(prefix));
        File lib = new File(prefix, "lib");
        assertTrue(lib.mkdirs());
        writeFile(new File(lib, "libcrypto.so.3"), "crypto");
        writeFile(new File(lib, "libssl.so.3"), "ssl");
        assertFalse(OpenSsl3CompatHealer.missingCompatLibs(prefix));
        writeFile(new File(lib, "libcrypto.so.3"), "NEEDED libc.musl-x86_64.so.1");
        assertTrue(OpenSsl3CompatHealer.missingCompatLibs(prefix));
    }

    @Test
    public void zipEntryFilter_matchesOpenSsl3SonamesOnly() {
        assertTrue(OpenSsl3CompatHealer.isOpenSsl3LibZipEntry("lib/libcrypto.so.3"));
        assertTrue(OpenSsl3CompatHealer.isOpenSsl3LibZipEntry("lib/libssl.so.3"));
        assertTrue(OpenSsl3CompatHealer.isOpenSsl3LibZipEntry("lib/libcrypto.so.3.0.0"));
        assertFalse(OpenSsl3CompatHealer.isOpenSsl3LibZipEntry("lib/libcrypto.so.4"));
        assertFalse(OpenSsl3CompatHealer.isOpenSsl3LibZipEntry("lib/engines-3/foo.so"));
    }

    @Test
    public void restoreFromBootstrapZip_copiesMissingSonames() throws Exception {
        File prefix = tempFolder.newFolder("usr-zip");
        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(zipBytes)) {
            zip.putNextEntry(new ZipEntry("lib/libcrypto.so.3"));
            zip.write("crypto".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("lib/libssl.so.3"));
            zip.write("ssl".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("lib/libcrypto.so.4"));
            zip.write("openssl4".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertTrue(OpenSsl3CompatHealer.restoreFromBootstrapZip(prefix, zipBytes.toByteArray()));
        assertTrue(new File(prefix, "lib/libcrypto.so.3").isFile());
        assertTrue(new File(prefix, "lib/libssl.so.3").isFile());
        assertFalse(new File(prefix, "lib/libcrypto.so.4").exists());
        assertFalse(OpenSsl3CompatHealer.missingCompatLibs(prefix));
    }

    @Test
    public void restoreFromBootstrapZip_rejectsZipSlipEntries() throws Exception {
        File prefix = tempFolder.newFolder("usr-zip-safe");
        File outside = tempFolder.newFolder("outside");
        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(zipBytes)) {
            zip.putNextEntry(new ZipEntry("lib/../../outside/pwned"));
            zip.write("pwn".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        OpenSsl3CompatHealer.restoreFromBootstrapZip(prefix, zipBytes.toByteArray());
        assertFalse(new File(outside, "pwned").exists());
    }

    @Test
    public void restoreFromGzipDeb_extractsUsrLibSonames() throws Exception {
        File prefix = tempFolder.newFolder("usr-deb");
        File work = tempFolder.newFolder("deb-work");
        byte[] tar = buildUstarWithOpenSsl3Libs();
        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(gz)) {
            gzip.write(tar);
        }
        File dataTar = new File(work, "data.tar.gz");
        writeBytes(dataTar, gz.toByteArray());
        File extracted = new File(work, "root");
        assertTrue(extracted.mkdirs());
        assertTrue(OpenSsl3CompatHealer.extractTar(dataTar, extracted));
        assertTrue(OpenSsl3CompatHealer.copyOpenSsl3LibsFromTree(extracted, prefix));
        assertTrue(new File(prefix, "lib/libcrypto.so.3").isFile());
        assertTrue(new File(prefix, "lib/libssl.so.3").isFile());
    }

    private static byte[] buildUstarWithOpenSsl3Libs() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeUstarFile(out, "data/data/com.termux/files/usr/lib/libcrypto.so.3", "crypto");
        writeUstarFile(out, "data/data/com.termux/files/usr/lib/libssl.so.3", "ssl");
        out.write(new byte[1024]);
        return out.toByteArray();
    }

    private static void writeUstarFile(ByteArrayOutputStream out, String name, String body)
            throws Exception {
        byte[] header = new byte[512];
        byte[] nameBytes = name.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(nameBytes, 0, header, 0, nameBytes.length);
        writeOctal(header, 100, 8, 0644);
        writeOctal(header, 108, 8, 0);
        writeOctal(header, 116, 8, 0);
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        writeOctal(header, 124, 12, payload.length);
        writeOctal(header, 136, 12, 0);
        header[156] = '0';
        byte[] magic = "ustar".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, header, 257, magic.length);
        header[263] = '0';
        header[264] = '0';
        for (int i = 148; i < 156; i++) {
            header[i] = ' ';
        }
        int sum = 0;
        for (byte b : header) {
            sum += b & 0xff;
        }
        writeOctal(header, 148, 8, sum);
        out.write(header);
        out.write(payload);
        int pad = (512 - (payload.length % 512)) % 512;
        if (pad > 0) {
            out.write(new byte[pad]);
        }
    }

    private static void writeOctal(byte[] header, int off, int len, long value) {
        String oct = Long.toOctalString(value);
        int digits = len - 1;
        String padded = String.format("%" + digits + "s", oct).replace(' ', '0');
        byte[] bytes = padded.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(bytes, 0, header, off, Math.min(digits, bytes.length));
        header[off + digits] = 0;
    }

    private static void writeFile(File file, String body) throws Exception {
        writeBytes(file, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void writeBytes(File file, byte[] bytes) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
    }
}
