package org.rsmod.content.travel.teleports

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import org.junit.jupiter.api.Test
import org.rsmod.api.death.PlayerDeathCleanupHook
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerDeathOverrideHook
import org.rsmod.api.death.PlayerDeathPlacementHook
import org.rsmod.api.death.PlayerDeathPreDropHook
import org.rsmod.api.death.PlayerDeathStorageHook
import org.rsmod.api.death.PlayerGraveHook
import org.rsmod.api.death.PlayerRespawnHook
import org.rsmod.api.death.plugin.PlayerDeathScript
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid

class WildernessObeliskTest {
    @Test
    fun GameTestState.`rider on the pad travels`() = departure(travels = true) {}

    @Test
    fun GameTestState.`rider still logging out at departure stays`() =
        departure(travels = false) { player.loggingOut = true }

    @Test
    fun GameTestState.`rider with a queued death stays after regaining hitpoints`() =
        departure(travels = false) {
            player.strongQueue("queue.death", 100)
            player.setCurrentLevel("stat.hitpoints", 1)
        }

    @Test
    fun GameTestState.`rider in the death sequence stays after regaining hitpoints`() =
        departure(travels = false) {
            player.strongQueue("queue.death", 1)
            advance(ticks = 1)
            assertFalse("queue.death" in player.queueList)
            player.setCurrentLevel("stat.hitpoints", 1)
        }

    private fun GameTestState.departure(travels: Boolean, beforeDeparture: GameTestScope.() -> Unit) =
        runInjectedGameTest(
            PlayerList::class,
            DeathHooks(),
            WildernessObeliskScript::class,
            PlayerDeathScript::class,
        ) {
            val centre = TeleportNetworks.of("wilderness_obelisk").first().coords
            val pillar = placePillar(centre.translate(-2, -2, 0))
            player.placeAt(centre.translate(-3, -2, 0))
            player.opLoc1(pillar)
            advance(ticks = 1)
            player.placeAt(centre)
            // Past the pad snapshot, before the departure.
            advance(ticks = CHARGE_TICKS)
            assertEquals(centre, player.coords)

            beforeDeparture()
            advance(ticks = 3)

            if (travels) {
                assertNotEquals(centre, player.coords)
            } else {
                assertEquals(centre, player.coords)
            }
        }

    private fun GameTestScope.placePillar(coords: CoordGrid): BoundLocInfo {
        allocZoneCollision(coords)
        return placeMapLoc(coords, "loc.wilderness_portal_stone_0")
    }

    private class DeathHooks : AbstractModule() {
        override fun configure() {
            Multibinder.newSetBinder(binder(), PlayerDeathCleanupHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathOverrideHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathPlacementHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathPreDropHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerDeathStorageHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerGraveHook::class.java)
            Multibinder.newSetBinder(binder(), PlayerRespawnHook::class.java)
        }
    }

    private companion object {
        private const val CHARGE_TICKS = 11
    }
}
