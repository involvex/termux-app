package com.invapp.app.activities;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.snackbar.Snackbar;
import com.invapp.R;
import com.invapp.app.utils.AiSessionHelper;
import com.invapp.app.utils.HelpIndex;
import com.invapp.app.utils.LanShareHelper;
import com.invapp.app.utils.LocalhostPortScanner;
import com.invapp.shared.view.FontScaleUtils;
import com.invapp.app.utils.PreferredPortWatcher;
import com.invapp.app.utils.PreviewPortPrefs;
import com.invapp.app.utils.QrCodeHelper;
import com.invapp.app.utils.WorkflowHelper;
import com.invapp.shared.interact.ShareUtils;
import com.invapp.shared.logger.Logger;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-app preview of HTTP(S) servers (Vite, Expo web, {@code opencode web}, LAN, etc.).
 * WebView navigation allows any {@code http}/{@code https} URL (plus inert
 * {@code about}/{@code data} error pages). Bare ports and scan chips default to
 * {@code 127.0.0.1}. Opt-in <strong>Copy LAN</strong> / <strong>QR LAN</strong>
 * share {@code http://&lt;wifi-ip&gt;:&lt;port&gt;} when the server listens on
 * {@code 0.0.0.0} / {@code ::} — for other devices on the same Wi‑Fi (no tunnels).
 * FEAT-004b: {@link ConnectivityManager.NetworkCallback} refreshes Copy LAN /
 * QR hints when the Wi‑Fi IP changes.
 */
public final class LocalhostPreviewActivity extends AppCompatActivity {

    public static final String EXTRA_PORT = "com.invapp.preview.port";
    /** OpenCode default service port ({@code http://127.0.0.1:4000/}). */
    private static final int DEFAULT_PORT = WorkflowHelper.AI_PREVIEW_PORT;
    private static final long AUTO_SCAN_INTERVAL_MS = 3000L;
    private static final long LAN_NETWORK_DEBOUNCE_MS = 300L;

    private WebView mWebView;
    private SwipeRefreshLayout mSwipeRefresh;
    private ProgressBar mProgress;
    private TextView mStatus;
    private EditText mPortInput;
    private LinearLayout mPortChips;
    private TextView mPortsEmpty;
    private TextView mLanHint;
    private Button mBackButton;
    private Button mForwardButton;
    private final ExecutorService mScanExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean mAutoScanActive = new AtomicBoolean(false);
    private final Set<Integer> mKnownListening = new HashSet<>();
    private boolean mListeningSeeded;
    private int mCurrentPort = DEFAULT_PORT;
    @NonNull
    private String mCurrentHost = "127.0.0.1";
    @NonNull
    private String mCurrentScheme = "http";
    /** Path+query preserved when switching ports (default {@code /}). */
    @NonNull
    private String mCurrentPathAndQuery = "/";
    private boolean mShowingErrorPage;
    private boolean mConsoleEnabled;
    @Nullable
    private View mConsolePanel;
    @Nullable
    private TextView mConsoleLog;
    @Nullable
    private ScrollView mConsoleScroll;
    @Nullable
    private String mDefaultUserAgent;
    private final ArrayDeque<String> mConsoleLines = new ArrayDeque<>();
    @Nullable
    private ConnectivityManager.NetworkCallback mNetworkCallback;
    @Nullable
    private AlertDialog mQrDialog;
    @Nullable
    private String mQrDialogUrl;

    private static final String LOG_TAG = "LocalhostPreview";

    private final Runnable mAutoScanTick = new Runnable() {
        @Override
        public void run() {
            if (!mAutoScanActive.get()) {
                return;
            }
            scanPortsAsync(true);
            mMainHandler.postDelayed(this, AUTO_SCAN_INTERVAL_MS);
        }
    };

    private final Runnable mLanNetworkRefresh = () -> {
        refreshLanHint();
        invalidateQrIfIpChanged();
    };

    @NonNull
    public static Intent createIntent(@NonNull Context context, int port) {
        Intent intent = new Intent(context, LocalhostPreviewActivity.class);
        intent.putExtra(EXTRA_PORT, port);
        return intent;
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_localhost_preview);
        View root = findViewById(android.R.id.content);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        int launchPort = getIntent() != null
            ? getIntent().getIntExtra(EXTRA_PORT, DEFAULT_PORT) : DEFAULT_PORT;
        PreferredPortWatcher.cancelPortNotification(this, launchPort);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.title_localhost_preview);
        }

        mPortInput = findViewById(R.id.preview_port_input);
        Button goButton = findViewById(R.id.preview_go_button);
        Button reloadButton = findViewById(R.id.preview_reload_button);
        Button scanButton = findViewById(R.id.preview_scan_button);
        Button copyLanButton = findViewById(R.id.preview_copy_lan_button);
        Button qrLanButton = findViewById(R.id.preview_qr_lan_button);
        Button clearButton = findViewById(R.id.preview_clear_button);
        Button browserButton = findViewById(R.id.preview_browser_button);
        mBackButton = findViewById(R.id.preview_back_button);
        mForwardButton = findViewById(R.id.preview_forward_button);
        mPortChips = findViewById(R.id.preview_port_chips);
        mPortsEmpty = findViewById(R.id.preview_ports_empty);
        mLanHint = findViewById(R.id.preview_lan_hint);
        mStatus = findViewById(R.id.preview_status);
        mProgress = findViewById(R.id.preview_progress);
        mWebView = findViewById(R.id.preview_webview);
        mSwipeRefresh = findViewById(R.id.preview_swipe_refresh);

        WebSettings settings = mWebView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        mDefaultUserAgent = settings.getUserAgentString();
        mConsoleEnabled = PreviewPortPrefs.isShowConsole(this);
        applyDesktopUserAgent(settings);
        applyConsoleDebuggingEnabled();
        mConsolePanel = findViewById(R.id.preview_console_panel);
        mConsoleLog = findViewById(R.id.preview_console_log);
        mConsoleScroll = findViewById(R.id.preview_console_scroll);
        Button consoleClear = findViewById(R.id.preview_console_clear_button);
        if (mConsolePanel != null) {
            mConsolePanel.setVisibility(mConsoleEnabled ? View.VISIBLE : View.GONE);
        }
        if (consoleClear != null) {
            consoleClear.setOnClickListener(v -> clearConsoleSheet());
        }
        mWebView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) {
                    return true;
                }
                return shouldOverrideUrlLoading(view, request.getUrl().toString());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url == null) {
                    return true;
                }
                if (handlePreviewActionUrl(url)) {
                    return true;
                }
                if (WorkflowHelper.isAllowedPreviewUrl(url)) {
                    return false;
                }
                Toast.makeText(LocalhostPreviewActivity.this,
                    R.string.msg_preview_scheme_denied, Toast.LENGTH_SHORT).show();
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (url != null && url.startsWith("invapp://")) {
                    return;
                }
                mShowingErrorPage = false;
                updatePathFromUrl(url);
                syncUrlBar(url);
                if (mProgress != null) {
                    mProgress.setVisibility(View.VISIBLE);
                    mProgress.setProgress(10);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                stopRefreshIndicator();
                if (mProgress != null) {
                    mProgress.setVisibility(View.GONE);
                }
                updatePathFromUrl(url);
                syncUrlBar(url);
                updateNavButtons();
                refreshStatusIndicator();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    String desc = null;
                    int code = -1;
                    if (android.os.Build.VERSION.SDK_INT >= 23 && error != null) {
                        CharSequence description = error.getDescription();
                        if (description != null) {
                            desc = description.toString();
                        }
                        code = error.getErrorCode();
                    }
                    showPreviewErrorPage(mCurrentPort, code, desc);
                }
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onReceivedError(WebView view, int errorCode, String description,
                                        String failingUrl) {
                // API < 23 fallback
                showPreviewErrorPage(mCurrentPort, errorCode, description);
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                            android.webkit.WebResourceResponse errorResponse) {
                if (request != null && request.isForMainFrame()
                    && errorResponse != null && errorResponse.getStatusCode() >= 400) {
                    String reason = errorResponse.getReasonPhrase();
                    showPreviewErrorPage(mCurrentPort, errorResponse.getStatusCode(),
                        reason != null ? reason : ("HTTP " + errorResponse.getStatusCode()));
                }
            }
        });
        mWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (mProgress != null) {
                    if (newProgress >= 100) {
                        mProgress.setVisibility(View.GONE);
                    } else if (mWebView != null && mWebView.getUrl() != null
                        && !mShowingErrorPage) {
                        mProgress.setVisibility(View.VISIBLE);
                        mProgress.setProgress(newProgress);
                    }
                }
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                if (!PreviewPortPrefs.shouldRecordConsole(mConsoleEnabled)
                    || consoleMessage == null) {
                    return false;
                }
                appendConsoleMessage(consoleMessage);
                return true;
            }
        });

        if (mSwipeRefresh != null) {
            mSwipeRefresh.setOnRefreshListener(this::reloadCurrent);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mWebView != null && mWebView.canGoBack()) {
                    mWebView.goBack();
                } else {
                    finish();
                }
            }
        });

        int port = getIntent().getIntExtra(EXTRA_PORT, DEFAULT_PORT);
        if (port < 1 || port > 65535) {
            port = DEFAULT_PORT;
        }
        mPortInput.setText(String.valueOf(port));

        goButton.setOnClickListener(v -> loadFromPortInput());
        reloadButton.setOnClickListener(v -> reloadCurrent());
        scanButton.setOnClickListener(v -> scanPortsAsync(false));
        copyLanButton.setOnClickListener(v -> copyLanUrlForCurrentPort());
        if (qrLanButton != null) {
            qrLanButton.setOnClickListener(v -> showQrLanForCurrentPort());
        }
        if (clearButton != null) {
            clearButton.setOnClickListener(v -> clearPreviewData());
        }
        if (browserButton != null) {
            browserButton.setOnClickListener(v -> openCurrentInBrowser());
        }
        if (mBackButton != null) {
            mBackButton.setOnClickListener(v -> {
                if (mWebView != null && mWebView.canGoBack()) {
                    mWebView.goBack();
                }
            });
        }
        if (mForwardButton != null) {
            mForwardButton.setOnClickListener(v -> {
                if (mWebView != null && mWebView.canGoForward()) {
                    mWebView.goForward();
                }
            });
        }
        mPortInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_DONE) {
                loadFromPortInput();
                return true;
            }
            return false;
        });

        loadPort(port);
        scanPortsAsync(false);
        refreshLanHint();
        updateNavButtons();
    }

    @Override
    protected void onResume() {
        super.onResume();
        scanPortsAsync(false);
        refreshLanHint();
        refreshStatusIndicator();
        registerLanNetworkCallback();
        if (mAutoScanActive.compareAndSet(false, true)) {
            mMainHandler.postDelayed(mAutoScanTick, AUTO_SCAN_INTERVAL_MS);
        }
    }

    @Override
    protected void onPause() {
        mAutoScanActive.set(false);
        mMainHandler.removeCallbacks(mAutoScanTick);
        mMainHandler.removeCallbacks(mLanNetworkRefresh);
        unregisterLanNetworkCallback();
        super.onPause();
    }

    private void scanPortsAsync(boolean fromAutoPoll) {
        mScanExecutor.execute(() -> {
            final List<Integer> listening = LocalhostPortScanner.scanListeningPorts(this);
            final List<Integer> chips = PreviewPortPrefs.orderChips(this, listening);
            mMainHandler.post(() -> {
                if (fromAutoPoll && mListeningSeeded) {
                    Integer newly = null;
                    for (Integer p : listening) {
                        if (!mKnownListening.contains(p)
                            && LocalhostPortScanner.isPreferredPort(this, p)) {
                            newly = p;
                            break;
                        }
                    }
                    if (newly != null && newly != mCurrentPort) {
                        final int offer = newly;
                        View root = findViewById(android.R.id.content);
                        if (root != null) {
                            Snackbar.make(root, getString(R.string.msg_preview_new_port, offer),
                                    Snackbar.LENGTH_LONG)
                                .setAction(R.string.action_open_preview, v -> {
                                    mPortInput.setText(String.valueOf(offer));
                                    loadPort(offer);
                                    refreshLanHint();
                                })
                                .show();
                        }
                    }
                }
                mKnownListening.clear();
                mKnownListening.addAll(listening);
                mListeningSeeded = true;
                renderPortChips(chips, listening);
                refreshLanHint();
                refreshStatusIndicator();
            });
        });
    }

    private void renderPortChips(@NonNull List<Integer> ports,
                                 @NonNull List<Integer> listening) {
        if (mPortChips == null) {
            return;
        }
        mPortChips.removeAllViews();
        if (ports.isEmpty()) {
            if (mPortsEmpty != null) {
                mPortsEmpty.setVisibility(View.VISIBLE);
            }
            return;
        }
        if (mPortsEmpty != null) {
            mPortsEmpty.setVisibility(View.GONE);
        }
        Set<Integer> listenSet = new HashSet<>(listening);
        int pad = (int) TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 6, getResources().getDisplayMetrics());
        for (final Integer port : ports) {
            Button chip = new Button(this, null, android.R.attr.buttonStyleSmall);
            boolean starred = PreviewPortPrefs.isStarred(this, port);
            String label = starred ? ("★ " + port) : String.valueOf(port);
            if (!listenSet.contains(port)) {
                label = label + "·";
            }
            chip.setText(label);
            chip.setAllCaps(false);
            chip.setPadding(pad * 2, pad, pad * 2, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, pad, 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                mPortInput.setText(String.valueOf(port));
                loadPort(port);
                refreshLanHint();
            });
            chip.setOnLongClickListener(v -> {
                showPortActions(port);
                return true;
            });
            mPortChips.addView(chip);
        }
    }

    private void showPortActions(final int port) {
        boolean starred = PreviewPortPrefs.isStarred(this, port);
        final String[] items = new String[] {
            getString(R.string.action_preview_copy_lan),
            getString(R.string.action_preview_show_qr),
            getString(starred ? R.string.action_preview_unstar : R.string.action_preview_star),
            getString(R.string.action_preview_forget)
        };
        new AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_preview_port_actions, port))
            .setItems(items, (dialog, which) -> {
                switch (which) {
                    case 0:
                        copyLanUrlForPort(port);
                        break;
                    case 1:
                        showQrLanForPort(port);
                        break;
                    case 2:
                        PreviewPortPrefs.toggleStar(this, port);
                        Toast.makeText(this,
                            getString(starred
                                ? R.string.msg_preview_port_unstarred
                                : R.string.msg_preview_port_starred, port),
                            Toast.LENGTH_SHORT).show();
                        scanPortsAsync(false);
                        break;
                    case 3:
                        PreviewPortPrefs.forgetPort(this, port);
                        Toast.makeText(this,
                            getString(R.string.msg_preview_port_forgotten, port),
                            Toast.LENGTH_SHORT).show();
                        scanPortsAsync(false);
                        break;
                    default:
                        break;
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void copyLanUrlForCurrentPort() {
        int port = readPortInputOrToast();
        if (port < 0) {
            return;
        }
        copyLanUrlForPort(port);
    }

    private void showQrLanForCurrentPort() {
        int port = readPortInputOrToast();
        if (port < 0) {
            return;
        }
        showQrLanForPort(port);
    }

    private void copyLanUrlForPort(int port) {
        confirmLanShareThen(() -> resolveLanShareUrl(port, url ->
            ShareUtils.copyTextToClipboard(this, url,
                getString(R.string.msg_preview_lan_copied, url))));
    }

    private void showQrLanForPort(int port) {
        confirmLanShareThen(() -> resolveLanShareUrl(port, url -> {
            int sizePx = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 240f, getResources().getDisplayMetrics());
            Bitmap qr = QrCodeHelper.encodeQrBitmap(url, sizePx);
            if (qr == null) {
                Toast.makeText(this, R.string.msg_preview_qr_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            int pad = (int) (16 * density);
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(pad, pad, pad, pad);
            ImageView image = new ImageView(this);
            image.setAdjustViewBounds(true);
            image.setImageBitmap(qr);
            root.addView(image, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
            TextView caption = new TextView(this);
            caption.setText(url + "\n" + getString(R.string.msg_preview_qr_caption));
            caption.setPadding(0, pad / 2, 0, 0);
            FontScaleUtils.applyBodyTextSize(caption);
            root.addView(caption);
            dismissQrDialog();
            mQrDialogUrl = url;
            mQrDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.title_preview_qr_lan)
                .setView(root)
                .setPositiveButton(R.string.action_preview_copy_lan, (d, w) ->
                    ShareUtils.copyTextToClipboard(this, url,
                        getString(R.string.msg_preview_lan_copied, url)))
                .setNegativeButton(android.R.string.ok, null)
                .setOnDismissListener(d -> {
                    if (mQrDialog == d) {
                        mQrDialog = null;
                        mQrDialogUrl = null;
                    }
                })
                .show();
        }));
    }

    /** FEAT-004b: live Wi‑Fi IP watcher while Preview is resumed. */
    private void registerLanNetworkCallback() {
        if (mNetworkCallback != null) {
            return;
        }
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return;
        }
        NetworkRequest request = new NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build();
        mNetworkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                scheduleLanNetworkRefresh();
            }

            @Override
            public void onLost(@NonNull Network network) {
                scheduleLanNetworkRefresh();
            }

            @Override
            public void onLinkPropertiesChanged(@NonNull Network network,
                                                @NonNull LinkProperties linkProperties) {
                scheduleLanNetworkRefresh();
            }

            @Override
            public void onCapabilitiesChanged(@NonNull Network network,
                                              @NonNull NetworkCapabilities networkCapabilities) {
                scheduleLanNetworkRefresh();
            }
        };
        try {
            cm.registerNetworkCallback(request, mNetworkCallback);
        } catch (RuntimeException e) {
            Logger.logWarn(LOG_TAG, "registerNetworkCallback failed: " + e.getMessage());
            mNetworkCallback = null;
        }
    }

    private void unregisterLanNetworkCallback() {
        if (mNetworkCallback == null) {
            return;
        }
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null) {
            try {
                cm.unregisterNetworkCallback(mNetworkCallback);
            } catch (RuntimeException ignored) {
                // Already unregistered.
            }
        }
        mNetworkCallback = null;
    }

    private void scheduleLanNetworkRefresh() {
        mMainHandler.removeCallbacks(mLanNetworkRefresh);
        mMainHandler.postDelayed(mLanNetworkRefresh, LAN_NETWORK_DEBOUNCE_MS);
    }

    private void invalidateQrIfIpChanged() {
        if (mQrDialog == null || !mQrDialog.isShowing() || mQrDialogUrl == null) {
            return;
        }
        mScanExecutor.execute(() -> {
            final String ip = LanShareHelper.getSiteLocalIpv4();
            mMainHandler.post(() -> {
                if (mQrDialog == null || !mQrDialog.isShowing() || mQrDialogUrl == null) {
                    return;
                }
                String expectedHost = Uri.parse(mQrDialogUrl).getHost();
                if (expectedHost == null) {
                    return;
                }
                if (ip != null && expectedHost.equals(ip)) {
                    return;
                }
                dismissQrDialog();
                Toast.makeText(this, R.string.msg_preview_qr_ip_changed, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void dismissQrDialog() {
        if (mQrDialog != null) {
            try {
                mQrDialog.dismiss();
            } catch (RuntimeException ignored) {
                // Window already gone.
            }
            mQrDialog = null;
            mQrDialogUrl = null;
        }
    }

    /**
     * First Copy LAN / QR LAN: confirm same-Wi‑Fi exposure (not a public tunnel).
     * Persists “don’t ask again” in {@link PreviewPortPrefs}.
     */
    private void confirmLanShareThen(@NonNull final Runnable proceed) {
        if (PreviewPortPrefs.hasConfirmedLanShare(this)) {
            proceed.run();
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (24 * density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);
        TextView message = new TextView(this);
        message.setText(R.string.msg_preview_lan_confirm);
        root.addView(message);
        final CheckBox dontAsk = new CheckBox(this);
        dontAsk.setText(R.string.msg_preview_lan_confirm_dont_ask);
        dontAsk.setChecked(true);
        root.addView(dontAsk);
        new AlertDialog.Builder(this)
            .setTitle(R.string.title_preview_lan_confirm)
            .setView(root)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                if (dontAsk.isChecked()) {
                    PreviewPortPrefs.setLanShareConfirmed(this, true);
                }
                proceed.run();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * Resolve a LAN URL when the port is wildcard-bound; toast otherwise.
     */
    private void resolveLanShareUrl(int port, @NonNull final LanUrlConsumer onReady) {
        mScanExecutor.execute(() -> {
            final boolean wildcard = LocalhostPortScanner.isWildcardListen(port);
            final String ip = LanShareHelper.getSiteLocalIpv4();
            mMainHandler.post(() -> {
                if (!wildcard) {
                    Toast.makeText(this,
                        getString(R.string.msg_preview_lan_loopback_only, port),
                        Toast.LENGTH_LONG).show();
                    return;
                }
                if (ip == null) {
                    Toast.makeText(this, R.string.msg_preview_lan_no_wifi,
                        Toast.LENGTH_SHORT).show();
                    return;
                }
                String url = LanShareHelper.buildLanHttpUrl(ip, port);
                if (url == null) {
                    Toast.makeText(this, R.string.msg_preview_lan_unavailable,
                        Toast.LENGTH_SHORT).show();
                    return;
                }
                onReady.accept(url);
            });
        });
    }

    private interface LanUrlConsumer {
        void accept(@NonNull String url);
    }

    private void refreshLanHint() {
        if (mLanHint == null) {
            return;
        }
        mScanExecutor.execute(() -> {
            final String ip = LanShareHelper.getSiteLocalIpv4();
            mMainHandler.post(() -> {
                if (ip == null) {
                    mLanHint.setVisibility(View.GONE);
                    return;
                }
                mLanHint.setText(getString(R.string.msg_preview_lan_hint, ip));
                mLanHint.setVisibility(View.VISIBLE);
            });
        });
    }

    /** @return parsed target or {@code null} after toasting on error */
    @Nullable
    private WorkflowHelper.ParsedPreviewUrl readPreviewInputOrToast() {
        String raw = mPortInput.getText() != null
            ? mPortInput.getText().toString().trim() : "";
        WorkflowHelper.ParsedPreviewUrl parsed = WorkflowHelper.parsePreviewInput(raw);
        if (parsed == null) {
            Toast.makeText(this, R.string.msg_preview_invalid_port, Toast.LENGTH_SHORT).show();
            return null;
        }
        return parsed;
    }

    /** @return port or {@code -1} after toasting on error */
    private int readPortInputOrToast() {
        WorkflowHelper.ParsedPreviewUrl parsed = readPreviewInputOrToast();
        return parsed == null ? -1 : parsed.port;
    }

    private void loadFromPortInput() {
        WorkflowHelper.ParsedPreviewUrl parsed = readPreviewInputOrToast();
        if (parsed == null) {
            return;
        }
        if (parsed.pathAndQuery != null && !parsed.pathAndQuery.isEmpty()) {
            String p = parsed.pathAndQuery;
            if (!p.startsWith("/")) {
                p = "/" + p;
            }
            mCurrentPathAndQuery = p;
        }
        loadTarget(parsed.loadHost(), parsed.port, parsed.scheme);
        refreshLanHint();
    }

    private void reloadCurrent() {
        if (mSwipeRefresh != null && !mSwipeRefresh.isRefreshing()) {
            // Show spinner only for user-initiated reload; page callbacks hide it.
        }
        if (mShowingErrorPage) {
            loadPort(mCurrentPort);
        } else if (mWebView != null) {
            Map<String, String> headers = authHeaders();
            if (headers.isEmpty()) {
                mWebView.reload();
            } else {
                // reload() drops custom headers, so re-load current URL with auth.
                mWebView.loadUrl(currentUrl(), headers);
            }
        } else {
            stopRefreshIndicator();
        }
    }

    /** Load a loopback port (scan chips / intent extras). */
    private void loadPort(int port) {
        loadTarget("127.0.0.1", port, "http");
    }

    private void loadTarget(@NonNull String host, int port, @NonNull String scheme) {
        boolean targetChanged = port != mCurrentPort
            || !host.equalsIgnoreCase(mCurrentHost)
            || !scheme.equalsIgnoreCase(mCurrentScheme);
        mCurrentPort = port;
        mCurrentHost = host;
        mCurrentScheme = "https".equalsIgnoreCase(scheme) ? "https" : "http";
        PreviewPortPrefs.addRecent(this, port);
        String path = mCurrentPathAndQuery;
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        String url = mCurrentScheme + "://" + mCurrentHost + ":" + port + path;
        mShowingErrorPage = false;
        if (mWebView == null) {
            return;
        }
        // Live preview sites ship their own CSS — do not apply system fontScale zoom.
        setPreviewTextZoom(100);
        if (targetChanged) {
            // Drop stale history so Back never resurrects another host/port's SPA shell
            // (the "ghost OpenCode UI" when :4000 is actually down).
            mWebView.clearHistory();
        }
        syncUrlBar(url);
        updateNavButtons();
        refreshStatusIndicator();
        Map<String, String> headers = authHeaders();
        if (headers.isEmpty()) {
            mWebView.loadUrl(url);
        } else {
            mWebView.loadUrl(url, headers);
        }
    }

    @NonNull
    private String currentUrl() {
        String path = mCurrentPathAndQuery;
        if (path == null || path.isEmpty()) {
            path = "/";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        return mCurrentScheme + "://" + mCurrentHost + ":" + mCurrentPort + path;
    }

    @NonNull
    private Map<String, String> authHeaders() {
        Map<String, String> out = new HashMap<>();
        try {
            String password = AiSessionHelper.readServicePassword();
            if (password != null && !password.isEmpty()) {
                String creds = "opencode:" + password;
                String basic = android.util.Base64.encodeToString(
                    creds.getBytes(StandardCharsets.UTF_8),
                    android.util.Base64.NO_WRAP);
                out.put("Authorization", "Basic " + basic);
            }
        } catch (Exception ignored) {
            // No auth — plain loopback load.
        }
        return out;
    }

    private void syncUrlBar(@Nullable String url) {
        if (mPortInput == null || url == null) {
            return;
        }
        if (mPortInput.hasFocus()) {
            return;
        }
        if (!WorkflowHelper.isAllowedPreviewUrl(url)
            || url.startsWith("data:") || url.startsWith("about:")) {
            return;
        }
        try {
            if (!url.equals(mPortInput.getText().toString())) {
                mPortInput.setText(url);
            }
        } catch (Exception ignored) {
            // keep user input
        }
    }

    private void updateNavButtons() {
        if (mWebView == null) {
            return;
        }
        if (mBackButton != null) {
            mBackButton.setEnabled(mWebView.canGoBack());
        }
        if (mForwardButton != null) {
            mForwardButton.setEnabled(mWebView.canGoForward());
        }
    }

    private void stopRefreshIndicator() {
        if (mSwipeRefresh != null && mSwipeRefresh.isRefreshing()) {
            mSwipeRefresh.setRefreshing(false);
        }
    }

    private void refreshStatusIndicator() {
        if (mStatus == null) {
            return;
        }
        final int port = mCurrentPort;
        mStatus.setText(getString(R.string.msg_preview_status_checking, port));
        mStatus.setVisibility(View.VISIBLE);
        mScanExecutor.execute(() -> {
            final boolean listening = AiSessionHelper.isPortListening(port);
            mMainHandler.post(() -> {
                if (port != mCurrentPort || mStatus == null) {
                    return;
                }
                if (listening) {
                    mStatus.setText(getString(R.string.msg_preview_status_up, port));
                } else {
                    mStatus.setText(getString(R.string.msg_preview_status_down, port));
                }
                mStatus.setVisibility(View.VISIBLE);
            });
        });
    }

    private void clearPreviewData() {
        if (mWebView == null) {
            return;
        }
        mWebView.clearCache(true);
        try {
            WebStorage.getInstance().deleteAllData();
        } catch (Exception ignored) {
            // ignore
        }
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(null);
            cm.flush();
        } catch (Exception ignored) {
            // ignore
        }
        Toast.makeText(this, R.string.msg_preview_cleared, Toast.LENGTH_SHORT).show();
        loadPort(mCurrentPort);
    }

    private void openCurrentInBrowser() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl()));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, R.string.msg_preview_invalid_port, Toast.LENGTH_SHORT).show();
        }
    }

    private void updatePathFromUrl(@Nullable String url) {
        if (url == null || url.startsWith("data:") || url.startsWith("about:")) {
            return;
        }
        if (!WorkflowHelper.isAllowedPreviewUrl(url)) {
            return;
        }
        try {
            Uri uri = Uri.parse(url);
            String host = uri.getHost();
            if (host == null) {
                return;
            }
            String scheme = uri.getScheme();
            if (scheme != null) {
                mCurrentScheme = "https".equalsIgnoreCase(scheme) ? "https" : "http";
            }
            mCurrentHost = host;
            String path = uri.getEncodedPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }
            String query = uri.getEncodedQuery();
            mCurrentPathAndQuery = query != null && !query.isEmpty()
                ? path + "?" + query : path;
            int port = uri.getPort();
            if (port > 0) {
                mCurrentPort = port;
            } else if ("https".equals(mCurrentScheme)) {
                mCurrentPort = 443;
            } else {
                mCurrentPort = 80;
            }
        } catch (Exception ignored) {
            // keep previous path
        }
    }

    private void showPreviewErrorPage(int port) {
        showPreviewErrorPage(port, -1, null);
    }

    private void showPreviewErrorPage(int port, int errorCode, @Nullable String description) {
        if (mWebView == null) {
            return;
        }
        mShowingErrorPage = true;
        stopRefreshIndicator();
        if (mProgress != null) {
            mProgress.setVisibility(View.GONE);
        }
        refreshStatusIndicator();
        String detail = "";
        if (description != null && !description.trim().isEmpty()) {
            detail = "<p><b>Error</b>"
                + (errorCode >= 0 ? " (" + errorCode + ")" : "")
                + ": <code>" + escapeHtml(description.trim()) + "</code></p>";
        } else if (errorCode >= 0) {
            detail = "<p><b>Error code:</b> <code>" + errorCode + "</code></p>";
        }
        String aiHint = "";
        if (port == WorkflowHelper.AI_PREVIEW_PORT) {
            aiHint = "<li>OpenCode: Settings → <b>AI Doctor</b>, or <code>td-ai</code> / "
                + "<code>opencode-setup</code> → health on <code>:4000</code>.</li>";
        }
        // FEAT-022b: honor system font scale via textZoom only (not on live sites).
        setPreviewTextZoom(FontScaleUtils.textZoomPercent(this));
        String html = ""
            + "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<title>Preview</title>"
            + "<style>body{font-family:sans-serif;background:#111;color:#ddd;"
            + "padding:1.2rem;line-height:1.45;font-size:16px}"
            + "h1{font-size:1.15em;color:#9f9}"
            + "code{background:#222;padding:.1em .3em;border-radius:3px;font-size:0.95em}"
            + "a.action{display:inline-block;margin:.25em .4em .25em 0;padding:.5em .75em;"
            + "background:#1e3a2f;color:#9f9;text-decoration:none;border-radius:4px;"
            + "border:1px solid #2d5a45;font-size:1em}"
            + "li{margin:.4em 0}</style></head><body>"
            + "<h1>Nothing on :" + port + "</h1>"
            + "<p>Preview could not load "
            + "<code>" + escapeHtml(mCurrentScheme) + "://"
            + escapeHtml(mCurrentHost) + ":" + port
            + escapeHtml(mCurrentPathAndQuery)
            + "</code>.</p>"
            + detail
            + "<p>"
            + "<a class=\"action\" href=\"invapp://preview/scan\">Scan</a>"
            + "<a class=\"action\" href=\"invapp://preview/reload\">Reload</a>"
            + "<a class=\"action\" href=\"invapp://preview/lan\">Copy LAN</a>"
            + "<a class=\"action\" href=\"invapp://preview/qr\">QR LAN</a>"
            + "<a class=\"action\" href=\"invapp://preview/help\">Help</a>"
            + "</p>"
            + "<ul>"
            + "<li>Is <code>bun run dev</code> / <code>td-dev</code> running?</li>"
            + "<li>Bind on <code>0.0.0.0</code> (not only loopback) for Copy LAN.</li>"
            + "<li>Use <b>Scan</b> to find listening ports, then <b>Reload</b>.</li>"
            + aiHint
            + "<li>Pull down to retry. Use <b>Clear</b> if you see a stale app shell.</li>"
            + "</ul>"
            + "<p>Toolbar: Back · Fwd · Reload · Scan · Copy LAN · QR LAN · Clear · Browser</p>"
            + "</body></html>";
        // Null base URL on purpose: using the live origin as base lets a
        // cached SPA shell resolve relative assets and masquerade as a live app
        // ("ghost OpenCode UI" with no projects). about:blank keeps it inert.
        mWebView.loadDataWithBaseURL(null,
            html, "text/html", "utf-8", null);
        updateNavButtons();
    }

    private void setPreviewTextZoom(int percent) {
        if (mWebView == null) {
            return;
        }
        mWebView.getSettings().setTextZoom(percent);
    }

    /**
     * Handle {@code invapp://preview/{scan|reload|lan|qr}} action links from the
     * error page. Returns true when the URL was consumed.
     */
    private boolean handlePreviewActionUrl(@Nullable String url) {
        if (url == null || !url.startsWith("invapp://preview/")) {
            return false;
        }
        String action = url.substring("invapp://preview/".length());
        int q = action.indexOf('?');
        if (q >= 0) {
            action = action.substring(0, q);
        }
        int hash = action.indexOf('#');
        if (hash >= 0) {
            action = action.substring(0, hash);
        }
        action = action.toLowerCase(java.util.Locale.US);
        switch (action) {
            case "scan":
                scanPortsAsync(false);
                return true;
            case "reload":
                reloadCurrent();
                return true;
            case "lan":
                copyLanUrlForCurrentPort();
                return true;
            case "qr":
                showQrLanForCurrentPort();
                return true;
            case "help":
                startActivity(HelpActivity.createIntent(this,
                    HelpIndex.PAGE_TROUBLESHOOTING));
                return true;
            default:
                return true;
        }
    }

    @NonNull
    private static String escapeHtml(@NonNull String s) {
        return s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }

    private void applyDesktopUserAgent(@NonNull WebSettings settings) {
        if (PreviewPortPrefs.isDesktopUserAgent(this)) {
            settings.setUserAgentString(PreviewPortPrefs.DESKTOP_USER_AGENT);
        } else if (mDefaultUserAgent != null) {
            settings.setUserAgentString(mDefaultUserAgent);
        }
    }

    private void applyConsoleDebuggingEnabled() {
        WebView.setWebContentsDebuggingEnabled(mConsoleEnabled);
    }

    private void appendConsoleMessage(@NonNull ConsoleMessage message) {
        String level = message.messageLevel() != null
            ? message.messageLevel().name() : "LOG";
        String line = String.format(Locale.US, "[%s] %s (%s:%d)",
            level,
            message.message() != null ? message.message() : "",
            message.sourceId() != null ? message.sourceId() : "?",
            message.lineNumber());
        Logger.logDebug(LOG_TAG, line);
        mMainHandler.post(() -> {
            mConsoleLines.addLast(line);
            while (mConsoleLines.size() > PreviewPortPrefs.MAX_CONSOLE_LINES) {
                mConsoleLines.removeFirst();
            }
            if (mConsoleLog != null) {
                StringBuilder sb = new StringBuilder();
                for (String l : mConsoleLines) {
                    if (sb.length() > 0) {
                        sb.append('\n');
                    }
                    sb.append(l);
                }
                mConsoleLog.setText(sb.toString());
            }
            if (mConsoleScroll != null) {
                mConsoleScroll.post(() -> mConsoleScroll.fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    private void clearConsoleSheet() {
        mConsoleLines.clear();
        if (mConsoleLog != null) {
            mConsoleLog.setText("");
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        mAutoScanActive.set(false);
        mMainHandler.removeCallbacks(mAutoScanTick);
        mMainHandler.removeCallbacks(mLanNetworkRefresh);
        unregisterLanNetworkCallback();
        dismissQrDialog();
        mScanExecutor.shutdownNow();
        WebView.setWebContentsDebuggingEnabled(false);
        if (mWebView != null) {
            mWebView.destroy();
            mWebView = null;
        }
        super.onDestroy();
    }
}
