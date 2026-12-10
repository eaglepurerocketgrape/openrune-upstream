package org.rsmod.content.minigames.gauntlet

import com.google.inject.AbstractModule
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import io.mockk.coEvery
import io.mockk.mockk
import jakarta.inject.Inject
import net.rsprot.protocol.game.outgoing.misc.player.TriggerOnDialogAbort
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.annotations.InternalApi
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.registry.region.RegionRegistry
import org.rsmod.api.testing.GameTestState
import org.rsmod.content.minigames.gauntlet.hunllef.HunllefFloor
import org.rsmod.game.region.util.RegionRotations
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class GauntletLifecycleTest {
    @OptIn(InternalApi::class)
    @ParameterizedTest
    @CsvSource("10,false", "10,true", "0,false")
    fun `expiry forces boss entry unless the player is dead`(
        hitpoints: Int,
        modal: Boolean,
        state: GameTestState,
    ) {
        val bryn = mockk<GauntletBryn>()
        coEvery { with(bryn) { any<ProtectedAccess>().canEnter() } } returns true
        val module = object : AbstractModule() {
            override fun configure() {
                bind(GauntletContents::class.java).toInstance(mockk(relaxed = true))
                bind(GauntletRewards::class.java).toInstance(mockk(relaxed = true))
                bind(GauntletBryn::class.java).toInstance(bryn)
                bind(BossHpBarScript::class.java).toInstance(mockk(relaxed = true))
                bind(HunllefFloor::class.java).toInstance(mockk(relaxed = true))
            }
        }
        state.runInjectedGameTest(Deps::class, module, GauntletLifecycle::class) { deps ->
            player.withProtectedAccess { with(deps.runs) { enter(GauntletMode.NORMAL) } }
            advanceUntil({ !player.isAccessProtected })
            val run = checkNotNull(deps.runs.runFor(player))
            val region = checkNotNull(deps.regions[player.coords])
            val room = run.layout.bossRoom
            val inside = RegionRotations.translateZone(room.rotation, 8, 13, 16, 16)
            val destination = CoordGrid(
                region.southWest.x + room.x * 16 + inside.x,
                region.southWest.z + room.z * 16 + inside.z,
                player.level,
            )
            var actionResumed = false
            val start = player.coords
            player.setCurrentLevel("stat.hitpoints", hitpoints)
            player.withProtectedAccess {
                if (modal) mesbox("Preparation action") else delay(5)
                actionResumed = true
            }
            assertTrue(player.isAccessProtected)
            assertEquals(0, player.vars["varbit.gauntlet_boss_started"])
            player.softTimer(GauntletRuns.TIME_LIMIT_TIMER, 1)

            var dialogAborted = false
            repeat(2) {
                advance()
                dialogAborted = dialogAborted || client.contains(TriggerOnDialogAbort)
            }
            if (modal) assertTrue(dialogAborted)

            assertEquals(if (hitpoints > 0) 1 else 0, player.vars["varbit.gauntlet_boss_started"])
            assertEquals(if (hitpoints > 0) destination else start, player.coords)
            if (hitpoints > 0) assertModalNotOpen("interface.messagebox")
            val timerId = GauntletRuns.TIME_LIMIT_TIMER.asRSCM(RSCMType.TIMER).toShort()
            assertNull(player.softTimerMap[timerId])
            advance(5)
            assertEquals(hitpoints == 0, actionResumed)
            assertEquals(if (hitpoints > 0) destination else start, player.coords)
        }
    }

    class Deps @Inject constructor(val runs: GauntletRuns, val regions: RegionRegistry)
}
