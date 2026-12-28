package org.rsmod.content.minigames.colosseum

import org.rsmod.map.CoordGrid

internal object ColosseumArena {
    const val REGION = 7216

    val LOBBY = CoordGrid(1800, 9508, 0)
    val GRAVE = CoordGrid(1801, 9506, 0)
    val MINIMUS = CoordGrid(1815, 3109, 0)
    val NORTH_GATE = CoordGrid(1824, 3120, 0)
    val SOUTH_GATE = CoordGrid(1823, 3092, 0)
    val SOL = CoordGrid(1823, 3108, 0)

    /** Anchor of the melee warbander; the archer stands one tile south-west, the seer south-east. */
    val WARBAND_ANCHORS =
        listOf(
            CoordGrid(1821, 3107, 0),
            CoordGrid(1823, 3110, 0),
            CoordGrid(1826, 3108, 0),
            CoordGrid(1826, 3107, 0),
            CoordGrid(1825, 3106, 0),
            CoordGrid(1824, 3112, 0),
            CoordGrid(1821, 3109, 0),
        )

    val SPAWN_POINTS =
        listOf(
            CoordGrid(1817, 3106, 0),
            CoordGrid(1827, 3109, 0),
            CoordGrid(1821, 3109, 0),
            CoordGrid(1836, 3109, 0),
            CoordGrid(1825, 3114, 0),
            CoordGrid(1836, 3104, 0),
            CoordGrid(1827, 3103, 0),
            CoordGrid(1832, 3107, 0),
            CoordGrid(1821, 3103, 0),
            CoordGrid(1824, 3099, 0),
            CoordGrid(1822, 3113, 0),
        )

    fun warband(anchor: CoordGrid, index: Int): CoordGrid =
        when (index) {
            0 -> anchor
            1 -> anchor.translate(-1, -1)
            2 -> anchor.translate(1, -1)
            else -> anchor.translate(-2, -1)
        }

    /** The gate closer to [from]; a second spawn at the same gate stands one tile east. */
    fun gate(from: CoordGrid, index: Int): CoordGrid {
        val gate = if (kotlin.math.abs(from.z - NORTH_GATE.z) < kotlin.math.abs(from.z - SOUTH_GATE.z)) NORTH_GATE else SOUTH_GATE
        return gate.translate(index, 0)
    }
}
