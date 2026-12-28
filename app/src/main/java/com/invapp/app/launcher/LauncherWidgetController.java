package com.invapp.app.launcher;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.invapp.R;

import java.util.ArrayList;
import java.util.List;

/** Hosts home-screen widgets on the launcher widgets page. */
final class LauncherWidgetController {

    static final int HOST_ID = 0x49565801;
    static final int REQUEST_PICK = 4101;
    static final int REQUEST_BIND = 4102;
    static final int REQUEST_CONFIGURE = 4103;

    private final Activity mActivity;
    private final AppWidgetHost mHost;
    private final AppWidgetManager mManager;
    private LinearLayout mContainer;
    private int mPendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    @Nullable
    private ComponentName mPendingProvider;

    LauncherWidgetController(@NonNull Activity activity) {
        mActivity = activity;
        mHost = new AppWidgetHost(activity.getApplicationContext(), HOST_ID);
        mManager = AppWidgetManager.getInstance(activity.getApplicationContext());
    }

    void attach(@NonNull LinearLayout container) {
        mContainer = container;
    }

    void startListening() {
        mHost.startListening();
        refresh();
    }

    void stopListening() {
        mHost.stopListening();
    }

    void refresh() {
        if (mContainer == null) {
            return;
        }
        mContainer.removeAllViews();
        List<Integer> ids = LauncherPrefs.getWidgetIds(mActivity);
        List<Integer> kept = new ArrayList<>();
        for (Integer idObj : ids) {
            if (idObj == null) {
                continue;
            }
            int id = idObj;
            AppWidgetProviderInfo info = mManager.getAppWidgetInfo(id);
            if (info == null) {
                mHost.deleteAppWidgetId(id);
                continue;
            }
            kept.add(id);
            final int widgetId = id;
            AppWidgetHostView view = mHost.createView(mActivity, id, info);
            view.setAppWidget(id, info);
            view.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    confirmRemove(widgetId);
                    return true;
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) (12 * mActivity.getResources().getDisplayMetrics().density);
            mContainer.addView(view, lp);
        }
        LauncherPrefs.setWidgetIds(mActivity, kept);
    }

    void startPick() {
        mPendingProvider = null;
        mPendingWidgetId = mHost.allocateAppWidgetId();
        Intent pick = new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK);
        pick.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mPendingWidgetId);
        try {
            mActivity.startActivityForResult(pick, REQUEST_PICK);
        } catch (Exception e) {
            mHost.deleteAppWidgetId(mPendingWidgetId);
            mPendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
            Toast.makeText(mActivity, R.string.msg_launcher_widget_pick_failed, Toast.LENGTH_SHORT).show();
        }
    }

    boolean onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode != REQUEST_PICK && requestCode != REQUEST_BIND
            && requestCode != REQUEST_CONFIGURE) {
            return false;
        }
        int widgetId = mPendingWidgetId;
        if (data != null) {
            widgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            ComponentName provider = data.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER);
            if (provider != null) {
                mPendingProvider = provider;
            }
        }
        if (resultCode != Activity.RESULT_OK || widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                mHost.deleteAppWidgetId(widgetId);
            }
            clearPending();
            return true;
        }
        mPendingWidgetId = widgetId;
        if (requestCode == REQUEST_PICK || requestCode == REQUEST_BIND) {
            if (mManager.getAppWidgetInfo(widgetId) == null) {
                if (requestCode == REQUEST_PICK && requestBind(widgetId)) {
                    return true;
                }
                mHost.deleteAppWidgetId(widgetId);
                clearPending();
                Toast.makeText(mActivity, R.string.msg_launcher_widget_bind_failed, Toast.LENGTH_LONG)
                    .show();
                return true;
            }
            if (!configureIfNeeded(widgetId)) {
                persistAndRefresh(widgetId);
            }
            return true;
        }
        persistAndRefresh(widgetId);
        return true;
    }

    private boolean requestBind(int widgetId) {
        ComponentName provider = mPendingProvider;
        if (provider == null) {
            return false;
        }
        if (mManager.bindAppWidgetIdIfAllowed(widgetId, provider)) {
            if (!configureIfNeeded(widgetId)) {
                persistAndRefresh(widgetId);
            }
            return true;
        }
        Intent bind = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
        bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        bind.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider);
        try {
            mActivity.startActivityForResult(bind, REQUEST_BIND);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void clearPending() {
        mPendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        mPendingProvider = null;
    }

    private boolean configureIfNeeded(int widgetId) {
        AppWidgetProviderInfo info = mManager.getAppWidgetInfo(widgetId);
        if (info == null || info.configure == null) {
            return false;
        }
        Intent configure = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
        configure.setComponent(info.configure);
        configure.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        try {
            mActivity.startActivityForResult(configure, REQUEST_CONFIGURE);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void persistAndRefresh(int widgetId) {
        List<Integer> ids = LauncherPrefs.getWidgetIds(mActivity);
        if (!ids.contains(widgetId)) {
            ids.add(widgetId);
            LauncherPrefs.setWidgetIds(mActivity, ids);
        }
        clearPending();
        refresh();
    }

    private void confirmRemove(final int widgetId) {
        new AlertDialog.Builder(mActivity)
            .setTitle(R.string.title_launcher_widget_remove)
            .setMessage(R.string.msg_launcher_widget_remove)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                List<Integer> ids = LauncherPrefs.getWidgetIds(mActivity);
                ids.remove(Integer.valueOf(widgetId));
                LauncherPrefs.setWidgetIds(mActivity, ids);
                mHost.deleteAppWidgetId(widgetId);
                refresh();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    void onSaveInstanceState(@NonNull Bundle out) {
        out.putInt("launcher_pending_widget", mPendingWidgetId);
        if (mPendingProvider != null) {
            out.putParcelable("launcher_pending_provider", mPendingProvider);
        }
    }

    void onRestoreInstanceState(@Nullable Bundle in) {
        if (in != null) {
            mPendingWidgetId = in.getInt("launcher_pending_widget",
                AppWidgetManager.INVALID_APPWIDGET_ID);
            mPendingProvider = in.getParcelable("launcher_pending_provider");
        }
    }
}
