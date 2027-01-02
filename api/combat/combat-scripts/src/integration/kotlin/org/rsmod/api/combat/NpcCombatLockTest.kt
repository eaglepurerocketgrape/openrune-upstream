package org.rsmod.api.combat

import com.google.inject.AbstractModule
import com.google.inject.Scopes
import com.google.inject.multibindings.Multibinder
import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.junit.jupiter.api.Test
import org.rsmod.api.combat.commons.magic.SpellQuestRequirement
import org.rsmod.api.combat.commons.npc.NpcAttackHook
import org.rsmod.api.combat.commons.npc.NpcAttackOverrideHook
import org.rsmod.api.combat.commons.npc.queueCombatRetaliate
import org.rsmod.api.combat.npc.attackingPlayer
import org.rsmod.api.combat.player.aggressiveNpc
import org.rsmod.api.combat.scripts.NpcRetaliateScript
import org.rsmod.api.combat.scripts.NvPCombatScript
import org.rsmod.api.combat.scripts.PvNCombatScript
import org.rsmod.api.combat.weapon.scripts.WeaponAttackStylesScript
import org.rsmod.api.combat.weapon.scripts.WeaponAttackTypesScript
import org.rsmod.api.combat.weapon.styles.AttackStyles
import org.rsmod.api.combat.weapon.types.AttackTypes
import org.rsmod.api.config.constants
import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.NpcDeathDropHook
import org.rsmod.api.death.NpcDeathKillHook
import org.rsmod.api.death.PvPPlayerHitHook
import org.rsmod.api.death.plugin.NpcDeathScript
import org.rsmod.api.hit.plugin.NpcHitScript
import org.rsmod.api.player.isInPvnCombat
import org.rsmod.api.spells.MagicSpellModule
import org.rsmod.api.spells.attack.SpellCastHook
import org.rsmod.api.testing.GameTestState
import org.rsmod.game.hit.HitType
import org.rsmod.map.CoordGrid

class NpcCombatLockTest {
    @Test
    fun GameTestState.`another player's kill unlocks attacks before the death queue`() =
        runInjectedGameTest(
            PvNCombatScript::class,
            CombatBindings(),
            WeaponAttackStylesScript::class,
            WeaponAttackTypesScript::class,
            PvNCombatScript::class,
            NvPCombatScript::class,
            NpcRetaliateScript::class,
            NpcHitScript::class,
            NpcDeathScript::class,
        ) {
            val tile = CoordGrid(0, 1, 1, 4, 4)
            player.placeAt(tile)
            player.setCurrentLevel("stat.hitpoints", 99)
            val killer = registerPlayer(tile.translateX(-2))
            val type = checkNotNull(ServerCacheManager.getNpc("npc.man".asRSCM(RSCMType.NPC)))
            val first = spawnNpc(tile.translateX(-1), type)
            val second = spawnNpc(tile.translateX(1), type)
            advance(constants.combat_activecombat_delay + 1)

            first.opPlayer2(player)
            advance()
            assertEquals(first.uid, player.aggressiveNpc)

            val locked = first.uid
            val form = checkNotNull(ServerCacheManager.getNpc("npc.woman".asRSCM(RSCMType.NPC)))
            player.withProtectedAccess { npcChangeType(first, form, Int.MAX_VALUE) }
            assertNotEquals(locked, first.uid)

            first.resetMode()
            first.queueCombatRetaliate(killer)
            player.opNpc2(second)
            advance()
            assertTrue(first.hitpoints > 0)
            assertEquals(killer.uid, first.attackingPlayer)
            assertMessageSent("I'm already under attack.")
            assertFalse("queue.hit" in second.queueList)

            first.queueHit(killer, delay = 1, HitType.Melee, damage = first.hitpoints)
            player.opNpc2(second)
            advance()

            assertEquals(0, first.hitpoints)
            assertEquals(locked, player.aggressiveNpc)
            assertMessageNotSent("I'm already under attack.")
            assertTrue("queue.hit" in second.queueList)

            advance()
            assertEquals(0, player.vars["varp.aggressive_npc"])
            assertTrue(player.isInPvnCombat())
        }

    private class CombatBindings : AbstractModule() {
        override fun configure() {
            install(MagicSpellModule())
            bind(AttackStyles::class.java).`in`(Scopes.SINGLETON)
            bind(AttackTypes::class.java).`in`(Scopes.SINGLETON)
            Multibinder.newSetBinder(binder(), NpcAttackHook::class.java)
            Multibinder.newSetBinder(binder(), NpcAttackOverrideHook::class.java)
            Multibinder.newSetBinder(binder(), NpcAttackValidateHook::class.java)
            Multibinder.newSetBinder(binder(), NpcDeathDropHook::class.java)
            Multibinder.newSetBinder(binder(), NpcDeathKillHook::class.java)
            Multibinder.newSetBinder(binder(), PvPPlayerHitHook::class.java)
            Multibinder.newSetBinder(binder(), SpellCastHook::class.java)
            Multibinder.newSetBinder(binder(), SpellQuestRequirement::class.java)
        }
    }
}
