package com.example.androidvideosclient;

import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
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
import androidx.media3.common.Timeline;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidvideosclient.adapter.CommentAdapter;
import com.example.androidvideosclient.auth.AuthManager;
import com.example.androidvideosclient.model.Comment;
import com.example.androidvideosclient.model.VideoFile;
import com.example.androidvideosclient.model.VideoGroup;
import com.example.androidvideosclient.network.ApiClient;
import com.google.gson.Gson;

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
    private TextView     commentsLoading, commentsEmpty;
    private View         commentInputBar, commentInputRow, commentAuthPrompt;
    private EditText     commentInput;
    private ImageButton  btnSendComment;

    // ── Player ────────────────────────────────────────────────────────────────
    private ExoPlayer  player;
    private VideoGroup videoGroup;
    private String     currentQuality;
    private boolean    isFavorite;

    // ── Time ──────────────────────────────────────────────────────────────────
    /** Duration in ms. Set from server's TagLib value; updated from ExoPlayer when available. */
    private long cachedDuration = C.TIME_UNSET;
    /** True while user is dragging seekbar — blocks progressRunnable updates. */
    private boolean isSeekingByUser = false;

    // ── Controls visibility ───────────────────────────────────────────────────
    private boolean isFullscreen    = false;
    private boolean controlsVisible = true;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final long HIDE_DELAY_MS = 3_000;
    private final Runnable hideControlsRunnable = this::hideControls;

    /**
     * Progress loop — runs every 250ms on the main thread.
     * Uses try-finally so postDelayed is ALWAYS called even on exception,
     * keeping the loop alive for the full activity lifetime.
     */
    private final Runnable progressRunnable = new Runnable() {
        @Override public void run() {
            try {
                if (player != null && !isSeekingByUser) syncTimeUI();
            } catch (Exception ignored) {
            } finally {
                handler.postDelayed(this, 250);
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
        commentsRecycler  = findViewById(R.id.comments_recycler);
        commentsLoading   = findViewById(R.id.comments_loading);
        commentsEmpty     = findViewById(R.id.comments_empty);
        commentInputBar   = findViewById(R.id.comment_input_bar);
        commentInputRow   = findViewById(R.id.comment_input_row);
        commentAuthPrompt = findViewById(R.id.comment_auth_prompt);
        commentInput      = findViewById(R.id.comment_input);
        btnSendComment    = findViewById(R.id.btn_send_comment);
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

        // Seed duration from server's TagLib value — valid before ExoPlayer prepares.
        if (videoGroup.getFiles() != null) {
            for (VideoFile f : videoGroup.getFiles()) {
                if (f.getDurationMs() > 0) {
                    cachedDuration = f.getDurationMs();
                    if (timeTotal != null) timeTotal.setText(formatTime(cachedDuration));
                    break;
                }
            }
        }
    }

    private void setupInsets() {
        // Status bar → pad the top player controls bar
        View top = findViewById(R.id.top_controls);
        if (top != null) {
            ViewCompat.setOnApplyWindowInsetsListener(top, (v, insets) -> {
                int t = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
                v.setPadding(v.getPaddingLeft(), t + dpToPx(4),
                        v.getPaddingRight(), v.getPaddingBottom());
                return insets;
            });
        }
        // Navigation bar → pad the comment input bar so it sits above system buttons
        if (commentInputBar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(commentInputBar, (v, insets) -> {
                int navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(),
                        v.getPaddingRight(), navBottom);
                return insets;
            });
        }
    }

    // ── ExoPlayer ─────────────────────────────────────────────────────────────

    private void initPlayer() {
        // All HTTP requests (initial GET + all Range requests) go through
        // DefaultHttpDataSource with our custom headers, including the ngrok
        // bypass header.  This is why MediaPlayer failed: its MediaHTTPConnection
        // made range requests WITHOUT our headers and they timed out/errored.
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
                if (bufferingProgress != null)
                    bufferingProgress.setVisibility(
                            state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                // Try to grab duration as soon as ExoPlayer has the info
                if (state == Player.STATE_READY || state == Player.STATE_BUFFERING)
                    refreshCachedDuration();
            }

            /**
             * Fired every time ExoPlayer's internal timeline changes — including
             * the moment it finishes parsing the moov atom and learns the duration.
             * This is the most reliable hook for non-faststart MP4 over HTTP.
             */
            @Override
            public void onTimelineChanged(@NonNull Timeline timeline, int reason) {
                if (timeline.isEmpty()) return;
                try {
                    Timeline.Window w = new Timeline.Window();
                    timeline.getWindow(player.getCurrentMediaItemIndex(), w);
                    if (w.durationUs != C.TIME_UNSET && w.durationUs > 0) {
                        long ms = w.durationUs / 1000;
                        cachedDuration = ms;
                        if (timeTotal != null) timeTotal.setText(formatTime(ms));
                    }
                } catch (Exception ignored) {}
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (btnPlayPause != null)
                    btnPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
                if (isPlaying) scheduleHideControls(); else cancelHideControls();
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                Toast.makeText(PlayerActivity.this,
                        "Ошибка: " + error.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        updatePlayerFrameHeight();

        // Start playback; seekTo(0) means start from beginning.
        loadMediaAndSeek(currentQuality, 0);

        handler.post(progressRunnable);
    }

    /**
     * The ONLY way to seek in this app.
     *
     * We always do a full media-item restart:
     *   setMediaItem → prepare → seekTo(posMs) → play
     *
     * Why not plain player.seekTo()?
     *   player.seekTo() needs the MP4 seek-map (stbl/stco from moov).
     *   If ExoPlayer hasn't finished reading moov yet, seekTo() is a no-op.
     *
     * Why does restart work?
     *   1. ExoPlayer makes an initial GET (no Range) → reads first KB → finds moov
     *      (fast-start file) → builds seek map in milliseconds.
     *   2. With the seek map it calculates byte offset N for posMs.
     *   3. It makes one precise "Range: bytes=N-" request via DefaultHttpDataSource
     *      (which includes our ngrok header — unlike MediaHTTPConnection).
     *   4. Video plays from posMs.
     *
     * cachedDuration is preserved so the seekbar max never resets mid-seek.
     */
    private void loadMediaAndSeek(String quality, long posMs) {
        long savedDuration = cachedDuration;

        String url = ApiClient.BASE_URL
                + "api/videos/" + videoGroup.getId()
                + "/stream?quality=" + quality;

        player.setMediaItem(MediaItem.fromUri(Uri.parse(url)));
        player.prepare();
        if (posMs > 0) player.seekTo(posMs);
        player.setPlayWhenReady(true);

        if (savedDuration > 0) cachedDuration = savedDuration;
    }

    // ── Duration helpers ──────────────────────────────────────────────────────

    private long effectiveDuration() {
        if (player == null) return cachedDuration > 0 ? cachedDuration : 0;
        long d = player.getDuration();
        if (d != C.TIME_UNSET && d > 0) { cachedDuration = d; return d; }
        d = player.getContentDuration();
        if (d != C.TIME_UNSET && d > 0) { cachedDuration = d; return d; }
        return cachedDuration > 0 ? cachedDuration : 0;
    }

    private void refreshCachedDuration() {
        long d = effectiveDuration();
        if (d > 0 && timeTotal != null) timeTotal.setText(formatTime(d));
    }

    // ── UI sync ───────────────────────────────────────────────────────────────

    private void syncTimeUI() {
        if (player == null) return;
        long cur = player.getCurrentPosition();
        long dur = effectiveDuration();
        long buf = player.getBufferedPosition();

        if (timeCurrent != null) timeCurrent.setText(formatTime(Math.max(0, cur)));
        if (dur > 0 && seekTimeline != null) {
            seekTimeline.setProgress((int) (cur * 1000L / dur));
            seekTimeline.setSecondaryProgress((int) (buf * 1000L / dur));
        }
        if (dur > 0 && timeTotal != null) timeTotal.setText(formatTime(dur));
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

        // ── Timeline seekbar ─────────────────────────────────────────────────
        seekTimeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar sb) {
                isSeekingByUser = true;
                cancelHideControls();
            }
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser) return;
                long dur = effectiveDuration();
                if (dur > 0 && timeCurrent != null)
                    timeCurrent.setText(formatTime(progress * dur / 1000L));
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                isSeekingByUser = false;
                long dur = effectiveDuration();
                if (dur > 0) {
                    long seekMs = Math.max(0, (long) sb.getProgress() * dur / 1000L);
                    // Full restart so ExoPlayer reads moov first, then range-seeks.
                    loadMediaAndSeek(currentQuality, seekMs);
                }
                resetHideTimer();
            }
        });

        // ── Volume seekbar ───────────────────────────────────────────────────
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
        if (files == null || files.isEmpty()) return;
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
                cachedDuration = C.TIME_UNSET;
                // Re-seed from the new file's duration if available
                if (sel.getDurationMs() > 0) {
                    cachedDuration = sel.getDurationMs();
                    if (timeTotal != null) timeTotal.setText(formatTime(cachedDuration));
                }
                loadMediaAndSeek(currentQuality, pos);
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

    // ── Favourite ─────────────────────────────────────────────────────────────

    private void toggleFavorite() {
        String token = AuthManager.bearerToken(this);
        if (token.isEmpty()) {
            Toast.makeText(this, getString(R.string.auth_required), Toast.LENGTH_SHORT).show();
            return;
        }
        isFavorite = !isFavorite;
        updateFavoriteIcon();
        Call<Void> call = isFavorite
                ? ApiClient.get().addFavorite(token, videoGroup.getId())
                : ApiClient.get().removeFavorite(token, videoGroup.getId());
        call.enqueue(new Callback<Void>() {
            @Override public void onResponse(@NonNull Call<Void> c, @NonNull Response<Void> r) {
                if (!r.isSuccessful()) rollbackFavorite();
            }
            @Override public void onFailure(@NonNull Call<Void> c, @NonNull Throwable t) {
                rollbackFavorite();
                Toast.makeText(PlayerActivity.this, "Ошибка сети", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void rollbackFavorite() {
        runOnUiThread(() -> { isFavorite = !isFavorite; updateFavoriteIcon(); });
    }

    private void updateFavoriteIcon() {
        if (btnFavorite != null)
            btnFavorite.setImageResource(isFavorite ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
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
        wic.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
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

        // Show the right input UI based on auth state
        boolean loggedIn = AuthManager.isLoggedIn(this);
        if (commentInputRow  != null) commentInputRow .setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        if (commentAuthPrompt != null) commentAuthPrompt.setVisibility(loggedIn ? View.GONE : View.VISIBLE);

        if (commentInput != null) {
            commentInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    submitComment(); return true;
                }
                return false;
            });
        }
        if (btnSendComment != null) btnSendComment.setOnClickListener(v -> submitComment());
    }

    private void loadComments() {
        ApiClient.get().getComments(videoGroup.getId()).enqueue(new Callback<List<Comment>>() {
            @Override
            public void onResponse(@NonNull Call<List<Comment>> c,
                                   @NonNull Response<List<Comment>> r) {
                // Always hide the loading indicator first
                if (commentsLoading != null) commentsLoading.setVisibility(View.GONE);

                if (r.isSuccessful() && r.body() != null) {
                    List<Comment> list = r.body();
                    if (list.isEmpty()) {
                        if (commentsEmpty   != null) commentsEmpty  .setVisibility(View.VISIBLE);
                        if (commentsRecycler != null) commentsRecycler.setVisibility(View.GONE);
                    } else {
                        if (commentsEmpty   != null) commentsEmpty  .setVisibility(View.GONE);
                        if (commentsRecycler != null) commentsRecycler.setVisibility(View.VISIBLE);
                        commentAdapter.setItems(list);
                    }
                    if (commentsHeader != null)
                        commentsHeader.setText("Комментарии (" + list.size() + ")");
                } else {
                    if (commentsHeader != null)
                        commentsHeader.setText("Комментарии (ошибка " + r.code() + ")");
                }
            }
            @Override public void onFailure(@NonNull Call<List<Comment>> c, @NonNull Throwable t) {
                if (commentsLoading != null) commentsLoading.setVisibility(View.GONE);
                if (commentsHeader  != null) commentsHeader .setText("Комментарии (нет соединения)");
            }
        });
    }

    private void submitComment() {
        String text = commentInput.getText().toString().trim();
        if (text.isEmpty()) return;
        String token = AuthManager.bearerToken(this);
        if (token.isEmpty()) {
            Toast.makeText(this, getString(R.string.auth_required), Toast.LENGTH_SHORT).show();
            return;
        }
        Map<String, String> body = new HashMap<>();
        body.put("text", text);
        commentInput.setText("");
        hideKeyboard();
        ApiClient.get().addComment(token, videoGroup.getId(), body).enqueue(new Callback<Comment>() {
            @Override
            public void onResponse(@NonNull Call<Comment> c, @NonNull Response<Comment> r) {
                if (r.isSuccessful() && r.body() != null) {
                    // Make sure the list is visible before adding the first item
                    if (commentsEmpty   != null) commentsEmpty  .setVisibility(View.GONE);
                    if (commentsRecycler != null) commentsRecycler.setVisibility(View.VISIBLE);
                    commentAdapter.addItem(r.body());
                    commentsRecycler.scrollToPosition(0);
                    if (commentsHeader != null)
                        commentsHeader.setText("Комментарии (" + commentAdapter.getItemCount() + ")");
                }
            }
            @Override
            public void onFailure(@NonNull Call<Comment> c, @NonNull Throwable t) {
                Toast.makeText(PlayerActivity.this, "Ошибка отправки", Toast.LENGTH_SHORT).show();
            }
        });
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

    @Override protected void onStop()    { super.onStop();    if (player != null) player.pause(); }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(progressRunnable);
        handler.removeCallbacks(hideControlsRunnable);
        if (player != null) { player.release(); player = null; }
    }
}
