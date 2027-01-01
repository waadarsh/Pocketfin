package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Unit Test Suite for PocketfinQuickSettingsTileService.
 * Validates:
 *  1. State mapping matrix (RUNNING, STOPPED, STARTING, STOPPING, INITIALIZING, FAILED, CRASHED, CRASH_LOOP, UNINITIALIZED, null)
 *  2. User tap interaction logic (Start, Stop, None/Blocked)
 *  3. Debounce & duplicate-action prevention under rapid clicks
 *  4. Server state transition listener integration & process crash handling
 */
public class PocketfinQuickSettingsTileTest {

    // -- 1. State Mapping Tests ------------------------------------------------

    @Test
    public void testComputePresentationRunning() {
        PocketfinQuickSettingsTileService.TilePresentation p =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.RUNNING);
        assertNotNull(p);
        assertEquals(PocketfinQuickSettingsTileService.STATE_ACTIVE, p.state);
        assertEquals("Jellyfin", p.label);
        assertEquals("Running", p.subtitle);
        assertTrue(p.contentDescription.contains("running"));
    }

    @Test
    public void testComputePresentationStopped() {
        PocketfinQuickSettingsTileService.TilePresentation p =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.STOPPED);
        assertNotNull(p);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, p.state);
        assertEquals("Jellyfin", p.label);
        assertEquals("Stopped", p.subtitle);
        assertTrue(p.contentDescription.contains("stopped"));
    }

    @Test
    public void testComputePresentationStartingAndInitializing() {
        // STARTING -> Transitional (Unavailable)
        PocketfinQuickSettingsTileService.TilePresentation pStarting =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.STARTING);
        assertNotNull(pStarting);
        assertEquals(PocketfinQuickSettingsTileService.STATE_UNAVAILABLE, pStarting.state);
        assertEquals("Starting...", pStarting.subtitle);

        // INITIALIZING -> Transitional (Unavailable)
        PocketfinQuickSettingsTileService.TilePresentation pInit =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.INITIALIZING);
        assertNotNull(pInit);
        assertEquals(PocketfinQuickSettingsTileService.STATE_UNAVAILABLE, pInit.state);
        assertEquals("Starting...", pInit.subtitle);
    }

    @Test
    public void testComputePresentationStopping() {
        PocketfinQuickSettingsTileService.TilePresentation p =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.STOPPING);
        assertNotNull(p);
        assertEquals(PocketfinQuickSettingsTileService.STATE_UNAVAILABLE, p.state);
        assertEquals("Stopping...", p.subtitle);
        assertTrue(p.contentDescription.contains("stopping"));
    }

    @Test
    public void testComputePresentationFailedCrashedAndCrashLoop() {
        // FAILED -> Inactive with Error
        PocketfinQuickSettingsTileService.TilePresentation pFailed =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.FAILED);
        assertNotNull(pFailed);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, pFailed.state);
        assertEquals("Error", pFailed.subtitle);

        // CRASHED -> Inactive with Error
        PocketfinQuickSettingsTileService.TilePresentation pCrashed =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.CRASHED);
        assertNotNull(pCrashed);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, pCrashed.state);
        assertEquals("Error", pCrashed.subtitle);

        // CRASH_LOOP -> Inactive with Error
        PocketfinQuickSettingsTileService.TilePresentation pLoop =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.CRASH_LOOP);
        assertNotNull(pLoop);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, pLoop.state);
        assertEquals("Error", pLoop.subtitle);
    }

    @Test
    public void testComputePresentationUninitializedAndNull() {
        PocketfinQuickSettingsTileService.TilePresentation pUninit =
                PocketfinQuickSettingsTileService.computePresentation(JellyfinController.State.UNINITIALIZED);
        assertNotNull(pUninit);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, pUninit.state);
        assertEquals("Stopped", pUninit.subtitle);

        PocketfinQuickSettingsTileService.TilePresentation pNull =
                PocketfinQuickSettingsTileService.computePresentation(null);
        assertNotNull(pNull);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, pNull.state);
        assertEquals("Stopped", pNull.subtitle);
    }

    // -- 2. User Interaction & Action Resolution Tests -------------------------

    @Test
    public void testResolveActionWhenStoppedStartsServer() {
        PocketfinQuickSettingsTileService.DesiredAction action =
                PocketfinQuickSettingsTileService.resolveNextAction(JellyfinController.State.STOPPED);
        assertEquals(PocketfinQuickSettingsTileService.DesiredAction.START, action);
    }

    @Test
    public void testResolveActionWhenRunningStopsServer() {
        PocketfinQuickSettingsTileService.DesiredAction action =
                PocketfinQuickSettingsTileService.resolveNextAction(JellyfinController.State.RUNNING);
        assertEquals(PocketfinQuickSettingsTileService.DesiredAction.STOP, action);
    }

    @Test
    public void testResolveActionWhenStartingDoesNotTriggerDuplicate() {
        PocketfinQuickSettingsTileService.DesiredAction action =
                PocketfinQuickSettingsTileService.resolveNextAction(JellyfinController.State.STARTING);
        assertEquals(PocketfinQuickSettingsTileService.DesiredAction.NONE, action);
    }

    @Test
    public void testResolveActionWhenStoppingDoesNotTriggerDuplicate() {
        PocketfinQuickSettingsTileService.DesiredAction action =
                PocketfinQuickSettingsTileService.resolveNextAction(JellyfinController.State.STOPPING);
        assertEquals(PocketfinQuickSettingsTileService.DesiredAction.NONE, action);
    }

    @Test
    public void testResolveActionWhenFailedOrCrashedRequestsRestart() {
        assertEquals(PocketfinQuickSettingsTileService.DesiredAction.START,
                PocketfinQuickSettingsTileService.resolveNextAction(JellyfinController.State.FAILED));
        assertEquals(PocketfinQuickSettingsTileService.DesiredAction.START,
                PocketfinQuickSettingsTileService.resolveNextAction(JellyfinController.State.CRASHED));
        assertEquals(PocketfinQuickSettingsTileService.DesiredAction.START,
                PocketfinQuickSettingsTileService.resolveNextAction(JellyfinController.State.CRASH_LOOP));
    }

    // -- 3. Debounce & Concurrency Guard Tests ---------------------------------

    @Test
    public void testClickDebouncePreventsRapidDuplicateTaps() {
        long t0 = 100000L;
        // First click at t0: allowed
        assertTrue(PocketfinQuickSettingsTileService.isClickAllowed(t0, 0L));

        // Rapid second click 150ms later: blocked
        assertFalse(PocketfinQuickSettingsTileService.isClickAllowed(t0 + 150L, t0));

        // Rapid third click 999ms later: blocked (< 1000ms threshold)
        assertFalse(PocketfinQuickSettingsTileService.isClickAllowed(t0 + 999L, t0));

        // Fourth click 1001ms later: allowed (>= 1000ms threshold)
        assertTrue(PocketfinQuickSettingsTileService.isClickAllowed(t0 + 1001L, t0));
    }

    // -- 4. State Synchronization & Crash Recovery -----------------------------

    @Test
    public void testServerListenerTracksLifecycleAndCrashRecovery() {
        AtomicReference<PocketfinQuickSettingsTileService.TilePresentation> currentTile = new AtomicReference<>();
        AtomicBoolean wasNotified = new AtomicBoolean(false);

        JellyfinController.Listener listener = state -> {
            wasNotified.set(true);
            currentTile.set(PocketfinQuickSettingsTileService.computePresentation(state));
        };

        // 1. Initial State: Stopped
        listener.onServerChanged(JellyfinController.State.STOPPED);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, currentTile.get().state);
        assertEquals("Stopped", currentTile.get().subtitle);

        // 2. User tapped start -> State transitions to STARTING
        listener.onServerChanged(JellyfinController.State.STARTING);
        assertEquals(PocketfinQuickSettingsTileService.STATE_UNAVAILABLE, currentTile.get().state);
        assertEquals("Starting...", currentTile.get().subtitle);

        // 3. Server becomes healthy -> State transitions to RUNNING
        listener.onServerChanged(JellyfinController.State.RUNNING);
        assertEquals(PocketfinQuickSettingsTileService.STATE_ACTIVE, currentTile.get().state);
        assertEquals("Running", currentTile.get().subtitle);

        // 4. Server experiences unexpected process termination -> State transitions to CRASHED
        listener.onServerChanged(JellyfinController.State.CRASHED);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, currentTile.get().state);
        assertEquals("Error", currentTile.get().subtitle);

        // 5. User taps tile to restart -> transitions back to STARTING -> RUNNING
        listener.onServerChanged(JellyfinController.State.STARTING);
        assertEquals(PocketfinQuickSettingsTileService.STATE_UNAVAILABLE, currentTile.get().state);
        listener.onServerChanged(JellyfinController.State.RUNNING);
        assertEquals(PocketfinQuickSettingsTileService.STATE_ACTIVE, currentTile.get().state);

        // 6. User gracefully stops -> STOPPING -> STOPPED
        listener.onServerChanged(JellyfinController.State.STOPPING);
        assertEquals(PocketfinQuickSettingsTileService.STATE_UNAVAILABLE, currentTile.get().state);
        listener.onServerChanged(JellyfinController.State.STOPPED);
        assertEquals(PocketfinQuickSettingsTileService.STATE_INACTIVE, currentTile.get().state);
    }
}
