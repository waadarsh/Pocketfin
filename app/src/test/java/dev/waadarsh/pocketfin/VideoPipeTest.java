package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayOutputStream;
import java.util.List;
import org.junit.Test;

public class VideoPipeTest {
    @Test
    public void readsTheSizeFromJellyfinsScaleFilters() {
        String one = "setparams=x,scale=trunc(min(max(iw\\,ih*a)\\,1280)/2)*2:trunc(ow/a/2)*2,tonemapx=y";
        assertArrayEquals(new int[]{1280, 720}, VideoPipe.outputSize(one, 3840, 2160));
        assertArrayEquals(new int[]{1280, 2274}, VideoPipe.outputSize(one, 2160, 3840));
        assertArrayEquals(new int[]{640, 360}, VideoPipe.outputSize(one, 640, 360));
        String both = "scale=trunc(min(max(iw\\,ih*a)\\,min(1280\\,720*a))/2)*2:trunc(min(max(iw/a\\,ih)\\,min(1280/a\\,720))/2)*2";
        assertArrayEquals(new int[]{404, 720}, VideoPipe.outputSize(both, 2160, 3840));
        assertNull(VideoPipe.outputSize("zscale=transfer=linear", 3840, 2160));
    }

    @Test
    public void readsTheStartTimeInBothForms() {
        assertEquals(0, VideoPipe.startUs(""));
        assertEquals(6_500_000, VideoPipe.startUs("6.5"));
        assertEquals(3_723_000_000L, VideoPipe.startUs("01:02:03.000"));
    }

    @Test
    public void writesFlvWithLengthsInPlaceOfStartCodes() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        VideoPipe.Flv flv = new VideoPipe.Flv(out);
        int header = out.size();
        flv.write(new byte[]{0, 0, 0, 1, 0x65, 1, 2, 0, 0, 1, 0x06, 3}, false, true, 40);
        byte[] tag = java.util.Arrays.copyOfRange(out.toByteArray(), header, out.size());
        assertEquals(9, tag[0]);
        assertEquals(40, tag[6]);
        assertArrayEquals(new byte[]{0x17, 1, 0, 0, 0, 0, 0, 0, 3, 0x65, 1, 2, 0, 0, 0, 2, 0x06, 3},
                java.util.Arrays.copyOfRange(tag, 11, tag.length - 4));
        List<byte[]> units = VideoPipe.Flv.units(new byte[]{0, 0, 1, 7, 0, 0, 0, 1, 8});
        assertEquals(2, units.size());
    }
}
