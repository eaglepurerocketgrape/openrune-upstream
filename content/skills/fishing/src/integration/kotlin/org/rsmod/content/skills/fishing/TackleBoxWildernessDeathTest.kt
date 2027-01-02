package org.rsmod.content.skills.fishing

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.junit.jupiter.api.Test
import org.rsmod.api.death.DEATH_KILLER_ATTR
import org.rsmod.api.death.PlayerDeathCleanupHook
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerDeathOverrideHook
import org.rsmod.api.death.PlayerDeathPlacementHook
import org.rsmod.api.death.PlayerDeathPreDropHook
import org.rsmod.api.death.PlayerDeathStorageHook
import org.rsmod.api.death.PlayerGraveHook
import org.rsmod.api.death.PlayerRespawnHook
import org.rsmod.api.death.plugin.PlayerDeathScript
import org.rsmod.api.player.queueDeath
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.areas.wilderness.WildernessDeathHook
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.map.CoordGrid

/** Skulled deaths to a player at Wilderness level 26, through the real death rules. */
class TackleBoxWildernessDeathTest {
    @Test
    fun GameTestState.`the stored pearl rod survives two deaths in the kept box`() =
        runDeath(deaths = 2) { result ->
            val box = result.victim.invMap.getOrPut("inv.tackle_box")
            assertEquals(1, result.victim.inv.count("obj.tackle_box"))
            assertEquals(1, box.count(ROD))
            assertEquals(0, box.count("obj.fishing_bait"))
            assertEquals(0, result.floor(ROD, result.killer))
            assertEquals(0, result.floor(ROD, result.victim))
            assertEquals(0, result.floor("obj.coins", result.killer))
            // Bait is restocked before each death, so this proves that both deaths ran.
            assertEquals(2 * BAIT_COUNT, result.floor("obj.fishing_bait", result.killer))
        }

    private class Death(val victim: Player, val killer: Player, val deps: Deps) {
        fun floor(obj: String, owner: Player): Int {
            val id = obj.asRSCM(RSCMType.OBJ)
            return deps.objs
                .findAll(DEATH)
                .filter { it.type == id && it.receiverId == owner.observerUUID }
                .sumOf { it.count }
        }
    }

    class Deps @Inject constructor(val objs: ObjRepository)

    private class DeathModule : AbstractModule() {
        override fun configure() {
            Multibinder.newSetBinder(binder(), PlayerDeathHook::class.java)
                .addBinding()
                .to(WildernessDeathHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathStorageHook::class.java)
                .addBinding()
                .to(TackleBoxDeath::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathPlacementHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathCleanupHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathPreDropHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathOverrideHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerRespawnHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerGraveHook::class.java)
        }
    }

    private fun GameTestState.runDeath(deaths: Int, check: GameTestScope.(Death) -> Unit) =
        runInjectedGameTest(Deps::class, DeathModule(), PlayerDeathScript::class) { deps ->
            player.clearAllInvs()
            player.observerUUID = 1L
            val killer = registerPlayer(DEATH.translateX(1))
            killer.observerUUID = 2L
            player.inv[0] = InvObj("obj.tackle_box", 1)
            val box = player.invMap.getOrPut("inv.tackle_box")
            box[1] = InvObj(ROD, 1)

            repeat(deaths) {
                player.placeAt(DEATH)
                player.attr[DEATH_KILLER_ATTR] = killer
                player.setVarBit("varbit.inside_wilderness", 1)
                player.skullIcon = 0
                box[0] = InvObj("obj.fishing_bait", BAIT_COUNT)
                player.queueDeath()
                advance(ticks = 12)
            }

            check(Death(player, killer, deps))
        }

    private companion object {
        val DEATH = CoordGrid(3100, 3720)
        const val ROD = "obj.fishingrod_pearl"
        const val BAIT_COUNT = 50
    }
}
