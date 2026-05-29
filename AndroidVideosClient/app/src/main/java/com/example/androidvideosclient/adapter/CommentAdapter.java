package com.example.androidvideosclient.adapter;

import android.content.res.ColorStateList;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidvideosclient.R;
import com.example.androidvideosclient.model.Comment;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

public class CommentAdapter extends RecyclerView.Adapter<CommentAdapter.VH> {

    private static final int[] AVATAR_COLORS = {
            0xFF1565C0, 0xFF00897B, 0xFF558B2F, 0xFFD84315,
            0xFF6A1B9A, 0xFF283593, 0xFF00695C, 0xFF37474F
    };

    private List<Comment> items = new ArrayList<>();

    public void setItems(List<Comment> data) {
        items = new ArrayList<>(data);
        notifyDataSetChanged();
    }

    public void addItem(Comment c) {
        items.add(0, c);
        notifyItemInserted(0);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_comment, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        Comment c = items.get(pos);

        // Letter avatar
        String name = c.getUserName();
        String letter = name.isEmpty() ? "?" : String.valueOf(name.charAt(0)).toUpperCase();
        h.avatar.setText(letter);
        int color = AVATAR_COLORS[Math.abs(name.hashCode()) % AVATAR_COLORS.length];
        h.avatar.setBackgroundTintList(ColorStateList.valueOf(color));

        h.user.setText(name);
        h.date.setText(formatDate(c.getCreatedAt()));
        h.text.setText(c.getText());
    }

    @Override
    public int getItemCount() { return items.size(); }

    private String formatDate(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        try {
            OffsetDateTime dt = OffsetDateTime.parse(iso, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            return DateUtils.getRelativeTimeSpanString(
                    dt.toInstant().toEpochMilli(),
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                    DateUtils.FORMAT_ABBREV_RELATIVE).toString();
        } catch (DateTimeParseException e) {
            return iso.length() > 10 ? iso.substring(0, 10) : iso;
        }
    }

    static class VH extends RecyclerView.ViewHolder {
        TextView avatar, user, date, text;
        VH(@NonNull View v) {
            super(v);
            avatar = v.findViewById(R.id.avatar_letter);
            user   = v.findViewById(R.id.comment_user);
            date   = v.findViewById(R.id.comment_date);
            text   = v.findViewById(R.id.comment_text);
        }
    }
}
