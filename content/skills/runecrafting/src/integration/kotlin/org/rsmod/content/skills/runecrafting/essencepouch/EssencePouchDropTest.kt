package org.rsmod.content.skills.runecrafting.essencepouch

import jakarta.inject.Inject
import org.junit.jupiter.api.Test
import org.rsmod.api.config.Constants
import org.rsmod.api.obj.plugin.ObjTakePlugin
import org.rsmod.api.player.input.ResumePauseButtonInput
import org.rsmod.api.player.interact.ObjInteractions
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.skills.runecrafting.essencepouch.EssencePouch.Tier
import org.rsmod.game.interact.InteractionOp
import org.rsmod.game.inv.InvObj

class EssencePouchDropTest {
    @Test
    fun GameTestState.`a dropped degraded pouch stays empty when taken`() =
        runInjectedGameTest(Deps::class, null, EssencePouchScript::class, ObjTakePlugin::class) { deps ->
            player.fillInv()
            seedPouches()
            assertMediumPouchFull()
            player.setVarBit("varbit.option_dropwarning_on", 0)
            val medium = checkNotNull(player.inv[0])

            repeat(2) { player.withProtectedAccess { opHeld5(0) } }

            assertNull(player.inv[0])
            assertEquals(0, EssencePouch.storedAmount(player, Tier.Medium))
            assertNull(EssencePouch.storedEssenceTypeName(player, Tier.Medium))
            assertEquals(400, player.vars[MEDIUM_DEGRADATION])
            assertSmallPouchUnchanged()
            val dropped = deps.objs.findAll(player.coords).single()
            assertEquals(medium.id, dropped.type)
            assertEquals(1, dropped.count)

            player.inv[0] = InvObj("obj.beer")
            deps.interactions.interact(player, dropped, InteractionOp.Op3)
            advance()
            assertMessageSent(Constants.dm_take_invspace)
            assertEquals(dropped, deps.objs.findAll(player.coords).single())
            assertEquals(0, player.inv.physicalCount(checkNotNull(Tier.Medium.degradedItem)))

            player.inv[0] = null
            deps.interactions.interact(player, dropped, InteractionOp.Op3)
            advance()
            assertEquals(medium, player.inv[0])
            assertNull(deps.objs.findAll(player.coords).firstOrNull())
            assertEquals(0, EssencePouch.storedAmount(player, Tier.Medium))
            assertNull(EssencePouch.storedEssenceTypeName(player, Tier.Medium))
            assertEquals(0, player.inv.physicalCount(EssencePouch.PURE_ESSENCE))
            assertSmallPouchUnchanged()
        }

    @Test
    fun GameTestState.`declined and stale warnings preserve the pouches and their contents`() =
        runInjectedGameTest(Deps::class, null, EssencePouchScript::class) { deps ->
            seedPouches()
            player.setVarBit("varbit.option_dropwarning_on", 1)
            player.setVarBit("varbit.option_dropwarning_value", 0)
            val medium = player.inv[0]
            val small = player.inv[1]

            openDropWarning()
            player.resumeActiveCoroutine(ResumePauseButtonInput("component.chatmenu:options", 2))
            assertEquals(medium, player.inv[0])
            assertNull(deps.objs.findAll(player.coords).firstOrNull())
            assertMediumPouchFull()

            player.ifClose()
            advance()
            openDropWarning()
            player.inv[0] = small
            player.inv[1] = medium
            player.resumeActiveCoroutine(ResumePauseButtonInput("component.chatmenu:options", 1))
            assertEquals(small, player.inv[0])
            assertEquals(medium, player.inv[1])
            assertNull(deps.objs.findAll(player.coords).firstOrNull())
            assertMediumPouchFull()
            assertSmallPouchUnchanged()
        }

    private fun GameTestScope.seedPouches() {
        player.observerUUID = 1L
        player.inv[0] = InvObj(checkNotNull(Tier.Medium.degradedItem))
        player.inv[1] = InvObj(Tier.Small.intactItem)
        player.setVarp(MEDIUM_DEGRADATION, 400)
        EssencePouch.depositUpTo(player, Tier.Medium, 3)
        EssencePouch.setStoredEssenceType(player, Tier.Medium, EssencePouch.PURE_ESSENCE)
        EssencePouch.depositUpTo(player, Tier.Small, 2)
        EssencePouch.setStoredEssenceType(player, Tier.Small, EssencePouch.DAEYALT_ESSENCE)
    }

    private fun GameTestScope.openDropWarning() {
        player.withProtectedAccess { opHeld5(0) }
        assertTrue(player.ui.containsModal("interface.objectbox"))
        player.resumeActiveCoroutine(ResumePauseButtonInput("component.objectbox:universe", -1))
        assertTrue(player.ui.containsModal("interface.chatmenu"))
    }

    private fun GameTestScope.assertMediumPouchFull() {
        assertEquals(3, EssencePouch.storedAmount(player, Tier.Medium))
        assertEquals(EssencePouch.PURE_ESSENCE, EssencePouch.storedEssenceTypeName(player, Tier.Medium))
    }

    private fun GameTestScope.assertSmallPouchUnchanged() {
        assertEquals(2, EssencePouch.storedAmount(player, Tier.Small))
        assertEquals(EssencePouch.DAEYALT_ESSENCE, EssencePouch.storedEssenceTypeName(player, Tier.Small))
    }

    class Deps @Inject constructor(val objs: ObjRepository, val interactions: ObjInteractions)

    private companion object {
        const val MEDIUM_DEGRADATION = "varp.rcu_pouch_degradation_med"
    }
}
