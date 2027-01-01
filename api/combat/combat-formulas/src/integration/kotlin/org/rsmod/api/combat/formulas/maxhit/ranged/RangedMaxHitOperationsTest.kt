package org.rsmod.api.combat.formulas.maxhit.ranged

import org.junit.jupiter.api.Test
import org.rsmod.api.combat.commons.styles.RangedAttackStyle
import org.rsmod.api.player.hands
import org.rsmod.api.player.hat
import org.rsmod.api.player.legs
import org.rsmod.api.player.righthand
import org.rsmod.api.player.torso
import org.rsmod.api.testing.GameTestState
import org.rsmod.game.inv.InvObj

class RangedMaxHitOperationsTest {
    @Test
    fun `mixed Void uses the regular ranged damage bonus`(state: GameTestState) =
        state.runGameTest {
            player.setCurrentLevel("stat.ranged", 99)
            player.hat = InvObj("obj.game_pest_archer_helm")
            player.hands = InvObj("obj.pest_void_knight_gloves")
            player.torso = InvObj("obj.elite_void_knight_top")
            player.legs = InvObj("obj.pest_void_knight_robes")

            fun effectiveRanged() =
                RangedMaxHitOperations.calculateEffectiveRanged(player, RangedAttackStyle.Rapid)

            assertEquals(117, effectiveRanged())

            player.legs = InvObj("obj.elite_void_knight_robes")
            assertEquals(120, effectiveRanged())

            player.torso = InvObj("obj.pest_void_knight_top")
            assertEquals(117, effectiveRanged())

            player.legs = InvObj("obj.pest_void_knight_robes")
            assertEquals(117, effectiveRanged())

            player.hands = InvObj("obj.pest_void_knight_gloves")
            player.righthand = InvObj("obj.ogre_bow")
            assertEquals(107, effectiveRanged())

            player.righthand = InvObj("obj.zogre_bow")
            assertEquals(107, effectiveRanged())

            player.righthand = null
            player.hands = null
            assertEquals(107, effectiveRanged())
        }
}
