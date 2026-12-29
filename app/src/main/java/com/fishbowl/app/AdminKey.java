package com.fishbowl.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.fishbowl.app.security.FishbowlKeystoreCrypto;

/** The server's API key for Pocketfin, kept encrypted with a key that never leaves this phone. */
final class AdminKey {

    private static final String PREFS = "pocketfin_admin";
    private static final String KEY = "api_key";

    private AdminKey() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Null if there is none, or it was encrypted on another phone. */
    static String load(Context context) {
        String stored = prefs(context).getString(KEY, null);
        return stored == null ? null : FishbowlKeystoreCrypto.decrypt(context, stored);
    }

    static boolean save(Context context, String key) {
        String encrypted = FishbowlKeystoreCrypto.encrypt(context, key);
        if (encrypted == null) return false;
        prefs(context).edit().putString(KEY, encrypted).apply();
        return true;
    }

    static void clear(Context context) {
        prefs(context).edit().remove(KEY).apply();
    }
}
