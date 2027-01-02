package org.rsmod.content.areas.zeah.locs

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import net.rsprot.protocol.game.incoming.misc.user.CloseModal
import net.rsprot.protocol.game.incoming.resumed.ResumePauseButton
import net.rsprot.protocol.util.CombinedId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.death.NpcDeathDropHook
import org.rsmod.api.death.NpcDropReceiveHook
import org.rsmod.api.droptable.toml.DropTableTomlResolver
import org.rsmod.api.net.rsprot.handlers.CloseModalHandler
import org.rsmod.api.net.rsprot.handlers.ResumePauseButtonHandler
import org.rsmod.api.player.queueDeath
import org.rsmod.api.registry.obj.ObjRegistry
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.drops.toml.ContentDropTableTomlResolver
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class GrubbyChestTest {
    @Test
    fun GameTestState.`cancel keeps the key and confirmation spends it only once`() =
        withChest { chest, ground ->
            player.fillInv(InvObj("obj.logs"))
            player.inv[0] = InvObj(KEY)
            val before = player.inv.objs.toList()

            openWarning(chest)
            assertEquals(before, player.inv.objs.toList())
            resume(OPTIONS, 3)
            advance()
            assertFalse(player.ui.containsModal("interface.chatmenu"))
            assertEquals(before, player.inv.objs.toList())
            assertEquals(0, player.vars[COUNT])
            assertEquals(0, player.vars[WARNING])
            assertTrue(ground.findAll(player.coords).none())

            openWarning(chest)
            resume(OPTIONS, 1)
            advance(2)
            val drops = ground.findAll(player.coords).sumOf { it.count }
            assertTrue(drops > 0)
            resume(OPTIONS, 1)
            advance()
            assertEquals(drops, ground.findAll(player.coords).sumOf { it.count })
            assertEquals(0, player.inv.count(KEY))
            assertEquals(27, player.inv.count("obj.logs"))
            assertEquals(1, player.vars[COUNT])
            assertEquals(0, player.vars[WARNING])
        }

    @Test
    fun GameTestState.`closing the menu or losing the key cannot give loot or turn off the warning`() =
        withChest { chest, ground ->
            player.fillInv(InvObj("obj.logs"))
            player.inv[0] = InvObj(KEY)

            openWarning(chest)
            CloseModalHandler().handle(player, CloseModal)
            resume(OPTIONS, 2)
            advance()
            assertFalse(player.ui.containsModal("interface.chatmenu"))
            assertEquals(1, player.inv.count(KEY))
            assertEquals(0, player.vars[COUNT])
            assertEquals(0, player.vars[WARNING])
            assertTrue(ground.findAll(player.coords).none())

            openWarning(chest)
            player.inv[0] = null
            resume(OPTIONS, 2)
            assertMessageSent("You don't have a key which can open this chest.")
            assertEquals(27, player.inv.count("obj.logs"))
            assertEquals(0, player.vars[COUNT])
            assertEquals(0, player.vars[WARNING])
            assertTrue(ground.findAll(player.coords).none())
        }

    @Test
    fun GameTestState.`death while the menu is open closes it and leaves the chest unopened`() =
        withChest { chest, ground ->
            player.fillInv(InvObj("obj.logs"))
            player.inv[0] = InvObj(KEY)
            val before = player.inv.objs.toList()

            openWarning(chest)
            player.queueDeath()
            advance(2)
            assertFalse(player.ui.containsModal("interface.chatmenu"))
            resume(OPTIONS, 2)
            advance(2)

            assertEquals(before, player.inv.objs.toList())
            assertEquals(0, player.vars[COUNT])
            assertEquals(0, player.vars[WARNING])
            assertTrue(ground.findAll(player.coords).none())
        }

    @Test
    fun GameTestState.`opting out at ten free slots skips the next full pack warning`() =
        withChest { chest, _ ->
            repeat(18) { player.inv[it] = InvObj("obj.logs") }
            player.inv[0] = InvObj(KEY)

            openWarning(chest)
            resume(OPTIONS, 2)
            advance(2)
            assertEquals(0, player.inv.count(KEY))
            assertEquals(1, player.vars[COUNT])
            assertEquals(1, player.vars[WARNING])

            player.fillInv(InvObj("obj.logs"))
            player.inv[0] = InvObj(KEY)
            player.opLoc1(chest)
            advance(4)
            assertFalse(player.ui.containsModal("interface.chatmenu"))
            assertEquals(0, player.inv.count(KEY))
            assertEquals(2, player.vars[COUNT])
        }

    @Test
    fun GameTestState.`eleven free slots let the chest open without changing the warning preference`() =
        withChest { chest, _ ->
            repeat(17) { player.inv[it] = InvObj("obj.logs") }
            player.inv[0] = InvObj(KEY)

            player.opLoc1(chest)
            advance(4)
            assertFalse(player.ui.containsModal("interface.chatmenu"))
            assertEquals(0, player.inv.count(KEY))
            assertEquals(1, player.vars[COUNT])
            assertEquals(0, player.vars[WARNING])
        }

    private fun GameTestState.withChest(test: GameTestScope.(BoundLocInfo, ObjRegistry) -> Unit) =
        runInjectedGameTest(ObjRegistry::class, LootDependencies, GrubbyChestScript::class) { ground ->
            player.observerUUID = 1L
            player.clearInv()
            player.placeAt(CHEST_TILE.translateZ(-1))
            test(placeMapLoc(CHEST_TILE, "loc.hosdun_grubby_chest"), ground)
        }

    private fun GameTestScope.openWarning(chest: BoundLocInfo) {
        player.opLoc1(chest)
        advanceUntil({ player.ui.containsModal("interface.chatmenu") }, timeoutTicks = 8)
    }

    private fun GameTestScope.resume(component: String, sub: Int) {
        val packed = component.asRSCM(RSCMType.COMPONENT)
        val packet = ResumePauseButton(CombinedId(packed ushr 16, packed and 0xffff), sub)
        ResumePauseButtonHandler().handle(player, packet)
    }

    private object LootDependencies : AbstractModule() {
        override fun configure() {
            bind(DropTableTomlResolver::class.java).to(ContentDropTableTomlResolver::class.java)
            Multibinder.newSetBinder(binder(), NpcDeathDropHook::class.java)
            Multibinder.newSetBinder(binder(), NpcDropReceiveHook::class.java)
        }
    }

    private companion object {
        val CHEST_TILE = CoordGrid(0, 50, 50, 2, 2)
        const val KEY = "obj.hosdun_grubby_key"
        const val COUNT = "varp.kc_grubby_chest"
        const val WARNING = "varbit.hosdun_chest_warning"
        const val OPTIONS = "component.chatmenu:options"
    }
}
