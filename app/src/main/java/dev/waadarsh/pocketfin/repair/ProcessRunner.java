package dev.waadarsh.pocketfin.repair;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Runs the server's FFmpeg and ffprobe. One run at a time. */
final class ProcessRunner implements MkvRepairer.Runner {

    /** Far more than ffprobe's report on one file; past it the report is cut and will not parse. */
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;

    private final Map<String, String> environment;
    private Process process;
    private volatile boolean cancelled;

    ProcessRunner(Map<String, String> environment) {
        this.environment = environment;
    }

    @Override
    public MkvRepairer.Output run(List<String> command) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().putAll(environment);
        Process started;
        synchronized (this) {
            if (cancelled) throw new InterruptedException();
            started = process = builder.start();
        }
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread errors = new Thread(() -> drain(started.getErrorStream(), err), "repair-errors");
        errors.start();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            drain(started.getInputStream(), out);
            int exit = started.waitFor();
            errors.join();
            return new MkvRepairer.Output(exit, text(out), text(err));
        } finally {
            started.destroyForcibly();
            synchronized (this) {
                process = null;
            }
        }
    }

    private static String text(ByteArrayOutputStream bytes) {
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    /** Reads to the end, so the program never waits on a full pipe; keeps only the first part. */
    private static void drain(InputStream in, ByteArrayOutputStream into) {
        byte[] buffer = new byte[8192];
        try (InputStream stream = in) {
            int n;
            while ((n = stream.read(buffer)) != -1) {
                if (into.size() < MAX_OUTPUT_BYTES) into.write(buffer, 0, n);
            }
        } catch (IOException ignored) {
            // the stream closes under us when the program is killed
        }
    }

    @Override
    public synchronized void cancel() {
        cancelled = true;
        if (process != null) process.destroyForcibly();
    }

    @Override
    public boolean cancelled() {
        return cancelled;
    }
}
