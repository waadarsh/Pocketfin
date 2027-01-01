package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class PowerRulesTest {

    @Test
    public void staysHotUntilWellBelowTheLimit() {
        HeatPolicy policy = new HeatPolicy();
        assertFalse(policy.update(41.9f, 0, 42));
        assertTrue(policy.update(42f, 0, 42));
        assertTrue(policy.update(40.5f, 0, 42));
        assertFalse(policy.update(40f, 0, 42));
    }

    @Test
    public void severeThrottlingCountsAsHot() {
        HeatPolicy policy = new HeatPolicy();
        assertTrue(policy.update(30f, HeatPolicy.SEVERE, 42));
        assertFalse(policy.update(30f, 0, 42));
    }

    @Test
    public void heavyWorkNeedsChargingAndCool() {
        HeatPolicy policy = new HeatPolicy();
        assertTrue(policy.heavyWorkAllowed(true));
        assertFalse(policy.heavyWorkAllowed(false));
        policy.update(45f, 0, 42);
        assertFalse(policy.heavyWorkAllowed(true));
    }

    @Test
    public void keepsOneTemperatureAMinute() {
        HeatPolicy policy = new HeatPolicy();
        policy.record(0, 30f);
        policy.record(30_000, 31f);
        policy.record(60_000, 32f);
        policy.record(120_000, Float.NaN);
        assertEquals(2, policy.samples().size());
        for (int i = 2; i < 300; i++) policy.record(i * 60_000L, 33f);
        assertEquals(HeatPolicy.MAX_SAMPLES, policy.samples().size());
    }

    @Test
    public void readsTasksAndPicksTheHeavyOnes() throws Exception {
        List<JellyfinTasks.Task> tasks = JellyfinTasks.parse(
                "[{\"Id\":\"a\",\"Key\":\"RefreshLibrary\",\"State\":\"Running\"},"
                        + "{\"Id\":\"b\",\"Key\":\"CleanLogFiles\",\"State\":\"Idle\"}]");
        assertEquals(2, tasks.size());
        assertTrue(tasks.get(0).running);
        assertTrue(JellyfinTasks.isHeavy(tasks.get(0).key));
        assertFalse(JellyfinTasks.isHeavy(tasks.get(1).key));
        assertTrue(JellyfinTasks.isHeavy("RefreshTrickplayImages"));
        assertTrue(JellyfinTasks.isHeavy("CPAIntroSkipperDetectIntrosCredits"));
    }

    @Test
    public void signsInOnlyAsAnAdministratorItCanSignInAs() {
        JellyfinAccountManager.JellyfinUser viewer = user("viewer", false, "", false);
        JellyfinAccountManager.JellyfinUser unknown = user("boss", true, "", true);
        JellyfinAccountManager.JellyfinUser known = user("admin", true, "secret", true);
        assertNull(JellyfinTasks.signInUser(Arrays.asList(viewer, unknown)));
        assertEquals("admin", JellyfinTasks.signInUser(Arrays.asList(viewer, unknown, known)).username);
    }

    private static JellyfinAccountManager.JellyfinUser user(String name, boolean hasPassword, String known,
            boolean admin) {
        return new JellyfinAccountManager.JellyfinUser(name, name, hasPassword, "", known, admin, null, null, 0);
    }
}
