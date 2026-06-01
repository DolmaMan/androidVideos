package com.example.androidvideosclient;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidvideosclient.adapter.VideoAdapter;
import com.example.androidvideosclient.auth.AuthManager;
import com.example.androidvideosclient.model.UserProfile;
import com.example.androidvideosclient.model.VideoGroup;
import com.example.androidvideosclient.network.ApiClient;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.gson.Gson;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProfileFragment extends Fragment {

    // ── Views ─────────────────────────────────────────────────────────────
    private View         viewNotLoggedIn;
    private View         viewLoggedIn;
    private View         btnSignIn;
    private ProgressBar  signInProgress;
    private TextView     userAvatar, userName, userAuthDate, btnSignOut;
    private ProgressBar  favProgress;
    private TextView     favEmpty;
    private RecyclerView favRecycler;

    // ── State ─────────────────────────────────────────────────────────────
    private GoogleSignInClient googleSignInClient;
    private VideoAdapter       favAdapter;
    private ActivityResultLauncher<Intent> signInLauncher;

    // ── Fragment lifecycle ────────────────────────────────────────────────

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        signInLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        try {
                            GoogleSignInAccount account = GoogleSignIn
                                    .getSignedInAccountFromIntent(result.getData())
                                    .getResult(ApiException.class);
                            firebaseAuthWithGoogle(account);
                        } catch (ApiException e) {
                            showSignInError("Google Sign-In error: " + e.getStatusCode());
                        }
                    } else {
                        showSignInError(null);
                    }
                });

        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id))
                .requestEmail()
                .requestProfile()
                .build();
        googleSignInClient = GoogleSignIn.getClient(requireContext(), gso);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View root, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(root, savedInstanceState);
        bindViews(root);
        setupFavRecycler();
        setupClickListeners();
        refreshUI();
    }

    @Override
    public void onResume() {
        super.onResume();
        // Reload favorites every time the tab is shown so newly-favorited
        // videos appear without requiring a full sign-out/sign-in cycle.
        if (AuthManager.isLoggedIn(requireContext())) loadProfile();
    }

    // ── UI setup ──────────────────────────────────────────────────────────

    private void bindViews(View root) {
        viewNotLoggedIn = root.findViewById(R.id.view_not_logged_in);
        viewLoggedIn    = root.findViewById(R.id.view_logged_in);
        btnSignIn       = root.findViewById(R.id.btn_sign_in);
        signInProgress  = root.findViewById(R.id.sign_in_progress);
        userAvatar      = root.findViewById(R.id.user_avatar);
        userName        = root.findViewById(R.id.user_name);
        userAuthDate    = root.findViewById(R.id.user_auth_date);
        btnSignOut      = root.findViewById(R.id.btn_sign_out);
        favProgress     = root.findViewById(R.id.fav_progress);
        favEmpty        = root.findViewById(R.id.fav_empty);
        favRecycler     = root.findViewById(R.id.fav_recycler);
    }

    private void setupFavRecycler() {
        favAdapter = new VideoAdapter(group -> {
            Intent intent = new Intent(requireContext(), PlayerActivity.class);
            intent.putExtra(PlayerActivity.EXTRA_VIDEO_JSON, new Gson().toJson(group));
            startActivity(intent);
        });
        favRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        favRecycler.setAdapter(favAdapter);
        favRecycler.setNestedScrollingEnabled(false);
    }

    private void setupClickListeners() {
        btnSignIn.setOnClickListener(v -> startGoogleSignIn());
        btnSignOut.setOnClickListener(v -> signOut());
    }

    // ── Auth state display ────────────────────────────────────────────────

    private void refreshUI() {
        boolean loggedIn = AuthManager.isLoggedIn(requireContext());
        viewNotLoggedIn.setVisibility(loggedIn ? View.GONE : View.VISIBLE);
        viewLoggedIn.setVisibility(loggedIn ? View.VISIBLE : View.GONE);

        if (loggedIn) {
            String name = AuthManager.getName(requireContext());
            userName.setText(name);
            userAvatar.setText(name.isEmpty() ? "?" : String.valueOf(name.charAt(0)).toUpperCase());
            userAvatar.setBackgroundTintList(ColorStateList.valueOf(avatarColor(name)));
            userAuthDate.setText(getString(R.string.first_login,
                    formatDate(AuthManager.getAuthDate(requireContext()))));
        }
    }

    // ── Google Sign-In flow ───────────────────────────────────────────────

    private void startGoogleSignIn() {
        btnSignIn.setVisibility(View.INVISIBLE);
        signInProgress.setVisibility(View.VISIBLE);
        signInLauncher.launch(googleSignInClient.getSignInIntent());
    }

    private void firebaseAuthWithGoogle(GoogleSignInAccount account) {
        AuthCredential credential = GoogleAuthProvider.getCredential(account.getIdToken(), null);
        FirebaseAuth.getInstance().signInWithCredential(credential)
                .addOnSuccessListener(authResult -> {
                    if (authResult.getUser() == null) {
                        showSignInError("Firebase user is null");
                        return;
                    }
                    authResult.getUser().getIdToken(false)
                            .addOnSuccessListener(tokenResult ->
                                    sendTokenToServer(tokenResult.getToken()))
                            .addOnFailureListener(e -> showSignInError(e.getMessage()));
                })
                .addOnFailureListener(e -> showSignInError(e.getMessage()));
    }

    private void sendTokenToServer(String firebaseIdToken) {
        Map<String, String> body = new HashMap<>();
        body.put("idToken", firebaseIdToken);

        ApiClient.get().firebaseSignIn(body).enqueue(new Callback<Map<String, Object>>() {
            @Override
            public void onResponse(@NonNull Call<Map<String, Object>> call,
                                   @NonNull Response<Map<String, Object>> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    showSignInError("Server error " + response.code());
                    return;
                }
                Map<String, Object> body = response.body();
                String jwt      = (String) body.get("token");
                Map<?, ?> user  = (Map<?, ?>) body.get("user");
                String name     = user != null ? (String) user.get("name")     : "";
                String email    = user != null ? (String) user.get("email")    : "";
                String authDate = user != null ? (String) user.get("authDate") : "";

                AuthManager.save(requireContext(), jwt, name, email, authDate);
                resetSignInButton();
                refreshUI();
                loadProfile();
            }

            @Override
            public void onFailure(@NonNull Call<Map<String, Object>> call, @NonNull Throwable t) {
                showSignInError("Network error: " + t.getMessage());
            }
        });
    }

    private void signOut() {
        AuthManager.clear(requireContext());
        googleSignInClient.signOut();
        FirebaseAuth.getInstance().signOut();
        favAdapter.setData(Collections.emptyList());
        refreshUI();
    }

    private void showSignInError(@Nullable String msg) {
        resetSignInButton();
        if (msg != null)
            Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
    }

    private void resetSignInButton() {
        if (btnSignIn   != null) btnSignIn.setVisibility(View.VISIBLE);
        if (signInProgress != null) signInProgress.setVisibility(View.GONE);
    }

    // ── Load profile / favorites ──────────────────────────────────────────

    private void loadProfile() {
        favProgress.setVisibility(View.VISIBLE);
        favEmpty.setVisibility(View.GONE);

        String token = AuthManager.bearerToken(requireContext());
        ApiClient.get().getProfile(token).enqueue(new Callback<UserProfile>() {
            @Override
            public void onResponse(@NonNull Call<UserProfile> c,
                                   @NonNull Response<UserProfile> r) {
                favProgress.setVisibility(View.GONE);
                if (!r.isSuccessful() || r.body() == null) {
                    if (r.code() == 401) {
                        // Token expired — sign out
                        signOut();
                    }
                    return;
                }
                List<VideoGroup> favs = r.body().getFavorites();
                if (favs == null || favs.isEmpty()) {
                    favEmpty.setVisibility(View.VISIBLE);
                } else {
                    favAdapter.setData(favs);
                }
            }

            @Override
            public void onFailure(@NonNull Call<UserProfile> c, @NonNull Throwable t) {
                favProgress.setVisibility(View.GONE);
            }
        });
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private static String formatDate(String iso) {
        if (iso == null || iso.isEmpty()) return "—";
        try {
            OffsetDateTime dt = OffsetDateTime.parse(iso, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            return DateUtils.formatDateTime(null,
                    dt.toInstant().toEpochMilli(),
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR);
        } catch (DateTimeParseException e) {
            return iso.length() > 10 ? iso.substring(0, 10) : iso;
        }
    }

    private static final int[] AVATAR_COLORS = {
            0xFF1565C0, 0xFF00897B, 0xFF558B2F, 0xFFD84315,
            0xFF6A1B9A, 0xFF283593, 0xFF00695C, 0xFF37474F
    };

    private static int avatarColor(String name) {
        return AVATAR_COLORS[Math.abs(name.hashCode()) % AVATAR_COLORS.length];
    }
}
