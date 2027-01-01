package dev.waadarsh.pocketfin;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPInputStream;

/**
 * Applies a patch made by tools/patchgen/PatchGen.java (bsdiff with gzip) to the installed APK and
 * writes the new APK. Nothing is trusted: the old file must hash to what the patch expects, and the
 * result must hash to what the patch promises. The caller also compares it with the checksum of the
 * published APK. The new file is streamed, so memory stays small.
 */
final class BsPatch {

    private static final String MAGIC = "PFPATCH1";
    private static final int HEADER = 8 + 8 + 32 + 32 + 24;
    private static final int CHUNK = 1 << 16;

    private BsPatch() {
    }

    /** What a patch says about itself. */
    static final class Info {
        final long newSize;
        final String oldSha;
        final String newSha;
        private final long ctrlLength;
        private final long diffLength;
        private final long extraLength;

        private Info(byte[] header) {
            ByteBuffer fields = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            newSize = fields.getLong(8);
            oldSha = hex(Arrays.copyOfRange(header, 16, 48));
            newSha = hex(Arrays.copyOfRange(header, 48, 80));
            ctrlLength = fields.getLong(80);
            diffLength = fields.getLong(88);
            extraLength = fields.getLong(96);
        }
    }

    static Info info(File patch) throws IOException {
        byte[] header = new byte[HEADER];
        try (DataInputStream in = new DataInputStream(new FileInputStream(patch))) {
            in.readFully(header);
        }
        if (!MAGIC.equals(new String(header, 0, 8, StandardCharsets.US_ASCII))) {
            throw new IOException("Not a Pocketfin patch");
        }
        return new Info(header);
    }

    /**
     * Writes {@code out} from {@code old} and {@code patch}. On any failure, and when cancelled,
     * {@code out} is removed and an exception is thrown.
     */
    static void apply(File old, File patch, File out, BooleanSupplier cancelled) throws IOException {
        Info info = info(patch);
        long body = patch.length() - HEADER;
        if (info.newSize <= 0 || info.ctrlLength < 0 || info.diffLength < 0 || info.extraLength < 0
                || info.ctrlLength > body || info.diffLength > body - info.ctrlLength
                || info.extraLength != body - info.ctrlLength - info.diffLength) {
            throw damaged();
        }
        if (!info.oldSha.equals(hex(sha256(old)))) {
            throw new IOException("The patch was made for a different installed version");
        }
        MessageDigest digest = digest();
        boolean done = false;
        try (DataInputStream ctrl = section(patch, HEADER);
             DataInputStream diff = section(patch, HEADER + info.ctrlLength);
             DataInputStream extra = section(patch, HEADER + info.ctrlLength + info.diffLength);
             RandomAccessFile source = new RandomAccessFile(old, "r");
             OutputStream target = new BufferedOutputStream(new FileOutputStream(out), CHUNK)) {
            long oldSize = source.length();
            long oldPosition = 0;
            long written = 0;
            byte[] buffer = new byte[CHUNK];
            byte[] base = new byte[CHUNK];
            while (written < info.newSize) {
                long add = readLong(ctrl);
                long copy = readLong(ctrl);
                long seek = readLong(ctrl);
                long room = info.newSize - written;
                if (add < 0 || copy < 0 || add > room || copy > room - add) throw damaged();
                for (long left = add; left > 0; ) {
                    if (cancelled.getAsBoolean()) throw new InterruptedIOException("Cancelled");
                    int count = (int) Math.min(CHUNK, left);
                    diff.readFully(buffer, 0, count);
                    // Bytes outside the old file count as zero
                    Arrays.fill(base, 0, count, (byte) 0);
                    long from = Math.max(oldPosition, 0);
                    long to = Math.min(oldPosition + count, oldSize);
                    if (to > from) {
                        source.seek(from);
                        source.readFully(base, (int) (from - oldPosition), (int) (to - from));
                    }
                    for (int i = 0; i < count; i++) buffer[i] += base[i];
                    target.write(buffer, 0, count);
                    digest.update(buffer, 0, count);
                    oldPosition += count;
                    left -= count;
                }
                for (long left = copy; left > 0; ) {
                    if (cancelled.getAsBoolean()) throw new InterruptedIOException("Cancelled");
                    int count = (int) Math.min(CHUNK, left);
                    extra.readFully(buffer, 0, count);
                    target.write(buffer, 0, count);
                    digest.update(buffer, 0, count);
                    left -= count;
                }
                written += add + copy;
                oldPosition += seek;
            }
            done = true;
        } finally {
            if (!done) out.delete();
        }
        if (!info.newSha.equals(hex(digest.digest()))) {
            out.delete();
            throw new IOException("The rebuilt update does not match the patch's checksum");
        }
    }

    private static IOException damaged() {
        return new IOException("The patch file is damaged");
    }

    private static DataInputStream section(File patch, long offset) throws IOException {
        FileInputStream file = new FileInputStream(patch);
        try {
            file.getChannel().position(offset);
            InputStream plain = new BufferedInputStream(new GZIPInputStream(file, CHUNK), CHUNK);
            return new DataInputStream(plain);
        } catch (IOException e) {
            file.close();
            throw e;
        }
    }

    private static long readLong(DataInputStream in) throws IOException {
        return Long.reverseBytes(in.readLong());
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] sha256(File file) throws IOException {
        MessageDigest digest = digest();
        byte[] buffer = new byte[CHUNK];
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) >= 0) digest.update(buffer, 0, read);
        }
        return digest.digest();
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) text.append(String.format("%02x", b));
        return text.toString();
    }
}
