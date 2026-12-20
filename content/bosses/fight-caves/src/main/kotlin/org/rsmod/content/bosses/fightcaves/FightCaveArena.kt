package org.rsmod.content.bosses.fightcaves

import org.rsmod.map.CoordGrid

internal object FightCaveArena {
    const val REGION = 9551

    // UNVERIFIED: exact safe-death landing beside the entrance.
    val OUTSIDE = CoordGrid(2438, 5168, 0)
    val START = CoordGrid(2411, 5114, 0)
    val RESUME = CoordGrid(2400, 5088, 0)
    val QUICK_EXIT = CoordGrid(2438, 5171, 0)
    val WIN_EXIT = CoordGrid(2437, 5169, 0)

    private val NORTH_WEST = CoordGrid(2378, 5106, 0)
    private val CENTRE = CoordGrid(2398, 5086, 0)
    private val SOUTH_EAST = CoordGrid(2418, 5081, 0)
    private val SOUTH_WEST = CoordGrid(2378, 5071, 0)
    private val SOUTH = CoordGrid(2403, 5071, 0)

    val SPAWN_POINTS = listOf(NORTH_WEST, CENTRE, SOUTH_EAST, SOUTH_WEST, SOUTH)

    private val spawnCycle =
        listOf(
            SOUTH_EAST, SOUTH_WEST, CENTRE, NORTH_WEST, SOUTH_WEST,
            SOUTH_EAST, SOUTH, NORTH_WEST, CENTRE, SOUTH_EAST,
            SOUTH_WEST, SOUTH, NORTH_WEST, CENTRE, SOUTH,
        )

    private val minuteRotations = intArrayOf(4, 2, 9, 11, 13, 1, 6, 15, 10, 8, 5, 3, 12, 14, 7, 4)
    private val rotationStarts = intArrayOf(2, 13, 8, 12, 7, 3, 6, 6, 14, 5, 0, 9, 1, 10, 4)

    fun rotationAt(epochMinute: Long): Int = minuteRotations[(epochMinute % 16).toInt()]

    fun spawnPoint(wave: Int, rotation: Int, index: Int): CoordGrid {
        val start = if (rotation == 7 && wave >= 4) 11 else rotationStarts[rotation - 1]
        return spawnCycle[(start + wave - 1 + index) % spawnCycle.size]
    }

    fun healerSpawnPoints(jadSpawn: CoordGrid): List<CoordGrid> =
        SPAWN_POINTS.filter { it != jadSpawn }.map { point ->
            point.translate(jadSpawn.x.compareTo(point.x), jadSpawn.z.compareTo(point.z))
        }
}
