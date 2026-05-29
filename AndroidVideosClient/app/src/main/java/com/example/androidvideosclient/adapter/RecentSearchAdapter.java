package com.example.androidvideosclient.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidvideosclient.R;

import java.util.ArrayList;
import java.util.List;

public class RecentSearchAdapter extends RecyclerView.Adapter<RecentSearchAdapter.VH> {

    public interface Listener {
        void onQuerySelected(String query);
        void onQueryRemoved(String query);
    }

    private List<String> items = new ArrayList<>();
    private final Listener listener;

    public RecentSearchAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setItems(List<String> items) {
        this.items = new ArrayList<>(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_recent_search, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        String q = items.get(pos);
        h.query.setText(q);
        h.itemView.setOnClickListener(v -> listener.onQuerySelected(q));
        h.remove.setOnClickListener(v -> listener.onQueryRemoved(q));
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView query;
        ImageView remove;
        VH(@NonNull View v) {
            super(v);
            query  = v.findViewById(R.id.recent_query);
            remove = v.findViewById(R.id.remove_recent);
        }
    }
}
