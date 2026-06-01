package com.example.androidvideosclient.auth;

import android.content.Context;
import android.content.SharedPreferences;

/** Stores the server-issued JWT and basic user info in SharedPreferences. */
public class AuthManager {

    private static final String PREFS     = "auth";
    private static final String KEY_TOKEN = "jwt";
    private static final String KEY_NAME  = "name";
    private static final String KEY_EMAIL = "email";
    private static final String KEY_DATE  = "auth_date";

    public static void save(Context ctx, String token, String name,
                            String email, String authDate) {
        prefs(ctx).edit()
                .putString(KEY_TOKEN, token)
                .putString(KEY_NAME, name)
                .putString(KEY_EMAIL, email)
                .putString(KEY_DATE, authDate)
                .apply();
    }

    public static void clear(Context ctx) {
        prefs(ctx).edit().clear().apply();
    }

    public static boolean isLoggedIn(Context ctx) {
        return !getToken(ctx).isEmpty();
    }

    public static String getToken(Context ctx)    { return prefs(ctx).getString(KEY_TOKEN, ""); }
    public static String getName(Context ctx)     { return prefs(ctx).getString(KEY_NAME, ""); }
    public static String getEmail(Context ctx)    { return prefs(ctx).getString(KEY_EMAIL, ""); }
    public static String getAuthDate(Context ctx) { return prefs(ctx).getString(KEY_DATE, ""); }

    /** Convenience: "Bearer <token>" header value, or empty string if not logged in. */
    public static String bearerToken(Context ctx) {
        String t = getToken(ctx);
        return t.isEmpty() ? "" : "Bearer " + t;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
