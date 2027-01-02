package org.rsmod.content.skills.fishing

import org.junit.jupiter.api.Test
import org.rsmod.api.death.PlayerDeathDrops
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj

class TackleBoxDeathTest {
    @Test
    fun GameTestState.`the box keeps its contents with the setting off`() =
        runBoxTest(carryBox = true) {
            assertEquals(emptyList<InvObj>(), empty(isPvpDeath = false))
            assertEquals(BAIT_COUNT, box.count(BAIT))
        }

    @Test
    fun GameTestState.`the setting empties the box into the death`() =
        runBoxTest(carryBox = true) {
            player.setVarBit(SETTING, 1)

            assertEquals(bait(), empty(isPvpDeath = false))
            assertEquals(0, box.count(BAIT))
        }

    @Test
    fun GameTestState.`a pvp death empties an unprotected box`() =
        runBoxTest(carryBox = true) {
            assertEquals(bait(), empty(isPvpDeath = true))
            assertEquals(0, box.count(BAIT))
        }

    @Test
    fun GameTestState.`a protected box saves its tradeables on a pvp death`() =
        runBoxTest(carryBox = true) {
            val protected = listOf(InvObj("obj.tackle_box", 1))

            assertEquals(emptyList<InvObj>(), empty(isPvpDeath = true, protected = protected))
            assertEquals(BAIT_COUNT, box.count(BAIT))
        }

    @Test
    fun GameTestState.`the setting empties a kept box on a non-pvp death`() =
        runBoxTest(carryBox = true) {
            player.setVarBit(SETTING, 1)
            val protected = listOf(InvObj("obj.tackle_box", 1))

            assertEquals(bait(), empty(isPvpDeath = false, protected = protected))
        }

    @Test
    fun GameTestState.`a stored non-combat untradeable stays in the box above level 20`() =
        runBoxTest(carryBox = true) {
            box[1] = InvObj(ROD, 1)

            assertEquals(bait(), empty(isPvpDeath = true))
            assertEquals(1, box.count(ROD))
        }

    @Test
    fun GameTestState.`nothing is taken without the box`() =
        runBoxTest(carryBox = false) {
            player.setVarBit(SETTING, 1)

            assertEquals(emptyList<InvObj>(), empty(isPvpDeath = true))
            assertEquals(BAIT_COUNT, box.count(BAIT))
        }

    private fun GameTestScope.empty(
        isPvpDeath: Boolean,
        protected: List<InvObj> = emptyList(),
    ): List<InvObj> =
        TackleBoxDeath()
            .empty(
                player,
                isPvpDeath,
                PlayerDeathDrops.DeathDropResult(
                    alwaysKept = emptyList(),
                    protectedItems = protected,
                    supplyPile = emptyList(),
                    lostTradeable = emptyList(),
                    lostUntradeable = emptyList(),
                    deleted = emptyList(),
                    coinsForKiller = 0L,
                ),
                handling(),
            )

    private fun handling() =
        PlayerDeathHandling(
            keepCount = 0,
            dropReceiver = null,
            dropDuration = 0,
            revealDelay = 0,
            supplyPile = false,
            untradeableHandling = UntradeableHandling.COINS,
        )

    private fun bait() = listOf(InvObj(BAIT, BAIT_COUNT))

    private val GameTestScope.box
        get() = player.invMap.getOrPut("inv.tackle_box")

    private fun GameTestState.runBoxTest(carryBox: Boolean, body: GameTestScope.() -> Unit) =
        runGameTest {
            player.clearAllInvs()
            if (carryBox) {
                player.inv[0] = InvObj("obj.tackle_box", 1)
            }
            box[0] = InvObj(BAIT, BAIT_COUNT)
            body()
        }

    private companion object {
        const val SETTING = "varbit.emptyondeath_tacklebox"
        const val BAIT = "obj.fishing_bait"
        const val BAIT_COUNT = 50
        const val ROD = "obj.fishingrod_pearl"
    }
}
