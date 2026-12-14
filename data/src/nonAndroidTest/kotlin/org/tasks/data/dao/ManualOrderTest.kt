package org.tasks.data.dao

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ManualOrderTest {
    @Test
    fun tiesBecomeConsecutive() = assertEquals(listOf(5L, 6L, 7L), listOf(5L, 5L, 5L).strictlyIncreasing())

    @Test
    fun gapsAreKept() = assertEquals(listOf(0L, 100L, 200L), listOf(0L, 100L, 200L).strictlyIncreasing())

    @Test
    fun onlyAsMuchAsNeededIsBumped() = assertEquals(listOf(5L, 6L, 9L), listOf(5L, 5L, 9L).strictlyIncreasing())

    @Test
    fun keyThatAlreadyFitsIsKept() = assertEquals(150L, slot(current = 150, previous = 100, next = 200))

    @Test
    fun gapGetsTheMidpoint() = assertEquals(150L, slot(current = 500, previous = 100, next = 200))

    @Test
    fun noGapGoesRightAfterPrevious() = assertEquals(101L, slot(current = 500, previous = 100, next = 101))

    @Test
    fun lastGoesAfterPrevious() = assertEquals(101L, slot(current = 50, previous = 100, next = null))

    @Test
    fun firstGoesBeforeNext() = assertEquals(99L, slot(current = 500, previous = null, next = 100))

    @Test
    fun onlyChildHasNoSlot() = assertNull(slot(current = 500, previous = null, next = null))
}
