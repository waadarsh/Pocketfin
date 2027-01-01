package dev.waadarsh.pocketfin;

/**
 * How many times the server may be restarted by itself: {@link #MAX} times in any
 * {@link #WINDOW_MS}. Reaching the ready state gives nothing back, so a server that comes up and
 * crashes again still runs out. The times are saved, so a new app process remembers them. A server
 * that stays up for the length of the window has all its restarts again.
 */
final class RestartBudget {

    static final int MAX = 3;
    static final long WINDOW_MS = 10 * 60 * 1000L;

    /** Where the times are kept, as comma-separated milliseconds. */
    interface Store {
        String read();
        void write(String times);
    }

    private final Store store;

    RestartBudget(Store store) {
        this.store = store;
    }

    /** Takes one restart and returns its number within the window, or 0 when none is left. */
    synchronized int take(long now) {
        StringBuilder kept = new StringBuilder();
        int used = 0;
        for (String time : recent(now)) {
            kept.append(time).append(',');
            used++;
        }
        if (used >= MAX) return 0;
        store.write(kept.append(now).toString());
        return used + 1;
    }

    synchronized int used(long now) {
        return recent(now).size();
    }

    /** For when the owner steps in: restarting by hand, or resetting a crash loop. */
    synchronized void clear() {
        store.write("");
    }

    private java.util.List<String> recent(long now) {
        java.util.List<String> recent = new java.util.ArrayList<>();
        String saved = store.read();
        if (saved == null) return recent;
        for (String time : saved.split(",")) {
            try {
                long age = now - Long.parseLong(time);
                // A time in the future means the clock was set back; it would never run out
                if (age >= 0 && age < WINDOW_MS) recent.add(time);
            } catch (NumberFormatException ignored) {
                // empty or damaged entry
            }
        }
        return recent;
    }
}
