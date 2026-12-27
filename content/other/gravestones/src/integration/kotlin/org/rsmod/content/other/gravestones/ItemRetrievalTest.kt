package org.rsmod.content.other.gravestones

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import dev.openrune.ServerCacheManager
import dev.openrune.types.aconverted.interf.IfButtonOp
import jakarta.inject.Inject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.raids.toa.raid.ToaRetrievalService
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory

@Execution(ExecutionMode.SAME_THREAD)
class ItemRetrievalTest {
    @Test
    fun GameTestState.`take all keeps the charged remainder and still takes other items that fit`() {
        val charged = InvObj("obj.cowbell_amulet", vars = 1000)
        val coins = InvObj("obj.coins", 25)
        runRetrievalTest(charged.copy(count = 3), coins) { storage ->
            player.fillInv()
            player.inv[0] = coins
            player.inv[1] = null
            player.inv[2] = null
            val takeAll = ServerCacheManager.fromComponent(ItemRetrieval.BUTTON)

            player.ifButton(takeAll)
            advance()

            assertEquals(List(2) { charged }, player.inv.objs.slice(1..2))
            assertEquals(50, player.inv.count("obj.coins"))
            assertEquals(listOf(charged), storage.filterNotNull { true })

            val fullInventory = player.inv.objs.toList()
            player.ifButton(takeAll)
            advance()

            assertEquals(fullInventory, player.inv.objs.toList())
            assertEquals(listOf(charged), storage.filterNotNull { true })
        }
    }

    @Test
    fun GameTestState.`taking a grouped slot retrieves every copy with its original charges`() {
        val charged = InvObj("obj.cowbell_amulet", vars = 1000)
        val otherCharge = charged.copy(vars = 500)
        runRetrievalTest(charged.copy(count = 2), otherCharge.copy(count = 2)) { storage ->
            val items = ServerCacheManager.fromComponent(ItemRetrieval.ITEMS)

            player.ifButton(items, comsub = 0, op = IfButtonOp.Op2, obj = charged.id)
            advance()

            val retrieved = listOf(charged, charged, otherCharge, otherCharge)
            assertEquals(retrieved, player.inv.filterNotNull { true })
            assertTrue(storage.isEmpty())

            player.ifButton(items, comsub = 0, op = IfButtonOp.Op2, obj = charged.id)
            advance()

            assertEquals(retrieved, player.inv.filterNotNull { true })
        }
    }

    private fun GameTestState.runRetrievalTest(
        vararg contents: InvObj,
        body: GameTestScope.(Inventory) -> Unit,
    ) =
        runInjectedGameTest(Deps::class, RetrievalModule(), ItemRetrievalScript::class) { deps ->
            val storage = deps.service.storage(player)
            for ((slot, obj) in contents.withIndex()) {
                storage[slot] = obj
            }
            player.withProtectedAccess { with(deps.retrieval) { open(deps.service) } }
            body(storage)
        }

    class Deps @Inject constructor(val retrieval: ItemRetrieval, val service: ToaRetrievalService)

    private class RetrievalModule : AbstractModule() {
        override fun configure() {
            Multibinder.newSetBinder(binder(), RetrievalService::class.java)
                .addBinding()
                .to(ToaRetrievalService::class.java)
        }
    }
}
