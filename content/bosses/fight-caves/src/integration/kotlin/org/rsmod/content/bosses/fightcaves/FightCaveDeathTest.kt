package org.rsmod.content.bosses.fightcaves

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import io.mockk.every
import io.mockk.mockk
import jakarta.inject.Inject
import org.junit.jupiter.api.Test
import org.rsmod.api.death.PlayerDeathCleanupHook
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerDeathOverrideHook
import org.rsmod.api.death.PlayerDeathPreDropHook
import org.rsmod.api.death.PlayerDeathStorageHook
import org.rsmod.api.death.PlayerGraveHook
import org.rsmod.api.death.plugin.PlayerDeathScript
import org.rsmod.api.death.plugin.StandardPvmDeathHook
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.music.MusicRepository
import org.rsmod.api.player.queueDeath
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj
import org.rsmod.game.type.getInvObj
import org.rsmod.map.CoordGrid

class FightCaveDeathTest {
    @Test
    fun GameTestState.`cave death preserves the backpack and worn gear without drops`() =
        runDeath("fight_caves") { objs ->
            val wornBefore = player.worn.toList()
            val invBefore = player.inv.toList()
            player.queueDeath()
            advance(ticks = 12)

            assertEquals(CoordGrid(2438, 5168, 0), player.coords)
            assertEquals(invBefore, player.inv.toList())
            assertEquals(wornBefore, player.worn.toList())
            assertTrue(objs.findAll(DEATH_TILE).none())
        }

    @Test
    fun GameTestState.`death in another instance still drops lost items`() =
        runDeath("kraken") { objs ->
            player.queueDeath()
            advance(ticks = 12)

            val scimitarId = InvObj(SCIMITAR, 1).id
            assertEquals(3, player.inv.count(SCIMITAR))
            assertTrue(objs.findAll(DEATH_TILE).any { it.type == scimitarId })
        }

    private fun GameTestState.runDeath(key: String, body: GameTestScope.(ObjRepository) -> Unit) =
        runInjectedGameTest(DeathDeps::class, DeathBindings(key), PlayerDeathScript::class) { deps ->
            deps.music.load()
            player.placeAt(DEATH_TILE)
            player.observerUUID = 1L
            player.clearAllInvs()
            player.setVarBit("varbit.player_in_instance", 1)
            val scimitar = InvObj(SCIMITAR, 1)
            player.fillInv(scimitar)
            player.worn[getInvObj(scimitar).wearpos1] = scimitar
            body(deps.objs)
        }

    private class DeathDeps @Inject constructor(val music: MusicRepository, val objs: ObjRepository)

    private class DeathBindings(private val key: String) : AbstractModule() {
        override fun configure() {
            val session = mockk<InstanceSession>()
            every { session.key } returns key
            val manager = mockk<InstanceManager>()
            every { manager.sessionForPlayer(any()) } returns session
            bind(InstanceManager::class.java).toInstance(manager)
            Multibinder.newSetBinder(binder(), PlayerDeathHook::class.java)
                .addBinding().to(StandardPvmDeathHook::class.java)
            install(FightCaveModule())
            Multibinder.newSetBinder(binder(), PlayerDeathOverrideHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathCleanupHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathPreDropHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathStorageHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerGraveHook::class.java)
        }
    }

    private companion object {
        val DEATH_TILE = CoordGrid(0, 50, 50, 30, 30)
        const val SCIMITAR = "obj.dragon_scimitar"
    }
}
