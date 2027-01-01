package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;

import dev.waadarsh.pocketfin.ui.Poster;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.List;
import java.util.Queue;

@RunWith(RobolectricTestRunner.class)
public class RecentPostersTest {

    private final Queue<Runnable> work = new ArrayDeque<>();
    private long now;
    private boolean signedIn = true;
    private IOException failure;
    private int reads;
    private int pictures;
    private List<Poster> shown = Collections.emptyList();

    private final RecentPosters posters = new RecentPosters(() -> !signedIn ? null : new RecentPosters.Source() {
        @Override
        public String get(String path) throws IOException {
            if (failure != null) throw failure;
            if (path.equals("/Users")) return "[{\"Id\":\"a\",\"Policy\":{\"IsAdministrator\":true}}]";
            reads++;
            return "[{\"Id\":\"m\",\"Type\":\"Movie\",\"Name\":\"Film\",\"ImageTags\":{\"Primary\":\"t\"}}]";
        }

        @Override
        public Bitmap image(String path) {
            pictures++;
            return Bitmap.createBitmap(2, 3, Bitmap.Config.RGB_565);
        }
    }, work::add, Runnable::run, () -> now);

    private void update(boolean visible, boolean ready) {
        posters.update(visible, ready, list -> shown = list);
    }

    private void run() {
        while (!work.isEmpty()) work.remove().run();
    }

    @Test
    public void nothingIsReadWhileStoppedOrOutOfSight() {
        update(true, false);
        update(false, true);
        assertTrue(work.isEmpty());
        assertTrue(shown.isEmpty());
    }

    @Test
    public void readsOnceAMinuteAndKeepsPictures() {
        update(true, true);
        update(true, true);
        assertEquals(1, work.size());
        run();
        assertEquals("Film", shown.get(0).getTitle());
        assertNotNull(shown.get(0).getImage());

        now = RecentPosters.FRESH_MS - 1;
        update(true, true);
        assertTrue(work.isEmpty());

        now = RecentPosters.FRESH_MS;
        update(true, true);
        run();
        assertEquals(2, reads);
        assertEquals(1, pictures);
    }

    @Test
    public void stoppingHidesTheSectionAndDropsALateAnswer() {
        update(true, true);
        update(true, false);
        run();
        assertTrue(shown.isEmpty());
    }

    @Test
    public void aFailedReadKeepsWhatWasThere() {
        update(true, true);
        run();
        failure = new IOException("down");
        now = RecentPosters.FRESH_MS;
        update(true, true);
        run();
        assertEquals(1, shown.size());
    }

    @Test
    public void aRefusedKeyShowsNothing() {
        update(true, true);
        run();
        failure = new ServerApi.Refused("GET", "/Users", 401, "");
        now = RecentPosters.FRESH_MS;
        update(true, true);
        run();
        assertTrue(shown.isEmpty());
    }

    @Test
    public void signingInShowsThemAtTheNextLook() {
        signedIn = false;
        update(true, true);
        run();
        assertTrue(shown.isEmpty());
        signedIn = true;
        update(true, true);
        run();
        assertEquals(1, shown.size());
    }
}
