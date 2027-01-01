package dev.waadarsh.pocketfin.repair;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Builds small Matroska files by hand. */
final class Mkv {
    static final long INFO = 0x1549A966L;
    static final long TRACKS = 0x1654AE6BL;
    static final long CUES = 0x1C53BB6BL;
    static final long CHAPTERS = 0x1043A770L;

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            for (byte[] part : parts) out.write(part);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return out.toByteArray();
    }

    static byte[] number(long value, int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) bytes[i] = (byte) (value >>> 8 * (length - 1 - i));
        return bytes;
    }

    static byte[] id(long id) {
        int length = 1;
        while (id >>> 8 * length != 0) length++;
        return number(id, length);
    }

    /** An element with a four byte size, so that offsets do not depend on the content. */
    static byte[] element(long id, byte[]... content) {
        byte[] body = join(content);
        return join(id(id), number(0x10000000L | body.length, 4), body);
    }

    static byte[] seek(long target, long position) {
        return element(0x4DBB, element(0x53AB, id(target)), element(0x53AC, number(position, 8)));
    }

    static byte[] header() {
        return element(0x1A45DFA3L, element(0x4282, "matroska".getBytes()));
    }

    static byte[] cues() {
        return element(CUES, element(0xBB, element(0xB3, number(0, 1))));
    }

    /** A file with SeekHead, Info, Tracks, a cluster and Cues; any of the index entries may be left out. */
    static byte[] file(boolean index, boolean listCues, long cuesShift, byte[] extra) {
        byte[] info = element(INFO, element(0x2AD7B1, number(1000000, 3)));
        byte[] tracks = element(TRACKS, element(0xAE, element(0xD7, number(1, 1))));
        byte[] cluster = element(0x1F43B675L, element(0xE7, number(0, 1)));
        int entries = listCues ? 3 : 2;
        int headLength = index ? element(0x114D9B74L, new byte[seek(INFO, 0).length * entries]).length : 0;
        long infoAt = headLength;
        long tracksAt = infoAt + info.length;
        long cuesAt = tracksAt + tracks.length + extra.length + cluster.length;
        byte[] head = new byte[0];
        if (index) {
            byte[] seeks = join(seek(INFO, infoAt), seek(TRACKS, tracksAt));
            if (listCues) seeks = join(seeks, seek(CUES, cuesAt + cuesShift));
            head = element(0x114D9B74L, seeks);
        }
        return join(header(), element(0x18538067L, head, info, tracks, extra, cluster, cues()));
    }

    static byte[] healthy() {
        return file(true, true, 0, new byte[0]);
    }

    static byte[] unindexed() {
        return file(false, false, 0, new byte[0]);
    }
}
