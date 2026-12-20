package org.rsmod.api.bosses.runtime

import org.rsmod.api.bosses.spec.ImpactRounding

internal const val CLIENT_CYCLES_PER_TICK = 30

internal fun ceilingImpactTicks(endTime: Int): Int = maxOf(1, (endTime + 29) / 30) + 1

internal fun flightEndImpactTicks(endTime: Int): Int = maxOf(1, endTime / CLIENT_CYCLES_PER_TICK)

// FlightEnd aligns damage with the world callback, but only the player queue counts launch.
internal fun projectileHitQueueDelay(worldDelay: Int, rounding: ImpactRounding): Int =
    if (rounding == ImpactRounding.FlightEnd) worldDelay + 1 else worldDelay
