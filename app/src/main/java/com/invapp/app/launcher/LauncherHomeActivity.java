package com.invapp.app.launcher;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.invapp.R;
import com.invapp.app.TermuxActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Graphical Android home screen: wallpaper, dock, swipe-up app drawer, widgets.
 * Registered as HOME only while the opt-in alias is enabled.
 */
public final class LauncherHomeActivity extends AppCompatActivity
    implements LauncherAppAdapter.Listener, LauncherDockAdapter.Listener {

    private static final int PAGE_HOME = 0;
    private static final int PAGE_WIDGETS = 1;

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mIo = Executors.newSingleThreadExecutor();

    private View mHomePage;
    private View mWidgetsPage;
    private View mDrawer;
    private EditText mSearch;
    private TextView mPageLabel;
    private RecyclerView mDrawerList;
    private RecyclerView mDockList;
    private LinearLayout mWidgetContainer;

    private LauncherAppAdapter mAppAdapter;
    private LauncherDockAdapter mDockAdapter;
    private LauncherWidgetController mWidgets;
    private GestureDetector mGestures;

    private final List<LauncherDockPin> mDockPins = new ArrayList<>();
    private int mPage = PAGE_HOME;
    private int mReplaceDockIndex = -1;
    private boolean mDrawerOpen;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_launcher_home);

        View root = findViewById(R.id.launcher_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        mHomePage = findViewById(R.id.launcher_home_page);
        mWidgetsPage = findViewById(R.id.launcher_widgets_page);
        mDrawer = findViewById(R.id.launcher_drawer);
        mSearch = findViewById(R.id.launcher_drawer_search);
        mPageLabel = findViewById(R.id.launcher_page_label);
        mDrawerList = findViewById(R.id.launcher_drawer_list);
        mDockList = findViewById(R.id.launcher_dock_list);
        mWidgetContainer = findViewById(R.id.launcher_widget_container);

        mAppAdapter = new LauncherAppAdapter(this);
        mDrawerList.setLayoutManager(new GridLayoutManager(this, 4));
        mDrawerList.setAdapter(mAppAdapter);

        Drawable terminalIcon = getApplicationInfo().loadIcon(getPackageManager());
        mDockAdapter = new LauncherDockAdapter(getPackageManager(), terminalIcon, this);
        mDockList.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        mDockList.setAdapter(mDockAdapter);

        mWidgets = new LauncherWidgetController(this);
        mWidgets.attach(mWidgetContainer);
        if (savedInstanceState != null) {
            mWidgets.onRestoreInstanceState(savedInstanceState);
        }

        findViewById(R.id.launcher_open_drawer).setOnClickListener(v -> openDrawer(false));
        findViewById(R.id.launcher_open_widgets).setOnClickListener(v -> showPage(PAGE_WIDGETS));
        findViewById(R.id.launcher_back_home).setOnClickListener(v -> showPage(PAGE_HOME));
        findViewById(R.id.launcher_add_widget).setOnClickListener(v -> mWidgets.startPick());
        findViewById(R.id.launcher_drawer_close).setOnClickListener(v -> closeDrawer());

        mSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                mAppAdapter.setQuery(s != null ? s.toString() : "");
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        mGestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null || mDrawerOpen) {
                    return false;
                }
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dy) > Math.abs(dx) && dy < -120 && mPage == PAGE_HOME) {
                    openDrawer(false);
                    return true;
                }
                if (Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 120) {
                    if (dx < 0) {
                        showPage(PAGE_WIDGETS);
                    } else {
                        showPage(PAGE_HOME);
                    }
                    return true;
                }
                return false;
            }
        });
        mHomePage.setClickable(true);
        mWidgetsPage.setClickable(true);
        mHomePage.setOnTouchListener(this::onPageTouch);
        mWidgetsPage.setOnTouchListener(this::onPageTouch);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (mDrawerOpen) {
                    closeDrawer();
                    return;
                }
                if (mPage != PAGE_HOME) {
                    showPage(PAGE_HOME);
                    return;
                }
                // Stay on the home screen.
            }
        });

        reloadDock();
        loadAppsAsync();
        showPage(PAGE_HOME);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        closeDrawer();
        showPage(PAGE_HOME);
    }

    @Override
    protected void onStart() {
        super.onStart();
        mWidgets.startListening();
    }

    @Override
    protected void onStop() {
        mWidgets.stopListening();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        mIo.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mWidgets.onSaveInstanceState(outState);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (mWidgets.onActivityResult(requestCode, resultCode, data)) {
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!mDrawerOpen) {
            mGestures.onTouchEvent(ev);
        }
        return super.dispatchTouchEvent(ev);
    }

    private boolean onPageTouch(@NonNull View view, @NonNull MotionEvent event) {
        boolean handled = mGestures.onTouchEvent(event);
        if (event.getAction() == MotionEvent.ACTION_UP) {
            view.performClick();
        }
        return handled;
    }

    private void showPage(int page) {
        mPage = page;
        mHomePage.setVisibility(page == PAGE_HOME ? View.VISIBLE : View.GONE);
        mWidgetsPage.setVisibility(page == PAGE_WIDGETS ? View.VISIBLE : View.GONE);
        mPageLabel.setText(page == PAGE_WIDGETS
            ? R.string.title_launcher_widgets
            : R.string.title_launcher_home);
        if (page == PAGE_WIDGETS) {
            mWidgets.refresh();
        }
    }

    private void openDrawer(boolean replaceMode) {
        if (!replaceMode) {
            mReplaceDockIndex = -1;
        }
        mDrawerOpen = true;
        mDrawer.setVisibility(View.VISIBLE);
        mSearch.setText("");
        mAppAdapter.setQuery("");
        mSearch.requestFocus();
    }

    private void closeDrawer() {
        mDrawerOpen = false;
        mReplaceDockIndex = -1;
        mDrawer.setVisibility(View.GONE);
        mSearch.setText("");
    }

    private void reloadDock() {
        mIo.execute(() -> {
            final List<LauncherDockPin> pins = LauncherAppCatalog.loadDock(LauncherHomeActivity.this);
            mMain.post(() -> {
                mDockPins.clear();
                mDockPins.addAll(pins);
                mDockAdapter.setPins(mDockPins);
            });
        });
    }

    private void persistDock() {
        LauncherAppCatalog.saveDock(this, mDockPins);
        mDockAdapter.setPins(mDockPins);
    }

    private void loadAppsAsync() {
        mIo.execute(() -> {
            final List<LauncherAppEntry> apps =
                LauncherAppCatalog.loadLaunchableApps(LauncherHomeActivity.this);
            mMain.post(() -> mAppAdapter.setApps(apps));
        });
    }

    @Override
    public void onAppClicked(@NonNull LauncherAppEntry entry) {
        if (mReplaceDockIndex >= 0 && mReplaceDockIndex < mDockPins.size()) {
            mDockPins.set(mReplaceDockIndex, new LauncherDockPin(
                LauncherDockPin.KIND_APP, entry.packageName, entry.className, entry.label));
            persistDock();
            closeDrawer();
            return;
        }
        launchApp(entry.packageName, entry.className);
        closeDrawer();
    }

    @Override
    public void onAppLongClicked(@NonNull LauncherAppEntry entry) {
        int slot = firstEmptyDockSlot();
        if (slot < 0) {
            Toast.makeText(this, R.string.msg_launcher_dock_full, Toast.LENGTH_SHORT).show();
            return;
        }
        mDockPins.set(slot, new LauncherDockPin(
            LauncherDockPin.KIND_APP, entry.packageName, entry.className, entry.label));
        persistDock();
        Toast.makeText(this, getString(R.string.msg_launcher_pinned, entry.label), Toast.LENGTH_SHORT)
            .show();
    }

    @Override
    public void onDockClicked(int index, @NonNull LauncherDockPin pin) {
        if (pin.isEmpty()) {
            mReplaceDockIndex = index;
            openDrawer(true);
            return;
        }
        if (pin.isTerminal()) {
            Intent intent = new Intent(this, TermuxActivity.class);
            intent.putExtra(TermuxActivity.EXTRA_FROM_LAUNCHER, true);
            startActivity(intent);
            return;
        }
        launchApp(pin.packageName, pin.className);
    }

    @Override
    public void onDockLongClicked(int index, @NonNull LauncherDockPin pin) {
        if (pin.isTerminal()) {
            Toast.makeText(this, R.string.msg_launcher_terminal_pinned, Toast.LENGTH_SHORT).show();
            return;
        }
        final int slot = index;
        new AlertDialog.Builder(this)
            .setTitle(pin.isEmpty()
                ? getString(R.string.title_launcher_pin)
                : pin.label)
            .setItems(new CharSequence[] {
                getString(R.string.action_launcher_replace),
                getString(R.string.action_launcher_unpin)
            }, (dialog, which) -> {
                if (which == 0) {
                    mReplaceDockIndex = slot;
                    openDrawer(true);
                } else if (!pin.isEmpty()) {
                    mDockPins.set(slot, LauncherDockPin.empty());
                    persistDock();
                }
            })
            .show();
    }

    private int firstEmptyDockSlot() {
        for (int i = 0; i < mDockPins.size(); i++) {
            if (mDockPins.get(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    private void launchApp(@NonNull String packageName, @NonNull String className) {
        LauncherApps launcherApps = (LauncherApps) getSystemService(LAUNCHER_APPS_SERVICE);
        ComponentName cn = new ComponentName(packageName, className);
        try {
            if (launcherApps != null) {
                launcherApps.startMainActivity(cn, Process.myUserHandle(), null, null);
                return;
            }
        } catch (Exception ignored) {
            // Fall through to a plain launch intent.
        }
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        intent.setComponent(cn);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, R.string.msg_launcher_launch_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
