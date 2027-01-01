package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class PendingRestartTest {

    private final AtomicInteger launches = new AtomicInteger();
    private final CountDownLatch over = new CountDownLatch(1);
    private final PendingRestart pending = new PendingRestart(Runnable::run, over::countDown);

    private void await() throws InterruptedException {
        assertTrue(over.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void happensThoughTheAskingThreadIsBeingShutDown() throws Exception {
        // As the health check does: shuts its own executor down, then asks for the restart
        ExecutorService health = Executors.newSingleThreadExecutor();
        health.execute(() -> {
            health.shutdownNow();
            pending.schedule(() -> 10, launches::incrementAndGet);
        });
        await();
        assertEquals(1, launches.get());
        assertFalse(pending.isPending());
    }

    @Test
    public void isPendingFromTheMomentItIsAskedFor() {
        pending.schedule(() -> 60_000, launches::incrementAndGet);
        assertTrue(pending.isPending());
        pending.cancel();
        assertFalse(pending.isPending());
    }

    @Test
    public void givingUpIsReportedAndLaunchesNothing() throws Exception {
        pending.schedule(() -> -1, launches::incrementAndGet);
        await();
        assertFalse(pending.isPending());
        assertEquals(0, launches.get());
    }

    @Test
    public void cancellingDuringThePauseStopsTheLaunch() throws Exception {
        CountDownLatch prepared = new CountDownLatch(1);
        pending.schedule(() -> {
            prepared.countDown();
            return 100;
        }, launches::incrementAndGet);
        assertTrue(prepared.await(5, TimeUnit.SECONDS));
        pending.cancel();
        Thread.sleep(300);
        assertEquals(0, launches.get());
    }

    @Test
    public void aLaterFailureReplacesTheEarlierOne() throws Exception {
        AtomicInteger first = new AtomicInteger();
        pending.schedule(() -> 100, first::incrementAndGet);
        pending.schedule(() -> 100, launches::incrementAndGet);
        await();
        assertEquals(0, first.get());
        assertEquals(1, launches.get());
    }
}
