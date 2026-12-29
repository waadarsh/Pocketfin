package com.fishbowl.app;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.termux.R;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/**
 * Follows USB and SD drives while the server's service runs: stops the library scan when a drive a
 * library reads is taken out, scans again when it returns, and points out a new drive once.
 */
final class DriveWatcher extends BroadcastReceiver {

    private static final String PREFS = "drives";
    private static final String KEY_SEEN = "seen";
    private static final String CHANNEL = "drives";
    private static final int NOTIFICATION = 17;

    private final Context context;
    private final BooleanSupplier serverRunning;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    DriveWatcher(Context context, BooleanSupplier serverRunning) {
        this.context = context.getApplicationContext();
        this.serverRunning = serverRunning;
    }

    void start() {
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_MEDIA_MOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_EJECT);
        filter.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_REMOVED);
        filter.addDataScheme("file");
        ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_EXPORTED);
    }

    void stop() {
        context.unregisterReceiver(this);
        worker.shutdown();
    }

    @Override
    public void onReceive(Context received, Intent intent) {
        String drive = intent.getData() == null ? null : intent.getData().getPath();
        // Only a removable drive: /storage/XXXX-XXXX
        if (drive == null || !drive.startsWith("/storage/") || drive.startsWith("/storage/emulated")) return;
        boolean mounted = Intent.ACTION_MEDIA_MOUNTED.equals(intent.getAction());
        worker.execute(() -> handle(drive, mounted));
    }

    private void handle(String drive, boolean mounted) {
        boolean used = LibraryFolders.uses(LibraryFolders.ofThisPhone(), drive);
        if (used) {
            if (serverRunning.getAsBoolean()) new JellyfinTasks().setScan(context, mounted);
            return;
        }
        if (!mounted) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> seen = new HashSet<>(prefs.getStringSet(KEY_SEEN, new HashSet<>()));
        if (!seen.add(drive)) return;
        prefs.edit().putStringSet(KEY_SEEN, seen).apply();

        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Drives", NotificationManager.IMPORTANCE_DEFAULT));
        String text = "No library reads it yet. Tap to see its folders, then add them in Jellyfin.";
        Intent open = new Intent(context, JellyfinStorageActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        manager.notify(NOTIFICATION, new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_fishbowl_logo)
                .setContentTitle("New drive connected")
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(PendingIntent.getActivity(context, NOTIFICATION, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }
}
