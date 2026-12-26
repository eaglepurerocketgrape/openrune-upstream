package org.rsmod.content.minigames.gauntlet

import com.fasterxml.jackson.databind.ObjectMapper
import com.google.inject.AbstractModule
import dev.openrune.util.Wearpos
import dev.or2.central.account.AccountData
import dev.or2.central.account.CharacterData
import dev.or2.sql.OpenRuneSql
import io.mockk.every
import io.mockk.mockk
import java.sql.PreparedStatement
import java.sql.ResultSet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.account.character.CharacterAccountLoginSegment
import org.rsmod.api.account.character.inv.CharacterInventoryApplier
import org.rsmod.api.account.character.inv.CharacterInventoryData
import org.rsmod.api.account.character.inv.CharacterInventoryPipeline
import org.rsmod.api.account.character.main.CharacterAccountApplier
import org.rsmod.api.account.character.main.CharacterAccountRepository
import org.rsmod.api.bossbar.plugin.BossHpBarScript
import org.rsmod.api.db.DatabaseConnection
import org.rsmod.api.inv.map.InvMapInitScript
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.minigames.gauntlet.hunllef.HunllefFloor
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj

class GauntletRecoveryTest {
    @Test
    fun GameTestState.`login restores held items to their slots exactly once`() = runRecoveryTest {
        player.fillInv(InvObj("obj.bones"))
        player.inv[27] = InvObj("obj.coins", Int.MAX_VALUE)
        player.worn[Wearpos.RightHand.slot] = InvObj("obj.bronze_sword")
        val carried = player.inv.objs.toList()
        val worn = player.worn.objs.toList()

        GauntletHolding.store(player)
        GauntletHolding.giveStartingKit(player, GauntletMode.CORRUPTED)
        player.inGauntlet = true
        player.gauntletCorrupted = true
        player.gauntletBossStarted = true
        player.gauntletStart = 17
        player.gauntletPoints = 20

        var current = player
        repeat(2) {
            current = reload(current)
            assertEquals(carried, current.inv.objs.toList())
            assertEquals(worn, current.worn.objs.toList())
            assertNull(current.invMap[HOLDING])
            assertFalse(current.holdingInventory)
            assertFalse(current.inGauntlet)
            assertFalse(current.gauntletCorrupted)
            assertFalse(current.gauntletBossStarted)
            assertEquals(0, current.gauntletStart)
            assertEquals(0, current.gauntletPoints)
        }
    }

    @Test
    fun GameTestState.`a saved run started with no items still discards its kit`() = runRecoveryTest {
        GauntletHolding.store(player)
        GauntletHolding.giveStartingKit(player, GauntletMode.NORMAL)

        val restored = reload(player)

        assertTrue(restored.inv.isEmpty())
        assertTrue(restored.worn.isEmpty())
        assertNull(restored.invMap[HOLDING])
        assertFalse(restored.holdingInventory)
    }

    @Test
    fun GameTestState.`a legacy holding flag does not erase current items`() = runRecoveryTest {
        val coins = InvObj("obj.coins", 27)
        val sword = InvObj("obj.bronze_sword")
        player.inv[8] = coins
        player.worn[Wearpos.RightHand.slot] = sword
        player.holdingInventory = true
        player.inGauntlet = true

        val restored = reload(player)

        assertEquals(coins, restored.inv[8])
        assertEquals(sword, restored.worn[Wearpos.RightHand.slot])
        assertNull(restored.invMap[HOLDING])
        assertFalse(restored.holdingInventory)
        assertFalse(restored.inGauntlet)
    }

    private fun GameTestState.runRecoveryTest(body: GameTestScope.() -> Unit) {
        val module = object : AbstractModule() {
            override fun configure() {
                bind(GauntletRuns::class.java).toInstance(mockk {
                    every { runFor(any<Player>()) } returns null
                })
                bind(GauntletBossEntry::class.java).toInstance(mockk())
                bind(BossHpBarScript::class.java).toInstance(mockk())
                bind(HunllefFloor::class.java).toInstance(mockk())
            }
        }
        runInjectedGameTest(GauntletLifecycle::class, module, GauntletLifecycle::class, InvMapInitScript::class) {
            body()
        }
    }

    private fun GameTestScope.reload(source: Player): Player {
        val accountApplier = CharacterAccountApplier()
        val save = CharacterAccountRepository(ObjectMapper(), accountApplier).capture(source)
        val character = mockk<CharacterData>(relaxed = true) { every { varps } returns save.varps }
        val account = mockk<AccountData>(relaxed = true) {
            every { characterData } returns character
            every { trustedDevices } returns emptyList()
        }
        val invApplier = CharacterInventoryApplier()
        val rows = InventoryRows(source.characterId)
        CharacterInventoryPipeline(invApplier).capture(source).save(rows.connection, source.characterId)
        val restored = Player()
        accountApplier.apply(restored, CharacterAccountLoginSegment(account))
        invApplier.apply(restored, CharacterInventoryData(rows.inventories.values.toList()))
        val uuid = source.uuid
        unregisterPlayer(source)
        return registerPlayer(player = restored, uuid = uuid)
    }

    private class InventoryRows(private val characterId: Int) {
        val inventories = mutableMapOf<String, CharacterInventoryData.Inventory>()
        val connection = mockk<DatabaseConnection> {
            every { prepareStatement(any()) } answers { statement(firstArg()) }
        }

        private fun statement(sql: String): PreparedStatement {
            val params = mutableMapOf<Int, Any>()
            return mockk(relaxed = true) {
                every { setInt(any(), any()) } answers { params[firstArg()] = secondArg<Int>() }
                every { setString(any(), any()) } answers { params[firstArg()] = secondArg<String>() }
                if (sql == SELECT_INVENTORY) {
                    every { executeQuery() } answers {
                        val key = params.getValue(2) as String
                        inventories[key] = CharacterInventoryData.Inventory(characterId, key, key)
                        mockk<ResultSet>(relaxed = true) {
                            every { next() } returns true
                            every { getInt("character_id") } returns characterId
                            every { getString("inv") } returns key
                        }
                    }
                }
                if (sql == UPSERT_ITEM) {
                    every { addBatch() } answers {
                        val key = params.getValue(2) as String
                        val slot = params.getValue(3) as Int
                        inventories.getValue(key).objs[slot] = CharacterInventoryData.Obj(
                            params.getValue(4) as String,
                            params.getValue(5) as Int,
                            params.getValue(6) as Int,
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val HOLDING = "inv.gauntlet_holding"
        val SELECT_INVENTORY = OpenRuneSql.text("game/inventory/select_inventory_id.sql")
        val UPSERT_ITEM = OpenRuneSql.text("game/inventory/upsert_inventory_obj.sql")
    }
}
