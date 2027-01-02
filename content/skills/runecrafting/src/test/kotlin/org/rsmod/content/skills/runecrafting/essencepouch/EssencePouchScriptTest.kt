package org.rsmod.content.skills.runecrafting.essencepouch

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import net.rsprot.protocol.game.outgoing.misc.player.MessageGame
import net.rsprot.protocol.game.outgoing.varp.VarpSmall
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.inv.storage.PlayerItemStorage
import org.rsmod.api.invtx.InvTransactionsScript
import org.rsmod.api.player.events.interact.HeldObjEvents
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessContextFactory
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.random.DefaultGameRandom
import org.rsmod.content.skills.runecrafting.colossalPouchDegradeThreshold
import org.rsmod.content.skills.runecrafting.essencepouch.EssencePouch.Tier
import org.rsmod.coroutine.GameCoroutine
import org.rsmod.events.EventBus
import org.rsmod.game.cheat.CheatCommandMap
import org.rsmod.game.client.Client
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.player.SessionStateEvent
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.InvVirtualStorageHolder
import org.rsmod.game.inv.Inventory
import org.rsmod.game.queue.EngineQueueCache
import org.rsmod.plugin.scripts.ScriptContext

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class EssencePouchScriptTest {
    @Test
    fun `empty transfers only what fits and clears just its own type without success chat`() {
        val guardian = EssencePouch.GUARDIAN_ESSENCE
        val pure = EssencePouch.PURE_ESSENCE
        val f = Fixture()
        val player = f.player
        f.give(Tier.Small.intactItem)
        f.give(Tier.Medium.intactItem)
        f.give(guardian)
        f.pouchOp(0)
        f.give(guardian)
        f.give(guardian)
        f.give(pure)
        f.pouchOp(0)
        f.pouchOp(1)
        assertEquals(3, EssencePouch.storedAmount(player, Tier.Small))
        assertEquals(4, player.vars["varbit.small_essence_pouch_type"])
        assertEquals(2, player.vars["varbit.medium_essence_pouch_type"])

        f.fill()
        f.pouchOp(0)
        assertEquals(0, f.count(guardian))
        assertEquals(3, EssencePouch.storedAmount(player, Tier.Small))
        assertEquals(4, player.vars["varbit.small_essence_pouch_type"])

        f.packets.clear()
        f.pouchOp(0, alternate = true)
        assertEquals(
            "You do not have any essence to fill your pouch with.",
            f.packets.filterIsInstance<MessageGame>().single().message,
        )
        assertEquals(3, EssencePouch.storedAmount(player, Tier.Small))

        player.inv[27] = null
        f.packets.clear()
        f.pouchOp(0)
        assertEquals(1, f.count(guardian))
        assertEquals(2, EssencePouch.storedAmount(player, Tier.Small))
        assertEquals(4, player.vars["varbit.small_essence_pouch_type"])
        assertEquals(emptyList<MessageGame>(), f.packets.filterIsInstance<MessageGame>())

        player.inv[25] = null
        player.inv[26] = null
        f.packets.clear()
        f.pouchOp(0, alternate = true)
        assertEquals(3, f.count(guardian))
        assertEquals(0, EssencePouch.storedAmount(player, Tier.Small))
        assertEquals(0, player.vars["varbit.small_essence_pouch_type"])
        assertEquals(2, player.vars["varbit.medium_essence_pouch_type"])
        val typeVarp = "varp.abyssal_pouches2".asRSCM(RSCMType.VARP)
        val typePacket = f.packets.filterIsInstance<VarpSmall>().single { it.id == typeVarp }
        assertEquals(player.vars["varp.abyssal_pouches2"], typePacket.value)
        assertEquals(emptyList<MessageGame>(), f.packets.filterIsInstance<MessageGame>())

        f.pouchOp(0, alternate = true)
        assertEquals(3, f.count(guardian))
        assertEquals(0, EssencePouch.storedAmount(player, Tier.Small))
    }

    @Test
    fun `login restores a saved colossal type and its scaled menu still empties`() {
        val pure = EssencePouch.PURE_ESSENCE
        val f = Fixture()
        val player = f.player
        player.statMap.setBaseLevel(STAT, 50)
        player.colossalPouchDegradeThreshold = 600
        VarPlayerIntMapSetter.set(player, "varbit.colossal_essence_pouch", 12)
        VarPlayerIntMapSetter.set(
            player,
            "varp.rcu_pouch_essence_type_colossal",
            pure.asRSCM(RSCMType.OBJ),
        )
        f.give(Tier.Colossal.intactItem)
        f.give(pure)

        f.events.publish(SessionStateEvent.Login(player))
        assertEquals(2, player.vars["varbit.colossal_essence_pouch_type"])
        f.pouchOp(0)

        assertEquals(13, f.count(pure))
        assertEquals(0, EssencePouch.storedAmount(player, Tier.Colossal))
        assertEquals(0, player.vars["varbit.colossal_essence_pouch_type"])
    }

    @OptIn(InternalApi::class)
    private class Fixture {
        val packets = mutableListOf<Any>()
        val events = EventBus()
        val player = Player().apply {
            client = RecordingClient(packets)
            uuid = 812L
            slotId = 1
            assignUid()
            currentMapClock = 100
            processedMapClock = 100
            inv = Inventory("inv.inv", 28).also { it.owner = this }
            worn = Inventory("inv.worn", 14)
            statMap.setXP(STAT, 13_034_431)
            statMap.setBaseLevel(STAT, 99)
            statMap.setCurrentLevel(STAT, 99)
        }
        private val coroutine = GameCoroutine("essence-pouch-test")
        private val context =
            ProtectedAccessContextFactory.empty()
                .copy(getEventBus = { events }, getRandom = { DefaultGameRandom(1) })

        init {
            with(EssencePouchScript()) {
                ScriptContext(events, CheatCommandMap(), EngineQueueCache()).startup()
            }
        }

        fun pouchOp(slot: Int, alternate: Boolean = false) = run {
            val obj = checkNotNull(inv[slot])
            val type = checkNotNull(ServerCacheManager.getItem(obj.id))
            val event =
                if (alternate) HeldObjEvents.Op3(slot, obj, type, inv)
                else HeldObjEvents.Op1(slot, obj, type, inv)
            check(events.publish(this, event))
        }

        fun count(obj: String) = player.inv.physicalCount(obj)
        fun give(obj: String, count: Int = 1) {
            player.inv[player.inv.indices.first { player.inv[it] == null }] = InvObj(obj, count)
        }
        fun fill() {
            player.inv.indices.filter { player.inv[it] == null }.forEach { player.inv[it] = InvObj("obj.spade") }
        }

        private fun run(action: suspend ProtectedAccess.() -> Unit) {
            player.activeCoroutine = coroutine
            val access = ProtectedAccess(player, coroutine, context)
            var outcome: Result<Unit>? = null
            val body: suspend () -> Unit = { access.action() }
            body.startCoroutine(object : Continuation<Unit> {
                override val context = EmptyCoroutineContext
                override fun resumeWith(result: Result<Unit>) { outcome = result }
            })
            checkNotNull(outcome) { "Unexpected gameplay suspension" }.getOrThrow()
        }
    }

    private class RecordingClient(private val packets: MutableList<Any>) : Client<Any, Any> {
        override fun write(message: Any) {
            packets += message
        }
        override fun close() {}
        override fun read(player: Player) {}
        override fun flush() {}
        override fun flushHighPriority() {}
        override fun unregister(service: Any, player: Player) {}
    }

    companion object {
        private const val STAT = "stat.runecrafting"
        private val RESTORED = mutableListOf<() -> Unit>()

        @OptIn(InternalApi::class)
        @JvmStatic
        @BeforeAll
        fun cache() {
            val root = generateSequence(Path.of("").toAbsolutePath()) { it.parent }
                .first { Files.isRegularFile(it.resolve("game.yml")) }
            val revision = Files.readAllLines(root.resolve("game.yml"))
                .first { it.startsWith("revision:") }.substringAfter(':').trim().substringBefore('.').toInt()
            ServerCacheManager.init(revision).close()
            for ((owner, name) in listOf(
                "org.rsmod.api.invtx.InvTransactionsScriptKt" to "cachedInventoryTransactions",
                "org.rsmod.api.invtx.VirtualInvTransactionsKt" to "cachedPlayerItemStorage",
            )) {
                val field = Class.forName(owner).getDeclaredField(name).apply { isAccessible = true }
                val old = field.get(null)
                RESTORED += { field.set(null, old) }
            }
            val oldStorage = InvVirtualStorageHolder.instance
            RESTORED += { InvVirtualStorageHolder.instance = oldStorage }
            with(InvTransactionsScript(PlayerItemStorage(emptySet()))) {
                ScriptContext(EventBus(), CheatCommandMap(), EngineQueueCache()).startup()
            }
        }

        @JvmStatic
        @AfterAll
        fun restore() {
            RESTORED.asReversed().forEach { it() }
            RESTORED.clear()
        }
    }
}
