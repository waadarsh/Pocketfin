package dev.waadarsh.pocketfin;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Password encryption for backup archives.
 *
 * <p>The key is PBKDF2-HMAC-SHA256 of the password with a random salt. The data is cut into 64 KiB
 * segments, each sealed with AES-256-GCM: the STREAM construction, as in Tink's streaming AEAD. A
 * segment's nonce is a random prefix, its number and a flag for the last one, so segments cannot be
 * reordered, dropped or added. A whole archive never has to be held in memory.
 *
 * <pre>
 * header:   "PFBKENC1" | iterations (4) | salt (16) | nonce prefix (7) | saved at (8)
 *           | account count (4, -1 if unknown) | account hashes (16 each)
 * segments: ciphertext (up to 65536) | tag (16)
 * </pre>
 * The header is authenticated with every segment. The account hashes are readable without the
 * password, so that an export can tell whether it is about to replace another library's backup;
 * the ids they are of are random and say nothing about the owner.
 */
final class BackupCrypto {
    static final int ITERATIONS = 600_000;
    static final int SEGMENT = 64 * 1024;
    private static final int TAG_BYTES = 16;
    private static final int SALT_BYTES = 16;
    private static final int PREFIX_BYTES = 7;
    private static final int HASH_BYTES = 16;
    private static final int MAX_ACCOUNTS = 1000;
    private static final byte[] MAGIC = "PFBKENC1".getBytes(StandardCharsets.US_ASCII);
    static final String FAILED = "Wrong password, or the backup is damaged.";

    private BackupCrypto() {}

    /** What an encrypted backup says about itself without the password. */
    static final class Header {
        int iterations;
        byte[] salt;
        byte[] prefix;
        long savedAt;
        /** Null if they could not be read when the backup was made. */
        Set<String> accounts;
        byte[] bytes;
    }

    static boolean isEncrypted(File file) {
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            return isEncrypted(in);
        } catch (IOException e) {
            return false;
        }
    }

    /** Looks at the start of a stream that supports mark, and leaves it there. */
    static boolean isEncrypted(InputStream in) throws IOException {
        in.mark(MAGIC.length);
        byte[] start = new byte[MAGIC.length];
        int length = readFully(in, start);
        in.reset();
        return length == MAGIC.length && Arrays.equals(start, MAGIC);
    }

    static Set<String> fingerprint(Set<String> accounts) {
        if (accounts == null) return null;
        Set<String> hashes = new HashSet<>();
        for (String id : accounts) {
            try {
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
                hashes.add(hex(Arrays.copyOf(hash, HASH_BYTES)));
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }
        return hashes;
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (byte b : bytes) text.append(String.format("%02x", b));
        return text.toString();
    }

    /** Encrypts what is written to the returned stream. The backup is complete only once it is closed. */
    static OutputStream encrypt(OutputStream out, String password, long savedAt, Set<String> accounts)
            throws IOException, GeneralSecurityException {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT_BYTES];
        byte[] prefix = new byte[PREFIX_BYTES];
        random.nextBytes(salt);
        random.nextBytes(prefix);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream header = new DataOutputStream(bytes);
        header.write(MAGIC);
        header.writeInt(ITERATIONS);
        header.write(salt);
        header.write(prefix);
        header.writeLong(savedAt);
        Set<String> hashes = fingerprint(accounts);
        if (hashes == null || hashes.size() > MAX_ACCOUNTS) {
            header.writeInt(-1);
        } else {
            header.writeInt(hashes.size());
            for (String hash : hashes) {
                for (int i = 0; i < hash.length(); i += 2) {
                    header.write(Integer.parseInt(hash.substring(i, i + 2), 16));
                }
            }
        }
        Sealer sealer = new Sealer(Cipher.ENCRYPT_MODE, key(password, salt, ITERATIONS), prefix,
                bytes.toByteArray());
        out.write(sealer.header);

        return new FilterOutputStream(out) {
            private final byte[] segment = new byte[SEGMENT];
            private int filled;
            private boolean closed;

            @Override
            public void write(int b) throws IOException {
                write(new byte[] {(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] data, int offset, int length) throws IOException {
                while (length > 0) {
                    // Only once more data follows is a full segment known not to be the last
                    if (filled == SEGMENT) flushSegment(false);
                    int n = Math.min(length, SEGMENT - filled);
                    System.arraycopy(data, offset, segment, filled, n);
                    filled += n;
                    offset += n;
                    length -= n;
                }
            }

            private void flushSegment(boolean last) throws IOException {
                out.write(sealer.apply(segment, filled, last));
                filled = 0;
            }

            @Override
            public void flush() throws IOException {
                out.flush();
            }

            @Override
            public void close() throws IOException {
                if (closed) return;
                closed = true;
                try {
                    flushSegment(true);
                } finally {
                    out.close();
                }
            }
        };
    }

    static Header readHeader(File file) throws IOException {
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            return readHeader(in);
        }
    }

    private static Header readHeader(InputStream in) throws IOException {
        ByteArrayOutputStream seen = new ByteArrayOutputStream();
        DataInputStream data = new DataInputStream(new java.io.FilterInputStream(in) {
            @Override
            public int read() throws IOException {
                int b = super.read();
                if (b >= 0) seen.write(b);
                return b;
            }

            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                int n = super.read(target, offset, length);
                if (n > 0) seen.write(target, offset, n);
                return n;
            }
        });
        Header header = new Header();
        byte[] magic = new byte[MAGIC.length];
        data.readFully(magic);
        if (!Arrays.equals(magic, MAGIC)) throw new IOException("Not an encrypted backup.");
        header.iterations = data.readInt();
        // Bounded, so that a damaged or hostile file cannot keep the phone busy for hours
        if (header.iterations < 100_000 || header.iterations > 5_000_000) throw new IOException(FAILED);
        header.salt = new byte[SALT_BYTES];
        data.readFully(header.salt);
        header.prefix = new byte[PREFIX_BYTES];
        data.readFully(header.prefix);
        header.savedAt = data.readLong();
        int count = data.readInt();
        if (count < -1 || count > MAX_ACCOUNTS) throw new IOException(FAILED);
        if (count >= 0) {
            header.accounts = new HashSet<>();
            byte[] hash = new byte[HASH_BYTES];
            for (int i = 0; i < count; i++) {
                data.readFully(hash);
                header.accounts.add(hex(hash));
            }
        }
        header.bytes = seen.toByteArray();
        return header;
    }

    /**
     * The decrypted archive. Reading fails with an IOException on a wrong password or any change to
     * the file, but only on reaching the changed part: read to the end before trusting any of it.
     */
    static InputStream decrypt(InputStream source, String password)
            throws IOException, GeneralSecurityException {
        Header header = readHeader(source);
        Sealer sealer = new Sealer(Cipher.DECRYPT_MODE, key(password, header.salt, header.iterations),
                header.prefix, header.bytes);
        PushbackInputStream in = new PushbackInputStream(source, 1);

        return new InputStream() {
            private final byte[] sealed = new byte[SEGMENT + TAG_BYTES];
            private byte[] open = new byte[0];
            private int position;
            private boolean done;

            @Override
            public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                if (length == 0) return 0;
                while (position == open.length) {
                    if (done) return -1;
                    int size = readFully(in, sealed);
                    int next = size == sealed.length ? in.read() : -1;
                    if (next >= 0) in.unread(next);
                    if (size < TAG_BYTES) throw new IOException(FAILED);
                    open = sealer.apply(sealed, size, next < 0);
                    done = next < 0;
                    position = 0;
                }
                int n = Math.min(length, open.length - position);
                System.arraycopy(open, position, target, offset, n);
                position += n;
                return n;
            }

            @Override
            public void close() throws IOException {
                in.close();
            }
        };
    }

    private static SecretKeySpec key(String password, byte[] salt, int iterations)
            throws GeneralSecurityException {
        // The same password typed on another keyboard must give the same key
        char[] chars = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, iterations, 256);
        try {
            return new SecretKeySpec(
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),
                    "AES");
        } finally {
            spec.clearPassword();
            Arrays.fill(chars, '\0');
        }
    }

    /** Seals or opens segments in order. */
    private static final class Sealer {
        final byte[] header;
        private final int mode;
        private final SecretKeySpec key;
        private final byte[] prefix;
        private final Cipher cipher;
        private long number;

        Sealer(int mode, SecretKeySpec key, byte[] prefix, byte[] header) throws GeneralSecurityException {
            this.mode = mode;
            this.key = key;
            this.prefix = prefix;
            this.header = header;
            this.cipher = Cipher.getInstance("AES/GCM/NoPadding");
        }

        byte[] apply(byte[] data, int length, boolean last) throws IOException {
            if (number > Integer.MAX_VALUE) throw new IOException("The backup is too large to encrypt.");
            byte[] nonce = ByteBuffer.allocate(12).put(prefix).putInt((int) number++)
                    .put((byte) (last ? 1 : 0)).array();
            try {
                cipher.init(mode, key, new GCMParameterSpec(TAG_BYTES * 8, nonce));
                cipher.updateAAD(header);
                return cipher.doFinal(data, 0, length);
            } catch (AEADBadTagException e) {
                throw new IOException(FAILED, e);
            } catch (GeneralSecurityException e) {
                throw new IOException("Encryption failed: " + e.getMessage(), e);
            }
        }
    }

    private static int readFully(InputStream in, byte[] target) throws IOException {
        int total = 0;
        while (total < target.length) {
            int n = in.read(target, total, target.length - total);
            if (n < 0) break;
            total += n;
        }
        return total;
    }
}
