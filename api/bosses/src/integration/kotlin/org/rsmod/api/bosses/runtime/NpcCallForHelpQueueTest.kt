package org.rsmod.api.bosses.runtime

import dev.openrune.types.NpcMode
import dev.openrune.types.util.ParamMapBuilder
import org.junit.jupiter.api.Test
import org.rsmod.api.combat.commons.npc.queueCombatRetaliate
import org.rsmod.api.config.refs.params
import org.rsmod.api.hit.plugin.NpcHitScript
import org.rsmod.api.npc.hit.modifier.NpcHitModifier
import org.rsmod.api.npc.hit.queueHit
import org.rsmod.api.npc.vars.intVarn
import org.rsmod.api.npc.vars.typePlayerUidVarn
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.factory.npcTypeFactory
import org.rsmod.game.entity.Npc
import org.rsmod.game.hit.HitBuilder
import org.rsmod.game.hit.HitType
import org.rsmod.map.CoordGrid

class NpcCallForHelpQueueTest {
    @Test
    fun GameTestState.`a spell calls allies even if another player attacks while it flies`() =
        runGameTest(NpcHitScript::class) {
            val coords = CoordGrid(0, 50, 50, 10, 10)
            val ally = spawnNpc(coords.translateX(3), warrior)
            val attacked = spawnNpc(coords, warrior)
            val first = player
            val second = registerPlayer(coords.translateZ(2))
            first.placeAt(coords.translateZ(1))

            // A never-attacked npc reads as in combat during the first ticks of the map clock.
            advance(ticks = 10)

            attacked.queueCombatRetaliate(first, delay = 3)
            attacked.queueHit(
                source = first,
                delay = 3,
                type = HitType.Magic,
                damage = 0,
                modifier = NoopModifier,
                directAttack = true,
            )
            advance(ticks = 1)
            attacked.queueCombatRetaliate(second, delay = 5)
            attacked.queueHit(second, 5, HitType.Magic, 0, NoopModifier, directAttack = true)

            advance(ticks = 1)
            assertEquals(0, ally.lastCombat)

            advance(ticks = 1)
            assertTrue(ally.lastCombat > 0)
            assertEquals(first.uid, ally.aggressivePlayer)
        }

    @Test
    fun GameTestState.`damage no attack aimed at the npc calls nobody`() =
        runGameTest(NpcHitScript::class) {
            val coords = CoordGrid(0, 50, 50, 10, 10)
            val ally = spawnNpc(coords.translateX(3), warrior)
            val attacked = spawnNpc(coords, warrior)
            player.placeAt(coords.translateZ(1))

            advance(ticks = 10)

            // The player attacked this npc earlier, then a multicannon shot lands.
            attacked.queueCombatRetaliate(player, delay = 5)
            attacked.queueHit(player, 1, HitType.Ranged, 1, NoopModifier)

            advance(ticks = 1)
            assertEquals(0, ally.lastCombat)
        }

    private val Npc.lastCombat by intVarn("varn.lastcombat")
    private val Npc.aggressivePlayer by typePlayerUidVarn("varn.aggressive_player")

    private object NoopModifier : NpcHitModifier {
        override fun HitBuilder.modify(target: Npc) = Unit
    }

    private companion object {
        private val warrior =
            npcTypeFactory.create {
                name = "Warrior"
                size = 1
                hitpoints = 7
                maxRange = 12
                defaultMode = NpcMode.None
                paramMap =
                    ParamMapBuilder()
                        .apply { this[params.aggro_call_help] = 9 }
                        .toParamMap()
            }
    }
}
