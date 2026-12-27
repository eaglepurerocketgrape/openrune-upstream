package org.rsmod.api.combat.formulas

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.rsmod.annotations.InternalApi
import org.rsmod.api.combat.formulas.accuracy.AccuracyOperations
import org.rsmod.api.player.front
import org.rsmod.api.player.hat
import org.rsmod.api.player.legs
import org.rsmod.api.player.righthand
import org.rsmod.api.player.torso
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory

@OptIn(InternalApi::class)
@ResourceLock("ServerCacheManager")
internal class ToragDefenceBonusTest {
    @ParameterizedTest
    @CsvSource("115, 1.0", "99, 1.0", "66, 1.3333333333333333")
    fun `Torag defence bonus only scales with missing Hitpoints`(current: Byte, expected: Double) {
        val wornType = checkNotNull(ServerCacheManager.getInventory("inv.worn".asRSCM()))
        val player = Player().apply {
            worn = Inventory(wornType, arrayOfNulls(wornType.size))
            front = InvObj("obj.damned_amulet")
            hat = InvObj("obj.barrows_torag_head_100")
            torso = InvObj("obj.barrows_torag_body_100")
            legs = InvObj("obj.barrows_torag_legs_100")
            righthand = InvObj("obj.barrows_torag_weapon_100")
            statMap.setBaseLevel("stat.hitpoints", 99)
            statMap.setCurrentLevel("stat.hitpoints", current)
        }

        assertEquals(expected, AccuracyOperations.defensiveArmourBonus(player))
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun loadCache() {
            val revision = Files.readAllLines(Path.of("game.yml"))
                .first { it.startsWith("revision:") }
                .substringAfter(':').trim().substringBefore('.').toInt()
            ServerCacheManager.init(revision).close()
        }
    }
}
