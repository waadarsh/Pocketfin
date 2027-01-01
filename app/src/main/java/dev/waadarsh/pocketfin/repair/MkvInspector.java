package dev.waadarsh.pocketfin.repair;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads the headers of a Matroska file to tell whether players can seek in it: the index at the
 * start (SeekHead) must lead to Info, Tracks and the seek points (Cues). Only headers are read.
 */
public final class MkvInspector {

    public enum Status {
        HEALTHY,
        /** Can be fixed by rewriting the container. */
        NEEDS_REPAIR,
        /** Shorter than it says it is: still being copied or downloaded, or damaged. */
        INCOMPLETE,
        /** Has chapter features that a rewrite would lose. */
        UNSUPPORTED,
        /** Not a Matroska file, or unreadable. */
        NOT_MATROSKA
    }

    public static final class Report {
        public final Status status;
        public final String reason;

        Report(Status status, String reason) {
            this.status = status;
            this.reason = reason;
        }
    }

    private static final long EBML = 0x1A45DFA3L;
    private static final long SEGMENT = 0x18538067L;
    private static final long SEEK_HEAD = 0x114D9B74L;
    private static final long SEEK = 0x4DBBL;
    private static final long SEEK_ID = 0x53ABL;
    private static final long SEEK_POSITION = 0x53ACL;
    private static final long INFO = 0x1549A966L;
    private static final long TRACKS = 0x1654AE6BL;
    private static final long CUES = 0x1C53BB6BL;
    private static final long CUE_POINT = 0xBBL;
    private static final long CLUSTER = 0x1F43B675L;
    private static final long CHAPTERS = 0x1043A770L;
    private static final long EDITION = 0x45B9L;
    private static final long EDITION_ORDERED = 0x45DDL;
    private static final long CHAPTER = 0xB6L;
    private static final long CHAPTER_SEGMENT = 0x6E67L;

    /** Headers before the first cluster; far more than any real file has. */
    private static final int MAX_ELEMENTS = 4096;

    private static final class Element {
        long id;
        /** Where the content starts. */
        long data;
        /** -1 when the file does not say. */
        long size;
    }

    private MkvInspector() {}

    public static Report inspect(File file) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            return inspect(in, in.length());
        } catch (IOException | RuntimeException e) {
            return new Report(Status.NOT_MATROSKA, "Cannot be read: " + e.getMessage());
        }
    }

    private static Report inspect(RandomAccessFile in, long length) throws IOException {
        Element header = element(in, 0, length);
        if (header == null || header.id != EBML || header.size < 0) return notMatroska();
        Element segment = element(in, header.data + header.size, length);
        if (segment == null || segment.id != SEGMENT) return notMatroska();
        if (segment.size > length - segment.data) return incomplete();
        long end = segment.size < 0 ? length : segment.data + segment.size;

        boolean seekHead = false;
        Map<Long, Long> index = new HashMap<>();
        Element chapters = null;
        long pos = segment.data;
        for (int i = 0; i < MAX_ELEMENTS && pos < end; i++) {
            Element next = element(in, pos, end);
            if (next == null || next.id == CLUSTER) break;
            if (next.size < 0 || next.size > end - next.data) {
                return segment.size < 0 ? incomplete() : needs("A header has the wrong size");
            }
            if (next.id == SEEK_HEAD && !seekHead) {
                seekHead = true;
                readIndex(in, next, index);
            } else if (next.id == CHAPTERS) {
                chapters = next;
            }
            pos = next.data + next.size;
        }

        if (chapters == null) chapters = target(in, segment.data, index.get(CHAPTERS), end, CHAPTERS);
        if (chapters != null && specialChapters(in, chapters)) {
            return new Report(Status.UNSUPPORTED, "Uses ordered or linked chapters, which a rewrite would lose");
        }

        if (!seekHead) return needs("No index at the start of the file");
        if (target(in, segment.data, index.get(INFO), end, INFO) == null) {
            return needs("The index does not lead to the file's details");
        }
        if (target(in, segment.data, index.get(TRACKS), end, TRACKS) == null) {
            return needs("The index does not lead to the track list");
        }
        Long cuesAt = index.get(CUES);
        if (cuesAt == null) return needs("No seek points are listed");
        Element cues = target(in, segment.data, cuesAt, end, CUES);
        if (cues == null) return needs("The seek points are not where the index says");
        Element first = element(in, cues.data, cues.data + cues.size);
        // A checksum or padding may come first
        while (first != null && first.id != CUE_POINT && first.size >= 0) {
            first = element(in, first.data + first.size, cues.data + cues.size);
        }
        if (first == null || first.id != CUE_POINT) return needs("The list of seek points is empty");
        return new Report(Status.HEALTHY, "Seeks properly");
    }

    private static Report notMatroska() {
        return new Report(Status.NOT_MATROSKA, "Not a Matroska file");
    }

    private static Report incomplete() {
        return new Report(Status.INCOMPLETE, "The file is cut short. Download or copy it again");
    }

    private static Report needs(String reason) {
        return new Report(Status.NEEDS_REPAIR, reason);
    }

    /** The element an index entry points to, when it is there and fits in the file. */
    private static Element target(RandomAccessFile in, long segmentData, Long position, long end, long id)
            throws IOException {
        if (position == null || position < 0 || position >= end - segmentData) return null;
        Element found = element(in, segmentData + position, end);
        if (found == null || found.id != id || found.size < 0 || found.size > end - found.data) return null;
        return found;
    }

    private static void readIndex(RandomAccessFile in, Element head, Map<Long, Long> index) throws IOException {
        long end = head.data + head.size;
        long pos = head.data;
        for (int i = 0; i < MAX_ELEMENTS && pos < end; i++) {
            Element seek = element(in, pos, end);
            if (seek == null || seek.size < 0 || seek.size > end - seek.data) return;
            pos = seek.data + seek.size;
            if (seek.id != SEEK) continue;
            long id = -1;
            long position = -1;
            long inner = seek.data;
            while (inner < pos) {
                Element part = element(in, inner, pos);
                if (part == null || part.size < 0 || part.size > pos - part.data) break;
                if (part.id == SEEK_ID) id = number(in, part);
                if (part.id == SEEK_POSITION) position = number(in, part);
                inner = part.data + part.size;
            }
            if (id >= 0 && position >= 0 && !index.containsKey(id)) index.put(id, position);
        }
    }

    /** Ordered editions and chapters that play another file: FFmpeg writes neither. */
    private static boolean specialChapters(RandomAccessFile in, Element parent) throws IOException {
        long end = parent.data + parent.size;
        long pos = parent.data;
        for (int i = 0; i < MAX_ELEMENTS && pos < end; i++) {
            Element child = element(in, pos, end);
            if (child == null || child.size < 0 || child.size > end - child.data) return false;
            if (child.id == CHAPTER_SEGMENT) return true;
            if (child.id == EDITION_ORDERED && number(in, child) == 1) return true;
            if ((child.id == EDITION || child.id == CHAPTER) && specialChapters(in, child)) return true;
            pos = child.data + child.size;
        }
        return false;
    }

    private static long number(RandomAccessFile in, Element element) throws IOException {
        if (element.size < 1 || element.size > 8) return -1;
        in.seek(element.data);
        long value = 0;
        for (int i = 0; i < element.size; i++) value = value << 8 | in.readUnsignedByte();
        return value;
    }

    /** The element starting at {@code pos}, or null when there is no whole header before {@code end}. */
    private static Element element(RandomAccessFile in, long pos, long end) throws IOException {
        if (pos < 0 || pos >= end) return null;
        in.seek(pos);
        int first = in.read();
        if (first <= 0) return null;
        int idLength = Integer.numberOfLeadingZeros(first) - 23;
        if (idLength > 4 || pos + idLength >= end) return null;
        Element element = new Element();
        element.id = first;
        for (int i = 1; i < idLength; i++) element.id = element.id << 8 | in.readUnsignedByte();

        first = in.read();
        if (first <= 0) return null;
        int sizeLength = Integer.numberOfLeadingZeros(first) - 23;
        if (pos + idLength + sizeLength > end) return null;
        long mask = 0xFF >> sizeLength;
        long size = first & mask;
        boolean unknown = size == mask;
        for (int i = 1; i < sizeLength; i++) {
            int b = in.readUnsignedByte();
            size = size << 8 | b;
            unknown &= b == 0xFF;
        }
        element.size = unknown ? -1 : size;
        element.data = pos + idLength + sizeLength;
        return element;
    }
}
