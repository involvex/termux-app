package com.invapp.app.launcher;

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

final class LauncherAppAdapter extends RecyclerView.Adapter<LauncherAppAdapter.Holder> {

    interface Listener {
        void onAppClicked(@NonNull LauncherAppEntry entry);
        void onAppLongClicked(@NonNull LauncherAppEntry entry);
    }

    private final List<LauncherAppEntry> mAll = new ArrayList<>();
    private final List<LauncherAppEntry> mVisible = new ArrayList<>();
    private final Listener mListener;
    private String mQuery = "";

    LauncherAppAdapter(@NonNull Listener listener) {
        mListener = listener;
    }

    void setApps(@NonNull List<LauncherAppEntry> apps) {
        mAll.clear();
        mAll.addAll(apps);
        applyFilter();
    }

    void setQuery(@NonNull String query) {
        mQuery = query;
        applyFilter();
    }

    private void applyFilter() {
        int previous = mVisible.size();
        mVisible.clear();
        for (LauncherAppEntry entry : mAll) {
            if (entry.matchesQuery(mQuery)) {
                mVisible.add(entry);
            }
        }
        if (previous > 0) {
            notifyItemRangeRemoved(0, previous);
        }
        if (!mVisible.isEmpty()) {
            notifyItemRangeInserted(0, mVisible.size());
        }
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
            .inflate(R.layout.item_launcher_app, parent, false);
        return new Holder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        final LauncherAppEntry entry = mVisible.get(position);
        holder.label.setText(entry.label);
        setTopIcon(holder.label, entry.icon);
        holder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mListener.onAppClicked(entry);
            }
        });
        holder.itemView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                mListener.onAppLongClicked(entry);
                return true;
            }
        });
    }

    @Override
    public int getItemCount() {
        return mVisible.size();
    }

    static void setTopIcon(@NonNull TextView view, Drawable icon) {
        if (icon == null) {
            view.setCompoundDrawables(null, null, null, null);
            return;
        }
        Drawable sized = icon.mutate();
        int size = (int) (48 * view.getResources().getDisplayMetrics().density);
        sized.setBounds(0, 0, size, size);
        view.setCompoundDrawables(null, sized, null, null);
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final TextView label;

        Holder(@NonNull View itemView) {
            super(itemView);
            label = itemView.findViewById(R.id.launcher_app_label);
        }
    }
}
