package com.invapp.app.launcher;

import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.invapp.R;

import java.util.ArrayList;
import java.util.List;

final class LauncherDockAdapter extends RecyclerView.Adapter<LauncherDockAdapter.Holder> {

    interface Listener {
        void onDockClicked(int index, @NonNull LauncherDockPin pin);
        void onDockLongClicked(int index, @NonNull LauncherDockPin pin);
    }

    private final List<LauncherDockPin> mPins = new ArrayList<>();
    private final Listener mListener;
    private final PackageManager mPackageManager;
    private final Drawable mTerminalIcon;

    LauncherDockAdapter(@NonNull PackageManager packageManager,
                        @NonNull Drawable terminalIcon,
                        @NonNull Listener listener) {
        mPackageManager = packageManager;
        mTerminalIcon = terminalIcon;
        mListener = listener;
    }

    void setPins(@NonNull List<LauncherDockPin> pins) {
        int previous = mPins.size();
        mPins.clear();
        mPins.addAll(pins);
        if (previous > 0) {
            notifyItemRangeRemoved(0, previous);
        }
        if (!mPins.isEmpty()) {
            notifyItemRangeInserted(0, mPins.size());
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
            .inflate(R.layout.item_launcher_dock, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        final int index = position;
        final LauncherDockPin pin = mPins.get(position);
        if (pin.isEmpty()) {
            holder.label.setText("");
            holder.label.setAlpha(0.35f);
            LauncherAppAdapter.setTopIcon(holder.label, null);
        } else {
            holder.label.setAlpha(1f);
            holder.label.setText(pin.label);
            LauncherAppAdapter.setTopIcon(holder.label, iconFor(pin));
        }
        holder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mListener.onDockClicked(index, pin);
            }
        });
        holder.itemView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                mListener.onDockLongClicked(index, pin);
                return true;
            }
        });
    }

    @Override
    public int getItemCount() {
        return mPins.size();
    }

    private Drawable iconFor(@NonNull LauncherDockPin pin) {
        if (pin.isTerminal()) {
            return mTerminalIcon;
        }
        try {
            return mPackageManager.getActivityIcon(
                new ComponentName(pin.packageName, pin.className));
        } catch (PackageManager.NameNotFoundException e) {
            try {
                return mPackageManager.getApplicationIcon(pin.packageName);
            } catch (PackageManager.NameNotFoundException ignored) {
                return mTerminalIcon;
            }
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView label;

        Holder(@NonNull View itemView) {
            super(itemView);
            label = itemView.findViewById(R.id.launcher_dock_label);
        }
    }
}
