package dev.waadarsh.pocketfin;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * An automatic restart on its way, from the moment the server is found gone until it has been
 * launched again or given up. It waits on threads of its own: the thread that finds a failure may
 * be one that is being shut down, and holds the controller's lock.
 */
final class PendingRestart {

    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final Executor commands;
    private final Runnable changed;
    private int issued;
    private int current; // 0 when nothing is on its way

    /**
     * @param commands where the launch runs, in turn with the owner's start and stop
     * @param changed  told when a restart is over, however it ended
     */
    PendingRestart(Executor commands, Runnable changed) {
        this.commands = commands;
        this.changed = changed;
    }

    /**
     * Pending from this call on. {@code prepare} runs on another thread and returns how long to
     * wait before {@code launch}, or below zero to give up.
     */
    synchronized void schedule(java.util.function.LongSupplier prepare, Runnable launch) {
        final int ticket = ++issued;
        current = ticket;
        timer.execute(() -> {
            if (!isCurrent(ticket)) return;
            long delayMs = -1;
            try {
                delayMs = prepare.getAsLong();
            } finally {
                if (delayMs < 0) finish(ticket);
            }
            if (delayMs < 0) return;
            timer.schedule(() -> commands.execute(() -> {
                if (!isCurrent(ticket)) return;
                try {
                    launch.run();
                } finally {
                    finish(ticket);
                }
            }), delayMs, TimeUnit.MILLISECONDS);
        });
    }

    synchronized boolean isPending() {
        return current != 0;
    }

    /** The owner has stepped in; whatever was on its way is not to happen. */
    synchronized void cancel() {
        current = 0;
    }

    private synchronized boolean isCurrent(int ticket) {
        return current == ticket;
    }

    private void finish(int ticket) {
        synchronized (this) {
            if (current != ticket) return; // cancelled, or a later failure has its own
            current = 0;
        }
        changed.run();
    }
}
