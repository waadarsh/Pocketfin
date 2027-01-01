package dev.waadarsh.pocketfin.repair;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Window;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import dev.waadarsh.pocketfin.AppPaths;
import dev.waadarsh.pocketfin.JellyfinTasks;
import dev.waadarsh.pocketfin.LibraryFolders;
import dev.waadarsh.pocketfin.MediaStorageManager;
import dev.waadarsh.pocketfin.ServerPrograms;
import dev.waadarsh.pocketfin.importer.MovieImportManager;
import dev.waadarsh.pocketfin.ui.PocketfinDialogKt;
import dev.waadarsh.pocketfin.ui.RepairActions;
import dev.waadarsh.pocketfin.ui.RepairPage;
import dev.waadarsh.pocketfin.ui.RepairRow;
import dev.waadarsh.pocketfin.ui.RepairUi;
import dev.waadarsh.pocketfin.ui.RepairViews;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Finds MKV files in the media folders that will not seek properly, and repairs the chosen ones. */
public final class MkvRepairActivity extends AppCompatActivity implements RepairActions {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private final RepairUi ui = new RepairUi();
    private final List<File> broken = new ArrayList<>();
    private final Map<File, String> reasons = new HashMap<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private final Runnable watch = this::watch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, window.getDecorView());
        boolean light = !PocketfinDialogKt.systemIsDark();
        controller.setAppearanceLightStatusBars(light);
        controller.setAppearanceLightNavigationBars(light);
        setContentView(RepairViews.repair(this, ui, this));
        if (MkvRepairService.job() == null) scan();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (MkvRepairService.job() != null) watch();
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(watch);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        background.shutdownNow();
    }

    @Override
    public void close() {
        finish();
    }

    @Override
    public void scan() {
        ui.setPage(RepairPage.SCANNING);
        ui.setMessage("");
        MediaStorageManager storage = MediaStorageManager.getInstance(this);
        if (!storage.hasStoragePermission()) {
            ui.setMessage("Allow access to all files in Media storage, then try again.");
            ui.setPage(RepairPage.LIST);
            return;
        }
        List<File> roots = new ArrayList<>();
        roots.add(storage.getMoviesDir());
        roots.add(storage.getTvDir());
        File downloads = storage.getDownloadsDir();
        background.execute(() -> {
            roots.addAll(LibraryFolders.paths());
            Map<File, MkvInspector.Report> reports = new java.util.LinkedHashMap<>();
            // Leftover copies are only swept when no repair could be writing one
            for (File file : MkvRepairer.find(roots, downloads, MkvRepairService.job() == null)) {
                if (Thread.currentThread().isInterrupted()) return;
                reports.put(file, MkvInspector.inspect(file));
            }
            handler.post(() -> show(reports));
        });
    }

    private void show(Map<File, MkvInspector.Report> reports) {
        if (isDestroyed() || MkvRepairService.job() != null) return;
        broken.clear();
        reasons.clear();
        selected.clear();
        List<String> left = new ArrayList<>();
        for (Map.Entry<File, MkvInspector.Report> entry : reports.entrySet()) {
            MkvInspector.Report report = entry.getValue();
            File file = entry.getKey();
            if (report.status == MkvInspector.Status.NEEDS_REPAIR) {
                broken.add(file);
                reasons.put(file, report.reason);
                selected.add(file.getAbsolutePath());
            } else if (report.status != MkvInspector.Status.HEALTHY) {
                left.add(file.getName() + ": " + report.reason);
            }
        }
        int checked = reports.size();
        ui.setSummary(checked == 0 ? "No MKV files found in your media folders."
                : checked + (checked == 1 ? " MKV file" : " MKV files") + " checked, "
                + (broken.isEmpty() ? "none need repair." : broken.size() + " will not seek properly."));
        ui.setLines(left);
        showRows();
        ui.setPage(RepairPage.LIST);
    }

    private void showRows() {
        List<RepairRow> rows = new ArrayList<>();
        for (File file : broken) {
            String path = file.getAbsolutePath();
            rows.add(new RepairRow(path, file.getName(),
                    MediaStorageManager.formatBytes(file.length()) + " · " + reasons.get(file),
                    selected.contains(path)));
        }
        ui.setRows(rows);
        ui.setSelectedCount(selected.size());
    }

    @Override
    public void setChecked(String path, boolean on) {
        if (on) selected.add(path); else selected.remove(path);
        showRows();
    }

    @Override
    public void repair() {
        if (selected.isEmpty()) return;
        if (MovieImportManager.getInstance(this).isBusy()) {
            ui.setMessage("An import is running. Try again when it has finished.");
            return;
        }
        File ffmpeg = program("ffmpeg");
        File ffprobe = program("ffprobe");
        if (ffmpeg == null || ffprobe == null) {
            ui.setMessage("FFmpeg is not set up yet. Start the server once, then try again.");
            return;
        }
        ui.setMessage("");
        ProcessRunner runner = new ProcessRunner(environment());
        List<File> files = new ArrayList<>();
        for (File file : broken) {
            if (selected.contains(file.getAbsolutePath())) files.add(file);
        }
        Context app = getApplicationContext();
        MkvRepairService.start(app, new RepairJob(files,
                new MkvRepairer(ffmpeg.getAbsolutePath(), ffprobe.getAbsolutePath(), runner), runner,
                () -> JellyfinTasks.refreshLibraries(app)));
        watch();
    }

    /** The program itself, not the launcher script in front of it, linking it first if need be. */
    private File program(String name) {
        File bin = new File(AppPaths.PREFIX_DIR, "opt/jellyfin/bin");
        for (int attempt = 0; attempt < 2; attempt++) {
            for (String candidate : new String[]{name + ".bin", name}) {
                File program = new File(bin, candidate);
                if (program.canExecute()) return program;
            }
            ServerPrograms.link(this);
        }
        return null;
    }

    private static Map<String, String> environment() {
        File root = new File(AppPaths.PREFIX_DIR, "opt/jellyfin");
        Map<String, String> environment = new HashMap<>();
        String path = new File(root, "lib").getAbsolutePath() + ":" + new File(AppPaths.PREFIX_DIR, "lib").getAbsolutePath();
        File syslib = new File(root, "syslib");
        if (syslib.isDirectory()) path = syslib.getAbsolutePath() + ":" + path;
        environment.put("LD_LIBRARY_PATH", path);
        return environment;
    }

    private void watch() {
        handler.removeCallbacks(watch);
        RepairJob job = MkvRepairService.job();
        if (job == null) return;
        if (job.finished()) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            ui.setSummary(job.summary());
            ui.setLines(new ArrayList<>(job.problems()));
            ui.setPage(RepairPage.DONE);
            return;
        }
        ui.setPercent(job.percent());
        ui.setProgressTitle(job.title());
        ui.setProgressDetail(job.detail());
        ui.setCancelling(job.cancelled());
        ui.setPage(RepairPage.RUNNING);
        handler.postDelayed(watch, 500);
    }

    @Override
    public void cancel() {
        RepairJob job = MkvRepairService.job();
        if (job != null) job.cancel();
        watch();
    }

    @Override
    public void done() {
        MkvRepairService.clear(this);
        scan();
    }
}
