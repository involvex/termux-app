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
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Restore host Termux files after a Linux guest extract followed absolute
 * {@code /usr} / {@code /lib} symlinks. The path redirector maps {@code /usr}
 * onto {@code $PREFIX}, so guest {@code bash}, coreutils, and OpenSSL can
 * overwrite the host prefix ({@code libc.musl} / {@code libc.so.6} link errors,
 * {@code bad interpreter}, login ENOENT).
 *
 * <p>Uses Java and the APK bootstrap zip only — Termux {@code rm} already fails
 * to link on a clobbered prefix.
 */
public final class PrefixClobberHealer {

    private static final String LOG_TAG = "PrefixClobberHealer";

    private PrefixClobberHealer() {}

    /** Idempotent; no-op on a healthy host prefix. */
    public static void healIfNeeded() {
        File prefix = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        if (!prefix.isDirectory()) {
            return;
        }
        if (!isPrefixClobbered(prefix)) {
            return;
        }
        Logger.logWarn(LOG_TAG, "Host prefix looks overwritten by a Linux guest; restoring bootstrap files");
        byte[] zipBytes;
        try {
            zipBytes = TermuxInstaller.loadZipBytes();
        } catch (Throwable t) {
            Logger.logError(LOG_TAG, "Bootstrap zip unavailable: " + t.getMessage());
            return;
        }
        if (!restoreFromBootstrapZip(prefix, zipBytes)) {
            Logger.logError(LOG_TAG, "Could not restore host prefix from bootstrap; wipe app data");
        } else {
            Logger.logInfo(LOG_TAG, "Restored host prefix files from bootstrap");
        }
    }

    static boolean isPrefixClobbered(@NonNull File prefix) {
        File bin = new File(prefix, "bin");
        File lib = new File(prefix, "lib");
        if (isSymlink(bin) || isSymlink(lib)) {
            return true;
        }
        File bash = new File(bin, "bash");
        File sh = new File(bin, "sh");
        if (new File(prefix, "var/lib/dpkg").isDirectory()
                && (!bash.isFile() || !new File(bin, "rm").exists() || !new File(bin, "ls").exists())) {
            return true;
        }
        if (TermuxShellUtils.isGuestLinuxElf(bash) || TermuxShellUtils.isGuestLinuxElf(sh)) {
            return true;
        }
        File crypto = new File(lib, "libcrypto.so.3");
        return TermuxShellUtils.isGuestLinuxSharedObject(crypto);
    }

    static boolean restoreFromBootstrapZip(@NonNull File prefix, @Nullable byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length == 0) {
            return false;
        }
        unlinkIfSymlink(new File(prefix, "bin"));
        unlinkIfSymlink(new File(prefix, "lib"));
        unlinkIfSymlink(new File(prefix, "lib64"));
        if (!new File(prefix, "bin").isDirectory() && !new File(prefix, "bin").mkdirs()) {
            return false;
        }
        if (!new File(prefix, "lib").isDirectory() && !new File(prefix, "lib").mkdirs()) {
            return false;
        }

        boolean wrote = false;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("./")) {
                    name = name.substring(2);
                }
                if ("SYMLINKS.txt".equals(name) || entry.isDirectory()) {
                    continue;
                }
                File dest = safeDest(prefix, name);
                if (dest == null) {
                    continue;
                }
                if (!needsRestore(dest)) {
                    continue;
                }
                File parent = dest.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    continue;
                }
                byte[] fileBytes;
                try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = zip.read(buf)) != -1) {
                        bos.write(buf, 0, n);
                    }
                    fileBytes = bos.toByteArray();
                }
                if (TermuxInstaller.shouldRewriteBootstrapZipEntry(name)) {
                    fileBytes = TermuxInstaller.rewriteEmbeddedPackageName(fileBytes);
                }
                if (dest.exists() && !dest.delete()) {
                    continue;
                }
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    out.write(fileBytes);
                }
                if (name.startsWith("bin/") || name.startsWith("libexec")
                        || name.startsWith("lib/apt/methods/")) {
                    chmodQuiet(dest, 0700);
                }
                wrote = true;
            }
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed restoring bootstrap files", e);
            return false;
        }
        restoreMissingBootstrapSymlinks(prefix, zipBytes);
        return wrote || !isPrefixClobbered(prefix);
    }

    static boolean needsRestore(@NonNull File dest) {
        if (!dest.exists()) {
            return true;
        }
        return TermuxShellUtils.isGuestLinuxElf(dest)
            || TermuxShellUtils.isGuestLinuxSharedObject(dest);
    }

    private static void restoreMissingBootstrapSymlinks(@NonNull File prefix, @NonNull byte[] zipBytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!"SYMLINKS.txt".equals(entry.getName())) {
                    continue;
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = zip.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                }
                String text = new String(bos.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
                for (String line : text.split("\n")) {
                    String[] parts = line.split("←");
                    if (parts.length != 2) {
                        continue;
                    }
                    File dest = safeDest(prefix, parts[1]);
                    if (dest == null || dest.exists()) {
                        continue;
                    }
                    File parent = dest.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        continue;
                    }
                    String target = parts[0].replace("/com.termux/",
                        "/" + TermuxConstants.TERMUX_PACKAGE_NAME + "/");
                    try {
                        Os.symlink(target, dest.getAbsolutePath());
                    } catch (Exception ignored) {
                        // Unit tests have no Android Os; device restore is best-effort.
                    }
                }
                return;
            }
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Could not restore bootstrap symlinks");
        }
    }

    @Nullable
    private static File safeDest(@NonNull File prefix, @NonNull String name) throws IOException {
        if (name.isEmpty() || name.contains("..")) {
            return null;
        }
        File dest = new File(prefix, name);
        String destPath = dest.getCanonicalPath();
        String rootPath = prefix.getCanonicalPath();
        if (!destPath.equals(rootPath) && !destPath.startsWith(rootPath + File.separator)) {
            return null;
        }
        return dest;
    }

    private static boolean isSymlink(@NonNull File file) {
        try {
            Os.readlink(file.getAbsolutePath());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void unlinkIfSymlink(@NonNull File file) {
        if (isSymlink(file)) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    private static void chmodQuiet(@NonNull File file, int mode) {
        try {
            Os.chmod(file.getAbsolutePath(), mode);
        } catch (Exception ignored) {
        }
    }
}
