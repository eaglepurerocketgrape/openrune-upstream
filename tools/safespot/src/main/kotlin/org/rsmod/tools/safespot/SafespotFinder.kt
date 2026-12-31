package org.rsmod.tools.safespot

import org.rsmod.api.route.StepFactory
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.LineValidator
import org.rsmod.routefinder.RouteFinding
import org.rsmod.routefinder.StepValidator
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.collision.CollisionStrategy
import org.rsmod.routefinder.reach.ReachStrategy
import kotlin.math.abs
import kotlin.math.max

data class Tile(val x: Int, val z: Int)

/**
 * [stuckAt] is where a chase from the spawn tile ends when the NPC never reaches melee (null when
 * it does). [engageable]: the player can shoot the NPC standing there.
 */
data class NpcVerdict(
    val npc: Tile,
    val los: Boolean,
    val distance: Int,
    val reachesMelee: Boolean,
    val stuckAt: Tile?,
    val engageable: Boolean,
) {
    fun inRange(range: Int) = los && distance <= range
}

data class Candidate(
    val player: Tile,
    val npcs: List<NpcVerdict>,
    val covered: List<Tile>,
    val safe: Boolean,
) {
    val engaged: List<Tile>
        get() = npcs.filter { it.engageable }.map { it.npc }
}

/**
 * Safespot search on top of engine routefinder classes only: [LineValidator] for sight,
 * [StepFactory]/[RouteFinding.naiveDestination] for the NPC chase step (the same calls
 * `NpcMovementProcessor` makes) and [ReachStrategy.reachExclusiveRectangle] for NPC melee reach
 * (the same check `BoundValidator.touches` makes).
 */
class SafespotFinder(private val flags: CollisionFlagMap) {
    private val lines = LineValidator(flags)
    private val steps = StepFactory(flags)
    private val walker = StepValidator(flags)

    /** Tiles the player can walk to from [entrance], staying inside [walkBox]. */
    fun reachable(plane: Int, entrance: Tile, walkBox: Box): Set<Tile> {
        val seen = HashSet<Tile>()
        val queue = ArrayDeque<Tile>()
        seen += entrance
        queue += entrance
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            for (dx in -1..1) for (dz in -1..1) {
                if (dx == 0 && dz == 0) continue
                val next = Tile(cur.x + dx, cur.z + dz)
                if (!walkBox.contains(next) || next in seen) continue
                if (walker.canTravel(plane, cur.x, cur.z, dx, dz)) {
                    seen += next
                    queue += next
                }
            }
        }
        return seen
    }

    /**
     * Follows the server's NPC chase: each tick the NPC aims at `naiveDestination` next to the
     * (stationary) player and takes one greedy `StepFactory.validated` step. Chase is
     * deterministic, so a revisited tile or a null step means the NPC is stuck for good.
     */
    fun npcReachesMelee(plane: Int, start: Tile, size: Int, player: Tile): Boolean =
        chase(plane, start, size, player) == null

    /** Null when the NPC reaches melee; otherwise the tile where the chase ends. */
    fun chase(plane: Int, start: Tile, size: Int, player: Tile): Tile? {
        var cur = CoordGrid(start.x, start.z, plane)
        val seen = HashSet<CoordGrid>()
        while (seen.add(cur)) {
            if (overlaps(cur, size, player) || touches(plane, cur, size, player)) return null
            val aim =
                RouteFinding.naiveDestination(cur.x, cur.z, size, size, player.x, player.z, 1, 1)
            val dest = CoordGrid(aim.x, aim.z, plane)
            if (dest == cur) break
            val next = steps.validated(cur, dest, size, 0, CollisionStrategy.Normal)
            if (next == CoordGrid.NULL) break
            cur = next
        }
        return Tile(cur.x, cur.z)
    }

    private fun sees(plane: Int, player: Tile, npc: Tile, size: Int, range: Int) =
        lines.hasLineOfSight(plane, player.x, player.z, npc.x, npc.z, 1, 1, size, size) &&
            distance(player, npc, size) <= range

    /** Tiles an NPC spawned on [spawn] can wander to: walkable within [radius] of the spawn. */
    fun wanderArea(plane: Int, spawn: Tile, size: Int, radius: Int): Set<Tile> {
        val seen = hashSetOf(spawn)
        val queue = ArrayDeque(listOf(spawn))
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            for (dx in -1..1) for (dz in -1..1) {
                val next = Tile(cur.x + dx, cur.z + dz)
                if ((dx == 0 && dz == 0) || max(abs(next.x - spawn.x), abs(next.z - spawn.z)) > radius) continue
                if (next !in seen && walker.canTravel(plane, cur.x, cur.z, dx, dz, size)) {
                    seen += next
                    queue += next
                }
            }
        }
        return seen
    }

    /**
     * [wander] maps each spawn tile to every tile its NPC may stand on when it spots the player
     * (just the spawn tile when the NPC does not wander). Sight and range use the spawn tile; the
     * NPC counts as able to reach the player when any of those tiles leads to melee.
     */
    fun evaluate(
        plane: Int,
        player: Tile,
        wander: Map<Tile, Set<Tile>>,
        size: Int,
        range: Int,
    ): Candidate {
        val verdicts =
            wander.map { (npc, starts) ->
                val los =
                    lines.hasLineOfSight(plane, player.x, player.z, npc.x, npc.z, 1, 1, size, size)
                val stuck = chase(plane, npc, size, player)
                NpcVerdict(
                    npc,
                    los,
                    distance(player, npc, size),
                    starts.any { npcReachesMelee(plane, it, size, player) },
                    stuck,
                    stuck != null && sees(plane, player, stuck, size, range),
                )
            }
        val covered = verdicts.filter { it.inRange(range) }.map { it.npc }
        val safe = covered.isNotEmpty() && verdicts.none { it.reachesMelee }
        return Candidate(player, verdicts, covered, safe)
    }

    private fun touches(plane: Int, npc: CoordGrid, size: Int, player: Tile) =
        ReachStrategy.reachExclusiveRectangle(
            flags, plane, npc.x, npc.z, player.x, player.z, size, 1, 1,
        )

    private fun overlaps(npc: CoordGrid, size: Int, p: Tile) =
        p.x in npc.x until npc.x + size && p.z in npc.z until npc.z + size

    /** Chebyshev distance from the player tile to the NPC's size x size footprint. */
    private fun distance(p: Tile, npc: Tile, size: Int): Int {
        val dx = max(0, max(npc.x - p.x, p.x - (npc.x + size - 1)))
        val dz = max(0, max(npc.z - p.z, p.z - (npc.z + size - 1)))
        return max(abs(dx), abs(dz))
    }
}

data class Box(val x0: Int, val z0: Int, val x1: Int, val z1: Int) {
    fun contains(t: Tile) = t.x in x0..x1 && t.z in z0..z1

    fun tiles() = (x0..x1).flatMap { x -> (z0..z1).map { z -> Tile(x, z) } }

    fun pad(n: Int) = Box(x0 - n, z0 - n, x1 + n, z1 + n)
}
