package com.invapp.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.ContextMenu;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.text.Editable;
import android.text.TextWatcher;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.snackbar.Snackbar;
import com.invapp.R;
import com.invapp.app.api.file.FileReceiverActivity;
import com.invapp.app.terminal.TermuxActivityRootView;
import com.invapp.app.terminal.TermuxTerminalSessionActivityClient;
import com.invapp.app.terminal.io.TermuxTerminalExtraKeys;
import com.invapp.shared.activities.ReportActivity;
import com.invapp.shared.activity.ActivityUtils;
import com.invapp.shared.activity.media.AppCompatActivityUtils;
import com.invapp.shared.data.IntentUtils;
import com.invapp.shared.android.PermissionUtils;
import com.invapp.shared.data.DataUtils;
import com.invapp.shared.shell.ShellUtils;
import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.invapp.app.activities.HelpActivity;
import com.invapp.app.activities.LocalhostPreviewActivity;
import com.invapp.app.activities.SettingsActivity;
import com.invapp.app.launcher.LauncherHomeActivity;
import com.invapp.app.launcher.LauncherMode;
import com.invapp.app.utils.AiSessionHelper;
import com.invapp.app.utils.ExtraKeysCustomizeUi;
import com.invapp.app.utils.LanShareHelper;
import com.invapp.app.utils.LaunchPrefs;
import com.invapp.app.utils.LocalhostPortScanner;
import com.invapp.app.utils.OnboardingPrefs;
import com.invapp.app.utils.OnboardingWizardUi;
import com.invapp.app.utils.PreferredPortWatcher;
import com.invapp.app.utils.PreviewPortPrefs;
import com.invapp.app.utils.SessionSnapshot;
import com.invapp.app.utils.WorkflowBarHelper;
import com.invapp.app.utils.WorkflowHelper;
import com.invapp.shared.termux.crash.TermuxCrashUtils;
import com.invapp.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.invapp.app.terminal.TermuxSessionsListViewController;
import com.invapp.app.terminal.io.TerminalToolbarViewPager;
import com.invapp.app.terminal.TermuxTerminalViewClient;
import com.invapp.shared.termux.extrakeys.ExtraKeysView;
import com.invapp.shared.termux.interact.TextInputDialogUtils;
import com.invapp.shared.logger.Logger;
import com.invapp.shared.termux.TermuxUtils;
import com.invapp.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.invapp.shared.termux.theme.TermuxThemeUtils;
import com.invapp.shared.theme.NightMode;
import com.invapp.shared.view.KeyboardUtils;
import com.invapp.shared.view.ViewUtils;
import com.invapp.terminal.TerminalSession;
import com.invapp.terminal.TerminalSessionClient;
import com.invapp.view.TerminalView;
import com.invapp.view.TerminalViewClient;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.viewpager.widget.ViewPager;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A terminal emulator activity.
 * <p/>
 * See
 * <ul>
 * <li>http://www.mongrel-phones.com.au/default/how_to_make_a_local_service_and_bind_to_it_in_android</li>
 * <li>https://code.google.com/p/android/issues/detail?id=6426</li>
 * </ul>
 * about memory leaks.
 */
public final class TermuxActivity extends AppCompatActivity implements ServiceConnection {

    /**
     * Inject a shell command into the current session (AI Doctor Repair/Start).
     * Consumed once from {@link #onNewIntent} / {@link #onServiceConnected}.
     */
    public static final String EXTRA_INJECT_SHELL_COMMAND =
        "com.invapp.termux.inject_shell_command";

    /** Set when {@code TermuxActivity} is opened from the graphical home dock. */
    public static final String EXTRA_FROM_LAUNCHER = "com.invapp.termux.from_launcher";

    /**
     * The connection to the {@link TermuxService}. Requested in {@link #onCreate(Bundle)} with a call to
     * {@link #bindService(Intent, ServiceConnection, int)}, and obtained and stored in
     * {@link #onServiceConnected(ComponentName, IBinder)}.
     */
    TermuxService mTermuxService;

    /**
     * The {@link TerminalView} shown in  {@link TermuxActivity} that displays the terminal.
     */
    TerminalView mTerminalView;

    /**
     *  The {@link TerminalViewClient} interface implementation to allow for communication between
     *  {@link TerminalView} and {@link TermuxActivity}.
     */
    TermuxTerminalViewClient mTermuxTerminalViewClient;

    /**
     *  The {@link TerminalSessionClient} interface implementation to allow for communication between
     *  {@link TerminalSession} and {@link TermuxActivity}.
     */
    TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /**
     * Termux app shared preferences manager.
     */
    private TermuxAppSharedPreferences mPreferences;

    /**
     * Termux app SharedProperties loaded from termux.properties
     */
    private TermuxAppSharedProperties mProperties;

    /**
     * The root view of the {@link TermuxActivity}.
     */
    TermuxActivityRootView mTermuxActivityRootView;

    /**
     * The space at the bottom of {@link @mTermuxActivityRootView} of the {@link TermuxActivity}.
     */
    View mTermuxActivityBottomSpaceView;

    /**
     * The terminal extra keys view.
     */
    ExtraKeysView mExtraKeysView;

    /**
     * The client for the {@link #mExtraKeysView}.
     */
    TermuxTerminalExtraKeys mTermuxTerminalExtraKeys;

    /**
     * The termux sessions list controller.
     */
    TermuxSessionsListViewController mTermuxSessionListViewController;

    /**
     * The {@link TermuxActivity} broadcast receiver for various things like terminal style configuration changes.
     */
    private final BroadcastReceiver mTermuxActivityBroadcastReceiver = new TermuxActivityBroadcastReceiver();

    /**
     * The last toast shown, used cancel current toast before showing new in {@link #showToast(String, boolean)}.
     */
    Toast mLastToast;

    /** Offers Preview when a preferred localhost port newly appears. */
    private PreferredPortWatcher mPreferredPortWatcher;

    /** Background probes for AI OpenCode status / stop. */
    private final ExecutorService mAiExecutor = Executors.newSingleThreadExecutor();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    /** Pending AI Doctor shell inject until a session is ready. */
    @Nullable
    private String mPendingInjectShellCommand;

    /**
     * If between onResume() and onStop(). Note that only one session is in the foreground of the terminal view at the
     * time, so if the session causing a change is not in the foreground it should probably be treated as background.
     */
    private boolean mIsVisible;

    /**
     * If onResume() was called after onCreate().
     */
    private boolean mIsOnResumeAfterOnCreate = false;

    /**
     * If activity was restarted like due to call to {@link #recreate()} after receiving
     * {@link TERMUX_ACTIVITY#ACTION_RELOAD_STYLE}, system dark night mode was changed or activity
     * was killed by android.
     */
    private boolean mIsActivityRecreated = false;

    /** True when this terminal was opened from the graphical home dock. */
    private boolean mOpenedFromLauncher = false;

    /**
     * The {@link TermuxActivity} is in an invalid state and must not be run.
     */
    private boolean mIsInvalidState;

    private int mNavBarHeight;

    private float mTerminalToolbarDefaultHeight;


    private static final int CONTEXT_MENU_SELECT_URL_ID = 0;
    private static final int CONTEXT_MENU_SHARE_TRANSCRIPT_ID = 1;
    private static final int CONTEXT_MENU_SHARE_SELECTED_TEXT = 10;
    private static final int CONTEXT_MENU_AUTOFILL_USERNAME = 11;
    private static final int CONTEXT_MENU_AUTOFILL_PASSWORD = 2;
    private static final int CONTEXT_MENU_RESET_TERMINAL_ID = 3;
    private static final int CONTEXT_MENU_KILL_PROCESS_ID = 4;
    private static final int CONTEXT_MENU_STYLING_ID = 5;
    private static final int CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON = 6;
    private static final int CONTEXT_MENU_HELP_ID = 7;
    private static final int CONTEXT_MENU_SETTINGS_ID = 8;
    private static final int CONTEXT_MENU_REPORT_ID = 9;
    private static final int CONTEXT_MENU_PASTE_ID = 12;
    private static final int CONTEXT_MENU_PREVIEW_ID = 13;
    private static final int CONTEXT_MENU_AI_ID = 14;
    private static final int CONTEXT_MENU_ONBOARDING_ID = 15;

    private static final String ARG_TERMINAL_TOOLBAR_TEXT_INPUT = "terminal_toolbar_text_input";
    private static final String ARG_ACTIVITY_RECREATED = "activity_recreated";

    private static final String LOG_TAG = "TermuxActivity";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Logger.logDebug(LOG_TAG, "onCreate");
        mIsOnResumeAfterOnCreate = true;

        if (savedInstanceState != null) {
            mIsActivityRecreated = savedInstanceState.getBoolean(ARG_ACTIVITY_RECREATED, false);
            mOpenedFromLauncher = savedInstanceState.getBoolean(EXTRA_FROM_LAUNCHER, false);
        } else {
            mOpenedFromLauncher = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_FROM_LAUNCHER, false);
        }

        // Delete ReportInfo serialized object files from cache older than 14 days
        ReportActivity.deleteReportInfoFilesOlderThanXDays(this, 14, false);

        // Load Termux app SharedProperties from disk
        mProperties = TermuxAppSharedProperties.getProperties();
        reloadProperties();

        setActivityTheme();

        super.onCreate(savedInstanceState);

        // Keep decor fitting system windows so ADJUST_RESIZE lifts the extra-keys
        // bar above the IME and the drawer/settings gear stay below the status bar.
        // (Edge-to-edge without consuming IME insets broke both on targetSdk 34.)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        setContentView(R.layout.activity_termux);
        KeyboardUtils.setSoftInputModeAdjustResize(this);

        // Load termux shared preferences
        // This will also fail if TermuxConstants.TERMUX_PACKAGE_NAME does not equal applicationId
        mPreferences = TermuxAppSharedPreferences.build(this, true);
        if (mPreferences == null) {
            // An AlertDialog should have shown to kill the app, so we don't continue running activity code
            mIsInvalidState = true;
            return;
        }

        setMargins();
        maybeRequestPostNotifications();
        registerOnBackPressedHandler();

        mTermuxActivityRootView = findViewById(R.id.activity_termux_root_view);
        mTermuxActivityRootView.setActivity(this);
        mTermuxActivityBottomSpaceView = findViewById(R.id.activity_termux_bottom_space_view);
        mTermuxActivityRootView.setOnApplyWindowInsetsListener(new TermuxActivityRootView.WindowInsetsListener());

        View content = findViewById(android.R.id.content);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            mNavBarHeight = insets.getSystemWindowInsetBottom();
            return insets;
        });

        if (mProperties.isUsingFullScreen()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        setTermuxTerminalViewAndClients();

        setTerminalToolbarView(savedInstanceState);

        setSettingsButtonView();

        setNewSessionButtonView();

        setToggleKeyboardView();

        registerForContextMenu(mTerminalView);

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        try {
            // Start the {@link TermuxService} and make it run regardless of who is bound to it
            Intent serviceIntent = new Intent(this, TermuxService.class);
            startService(serviceIntent);

            // Attempt to bind to the service, this will call the {@link #onServiceConnected(ComponentName, IBinder)}
            // callback if it succeeds.
            if (!bindService(serviceIntent, this, 0))
                throw new RuntimeException("bindService() failed");
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG,"TermuxActivity failed to start TermuxService", e);
            Logger.showToast(this,
                getString(e.getMessage() != null && e.getMessage().contains("app is in background") ?
                    R.string.error_termux_service_start_failed_bg : R.string.error_termux_service_start_failed_general),
                true);
            mIsInvalidState = true;
            return;
        }

        // Send the {@link TermuxConstants#BROADCAST_TERMUX_OPENED} broadcast to notify apps that Termux
        // app has been opened.
        TermuxUtils.sendTermuxOpenedBroadcast(this);
    }

    @Override
    public void onStart() {
        super.onStart();

        Logger.logDebug(LOG_TAG, "onStart");

        if (mIsInvalidState) return;

        mIsVisible = true;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStart();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStart();

        if (mPreferences.isTerminalMarginAdjustmentEnabled())
            addTermuxActivityRootViewGlobalLayoutListener();

        registerTermuxActivityBroadcastReceiver();
    }

    @Override
    public void onResume() {
        super.onResume();

        Logger.logVerbose(LOG_TAG, "onResume");

        if (mIsInvalidState) return;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onResume();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onResume();

        // Check if a crash happened on last run of the app or if a plugin crashed and show a
        // notification with the crash details if it did
        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(this, LOG_TAG);

        mIsOnResumeAfterOnCreate = false;

        if (mPreferredPortWatcher != null) {
            mPreferredPortWatcher.start();
        }

        stashInjectShellCommand(getIntent());
        flushPendingInjectShellCommand();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_FROM_LAUNCHER, false)) {
            mOpenedFromLauncher = true;
        }
        stashInjectShellCommand(intent);
        flushPendingInjectShellCommand();
    }

    private void stashInjectShellCommand(@Nullable Intent intent) {
        if (intent == null) {
            return;
        }
        String cmd = intent.getStringExtra(EXTRA_INJECT_SHELL_COMMAND);
        if (cmd == null || cmd.isEmpty()) {
            return;
        }
        intent.removeExtra(EXTRA_INJECT_SHELL_COMMAND);
        mPendingInjectShellCommand = cmd;
    }

    private void flushPendingInjectShellCommand() {
        String cmd = mPendingInjectShellCommand;
        if (cmd == null || cmd.isEmpty()) {
            return;
        }
        if (mTermuxService == null || getCurrentSession() == null) {
            return;
        }
        mPendingInjectShellCommand = null;
        if (WorkflowHelper.writeToSession(getCurrentSession(), cmd)) {
            if (cmd.contains("td-ai")) {
                AiSessionHelper.markStartedByApp();
            }
            showToast(getString(R.string.msg_ai_doctor_inject_ok), true);
        } else {
            showToast(getString(R.string.msg_ai_doctor_inject_no_session), false);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();

        Logger.logDebug(LOG_TAG, "onStop");

        if (mIsInvalidState) return;

        mIsVisible = false;

        if (mPreferredPortWatcher != null) {
            mPreferredPortWatcher.enterBackground();
        }

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStop();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStop();

        removeTermuxActivityRootViewGlobalLayoutListener();

        unregisterTermuxActivityBroadcastReceiver();
        getDrawer().closeDrawers();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        Logger.logDebug(LOG_TAG, "onDestroy");

        if (mPreferredPortWatcher != null) {
            mPreferredPortWatcher.shutdown();
            mPreferredPortWatcher = null;
        }
        mAiExecutor.shutdownNow();

        if (mIsInvalidState) return;

        if (mTermuxService != null) {
            // Do not leave service and session clients with references to activity.
            mTermuxService.unsetTermuxTerminalSessionClient();
            mTermuxService = null;
        }

        try {
            unbindService(this);
        } catch (Exception e) {
            // ignore.
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle savedInstanceState) {
        Logger.logVerbose(LOG_TAG, "onSaveInstanceState");

        super.onSaveInstanceState(savedInstanceState);
        saveTerminalToolbarTextInput(savedInstanceState);
        savedInstanceState.putBoolean(ARG_ACTIVITY_RECREATED, true);
        savedInstanceState.putBoolean(EXTRA_FROM_LAUNCHER, mOpenedFromLauncher);
    }





    /**
     * Part of the {@link ServiceConnection} interface. The service is bound with
     * {@link #bindService(Intent, ServiceConnection, int)} in {@link #onCreate(Bundle)} which will cause a call to this
     * callback method.
     */
    @Override
    public void onServiceConnected(ComponentName componentName, IBinder service) {
        Logger.logDebug(LOG_TAG, "onServiceConnected");

        mTermuxService = ((TermuxService.LocalBinder) service).service;

        setTermuxSessionsListView();

        final Intent intent = getIntent();
        // Keep inject extras until sessions exist; cleared in consumeInjectShellCommand.
        if (intent == null || !intent.hasExtra(EXTRA_INJECT_SHELL_COMMAND)) {
            setIntent(null);
        }

        if (mTermuxService.isTermuxSessionsEmpty()) {
            if (mIsVisible) {
                TermuxInstaller.setupBootstrapIfNeeded(TermuxActivity.this, () -> {
                    if (mTermuxService == null) return; // Activity might have been destroyed.
                    try {
                        boolean launchFailsafe = false;
                        if (intent != null && intent.getExtras() != null) {
                            launchFailsafe = intent.getExtras().getBoolean(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
                        }
                        boolean isRunShortcut = !mIsActivityRecreated && intent != null
                            && Intent.ACTION_RUN.equals(intent.getAction());
                        boolean autoStart = LaunchPrefs.isAutoStartConsole(this);
                        boolean hasInject = intent != null
                            && intent.hasExtra(EXTRA_INJECT_SHELL_COMMAND);
                        List<SessionSnapshot.Entry> snapshot = SessionSnapshot.load(
                            this, TermuxConstants.TERMUX_HOME_DIR_PATH);
                        if (!hasInject && SessionSnapshot.shouldOfferRestore(
                                mIsActivityRecreated,
                                false,
                                !snapshot.isEmpty(),
                                isRunShortcut,
                                autoStart,
                                launchFailsafe)) {
                            offerSessionRestore(snapshot);
                        } else {
                            mTermuxTerminalSessionActivityClient.addNewSession(launchFailsafe, null);
                        }
                    } catch (WindowManager.BadTokenException e) {
                        // Activity finished - ignore.
                    }
                });
            } else {
                // The service connected while not in foreground - just bail out.
                finishActivityIfNotFinishing();
            }
        } else {
            // If termux was started from launcher "New session" shortcut and activity is recreated,
            // then the original intent will be re-delivered, resulting in a new session being re-added
            // each time.
            boolean isRunShortcut = !mIsActivityRecreated && intent != null
                && Intent.ACTION_RUN.equals(intent.getAction());
            boolean autoStart = LaunchPrefs.isAutoStartConsole(this);
            if (LaunchPrefs.shouldForceNewSession(mIsActivityRecreated, autoStart,
                    true, isRunShortcut)) {
                mTermuxTerminalSessionActivityClient.addNewSession(false, null);
            } else if (!mIsActivityRecreated && intent != null && Intent.ACTION_RUN.equals(intent.getAction())) {
                // Android 7.1 app shortcut from res/xml/shortcuts.xml.
                boolean isFailSafe = intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
                mTermuxTerminalSessionActivityClient.addNewSession(isFailSafe, null);
            } else {
                mTermuxTerminalSessionActivityClient.setCurrentSession(mTermuxTerminalSessionActivityClient.getCurrentStoredSessionOrLast());
            }
        }

        // Launch page: OVERVIEW opens the left drawer on cold start (Ultra port,
        // adapted — no Compose tabs here). Auto-start locks the effective page
        // to OVERVIEW, matching Ultra's effectiveLaunchPage().
        if (!mIsActivityRecreated
                && LaunchPrefs.effectiveLaunchPage(this) == LaunchPrefs.LaunchPage.OVERVIEW) {
            DrawerLayout drawer = getDrawer();
            if (drawer != null) {
                drawer.openDrawer(GravityCompat.START);
            }
        }

        // Update the {@link TerminalSession} and {@link TerminalEmulator} clients.
        mTermuxService.setTermuxTerminalSessionClient(mTermuxTerminalSessionActivityClient);

        stashInjectShellCommand(intent);
        // Bootstrap may still be creating the first session — retry shortly.
        mMainHandler.postDelayed(this::flushPendingInjectShellCommand, 400);
        maybeShowOnboardingWizard();
    }

    private void maybeShowOnboardingWizard() {
        if (mIsActivityRecreated || mIsInvalidState || !mIsVisible) {
            return;
        }
        if (!OnboardingPrefs.shouldShowOnColdStart(this)) {
            return;
        }
        // After bootstrap/session settle so the dialog is not buried under install UI.
        mMainHandler.postDelayed(() -> {
            if (!mIsVisible || isFinishing()) {
                return;
            }
            if (OnboardingPrefs.shouldShowOnColdStart(this)) {
                OnboardingWizardUi.show(this);
            }
        }, 1200);
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        Logger.logDebug(LOG_TAG, "onServiceDisconnected");

        // Respect being stopped from the {@link TermuxService} notification action.
        finishActivityIfNotFinishing();
    }






    private void reloadProperties() {
        mProperties.loadTermuxPropertiesFromDisk();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadProperties();
    }



    private void setActivityTheme() {
        // Update NightMode.APP_NIGHT_MODE
        TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());

        // Set activity night mode. If NightMode.SYSTEM is set, then android will automatically
        // trigger recreation of activity when uiMode/dark mode configuration is changed so that
        // day or night theme takes affect.
        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);
    }

    private void setMargins() {
        RelativeLayout relativeLayout = findViewById(R.id.activity_termux_root_relative_layout);
        int marginHorizontal = mProperties.getTerminalMarginHorizontal();
        int marginVertical = mProperties.getTerminalMarginVertical();
        ViewUtils.setLayoutMarginsInDp(relativeLayout, marginHorizontal, marginVertical, marginHorizontal, marginVertical);
    }



    public void addTermuxActivityRootViewGlobalLayoutListener() {
        getTermuxActivityRootView().getViewTreeObserver().addOnGlobalLayoutListener(getTermuxActivityRootView());
    }

    public void removeTermuxActivityRootViewGlobalLayoutListener() {
        if (getTermuxActivityRootView() != null)
            getTermuxActivityRootView().getViewTreeObserver().removeOnGlobalLayoutListener(getTermuxActivityRootView());
    }



    private void setTermuxTerminalViewAndClients() {
        // Set termux terminal view and session clients
        mTermuxTerminalSessionActivityClient = new TermuxTerminalSessionActivityClient(this);
        mTermuxTerminalViewClient = new TermuxTerminalViewClient(this, mTermuxTerminalSessionActivityClient);

        // Set termux terminal view
        mTerminalView = findViewById(R.id.terminal_view);
        mTerminalView.setTerminalViewClient(mTermuxTerminalViewClient);

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onCreate();

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onCreate();
    }

    private void setTermuxSessionsListView() {
        ListView termuxSessionsListView = findViewById(R.id.terminal_sessions_list);
        mTermuxSessionListViewController = new TermuxSessionsListViewController(this, mTermuxService.getTermuxSessions());
        termuxSessionsListView.setAdapter(mTermuxSessionListViewController);
        termuxSessionsListView.setOnItemClickListener(mTermuxSessionListViewController);
        termuxSessionsListView.setOnItemLongClickListener(mTermuxSessionListViewController);
    }



    private void setTerminalToolbarView(Bundle savedInstanceState) {
        mTermuxTerminalExtraKeys = new TermuxTerminalExtraKeys(this, mTerminalView,
            mTermuxTerminalViewClient, mTermuxTerminalSessionActivityClient);

        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (mPreferences.shouldShowTerminalToolbar()) terminalToolbarViewPager.setVisibility(View.VISIBLE);

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        mTerminalToolbarDefaultHeight = layoutParams.height;

        setTerminalToolbarHeight();

        String savedTextInput = null;
        if (savedInstanceState != null)
            savedTextInput = savedInstanceState.getString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT);

        terminalToolbarViewPager.setAdapter(new TerminalToolbarViewPager.PageAdapter(this, savedTextInput));
        terminalToolbarViewPager.addOnPageChangeListener(new TerminalToolbarViewPager.OnPageChangeListener(this, terminalToolbarViewPager));
    }

    private void setTerminalToolbarHeight() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        layoutParams.height = Math.round(mTerminalToolbarDefaultHeight *
            (mTermuxTerminalExtraKeys.getExtraKeysInfo() == null ? 0 : mTermuxTerminalExtraKeys.getExtraKeysInfo().getMaxRowCount()) *
            mProperties.getTerminalToolbarHeightScaleFactor());
        terminalToolbarViewPager.setLayoutParams(layoutParams);
    }

    /** Called after extra-keys property reload. */
    public void setTerminalToolbarHeightPublic() {
        setTerminalToolbarHeight();
    }

    public void toggleTerminalToolbar() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        final boolean showNow = mPreferences.toogleShowTerminalToolbar();
        Logger.showToast(this, (showNow ? getString(R.string.msg_enabling_terminal_toolbar) : getString(R.string.msg_disabling_terminal_toolbar)), true);
        terminalToolbarViewPager.setVisibility(showNow ? View.VISIBLE : View.GONE);
        if (showNow && isTerminalToolbarTextInputViewSelected()) {
            // Focus the text input view if just revealed.
            findViewById(R.id.terminal_toolbar_text_input).requestFocus();
        }
    }

    private void saveTerminalToolbarTextInput(Bundle savedInstanceState) {
        if (savedInstanceState == null) return;

        final EditText textInputView = findViewById(R.id.terminal_toolbar_text_input);
        if (textInputView != null) {
            String textInput = textInputView.getText().toString();
            if (!textInput.isEmpty()) savedInstanceState.putString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT, textInput);
        }
    }



    private void setSettingsButtonView() {
        ImageButton settingsButton = findViewById(R.id.settings_button);
        settingsButton.setOnClickListener(v -> {
            ActivityUtils.startActivity(this, new Intent(this, SettingsActivity.class));
        });
        View previewButton = findViewById(R.id.preview_button);
        if (previewButton != null) {
            previewButton.setOnClickListener(v -> {
                getDrawer().closeDrawers();
                ActivityUtils.startActivity(this,
                    LocalhostPreviewActivity.createIntent(this, WorkflowHelper.AI_PREVIEW_PORT));
            });
        }
        setWorkflowButtonViews();
        setRightDrawerViews();

        View root = findViewById(R.id.activity_termux_root_view);
        if (root != null && mPreferredPortWatcher == null) {
            mPreferredPortWatcher = new PreferredPortWatcher(this, root);
        }
    }

    private void setRightDrawerViews() {
        View preview = findViewById(R.id.right_drawer_preview_button);
        if (preview != null) {
            preview.setOnClickListener(v -> {
                getDrawer().closeDrawers();
                ActivityUtils.startActivity(this,
                    LocalhostPreviewActivity.createIntent(this, WorkflowHelper.AI_PREVIEW_PORT));
            });
        }
        View ai = findViewById(R.id.right_drawer_ai_button);
        if (ai != null) {
            ai.setOnClickListener(v -> startAiSession());
            ai.setOnLongClickListener(v -> {
                showAiLongPressMenu();
                return true;
            });
        }
        View clone = findViewById(R.id.right_drawer_clone_button);
        if (clone != null) {
            clone.setOnClickListener(v -> showCloneRepoDialog());
        }
        View neu = findViewById(R.id.right_drawer_new_button);
        if (neu != null) {
            neu.setOnClickListener(v -> showNewViteProjectDialog());
        }
        View keys = findViewById(R.id.right_drawer_customize_keys_button);
        if (keys != null) {
            keys.setOnClickListener(v -> {
                getDrawer().closeDrawers();
                showCustomizeExtraKeysDialog();
            });
        }
        View widgetScripts = findViewById(R.id.right_drawer_widget_scripts_button);
        if (widgetScripts != null) {
            widgetScripts.setOnClickListener(v -> {
                getDrawer().closeDrawers();
                WidgetScriptsUi.showPicker(this, command ->
                    WorkflowHelper.writeToSession(getCurrentSession(), command));
            });
        }
        View setup = findViewById(R.id.right_drawer_setup_button);
        if (setup != null) {
            setup.setOnClickListener(v -> sendWorkflowCommand(WorkflowHelper.CMD_IVX_CONFIGURE));
        }
    }

    private void setWorkflowButtonViews() {
        View gitPull = findViewById(R.id.workflow_git_pull_button);
        if (gitPull != null) {
            // td-sync: ff-only across ~/repos (skips dirty); same as widget.
            gitPull.setOnClickListener(v -> sendWorkflowCommand(WorkflowHelper.CMD_TD_SYNC));
            gitPull.setOnLongClickListener(v -> {
                sendWorkflowCommand(WorkflowHelper.CMD_GIT_PULL);
                return true;
            });
        }
        View bunInstall = findViewById(R.id.workflow_bun_install_button);
        if (bunInstall != null) {
            bunInstall.setOnClickListener(v -> sendWorkflowCommand(WorkflowHelper.CMD_BUN_INSTALL));
        }
        View bunDev = findViewById(R.id.workflow_bun_dev_button);
        if (bunDev != null) {
            bunDev.setOnClickListener(v -> sendWorkflowCommand(WorkflowHelper.CMD_BUN_RUN_DEV));
        }
        View repos = findViewById(R.id.workflow_repos_button);
        if (repos != null) {
            repos.setOnClickListener(v -> showReposPicker(false));
        }
        View run = findViewById(R.id.workflow_run_button);
        if (run != null) {
            run.setOnClickListener(v -> showReposPicker(true));
        }
        View neu = findViewById(R.id.workflow_new_button);
        if (neu != null) {
            neu.setOnClickListener(v -> showNewViteProjectDialog());
        }
        View clone = findViewById(R.id.workflow_clone_button);
        if (clone != null) {
            clone.setOnClickListener(v -> showCloneRepoDialog());
        }
        View ai = findViewById(R.id.workflow_ai_button);
        if (ai != null) {
            ai.setOnClickListener(v -> startAiSession());
            ai.setOnLongClickListener(v -> {
                showAiLongPressMenu();
                return true;
            });
        }
        View aiStop = findViewById(R.id.workflow_ai_stop_button);
        if (aiStop != null) {
            aiStop.setOnClickListener(v -> stopAiSession());
        }
        View setup = findViewById(R.id.workflow_setup_button);
        if (setup != null) {
            setup.setOnClickListener(v -> sendWorkflowCommand(WorkflowHelper.CMD_IVX_CONFIGURE));
        }
        View more = findViewById(R.id.workflow_more_button);
        if (more != null) {
            more.setOnClickListener(v -> showWorkflowMoreMenu());
        }
        applyWorkflowBarVisibility();
    }

    private void applyWorkflowBarVisibility() {
        List<String> visible = WorkflowBarHelper.getVisibleIds(this);
        setWorkflowActionVisible(WorkflowBarHelper.ID_PULL, R.id.workflow_git_pull_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_BUN_I, R.id.workflow_bun_install_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_BUN_DEV, R.id.workflow_bun_dev_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_REPOS, R.id.workflow_repos_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_RUN, R.id.workflow_run_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_CLONE, R.id.workflow_clone_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_NEW, R.id.workflow_new_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_AI, R.id.workflow_ai_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_AI_STOP, R.id.workflow_ai_stop_button, visible);
        setWorkflowActionVisible(WorkflowBarHelper.ID_SETUP, R.id.workflow_setup_button, visible);
        // Re-order children to match preference order, More always last.
        ViewGroup row = findViewById(R.id.workflow_bar_row);
        View moreBtn = findViewById(R.id.workflow_more_button);
        if (row == null || moreBtn == null) {
            return;
        }
        for (String id : visible) {
            View child = workflowViewForId(id);
            if (child != null) {
                row.removeView(child);
                row.addView(child);
            }
        }
        row.removeView(moreBtn);
        row.addView(moreBtn);
    }

    private void setWorkflowActionVisible(@NonNull String id, int viewId,
                                          @NonNull List<String> visible) {
        View v = findViewById(viewId);
        if (v != null) {
            v.setVisibility(visible.contains(id) ? View.VISIBLE : View.GONE);
        }
    }

    @Nullable
    private View workflowViewForId(@NonNull String id) {
        switch (id) {
            case WorkflowBarHelper.ID_PULL: return findViewById(R.id.workflow_git_pull_button);
            case WorkflowBarHelper.ID_BUN_I: return findViewById(R.id.workflow_bun_install_button);
            case WorkflowBarHelper.ID_BUN_DEV: return findViewById(R.id.workflow_bun_dev_button);
            case WorkflowBarHelper.ID_REPOS: return findViewById(R.id.workflow_repos_button);
            case WorkflowBarHelper.ID_RUN: return findViewById(R.id.workflow_run_button);
            case WorkflowBarHelper.ID_CLONE: return findViewById(R.id.workflow_clone_button);
            case WorkflowBarHelper.ID_NEW: return findViewById(R.id.workflow_new_button);
            case WorkflowBarHelper.ID_AI: return findViewById(R.id.workflow_ai_button);
            case WorkflowBarHelper.ID_AI_STOP: return findViewById(R.id.workflow_ai_stop_button);
            case WorkflowBarHelper.ID_SETUP: return findViewById(R.id.workflow_setup_button);
            default: return null;
        }
    }

    private void showWorkflowMoreMenu() {
        getDrawer().closeDrawers();
        final String[] items = new String[] {
            getString(R.string.action_workflow_run),
            getString(R.string.action_workflow_ai_stop),
            getString(R.string.action_workflow_ai_doctor),
            getString(R.string.action_workflow_copy_last_error),
            getString(R.string.action_workflow_export_last_error),
            getString(R.string.action_workflow_customize),
            getString(R.string.action_workflow_reorder_bar),
            getString(R.string.action_customize_extra_keys),
            getString(R.string.action_workflow_reset_bar)
        };
        new AlertDialog.Builder(this)
            .setTitle(R.string.title_workflow_more)
            .setItems(items, (dialog, which) -> {
                switch (which) {
                    case 0: showReposPicker(true); break;
                    case 1: stopAiSession(); break;
                    case 2: openAiDoctorSettings(); break;
                    case 3: copyLastTerminalError(false); break;
                    case 4: exportLastTerminalError(); break;
                    case 5: showCustomizeWorkflowBarDialog(); break;
                    case 6: showReorderWorkflowBarDialog(); break;
                    case 7: showCustomizeExtraKeysDialog(); break;
                    case 8:
                        WorkflowBarHelper.resetToDefault(this);
                        applyWorkflowBarVisibility();
                        break;
                    default: break;
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void openAiDoctorSettings() {
        getDrawer().closeDrawers();
        ActivityUtils.startActivity(this, SettingsActivity.createAiDoctorIntent(this));
    }

    private void showAiLongPressMenu() {
        getDrawer().closeDrawers();
        final String[] items = new String[] {
            getString(R.string.action_workflow_ai_stop),
            getString(R.string.action_workflow_ai_doctor)
        };
        new AlertDialog.Builder(this)
            .setTitle(R.string.action_workflow_ai)
            .setItems(items, (dialog, which) -> {
                if (which == 0) {
                    stopAiSession();
                } else {
                    openAiDoctorSettings();
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void showCustomizeExtraKeysDialog() {
        ExtraKeysCustomizeUi.show(this, () -> {
            if (mTermuxTerminalExtraKeys != null) {
                mTermuxTerminalExtraKeys.reloadFromProperties();
            }
        });
    }

    private void showCustomizeWorkflowBarDialog() {
        final String[] labels = new String[] {
            getString(R.string.action_workflow_git_pull),
            getString(R.string.action_workflow_bun_install),
            getString(R.string.action_workflow_bun_dev),
            getString(R.string.action_workflow_repos),
            getString(R.string.action_workflow_run),
            getString(R.string.action_workflow_clone),
            getString(R.string.action_workflow_new),
            getString(R.string.action_workflow_ai),
            getString(R.string.action_workflow_ai_stop),
            getString(R.string.action_workflow_setup)
        };
        final List<String> previous = WorkflowBarHelper.getVisibleIds(this);
        final boolean[] checked = WorkflowBarHelper.checkedFlags(previous);
        new AlertDialog.Builder(this)
            .setTitle(R.string.title_workflow_customize_bar)
            .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                checked[which] = isChecked;
            })
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                WorkflowBarHelper.setVisibleIds(this,
                    WorkflowBarHelper.mergeCheckedPreservingOrder(checked, previous));
                applyWorkflowBarVisibility();
            })
            .setNeutralButton(R.string.action_workflow_reorder_bar, (dialog, which) -> {
                // Persist visibility first, then open reorder.
                WorkflowBarHelper.setVisibleIds(this,
                    WorkflowBarHelper.mergeCheckedPreservingOrder(checked, previous));
                applyWorkflowBarVisibility();
                showReorderWorkflowBarDialog();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    /**
     * Tap an action to move it one slot toward the front; order is saved immediately.
     */
    private void showReorderWorkflowBarDialog() {
        final List<String> order = new ArrayList<>(WorkflowBarHelper.getVisibleIds(this));
        if (order.isEmpty()) {
            return;
        }
        showReorderWorkflowBarDialogWith(order);
    }

    private void showReorderWorkflowBarDialogWith(@NonNull List<String> order) {
        final String[] labels = new String[order.size()];
        for (int i = 0; i < order.size(); i++) {
            labels[i] = workflowLabelForId(order.get(i));
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.title_workflow_reorder_bar)
            .setMessage(R.string.msg_workflow_reorder_hint)
            .setItems(labels, (dialog, which) -> {
                List<String> moved = WorkflowBarHelper.moveIdUp(order, order.get(which));
                WorkflowBarHelper.setVisibleIds(this, moved);
                applyWorkflowBarVisibility();
                showReorderWorkflowBarDialogWith(moved);
            })
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(R.string.action_workflow_reset_bar, (dialog, which) -> {
                WorkflowBarHelper.resetToDefault(this);
                applyWorkflowBarVisibility();
            })
            .show();
    }

    @NonNull
    private String workflowLabelForId(@NonNull String id) {
        switch (id) {
            case WorkflowBarHelper.ID_PULL:
                return getString(R.string.action_workflow_git_pull);
            case WorkflowBarHelper.ID_BUN_I:
                return getString(R.string.action_workflow_bun_install);
            case WorkflowBarHelper.ID_BUN_DEV:
                return getString(R.string.action_workflow_bun_dev);
            case WorkflowBarHelper.ID_REPOS:
                return getString(R.string.action_workflow_repos);
            case WorkflowBarHelper.ID_RUN:
                return getString(R.string.action_workflow_run);
            case WorkflowBarHelper.ID_CLONE:
                return getString(R.string.action_workflow_clone);
            case WorkflowBarHelper.ID_NEW:
                return getString(R.string.action_workflow_new);
            case WorkflowBarHelper.ID_AI:
                return getString(R.string.action_workflow_ai);
            case WorkflowBarHelper.ID_AI_STOP:
                return getString(R.string.action_workflow_ai_stop);
            case WorkflowBarHelper.ID_SETUP:
                return getString(R.string.action_workflow_setup);
            default:
                return id;
        }
    }

    private void startAiSession() {
        getDrawer().closeDrawers();
        showToast(getString(R.string.msg_workflow_ai_checking), false);
        mAiExecutor.execute(() -> {
            final AiSessionHelper.Status status = AiSessionHelper.probe();
            mMainHandler.post(() -> applyAiSessionStatus(status));
        });
    }

    private void applyAiSessionStatus(@NonNull AiSessionHelper.Status status) {
        if (isFinishing()) {
            return;
        }
        switch (status) {
            case READY:
                showToast(getString(R.string.msg_workflow_ai_ready), true);
                openAiPreview();
                maybeOfferAiLanCopy();
                maybeOfferTerminalErrorPaste();
                return;
            case INSTALLED:
                if (!WorkflowHelper.writeToSession(getCurrentSession(), WorkflowHelper.CMD_TD_AI)) {
                    showToast(getString(R.string.msg_workflow_no_session), false);
                    return;
                }
                AiSessionHelper.markStartedByApp();
                showToast(getString(R.string.msg_workflow_ai_starting), true);
                openAiPreviewWhenHealthy();
                maybeOfferTerminalErrorPaste();
                return;
            case MISSING:
            default:
                if (!WorkflowHelper.writeToSession(getCurrentSession(), WorkflowHelper.CMD_TD_AI)) {
                    showToast(getString(R.string.msg_workflow_no_session), false);
                    return;
                }
                AiSessionHelper.markStartedByApp();
                showToast(getString(R.string.msg_workflow_ai_installing), true);
                openAiPreviewWhenHealthy();
                maybeOfferTerminalErrorPaste();
        }
    }

    /**
     * Wait until OpenCode {@code GET /global/health} succeeds, then open Preview
     * on {@link WorkflowHelper#AI_PREVIEW_PORT} (not a stale :5000 default).
     */
    private void openAiPreviewWhenHealthy() {
        final int port = WorkflowHelper.AI_PREVIEW_PORT;
        mAiExecutor.execute(() -> {
            final boolean ok = AiSessionHelper.waitUntilHealthy(port,
                AiSessionHelper.DEFAULT_HEALTH_WAIT_MS);
            mMainHandler.post(() -> {
                if (isFinishing()) {
                    return;
                }
                if (ok) {
                    showToast(getString(R.string.msg_workflow_ai_ready), true);
                    openAiPreview();
                } else {
                    showToast(getString(R.string.msg_workflow_ai_health_timeout), false);
                    // Still open Preview so the user can retry/reload once the
                    // server finishes bootstrapping.
                    openAiPreview();
                }
            });
        });
    }

    private void stopAiSession() {
        getDrawer().closeDrawers();
        mAiExecutor.execute(() -> {
            final int killed = AiSessionHelper.stopAi(WorkflowHelper.AI_PREVIEW_PORT);
            mMainHandler.post(() -> {
                if (isFinishing()) {
                    return;
                }
                if (killed > 0) {
                    showToast(getString(R.string.msg_workflow_ai_stopped), true);
                } else {
                    showToast(getString(R.string.msg_workflow_ai_not_running), false);
                }
            });
        });
    }

    private void openAiPreview() {
        ActivityUtils.startActivity(this,
            LocalhostPreviewActivity.createIntent(this, WorkflowHelper.AI_PREVIEW_PORT));
    }

    /**
     * After process death: offer restoring shells in the last known cwds
     * (fresh pty — history was not kept). Dismiss starts one default session.
     */
    private void offerSessionRestore(@NonNull final List<SessionSnapshot.Entry> snapshot) {
        View root = findViewById(R.id.activity_termux_root_view);
        if (root == null || snapshot.isEmpty()) {
            mTermuxTerminalSessionActivityClient.addNewSession(false, null);
            return;
        }
        final boolean[] handled = {false};
        Snackbar snackbar = Snackbar.make(root,
                getString(R.string.msg_session_restore_offer, snapshot.size()),
                Snackbar.LENGTH_INDEFINITE);
        snackbar.setAction(R.string.action_session_restore, v -> {
            handled[0] = true;
            int created = mTermuxTerminalSessionActivityClient.restoreSessions(snapshot);
            SessionSnapshot.clear(this);
            if (created <= 0) {
                mTermuxTerminalSessionActivityClient.addNewSession(false, null);
            } else {
                showToast(getString(R.string.msg_session_restore_done, created), true);
            }
            flushPendingInjectShellCommand();
        });
        snackbar.addCallback(new Snackbar.Callback() {
            @Override
            public void onDismissed(@NonNull Snackbar transientBottomBar, int event) {
                if (handled[0] || mTermuxService == null) {
                    return;
                }
                if (!mTermuxService.isTermuxSessionsEmpty()) {
                    return;
                }
                SessionSnapshot.clear(TermuxActivity.this);
                mTermuxTerminalSessionActivityClient.addNewSession(false, null);
                flushPendingInjectShellCommand();
            }
        });
        snackbar.show();
    }

    /**
     * When OpenCode is already healthy and bound on {@code 0.0.0.0}, offer
     * copying the LAN URL (same Wi‑Fi) without opening Preview chips.
     */
    private void maybeOfferAiLanCopy() {
        final int port = WorkflowHelper.AI_PREVIEW_PORT;
        if (!LocalhostPortScanner.isWildcardListen(port)) {
            return;
        }
        final String url = LanShareHelper.buildLanHttpUrl(
            LanShareHelper.getSiteLocalIpv4(), port);
        if (url == null) {
            return;
        }
        View root = findViewById(R.id.activity_termux_root_view);
        if (root == null) {
            return;
        }
        Snackbar.make(root, R.string.msg_workflow_ai_lan_hint, Snackbar.LENGTH_LONG)
            .setAction(R.string.action_workflow_ai_copy_lan, v -> {
                // Same one-time LAN exposure gate as Preview Copy LAN / QR LAN.
                PreviewPortPrefs.setLanShareConfirmed(this, true);
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("opencode-lan", url));
                }
                showToast(getString(R.string.msg_workflow_ai_lan_copied, url), true);
            })
            .show();
    }

    /**
     * If the current session transcript ends with an error-looking snippet, offer
     * copying it for paste into OpenCode Preview.
     */
    private void maybeOfferTerminalErrorPaste() {
        TerminalSession session = getCurrentSession();
        String transcript = ShellUtils.getTerminalSessionTranscriptText(session, false, true);
        final String snippet = AiSessionHelper.extractLastErrorSnippet(transcript);
        if (snippet == null) {
            return;
        }
        View root = findViewById(R.id.activity_termux_root_view);
        if (root == null) {
            return;
        }
        Snackbar.make(root, R.string.msg_workflow_ai_error_hint, Snackbar.LENGTH_LONG)
            .setAction(R.string.action_workflow_ai_paste_error, v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("termux-error", snippet));
                }
                showToast(getString(R.string.msg_workflow_ai_error_copied), true);
                openAiPreview();
            })
            .show();
    }

    /** Copy last error snippet from the current session (⋯ menu). */
    private void copyLastTerminalError(boolean openPreview) {
        TerminalSession session = getCurrentSession();
        String transcript = ShellUtils.getTerminalSessionTranscriptText(session, false, true);
        String snippet = AiSessionHelper.extractLastErrorSnippet(transcript);
        if (snippet == null) {
            showToast(getString(R.string.msg_workflow_no_error_snippet), true);
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("termux-error", snippet));
        }
        showToast(getString(R.string.msg_workflow_ai_error_copied), true);
        if (openPreview) {
            openAiPreview();
        }
    }

    /** Export last error markdown under {@code ~/repos/.td/last-error.md}. */
    private void exportLastTerminalError() {
        TerminalSession session = getCurrentSession();
        String transcript = ShellUtils.getTerminalSessionTranscriptText(session, false, true);
        String snippet = AiSessionHelper.extractLastErrorSnippet(transcript);
        if (snippet == null) {
            showToast(getString(R.string.msg_workflow_no_error_snippet), true);
            return;
        }
        String cwd = session != null ? session.getCwd() : null;
        String path = AiSessionHelper.exportLastErrorMarkdown(snippet, cwd, "drawer → More");
        if (path == null) {
            showToast(getString(R.string.msg_workflow_error_export_failed), true);
        } else {
            showToast(getString(R.string.msg_workflow_error_exported, path), true);
        }
    }

    private void showCloneRepoDialog() {
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);
        int gap = (int) (8 * density);

        final EditText urlInput = new EditText(this);
        urlInput.setHint(R.string.hint_workflow_git_url);
        urlInput.setSingleLine(true);
        urlInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_URI);

        final EditText nameInput = new EditText(this);
        nameInput.setHint(R.string.hint_workflow_project_name);
        nameInput.setSingleLine(true);
        nameInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_URI);

        final CheckBox bunInstall = new CheckBox(this);
        bunInstall.setText(R.string.label_workflow_clone_bun_i);
        bunInstall.setChecked(true);

        final boolean[] nameEdited = {false};
        nameInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (nameInput.hasFocus()) {
                    nameEdited[0] = true;
                }
            }
        });
        urlInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (nameEdited[0]) {
                    return;
                }
                String suggested = WorkflowHelper.suggestRepoNameFromUrl(
                    s != null ? s.toString() : "");
                nameInput.setText(suggested);
            }
        });

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(pad, pad, pad, pad);
        column.addView(urlInput);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = gap;
        column.addView(nameInput, nameLp);
        LinearLayout.LayoutParams bunLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bunLp.topMargin = gap;
        column.addView(bunInstall, bunLp);

        new AlertDialog.Builder(this)
            .setTitle(R.string.title_workflow_clone)
            .setView(column)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                String url = urlInput.getText() != null
                    ? urlInput.getText().toString().trim() : "";
                String name = nameInput.getText() != null
                    ? nameInput.getText().toString().trim() : "";
                if (!WorkflowHelper.isPlausibleGitUrl(url)) {
                    showToast(getString(R.string.msg_workflow_invalid_git_url), true);
                    return;
                }
                if (name.isEmpty()) {
                    name = WorkflowHelper.suggestRepoNameFromUrl(url);
                }
                if (!WorkflowHelper.isValidRepoName(name)) {
                    showToast(getString(R.string.msg_workflow_invalid_name), true);
                    return;
                }
                showToast(getString(R.string.msg_workflow_cloning), false);
                sendWorkflowCommand(WorkflowHelper.tdCloneCommand(
                    url, name, bunInstall.isChecked()));
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void showNewViteProjectDialog() {
        final EditText nameInput = new EditText(this);
        nameInput.setHint(R.string.hint_workflow_project_name);
        nameInput.setSingleLine(true);
        nameInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        nameInput.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
            .setTitle(R.string.title_workflow_new_project)
            .setView(nameInput)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                String name = nameInput.getText() != null
                    ? nameInput.getText().toString().trim() : "";
                if (!WorkflowHelper.isValidRepoName(name)) {
                    showToast(getString(R.string.msg_workflow_invalid_name), true);
                    return;
                }
                showViteTemplatePicker(name);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void showViteTemplatePicker(@NonNull String name) {
        new AlertDialog.Builder(this)
            .setTitle(R.string.title_workflow_pick_template)
            .setItems(WorkflowHelper.VITE_TEMPLATES, (dialog, which) -> {
                String template = WorkflowHelper.VITE_TEMPLATES[which];
                sendWorkflowCommand(WorkflowHelper.tdScaffoldCommand(name, template));
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void sendWorkflowCommand(@NonNull String command) {
        getDrawer().closeDrawers();
        if (!WorkflowHelper.writeToSession(getCurrentSession(), command)) {
            showToast(getString(R.string.msg_workflow_no_session), false);
        }
    }

    /** Used by extra-key specials (PULL / BUNI / DEV). */
    public void sendWorkflowCommandFromExtraKeys(@NonNull String command) {
        sendWorkflowCommand(command);
    }

    /** Used by extra-key {@code REPOS}. */
    public void showReposPickerFromExtraKeys() {
        showReposPicker(false);
    }

    /** Used by extra-key {@code CLONE}. */
    public void showCloneRepoDialogFromExtraKeys() {
        showCloneRepoDialog();
    }

    /** Used by extra-key {@code AI}. */
    public void startAiSessionFromExtraKeys() {
        startAiSession();
    }

    /** Used by extra-key {@code NEW}. */
    public void showNewViteProjectDialogFromExtraKeys() {
        showNewViteProjectDialog();
    }

    /**
     * @param forRunScripts if true, after picking a repo show package.json scripts sheet
     */
    private void showReposPicker(boolean forRunScripts) {
        final List<File> repos = WorkflowHelper.listRepos();
        if (repos.isEmpty()) {
            showToast(getString(R.string.msg_workflow_no_repos), true);
            return;
        }
        showToast(getString(R.string.msg_workflow_loading_repos), false);
        mAiExecutor.execute(() -> {
            final String[] labels = new String[repos.size()];
            final WorkflowHelper.GitRepoStatus[] statuses =
                new WorkflowHelper.GitRepoStatus[repos.size()];
            for (int i = 0; i < repos.size(); i++) {
                statuses[i] = WorkflowHelper.readGitStatus(repos.get(i));
                labels[i] = WorkflowHelper.formatRepoLabel(repos.get(i), statuses[i]);
            }
            mMainHandler.post(() -> {
                if (isFinishing()) {
                    return;
                }
                int title = forRunScripts
                    ? R.string.title_workflow_pick_repo_for_run
                    : R.string.title_workflow_repos;
                new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setItems(labels, (dialog, which) -> {
                        File dir = repos.get(which);
                        if (forRunScripts) {
                            showRunScriptPicker(dir);
                        } else {
                            showRepoActionsSheet(dir, statuses[which]);
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            });
        });
    }

    /**
     * Open / safe pull / branch switch for one {@code ~/repos} project.
     */
    private void showRepoActionsSheet(@NonNull File projectDir,
                                      @Nullable WorkflowHelper.GitRepoStatus status) {
        final boolean isGit = status != null && status.isGitRepo;
        final boolean dirty = status != null && status.isDirty();
        final String[] items;
        if (!isGit) {
            items = new String[] {
                getString(R.string.action_workflow_repo_open)
            };
        } else {
            items = new String[] {
                getString(R.string.action_workflow_repo_open),
                getString(R.string.action_workflow_repo_safe_pull),
                getString(R.string.action_workflow_repo_branches)
            };
        }
        String title = WorkflowHelper.formatRepoLabel(projectDir, status);
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(items, (dialog, which) -> {
                if (which == 0) {
                    sendWorkflowCommand(WorkflowHelper.cdToRepo(projectDir));
                    return;
                }
                if (!isGit) {
                    return;
                }
                if (which == 1) {
                    if (dirty) {
                        showToast(getString(R.string.msg_workflow_repo_dirty_pull), true);
                        return;
                    }
                    WorkflowHelper.invalidateGitStatus(projectDir);
                    sendWorkflowCommand(WorkflowHelper.safePullInRepo(projectDir));
                    return;
                }
                if (which == 2) {
                    showBranchPicker(projectDir);
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void showBranchPicker(@NonNull File projectDir) {
        showToast(getString(R.string.msg_workflow_loading_branches), false);
        mAiExecutor.execute(() -> {
            final List<String> branches = WorkflowHelper.listLocalBranches(projectDir);
            mMainHandler.post(() -> {
                if (isFinishing()) {
                    return;
                }
                if (branches.isEmpty()) {
                    showToast(getString(R.string.msg_workflow_no_branches), true);
                    return;
                }
                String[] names = branches.toArray(new String[0]);
                new AlertDialog.Builder(this)
                    .setTitle(R.string.title_workflow_branches)
                    .setItems(names, (dialog, which) -> {
                        WorkflowHelper.invalidateGitStatus(projectDir);
                        sendWorkflowCommand(
                            WorkflowHelper.checkoutBranch(projectDir, branches.get(which)));
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            });
        });
    }

    private void showRunScriptPicker(@NonNull File projectDir) {
        List<String> scripts = WorkflowHelper.listPackageScripts(projectDir);
        if (scripts.isEmpty()) {
            // Still cd into the project so the user can run commands manually.
            sendWorkflowCommand(WorkflowHelper.cdToRepo(projectDir));
            showToast(getString(R.string.msg_workflow_no_scripts), true);
            return;
        }
        String[] names = scripts.toArray(new String[0]);
        new AlertDialog.Builder(this)
            .setTitle(R.string.title_workflow_run_script)
            .setItems(names, (dialog, which) ->
                sendWorkflowCommand(WorkflowHelper.cdAndRunScript(projectDir, scripts.get(which))))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void setNewSessionButtonView() {
        View newSessionButton = findViewById(R.id.new_session_button);
        newSessionButton.setOnClickListener(v -> mTermuxTerminalSessionActivityClient.addNewSession(false, null));
        newSessionButton.setOnLongClickListener(v -> {
            TextInputDialogUtils.textInput(TermuxActivity.this, R.string.title_create_named_session, null,
                R.string.action_create_named_session_confirm, text -> mTermuxTerminalSessionActivityClient.addNewSession(false, text),
                R.string.action_new_session_failsafe, text -> mTermuxTerminalSessionActivityClient.addNewSession(true, text),
                -1, null, null);
            return true;
        });
    }

    private void setToggleKeyboardView() {
        findViewById(R.id.toggle_keyboard_button).setOnClickListener(v -> {
            mTermuxTerminalViewClient.onToggleSoftKeyboardRequest();
            getDrawer().closeDrawers();
        });

        findViewById(R.id.toggle_keyboard_button).setOnLongClickListener(v -> {
            toggleTerminalToolbar();
            return true;
        });
    }





    private void registerOnBackPressedHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                DrawerLayout drawer = getDrawer();
                if (drawer != null && (drawer.isDrawerOpen(GravityCompat.START)
                    || drawer.isDrawerOpen(GravityCompat.END))) {
                    drawer.closeDrawers();
                    return;
                }
                if (LauncherMode.isEnabled(TermuxActivity.this) && mOpenedFromLauncher) {
                    Intent home = new Intent(TermuxActivity.this, LauncherHomeActivity.class);
                    home.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                    startActivity(home);
                    finishActivityIfNotFinishing();
                    return;
                }
                finishActivityIfNotFinishing();
            }
        });
    }

    private void maybeRequestPostNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (PermissionUtils.checkPermission(this, Manifest.permission.POST_NOTIFICATIONS)) {
            return;
        }
        PermissionUtils.requestPermission(this, Manifest.permission.POST_NOTIFICATIONS, 2001);
    }

    /** @deprecated Use {@link #registerOnBackPressedHandler()} / OnBackPressedDispatcher. */
    @Deprecated
    @SuppressLint("MissingSuperCall")
    @Override
    public void onBackPressed() {
        // Route through OnBackPressedDispatcher (callback registered above); do not call
        // super.onBackPressed() or the deprecated Activity path double-finishes.
        getOnBackPressedDispatcher().onBackPressed();
    }

    public void finishActivityIfNotFinishing() {
        // prevent duplicate calls to finish() if called from multiple places
        if (!TermuxActivity.this.isFinishing()) {
            finish();
        }
    }

    /** Show a toast and dismiss the last one if still visible. */
    public void showToast(String text, boolean longDuration) {
        if (text == null || text.isEmpty()) return;
        if (mLastToast != null) mLastToast.cancel();
        mLastToast = Toast.makeText(TermuxActivity.this, text, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
        mLastToast.setGravity(Gravity.TOP, 0, 0);
        mLastToast.show();
    }



    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenuInfo menuInfo) {
        // Prefer Material bottom sheet over the legacy floating ContextMenu.
        menu.clear();
        v.post(() -> {
            closeContextMenu();
            showTerminalActionsSheet();
        });
    }

    /** Hook system menu to show actions sheet instead. */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        showTerminalActionsSheet();
        return false;
    }

    /** Grouped terminal / session / app actions (replaces classic ContextMenu). */
    public void showTerminalActionsSheet() {
        TerminalSession currentSession = getCurrentSession();
        if (currentSession == null || isFinishing()) {
            return;
        }

        final BottomSheetDialog sheet = new BottomSheetDialog(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        boolean autoFillEnabled = mTerminalView.isAutoFillEnabled();
        boolean hasSelection = !DataUtils.isNullOrEmpty(mTerminalView.getStoredSelectedText());

        addSheetSection(root, R.string.sheet_section_clipboard);
        addSheetAction(root, sheet, R.string.action_paste,
            CONTEXT_MENU_PASTE_ID);
        if (hasSelection) {
            addSheetAction(root, sheet, R.string.action_share_selected_text,
                CONTEXT_MENU_SHARE_SELECTED_TEXT);
        }
        addSheetAction(root, sheet, R.string.action_select_url, CONTEXT_MENU_SELECT_URL_ID);
        addSheetAction(root, sheet, R.string.action_share_transcript, CONTEXT_MENU_SHARE_TRANSCRIPT_ID);
        if (autoFillEnabled) {
            addSheetAction(root, sheet, R.string.action_autofill_username, CONTEXT_MENU_AUTOFILL_USERNAME);
            addSheetAction(root, sheet, R.string.action_autofill_password, CONTEXT_MENU_AUTOFILL_PASSWORD);
        }

        addSheetSection(root, R.string.sheet_section_session);
        addSheetAction(root, sheet, R.string.action_reset_terminal, CONTEXT_MENU_RESET_TERMINAL_ID);
        addSheetAction(root, sheet,
            getResources().getString(R.string.action_kill_process, currentSession.getPid()),
            CONTEXT_MENU_KILL_PROCESS_ID);

        addSheetSection(root, R.string.sheet_section_dev);
        addSheetAction(root, sheet, R.string.action_open_preview, CONTEXT_MENU_PREVIEW_ID);
        addSheetAction(root, sheet, R.string.action_workflow_ai, CONTEXT_MENU_AI_ID);

        addSheetSection(root, R.string.sheet_section_app);
        addSheetAction(root, sheet, R.string.action_style_terminal, CONTEXT_MENU_STYLING_ID);
        addSheetAction(root, sheet, R.string.action_toggle_keep_screen_on, CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON);
        addSheetAction(root, sheet, R.string.action_open_help, CONTEXT_MENU_HELP_ID);
        addSheetAction(root, sheet, R.string.action_onboarding_rerun, CONTEXT_MENU_ONBOARDING_ID);
        addSheetAction(root, sheet, R.string.action_open_settings, CONTEXT_MENU_SETTINGS_ID);
        addSheetAction(root, sheet, R.string.action_report_issue, CONTEXT_MENU_REPORT_ID);

        sheet.setContentView(root);
        sheet.setOnDismissListener(d -> mTerminalView.onContextMenuClosed(null));
        sheet.show();
    }

    private void addSheetSection(@NonNull LinearLayout root, int titleRes) {
        TextView title = new TextView(this);
        title.setText(titleRes);
        title.setPadding(0, (int) (12 * getResources().getDisplayMetrics().density), 0, 4);
        title.setTextAppearance(this, android.R.style.TextAppearance_Medium);
        // TalkBack treats section labels as headings in the actions sheet.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            title.setAccessibilityHeading(true);
        }
        root.addView(title);
    }

    private void addSheetAction(@NonNull LinearLayout root, @NonNull BottomSheetDialog sheet,
                                int labelRes, int actionId) {
        addSheetAction(root, sheet, getString(labelRes), actionId);
    }

    private void addSheetAction(@NonNull LinearLayout root, @NonNull BottomSheetDialog sheet,
                                @NonNull String label, int actionId) {
        com.google.android.material.button.MaterialButton btn =
            new com.google.android.material.button.MaterialButton(this, null,
                android.R.attr.buttonBarButtonStyle);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
        btn.setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btn.setOnClickListener(v -> {
            sheet.dismiss();
            dispatchContextAction(actionId);
        });
        root.addView(btn);
    }

    private void dispatchContextAction(int actionId) {
        TerminalSession session = getCurrentSession();
        switch (actionId) {
            case CONTEXT_MENU_PASTE_ID:
                if (mTermuxTerminalSessionActivityClient != null) {
                    mTermuxTerminalSessionActivityClient.onPasteTextFromClipboard(null);
                }
                return;
            case CONTEXT_MENU_PREVIEW_ID:
                ActivityUtils.startActivity(this,
                    LocalhostPreviewActivity.createIntent(this, WorkflowHelper.AI_PREVIEW_PORT));
                return;
            case CONTEXT_MENU_AI_ID:
                startAiSession();
                return;
            case CONTEXT_MENU_SELECT_URL_ID:
                mTermuxTerminalViewClient.showUrlSelection();
                return;
            case CONTEXT_MENU_SHARE_TRANSCRIPT_ID:
                mTermuxTerminalViewClient.shareSessionTranscript();
                return;
            case CONTEXT_MENU_SHARE_SELECTED_TEXT:
                mTermuxTerminalViewClient.shareSelectedText();
                return;
            case CONTEXT_MENU_AUTOFILL_USERNAME:
                mTerminalView.requestAutoFillUsername();
                return;
            case CONTEXT_MENU_AUTOFILL_PASSWORD:
                mTerminalView.requestAutoFillPassword();
                return;
            case CONTEXT_MENU_RESET_TERMINAL_ID:
                onResetTerminalSession(session);
                return;
            case CONTEXT_MENU_KILL_PROCESS_ID:
                showKillSessionDialog(session);
                return;
            case CONTEXT_MENU_STYLING_ID:
                showStylingDialog();
                return;
            case CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON:
                toggleKeepScreenOn();
                return;
            case CONTEXT_MENU_HELP_ID:
                ActivityUtils.startActivity(this, new Intent(this, HelpActivity.class));
                return;
            case CONTEXT_MENU_ONBOARDING_ID:
                OnboardingWizardUi.showFromStart(this);
                return;
            case CONTEXT_MENU_SETTINGS_ID:
                ActivityUtils.startActivity(this, new Intent(this, SettingsActivity.class));
                return;
            case CONTEXT_MENU_REPORT_ID:
                mTermuxTerminalViewClient.reportIssueFromTranscript();
                return;
            default:
                break;
        }
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        dispatchContextAction(item.getItemId());
        return true;
    }

    @Override
    public void onContextMenuClosed(Menu menu) {
        super.onContextMenuClosed(menu);
        // onContextMenuClosed() is triggered twice if back button is pressed to dismiss instead of tap for some reason
        mTerminalView.onContextMenuClosed(menu);
    }

    private void showKillSessionDialog(TerminalSession session) {
        if (session == null) return;

        final AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setIcon(android.R.drawable.ic_dialog_alert);
        b.setMessage(R.string.title_confirm_kill_process);
        b.setPositiveButton(android.R.string.yes, (dialog, id) -> {
            dialog.dismiss();
            session.finishIfRunning();
        });
        b.setNegativeButton(android.R.string.no, null);
        b.show();
    }

    private void onResetTerminalSession(TerminalSession session) {
        if (session != null) {
            session.reset();
            showToast(getResources().getString(R.string.msg_terminal_reset), true);

            if (mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient.onResetTerminalSession();
        }
    }

    private void showStylingDialog() {
        Intent stylingIntent = new Intent();
        stylingIntent.setClassName(TermuxConstants.TERMUX_STYLING_PACKAGE_NAME,
            TermuxConstants.TERMUX_STYLING_APP.TERMUX_STYLING_ACTIVITY_NAME);
        try {
            startActivity(stylingIntent);
            return;
        } catch (ActivityNotFoundException | IllegalArgumentException ignored) {
            // Try the modern main activity name used by newer Termux:Styling builds.
        }
        try {
            Intent main = new Intent();
            main.setClassName(TermuxConstants.TERMUX_STYLING_PACKAGE_NAME,
                TermuxConstants.TERMUX_STYLING_APP.TERMUX_STYLING_MAIN_ACTIVITY_NAME);
            startActivity(main);
            return;
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            // Fall through to install / wrong-package dialog.
        }

        // Stock Termux:Styling cannot shareUserId / signature with this fork.
        final String stockStylingPackage = "com.termux.styling";
        boolean stockInstalled = false;
        try {
            getPackageManager().getPackageInfo(stockStylingPackage, 0);
            stockInstalled = true;
        } catch (PackageManager.NameNotFoundException ignored) {
            // not installed
        }
        String message;
        if (stockInstalled) {
            message = getString(R.string.error_styling_stock_installed,
                TermuxConstants.TERMUX_STYLING_APP_NAME,
                stockStylingPackage,
                TermuxConstants.TERMUX_STYLING_PACKAGE_NAME);
        } else {
            message = getString(R.string.error_styling_not_installed,
                TermuxConstants.TERMUX_STYLING_APP_NAME,
                TermuxConstants.TERMUX_STYLING_PACKAGE_NAME);
        }
        // F-Droid only has stock Styling — point at this fork's GitHub Releases.
        Uri installUri = Uri.parse(TermuxConstants.TERMUX_GITHUB_REPO_URL + "/releases");
        new AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton(R.string.action_styling_install,
                (dialog, which) -> ActivityUtils.startActivity(this,
                    new Intent(Intent.ACTION_VIEW, installUri)))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }
    private void toggleKeepScreenOn() {
        if (mTerminalView.getKeepScreenOn()) {
            mTerminalView.setKeepScreenOn(false);
            mPreferences.setKeepScreenOn(false);
        } else {
            mTerminalView.setKeepScreenOn(true);
            mPreferences.setKeepScreenOn(true);
        }
    }



    /**
     * For processes to access primary external storage (/sdcard, /storage/emulated/0, ~/storage/shared),
     * termux needs to be granted legacy WRITE_EXTERNAL_STORAGE or MANAGE_EXTERNAL_STORAGE permissions
     * if targeting targetSdkVersion 30 (android 11) and running on sdk 30 (android 11) and higher.
     */
    public void requestStoragePermission(boolean isPermissionCallback) {
        new Thread() {
            @Override
            public void run() {
                // Do not ask for permission again
                int requestCode = isPermissionCallback ? -1 : PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION;

                // If permission is granted, then also setup storage symlinks.
                if(PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(
                    TermuxActivity.this, requestCode, !isPermissionCallback)) {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.invapp.shared.R.string.msg_storage_permission_granted_on_request));

                    TermuxInstaller.setupStorageSymlinks(TermuxActivity.this);
                } else {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.invapp.shared.R.string.msg_storage_permission_not_granted_on_request));
                }
            }
        }.start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Logger.logVerbose(LOG_TAG, "onActivityResult: requestCode: " + requestCode + ", resultCode: "  + resultCode + ", data: "  + IntentUtils.getIntentString(data));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Logger.logVerbose(LOG_TAG, "onRequestPermissionsResult: requestCode: " + requestCode + ", permissions: "  + Arrays.toString(permissions) + ", grantResults: "  + Arrays.toString(grantResults));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }



    public int getNavBarHeight() {
        return mNavBarHeight;
    }

    public TermuxActivityRootView getTermuxActivityRootView() {
        return mTermuxActivityRootView;
    }

    public View getTermuxActivityBottomSpaceView() {
        return mTermuxActivityBottomSpaceView;
    }

    public ExtraKeysView getExtraKeysView() {
        return mExtraKeysView;
    }

    public TermuxTerminalExtraKeys getTermuxTerminalExtraKeys() {
        return mTermuxTerminalExtraKeys;
    }

    public void setExtraKeysView(ExtraKeysView extraKeysView) {
        mExtraKeysView = extraKeysView;
    }

    public DrawerLayout getDrawer() {
        return (DrawerLayout) findViewById(R.id.drawer_layout);
    }


    public ViewPager getTerminalToolbarViewPager() {
        return (ViewPager) findViewById(R.id.terminal_toolbar_view_pager);
    }

    public float getTerminalToolbarDefaultHeight() {
        return mTerminalToolbarDefaultHeight;
    }

    public boolean isTerminalViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 0;
    }

    public boolean isTerminalToolbarTextInputViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 1;
    }


    public void termuxSessionListNotifyUpdated() {
        mTermuxSessionListViewController.notifyDataSetChanged();
    }

    public boolean isVisible() {
        return mIsVisible;
    }

    public boolean isOnResumeAfterOnCreate() {
        return mIsOnResumeAfterOnCreate;
    }

    public boolean isActivityRecreated() {
        return mIsActivityRecreated;
    }



    public TermuxService getTermuxService() {
        return mTermuxService;
    }

    public TerminalView getTerminalView() {
        return mTerminalView;
    }

    public TermuxTerminalViewClient getTermuxTerminalViewClient() {
        return mTermuxTerminalViewClient;
    }

    public TermuxTerminalSessionActivityClient getTermuxTerminalSessionClient() {
        return mTermuxTerminalSessionActivityClient;
    }

    @Nullable
    public TerminalSession getCurrentSession() {
        if (mTerminalView != null)
            return mTerminalView.getCurrentSession();
        else
            return null;
    }

    public TermuxAppSharedPreferences getPreferences() {
        return mPreferences;
    }

    public TermuxAppSharedProperties getProperties() {
        return mProperties;
    }




    public static void updateTermuxActivityStyling(Context context, boolean recreateActivity) {
        // Make sure that terminal styling is always applied.
        Intent stylingIntent = new Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, recreateActivity);
        context.sendBroadcast(stylingIntent);
    }

    private void registerTermuxActivityBroadcastReceiver() {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);

        // Shell tools (termux-setup-storage → am/termux-am) send these; must be exported.
        ContextCompat.registerReceiver(this, mTermuxActivityBroadcastReceiver, intentFilter,
            ContextCompat.RECEIVER_EXPORTED);
    }

    private void unregisterTermuxActivityBroadcastReceiver() {
        unregisterReceiver(mTermuxActivityBroadcastReceiver);
    }

    private void fixTermuxActivityBroadcastReceiverIntent(Intent intent) {
        if (intent == null) return;

        String extraReloadStyle = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
        if ("storage".equals(extraReloadStyle)) {
            intent.removeExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
            intent.setAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);
        }
    }

    class TermuxActivityBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;

            if (mIsVisible) {
                fixTermuxActivityBroadcastReceiverIntent(intent);

                switch (intent.getAction()) {
                    case TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH:
                        Logger.logDebug(LOG_TAG, "Received intent to notify app crash");
                        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, LOG_TAG);
                        return;
                    case TERMUX_ACTIVITY.ACTION_RELOAD_STYLE:
                        Logger.logDebug(LOG_TAG, "Received intent to reload styling");
                        reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
                        return;
                    case TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS:
                        Logger.logDebug(LOG_TAG, "Received intent to request storage permissions");
                        requestStoragePermission(false);
                        return;
                    default:
                }
            }
        }
    }

    private void reloadActivityStyling(boolean recreateActivity) {
        if (mProperties != null) {
            reloadProperties();

            if (mTermuxTerminalExtraKeys != null) {
                mTermuxTerminalExtraKeys.setExtraKeys();
            }

            if (mExtraKeysView != null) {
                mExtraKeysView.setButtonTextAllCaps(mProperties.shouldExtraKeysTextBeAllCaps());
                mExtraKeysView.reload(mTermuxTerminalExtraKeys.getExtraKeysInfo(), mTerminalToolbarDefaultHeight);
            }

            // Update NightMode.APP_NIGHT_MODE
            TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());
        }

        setMargins();
        setTerminalToolbarHeight();

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onReloadActivityStyling();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadActivityStyling();

        // To change the activity and drawer theme, activity needs to be recreated.
        // It will destroy the activity, including all stored variables and views, and onCreate()
        // will be called again. Extra keys input text, terminal sessions and transcripts will be preserved.
        if (recreateActivity) {
            Logger.logDebug(LOG_TAG, "Recreating activity");
            TermuxActivity.this.recreate();
        }
    }



    public static void startTermuxActivity(@NonNull final Context context) {
        ActivityUtils.startActivity(context, newInstance(context));
    }

    public static Intent newInstance(@NonNull final Context context) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

}
