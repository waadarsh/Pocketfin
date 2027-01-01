package dev.waadarsh.pocketfin;

import java.util.ArrayList;
import java.util.List;

/**
 * Decides whether the phone is too hot and whether heavy work may run, and keeps the recent
 * temperatures for the chart. No Android code, so it can be tested.
 */
final class HeatPolicy {

    /** PowerManager.THERMAL_STATUS_SEVERE: Android itself is throttling hard. */
    static final int SEVERE = 3;
    /** How far below the limit the phone has to cool before it counts as cool again. */
    static final float COOL_MARGIN_C = 2f;
    static final long SAMPLE_MS = 60_000L;
    static final int MAX_SAMPLES = 180;

    static final class Sample {
        final long time;
        final float celsius;

        Sample(long time, float celsius) {
            this.time = time;
            this.celsius = celsius;
        }
    }

    private final List<Sample> samples = new ArrayList<>();
    private boolean hot;

    /** @param celsius the battery temperature, or NaN if unknown */
    boolean update(float celsius, int thermalStatus, int limitC) {
        boolean severe = thermalStatus >= SEVERE;
        if (severe || celsius >= limitC) hot = true;
        else if (hot && (Float.isNaN(celsius) || celsius <= limitC - COOL_MARGIN_C)) hot = false;
        return hot;
    }

    boolean heavyWorkAllowed(boolean charging) {
        return charging && !hot;
    }

    /** At most one sample a minute, for the last three hours. */
    synchronized void record(long time, float celsius) {
        if (Float.isNaN(celsius)) return;
        if (!samples.isEmpty() && time - samples.get(samples.size() - 1).time < SAMPLE_MS) return;
        samples.add(new Sample(time, celsius));
        while (samples.size() > MAX_SAMPLES) samples.remove(0);
    }

    synchronized List<Sample> samples() {
        return new ArrayList<>(samples);
    }
}
