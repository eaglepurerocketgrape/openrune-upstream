package org.rsmod.content.skills.shootingstars

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import net.rsprot.protocol.game.incoming.resumed.ResumePauseButton
import net.rsprot.protocol.util.CombinedId
import org.junit.jupiter.api.Test
import org.rsmod.api.net.rsprot.handlers.ResumePauseButtonHandler
import org.rsmod.api.table.ShootingStarLocationsRow
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.skills.shootingstars.scripts.ShootingStarScript
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj

class ShootingStarMiningTest {
    @Test
    fun GameTestState.`replacement stops the active miner without cancelling unrelated dialogue`() =
        withMiners { stars, miner ->
            player.withProtectedAccess {
                mesbox("An unrelated dialogue.")
                mes("Dialogue resumed.")
            }

            landStar(stars, "RIMMINGTON_MINE")
            assertMessageSent(REPLACED, miner)
            assertMessageNotSent(REPLACED)
            assertTrue(miner.interaction == null)
            assertModalOpen("interface.messagebox")

            val component = "component.messagebox:continue".asRSCM(RSCMType.COMPONENT)
            ResumePauseButtonHandler()
                .handle(player, ResumePauseButton(CombinedId(component ushr 16, component and 0xffff), -1))
            assertMessageSent("Dialogue resumed.")
        }

    @Test
    fun GameTestState.`layer depletion notifies only the active miner`() =
        withMiners { stars, miner ->
            val previous = stars.stageIndex
            advanceUntil(predicate = { stars.stageIndex != previous }, timeoutTicks = 700)

            assertMessageSent(DEPLETED, miner)
            assertMessageNotSent(DEPLETED)
        }

    private fun GameTestState.withMiners(body: GameTestScope.(ShootingStarManager, Player) -> Unit) {
        runInjectedGameTest(ShootingStarManager::class, null, ShootingStarScript::class) { stars ->
            landStar(stars, "MINING_GUILD")
            val rock = checkNotNull(stars.currentBoundLoc())
            val miner = registerPlayer()
            player.placeAt(rock.coords.translateX(-1))
            miner.placeAt(rock.coords.translateZ(-1))
            for (participant in listOf(player, miner)) {
                participant.setBaseLevel("stat.mining", 99)
                participant.setCurrentLevel("stat.mining", 99)
                participant.inv[0] = InvObj("obj.bronze_pickaxe", 1)
                participant.opLoc1(rock)
            }
            advance(5)
            assertTrue(player.interaction != null && miner.interaction != null)

            player.moveGameClick(player.coords.translateX(-1))
            advance()
            assertTrue(player.interaction == null)
            body(stars, miner)
        }
    }

    private fun GameTestScope.landStar(stars: ShootingStarManager, site: String) {
        val location = checkNotNull(ShootingStarLocationsRow.byKey(site))
        allocZoneCollision(location.coords.translateX(-6))
        allocZoneCollision(location.coords)
        stars.spawnStar(location)
        advanceUntil(predicate = { stars.currentLocation?.rowId == location.rowId }, timeoutTicks = 40)
    }

    private companion object {
        const val REPLACED = "The star has been replaced by a new crashing star!"
        const val DEPLETED = "The star has depleted slightly."
    }
}
