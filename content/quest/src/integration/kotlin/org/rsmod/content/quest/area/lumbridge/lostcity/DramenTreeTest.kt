package org.rsmod.content.quest.area.lumbridge.lostcity

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.death.NpcDeathDropHook
import org.rsmod.api.death.NpcDeathKillHook
import org.rsmod.api.death.plugin.NpcKilledEventHook
import org.rsmod.api.hit.plugin.NpcHitScript
import org.rsmod.api.player.events.NpcKilledEvent
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.DRAMEN_BRANCH
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.PROGRESS
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_BRANCH_CUT
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_MET_SHAMUS
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_SPIRIT_DEFEATED
import org.rsmod.game.hit.HitType
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class DramenTreeTest {
    @Test
    fun GameTestState.`a cancelled cut or failed inventory delivery leaves the first branch uncredited`() =
        runEncounterTest {
            val tree = setUpTree(STAGE_SPIRIT_DEFEATED)
            val axe = player.inv[0]

            startCut(tree)
            for (slot in 1 until player.inv.size) player.inv[slot] = InvObj("obj.bones")
            advance(3)
            assertBranchState(0, STAGE_SPIRIT_DEFEATED)

            player.inv[1] = null
            startCut(tree)
            player.inv[0] = null
            advance(3)
            assertBranchState(0, STAGE_SPIRIT_DEFEATED)

            player.inv[0] = axe
            startCut(tree)
            player.setCurrentLevel("stat.woodcutting", 35)
            advance(3)
            assertBranchState(0, STAGE_SPIRIT_DEFEATED)

            player.setCurrentLevel("stat.woodcutting", 36)
            startCut(tree)
            val away = STAND.translate(-2, 0)
            player.moveGameClick(away)
            advanceUntil({ player.coords == away }, timeoutTicks = 5)
            assertBranchState(0, STAGE_SPIRIT_DEFEATED)

            player.placeAt(STAND)
            startCut(tree)
            advance(3)
            assertBranchState(1, STAGE_BRANCH_CUT)

            player.inv[2] = null
            startCut(tree)
            advance(3)
            assertBranchState(2, STAGE_BRANCH_CUT)
        }

    @Test
    fun GameTestState.`a contributing summoner gets progress while busy after a helper lands the kill`() =
        runEncounterTest { objects ->
            val tree = setUpTree(STAGE_MET_SHAMUS)
            val helper = registerPlayer(STAND.translate(-1, 0))
            val kills = mutableListOf<NpcKilledEvent>()
            eventBus.subscribeUnbound(NpcKilledEvent::class.java) { kills += this }

            player.opLoc1(tree)
            val spawn = TREE.translate(0, 3)
            advanceUntil({ npcRepo.findAll(spawn).any { it.isType(SPIRIT) } }, timeoutTicks = 5)
            val spirit = npcRepo.findAll(spawn).single { it.isType(SPIRIT) }
            spirit.queueHit(player, 1, HitType.Melee, 1)
            advanceUntil({ spirit.hitpoints == spirit.baseHitpointsLvl - 1 }, timeoutTicks = 5)
            assertBranchState(0, STAGE_MET_SHAMUS)

            player.withProtectedAccess { delay(20) }
            spirit.queueHit(helper, 1, HitType.Melee, spirit.hitpoints)
            advanceUntil({ !spirit.isSlotAssigned }, timeoutTicks = 10)
            assertTrue(player.isDelayed)
            assertBranchState(0, STAGE_SPIRIT_DEFEATED)
            assertEquals(helper, kills.single { it.isHero }.player)
            assertEquals(1, kills.single { it.player === player }.damage)
            assertTrue(objects.findAll(spirit.coords).none())
        }

    private fun GameTestState.runEncounterTest(body: GameTestScope.(ObjRepository) -> Unit) =
        runInjectedGameTest(ObjRepository::class, DeathHooks(), DramenTree::class, NpcHitScript::class) {
            body(it)
        }

    private fun GameTestScope.setUpTree(stage: Int): BoundLocInfo {
        player.placeAt(STAND)
        allocZoneCollision(TREE.translate(0, 3))
        player.setCurrentLevel("stat.woodcutting", 36)
        player.setVarBit(PROGRESS, stage)
        player.inv[0] = InvObj("obj.bronze_axe")
        return placeMapLoc(TREE, "loc.dramentree")
    }

    private fun GameTestScope.startCut(tree: BoundLocInfo) {
        player.opLoc1(tree)
        advanceUntil({ player.weakQueueList.isNotEmpty }, timeoutTicks = 5)
    }

    private fun GameTestScope.assertBranchState(branches: Int, stage: Int) {
        assertEquals(branches, player.inv.count(DRAMEN_BRANCH))
        assertEquals(stage, player.vars[PROGRESS])
    }

    private class DeathHooks : AbstractModule() {
        override fun configure() {
            Multibinder.newSetBinder(binder(), NpcDeathDropHook::class.java)
            Multibinder.newSetBinder(binder(), NpcDeathKillHook::class.java)
                .addBinding().to(NpcKilledEventHook::class.java)
        }
    }

    private companion object {
        val TREE = CoordGrid(2860, 9734)
        val STAND = TREE.translate(-1, 0)
        const val SPIRIT = "npc.tree_spirit"
    }
}
