package dev.waadarsh.pocketfin;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SetupStepTest {

    @Test
    public void percentagesMapToTheStageTheBootstrapperIsIn() {
        assertEquals(0, JellyfinBootstrapper.setupStep(0, false));
        assertEquals(0, JellyfinBootstrapper.setupStep(5, false));
        assertEquals(1, JellyfinBootstrapper.setupStep(10, false));
        assertEquals(1, JellyfinBootstrapper.setupStep(88, false));
        assertEquals(2, JellyfinBootstrapper.setupStep(90, false));
        assertEquals(3, JellyfinBootstrapper.setupStep(100, false));
        assertEquals(3, JellyfinBootstrapper.setupStep(0, true));
    }
}
