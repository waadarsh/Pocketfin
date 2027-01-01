package dev.waadarsh.pocketfin;

import android.content.Context;

import java.util.Collections;
import java.util.List;

/**
 * Whether the server serves Jellyfin's web client. It does unless the owner turns it off, which
 * takes effect when the server next starts. Without it the server still answers its whole API, so
 * it is run from Pocketfin's own screens and played to by apps with their own interface; apps that
 * show the server's web pages cannot be used.
 */
public final class WebClient {

    private static final String PREFS = "pocketfin_web_client";
    private static final String OFF = "off";

    private WebClient() {}

    public static boolean isOn(Context context) {
        return context == null || !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(OFF, false);
    }

    static void setOn(Context context, boolean on) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(OFF, !on).apply();
    }

    /** What the server is started with, besides its folders. */
    static List<String> arguments(boolean on) {
        return on ? Collections.emptyList() : Collections.singletonList("--nowebclient");
    }
}
