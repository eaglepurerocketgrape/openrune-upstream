package org.rsmod.api.bosses.runtime

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.api.bosses.spec.ImpactRounding

class ImpactTicksTest {
    @Test
    fun `whole-tick flights land on the same tick either way`() {
        // ProjAnim.serverCycles (ImpactRounding.Down) is 1 + endTime / 30.
        for (endTime in listOf(30, 60, 90, 120, 150)) {
            assertEquals(1 + endTime / 30, ceilingImpactTicks(endTime), "endTime=$endTime")
        }
    }

    @Test
    fun `part-tick flights land on the next tick`() {
        assertEquals(3, ceilingImpactTicks(54))
        assertEquals(3, ceilingImpactTicks(31))
        assertEquals(2, ceilingImpactTicks(15))
    }

    @Test
    fun `a flight end impact does not add a server tick`() {
        assertEquals(1, flightEndImpactTicks(0))
        assertEquals(1, flightEndImpactTicks(56))
        assertEquals(2, flightEndImpactTicks(84))
        assertEquals(5, flightEndImpactTicks(164))
    }

    @Test
    fun `flight end hits and world callbacks land together across a tick boundary`() {
        for ((endTime, landingTick) in listOf(59 to 1, 60 to 2, 84 to 2)) {
            val worldDelay = flightEndImpactTicks(endTime)
            val queueDelay = projectileHitQueueDelay(worldDelay, ImpactRounding.FlightEnd)
            assertEquals(landingTick, worldDelay, "world delay for endTime=$endTime")
            assertEquals(landingTick, queueDelay - 1, "player landing tick for endTime=$endTime")
        }
    }

    @Test
    fun `down and up keep their existing hit queue delays`() {
        val endTime = 84
        assertEquals(3, projectileHitQueueDelay(1 + endTime / 30, ImpactRounding.Down))
        assertEquals(4, projectileHitQueueDelay(ceilingImpactTicks(endTime), ImpactRounding.Up))
    }

    @Test
    fun `a projectile never lands before the second tick`() {
        assertEquals(2, ceilingImpactTicks(0))
        assertEquals(2, ceilingImpactTicks(1))
    }
}
