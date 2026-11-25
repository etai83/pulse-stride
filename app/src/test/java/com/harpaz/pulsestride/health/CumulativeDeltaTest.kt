package com.harpaz.pulsestride.health

import org.junit.Assert.assertEquals
import org.junit.Test

class CumulativeDeltaTest {

    @Test
    fun `first distance sample sets baseline and returns zero delta`() {
        val first = computeCumulativeDelta(previousBaseline = null, currentTotal = 354.0)

        assertEquals(354.0, first.nextBaseline, 1e-6)
        assertEquals(0.0, first.delta, 1e-6)
    }

    @Test
    fun `second larger distance sample returns difference and updates baseline`() {
        val first = computeCumulativeDelta(previousBaseline = null, currentTotal = 354.0)
        val second = computeCumulativeDelta(previousBaseline = first.nextBaseline, currentTotal = 400.5)

        assertEquals(400.5, second.nextBaseline, 1e-6)
        assertEquals(46.5, second.delta, 1e-6)
    }

    @Test
    fun `decreasing distance sample returns zero delta`() {
        val decreased = computeCumulativeDelta(previousBaseline = 400.5, currentTotal = 390.0)

        assertEquals(390.0, decreased.nextBaseline, 1e-6)
        assertEquals(0.0, decreased.delta, 1e-6)
    }

    @Test
    fun `first steps sample sets baseline and returns zero delta`() {
        val first = computeCumulativeDelta(previousBaseline = null, currentTotal = 312L)

        assertEquals(312L, first.nextBaseline)
        assertEquals(0L, first.delta)
    }

    @Test
    fun `second larger steps sample returns difference and decrease returns zero`() {
        val first = computeCumulativeDelta(previousBaseline = null, currentTotal = 312L)
        val second = computeCumulativeDelta(previousBaseline = first.nextBaseline, currentTotal = 340L)
        assertEquals(340L, second.nextBaseline)
        assertEquals(28L, second.delta)

        val decreased = computeCumulativeDelta(previousBaseline = second.nextBaseline, currentTotal = 300L)
        assertEquals(300L, decreased.nextBaseline)
        assertEquals(0L, decreased.delta)
    }
}
