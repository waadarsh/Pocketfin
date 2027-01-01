package dev.waadarsh.pocketfin.repair;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Repairs files one after another on its own thread. The screen and notification poll it. */
final class RepairJob {

    private final List<File> files;
    private final MkvRepairer repairer;
    private final MkvRepairer.Runner runner;
    private final Runnable afterRepairs;

    private volatile int position;
    private volatile MkvRepairer.Stage stage = MkvRepairer.Stage.READING;
    private volatile File written;
    private volatile long size;
    private volatile boolean finished;
    /** Read these only once {@link #finished()} is true. */
    private final List<String> problems = new ArrayList<>();
    private int repaired;

    RepairJob(List<File> files, MkvRepairer repairer, MkvRepairer.Runner runner, Runnable afterRepairs) {
        this.files = files;
        this.repairer = repairer;
        this.runner = runner;
        this.afterRepairs = afterRepairs;
    }

    void start() {
        new Thread(this::run, "mkv-repair").start();
    }

    void run() {
        try {
            for (int i = 0; i < files.size() && !runner.cancelled(); i++) {
                File file = files.get(i);
                written = null;
                size = file.length();
                stage = MkvRepairer.Stage.READING;
                position = i;
                try {
                    repairer.repair(file, (next, target) -> {
                        written = target;
                        stage = next;
                    });
                    repaired++;
                } catch (MkvRepairer.Cancelled e) {
                    break;
                } catch (MkvRepairer.Failed e) {
                    problems.add(file.getName() + ": " + e.getMessage());
                } catch (RuntimeException e) {
                    problems.add(file.getName() + ": " + e);
                }
            }
            if (repaired > 0 && afterRepairs != null) afterRepairs.run();
        } finally {
            finished = true;
        }
    }

    void cancel() {
        runner.cancel();
    }

    boolean cancelled() {
        return runner.cancelled();
    }

    boolean finished() {
        return finished;
    }

    /** 0 to 100 over all files; reading and checking are a fixed share of each. */
    int percent() {
        double part = 0;
        if (stage == MkvRepairer.Stage.REWRITING) {
            File target = written;
            long length = size;
            double done = target == null || length <= 0 ? 0 : Math.min(1, target.length() / (double) length);
            part = 0.3 + 0.4 * done;
        } else if (stage == MkvRepairer.Stage.CHECKING) {
            part = 0.7;
        }
        return (int) (100 * (position + part) / Math.max(1, files.size()));
    }

    String title() {
        return "File " + (position + 1) + " of " + files.size();
    }

    String detail() {
        String doing = stage == MkvRepairer.Stage.READING ? "Reading"
                : stage == MkvRepairer.Stage.REWRITING ? "Rewriting" : "Checking";
        return doing + " " + files.get(position).getName();
    }

    String summary() {
        String text = repaired + " of " + files.size() + (files.size() == 1 ? " file" : " files") + " repaired";
        return runner.cancelled() ? "Cancelled. " + text : text;
    }

    int failed() {
        return problems.size();
    }

    List<String> problems() {
        return problems;
    }
}
