package dev.waadarsh.pocketfin.repair;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import dev.waadarsh.pocketfin.R;

/** Keeps the app working while a repair runs and shows it in a notification. Main thread only. */
public final class MkvRepairService extends Service {

    private static final String TAG = "MkvRepairService";
    private static final String CHANNEL = "pocketfin_repair";
    private static final int PROGRESS_ID = 2011;
    private static final int RESULT_ID = 2012;
    private static final String ACTION_CANCEL = "dev.waadarsh.pocketfin.REPAIR_CANCEL";
    private static final long WAKE_LIMIT_MS = 6L * 60 * 60 * 1000;

    /** Kept until its result has been seen, so that it outlives the screen. */
    private static RepairJob job;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private final Runnable tick = this::tick;

    static RepairJob job() {
        return job;
    }

    static void clear(Context context) {
        if (job != null && job.finished()) job = null;
        notifications(context).cancel(RESULT_ID);
    }

    /** Call while the app is on screen. */
    static void start(Context context, RepairJob next) {
        if (job != null && !job.finished()) return;
        job = next;
        next.start();
        try {
            ContextCompat.startForegroundService(context, new Intent(context, MkvRepairService.class));
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start the repair notification: " + e.getMessage());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_CANCEL.equals(intent.getAction())) {
            if (job != null) job.cancel();
            if (wakeLock == null) stopSelf();
            return START_NOT_STICKY;
        }
        notifications(this).createNotificationChannel(new NotificationChannel(
                CHANNEL, "MKV repair", NotificationManager.IMPORTANCE_LOW));
        try {
            startForeground(PROGRESS_ID, progress(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not show the repair notification: " + e.getMessage());
            stopSelf();
            return START_NOT_STICKY;
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager.class)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pocketfin:repair");
            wakeLock.acquire(WAKE_LIMIT_MS);
        }
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_NOT_STICKY;
    }

    private void tick() {
        if (job != null && !job.finished()) {
            notifications(this).notify(PROGRESS_ID, progress());
            handler.postDelayed(tick, 1000);
            return;
        }
        if (job != null) {
            notifications(this).notify(RESULT_ID, base()
                    .setContentTitle(job.failed() > 0 ? "Repair finished with problems" : "Repair finished")
                    .setContentText(job.summary())
                    .setAutoCancel(true)
                    .build());
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    /** Android limits how long this kind of service may run. The repair carries on without it. */
    @Override
    public void onTimeout(int startId, int fgsType) {
        handler.removeCallbacks(tick);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification progress() {
        NotificationCompat.Builder builder = base()
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);
        if (job == null || job.finished()) return builder.setContentTitle("MKV repair").build();
        builder.setContentTitle(job.cancelled() ? "Cancelling" : "Repairing " + job.title().toLowerCase(java.util.Locale.ROOT))
                .setContentText(job.detail())
                .setProgress(100, job.percent(), false);
        if (!job.cancelled()) {
            builder.addAction(R.drawable.ic_stop, "Cancel", PendingIntent.getService(this, 20,
                    new Intent(this, MkvRepairService.class).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        return builder.build();
    }

    private NotificationCompat.Builder base() {
        Intent open = new Intent(this, MkvRepairActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_pocketfin_logo)
                .setContentIntent(PendingIntent.getActivity(this, 21, open,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }

    private static NotificationManager notifications(Context context) {
        return (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }
}
