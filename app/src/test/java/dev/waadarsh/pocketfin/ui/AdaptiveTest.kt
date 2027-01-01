package dev.waadarsh.pocketfin.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveTest {
    @Test
    fun everyCardGetsAPlaceAndRowsAreEven() {
        assertEquals(listOf(2, 2), rowSizes(4, 2))
        assertEquals(listOf(2, 2), rowSizes(4, 3))
        assertEquals(listOf(3, 2), rowSizes(5, 3))
        assertEquals(listOf(3, 2, 2), rowSizes(7, 3))
        assertEquals(listOf(4), rowSizes(4, 6))
    }

    @Test
    fun aLoneCardTakesTheWholeRowAndNoRoomStillMeansOneColumn() {
        assertEquals(listOf(1), rowSizes(1, 3))
        assertEquals(listOf(1, 1), rowSizes(2, 0))
        assertEquals(emptyList<Int>(), rowSizes(0, 2))
    }
}
