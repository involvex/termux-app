package com.invapp.shared.termux.shell;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.invapp.shared.errors.Error;
import com.invapp.shared.file.filesystem.FileTypes;
import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.file.FileUtils;
import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.settings.properties.TermuxAppSharedProperties;

import org.apache.commons.io.filefilter.TrueFileFilter;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class TermuxShellUtils {

    private static final String LOG_TAG = "TermuxShellUtils";

    /**
     * Setup shell command arguments for the execute. The file interpreter may be prefixed to
     * command arguments if needed.
     */
    @NonNull
    public static String[] setupShellCommandArguments(@NonNull String executable, @Nullable String[] arguments) {
        // The file to execute may either be:
        // - An elf file, in which we execute it directly.
        // - A script file without shebang, which we execute with our standard shell $PREFIX/bin/sh instead of the
        //   system /system/bin/sh. The system shell may vary and may not work at all due to LD_LIBRARY_PATH.
        // - A file with shebang, which we try to handle with e.g. /bin/foo -> $PREFIX/bin/foo.
        String interpreter = null;
        try {
            File file = new File(executable);
            try (FileInputStream in = new FileInputStream(file)) {
                byte[] buffer = new byte[256];
                int bytesRead = in.read(buffer);
                if (bytesRead > 4) {
                    if (buffer[0] == 0x7F && buffer[1] == 'E' && buffer[2] == 'L' && buffer[3] == 'F') {
                        // Elf file, do nothing.
                    } else if (buffer[0] == '#' && buffer[1] == '!') {
                        // Try to parse shebang.
                        StringBuilder builder = new StringBuilder();
                        for (int i = 2; i < bytesRead; i++) {
                            char c = (char) buffer[i];
                            if (c == ' ' || c == '\n' || c == '\r') {
                                if (builder.length() == 0) {
                                    // Skip whitespace after shebang.
                                } else {
                                    // End of shebang.
                                    String shebangExecutable = builder.toString();
                                    interpreter = resolveScriptInterpreter(shebangExecutable);
                                    break;
                                }
                            } else {
                                builder.append(c);
                            }
                        }
                    } else {
                        // No shebang and no ELF, use standard shell.
                        interpreter = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh";
                    }
                }
            }
        } catch (IOException e) {
            // Ignore.
        }

        List<String> result = new ArrayList<>();
        if (interpreter != null) result.add(interpreter);
        result.add(executable);
        if (arguments != null) Collections.addAll(result, arguments);
        return result.toArray(new String[0]);
    }

    /**
     * Map a shebang interpreter onto this prefix. Kernel shebang lookup ignores
     * {@code LD_PRELOAD}, so a stock {@code com.termux} path or a missing
     * interpreter must run as {@code $PREFIX/bin/sh} with the script as argv.
     *
     * @return interpreter to prefix, or {@code null} to exec the file directly
     */
    @Nullable
    public static String resolveScriptInterpreter(@NonNull String shebangExecutable) {
        if (shebangExecutable.startsWith("/usr") || shebangExecutable.startsWith("/bin")) {
            String[] parts = shebangExecutable.split("/");
            String binary = parts[parts.length - 1];
            return TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/" + binary;
        }
        if (shebangPointsAtStockTermux(shebangExecutable)
            || !new File(shebangExecutable).exists()
            || isGuestLinuxElf(new File(shebangExecutable))) {
            return hostPrefixShell();
        }
        return null;
    }

    /**
     * {@code $PREFIX/bin/sh} when it is a host binary, otherwise
     * {@code /system/bin/sh} so a guest-overwritten prefix can still start.
     */
    @NonNull
    public static String hostPrefixShell() {
        File prefixSh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        if (prefixSh.isFile() && isGuestLinuxElf(prefixSh)) {
            return "/system/bin/sh";
        }
        return TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh";
    }

    /**
     * True for a Linux guest ELF ({@code ld-linux} / {@code ld-musl}).
     * Termux binaries use the Android linker instead.
     */
    public static boolean isGuestLinuxElf(@Nullable File file) {
        String probe = readFileProbe(file, 4096);
        if (probe == null || probe.length() < 4) {
            return false;
        }
        if (probe.charAt(0) != 0x7f || probe.charAt(1) != 'E'
            || probe.charAt(2) != 'L' || probe.charAt(3) != 'F') {
            return false;
        }
        return probe.contains("ld-linux") || probe.contains("ld-musl");
    }

    /**
     * True when a shared object was built for glibc or musl rather than Bionic.
     */
    public static boolean isGuestLinuxSharedObject(@Nullable File file) {
        String probe = readFileProbe(file, 16384);
        if (probe == null) {
            return false;
        }
        return probe.contains("libc.musl") || probe.contains("libc.so.6");
    }

    /** Executable that the Android kernel can actually start. */
    public static boolean isHostRunnableFile(@Nullable File file) {
        return file != null && file.exists() && file.canExecute() && !isGuestLinuxElf(file);
    }

    @Nullable
    private static String readFileProbe(@Nullable File file, int maxBytes) {
        if (file == null || !file.isFile()) {
            return null;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[maxBytes];
            int n = in.read(buf);
            if (n <= 0) {
                return null;
            }
            return new String(buf, 0, n, java.nio.charset.StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            return null;
        }
    }

    /** True when the shebang still names the inaccessible stock Termux tree. */
    public static boolean shebangPointsAtStockTermux(@NonNull String shebangExecutable) {
        return shebangExecutable.contains("/com.termux/")
            || shebangExecutable.contains("/com.termux");
    }

    /**
     * Whether {@code $PREFIX/bin/login} can start a session. A leftover stock
     * shebang is usable when the remap target {@code $PREFIX/bin/sh} exists.
     */
    public static boolean canStartLoginScript(@NonNull File loginFile) {
        if (!loginFile.isFile() || !loginFile.canExecute()) {
            return false;
        }
        if (isGuestLinuxElf(loginFile)) {
            return false;
        }
        try (FileInputStream in = new FileInputStream(loginFile)) {
            byte[] buffer = new byte[256];
            int bytesRead = in.read(buffer);
            if (bytesRead >= 4
                && buffer[0] == 0x7F && buffer[1] == 'E' && buffer[2] == 'L' && buffer[3] == 'F') {
                return isHostRunnableFile(loginFile);
            }
            File prefixSh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
            if (isHostRunnableFile(prefixSh)) {
                return true;
            }
            if (bytesRead > 2 && buffer[0] == '#' && buffer[1] == '!') {
                StringBuilder builder = new StringBuilder();
                for (int i = 2; i < bytesRead; i++) {
                    char c = (char) buffer[i];
                    if (c == ' ' || c == '\n' || c == '\r') {
                        if (builder.length() == 0) {
                            continue;
                        }
                        break;
                    }
                    builder.append(c);
                }
                String shebang = builder.toString();
                if (!shebang.isEmpty()) {
                    String mapped = shebang;
                    if (shebangPointsAtStockTermux(shebang)) {
                        mapped = shebang.replace("/com.termux/",
                            "/" + TermuxConstants.TERMUX_PACKAGE_NAME + "/");
                    }
                    if (isHostRunnableFile(new File(mapped))
                        || isHostRunnableFile(new File(shebang))) {
                        return true;
                    }
                    String remapped = resolveScriptInterpreter(shebang);
                    if (remapped != null && isHostRunnableFile(new File(remapped))) {
                        return true;
                    }
                }
            } else {
                // No shebang: setupShellCommandArguments uses $PREFIX/bin/sh.
                return isHostRunnableFile(prefixSh);
            }
        } catch (IOException e) {
            return false;
        }
        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        return isHostRunnableFile(bash);
    }

    /** Clear files under {@link TermuxConstants#TERMUX_TMP_PREFIX_DIR_PATH}. */
    public static void clearTermuxTMPDIR(boolean onlyIfExists) {
        // Existence check before clearing may be required since clearDirectory() will automatically
        // re-create empty directory if doesn't exist, which should not be done for things like
        // termux-reset (d6eb5e35). Moreover, TMPDIR must be a directory and not a symlink, this can
        // also allow users who don't want TMPDIR to be cleared automatically on termux exit, since
        // it may remove files still being used by background processes (#1159).
        if(onlyIfExists && !FileUtils.directoryFileExists(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH, false))
            return;

        Error error;

        TermuxAppSharedProperties properties = TermuxAppSharedProperties.getProperties();
        int days = properties.getDeleteTMPDIRFilesOlderThanXDaysOnExit();

        // Disable currently until FileUtils.deleteFilesOlderThanXDays() is fixed.
        if (days > 0)
            days = 0;

        if (days < 0) {
            Logger.logInfo(LOG_TAG, "Not clearing termux $TMPDIR");
        } else if (days == 0) {
            error = FileUtils.clearDirectory("$TMPDIR",
                FileUtils.getCanonicalPath(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH, null));
            if (error != null) {
                Logger.logErrorExtended(LOG_TAG, "Failed to clear termux $TMPDIR\n" + error);
            }
        } else {
            error = FileUtils.deleteFilesOlderThanXDays("$TMPDIR",
                FileUtils.getCanonicalPath(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH, null),
                TrueFileFilter.INSTANCE, days, true, FileTypes.FILE_TYPE_ANY_FLAGS);
            if (error != null) {
                Logger.logErrorExtended(LOG_TAG, "Failed to delete files from termux $TMPDIR older than " + days + " days\n" + error);
            }
        }
    }

}
