package org.rsmod.api.obj.plugin

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import net.rsprot.protocol.game.incoming.resumed.ResumePauseButton
import net.rsprot.protocol.util.CombinedId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.net.rsprot.handlers.ResumePauseButtonHandler
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj
import org.rsmod.game.type.getInvObj

class HeldDropWarningTest {
    @Test
    fun GameTestState.`stack value above the int limit opens the warning without dropping`() =
        runGameTest {
            val type = getInvObj(InvObj("obj.naturerune"))
            val stack = InvObj(type, Int.MAX_VALUE / type.cost + 1)
            player.observerUUID = 1L
            player.inv[0] = stack
            player.setVarBit("varbit.option_dropwarning_on", 1)
            player.setVarBit("varbit.option_dropwarning_value", 1)

            player.withProtectedAccess { opHeld5(0) }

            assertTrue(player.ui.containsModal("interface.objectbox"))
            assertEquals(stack, player.inv[0])
        }

    @Test
    fun GameTestState.`confirming a warning leaves a replacement in the slot`() =
        runInjectedGameTest(ObjRepository::class) { repo ->
            openDropWarning(InvObj("obj.jug_unfermented_wine"))
            val replacement = InvObj("obj.jug_wine")
            player.inv[0] = replacement

            resume("component.chatmenu:options", 1)

            assertEquals(replacement, player.inv[0])
            assertTrue(repo.findAll(player.coords).none())
        }

    @Test
    fun GameTestState.`confirming a warning drops a copied stack with the same values`() =
        runInjectedGameTest(ObjRepository::class) { repo ->
            val stack = InvObj("obj.naturerune", count = 2)
            openDropWarning(stack)
            player.inv[0] = InvObj(stack)

            resume("component.chatmenu:options", 1)

            assertNull(player.inv[0])
            val dropped = repo.findAll(player.coords).single()
            assertEquals(stack.id, dropped.type)
            assertEquals(stack.count, dropped.count)
        }

    private fun GameTestScope.openDropWarning(obj: InvObj) {
        player.observerUUID = 1L
        player.inv[0] = obj
        player.setVarBit("varbit.option_dropwarning_on", 1)
        player.setVarBit("varbit.option_dropwarning_value", 0)

        player.withProtectedAccess { opHeld5(0) }
        assertTrue(player.ui.containsModal("interface.objectbox"))
        resume("component.objectbox:universe", 0)
        assertTrue(player.ui.containsModal("interface.chatmenu"))
    }

    private fun GameTestScope.resume(component: String, sub: Int) {
        val packed = component.asRSCM(RSCMType.COMPONENT)
        ResumePauseButtonHandler().handle(
            player,
            ResumePauseButton(CombinedId(packed ushr 16, packed and 0xffff), sub),
        )
    }
}
