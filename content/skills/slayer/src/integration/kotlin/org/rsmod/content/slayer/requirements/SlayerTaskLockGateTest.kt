package org.rsmod.content.slayer.requirements

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import net.rsprot.protocol.game.outgoing.interfaces.IfSetAnim
import net.rsprot.protocol.game.outgoing.interfaces.IfSetText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.death.NpcAttackValidateResult
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.testing.GameTestState
import org.rsmod.game.area.AreaIndex
import org.rsmod.map.CoordGrid

class SlayerTaskLockGateTest {
    @Test
    fun GameTestState.`Breive blocks a player without an active assignment and shows why`() =
        runInjectedGameTest(Fixture::class) { fixture ->
            val tile = CoordGrid(2360, 9452, 0)
            val area = "area.yanille_underground".asRSCM(RSCMType.AREA).toShort()
            fixture.areas.registerAll(tile, listOf(area).iterator())
            val gate = fixture.gate
            val boss = spawnNpc(
                tile,
                requireNotNull(ServerCacheManager.getNpc("npc.smoke_devil_boss")),
            )
            player.placeAt(CoordGrid(2360, 9451, 0))

            val result = assertInstanceOf(NpcAttackValidateResult.Deny::class.java, gate.validate(player, boss))
            player.withProtectedAccess { result.send(this) }
            assertMessageSent("Breive wants you to stick to your Slayer assignments.")
            assertTrue(client.anyOf<IfSetText> { it.text == "Breive" })
            assertTrue(client.anyOf<IfSetAnim> { it == IfSetAnim(231, 2, 575) })
            assertTrue(client.anyOf<IfSetText> {
                it.text == "<col=0000ff>*cough*</col> that isn't your assignment <col=0000ff>*wheeze*</col>"
            })

            VarPlayerIntMapSetter.set(player, "varp.slayer_target", 95)
            assertInstanceOf(NpcAttackValidateResult.Deny::class.java, gate.validate(player, boss))
            VarPlayerIntMapSetter.set(player, "varp.slayer_count", 1)
            assertEquals(NpcAttackValidateResult.Pass, gate.validate(player, boss))

            VarPlayerIntMapSetter.set(player, "varp.slayer_target", 98)
            VarPlayerIntMapSetter.set(player, "varbit.slayer_target_bossid", 19)
            assertEquals(NpcAttackValidateResult.Pass, gate.validate(player, boss))
            VarPlayerIntMapSetter.set(player, "varbit.slayer_target_bossid", 9)
            assertInstanceOf(NpcAttackValidateResult.Deny::class.java, gate.validate(player, boss))
        }

    class Fixture @Inject constructor(val areas: AreaIndex, val gate: SlayerTaskLockAttackHook)
}
