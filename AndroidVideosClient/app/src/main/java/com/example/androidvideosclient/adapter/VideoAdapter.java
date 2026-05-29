package com.example.androidvideosclient.adapter;

import android.content.Context;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidvideosclient.R;
import com.example.androidvideosclient.model.VideoFile;
import com.example.androidvideosclient.model.VideoGroup;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class VideoAdapter extends RecyclerView.Adapter<VideoAdapter.VideoVH> {

    public interface OnVideoClickListener {
        void onVideoClick(VideoGroup group);
    }

    private List<VideoGroup> fullList = new ArrayList<>();
    private List<VideoGroup> displayList = new ArrayList<>();
    private final OnVideoClickListener listener;

    public VideoAdapter(OnVideoClickListener listener) {
        this.listener = listener;
    }

    public void setData(List<VideoGroup> data) {
        fullList = new ArrayList<>(data);
        displayList = new ArrayList<>(data);
        notifyDataSetChanged();
    }

    /** Filter video list client-side by title substring. */
    public void filter(String query) {
        String q = query.trim().toLowerCase();
        if (q.isEmpty()) {
            displayList = new ArrayList<>(fullList);
        } else {
            displayList = fullList.stream()
                    .filter(v -> v.getTitle().toLowerCase().contains(q))
                    .collect(Collectors.toList());
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VideoVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_video, parent, false);
        return new VideoVH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VideoVH h, int position) {
        VideoGroup group = displayList.get(position);
        Context ctx = h.itemView.getContext();

        h.title.setText(group.getTitle());
        h.commentCount.setText(String.valueOf(group.getCommentCount()));
        h.date.setText(formatDate(group.getAddedDate()));

        // Quality badges
        h.qualityBadges.removeAllViews();
        if (group.getFiles() != null) {
            for (VideoFile file : group.getFiles()) {
                TextView badge = new TextView(ctx);
                badge.setText(file.getQuality());
                badge.setTextColor(0xFFFFFFFF);
                badge.setTextSize(10f);
                badge.setBackground(ctx.getDrawable(R.drawable.bg_quality_badge));

                int ph = dpToPx(ctx, 5);
                int pv = dpToPx(ctx, 2);
                badge.setPadding(ph, pv, ph, pv);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginStart(dpToPx(ctx, 4));
                badge.setLayoutParams(lp);

                h.qualityBadges.addView(badge);
            }
        }

        h.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onVideoClick(group);
        });
    }

    @Override
    public int getItemCount() { return displayList.size(); }

    private String formatDate(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        try {
            OffsetDateTime dt = OffsetDateTime.parse(iso, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            long ms = dt.toInstant().toEpochMilli();
            return DateUtils.getRelativeTimeSpanString(ms,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE).toString();
        } catch (DateTimeParseException e) {
            return iso.length() > 10 ? iso.substring(0, 10) : iso;
        }
    }

    private static int dpToPx(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    static class VideoVH extends RecyclerView.ViewHolder {
        TextView title, commentCount, date;
        LinearLayout qualityBadges;

        VideoVH(@NonNull View v) {
            super(v);
            title        = v.findViewById(R.id.video_title);
            commentCount = v.findViewById(R.id.comment_count);
            date         = v.findViewById(R.id.video_date);
            qualityBadges = v.findViewById(R.id.quality_badges);
        }
    }
}
