package org.rsmod.content.skills.smithing
import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.player.hook.FurnaceSmeltHook
import org.rsmod.api.testing.GameTestState
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest
import org.rsmod.content.quest.manager.QuestRequirementMode
import org.rsmod.content.quest.manager.QuestRequirementPolicy
import org.rsmod.content.quest.manager.QuestRequirements
import org.rsmod.content.skills.smithing.smelting.SmeltingScript
import org.rsmod.game.inv.InvObj
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class CannonballFurnaceTest {
    @Test
    fun GameTestState.`the furnace offers jewellery until the cannonball recipe is unlocked`() =
        runInjectedGameTest(
            CannonBallScript::class,
            FurnaceHooks(),
            SmeltingScript::class,
            CannonBallScript::class,
            DwarfCannonQuest::class,
        ) {
            val previous = QuestRequirements.activePolicy()
            QuestRequirements.install(QuestRequirementPolicy(QuestRequirementMode.RespectProgress))
            try {
                val tile = CoordGrid(0, 50, 50, 34, 31)
                val furnace = placeMapLoc(tile, "loc.furnace")
                player.placeAt(tile.translateZ(-1))
                player.clearInv()
                player.inv[0] = InvObj("obj.gold_bar", 1)
                player.inv[1] = InvObj("obj.steel_bar", 1)
                player.inv[2] = InvObj("obj.ammo_mould", 1)
                player.setVarBit("varbit.dwarf_cannon_progress", DwarfCannonQuest.STAGE_HAVE_MOULD)
                player.opLoc2(furnace)
                advance(8)
                assertModalOpen("interface.crafting_gold")
                assertModalNotOpen("interface.skillmulti")

                player.clearPendingAction()
                player.setVarBit("varbit.dwarf_cannon_progress", DwarfCannonQuest.STAGE_COMPLETE)
                player.opLoc2(furnace)
                advance(8)
                assertModalOpen("interface.skillmulti")
                assertModalNotOpen("interface.crafting_gold")
            } finally {
                QuestRequirements.install(previous)
            }
        }

    private class FurnaceHooks : AbstractModule() {
        override fun configure() {
            Multibinder.newSetBinder(binder(), FurnaceSmeltHook::class.java)
        }
    }
}
