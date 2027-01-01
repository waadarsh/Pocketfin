package dev.waadarsh.pocketfin;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.function.Consumer;

/**
 * The server's live messages over its WebSocket. Android has no WebSocket client of its own, and this
 * needs only short text messages from this phone, so it speaks the protocol itself.
 */
final class LiveSocket {

    private static final int TEXT = 1;
    private static final int CLOSE = 8;
    private static final int PING = 9;
    private static final int PONG = 10;
    private static final int LIMIT = 8 * 1024 * 1024;

    static final class Frame {
        final boolean last;
        final int kind;
        final byte[] data;

        Frame(boolean last, int kind, byte[] data) {
            this.last = last;
            this.kind = kind;
            this.data = data;
        }
    }

    private final Socket socket = new Socket();
    private final SecureRandom random = new SecureRandom();
    private OutputStream out;
    private volatile boolean closed;

    /**
     * Listens until the connection ends or {@link #close} is called, so give it a thread of its own.
     * The messages that start each feed are sent once connected.
     */
    void listen(String key, String[] start, Consumer<JSONObject> receive) throws IOException, JSONException {
        try {
            socket.connect(new InetSocketAddress(ServerApi.HOST, ServerApi.PORT), 3000);
            socket.setSoTimeout(90_000);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            byte[] nonce = new byte[16];
            random.nextBytes(nonce);
            synchronized (this) {
                out = socket.getOutputStream();
                out.write(handshake(key, java.util.Base64.getEncoder().encodeToString(nonce))
                        .getBytes(StandardCharsets.US_ASCII));
                out.flush();
            }
            String status = readHeaders(in);
            if (!status.contains(" 101")) throw new IOException("The live feed answered " + status);
            for (String message : start) send(message);
            DataInputStream data = new DataInputStream(in);
            ByteArrayOutputStream message = new ByteArrayOutputStream();
            while (!closed) {
                Frame frame = readFrame(data);
                if (frame.kind == CLOSE) return;
                if (frame.kind == PING) {
                    write(PONG, frame.data);
                } else if (frame.kind <= TEXT) {
                    message.write(frame.data);
                    if (message.size() > LIMIT) throw new IOException("A live message is too long");
                    if (frame.last) {
                        receive.accept(new JSONObject(message.toString("UTF-8")));
                        message.reset();
                    }
                }
            }
        } finally {
            close();
        }
    }

    static String handshake(String key, String nonce) {
        return "GET /socket?deviceId=pocketfin-admin HTTP/1.1\r\n"
                + "Host: " + ServerApi.HOST + ":" + ServerApi.PORT + "\r\n"
                + "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Version: 13\r\nSec-WebSocket-Key: " + nonce + "\r\n"
                + "Authorization: " + ServerApi.authorization(key) + "\r\n\r\n";
    }

    /** Reads up to the blank line and gives back the first line. */
    private static String readHeaders(InputStream in) throws IOException {
        StringBuilder headers = new StringBuilder();
        while (headers.indexOf("\r\n\r\n") < 0) {
            int next = in.read();
            if (next < 0 || headers.length() > 16_384) throw new IOException("The live feed did not answer");
            headers.append((char) next);
        }
        return headers.substring(0, headers.indexOf("\r\n"));
    }

    static Frame readFrame(DataInputStream in) throws IOException {
        int first = in.readUnsignedByte();
        int second = in.readUnsignedByte();
        long length = second & 0x7f;
        if (length == 126) length = in.readUnsignedShort();
        else if (length == 127) length = in.readLong();
        if (length < 0 || length > LIMIT) throw new IOException("A live message is too long");
        byte[] mask = null;
        if ((second & 0x80) != 0) {
            mask = new byte[4];
            in.readFully(mask);
        }
        byte[] data = new byte[(int) length];
        in.readFully(data);
        if (mask != null) for (int i = 0; i < data.length; i++) data[i] ^= mask[i % 4];
        return new Frame((first & 0x80) != 0, first & 0x0f, data);
    }

    /** A whole message in one frame, masked as a client's frames have to be. */
    static byte[] frame(int kind, byte[] data, byte[] mask) {
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        frame.write(0x80 | kind);
        if (data.length < 126) {
            frame.write(0x80 | data.length);
        } else if (data.length < 65536) {
            frame.write(0x80 | 126);
            frame.write(data.length >> 8);
            frame.write(data.length);
        } else {
            frame.write(0x80 | 127);
            for (int shift = 56; shift >= 0; shift -= 8) frame.write((int) ((long) data.length >> shift));
        }
        frame.write(mask, 0, 4);
        for (int i = 0; i < data.length; i++) frame.write(data[i] ^ mask[i % 4]);
        return frame.toByteArray();
    }

    /** A message as Jellyfin reads it; {@code data} may be null. */
    static String message(String type, String data) throws JSONException {
        JSONObject message = new JSONObject().put("MessageType", type);
        if (data != null) message.put("Data", data);
        return message.toString();
    }

    void send(String text) throws IOException {
        write(TEXT, text.getBytes(StandardCharsets.UTF_8));
    }

    private synchronized void write(int kind, byte[] data) throws IOException {
        if (out == null) return;
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        out.write(frame(kind, data, mask));
        out.flush();
    }

    void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Already gone
        }
    }
}
