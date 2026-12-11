package org.rsmod.content.generic.npcs.sheep

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.inv.storage.PlayerItemStorage
import org.rsmod.api.invtx.InvTransactionsScript
import org.rsmod.api.player.dialogue.align.TextAlignment
import org.rsmod.api.player.events.interact.NpcContentEvents
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessContextFactory
import org.rsmod.api.random.DefaultGameRandom
import org.rsmod.api.registry.obj.ObjRegistry
import org.rsmod.api.registry.zone.ZoneUpdateMap
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.repo.world.WorldRepository
import org.rsmod.coroutine.GameCoroutine
import org.rsmod.events.EventBus
import org.rsmod.game.MapClock
import org.rsmod.game.cheat.CheatCommandMap
import org.rsmod.game.client.Client
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.npc.NoopNpcInfo
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.InvVirtualStorageHolder
import org.rsmod.game.inv.Inventory
import org.rsmod.game.queue.EngineQueueCache
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class SheepTest {
    @Test
    fun `two players shearing one sheep on the same cycle get one wool`() {
        val f = Fixture()
        val a = f.player(1)
        val b = f.player(2)
        f.start(a)
        f.start(b)
        f.finish(a, b)
        assertEquals(1, f.wool(a, b))
        assertEquals(SHEARED.asRSCM(RSCMType.NPC), f.sheep.visType.id)
    }

    @Test
    fun `a sheared sheep gives nothing until it regrows and then gives one more`() {
        val f = Fixture()
        val a = f.player(1)
        val b = f.player(2)
        f.start(a)
        f.start(b)
        f.finish(a, b)
        assertEquals(1, f.wool(a, b))

        f.start(a)
        f.finish(a)
        f.start(b)
        f.finish(b)
        assertEquals(1, f.wool(a, b))
        assertEquals(SHEARED.asRSCM(RSCMType.NPC), f.sheep.visType.id)

        f.regrow()
        assertEquals(UNSHEARED.asRSCM(RSCMType.NPC), f.sheep.visType.id)
        f.start(a)
        f.start(b)
        f.finish(a, b)
        assertEquals(2, f.wool(a, b))
        assertEquals(SHEARED.asRSCM(RSCMType.NPC), f.sheep.visType.id)
    }

    @Test
    fun `wool that does not fit is dropped once and the sheep is sheared`() {
        val f = Fixture()
        val a = f.player(1)
        val b = f.player(2)
        for (player in listOf(a, b)) {
            for (slot in 1 until player.inv.size) {
                player.inv[slot] = InvObj(LOGS)
            }
        }
        f.start(a)
        f.start(b)
        f.finish(a, b)
        assertEquals(0, a.inv.count(WOOL) + b.inv.count(WOOL))
        assertEquals(1, f.ground())
        assertEquals(SHEARED.asRSCM(RSCMType.NPC), f.sheep.visType.id)
    }

    private class Fixture {
        private val clock = MapClock(100)
        private val objRegistry = ObjRegistry(ZoneUpdateMap())
        private val objRepo = ObjRepository(clock, objRegistry)
        private val events = EventBus()
        private val context =
            ProtectedAccessContextFactory.empty().copy(
                getEventBus = { events },
                getAlignment = { TextAlignment() },
            )
        private val coroutines = mutableMapOf<Player, GameCoroutine>()
        private val results = mutableMapOf<Player, Result<Unit>?>()

        @OptIn(InternalApi::class)
        val sheep =
            Npc("npc.sheepunsheered", COORDS).apply {
                slotId = 1
                infoProtocol = NoopNpcInfo
                currentMapClock = clock.cycle
                processedMapClock = clock.cycle
                assignUid()
            }

        init {
            val sheepScript =
                Sheep(objRepo, WorldRepository(ZoneUpdateMap()), DefaultGameRandom(1L))
            with(sheepScript) { ScriptContext(events, CheatCommandMap(), EngineQueueCache()).startup() }
        }

        @OptIn(InternalApi::class)
        fun player(slot: Int): Player {
            val player =
                Player().apply {
                    client = SilentClient()
                    uuid = 7000L + slot
                    observerUUID = 7000L + slot
                    slotId = slot
                    assignUid()
                    coords = COORDS
                    currentMapClock = clock.cycle
                    processedMapClock = clock.cycle
                    inv = Inventory(checkNotNull(ServerCacheManager.getInventory("inv.inv".asRSCM())), arrayOfNulls(28))
                    worn = Inventory(checkNotNull(ServerCacheManager.getInventory("inv.worn".asRSCM())), arrayOfNulls(14))
                }
            player.inv[0] = InvObj("obj.shears")
            coroutines[player] = GameCoroutine("sheep-test-$slot")
            return player
        }

        fun wool(vararg players: Player): Int = players.sumOf { it.inv.count(WOOL) } + ground()

        fun ground(): Int = objRegistry.findAll(COORDS).filter { it.type == WOOL.asRSCM() }.sumOf { it.count }

        fun regrow() {
            val at = sheep.lifecycleChangeCycle
            assertTrue(at > clock.cycle, "sheared sheep must have a pending regrowth")
            while (clock.cycle < at) {
                clock.tick()
            }
            sheep.currentMapClock = clock.cycle
            sheep.resetTransmog()
        }

        fun start(player: Player) {
            val coroutine = coroutines.getValue(player)
            results[player] = null
            player.currentMapClock = clock.cycle
            player.processedMapClock = clock.cycle
            player.activeCoroutine = coroutine
            val access = ProtectedAccess(player, coroutine, context)
            val event = NpcContentEvents.Op1(sheep, sheep.visType.contentGroup)
            val body: suspend () -> Unit = { events.publish(access, event) }
            body.startCoroutine(
                object : Continuation<Unit> {
                    override val context = EmptyCoroutineContext

                    override fun resumeWith(result: Result<Unit>) {
                        results[player] = result
                    }
                }
            )
            results[player]?.getOrThrow()
        }

        fun finish(vararg players: Player) {
            repeat(50) {
                if (players.all { coroutines.getValue(it).isIdle }) return
                clock.tick()
                sheep.currentMapClock = clock.cycle
                for (player in players) {
                    val coroutine = coroutines.getValue(player)
                    if (coroutine.isIdle) continue
                    player.currentMapClock = clock.cycle
                    player.processedMapClock = clock.cycle
                    coroutine.advance()
                    results[player]?.getOrThrow()
                }
            }
            fail<Unit>("Shearing did not finish")
        }
    }

    private class SilentClient : Client<Any, Any> {
        override fun write(message: Any) {}

        override fun close() {}

        override fun read(player: Player) {}

        override fun flush() {}

        override fun flushHighPriority() {}

        override fun unregister(service: Any, player: Player) {}
    }

    companion object {
        private const val WOOL = "obj.wool"
        private const val LOGS = "obj.logs"
        private val COORDS = CoordGrid(3201, 3268, 0)
        private const val UNSHEARED = "npc.sheepunsheered"
        private const val SHEARED = "npc.sheepsheered"
        private val restored = mutableListOf<() -> Unit>()

        @OptIn(InternalApi::class)
        @JvmStatic
        @BeforeAll
        fun cache() {
            ServerCacheManager.init(240).close()
            for ((owner, name) in
                listOf(
                    "org.rsmod.api.invtx.InvTransactionsScriptKt" to "cachedInventoryTransactions",
                    "org.rsmod.api.invtx.VirtualInvTransactionsKt" to "cachedPlayerItemStorage",
                )) {
                val field = Class.forName(owner).getDeclaredField(name).apply { isAccessible = true }
                val old = field.get(null)
                restored += { field.set(null, old) }
            }
            val oldStorage = InvVirtualStorageHolder.instance
            restored += { InvVirtualStorageHolder.instance = oldStorage }
            with(InvTransactionsScript(PlayerItemStorage(emptySet()))) {
                ScriptContext(EventBus(), CheatCommandMap(), EngineQueueCache()).startup()
            }
        }

        @JvmStatic
        @AfterAll
        fun restore() {
            restored.asReversed().forEach { it() }
            restored.clear()
        }
    }
}
