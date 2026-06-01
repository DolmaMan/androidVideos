package com.example.androidvideosclient;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidvideosclient.adapter.RecentSearchAdapter;
import com.example.androidvideosclient.adapter.VideoAdapter;
import com.example.androidvideosclient.auth.AuthManager;
import com.example.androidvideosclient.model.VideoFile;
import com.example.androidvideosclient.model.VideoGroup;
import com.example.androidvideosclient.network.ApiClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class HomeFragment extends Fragment {

    private static final String PREFS = "recent_searches";
    private static final String KEY   = "queries";
    private static final int MAX_RECENT = 10;

    private EditText searchEdit;
    private ImageView searchClear;
    private RecyclerView videoRecycler;
    private RecyclerView recentRecycler;
    private ProgressBar progressBar;
    private LinearLayout emptyState;
    private TextView emptyText;
    private Button retryButton;
    private View searchOverlay;
    private View recentPanel;
    private TextView clearRecent;

    private VideoAdapter videoAdapter;
    private RecentSearchAdapter recentAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    /** True after the first successful view creation — used to gate onResume reloads. */
    private boolean viewCreated = false;

    @Override
    public void onViewCreated(@NonNull View root, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(root, savedInstanceState);

        searchEdit     = root.findViewById(R.id.search_edit);
        searchClear    = root.findViewById(R.id.search_clear);
        videoRecycler  = root.findViewById(R.id.video_recycler);
        recentRecycler = root.findViewById(R.id.recent_recycler);
        progressBar    = root.findViewById(R.id.progress_bar);
        emptyState     = root.findViewById(R.id.empty_state);
        emptyText      = root.findViewById(R.id.empty_text);
        retryButton    = root.findViewById(R.id.retry_button);
        searchOverlay  = root.findViewById(R.id.search_overlay);
        recentPanel    = root.findViewById(R.id.recent_panel);
        clearRecent    = root.findViewById(R.id.clear_recent);

        setupVideoList();
        setupRecentSearches();
        setupSearchBar();

        loadVideos();
        viewCreated = true;
    }

    /**
     * Reload the video list every time the user returns to this fragment
     * (e.g. after watching a video and adding a comment) so that the
     * comment counts and favourite flags shown in the list are up-to-date.
     * Skip the very first resume because onViewCreated already calls loadVideos().
     */
    @Override
    public void onResume() {
        super.onResume();
        if (viewCreated) loadVideos();
    }

    // ── Video list ────────────────────────────────────────────────────────────

    private void setupVideoList() {
        videoAdapter = new VideoAdapter(group -> {
            android.content.Intent intent = new android.content.Intent(
                    requireContext(), PlayerActivity.class);
            intent.putExtra(PlayerActivity.EXTRA_VIDEO_JSON,
                    new com.google.gson.Gson().toJson(group));
            startActivity(intent);
        });
        videoRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        videoRecycler.setAdapter(videoAdapter);
        videoRecycler.setItemAnimator(null);
    }

    private void loadVideos() {
        showLoading(true);
        // Pass JWT so the server can set isFavorite correctly for the logged-in user.
        // Retrofit silently omits null @Header values (anonymous request).
        String auth = AuthManager.isLoggedIn(requireContext())
                ? AuthManager.bearerToken(requireContext()) : null;
        ApiClient.get().getVideos(auth, null).enqueue(new Callback<List<VideoGroup>>() {
            @Override
            public void onResponse(@NonNull Call<List<VideoGroup>> call,
                                   @NonNull Response<List<VideoGroup>> response) {
                showLoading(false);
                if (response.isSuccessful() && response.body() != null) {
                    List<VideoGroup> data = response.body();
                    videoAdapter.setData(data);
                    showEmptyState(data.isEmpty(), false);
                } else {
                    onFailure(call, new RuntimeException("HTTP " + response.code()));
                }
            }

            @Override
            public void onFailure(@NonNull Call<List<VideoGroup>> call, @NonNull Throwable t) {
                showLoading(false);
                // Show mock data so the UI is demonstrable without a running server
                List<VideoGroup> mock = buildMockData();
                videoAdapter.setData(mock);
                showEmptyState(false, false);
            }
        });

        retryButton.setOnClickListener(v -> loadVideos());
    }

    private void showLoading(boolean loading) {
        progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) {
            videoRecycler.setVisibility(View.GONE);
            emptyState.setVisibility(View.GONE);
        } else {
            videoRecycler.setVisibility(View.VISIBLE);
        }
    }

    private void showEmptyState(boolean empty, boolean error) {
        emptyState.setVisibility(empty || error ? View.VISIBLE : View.GONE);
        videoRecycler.setVisibility(empty || error ? View.GONE : View.VISIBLE);
        if (error) {
            emptyText.setText(R.string.error_loading);
            retryButton.setVisibility(View.VISIBLE);
        } else {
            emptyText.setText(R.string.no_videos);
            retryButton.setVisibility(View.GONE);
        }
    }

    // ── Search bar ────────────────────────────────────────────────────────────

    private void setupSearchBar() {
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s.toString().trim();
                searchClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);

                if (q.isEmpty()) {
                    // show recent searches overlay
                    showRecentPanel(true);
                    videoAdapter.filter("");
                } else {
                    // hide overlay, filter list
                    showRecentPanel(false);
                    videoAdapter.filter(q);
                }
            }
        });

        searchEdit.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && searchEdit.getText().toString().isEmpty()) {
                showRecentPanel(true);
            } else if (!hasFocus) {
                showRecentPanel(false);
            }
        });

        searchEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                    (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                String q = searchEdit.getText().toString().trim();
                if (!q.isEmpty()) saveRecentSearch(q);
                hideKeyboard();
                searchEdit.clearFocus();
                showRecentPanel(false);
                return true;
            }
            return false;
        });

        searchClear.setOnClickListener(v -> {
            searchEdit.setText("");
            searchEdit.requestFocus();
        });
    }

    private void showRecentPanel(boolean show) {
        searchOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        recentPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) refreshRecentList();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager)
                requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        View focused = requireActivity().getCurrentFocus();
        if (focused != null) imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }

    // ── Recent searches ───────────────────────────────────────────────────────

    private void setupRecentSearches() {
        recentAdapter = new RecentSearchAdapter(new RecentSearchAdapter.Listener() {
            @Override
            public void onQuerySelected(String query) {
                searchEdit.setText(query);
                searchEdit.setSelection(query.length());
                videoAdapter.filter(query);
                showRecentPanel(false);
                hideKeyboard();
                searchEdit.clearFocus();
            }

            @Override
            public void onQueryRemoved(String query) {
                removeRecentSearch(query);
                refreshRecentList();
            }
        });
        recentRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recentRecycler.setAdapter(recentAdapter);
        recentRecycler.setNestedScrollingEnabled(false);

        clearRecent.setOnClickListener(v -> {
            getPrefs().edit().remove(KEY).apply();
            refreshRecentList();
        });
    }

    private void refreshRecentList() {
        List<String> list = loadRecentSearches();
        recentAdapter.setItems(list);
        recentPanel.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
        if (list.isEmpty()) searchOverlay.setVisibility(View.GONE);
    }

    private List<String> loadRecentSearches() {
        String raw = getPrefs().getString(KEY, "");
        if (raw.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(raw.split("\n")));
    }

    private void saveRecentSearch(String query) {
        List<String> existing = loadRecentSearches();
        // Remove duplicate, put at front
        existing.remove(query);
        existing.add(0, query);
        if (existing.size() > MAX_RECENT) existing = existing.subList(0, MAX_RECENT);
        getPrefs().edit().putString(KEY, String.join("\n", existing)).apply();
    }

    private void removeRecentSearch(String query) {
        List<String> existing = loadRecentSearches();
        existing.remove(query);
        getPrefs().edit().putString(KEY, String.join("\n", existing)).apply();
    }

    private SharedPreferences getPrefs() {
        return requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ── Mock data ─────────────────────────────────────────────────────────────

    private List<VideoGroup> buildMockData() {
        List<VideoGroup> list = new ArrayList<>();
        list.add(new VideoGroup(1,
                "Как пройти Divinity Original Sin 2 за 7 минут — Разбор спидрана",
                System.currentTimeMillis() - 86400_000L * 3,
                Arrays.asList(
                        new VideoFile(1, 1, "1080p", 1_200_000_000L),
                        new VideoFile(2, 1, "144p",    50_000_000L)
                ), false, 0));
        list.add(new VideoGroup(2,
                "Dark Souls 3 — All Bosses Speedrun No Hit",
                System.currentTimeMillis() - 86400_000L * 10,
                Arrays.asList(new VideoFile(3, 2, "720p", 800_000_000L)),
                false, 12));
        list.add(new VideoGroup(3,
                "Elden Ring — Полное прохождение на 100%",
                System.currentTimeMillis() - 86400_000L * 30,
                Arrays.asList(
                        new VideoFile(4, 3, "1080p", 4_000_000_000L),
                        new VideoFile(5, 3, "480p",    900_000_000L)
                ), true, 34));
        return list;
    }
}
