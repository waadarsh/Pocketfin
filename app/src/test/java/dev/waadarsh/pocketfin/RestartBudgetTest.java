package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class RestartBudgetTest {

    private static final class Memory implements RestartBudget.Store {
        String times = "";

        @Override
        public String read() {
            return times;
        }

        @Override
        public void write(String value) {
            times = value;
        }
    }

    private static final long START = 1_000_000_000L;
    private static final long MINUTE = 60_000L;

    @Test
    public void allowsThreeInTheWindow() {
        RestartBudget budget = new RestartBudget(new Memory());
        assertEquals(1, budget.take(START));
        assertEquals(2, budget.take(START + MINUTE));
        assertEquals(3, budget.take(START + 2 * MINUTE));
        assertEquals(0, budget.take(START + 3 * MINUTE));
        assertEquals(0, budget.take(START + 9 * MINUTE));
    }

    @Test
    public void aRefusalDoesNotPushTheWindowOn() {
        RestartBudget budget = new RestartBudget(new Memory());
        for (int i = 0; i < 3; i++) budget.take(START);
        budget.take(START + 9 * MINUTE);
        assertEquals(1, budget.take(START + RestartBudget.WINDOW_MS));
    }

    @Test
    public void isRememberedByANewProcess() {
        Memory saved = new Memory();
        RestartBudget before = new RestartBudget(saved);
        for (int i = 0; i < 3; i++) before.take(START);
        assertEquals(0, new RestartBudget(saved).take(START + MINUTE));
    }

    @Test
    public void clearingGivesAllBack() {
        RestartBudget budget = new RestartBudget(new Memory());
        for (int i = 0; i < 3; i++) budget.take(START);
        budget.clear();
        assertEquals(1, budget.take(START));
    }

    @Test
    public void ignoresTimesAheadOfTheClockAndDamagedText() {
        Memory saved = new Memory();
        saved.times = (START + 60 * MINUTE) + ",junk,,";
        assertEquals(0, new RestartBudget(saved).used(START));
    }
}
