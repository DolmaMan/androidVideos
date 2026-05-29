package com.example.androidvideosclient;

import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidvideosclient.adapter.CommentAdapter;
import com.example.androidvideosclient.model.Comment;
import com.example.androidvideosclient.model.VideoFile;
import com.example.androidvideosclient.model.VideoGroup;
import com.example.androidvideosclient.network.ApiClient;
import com.google.gson.Gson;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class PlayerActivity extends AppCompatActivity {

    public static final String EXTRA_VIDEO_JSON = "video_group_json";

    // ── Views ─────────────────────────────────────────────────────────────────
    private ViewGroup    playerFrame;
    private PlayerView   playerView;
    private ProgressBar  bufferingProgress;
    private View         controlsOverlay;
    private ImageButton  btnBack, btnFavorite, btnPlayPause;
    private ImageButton  btnReplay10, btnForward10, btnFullscreen, btnVolume;
    private TextView     playerTitle, timeCurrent, timeTotal, btnSpeed, btnQuality;
    private SeekBar      seekTimeline, seekVolume;
    private View         scrollContent;
    private TextView     commentsHeader, detailTitle;
    private RecyclerView commentsRecycler;
    private EditText     commentInput;
    private ImageButton  btnSendComment;

    // ── Player ────────────────────────────────────────────────────────────────
    private ExoPlayer  player;
    private VideoGroup videoGroup;
    private String     currentQuality;
    private boolean    isFavorite;

    // ── Seek / time ───────────────────────────────────────────────────────────
    private boolean isSeekingByUser = false;
    private long    cachedDuration  = C.TIME_UNSET; // ms; populated via multiple fallbacks

    // ── Controls visibility ───────────────────────────────────────────────────
    private boolean isFullscreen    = false;
    private boolean controlsVisible = true;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final long HIDE_DELAY_MS = 3_000;

    private final Runnable hideControlsRunnable = this::hideControls;

    /**
     * The progress loop. Uses try-finally so postDelayed is GUARANTEED to run
     * even if an exception occurs inside the loop body — this is what keeps the
     * loop alive for the entire lifetime of the activity.
     */
    private final Runnable progressRunnable = new Runnable() {
        @Override public void run() {
            try {
                if (player != null && !isSeekingByUser) {
                    syncTimeUI();
                }
            } catch (Exception ignored) {
                // never let an exception break the loop
            } finally {
                handler.postDelayed(this, 250); // always reschedule
            }
        }
    };

    // ── Comments ──────────────────────────────────────────────────────────────
    private CommentAdapter commentAdapter;

    // ══════════════════════════════════════════════════════════════════════════

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_player);
        bindViews();
        parseIntent();
        setupInsets();
        initPlayer();
        setupControls();
        setupComments();
        loadComments();
    }

    // ── Binding ───────────────────────────────────────────────────────────────

    private void bindViews() {
        playerFrame      = findViewById(R.id.player_frame);
        playerView       = findViewById(R.id.player_view);
        bufferingProgress = findViewById(R.id.buffering_progress);
        controlsOverlay  = findViewById(R.id.controls_overlay);
        btnBack          = findViewById(R.id.btn_back);
        btnFavorite      = findViewById(R.id.btn_favorite);
        btnPlayPause     = findViewById(R.id.btn_play_pause);
        btnReplay10      = findViewById(R.id.btn_replay10);
        btnForward10     = findViewById(R.id.btn_forward10);
        btnFullscreen    = findViewById(R.id.btn_fullscreen);
        btnVolume        = findViewById(R.id.btn_volume);
        playerTitle      = findViewById(R.id.player_title);
        timeCurrent      = findViewById(R.id.time_current);
        timeTotal        = findViewById(R.id.time_total);
        btnSpeed         = findViewById(R.id.btn_speed);
        btnQuality       = findViewById(R.id.btn_quality);
        seekTimeline     = findViewById(R.id.seek_timeline);
        seekVolume       = findViewById(R.id.seek_volume);
        scrollContent    = findViewById(R.id.scroll_content);
        commentsHeader   = findViewById(R.id.comments_header);
        detailTitle      = findViewById(R.id.detail_title);
        commentsRecycler = findViewById(R.id.comments_recycler);
        commentInput     = findViewById(R.id.comment_input);
        btnSendComment   = findViewById(R.id.btn_send_comment);
    }

    private void parseIntent() {
        String json = getIntent().getStringExtra(EXTRA_VIDEO_JSON);
        videoGroup = new Gson().fromJson(json, VideoGroup.class);
        isFavorite = videoGroup.isFavorite();
        playerTitle.setText(videoGroup.getTitle());
        detailTitle.setText(videoGroup.getTitle());
        updateFavoriteIcon();
        currentQuality = pickHighestQuality();
        btnQuality.setText(currentQuality.isEmpty() ? "—" : currentQuality);

        // Seed cachedDuration immediately from server-provided metadata (TagLib value).
        // This makes the seekbar and time labels work from the very first frame,
        // regardless of where the moov atom is in the MP4 file.
        if (videoGroup.getFiles() != null) {
            for (VideoFile f : videoGroup.getFiles()) {
                if (f.getDurationMs() > 0) {
                    cachedDuration = f.getDurationMs();
                    if (timeTotal != null) timeTotal.setText(formatTime(cachedDuration));
                    break; // all quality variants of the same video have the same duration
                }
            }
        }
    }

    private void setupInsets() {
        View topControls = findViewById(R.id.top_controls);
        if (topControls == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(topControls, (v, insets) -> {
            int top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), top + dpToPx(4),
                    v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
    }

    // ── Player init ───────────────────────────────────────────────────────────

    private void initPlayer() {
        Map<String, String> headers = new HashMap<>();
        headers.put("ngrok-skip-browser-warning", "true");

        DefaultHttpDataSource.Factory httpFactory = new DefaultHttpDataSource.Factory()
                .setDefaultRequestProperties(headers)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(15_000);

        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(
                        new DefaultMediaSourceFactory(this).setDataSourceFactory(httpFactory))
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build();

        playerView.setPlayer(player);

        player.addListener(new Player.Listener() {

            @Override
            public void onPlaybackStateChanged(int state) {
                if (bufferingProgress != null) {
                    bufferingProgress.setVisibility(
                            state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                }
                if (state == Player.STATE_READY || state == Player.STATE_BUFFERING) {
                    refreshCachedDuration();
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (btnPlayPause != null) {
                    btnPlayPause.setImageResource(
                            isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
                }
                if (isPlaying) scheduleHideControls(); else cancelHideControls();
            }

            @Override
            public void onTimelineChanged(@NonNull Timeline timeline, int reason) {
                // Timeline updates whenever ExoPlayer reads new metadata (including
                // the moov atom of a non-faststart MP4).
                refreshCachedDuration();
            }

            @Override
            public void onPositionDiscontinuity(
                    @NonNull Player.PositionInfo oldPos,
                    @NonNull Player.PositionInfo newPos,
                    int reason) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && !isSeekingByUser) {
                    syncTimeUI();
                }
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                Toast.makeText(PlayerActivity.this,
                        "Ошибка: " + error.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        updatePlayerFrameHeight();
        startPlayback(currentQuality, 0);
        handler.post(progressRunnable); // starts the loop; only stopped in onDestroy
    }

    private void startPlayback(String quality, long resumeMs) {
        String url = buildStreamUrl(quality);
        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)));
        player.prepare();
        if (resumeMs > 0) player.seekTo(resumeMs);
        player.setPlayWhenReady(true);
        // Fetch duration via MediaMetadataRetriever as a fallback for non-faststart MP4.
        // This runs on a background thread and updates cachedDuration when done.
        fetchDurationFallback(url);
    }

    private String buildStreamUrl(String quality) {
        return ApiClient.BASE_URL
                + "api/videos/" + videoGroup.getId()
                + "/stream?quality=" + quality;
    }

    /**
     * Uses Android's MediaMetadataRetriever to extract the video duration.
     * Runs in a background thread; posts result to main thread.
     * This is the most reliable fallback: works even when ExoPlayer can't make
     * range requests to read the moov atom at the end of non-faststart MP4.
     */
    private void fetchDurationFallback(String url) {
        Map<String, String> headers = Collections.singletonMap("ngrok-skip-browser-warning", "true");
        new Thread(() -> {
            try {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                mmr.setDataSource(url, headers);
                String s = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                mmr.release();
                if (s == null) return;
                long ms = Long.parseLong(s);
                if (ms <= 0) return;
                runOnUiThread(() -> {
                    if (cachedDuration <= 0) {
                        cachedDuration = ms;
                        if (timeTotal != null) timeTotal.setText(formatTime(ms));
                    }
                });
            } catch (Exception ignored) {}
        }).start();
    }

    // ── Duration helpers ──────────────────────────────────────────────────────

    /**
     * Tries all available ExoPlayer APIs to get duration (ms).
     * Side-effects: caches the result in cachedDuration.
     */
    private long effectiveDuration() {
        if (player == null) return cachedDuration > 0 ? cachedDuration : 0;

        long d = player.getDuration();
        if (d != C.TIME_UNSET && d > 0) { cachedDuration = d; return d; }

        d = player.getContentDuration();
        if (d != C.TIME_UNSET && d > 0) { cachedDuration = d; return d; }

        try {
            Timeline tl = player.getCurrentTimeline();
            if (!tl.isEmpty()) {
                Timeline.Window w = new Timeline.Window();
                tl.getWindow(player.getCurrentMediaItemIndex(), w);
                if (w.durationUs != C.TIME_UNSET && w.durationUs > 0) {
                    d = w.durationUs / 1000;
                    cachedDuration = d;
                    return d;
                }
            }
        } catch (Exception ignored) {}

        return cachedDuration > 0 ? cachedDuration : 0;
    }

    /** Called whenever ExoPlayer state/timeline changes — refreshes cachedDuration. */
    private void refreshCachedDuration() {
        long d = effectiveDuration();
        if (d > 0 && timeTotal != null) timeTotal.setText(formatTime(d));
    }

    // ── UI sync ───────────────────────────────────────────────────────────────

    /**
     * Updates timeCurrent and seekTimeline to reflect current playback position.
     * timeCurrent ALWAYS updates (even without knowing duration).
     * seekTimeline only updates when duration is known.
     */
    private void syncTimeUI() {
        if (player == null) return;
        long cur = player.getCurrentPosition();
        long dur = effectiveDuration();

        // Always show current time — proves the loop is alive
        if (timeCurrent != null) timeCurrent.setText(formatTime(Math.max(0, cur)));

        if (dur > 0) {
            if (seekTimeline != null) {
                seekTimeline.setProgress((int) (cur * 1000L / dur));
            }
            if (timeTotal != null) timeTotal.setText(formatTime(dur));
        }
    }

    // ── Controls setup ────────────────────────────────────────────────────────

    private void setupControls() {
        playerView.setOnClickListener(v -> toggleControls());
        controlsOverlay.setOnClickListener(v -> toggleControls());

        btnBack.setOnClickListener(v -> finish());

        btnPlayPause.setOnClickListener(v -> {
            if (player.isPlaying()) player.pause(); else player.play();
            resetHideTimer();
        });

        btnReplay10.setOnClickListener(v -> {
            player.seekBack();
            resetHideTimer();
        });
        btnForward10.setOnClickListener(v -> {
            player.seekForward();
            resetHideTimer();
        });

        seekTimeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar sb) {
                isSeekingByUser = true;
                cancelHideControls();
            }
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                long dur = effectiveDuration();
                if (dur > 0 && timeCurrent != null) {
                    timeCurrent.setText(formatTime(progress * dur / 1000L));
                }
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                long dur = effectiveDuration();
                if (dur > 0) {
                    player.seekTo(Math.max(0, sb.getProgress() * dur / 1000L));
                }
                isSeekingByUser = false;
                resetHideTimer();
            }
        });

        seekVolume.setMax(100);
        seekVolume.setProgress(100);
        seekVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser) player.setVolume(p / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { cancelHideControls(); }
            @Override public void onStopTrackingTouch(SeekBar sb)  { resetHideTimer(); }
        });

        btnVolume.setOnClickListener(v -> {
            boolean muted = player.getVolume() == 0;
            player.setVolume(muted ? 1f : 0f);
            seekVolume.setProgress(muted ? 100 : 0);
            resetHideTimer();
        });

        btnSpeed.setOnClickListener(v -> showSpeedMenu());
        btnQuality.setOnClickListener(v -> showQualityMenu());
        btnFullscreen.setOnClickListener(v -> {
            if (isFullscreen) exitFullscreen(); else enterFullscreen();
        });
        btnFavorite.setOnClickListener(v -> toggleFavorite());
    }

    // ── Controls show/hide ────────────────────────────────────────────────────

    private void toggleControls() {
        if (controlsVisible) hideControls(); else showControls();
    }

    private void showControls() {
        controlsVisible = true;
        controlsOverlay.setVisibility(View.VISIBLE);
        scheduleHideControls();
    }

    private void hideControls() {
        controlsVisible = false;
        controlsOverlay.setVisibility(View.INVISIBLE);
    }

    private void scheduleHideControls() {
        handler.removeCallbacks(hideControlsRunnable);
        handler.postDelayed(hideControlsRunnable, HIDE_DELAY_MS);
    }

    private void cancelHideControls() {
        handler.removeCallbacks(hideControlsRunnable);
    }

    private void resetHideTimer() {
        if (!controlsVisible) showControls(); else scheduleHideControls();
    }

    // ── Speed ─────────────────────────────────────────────────────────────────

    private final String[] SPEED_LABELS = {"0.25×","0.5×","0.75×","1×","1.25×","1.5×","2×"};
    private final float[]  SPEED_VALUES = {0.25f,  0.5f,  0.75f, 1f,  1.25f,  1.5f, 2f};

    private void showSpeedMenu() {
        PopupMenu menu = new PopupMenu(this, btnSpeed);
        for (int i = 0; i < SPEED_LABELS.length; i++)
            menu.getMenu().add(0, i, i, SPEED_LABELS[i]);
        menu.setOnMenuItemClickListener(item -> {
            int idx = item.getItemId();
            player.setPlaybackSpeed(SPEED_VALUES[idx]);
            btnSpeed.setText(SPEED_LABELS[idx]);
            return true;
        });
        menu.show();
    }

    // ── Quality ───────────────────────────────────────────────────────────────

    private void showQualityMenu() {
        List<VideoFile> files = videoGroup.getFiles();
        if (files == null || files.isEmpty()) {
            Toast.makeText(this, "Нет доступных качеств", Toast.LENGTH_SHORT).show();
            return;
        }
        PopupMenu menu = new PopupMenu(this, btnQuality);
        for (int i = 0; i < files.size(); i++) {
            String q = files.get(i).getQuality();
            menu.getMenu().add(0, i, i, q.equals(currentQuality) ? "✓  " + q : q);
        }
        menu.setOnMenuItemClickListener(item -> {
            VideoFile sel = files.get(item.getItemId());
            if (!sel.getQuality().equals(currentQuality)) {
                long pos = player.getCurrentPosition();
                currentQuality = sel.getQuality();
                btnQuality.setText(currentQuality);
                cachedDuration = C.TIME_UNSET; // reset for new stream
                startPlayback(currentQuality, pos);
            }
            return true;
        });
        menu.show();
    }

    private String pickHighestQuality() {
        List<VideoFile> files = videoGroup.getFiles();
        if (files == null || files.isEmpty()) return "";
        return files.stream()
                .max((a, b) -> Integer.compare(parseQNum(a.getQuality()), parseQNum(b.getQuality())))
                .map(VideoFile::getQuality)
                .orElse(files.get(0).getQuality());
    }

    private static int parseQNum(String q) {
        if (q == null) return 0;
        try { return Integer.parseInt(q.replaceAll("[^0-9]", "")); }
        catch (NumberFormatException e) { return 0; }
    }

    // ── Favorite ──────────────────────────────────────────────────────────────

    private void toggleFavorite() {
        isFavorite = !isFavorite;
        updateFavoriteIcon();
        String token = ""; // TODO: real JWT
        if (token.isEmpty()) {
            Toast.makeText(this, "Требуется авторизация", Toast.LENGTH_SHORT).show();
            isFavorite = !isFavorite;
            updateFavoriteIcon();
        }
    }

    private void updateFavoriteIcon() {
        if (btnFavorite != null)
            btnFavorite.setImageResource(
                    isFavorite ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
    }

    // ── Fullscreen ────────────────────────────────────────────────────────────

    private void enterFullscreen() {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private void exitFullscreen() {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) applyFullscreenLayout();
        else                                                               applyPortraitLayout();
    }

    private void applyFullscreenLayout() {
        isFullscreen = true;
        if (scrollContent != null) scrollContent.setVisibility(View.GONE);
        ViewGroup.LayoutParams lp = playerFrame.getLayoutParams();
        lp.width = lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        playerFrame.setLayoutParams(lp);
        WindowInsetsControllerCompat wic = WindowCompat
                .getInsetsController(getWindow(), getWindow().getDecorView());
        wic.hide(WindowInsetsCompat.Type.systemBars());
        wic.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (btnFullscreen != null) btnFullscreen.setImageResource(R.drawable.ic_fullscreen_exit);
    }

    private void applyPortraitLayout() {
        isFullscreen = false;
        if (scrollContent != null) scrollContent.setVisibility(View.VISIBLE);
        updatePlayerFrameHeight();
        WindowInsetsControllerCompat wic = WindowCompat
                .getInsetsController(getWindow(), getWindow().getDecorView());
        wic.show(WindowInsetsCompat.Type.systemBars());
        if (btnFullscreen != null) btnFullscreen.setImageResource(R.drawable.ic_fullscreen);
    }

    private void updatePlayerFrameHeight() {
        int w = getResources().getDisplayMetrics().widthPixels;
        ViewGroup.LayoutParams lp = playerFrame.getLayoutParams();
        lp.width  = ViewGroup.LayoutParams.MATCH_PARENT;
        lp.height = Math.max(dpToPx(240), w * 10 / 16);
        playerFrame.setLayoutParams(lp);
    }

    // ── Comments ──────────────────────────────────────────────────────────────

    private void setupComments() {
        commentAdapter = new CommentAdapter();
        commentsRecycler.setLayoutManager(new LinearLayoutManager(this));
        commentsRecycler.setAdapter(commentAdapter);
        commentsRecycler.setNestedScrollingEnabled(false);

        commentInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                submitComment(); return true;
            }
            return false;
        });
        btnSendComment.setOnClickListener(v -> submitComment());
    }

    private void loadComments() {
        ApiClient.get().getComments(videoGroup.getId()).enqueue(new Callback<List<Comment>>() {
            @Override
            public void onResponse(@NonNull Call<List<Comment>> c,
                                   @NonNull Response<List<Comment>> r) {
                if (r.isSuccessful() && r.body() != null) {
                    commentAdapter.setItems(r.body());
                    if (commentsHeader != null)
                        commentsHeader.setText("Комментарии (" + r.body().size() + ")");
                }
            }
            @Override public void onFailure(@NonNull Call<List<Comment>> c,
                                            @NonNull Throwable t) {}
        });
    }

    private void submitComment() {
        String text = commentInput.getText().toString().trim();
        if (text.isEmpty()) return;
        Toast.makeText(this, "Требуется авторизация для комментариев", Toast.LENGTH_SHORT).show();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String formatTime(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000, h = s / 3600; s %= 3600;
        long m = s / 60; s %= 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s)
                     : String.format("%02d:%02d", m, s);
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private void hideKeyboard() {
        View f = getCurrentFocus();
        if (f != null)
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(f.getWindowToken(), 0);
    }

    // ── Back ──────────────────────────────────────────────────────────────────

    @Override
    public void onBackPressed() {
        if (isFullscreen) { exitFullscreen(); return; }
        super.onBackPressed();
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(progressRunnable);
        handler.removeCallbacks(hideControlsRunnable);
        if (player != null) { player.release(); player = null; }
    }
}
