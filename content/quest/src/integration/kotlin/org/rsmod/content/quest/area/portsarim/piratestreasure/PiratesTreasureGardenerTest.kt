package org.rsmod.content.quest.area.portsarim.piratestreasure

import net.rsprot.protocol.game.outgoing.misc.client.HintArrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.testing.GameTestState
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class PiratesTreasureGardenerTest {
    @Test
    fun GameTestState.`the gardener clears the owner's arrow when his lifetime ends`() =
        runInjectedGameTest(PiratesTreasureDig::class, null, PiratesTreasureDig::class) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.withProtectedAccess { with(questDig) { dig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()
            assertEquals(
                HintArrow(HintArrow.NpcHintArrow(gardener.slotId)),
                client.single<HintArrow>(),
            )

            advance(499)
            assertTrue(gardener.isSlotAssigned)
            assertTrue(client.hasNone<HintArrow>())

            advance()
            assertFalse(gardener.isSlotAssigned)
            assertEquals(HintArrow(HintArrow.ResetHintArrow), client.single<HintArrow>())
        }
}
