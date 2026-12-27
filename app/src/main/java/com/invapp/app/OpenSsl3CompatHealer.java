package com.invapp.app;

import android.system.Os;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.termux.shell.TermuxShellUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Restore {@code libcrypto.so.3} / {@code libssl.so.3} when an OpenSSL 4 unpack
 * deleted them before {@code openssl3} could take ownership.
 *
 * <p>Uses Java and {@code /system/bin/*} only — Termux {@code rm}, {@code id},
 * and {@code curl} already fail to link on a broken prefix.
 */
public final class OpenSsl3CompatHealer {

    private static final String LOG_TAG = "OpenSsl3CompatHealer";

    private OpenSsl3CompatHealer() {}

    /** Idempotent; no-op when both SONAME files already exist. */
    public static void healIfNeeded() {
        File prefix = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        if (!prefix.isDirectory()) {
            return;
        }
        if (!missingCompatLibs(prefix)) {
            return;
        }
        Logger.logWarn(LOG_TAG, "libcrypto.so.3/libssl.so.3 missing; restoring OpenSSL 3 compat libs");
        boolean restored = restoreFromCachedDeb(prefix);
        if (missingCompatLibs(prefix)) {
            restored = restoreFromBootstrapZip(prefix, loadBootstrapZipBytes()) || restored;
        }
        if (missingCompatLibs(prefix)) {
            Logger.logError(LOG_TAG, "Could not restore libcrypto.so.3/libssl.so.3; "
                + "wipe app data or copy the libs from an openssl3 deb, then apt full-upgrade");
        } else if (restored) {
            Logger.logInfo(LOG_TAG, "Restored OpenSSL 3 compat libraries");
        }
    }

    static boolean missingCompatLibs(@NonNull File prefix) {
        File crypto = new File(prefix, "lib/libcrypto.so.3");
        File ssl = new File(prefix, "lib/libssl.so.3");
        return !crypto.exists() || !ssl.exists()
            || TermuxShellUtils.isGuestLinuxSharedObject(crypto)
            || TermuxShellUtils.isGuestLinuxSharedObject(ssl);
    }

    static boolean restoreFromCachedDeb(@NonNull File prefix) {
        File deb = findCachedOpenSsl3Deb();
        if (deb == null) {
            Logger.logWarn(LOG_TAG, "No cached openssl3 deb under apt archives");
            return false;
        }
        File work = new File(prefix, "tmp/invapp-openssl3-heal");
        try {
            deleteTree(work);
            if (!work.mkdirs() && !work.isDirectory()) {
                return false;
            }
            File dataTar = extractDebDataTar(deb, work);
            if (dataTar == null) {
                return false;
            }
            File extracted = new File(work, "root");
            if (!extracted.mkdirs() && !extracted.isDirectory()) {
                return false;
            }
            if (!extractOpenSsl3DataArchive(dataTar, extracted)) {
                return false;
            }
            return copyOpenSsl3LibsFromTree(extracted, prefix)
                || copyOpenSsl3LibsFromTree(work, prefix);
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed restoring from " + deb.getName(), e);
            return false;
        } finally {
            deleteTree(work);
        }
    }

    static boolean restoreFromBootstrapZip(@NonNull File prefix, @Nullable byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length == 0) {
            return false;
        }
        File libDir = new File(prefix, "lib");
        if (!libDir.isDirectory() && !libDir.mkdirs()) {
            return false;
        }
        boolean copied = false;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("./")) {
                    name = name.substring(2);
                }
                if (entry.isDirectory() || !isOpenSsl3LibZipEntry(name)) {
                    continue;
                }
                File dest = safeDest(prefix, name);
                if (dest == null) {
                    continue;
                }
                if (dest.exists()
                    && !TermuxShellUtils.isGuestLinuxSharedObject(dest)) {
                    continue;
                }
                if (dest.exists() && !dest.delete()) {
                    continue;
                }
                File parent = dest.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    continue;
                }
                copyStream(zip, dest);
                chmodQuiet(dest, 0755);
                copied = true;
            }
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed restoring OpenSSL 3 libs from bootstrap zip", e);
        }
        restoreOpenSsl3SymlinksFromBootstrap(prefix, zipBytes);
        return copied || !missingCompatLibs(prefix);
    }

    static boolean isOpenSsl3LibZipEntry(@NonNull String name) {
        if (!name.startsWith("lib/")) {
            return false;
        }
        String base = name.substring(4);
        if (base.contains("/")) {
            return false;
        }
        return base.startsWith("libcrypto.so.3") || base.startsWith("libssl.so.3");
    }

    @Nullable
    static File findCachedOpenSsl3Deb() {
        List<File> dirs = new ArrayList<>();
        dirs.add(new File(TermuxConstants.TERMUX_INTERNAL_PRIVATE_APP_DATA_DIR_PATH
            + "/cache/apt/archives"));
        dirs.add(new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/var/cache/apt/archives"));
        File best = null;
        for (File dir : dirs) {
            File[] files = dir.listFiles();
            if (files == null) {
                continue;
            }
            for (File file : files) {
                String name = file.getName();
                if (!file.isFile() || !name.startsWith("openssl3_") || !name.endsWith(".deb")) {
                    continue;
                }
                if (best == null || file.lastModified() > best.lastModified()) {
                    best = file;
                }
            }
        }
        return best;
    }

    @Nullable
    static File extractDebDataTar(@NonNull File deb, @NonNull File work) throws IOException {
        try (FileInputStream in = new FileInputStream(deb)) {
            byte[] magic = new byte[8];
            if (in.read(magic) != 8
                || magic[0] != '!' || magic[1] != '<' || magic[2] != 'a'
                || magic[3] != 'r' || magic[4] != 'c' || magic[5] != 'h'
                || magic[6] != '>' || magic[7] != '\n') {
                throw new IOException("Not a deb/ar archive: " + deb);
            }
            byte[] header = new byte[60];
            while (readFully(in, header) == 60) {
                String name = new String(header, 0, 16, StandardCharsets.US_ASCII).trim();
                if (name.endsWith("/")) {
                    name = name.substring(0, name.length() - 1);
                }
                int size = Integer.parseInt(new String(header, 48, 10, StandardCharsets.US_ASCII).trim());
                if (name.startsWith("data.tar")) {
                    File out = new File(work, name);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        copyStreamLimited(in, fos, size);
                    }
                    if ((size & 1) == 1) {
                        //noinspection ResultOfMethodCallIgnored
                        in.skip(1);
                    }
                    return out;
                }
                skipFully(in, size + (size & 1));
            }
        }
        return null;
    }

    static boolean extractOpenSsl3DataArchive(@NonNull File dataTar, @NonNull File destDir)
            throws IOException {
        if (dataTar.getName().endsWith(".xz")) {
            File raw = new File(dataTar.getParentFile(), "data.tar");
            if (decompressXzWithSystemBin(dataTar, raw)) {
                extractUstar(raw, destDir);
                return true;
            }
            return extractXzTarWithSystemTar(dataTar, destDir);
        }
        return extractTar(dataTar, destDir);
    }

    static boolean extractTar(@NonNull File dataTar, @NonNull File destDir) throws IOException {
        File tar = dataTar;
        String name = dataTar.getName();
        if (name.endsWith(".xz")) {
            File raw = new File(dataTar.getParentFile(), "data.tar");
            if (!decompressXzWithSystemBin(dataTar, raw)) {
                return extractXzTarWithSystemTar(dataTar, destDir);
            }
            tar = raw;
        } else if (name.endsWith(".gz")) {
            File raw = new File(dataTar.getParentFile(), "data.tar");
            try (GZIPInputStream gin = new GZIPInputStream(new FileInputStream(dataTar));
                 FileOutputStream out = new FileOutputStream(raw)) {
                copyStream(gin, out);
            }
            tar = raw;
        } else if (!name.equals("data.tar") && !name.endsWith(".tar")) {
            Logger.logWarn(LOG_TAG, "Unsupported openssl3 data archive: " + name);
            return false;
        }
        extractUstar(tar, destDir);
        return true;
    }

    static boolean decompressXzWithSystemBin(@NonNull File xzFile, @NonNull File outFile) {
        String[][] commands = new String[][] {
            {"/system/bin/xz", "-dc", xzFile.getAbsolutePath()},
            {"/system/bin/unxz", "-c", xzFile.getAbsolutePath()},
            {"/system/bin/toybox", "xz", "-dc", xzFile.getAbsolutePath()},
        };
        for (String[] cmd : commands) {
            if (!new File(cmd[0]).exists()) {
                continue;
            }
            try {
                Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                try (InputStream in = process.getInputStream();
                     FileOutputStream out = new FileOutputStream(outFile)) {
                    copyStream(in, out);
                }
                int code = process.waitFor();
                if (code == 0 && outFile.isFile() && outFile.length() > 0) {
                    return true;
                }
            } catch (Exception ignored) {
                // Try the next system binary.
            }
            //noinspection ResultOfMethodCallIgnored
            outFile.delete();
        }
        Logger.logWarn(LOG_TAG, "No /system/bin xz decompressor; will try tar -xJ / bootstrap zip");
        return false;
    }

    /** Unpack {@code .tar.xz} with {@code /system/bin/tar} when a standalone xz is missing. */
    static boolean extractXzTarWithSystemTar(@NonNull File xzFile, @Nullable File destDir) {
        if (destDir == null) {
            return false;
        }
        String[][] commands = new String[][] {
            {"/system/bin/tar", "-xJf", xzFile.getAbsolutePath(), "-C", destDir.getAbsolutePath()},
            {"/system/bin/toybox", "tar", "-xJf", xzFile.getAbsolutePath(), "-C", destDir.getAbsolutePath()},
        };
        for (String[] cmd : commands) {
            if (!new File(cmd[0]).exists()) {
                continue;
            }
            try {
                Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                drainQuiet(process.getInputStream());
                if (process.waitFor() == 0) {
                    return true;
                }
            } catch (Exception ignored) {
                // Try the next system binary.
            }
        }
        return false;
    }

    static void extractUstar(@NonNull File tarFile, @NonNull File destDir) throws IOException {
        try (FileInputStream in = new FileInputStream(tarFile)) {
            byte[] header = new byte[512];
            while (readFully(in, header) == 512) {
                if (isZeroBlock(header)) {
                    break;
                }
                String name = tarString(header, 0, 100);
                String prefix = tarString(header, 345, 155);
                if (!prefix.isEmpty()) {
                    name = prefix + "/" + name;
                }
                if (name.startsWith("./")) {
                    name = name.substring(2);
                }
                long size = parseOctal(header, 124, 12);
                char type = (char) (header[156] == 0 ? '0' : header[156]);
                File out = safeDest(destDir, name);
                if (out == null) {
                    skipFully(in, padded(size));
                    continue;
                }
                if (type == '5') {
                    //noinspection ResultOfMethodCallIgnored
                    out.mkdirs();
                    skipFully(in, padded(size));
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null) {
                    //noinspection ResultOfMethodCallIgnored
                    parent.mkdirs();
                }
                if (type == '2') {
                    String link = tarString(header, 157, 100);
                    try {
                        if (out.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            out.delete();
                        }
                        Os.symlink(link, out.getAbsolutePath());
                    } catch (Exception e) {
                        Logger.logWarn(LOG_TAG, "symlink " + name + " failed: " + e.getMessage());
                    }
                    skipFully(in, padded(size));
                    continue;
                }
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    copyStreamLimited(in, fos, size);
                }
                skipFully(in, padded(size) - size);
            }
        }
    }

    static boolean copyOpenSsl3LibsFromTree(@NonNull File extractedRoot, @NonNull File prefix) {
        File found = findLibDir(extractedRoot);
        if (found == null) {
            return false;
        }
        File destLib = new File(prefix, "lib");
        if (!destLib.isDirectory() && !destLib.mkdirs()) {
            return false;
        }
        File[] files = found.listFiles();
        if (files == null) {
            return false;
        }
        boolean copied = false;
        for (File file : files) {
            String name = file.getName();
            if (!name.startsWith("libcrypto.so.3") && !name.startsWith("libssl.so.3")) {
                continue;
            }
            File dest = new File(destLib, name);
            if (dest.exists()
                && !TermuxShellUtils.isGuestLinuxSharedObject(dest)) {
                continue;
            }
            if (dest.exists() && !dest.delete()) {
                continue;
            }
            try {
                if (isSymlink(file)) {
                    String target = readSymlink(file);
                    if (target != null) {
                        Os.symlink(target, dest.getAbsolutePath());
                        copied = true;
                        continue;
                    }
                }
                copyFile(file, dest);
                chmodQuiet(dest, 0755);
                copied = true;
            } catch (Exception e) {
                Logger.logWarn(LOG_TAG, "Could not restore " + name + ": " + e.getMessage());
            }
        }
        return copied;
    }

    @Nullable
    private static File findLibDir(@NonNull File root) {
        File direct = new File(root, "lib");
        if (direct.isDirectory()) {
            return direct;
        }
        File[] children = root.listFiles();
        if (children == null) {
            return null;
        }
        for (File child : children) {
            if (!child.isDirectory()) {
                continue;
            }
            File nested = findLibDir(child);
            if (nested != null && (new File(nested, "libcrypto.so.3").exists()
                || new File(nested, "libssl.so.3").exists()
                || hasOpenSsl3Prefix(nested))) {
                return nested;
            }
        }
        return null;
    }

    private static boolean hasOpenSsl3Prefix(@NonNull File libDir) {
        File[] files = libDir.listFiles();
        if (files == null) {
            return false;
        }
        for (File file : files) {
            String name = file.getName();
            if (name.startsWith("libcrypto.so.3") || name.startsWith("libssl.so.3")) {
                return true;
            }
        }
        return false;
    }

    private static void restoreOpenSsl3SymlinksFromBootstrap(@NonNull File prefix,
            @NonNull byte[] zipBytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!"SYMLINKS.txt".equals(entry.getName())) {
                    continue;
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                copyStream(zip, bos);
                String text = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                String[] lines = text.split("\n");
                for (String line : lines) {
                    String[] parts = line.split("←");
                    if (parts.length != 2) {
                        continue;
                    }
                    String linkPath = parts[1];
                    if (!isOpenSsl3LibZipEntry(linkPath)) {
                        continue;
                    }
                    File dest = safeDest(prefix, linkPath);
                    if (dest == null || dest.exists()) {
                        continue;
                    }
                    String target = parts[0].replace("/com.termux/",
                        "/" + TermuxConstants.TERMUX_PACKAGE_NAME + "/");
                    try {
                        Os.symlink(target, dest.getAbsolutePath());
                    } catch (Exception e) {
                        Logger.logWarn(LOG_TAG, "bootstrap symlink " + linkPath + " failed");
                    }
                }
                return;
            }
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Could not restore OpenSSL 3 symlinks from bootstrap");
        }
    }

    @Nullable
    private static byte[] loadBootstrapZipBytes() {
        try {
            return TermuxInstaller.loadZipBytes();
        } catch (Throwable t) {
            Logger.logWarn(LOG_TAG, "Bootstrap zip unavailable: " + t.getMessage());
            return null;
        }
    }

    @Nullable
    private static File safeDest(@NonNull File destDir, @NonNull String name) throws IOException {
        if (name.isEmpty() || name.contains("..")) {
            return null;
        }
        File dest = new File(destDir, name);
        String destPath = dest.getCanonicalPath();
        String rootPath = destDir.getCanonicalPath();
        if (!destPath.equals(rootPath) && !destPath.startsWith(rootPath + File.separator)) {
            return null;
        }
        return dest;
    }

    private static boolean isSymlink(@NonNull File file) {
        try {
            return !file.getAbsolutePath().equals(file.getCanonicalPath()) && file.exists()
                || file.getCanonicalFile().getParentFile() != null
                && !file.getAbsoluteFile().equals(file.getCanonicalFile())
                && !file.isDirectory();
        } catch (IOException e) {
            return false;
        }
    }

    @Nullable
    private static String readSymlink(@NonNull File file) {
        try {
            return Os.readlink(file.getAbsolutePath());
        } catch (Exception e) {
            return null;
        }
    }

    private static void copyFile(@NonNull File src, @NonNull File dest) throws IOException {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dest)) {
            copyStream(in, out);
        }
    }

    private static void copyStream(@NonNull InputStream in, @NonNull File dest) throws IOException {
        try (FileOutputStream out = new FileOutputStream(dest)) {
            copyStream(in, out);
        }
    }

    private static void copyStream(@NonNull InputStream in, @NonNull FileOutputStream out)
            throws IOException {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
    }

    private static void copyStream(@NonNull InputStream in, @NonNull ByteArrayOutputStream out)
            throws IOException {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
    }

    private static void copyStreamLimited(@NonNull InputStream in, @NonNull FileOutputStream out,
            long size) throws IOException {
        byte[] buf = new byte[8192];
        long remaining = size;
        while (remaining > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (n < 0) {
                throw new IOException("Unexpected EOF in archive");
            }
            out.write(buf, 0, n);
            remaining -= n;
        }
    }

    private static int readFully(@NonNull InputStream in, @NonNull byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) {
            int n = in.read(buf, off, buf.length - off);
            if (n < 0) {
                return off;
            }
            off += n;
        }
        return off;
    }

    private static void skipFully(@NonNull InputStream in, long count) throws IOException {
        long remaining = count;
        while (remaining > 0) {
            long skipped = in.skip(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    return;
                }
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }

    private static boolean isZeroBlock(@NonNull byte[] header) {
        for (byte b : header) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    @NonNull
    private static String tarString(@NonNull byte[] header, int off, int len) {
        int end = off;
        int max = off + len;
        while (end < max && header[end] != 0) {
            end++;
        }
        return new String(header, off, end - off, StandardCharsets.US_ASCII).trim();
    }

    private static long parseOctal(@NonNull byte[] header, int off, int len) {
        String text = tarString(header, off, len).trim();
        if (text.isEmpty()) {
            return 0;
        }
        return Long.parseLong(text, 8);
    }

    private static long padded(long size) {
        return (size + 511) & ~511L;
    }

    private static void chmodQuiet(@NonNull File file, int mode) {
        try {
            Os.chmod(file.getAbsolutePath(), mode);
        } catch (Exception ignored) {
        }
    }

    private static void drainQuiet(@NonNull InputStream in) {
        try {
            byte[] buf = new byte[1024];
            while (in.read(buf) != -1) {
                // discard
            }
        } catch (IOException ignored) {
        }
    }

    private static void deleteTree(@Nullable File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteTree(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
