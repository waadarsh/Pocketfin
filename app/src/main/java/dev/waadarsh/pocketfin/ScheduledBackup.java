package dev.waadarsh.pocketfin;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import dev.waadarsh.pocketfin.security.PocketfinKeystoreCrypto;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * A backup every day or week, made by Android's job scheduler, with or without the app open.
 *
 * <p>Only backups this install made this way are ever removed: after a reinstall the older ones,
 * which may be another library's, are left alone.
 */
public final class ScheduledBackup extends JobService {

    private static final String TAG = "ScheduledBackup";
    private static final int JOB = 4201;
    private static final int NOTIFICATION = 2022;
    private static final String CHANNEL = "pocketfin_health";
    private static final String PREFS = "pocketfin_backup_schedule";
    private static final String DAYS = "days";
    private static final String KEEP = "keep";
    private static final String ENCRYPT = "encrypt";
    private static final String PASSWORD = "password";
    private static final String MADE = "made";
    static final String PREFIX = "Pocketfin_Scheduled_";

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 0 when off. */
    static int days(Context context) {
        return prefs(context).getInt(DAYS, 0);
    }

    static int keep(Context context) {
        return prefs(context).getInt(KEEP, 7);
    }

    static boolean encrypted(Context context) {
        return prefs(context).getBoolean(ENCRYPT, false);
    }

    /** How the dialog's encryption switch starts: as saved, and on if nothing ever was. */
    static boolean offerEncryption(Context context) {
        return offerEncryption(prefs(context).getAll());
    }

    static boolean offerEncryption(Map<String, ?> saved) {
        return !Boolean.FALSE.equals(saved.get(ENCRYPT));
    }

    static String summary(int days, int keep, boolean encrypted) {
        if (days == 0) return "Off";
        return (days == 1 ? "Daily" : "Weekly") + ", keeps " + keep + (encrypted ? ", encrypted" : ", not encrypted");
    }

    static String summary(Context context) {
        return summary(days(context), keep(context), encrypted(context));
    }

    /** @param password null keeps the one already saved. False if it could not be stored. */
    static boolean set(Context context, int days, int keep, boolean encrypt, String password) {
        SharedPreferences.Editor edit = prefs(context).edit();
        if (encrypt && password != null) {
            String stored = PocketfinKeystoreCrypto.encrypt(context, password);
            if (stored == null) return false;
            edit.putString(PASSWORD, stored);
        }
        if (!encrypt) edit.remove(PASSWORD);
        edit.putInt(DAYS, days).putInt(KEEP, keep).putBoolean(ENCRYPT, encrypt).apply();
        schedule(context, days);
        return true;
    }

    static boolean hasPassword(Context context) {
        return prefs(context).getString(PASSWORD, null) != null;
    }

    private static void schedule(Context context, int days) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (days == 0) {
            scheduler.cancel(JOB);
            return;
        }
        scheduler.schedule(new JobInfo.Builder(JOB, new ComponentName(context, ScheduledBackup.class))
                .setPeriodic(TimeUnit.DAYS.toMillis(days))
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .build());
    }

    @Override
    public boolean onStartJob(JobParameters job) {
        String password = null;
        if (encrypted(this)) {
            String stored = prefs(this).getString(PASSWORD, null);
            password = stored == null ? null : PocketfinKeystoreCrypto.decrypt(this, stored);
            // Never a plain file where an encrypted one was asked for
            if (password == null) {
                failed("The backup password could not be read. Set up the scheduled backup again.");
                return false;
            }
        }
        String name = PREFIX + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".zip";
        BackupRestoreManager.exportBackup(this, name, password, new BackupRestoreManager.BackupCallback() {
            @Override
            public void onProgress(String message) {}

            @Override
            public void onSuccess(File file, long bytes, int items) {
                prune(file);
                jobFinished(job, false);
            }

            @Override
            public void onError(String error) {
                failed(error);
                jobFinished(job, false);
            }
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters job) {
        return false; // the next one is not far off
    }

    private void prune(File newest) {
        List<String> made = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs(this).getString(MADE, "[]"));
            for (int i = 0; i < saved.length(); i++) made.add(saved.getString(i));
        } catch (JSONException e) {
            Log.w(TAG, "Lost the list of backups made: " + e.getMessage());
        }
        made.add(newest.getName());
        for (String name : expired(made, keep(this))) {
            File old = new File(newest.getParentFile(), name);
            if (old.exists() && !old.delete()) Log.w(TAG, "Could not remove " + old);
            else made.remove(name);
        }
        prefs(this).edit().putString(MADE, new JSONArray(made).toString()).apply();
    }

    /** The oldest of {@code made}, listed oldest first, beyond the {@code keep} newest. */
    static List<String> expired(List<String> made, int keep) {
        List<String> old = new ArrayList<>();
        for (int i = 0; i < made.size() - Math.max(1, keep); i++) {
            if (made.get(i).startsWith(PREFIX)) old.add(made.get(i));
        }
        return old;
    }

    private void failed(String why) {
        Log.w(TAG, why);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Server health", NotificationManager.IMPORTANCE_HIGH));
        Intent open = new Intent(this, PocketfinActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        manager.notify(NOTIFICATION, new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_pocketfin_logo)
                .setContentTitle("Scheduled backup failed")
                .setContentText(why)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(why))
                .setContentIntent(PendingIntent.getActivity(this, 0, open,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build());
    }
}
