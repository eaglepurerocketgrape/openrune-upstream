package org.rsmod.content.other.special.attacks.melee

import dev.openrune.definition.EntityOpsBuilder
import dev.openrune.types.NpcServerType
import dev.openrune.util.BlockWalk
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.NpcAttackValidateResult
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.registry.npc.NpcRegistry
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.events.EventBus
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.NpcList
import org.rsmod.game.entity.Player
import org.rsmod.game.interact.InteractionOp
import org.rsmod.game.map.CardinalDirection
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap

class HalberdSpecialAttackTest {
    private val npcs = NpcList()
    private val repo = NpcRepository(MapClock(), NpcRegistry(npcs, CollisionFlagMap(), EventBus()), npcs)
    private val anchor = CoordGrid(3200, 3200)
    private val attackableType = NpcServerType(
        id = 1,
        actions = EntityOpsBuilder().op(InteractionOp.Op2.slot - 1, "Attack").build(),
        blockWalk = BlockWalk.None,
    )
    private val player = Player()
    private val access = mockk<ProtectedAccess> {
        every { player } returns this@HalberdSpecialAttackTest.player
        every { npcVisType(any()) } answers { firstArg<Npc>().visType }
    }

    @ParameterizedTest
    @EnumSource(CardinalDirection::class)
    fun `sweeps a perpendicular line across zone borders`(direction: CardinalDirection) {
        val primary = spawn(anchor)
        val stacked = spawn(anchor)
        val west = spawn(anchor.translateX(-1))
        val east = spawn(anchor.translateX(1))
        val south = spawn(anchor.translateZ(-1))
        val north = spawn(anchor.translateZ(1))
        spawn(anchor.translate(1, 1))
        spawn(anchor.translateX(2))
        spawn(anchor.translateZ(2))
        spawn(anchor.translateLevel(1))

        val expected = when (direction) {
            CardinalDirection.North, CardinalDirection.South -> setOf(stacked, west, east)
            CardinalDirection.East, CardinalDirection.West -> setOf(stacked, south, north)
        }
        val selected = access.sweepSecondaryTargets(repo, primary, direction, emptySet()).toList()

        assertEquals(expected, selected.toSet())
        assertEquals(expected.size, selected.size)
    }

    @Test
    fun `caps the sweep at nine secondary targets even on one tile`() {
        val primary = spawn(anchor)
        repeat(12) { spawn(anchor) }

        val selected = access.sweepSecondaryTargets(repo, primary, CardinalDirection.North, emptySet())
            .toSet()

        assertEquals(9, selected.size)
        assertFalse(primary in selected)
    }

    @Test
    fun `denied NPCs and NPCs with no visible attack op do not use a target slot`() {
        val primary = spawn(anchor)
        val denied = spawn(anchor)
        val noAttackOp = spawn(anchor)
        every { access.npcVisType(noAttackOp) } returns NpcServerType(id = 2)
        val allowed = List(9) { spawn(anchor) }
        val hooks = setOf(
            NpcAttackValidateHook { _, _ -> NpcAttackValidateResult.BypassSingleWayPvnRestriction },
            NpcAttackValidateHook { source, target ->
                if (source === player && target === denied) NpcAttackValidateResult.Deny("Restricted")
                else NpcAttackValidateResult.Pass
            },
        )

        val selected = access.sweepSecondaryTargets(repo, primary, CardinalDirection.North, hooks)
            .toSet()

        assertEquals(allowed.toSet(), selected)
    }

    private fun spawn(coords: CoordGrid): Npc = Npc(attackableType, coords).also {
        repo.add(it, Int.MAX_VALUE)
    }
}
