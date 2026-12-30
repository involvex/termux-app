package com.invapp.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;

import com.invapp.R;
import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Quick settings tile that runs a delayed {@code td-screen-ocr} capture.
 *
 * The tap only schedules the capture: {@link ScreenOcrCaptureService} waits
 * ({@link #CAPTURE_DELAY_MS}, override via {@code SCREEN_OCR_DELAY} seconds
 * env) so the user can close the shade and switch apps, then the API-side
 * {@code SCREENSHOT_DELAY_MS} margin lets the capture land on the target app
 * (MediaProjection consent must already be granted, otherwise the consent
 * dialog steals foreground back to Termux and the wrong screen is captured).
 *
 * Work runs in a started service, not a TileService worker thread: the QS
 * panel unbinds this service as soon as the shade closes.
 */
@RequiresApi(api = Build.VERSION_CODES.N)
public class ScreenOcrTileService extends TileService {

    /** Shell-side wait before requesting the capture, in ms. */
    @VisibleForTesting
    static final long CAPTURE_DELAY_MS = 10_000;

    /** API-side settle margin after consent, in ms (ScreenshotAPI clamps to 15000). */
    @VisibleForTesting
    static final long SCREENSHOT_DELAY_MS = 3_000;

    private static final AtomicBoolean sCaptureRunning = new AtomicBoolean(false);

    @Override
    public void onStartListening() {
        super.onStartListening();
        applyTileState(sCaptureRunning.get());
    }

    @Override
    public void onClick() {
        super.onClick();

        if (!sCaptureRunning.compareAndSet(false, true)) {
            toast(getString(R.string.tile_screen_ocr_busy), false);
            return;
        }

        applyTileState(true);
        toast(getString(R.string.tile_screen_ocr_start, CAPTURE_DELAY_MS / 1000), false);

        try {
            startService(new Intent(this, ScreenOcrCaptureService.class));
        } catch (Exception e) {
            sCaptureRunning.set(false);
            applyTileState(false);
            toast(getString(R.string.tile_screen_ocr_missing), true);
        }
    }

    private void applyTileState(boolean active) {
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }

    private void toast(@NonNull String message, boolean longDuration) {
        Toast.makeText(this, message,
            longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
    }

    static void markCaptureFinished(@NonNull Context context) {
        sCaptureRunning.set(false);
        requestListeningState(context, new ComponentName(context, ScreenOcrTileService.class));
    }

    /**
     * Runs the delayed capture under the Termux prefix. Returns the last
     * stdout line (the script echoes {@code OCR → clipboard (N chars) ...}
     * on success), or null when the helper is missing.
     */
    @Nullable
    static String runDelayedOcr() {
        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        File helper = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "td-screen-ocr");
        if (!bash.isFile() || !helper.isFile()) {
            return null;
        }

        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(
                bash.getAbsolutePath(), "-c", buildCaptureScript());
            putTermuxNativeEnv(pb);
            pb.redirectErrorStream(true);
            process = pb.start();
            boolean finished = waitForProcess(process, 180);
            String output = readFully(process.getInputStream());
            if (!finished) {
                process.destroy();
            }
            return lastNonEmptyLine(output);
        } catch (Exception e) {
            return null;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    /**
     * Env for forked native Termux binaries launched from the app process.
     * {@code PREFIX} is required: {@code td-screen-ocr} sources {@code env.sh},
     * which otherwise defaults to the stock {@code com.termux} prefix.
     */
    @VisibleForTesting
    static void putTermuxNativeEnv(@NonNull ProcessBuilder pb) {
        Map<String, String> env = pb.environment();
        env.put("PATH", TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        env.put("HOME", TermuxConstants.TERMUX_HOME_DIR_PATH);
        env.put("PREFIX", TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        env.put("LD_LIBRARY_PATH", TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH);
        env.put("TMPDIR", TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH);
        env.put("SCREENSHOT_DELAY_MS", Long.toString(SCREENSHOT_DELAY_MS));
        File redirector = new File(TermuxShellEnvironment.REDIRECTOR_PREFIX_LIB_PATH);
        if (redirector.isFile()) {
            env.put("LD_PRELOAD", TermuxShellEnvironment.REDIRECTOR_PREFIX_LIB_PATH);
        }
    }

    /**
     * Shell script run under Termux bash. Kept in one place so unit tests can
     * assert on it without spawning processes. Delay lives in the script so
     * {@code SCREEN_OCR_DELAY} matches the {@code ~/.shortcuts/screen-ocr} widget.
     */
    @VisibleForTesting
    @NonNull
    static String buildCaptureScript() {
        return "export PATH=\"$PREFIX/bin:$PATH\"\n"
            + "if ! command -v td-screen-ocr >/dev/null 2>&1; then\n"
            + "  echo 'td-screen-ocr missing — reopen InVxTermux once' >&2\n"
            + "  exit 1\n"
            + "fi\n"
            + "delay=\"${SCREEN_OCR_DELAY:-10}\"\n"
            + "sleep \"$delay\"\n"
            + "SCREENSHOT_DELAY_MS=\"${SCREENSHOT_DELAY_MS:-3000}\" td-screen-ocr\n";
    }

    /**
     * {@link Process#waitFor(long, TimeUnit)} is API 26. The tile itself is
     * API 24+, and this app still supports minSdk 21.
     */
    private static boolean waitForProcess(@NonNull Process process, int seconds)
            throws InterruptedException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return process.waitFor(seconds, TimeUnit.SECONDS);
        }
        final boolean[] done = {false};
        Thread waiter = new Thread(() -> {
            try {
                process.waitFor();
                done[0] = true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "invapp-screen-ocr-wait");
        waiter.start();
        waiter.join(seconds * 1000L);
        return done[0];
    }

    @Nullable
    private static String lastNonEmptyLine(@Nullable String output) {
        if (output == null || output.isEmpty()) {
            return null;
        }
        String[] lines = output.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (!line.isEmpty()) {
                return line.length() > 120 ? line.substring(0, 120) : line;
            }
        }
        return null;
    }

    private static String readFully(@NonNull InputStream in) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
