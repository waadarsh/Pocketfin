package dev.waadarsh.pocketfin;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.FileObserver;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Tells the person why a video did not play when the FFmpeg launcher refused to convert it to save
 * memory, or because enough conversions were running. In the player it looks like any other playback error. The launcher writes the reason to a
 * file, which is watched here.
 */
final class ConversionRefusals {

    private static final String TAG = "ConversionRefusals";
    static final String FILE = "opt/jellyfin/refused";
    private static final String CHANNEL = "pocketfin_health";
    private static final int NOTIFICATION = 2021;

    private static FileObserver observer;

    private ConversionRefusals() {}

    /** Called as the server starts, when the folder is there to be watched. */
    static synchronized void watch(Context context) {
        Context app = context.getApplicationContext();
        File note = new File(AppPaths.PREFIX_DIR, FILE);
        File folder = note.getParentFile();
        if (folder == null || !folder.isDirectory()) return;
        if (observer != null) observer.stopWatching();
        take(note); // one from before is old news
        observer = new FileObserver(folder, FileObserver.CLOSE_WRITE) {
            @Override
            public void onEvent(int event, String path) {
                if (!note.getName().equals(path)) return;
                String reason = take(note);
                if (reason != null) tell(app, reason);
            }
        };
        observer.startWatching();
    }

    /** The reason in the file, which is removed; null when there is none. */
    static String take(File note) {
        if (!note.isFile()) return null;
        try {
            String reason = new String(Files.readAllBytes(note.toPath()), StandardCharsets.UTF_8).trim();
            Files.delete(note.toPath());
            return reason.isEmpty() ? null : reason;
        } catch (IOException e) {
            Log.w(TAG, "Could not read " + note + ": " + e.getMessage());
            return null;
        }
    }

    static String message(String reason) {
        if ("tonemap".equals(reason)) {
            return "Converting this HDR video on the processor needs more memory than this phone can "
                    + "spare. Play it in an app that needs no conversion, or turn off HDR tone mapping under "
                    + "Settings, Video chip and codecs.";
        }
        if ("full".equals(reason)) {
            return "Two videos are already being converted, which is all that can run at once. Stop one "
                    + "of them first. Direct play still works.";
        }
        return "This phone has little memory, so one video is converted at a time. Stop the other one "
                + "first. Direct play still works.";
    }

    private static void tell(Context context, String reason) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Server health", NotificationManager.IMPORTANCE_HIGH));
        String text = message(reason);
        Intent open = new Intent(context, PocketfinActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        manager.notify(NOTIFICATION, new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_pocketfin_logo)
                .setContentTitle("Video not converted")
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, 17, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build());
    }
}
