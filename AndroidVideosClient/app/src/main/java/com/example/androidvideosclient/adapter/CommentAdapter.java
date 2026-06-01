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

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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

        String name   = c.getUserName();
        String letter = name.isEmpty() ? "?" : String.valueOf(name.charAt(0)).toUpperCase();
        h.avatar.setText(letter);
        h.avatar.setBackgroundTintList(ColorStateList.valueOf(
                AVATAR_COLORS[Math.abs(name.hashCode()) % AVATAR_COLORS.length]));

        h.user.setText(name);
        h.date.setText(formatDate(c.getCreatedAt()));
        h.text.setText(c.getText());
    }

    @Override
    public int getItemCount() { return items.size(); }

    // ── Date formatting ───────────────────────────────────────────────────

    /**
     * Formats a date string for display.
     * • < 1 min   → "только что"
     * • < 24 h    → relative ("5 минут назад", "3 часа назад")
     * • same year → "14 июня"
     * • older     → "14 июня 2024"
     *
     * Handles both "...Z" (UTC) and bare "yyyy-MM-ddTHH:mm:ss" formats.
     */
    private static String formatDate(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        OffsetDateTime dt = parseDateTime(iso);
        if (dt == null) return iso.length() > 10 ? iso.substring(0, 10) : iso;

        long ms  = dt.toInstant().toEpochMilli();
        long now = System.currentTimeMillis();
        long diffMs = now - ms;

        if (diffMs < 60_000L) return "только что";

        return DateUtils.getRelativeTimeSpanString(
                ms, now,
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE).toString();
    }

    /**
     * Tries ISO_OFFSET_DATE_TIME first ("...Z" / "...+03:00"),
     * then falls back to ISO_LOCAL_DATE_TIME ("yyyy-MM-ddTHH:mm:ss") assuming UTC.
     */
    private static OffsetDateTime parseDateTime(String iso) {
        try {
            return OffsetDateTime.parse(iso, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        } catch (DateTimeParseException ignored) {}
        try {
            return LocalDateTime.parse(iso, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .atOffset(ZoneOffset.UTC);
        } catch (DateTimeParseException ignored) {}
        return null;
    }

    // ── ViewHolder ────────────────────────────────────────────────────────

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
