package dev.waadarsh.pocketfin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lays out what the diagnostics found: a line, figures and, for a failure, what was said. */
final class BenchmarkSummary {

    final String detail;
    /** Names and values in turn. */
    final String[] figures;
    final String note;

    private BenchmarkSummary(String detail, String[] figures, String note) {
        this.detail = detail;
        this.figures = figures;
        this.note = note;
    }

    static BenchmarkSummary of(TranscodingDiagnostics.TranscodeTestResult result) {
        String state = result.success ? "Passed" : "Failed";
        String note = result.success || result.error == null ? "" : result.error;
        // The subtitle check times nothing; it reports what it found, a sentence each
        if (result.details.startsWith("Subtitle")) {
            return new BenchmarkSummary(result.success ? state : "No fallback font found", new String[0],
                    sentences(result.details));
        }
        String detail = state + " · " + result.inputCodec + " → " + result.outputCodec;
        if (!result.success) return new BenchmarkSummary(detail, new String[0], note);
        List<String> figures = new ArrayList<>();
        add(figures, "Speed ×", result.speed.replace("x", ""), "");
        add(figures, "Frame rate", result.fps, "");
        add(figures, "Seconds", String.format(Locale.US, "%.2f", result.durationMs / 1000.0), "");
        return new BenchmarkSummary(detail, figures.toArray(new String[0]), "");
    }

    /** A value FFmpeg did not report is left out, not shown as "N/A". */
    private static void add(List<String> figures, String name, String value, String unit) {
        if (value == null || "N/A".equals(value)) return;
        figures.add(name);
        figures.add(value + unit);
    }

    private static String sentences(String text) {
        return text.replaceAll("\\. +", "\n").replaceAll("\\.$", "");
    }

    /** A heading of the codec audit, or one thing listed under it. */
    static final class Entry {
        final boolean heading;
        final String title;
        String detail;

        private Entry(boolean heading, String title, String detail) {
            this.heading = heading;
            this.title = title;
            this.detail = detail;
        }
    }

    /**
     * The audit's text as headings and rows: "--- NAME ---" starts a section, "* " a row, indented
     * lines belong to the row above, and "name: value" lines are rows of their own.
     */
    static List<Entry> audit(String report) {
        List<Entry> entries = new ArrayList<>();
        Entry row = null;
        for (String line : report.split("\n")) {
            if (line.trim().isEmpty() || line.startsWith("===")) continue;
            if (line.startsWith("---")) {
                entries.add(new Entry(true, line.replace("---", "").trim(), ""));
                row = null;
            } else if (line.startsWith(" ") && row != null) {
                row.detail = row.detail.isEmpty() ? line.trim() : row.detail + "\n" + line.trim();
            } else {
                row = row(line.startsWith("* ") ? line.substring(2) : line);
                entries.add(row);
            }
        }
        return entries;
    }

    private static Entry row(String text) {
        if (text.startsWith("Codec: ")) return new Entry(false, text.substring(7), "");
        int colon = text.indexOf(": ");
        if (colon > 0) return new Entry(false, text.substring(0, colon), text.substring(colon + 2));
        int types = text.indexOf(" [");
        if (types > 0 && text.endsWith("]")) {
            return new Entry(false, text.substring(0, types), text.substring(types + 2, text.length() - 1));
        }
        return new Entry(false, text.endsWith(":") ? text.substring(0, text.length() - 1) : text, "");
    }
}
