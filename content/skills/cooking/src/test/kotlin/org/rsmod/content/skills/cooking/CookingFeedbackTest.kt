package org.rsmod.content.skills.cooking

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.types.ObjectServerType
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import net.rsprot.protocol.game.outgoing.sound.SynthSound
import net.rsprot.protocol.game.outgoing.varp.VarpSmall
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.inv.storage.PlayerItemStorage
import org.rsmod.api.invtx.InvTransactionsScript
import org.rsmod.api.player.dialogue.align.TextAlignment
import org.rsmod.api.player.events.PlayerSkillRollEvents
import org.rsmod.api.player.events.interact.LocContentEvents
import org.rsmod.api.player.events.interact.LocEvents
import org.rsmod.api.player.events.interact.LocUCategoryEvents
import org.rsmod.api.player.events.skilling.SkillingProductPrepareEvent
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessContextFactory
import org.rsmod.api.player.stat.PlayerSkillXP
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.stats.xpmod.XpModifiers
import org.rsmod.api.table.cooking.CookingFoodsRow
import org.rsmod.coroutine.GameCoroutine
import org.rsmod.events.EventBus
import org.rsmod.game.cheat.CheatCommandMap
import org.rsmod.game.client.Client
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.InvVirtualStorageHolder
import org.rsmod.game.inv.Inventory
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.loc.LocEntity
import org.rsmod.game.queue.EngineQueueCache
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext

private var Player.streak by intVarBit("varbit.cooking_success_count")

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class CookingFeedbackTest {
    private val previousEventBus = PlayerSkillXP.eventBus

    @AfterEach
    fun tearDown() {
        PlayerSkillXP.eventBus = previousEventBus
    }

    private fun fixture(level: Int = 43) = Fixture(level)

    @Test
    fun `fire success replaces raw in a full inventory, plays fry and caps the streak at thirty`() {
        val f = fixture()
        f.player.streak = 29
        f.player.processedMapClock = 1
        for (slot in 1..27) f.player.inv[slot] = InvObj("obj.spade")
        f.player.inv[0] = InvObj("obj.raw_bass")

        f.useRawOnFire(0)
        assertEquals(1, f.player.inv.physicalCount("obj.bass"))
        assertEquals(0, f.player.inv.physicalCount("obj.raw_bass"))
        assertEquals(27, f.player.inv.physicalCount("obj.spade"))
        assertEquals(30, f.player.streak)
        assertEquals(listOf(FRY), f.fries())

        for (repeat in 1..2) {
            f.player.inv[repeat] = InvObj("obj.raw_bass")
            f.useRawOnFire(repeat)
            assertEquals(30, f.player.streak)
        }
        assertEquals(3, f.player.inv.physicalCount("obj.bass"))
        assertEquals(listOf(FRY, FRY, FRY), f.fries())
        val streakUpdates = f.messages.filterIsInstance<VarpSmall>()
            .filter { it.id == "varp.millcheck_multi".asRSCM() }
        assertEquals(listOf(60), streakUpdates.map { it.value })
    }

    @Test
    fun `fire burns reset a positive streak without resending zero for subsequent burns`() {
        val f = fixture()
        f.player.streak = 30
        f.player.processedMapClock = 1
        f.player.inv[0] = InvObj("obj.raw_bass")
        f.roll = false

        f.useRawOnFire(0)
        assertEquals(1, f.player.inv.physicalCount(f.burnt))
        assertEquals(0, f.player.inv.physicalCount("obj.raw_bass"))
        assertEquals(0, f.player.inv.physicalCount("obj.bass"))
        assertEquals(0, f.player.streak)
        assertEquals(listOf(FRY), f.fries())
        assertEquals(listOf(0), f.messages.filterIsInstance<VarpSmall>()
            .filter { it.id == "varp.millcheck_multi".asRSCM() }.map { it.value })

        f.messages.clear()
        for (slot in 1..2) {
            f.player.inv[slot] = InvObj("obj.raw_bass")
            f.useRawOnFire(slot)
            assertEquals(slot + 1, f.player.inv.physicalCount(f.burnt))
            assertEquals(0, f.player.inv.physicalCount("obj.raw_bass"))
            assertEquals(0, f.player.inv.physicalCount("obj.bass"))
            assertEquals(0, f.player.streak)
        }
        assertEquals(listOf(FRY, FRY), f.fries())
        assertTrue(f.messages.filterIsInstance<VarpSmall>()
            .none { it.id == "varp.millcheck_multi".asRSCM() })
    }

    @Test
    fun `range success with a single raw food skips the menu and counts up from zero`() {
        val f = fixture()
        f.player.inv[0] = InvObj("obj.raw_bass")

        f.opRange()
        assertEquals(1, f.player.inv.physicalCount("obj.bass"))
        assertEquals(0, f.player.inv.physicalCount("obj.raw_bass"))
        assertEquals(1, f.player.streak)
        assertEquals(listOf(FRY), f.fries())
    }

    @Test
    fun `cancelled preparation yields no product, sound, or counter change`() {
        val f = fixture()
        f.events.subscribeUnbound(SkillingProductPrepareEvent::class.java) { product.cancelled = true }
        f.player.streak = 29
        f.player.inv[0] = InvObj("obj.raw_bass")

        f.useRawOnFire(0)
        assertEquals(1, f.player.inv.physicalCount("obj.raw_bass"))
        assertEquals(0, f.player.inv.physicalCount("obj.bass"))
        assertEquals(0, f.player.inv.physicalCount(f.burnt))
        assertEquals(29, f.player.streak)
        assertTrue(f.fries().isEmpty())
    }

    @Test
    fun `fire with nothing to cook yields no product, sound, or counter change`() {
        val f = fixture()
        f.player.streak = 12

        f.run { f.events.publish(this, f.fireCook()) }
        assertEquals(0, f.player.inv.physicalCount("obj.bass"))
        assertEquals(0, f.player.inv.physicalCount(f.burnt))
        assertEquals(12, f.player.streak)
        assertTrue(f.fries().isEmpty())
    }

    private class Fixture(level: Int) {
        val messages = mutableListOf<Any>()

        var roll = true
        val events = EventBus()
        val player = Player().apply {
            client = RecordingClient(messages)
            val stat = "stat.cooking"
            statMap.setXP(stat, 0)
            statMap.setBaseLevel(stat, level.toByte())
            statMap.setCurrentLevel(stat, level.toByte())
            inv = Inventory(checkNotNull(ServerCacheManager.getInventory("inv.inv".asRSCM())), arrayOfNulls(28))
            worn = Inventory(checkNotNull(ServerCacheManager.getInventory("inv.worn".asRSCM())), arrayOfNulls(14))
        }
        private val coroutine = GameCoroutine("cooking-feedback-test")
        private val context = ProtectedAccessContextFactory.empty().copy(
            getEventBus = { events }, getAlignment = { TextAlignment() },
        )
        private val raw = checkNotNull(ServerCacheManager.getItem("obj.raw_bass".asRSCM()))
        val burnt = CookingFoodsRow.all().single { it.raw.id == raw.id }.burnt.internalName
        private val fire = checkNotNull(ServerCacheManager.getObject("loc.fire_cook".asRSCM()))
        private val range = checkNotNull(ServerCacheManager.getObject("loc.range".asRSCM()))

        init {
            PlayerSkillXP.eventBus = events
            events.subscribeUnbound(PlayerSkillRollEvents.Modify::class.java) { success = roll }
            with(CookingEvents(XpModifiers(emptySet()))) {
                ScriptContext(events, CheatCommandMap(), EngineQueueCache()).startup()
            }
        }

        fun fries() = messages.filterIsInstance<SynthSound>().map { it.id }

        fun useRawOnFire(slot: Int) = run {
            val loc = bound(fire)
            assertTrue(events.publish(this, LocUCategoryEvents.Op(loc, loc, fire, raw, slot)))
        }

        fun opRange() = run {
            val loc = bound(range)
            assertTrue(events.publish(this, LocContentEvents.Op1(loc, loc, range, range.contentGroup)))
        }

        fun fireCook(): LocEvents.Op1 {
            val type = checkNotNull(ServerCacheManager.getObject("loc.fire_cook".asRSCM()))
            val loc = bound(type)
            return LocEvents.Op1(loc, loc, type)
        }

        private fun bound(type: ObjectServerType) =
            BoundLocInfo(CoordGrid(3200, 3200, 0), LocEntity(type.id, 10, 0), 0, 1, 1, 0)

        fun run(action: suspend ProtectedAccess.() -> Unit) {
            player.activeCoroutine = coroutine
            val access = ProtectedAccess(player, coroutine, context)
            var outcome: Result<Unit>? = null
            val body: suspend () -> Unit = { access.action() }
            body.startCoroutine(object : Continuation<Unit> {
                override val context = EmptyCoroutineContext
                override fun resumeWith(result: Result<Unit>) { outcome = result }
            })
            checkNotNull(outcome).getOrThrow()
        }
    }

    private class RecordingClient(private val messages: MutableList<Any>) : Client<Any, Any> {
        override fun write(message: Any) { messages += message }
        override fun close() {}
        override fun read(player: Player) {}
        override fun flush() {}
        override fun flushHighPriority() {}
        override fun unregister(service: Any, player: Player) {}
    }

    companion object {
        private val FRY get() = "synth.fry".asRSCM()
        private val RESTORED = mutableListOf<() -> Unit>()

        @OptIn(InternalApi::class)
        @JvmStatic @BeforeAll fun cache() {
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

        @JvmStatic @AfterAll fun restore() {
            RESTORED.asReversed().forEach { it() }
            RESTORED.clear()
        }
    }
}
