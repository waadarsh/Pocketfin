package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;

public class LiveSocketTest {

    private static LiveSocket.Frame read(byte[] bytes) throws Exception {
        return LiveSocket.readFrame(new DataInputStream(new ByteArrayInputStream(bytes)));
    }

    @Test
    public void framesComeBackAsSent() throws Exception {
        byte[] mask = {1, 2, 3, 4};
        for (int length : new int[] {0, 5, 125, 126, 70_000}) {
            byte[] data = new byte[length];
            for (int i = 0; i < length; i++) data[i] = (byte) i;
            LiveSocket.Frame frame = read(LiveSocket.frame(1, data, mask));
            assertTrue(frame.last);
            assertEquals(1, frame.kind);
            assertArrayEquals(data, frame.data);
        }
    }

    @Test
    public void readsAServersUnmaskedFrame() throws Exception {
        assertArrayEquals(new byte[] {'h', 'i'}, read(new byte[] {(byte) 0x81, 2, 'h', 'i'}).data);
    }

    @Test
    public void signsTheUpgradeWithTheHeader() throws Exception {
        String request = LiveSocket.handshake("k", "n");
        assertTrue(request.contains("Authorization: MediaBrowser "));
        assertTrue(request.contains("Token=\"k\""));
        assertTrue(request.startsWith("GET /socket?deviceId=pocketfin-admin HTTP/1.1\r\n"));
        assertEquals("{\"MessageType\":\"KeepAlive\"}", LiveSocket.message("KeepAlive", null));
    }
}
