package com.invapp.app.utils;

import android.content.Context;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * OpenCode / {@code td-ai} session status for the drawer AI controls.
 *
 * <p>Detects install presence and whether the Preview port is already listening,
 * and can SIGTERM listeners on that port (same app UID as Termux sessions).
 * Health checks use loopback; {@code td-ai} defaults to loopback and may bind
 * {@code 0.0.0.0} when LAN is opted in.
 */
public final class AiSessionHelper {

    public enum Status {
        /** {@code opencode} binary not found under PREFIX or {@code ~/.bun/bin}. */
        MISSING,
        /** Installed but nothing listening on the AI Preview port. */
        INSTALLED,
        /** Port is accepting connections — open Preview only. */
        READY
    }

    private static final int TCP_LISTEN = 0x0A;
    private static final int CONNECT_TIMEOUT_MS = 250;
    private static final int HEALTH_CONNECT_TIMEOUT_MS = 400;
    private static final int HEALTH_READ_TIMEOUT_MS = 800;
    /** Default wait when starting {@code td-ai} before opening Preview. */
    public static final int DEFAULT_HEALTH_WAIT_MS = 45_000;
    private static final Pattern ERROR_LINE = Pattern.compile(
        "(?i).*(error|errno|exception|failed|fatal|EACCES|EPERM|SIGSYS|EADDRINUSE|"
            + "not found|AI_APICallError|Failed to fetch models\\.dev|"
            + "getifaddrs|version ['`]LIBC['`] not found).*");

    private static final String LOG_TAG = "AiSessionHelper";

    /**
     * True when this app process started OpenCode via drawer/AI Doctor
     * {@code td-ai} (not an externally started server). Cleared on stop.
     */
    private static final AtomicBoolean sStartedByApp = new AtomicBoolean(false);

    private AiSessionHelper() {}

    /** Record that the app injected/started {@code td-ai} in this process. */
    public static void markStartedByApp() {
        sStartedByApp.set(true);
    }

    /** Clear the “started by app” bit (manual Stop AI / successful auto-stop). */
    public static void clearStartedByApp() {
        sStartedByApp.set(false);
    }

    @VisibleForTesting
    public static boolean wasStartedByApp() {
        return sStartedByApp.get();
    }

    /**
     * Best-effort: leftover Cursor {@code agent worker} process is running.
     * Grok Build has no cloud worker; this only protects older installs.
     */
    public static boolean isAgentWorkerRunning() {
        File proc = new File("/proc");
        File[] entries = proc.listFiles();
        if (entries == null) {
            return false;
        }
        for (File entry : entries) {
            if (!entry.isDirectory()) {
                continue;
            }
            try {
                Integer.parseInt(entry.getName());
            } catch (NumberFormatException e) {
                continue;
            }
            String flat = readProcCmdlineFlat(new File(entry, "cmdline"));
            if (flat == null || flat.isEmpty()) {
                continue;
            }
            String lower = flat.toLowerCase(Locale.US);
            if (lower.contains("agent worker")
                || (lower.contains("cursor-agent") && lower.contains("worker"))) {
                return true;
            }
        }
        return false;
    }

    /**
     * FEAT-010b: if the opt-in pref is on, this process started OpenCode, and
     * no leftover Cursor agent-worker is running, stop listeners on the AI Preview port.
     */
    public static void maybeStopOnBackground(@NonNull Context context) {
        if (!AiPrefs.isStopOnBackground(context)) {
            return;
        }
        if (!sStartedByApp.get()) {
            return;
        }
        if (isAgentWorkerRunning()) {
            Logger.logDebug(LOG_TAG, "Skip stop-on-background: agent worker running");
            return;
        }
        int killed = stopAi(WorkflowHelper.AI_PREVIEW_PORT);
        clearStartedByApp();
        Logger.logInfo(LOG_TAG, "Stop-on-background: stopped AI (killed=" + killed + ")");
    }

    @Nullable
    private static String readProcCmdlineFlat(@NonNull File cmdline) {
        if (!cmdline.canRead()) {
            return null;
        }
        byte[] buf = new byte[4096];
        int n;
        try (FileInputStream in = new FileInputStream(cmdline)) {
            n = in.read(buf);
        } catch (Exception e) {
            return null;
        }
        if (n <= 0) {
            return null;
        }
        for (int i = 0; i < n; i++) {
            if (buf[i] == 0) {
                buf[i] = ' ';
            }
        }
        return new String(buf, 0, n, StandardCharsets.UTF_8).trim();
    }

    @NonNull
    public static Status probe() {
        return probe(WorkflowHelper.AI_PREVIEW_PORT);
    }

    @NonNull
    public static Status probe(int port) {
        // Prefer V2 OpenAPI info (GET /api/info, {"data":...}) over bare TCP —
        // Preview must talk to a live OpenCode server, not an unrelated :4000.
        // V1 /global/health is kept as a fallback for 1.18.x binaries.
        if (isOpenCodeHealthy(port)) {
            return Status.READY;
        }
        if (isOpenCodeInstalled()) {
            return Status.INSTALLED;
        }
        return Status.MISSING;
    }

    /**
     * V2 {@code GET http://127.0.0.1:port/api/info} (enveloped {@code {"data":...}}),
     * falling back to V1 {@code GET .../global/health} containing {@code healthy}.
     * Sends Basic auth from {@code ~/.config/opencode/service.json} when present
     * (V2 servers require it; V1 ignores unknown headers).
     */
    public static boolean isOpenCodeHealthy(int port) {
        if (port < 1 || port > 65535) {
            return false;
        }
        if (isApiInfoHealthy(port) || isLegacyHealthHealthy(port)) {
            return true;
        }
        return false;
    }

    /** V2 info probe: any 2xx with a {@code data} envelope or version field. */
    public static boolean isApiInfoHealthy(int port) {
        String body = getHttpBody(WorkflowHelper.aiInfoUrl(port));
        if (body == null) {
            return false;
        }
        String lower = body.toLowerCase(Locale.US);
        return lower.contains("\"data\"") || lower.contains("version");
    }

    /** V1 health probe: body contains {@code healthy}. */
    public static boolean isLegacyHealthHealthy(int port) {
        String body = getHttpBody(WorkflowHelper.aiHealthUrl(port));
        if (body == null) {
            return false;
        }
        return body.toLowerCase(Locale.US).contains("healthy");
    }

    @Nullable
    private static String getHttpBody(@NonNull String urlString) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlString);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(HEALTH_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(HEALTH_READ_TIMEOUT_MS);
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false);
            String password = readServicePassword();
            if (password != null && !password.isEmpty()) {
                String creds = "opencode:" + password;
                String basic = android.util.Base64.encodeToString(
                    creds.getBytes(StandardCharsets.UTF_8),
                    android.util.Base64.NO_WRAP);
                conn.setRequestProperty("Authorization", "Basic " + basic);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return null;
            }
            InputStream in = conn.getInputStream();
            if (in == null) {
                return null;
            }
            StringBuilder sb = new StringBuilder(256);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                char[] buf = new char[512];
                int n;
                while ((n = reader.read(buf)) >= 0 && sb.length() < 2048) {
                    sb.append(buf, 0, n);
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * V2 service password from {@code ~/.config/opencode/service.json}
     * ({@code {"password":"..."}}). Null when absent/unreadable.
     */
    @Nullable
    public static String readServicePassword() {
        try {
            File f = new File(TermuxConstants.TERMUX_HOME_DIR_PATH,
                ".config/opencode/service.json");
            if (!f.isFile()) {
                return null;
            }
            byte[] buf = new byte[(int) Math.min(f.length(), 8 * 1024)];
            int n;
            try (InputStream in = new java.io.FileInputStream(f)) {
                n = in.read(buf);
            }
            if (n <= 0) {
                return null;
            }
            String json = new String(buf, 0, n, StandardCharsets.UTF_8);
            int key = json.indexOf("\"password\"");
            if (key < 0) {
                return null;
            }
            int colon = json.indexOf(':', key);
            if (colon < 0) {
                return null;
            }
            int q1 = json.indexOf('"', colon + 1);
            if (q1 < 0) {
                return null;
            }
            int q2 = json.indexOf('"', q1 + 1);
            if (q2 < 0) {
                return null;
            }
            String pw = json.substring(q1 + 1, q2);
            return pw.isEmpty() ? null : pw;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Poll {@link #isOpenCodeHealthy(int)} until true or {@code timeoutMs}.
     *
     * @return true if healthy within the timeout
     */
    public static boolean waitUntilHealthy(int port, int timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(0, timeoutMs);
        while (System.currentTimeMillis() < deadline) {
            if (isOpenCodeHealthy(port)) {
                return true;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return isOpenCodeHealthy(port);
            }
        }
        return isOpenCodeHealthy(port);
    }

    /**
     * True if something accepts TCP on loopback {@code port}. Prefers
     * {@code /proc/net/tcp*} scan; falls back to a short connect attempt
     * when {@code /proc} is unreadable.
     */
    public static boolean isPortListening(int port) {
        if (port < 1 || port > 65535) {
            return false;
        }
        try {
            if (LocalhostPortScanner.scanListeningPorts().contains(port)) {
                return true;
            }
        } catch (Exception ignored) {
            // fall through to connect probe
        }
        return canConnectLoopback(port);
    }

    private static boolean canConnectLoopback(int port) {
        Socket socket = null;
        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress("127.0.0.1", port), CONNECT_TIMEOUT_MS);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
    }

    /**
     * True if an {@code opencode} executable exists where {@code td-ai} looks.
     * Ignores leftover bun JS stubs that print “postinstall script was not run”.
     */
    public static boolean isOpenCodeInstalled() {
        return resolveOpenCodeBinary() != null;
    }

    /**
     * Absolute path of a usable {@code opencode} binary, or null when missing/stub.
     */
    @Nullable
    public static String resolveOpenCodeBinary() {
        String bin = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH;
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        String[] candidates = {
            bin + "/opencode",
            home + "/.bun/bin/opencode",
            bin + "/opencode-native",
            home + "/.bun/bin/opencode-native",
            bin + "/opencode-cli",
            home + "/.bun/bin/opencode-cli",
            bin + "/opencode-ai",
            home + "/.bun/bin/opencode-ai"
        };
        for (String path : candidates) {
            File f = new File(path);
            if (isUsableOpenCodeBinary(f)) {
                return f.getAbsolutePath();
            }
        }
        File libexec = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, "libexec/opencode");
        if (libexec.isDirectory()) {
            File[] kids = libexec.listFiles();
            if (kids != null) {
                for (File kid : kids) {
                    if (kid == null) {
                        continue;
                    }
                    if (("opencode".equals(kid.getName())
                        || "opencode-native".equals(kid.getName()))
                        && isUsableOpenCodeBinary(kid)) {
                        return kid.getAbsolutePath();
                    }
                    if (kid.isDirectory()) {
                        File nested = new File(kid, "opencode");
                        if (isUsableOpenCodeBinary(nested)) {
                            return nested.getAbsolutePath();
                        }
                        File nestedNative = new File(kid, "opencode-native");
                        if (isUsableOpenCodeBinary(nestedNative)) {
                            return nestedNative.getAbsolutePath();
                        }
                    }
                }
            }
        }
        return null;
    }

    /** DNS/CA shim shipped in the APK for glibc OpenCode. */
    public static boolean isOpenCodeShimPresent() {
        File shim = new File(TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH,
            "libinvapp-opencode-shim.so");
        return shim.isFile();
    }

    /** Termux TLS bundle used by OpenCode / node ({@code SSL_CERT_FILE}). */
    public static boolean isTlsCertPresent() {
        File cert = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, "etc/tls/cert.pem");
        return cert.isFile() && cert.length() > 0;
    }

    /**
     * True when {@code $PREFIX/bin/opencode} exists but looks like a bun/npm stub.
     */
    public static boolean isOpenCodeStubPresent() {
        File f = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "opencode");
        if (!f.isFile()) {
            f = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".bun/bin/opencode");
        }
        return f.isFile() && isLikelyOpenCodeStub(f);
    }

    /**
     * Snapshot for the Settings AI Doctor status card (call off the UI thread).
     */
    @NonNull
    public static DoctorReport collectDoctorReport(int port) {
        Status status = probe(port);
        return new DoctorReport(
            status,
            resolveOpenCodeBinary(),
            isOpenCodeShimPresent(),
            isTlsCertPresent(),
            isOpenCodeStubPresent(),
            status == Status.READY,
            WorkflowHelper.aiInfoUrl(port > 0 ? port : WorkflowHelper.AI_PREVIEW_PORT)
        );
    }

    /** Immutable AI Doctor diagnostics. */
    public static final class DoctorReport {
        @NonNull public final Status status;
        @Nullable public final String binaryPath;
        public final boolean shimPresent;
        public final boolean certPresent;
        public final boolean stubPresent;
        public final boolean healthy;
        @NonNull public final String infoUrl;

        public DoctorReport(@NonNull Status status,
                            @Nullable String binaryPath,
                            boolean shimPresent,
                            boolean certPresent,
                            boolean stubPresent,
                            boolean healthy,
                            @NonNull String infoUrl) {
            this.status = status;
            this.binaryPath = binaryPath;
            this.shimPresent = shimPresent;
            this.certPresent = certPresent;
            this.stubPresent = stubPresent;
            this.healthy = healthy;
            this.infoUrl = infoUrl;
        }
    }

    /**
     * Executable and not a leftover npm/bun JS stub.
     */
    @VisibleForTesting
    static boolean isUsableOpenCodeBinary(@Nullable File f) {
        if (f == null || !f.isFile() || !f.canExecute()) {
            return false;
        }
        return !isLikelyOpenCodeStub(f);
    }

    /**
     * Detects the broken {@code opencode-ai} JS placeholder left by
     * {@code bun install -g} (prints postinstall warning; not a real CLI).
     */
    @VisibleForTesting
    static boolean isLikelyOpenCodeStub(@NonNull File f) {
        try {
            byte[] head = new byte[512];
            int n;
            try (InputStream in = new java.io.FileInputStream(f)) {
                n = in.read(head);
            }
            if (n <= 0) {
                return true;
            }
            // ELF / Mach-O / PE — real binary
            if (n >= 4
                && ((head[0] == 0x7f && head[1] == 'E' && head[2] == 'L' && head[3] == 'F')
                || (head[0] == (byte) 0xCF && head[1] == (byte) 0xFA)
                || (head[0] == 'M' && head[1] == 'Z'))) {
                return false;
            }
            String text = new String(head, 0, n, StandardCharsets.UTF_8).toLowerCase(Locale.US);
            if (text.contains("postinstall") || text.contains("opencode-ai")) {
                return true;
            }
            // Shell/ld-linux wrappers from opencode-setup are fine.
            if (text.startsWith("#!") && (text.contains("ld-linux")
                || text.contains("libexec/opencode")
                || text.contains("opencode-native")
                || text.contains("opencode-cli")
                || text.contains("opencode-glibc-exec")
                || text.contains("invapp-opencode")
                || text.contains("exec "))) {
                return false;
            }
            // Bare node/bun JS without wrapper → stub.
            return text.startsWith("#!") && (text.contains("node") || text.contains("bun"));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Stop AI web on {@code port}: SIGTERM LISTEN owners, then {@code pkill}
     * OpenCode web/serve as a fallback.
     *
     * @return &gt;0 if a stop action ran or the port is no longer accepting
     */
    public static int stopAi(int port) {
        boolean wasUp = isPortListening(port);
        int n = killListenersOnPort(port);
        if (isPortListening(port)) {
            n += pkillOpenCodeWeb();
        }
        int result;
        if (!isPortListening(port) && wasUp) {
            result = Math.max(n, 1);
        } else if (!wasUp) {
            result = 0;
        } else {
            result = n;
        }
        if (result > 0 || !wasUp) {
            clearStartedByApp();
        }
        return result;
    }

    /**
     * SIGTERM (then SIGKILL) processes that own a LISTEN socket on {@code port}.
     *
     * @return number of distinct PIDs signaled
     */
    public static int killListenersOnPort(int port) {
        if (port < 1 || port > 65535) {
            return 0;
        }
        Set<Long> inodes = new HashSet<>();
        collectListenInodes("/proc/net/tcp", port, inodes);
        collectListenInodes("/proc/net/tcp6", port, inodes);
        if (inodes.isEmpty()) {
            return 0;
        }
        Set<Integer> pids = findPidsForSocketInodes(inodes);
        int signaled = 0;
        for (Integer pid : pids) {
            if (pid == null || pid <= 1) {
                continue;
            }
            try {
                Os.kill(pid, OsConstants.SIGTERM);
                signaled++;
            } catch (Exception ignored) {
                // Permission or already gone.
            }
        }
        if (signaled > 0) {
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            for (Integer pid : pids) {
                if (pid == null || pid <= 1) {
                    continue;
                }
                if (!isPortListening(port)) {
                    break;
                }
                try {
                    Os.kill(pid, OsConstants.SIGKILL);
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
        return signaled;
    }

    /** Best-effort {@code pkill} of OpenCode web/serve under the Termux prefix. */
    static int pkillOpenCodeWeb() {
        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        if (!bash.isFile()) {
            return 0;
        }
        try {
            ProcessBuilder pb = new ProcessBuilder(
                bash.getAbsolutePath(), "-c",
                "opencode-server stop 2>/dev/null;"
                    + " opencode service stop 2>/dev/null;"
                    + " pkill -f '[o]pencode web' 2>/dev/null;"
                    + " pkill -f '[o]pencode serve' 2>/dev/null;"
                    + " true"
            );
            pb.environment().put("PATH", TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
            pb.environment().put("LD_LIBRARY_PATH", TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                boolean finished = p.waitFor(3, TimeUnit.SECONDS);
                if (!finished) {
                    p.destroy();
                    return 0;
                }
            } else {
                // Fallback for API < 26
                try {
                    // wait briefly
                    Thread.sleep(1500);
                } catch (InterruptedException ignored) {
                }
            }
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Pull a short trailing error snippet from terminal transcript, or null.
     */
    @Nullable
    public static String extractLastErrorSnippet(@Nullable String transcript) {
        return extractLastErrorSnippet(transcript, 12, 800);
    }

    @VisibleForTesting
    @Nullable
    static String extractLastErrorSnippet(@Nullable String transcript, int maxLines, int maxChars) {
        if (transcript == null || transcript.isEmpty()) {
            return null;
        }
        String[] lines = transcript.split("\n", -1);
        int errAt = -1;
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                continue;
            }
            if (ERROR_LINE.matcher(line).matches()) {
                errAt = i;
                break;
            }
        }
        if (errAt < 0) {
            return null;
        }
        int start = Math.max(0, errAt - Math.min(3, maxLines - 1));
        int end = Math.min(lines.length, start + maxLines);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < end; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() && sb.length() == 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(line);
            if (sb.length() >= maxChars) {
                break;
            }
        }
        if (sb.length() == 0) {
            return null;
        }
        if (sb.length() > maxChars) {
            return sb.substring(0, maxChars - 1) + "…";
        }
        return sb.toString();
    }

    /**
     * Write a markdown error report under {@code ~/repos/.td/last-error.md}.
     *
     * @return absolute path written, or null on failure / empty snippet
     */
    @Nullable
    public static String exportLastErrorMarkdown(@Nullable String snippet,
                                                 @Nullable String cwdHint,
                                                 @Nullable String cmdHint) {
        if (snippet == null || snippet.trim().isEmpty()) {
            return null;
        }
        File tdDir = new File(WorkflowHelper.reposDir(), ".td");
        if (!tdDir.exists() && !tdDir.mkdirs()) {
            return null;
        }
        File out = new File(tdDir, "last-error.md");
        StringBuilder md = new StringBuilder();
        md.append("# Last terminal error\n\n");
        md.append("- **When:** ").append(new java.util.Date()).append('\n');
        if (cwdHint != null && !cwdHint.isEmpty()) {
            md.append("- **Cwd:** `").append(cwdHint).append("`\n");
        }
        if (cmdHint != null && !cmdHint.isEmpty()) {
            md.append("- **Hint:** ").append(cmdHint).append('\n');
        }
        md.append('\n').append("```\n").append(snippet.trim()).append("\n```\n");
        try (java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
            fos.write(md.toString().getBytes(StandardCharsets.UTF_8));
            return out.getAbsolutePath();
        } catch (Exception e) {
            return null;
        }
    }

    private static void collectListenInodes(@NonNull String path, int port,
                                            @NonNull Set<Long> out) {
        String portHex = String.format(Locale.US, "%04X", port);
        try (BufferedReader reader = new BufferedReader(new FileReader(path))) {
            String line = reader.readLine(); // header
            if (line == null) {
                return;
            }
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                String[] cols = line.split("\\s+");
                if (cols.length < 10) {
                    continue;
                }
                int state;
                try {
                    state = Integer.parseInt(cols[3], 16);
                } catch (NumberFormatException e) {
                    continue;
                }
                if (state != TCP_LISTEN) {
                    continue;
                }
                int localPort = parseLocalPort(cols[1]);
                if (localPort != port) {
                    continue;
                }
                int colon = cols[1].lastIndexOf(':');
                if (colon < 0) {
                    continue;
                }
                String hex = cols[1].substring(colon + 1).toUpperCase(Locale.US);
                if (!portHex.equals(hex)) {
                    continue;
                }
                try {
                    out.add(Long.parseLong(cols[9]));
                } catch (NumberFormatException ignored) {
                    // skip
                }
            }
        } catch (Exception ignored) {
            // No /proc access
        }
    }

    private static int parseLocalPort(@NonNull String localAddress) {
        int colon = localAddress.lastIndexOf(':');
        if (colon < 0 || colon == localAddress.length() - 1) {
            return -1;
        }
        try {
            return Integer.parseInt(localAddress.substring(colon + 1), 16);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @NonNull
    private static Set<Integer> findPidsForSocketInodes(@NonNull Set<Long> inodes) {
        Set<Integer> pids = new HashSet<>();
        File proc = new File("/proc");
        File[] entries = proc.listFiles();
        if (entries == null) {
            return pids;
        }
        for (File entry : entries) {
            String name = entry.getName();
            if (!isAllDigits(name)) {
                continue;
            }
            int pid;
            try {
                pid = Integer.parseInt(name);
            } catch (NumberFormatException e) {
                continue;
            }
            File fdDir = new File(entry, "fd");
            File[] fds = fdDir.listFiles();
            if (fds == null) {
                continue;
            }
            for (File fd : fds) {
                try {
                    String link = Os.readlink(fd.getAbsolutePath());
                    if (link == null || !link.startsWith("socket:[")) {
                        continue;
                    }
                    int end = link.indexOf(']');
                    if (end < 9) {
                        continue;
                    }
                    long inode = Long.parseLong(link.substring(8, end));
                    if (inodes.contains(inode)) {
                        pids.add(pid);
                        break;
                    }
                } catch (Exception ignored) {
                    // skip unreadable fd
                }
            }
        }
        return pids;
    }

    private static boolean isAllDigits(@NonNull String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
