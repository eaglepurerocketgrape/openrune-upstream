package org.rsmod.content.quest.area.taverley.witchshouse

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.death.NpcDeathDropHook
import org.rsmod.api.death.NpcDeathKillHook
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.quest.area.taverley.witchshouse.WitchsHouseQuest.Companion.BALL
import org.rsmod.content.quest.area.taverley.witchshouse.WitchsHouseQuest.Companion.DOOR_KEY
import org.rsmod.content.quest.area.taverley.witchshouse.WitchsHouseQuest.Companion.SHED_KEY
import org.rsmod.content.quest.area.taverley.witchshouse.WitchsHouseQuest.Companion.STAGE_DIARY_READ
import org.rsmod.content.quest.area.taverley.witchshouse.WitchsHouseQuest.Companion.STAGE_DIARY_REREAD
import org.rsmod.content.quest.area.taverley.witchshouse.WitchsHouseQuest.Companion.STAGE_DOOR_UNLOCKED
import org.rsmod.content.quest.area.taverley.witchshouse.WitchsHouseQuest.Companion.STAGE_EXPERIMENT_KILLED
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class WitchsHouseGardenTest {
    @Test
    fun GameTestState.`a catch keeps the front key but locks the garden door again`() =
        runGardenTest {
            val door = placeMapLoc(BACK_DOOR, "loc.witchbackdoor", LocShape.WallStraight, LocAngle.North)
            for (stage in listOf(STAGE_DIARY_REREAD, STAGE_DOOR_UNLOCKED)) {
                player.fillInv(InvObj("obj.bones"))
                player.inv[0] = InvObj(DOOR_KEY)
                player.inv[1] = InvObj(SHED_KEY)
                player.setVarBit(PROGRESS, stage)
                player.setVarBit(SHED_UNLOCKED, 1)

                runCatch()

                assertEquals(1, player.inv.count(DOOR_KEY), "stage=$stage")
                assertEquals(0, player.inv.count(SHED_KEY))
                assertEquals(player.inv.size - 2, player.inv.count("obj.bones"))
                assertEquals(STAGE_DIARY_READ, player.vars[PROGRESS])
                assertEquals(0, player.vars[SHED_UNLOCKED])
                player.placeAt(BACK_DOOR.translateZ(1))
                player.opLoc1(door)
                advanceUntil({ player.ui.containsModal("interface.messagebox") }, timeoutTicks = 8)
                assertEquals(BACK_DOOR.translateZ(1), player.coords)
                player.ifClose()
                player.clearPendingAction()
            }
        }

    @Test
    fun GameTestState.`repeated catches take the ball without undoing the experiment kill`() =
        runGardenTest {
            player.inv[0] = InvObj(DOOR_KEY)
            player.inv[1] = InvObj(BALL)
            player.setVarBit(PROGRESS, STAGE_EXPERIMENT_KILLED)

            repeat(2) {
                runCatch()
                assertEquals(1, player.inv.count(DOOR_KEY))
                assertEquals(0, player.inv.count(BALL))
                assertEquals(STAGE_EXPERIMENT_KILLED, player.vars[PROGRESS])
            }
        }

    private fun GameTestState.runGardenTest(body: GameTestScope.() -> Unit) =
        runInjectedGameTest(
            NpcDeath::class,
            DeathHooks(),
            WitchsHouseQuest::class,
            WitchsHouse::class,
            WitchsHouseGarden::class,
        ) {
            allocZoneCollision(EJECTED)
            body()
        }

    private fun GameTestScope.runCatch() {
        player.placeAt(GARDEN)
        player.strongQueue("queue.witchs_house_caught", 1)
        advanceUntil({ player.coords == EJECTED }, timeoutTicks = 8)
    }

    private class DeathHooks : AbstractModule() {
        override fun configure() {
            Multibinder.newSetBinder(binder(), NpcDeathDropHook::class.java)
            Multibinder.newSetBinder(binder(), NpcDeathKillHook::class.java)
        }
    }

    private companion object {
        const val PROGRESS = "varbit.witchs_house_progress"
        const val SHED_UNLOCKED = "varbit.witchs_house_shed_unlocked"
        val BACK_DOOR = CoordGrid(2901, 3465, 0)
        val GARDEN = CoordGrid(2912, 3463, 0)
        val EJECTED = CoordGrid(2926, 3456, 0)
    }
}
