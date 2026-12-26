package org.rsmod.content.skills.runecrafting.action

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
import org.rsmod.api.random.GameRandom
import org.rsmod.api.stats.xpmod.XpModifiers
import org.rsmod.api.table.ComboruneRecipeRow
import org.rsmod.api.table.runecrafting.RunecraftingRunesRow
import org.rsmod.content.skills.runecrafting.action.RunecraftAction.craftAether
import org.rsmod.content.skills.runecrafting.action.RunecraftAction.craftCombination
import org.rsmod.content.skills.runecrafting.action.RunecraftAction.craftRune
import org.rsmod.content.skills.runecrafting.colossalPouchDegradeThreshold
import org.rsmod.content.skills.runecrafting.essencepouch.EssencePouch
import org.rsmod.content.skills.runecrafting.essencepouch.EssencePouch.Tier
import org.rsmod.content.skills.runecrafting.essencepouch.EssencePouchScript
import org.rsmod.content.skills.runecrafting.essencepouch.EssencePouchStorageHook
import org.rsmod.content.skills.runecrafting.giantPouchDegradeThreshold
import org.rsmod.content.skills.runecrafting.largePouchDegradeThreshold
import org.rsmod.content.skills.runecrafting.magicImbueActive
import org.rsmod.content.skills.runecrafting.mediumPouchDegradeThreshold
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
class RunecraftActionTest {
    @Test
    fun `multiple air runes grant XP per pure essence`() {
        val f = Fixture()
        f.give(EssencePouch.PURE_ESSENCE)
        f.air()
        assertEquals(10, f.count(AIR))
        assertEquals(0, f.count(EssencePouch.PURE_ESSENCE))
        assertEquals(50, f.fineXp())
    }

    @Test
    fun `daeyalt bonus applies to essence XP not rune output`() {
        val f = Fixture()
        f.give(EssencePouch.DAEYALT_ESSENCE)
        f.air()
        assertEquals(10, f.count(AIR))
        assertEquals(0, f.count(EssencePouch.DAEYALT_ESSENCE))
        assertEquals(75, f.fineXp())
    }

    @Test
    fun `one extract is consumed once and cannot boost the next craft`() {
        val f = Fixture()
        repeat(2) { f.give(EssencePouch.PURE_ESSENCE) }
        f.give(WARPED)
        f.air()
        assertEquals(270, f.count(AIR))
        assertEquals(0, f.count(WARPED))
        assertEquals(0, f.count(EssencePouch.PURE_ESSENCE))
        assertEquals(100, f.fineXp())
        f.give(EssencePouch.PURE_ESSENCE)
        f.air()
        assertEquals(280, f.count(AIR))
        assertEquals(150, f.fineXp())
    }

    @Test
    fun `extract consumption is capped by essence even in a full inventory`() {
        val f = Fixture()
        repeat(2) { f.give(EssencePouch.PURE_ESSENCE) }
        f.give(WARPED, 3)
        f.fill()
        f.air()
        assertEquals(520, f.count(AIR))
        assertEquals(1, f.count(WARPED))
        assertEquals(0, f.count(EssencePouch.PURE_ESSENCE))
        assertEquals(25, f.count("obj.spade"))
        assertEquals(100, f.fineXp())
    }

    @Test
    fun `overflow rolls back essence and extract without XP`() {
        val f = Fixture()
        f.give(EssencePouch.PURE_ESSENCE)
        f.give(WARPED)
        f.give(AIR, Int.MAX_VALUE)
        f.fill()
        val before = f.snapshot()
        f.air()
        assertEquals(before, f.snapshot())
        assertEquals(0, f.fineXp())
    }

    @Test
    fun `combination extracts only boost successful combinations and do not grant XP`() {
        val f = Fixture(success = true)
        repeat(2) { f.give(EssencePouch.PURE_ESSENCE) }
        f.give("obj.waterrune", 2)
        f.give("obj.water_talisman")
        f.give(TWISTED, 3)
        f.combo()
        assertEquals(122, f.count("obj.mistrune"))
        assertEquals(1, f.count(TWISTED))
        assertEquals(0, f.count(EssencePouch.PURE_ESSENCE))
        assertEquals(0, f.count("obj.waterrune"))
        assertEquals(0, f.count("obj.water_talisman"))
        assertEquals(160, f.fineXp())
    }

    @Test
    fun `failed combinations do not consume extracts or award runes`() {
        val f = Fixture(success = false)
        f.give(EssencePouch.PURE_ESSENCE)
        f.give("obj.waterrune")
        f.give("obj.water_talisman")
        f.give(TWISTED)
        f.combo()
        assertEquals(1, f.count(TWISTED))
        assertEquals(0, f.count("obj.mistrune"))
        assertEquals(0, f.count(EssencePouch.PURE_ESSENCE))
        assertEquals(0, f.count("obj.waterrune"))
        assertEquals(0, f.count("obj.water_talisman"))
        assertEquals(0, f.fineXp())
    }

    @Test
    fun `combinations without a talisman take nothing unless Magic Imbue is active`() {
        val f = Fixture(success = true)
        repeat(2) { f.give(EssencePouch.PURE_ESSENCE) }
        f.give("obj.waterrune", 3)
        val before = f.snapshot()
        f.combo()
        assertEquals(before, f.snapshot())
        assertEquals(0, f.fineXp())

        f.player.magicImbueActive = 1
        f.combo()
        assertEquals(2, f.count("obj.mistrune"))
        assertEquals(0, f.count(EssencePouch.PURE_ESSENCE))
        assertEquals(1, f.count("obj.waterrune"))
        assertEquals(160, f.fineXp())
    }

    @Test
    fun `aether extract is consumed for its incremental rune bonus`() {
        val baseline = Fixture()
        val boosted = Fixture()
        boosted.give("obj.scar_extract_scarred")
        for (f in listOf(baseline, boosted)) {
            repeat(2) { f.give(EssencePouch.GUARDIAN_ESSENCE) }
            f.give("obj.soulrune", 2)
            f.give("obj.cosmic_soul_catalyst", 100)
            f.run { craftAether(XP_MODS) }
            assertEquals(0, f.count(EssencePouch.GUARDIAN_ESSENCE))
            assertEquals(0, f.count("obj.soulrune"))
        }
        assertEquals(60, boosted.count("obj.aetherrune") - baseline.count("obj.aetherrune"))
        assertEquals(0, boosted.count("obj.scar_extract_scarred"))
    }

    @Test
    fun `banked pouch does not supply essence to the altar`() {
        val f = Fixture()
        val player = f.player
        val mediumPouch = checkNotNull(Tier.Medium.degradedItem)
        val essence = EssencePouch.PURE_ESSENCE
        f.give(Tier.Small.intactItem)
        f.run { bank[0] = InvObj(mediumPouch) }
        EssencePouch.depositUpTo(player, Tier.Medium, 3)
        EssencePouch.setStoredEssenceType(player, Tier.Medium, essence)

        assertEquals(0, EssencePouch.storedAmountForType(player, essence))
        assertEquals(0, EssencePouch.removeStoredForType(player, essence, 3))
        assertEquals(3, EssencePouch.storedAmount(player, Tier.Medium))
        assertEquals(essence, EssencePouch.storedEssenceTypeName(player, Tier.Medium))

        f.give(essence)
        f.air()
        assertEquals(10, f.count(AIR))
        assertEquals(0, f.count(essence))
        assertEquals(3, EssencePouch.storedAmount(player, Tier.Medium))
    }

    @Test
    fun `repair preserves essence in degraded and intact pouches`() {
        val f = Fixture()
        val player = f.player
        player.mediumPouchDegradeThreshold = 400
        player.largePouchDegradeThreshold = 400
        player.giantPouchDegradeThreshold = 100
        f.give(checkNotNull(Tier.Medium.degradedItem))
        f.give(Tier.Giant.intactItem)
        f.fill()

        EssencePouch.depositUpTo(player, Tier.Medium, 3)
        EssencePouch.setStoredEssenceType(player, Tier.Medium, EssencePouch.PURE_ESSENCE)
        EssencePouch.depositUpTo(player, Tier.Giant, 5)
        EssencePouch.setStoredEssenceType(player, Tier.Giant, EssencePouch.DAEYALT_ESSENCE)

        f.run {
            bank[0] = InvObj(checkNotNull(Tier.Large.degradedItem))
            repeat(2) {
                EssencePouch.repairPouches(this, includeColossal = false)

                assertEquals(Tier.Medium.intactItem.asRSCM(), inv[0]?.id)
                assertEquals(Tier.Giant.intactItem.asRSCM(), inv[1]?.id)
                assertEquals(Tier.Large.intactItem.asRSCM(), bank[0]?.id)
                assertEquals(0, player.mediumPouchDegradeThreshold)
                assertEquals(0, player.largePouchDegradeThreshold)
                assertEquals(0, player.giantPouchDegradeThreshold)
                assertEquals(3, EssencePouch.storedAmount(player, Tier.Medium))
                assertEquals(5, EssencePouch.storedAmount(player, Tier.Giant))
                assertEquals(EssencePouch.PURE_ESSENCE, EssencePouch.storedEssenceTypeName(player, Tier.Medium))
                assertEquals(EssencePouch.DAEYALT_ESSENCE, EssencePouch.storedEssenceTypeName(player, Tier.Giant))
            }
        }
    }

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
    private class Fixture(success: Boolean = true) {
        val packets = mutableListOf<Any>()
        val events = EventBus()
        val player = Player().apply {
            client = RecordingClient(packets)
            uuid = 799L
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
        private val coroutine = GameCoroutine("runecraft-action-test")
        private val context = ProtectedAccessContextFactory.empty().copy(
            getEventBus = { events },
            getRandom = { object : GameRandom {
                override fun of(maxExclusive: Int): Int = if (success) 0 else maxExclusive - 1
                override fun of(minInclusive: Int, maxInclusive: Int): Int = if (success) minInclusive else maxInclusive
                override fun randomDouble(): Double = if (success) 0.0 else 0.999
            } },
        )
        private val initialXp = player.statMap.getFineXP(STAT)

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

        fun fineXp() = player.statMap.getFineXP(STAT) - initialXp
        fun count(obj: String) = player.inv.physicalCount(obj)
        fun give(obj: String, count: Int = 1) {
            player.inv[player.inv.indices.first { player.inv[it] == null }] = InvObj(obj, count)
        }
        fun fill() {
            player.inv.indices.filter { player.inv[it] == null }.forEach { player.inv[it] = InvObj("obj.spade") }
        }
        fun snapshot() = player.inv.objs.map { it?.let { obj -> obj.id to obj.count } }
        fun air() = run { craftRune(RunecraftingRunesRow.getRow("dbrow.runecrafting_rune_air"), XP_MODS) }
        fun combo() = run { craftCombination(ComboruneRecipeRow.getRow("dbrow.mist_from_wateraltar"), XP_MODS) }

        fun run(action: suspend ProtectedAccess.() -> Unit) {
            player.activeCoroutine = coroutine
            val access = ProtectedAccess(player, coroutine, context)
            var outcome: Result<Unit>? = null
            val body: suspend () -> Unit = { access.action() }
            body.startCoroutine(object : Continuation<Unit> {
                override val context = EmptyCoroutineContext
                override fun resumeWith(result: Result<Unit>) { outcome = result }
            })
            repeat(3) {
                player.currentMapClock++
                player.processedMapClock = player.currentMapClock
                coroutine.advance()
            }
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
        private const val AIR = "obj.airrune"
        private const val WARPED = "obj.scar_extract_warped"
        private const val TWISTED = "obj.scar_extract_twisted"
        private val XP_MODS = XpModifiers(emptySet())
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
            with(InvTransactionsScript(PlayerItemStorage(setOf(EssencePouchStorageHook())))) {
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
