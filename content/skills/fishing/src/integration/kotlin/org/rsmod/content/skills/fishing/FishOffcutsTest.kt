package org.rsmod.content.skills.fishing

import dev.openrune.ServerCacheManager
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.player.interact.HeldUInteractions
import org.rsmod.api.player.protect.clearPendingAction
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.skills.fishing.scripts.FishOffcutsScript
import org.rsmod.content.skills.fishing.scripts.Fishing
import org.rsmod.game.inv.InvObj
import org.rsmod.game.stat.PlayerStatMap

@Execution(ExecutionMode.SAME_THREAD)
class FishOffcutsTest {
    @Test
    fun GameTestState.`a trout frees room for offcuts in a full inventory`() =
        runGameTest(FishOffcutsScript::class) {
            fillInventory()
            val before = player.inv.objs.toList()
            val xp = player.statMap.getFineXP(COOKING)

            cutTrout()
            assertMessageSent("You cut the fish into offcuts.")
            client.clearOutgoing()
            cutTrout()

            assertEquals(before.toMutableList().apply { this[1] = InvObj(OFFCUTS, 1) }, player.inv.objs.toList())
            assertEquals(PlayerStatMap.toFineXP(2.0).toInt(), player.statMap.getFineXP(COOKING) - xp)
            assertNoMessageSent()
        }

    @Test
    fun GameTestState.`a full offcut stack leaves trout and experience unchanged`() =
        runGameTest(FishOffcutsScript::class) {
            fillInventory()
            player.inv[2] = InvObj(OFFCUTS, Int.MAX_VALUE)
            val before = player.inv.objs.toList()
            val xp = player.statMap.getFineXP(COOKING)

            cutTrout()

            assertEquals(before, player.inv.objs.toList())
            assertEquals(xp, player.statMap.getFineXP(COOKING))
            assertMessageSent("You don't have enough inventory space to do that.")
            assertMessageNotSent("You cut the fish into offcuts.")
        }

    @Test
    fun GameTestState.`cutting repeats every three ticks and re-use does not speed it up`() =
        runGameTest(FishOffcutsScript::class) {
            player.clearInv()
            player.inv[0] = InvObj(KNIFE, 1)
            for (slot in 1..3) player.inv[slot] = InvObj(TROUT, 1)

            cutTrout()
            assertEquals(2, player.inv.count(TROUT))
            advance(1)
            cutTrout()
            // The first `advance` runs the tick of the use, so tick 3 after it is the fourth.
            advance(2)
            assertEquals(2, player.inv.count(TROUT))
            advance(1)
            assertEquals(1, player.inv.count(TROUT))
            advance(2)
            assertEquals(1, player.inv.count(TROUT))
            advance(1)
            assertEquals(0, player.inv.count(TROUT))
            assertEquals(3, player.inv.count(OFFCUTS))
        }

    @Test
    fun GameTestState.`interrupting or losing the knife stops the cycle`() =
        runGameTest(FishOffcutsScript::class) {
            player.clearInv()
            player.inv[0] = InvObj(KNIFE, 1)
            for (slot in 1..3) player.inv[slot] = InvObj(TROUT, 1)

            cutTrout()
            player.clearPendingAction(eventBus)
            advance(6)
            assertEquals(2, player.inv.count(TROUT))

            cutTrout()
            player.inv[0] = null
            advance(6)
            assertEquals(1, player.inv.count(TROUT))
        }

    @Test
    fun GameTestState.`the fletching knife also repeats the cut`() =
        runGameTest(FishOffcutsScript::class) {
            player.clearInv()
            player.inv[0] = InvObj(FLETCHING_KNIFE, 1)
            for (slot in 1..2) player.inv[slot] = InvObj(TROUT, 1)

            cutTrout(FLETCHING_KNIFE)
            advance(4)

            assertEquals(0, player.inv.count(TROUT))
        }

    @Test
    fun GameTestState.`cutting leaves a longer action delay alone`() =
        runGameTest(FishOffcutsScript::class) {
            startCycle(fish = 2)
            assertEquals(-1, player.actionDelay)
            val stunned = player.currentMapClock + 20
            player.actionDelay = stunned

            advance(4)

            assertEquals(0, player.inv.count(TROUT))
            assertEquals(stunned, player.actionDelay)
        }

    @Test
    fun GameTestState.`a due cut does nothing on death and does not resume`() =
        runGameTest(FishOffcutsScript::class) {
            startCycle(fish = 3)
            val xp = player.statMap.getFineXP(COOKING)

            player.setCurrentLevel("stat.hitpoints", 0)
            advance(4)
            player.setCurrentLevel("stat.hitpoints", 10)
            advance(6)

            assertEquals(2, player.inv.count(TROUT))
            assertEquals(1, player.inv.count(OFFCUTS))
            assertEquals(xp, player.statMap.getFineXP(COOKING))
        }

    @Test
    fun GameTestState.`a due cut does nothing on logout and does not resume`() =
        runGameTest(FishOffcutsScript::class) {
            startCycle(fish = 3)
            val xp = player.statMap.getFineXP(COOKING)

            player.pendingLogout = true
            advance(4)
            player.pendingLogout = false
            advance(6)

            assertEquals(2, player.inv.count(TROUT))
            assertEquals(1, player.inv.count(OFFCUTS))
            assertEquals(xp, player.statMap.getFineXP(COOKING))
        }

    @Test
    fun GameTestState.`a due cut does nothing on the tick of a forced disconnect`() =
        runGameTest(FishOffcutsScript::class) {
            startCycle(fish = 3)
            val xp = player.statMap.getFineXP(COOKING)

            advance(3)
            player.forceDisconnect = true
            advance(1)

            assertEquals(2, player.inv.count(TROUT))
            assertEquals(1, player.inv.count(OFFCUTS))
            assertEquals(xp, player.statMap.getFineXP(COOKING))
        }

    @Test
    fun GameTestState.`a repeat into a full offcut stack keeps the fish and stops`() =
        runGameTest(FishOffcutsScript::class) {
            startCycle(fish = 3, offcuts = Int.MAX_VALUE - 1)
            val xp = player.statMap.getFineXP(COOKING)
            client.clearOutgoing()

            advance(4)

            assertMessageSent("You don't have enough inventory space to do that.")
            assertEquals(2, player.inv.count(TROUT))
            assertEquals(Int.MAX_VALUE, player.inv.count(OFFCUTS))
            assertEquals(xp, player.statMap.getFineXP(COOKING))
            player.inv[4] = null
            advance(6)
            assertEquals(2, player.inv.count(TROUT))
        }

    @Test
    fun GameTestState.`barbarian fishing spends normal offcuts before ordinary bait`() =
        runGameTest(Fishing::class) {
            player.clearInv()
            player.setBaseLevel("stat.fishing", 48)
            player.setCurrentLevel("stat.fishing", 48)
            player.setCurrentLevel("stat.agility", 15)
            player.setCurrentLevel("stat.strength", 15)
            player.inv[0] = InvObj("obj.brut_fishing_rod", 1)
            player.inv[1] = InvObj(OFFCUTS, 1)
            player.inv[2] = InvObj("obj.fishing_bait", 1)
            val tile = player.coords.translateZ(1)
            allocZoneCollision(tile)
            val type = checkNotNull(ServerCacheManager.getNpc("npc.0_39_54_brut_fishing_spot"))
            val spot = spawnNpc(tile, type)
            random.next = 0

            player.opNpc1(spot)
            advanceUntil({ player.inv.count("obj.brut_spawning_trout") == 1 }, timeoutTicks = 12)

            assertEquals(0, player.inv.count(OFFCUTS))
            assertEquals(1, player.inv.count("obj.fishing_bait"))
        }

    private fun GameTestScope.startCycle(fish: Int, offcuts: Int = 0) {
        player.clearInv()
        player.inv[0] = InvObj(KNIFE, 1)
        for (slot in 1..fish) player.inv[slot] = InvObj(TROUT, 1)
        if (offcuts > 0) player.inv[4] = InvObj(OFFCUTS, offcuts)
        cutTrout()
    }

    private fun GameTestScope.fillInventory() {
        player.clearInv()
        player.xpRate = 1.0
        player.inv[0] = InvObj(KNIFE, 1)
        player.inv[1] = InvObj(TROUT, 1)
        for (slot in 2 until player.inv.size) player.inv[slot] = InvObj("obj.bones", 1)
    }

    private fun GameTestScope.cutTrout(knifeName: String = KNIFE) {
        val knife = checkNotNull(ServerCacheManager.getItem(knifeName))
        val trout = checkNotNull(ServerCacheManager.getItem(TROUT))
        // Slot 1 once the trout is gone, to replay a stale click.
        val troutSlot = player.inv.indexOfFirst { it?.id == trout.id }.takeIf { it >= 0 } ?: 1
        // The harness clock reads -1 until the first tick; a live player never sees that.
        if (player.currentMapClock < 0) advance(1)
        // Mirrors `HeldUOpScript`, which drops any pending action before the use.
        player.clearPendingAction(eventBus)
        player.withProtectedAccess {
            HeldUInteractions(eventBus).interact(this, inv, knife, 0, trout, troutSlot)
        }
    }

    private companion object {
        const val COOKING = "stat.cooking"
        const val KNIFE = "obj.knife"
        const val FLETCHING_KNIFE = "obj.fletching_knife"
        const val TROUT = "obj.raw_trout"
        const val OFFCUTS = "obj.brut_fish_cuts"
    }
}
