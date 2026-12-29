package org.rsmod.api.game.process.npc.hunt

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.types.NpcMode
import dev.openrune.util.Wearpos
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.config.refs.params
import org.rsmod.api.npc.aggression.ConditionalAggression
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class ConditionalAggressionTest {
    private val gate = ConditionalAggression()
    private val here = CoordGrid(3200, 3200, 0)

    @Test
    fun `faction equipment prevents only matching god wars aggression and provokes desert bandits`() {
        val player = player()
        val zamorak = Npc("npc.godwars_pyrefiend_1", here)
        val bandos = Npc("npc.godwars_goblin1", here)
        val bandit = Npc("npc.fourdiamonds_sword_bandit_1", here)
        assertTrue(gate.permitsAggression(zamorak, player))
        assertFalse(gate.permitsAggression(bandit, player))

        player.wear(Wearpos.Back, "obj.zamorak_cape")
        assertFalse(gate.permitsAggression(zamorak, player))
        assertTrue(gate.permitsAggression(bandos, player))
        assertTrue(gate.permitsAggression(bandit, player))
    }

    @Test
    fun `bandits shout for the worn faction and prefer saradomin`() {
        val player = player()
        val bandit = Npc("npc.fourdiamonds_sword_bandit_1", here)
        bandit.infoProtocol = mockk(relaxed = true)

        player.wear(Wearpos.Back, "obj.zamorak_cape")
        gate.onAggression(bandit, player)
        verify { bandit.infoProtocol.setSay("Prepare to suffer, Zamorakian scum!") }

        player.wear(Wearpos.Hat, "obj.rune_full_helm_saradomin")
        gate.onAggression(bandit, player)
        verify { bandit.infoProtocol.setSay("Time to die, Saradominist filth!") }
    }

    @Test
    fun `every conditional npc is sent to the gate and ordinary hunters are not`() {
        val conditional =
            listOf(
                "npc.godwars_pyrefiend_1",
                "npc.fourdiamonds_sword_bandit_1",
                "npc.zamorak_mage",
                "npc.tourtrap_qip_desert_mining_merc_1",
                "npc.tourtrap_qip_desert_mining_guard_1",
                "npc.mourner_hideout_guard",
            )
        for (npc in conditional) {
            assertTrue(gate.appliesTo(Npc(npc, here).type), npc)
        }
        assertFalse(gate.appliesTo(Npc("npc.hellhound", here).type))
    }

    @Test
    fun `faction equipment remains untradeable`() {
        val cape = checkNotNull(ServerCacheManager.getItem("obj.zamorak_cape"))
        assertFalse(cape.tradeable)
        assertFalse(cape.stockmarket)
    }

    @Test
    fun `only the matching cape protects against a battle mage`() {
        val mage = Npc("npc.zamorak_mage", here)
        val player = player()
        player.wear(Wearpos.Back, "obj.saradomin_cape")
        assertTrue(gate.permitsAggression(mage, player))

        player.wear(Wearpos.Back, "obj.zamorak_cape")
        assertFalse(gate.permitsAggression(mage, player))
    }

    @Test
    fun `armour provokes guard but not mercenary and weapon provokes both`() {
        val player = player()
        val mercenary = Npc("npc.tourtrap_qip_desert_mining_merc_1", here)
        val guard = Npc("npc.tourtrap_qip_desert_mining_guard_1", here)
        player.wear(Wearpos.Back, "obj.zamorak_cape")
        assertFalse(gate.permitsAggression(mercenary, player))
        assertTrue(gate.permitsAggression(guard, player))

        player.wear(Wearpos.RightHand, "obj.bronze_dagger")
        assertTrue(gate.permitsAggression(mercenary, player))
        assertTrue(gate.permitsAggression(guard, player))
    }

    @Test
    fun `mourner sees through an incomplete disguise`() {
        val player = player()
        val mourner = Npc("npc.mourner_hideout_guard", here)
        player.wear(Wearpos.Back, "obj.mourning_mourner_cloak")
        player.wear(Wearpos.Torso, "obj.mourning_mourner_top")
        player.wear(Wearpos.Legs, "obj.mourning_mourner_legs")
        player.wear(Wearpos.Hands, "obj.mourning_mourner_gloves")
        player.wear(Wearpos.Feet, "obj.mourning_mourner_boots")
        assertTrue(gate.permitsAggression(mourner, player))
        player.wear(Wearpos.Hat, "obj.gasmask")
        assertFalse(gate.permitsAggression(mourner, player))
    }

    @Test
    fun `only noble clothing disguises and garlic overrides it for sentinels`() {
        val player = player()
        val sentinel = Npc("npc.vyrewatch_elite_1", here)
        player.wear(Wearpos.Torso, "obj.vyre_torso")
        player.wear(Wearpos.Legs, "obj.vyre_legs")
        player.wear(Wearpos.Feet, "obj.vyre_shoes")
        assertTrue(gate.permitsAggression(sentinel, player))

        player.wear(Wearpos.Torso, "obj.vyrelord_torso")
        player.wear(Wearpos.Legs, "obj.vyrelord_legs")
        player.wear(Wearpos.Feet, "obj.vyrelord_shoes")
        assertFalse(gate.permitsAggression(sentinel, player))

        val inv = Inventory.create("inv.inv")
        inv[0] = InvObj("obj.garlic_cocktail", 1)
        player.invMap.backing["inv.inv".asRSCM()] = inv
        assertTrue(gate.permitsAggression(sentinel, player))
    }

    @Test
    fun `packed hunt profiles keep ordinary hunters and separate the fleeing goblin`() {
        val hellhound = Npc("npc.hellhound", here)
        val goblin = Npc("npc.godwars_goblin3", here)
        val warrior = Npc("npc.al_kharid_warrior", here)
        assertEquals("hunt.constant_melee".asRSCM(), hellhound.huntMode)
        assertEquals("hunt.cowardly".asRSCM(), goblin.huntMode)
        val retreat = checkNotNull(ServerCacheManager.getHunt("hunt.cowardly"))
        assertEquals(NpcMode.PlayerEscape, retreat.findNewMode)
        assertTrue(retreat.findKeepHunting)
        assertEquals(null, warrior.huntMode)
    }

    @Test
    fun `only the relevant world spawns receive hunt profiles`() {
        assertEquals(null, Npc("npc.gb_mossgiant", here).huntMode)
        assertEquals(null, Npc("npc.kalphite_worker", here).huntMode)
        val gorilla = Npc("npc.mm2_demon_gorilla_2_magic", here)
        assertEquals("hunt.persistent_aggressive_ranged".asRSCM(), gorilla.huntMode)
        assertEquals("quest_monkeymadness2", gorilla.type.paramOrNull(params.aggro_unless_quest))
    }

    private fun player() = Player().apply { worn = Inventory.create("inv.worn") }

    private fun Player.wear(slot: Wearpos, obj: String) {
        worn[slot.slot] = InvObj(obj, 1)
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun initCache() {
            ServerCacheManager.init(243).close()
        }
    }
}
