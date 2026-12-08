package org.rsmod.content.skills.farming

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import io.mockk.mockk
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.game.process.player.PlayerTimerProcessor
import org.rsmod.api.player.events.PlayerTimerEvent
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.random.GameRandom
import org.rsmod.api.stats.xpmod.XpModifiers
import org.rsmod.events.EventBus
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
@ResourceLock("QuestRequirements")
class FarmingTreeStumpsTest {
    @Test
    fun `root count is one at the crop level and one more per cache tier reached`() {
        val f = Fixture()
        for ((level, count) in listOf(45 to 1, 52 to 1, 53 to 2, 60 to 2, 61 to 3, 68 to 3, 69 to 4, 99 to 4)) {
            f.stump()
            assertEquals(StumpDig.DONE, f.finish(level), "level $level")
            assertEquals(count, f.roots(), "level $level")
            f.clearInv()
        }
    }

    @Test
    fun `a full inventory keeps the stump and grants nothing`() {
        val f = Fixture()
        f.fillWith("obj.spade")
        val stump = f.stump()
        assertEquals(StumpDig.NO_ROOM, f.finish(99))
        assertEquals(0, f.roots())
        assertEquals(stump, f.state())
        assertTrue(f.cleared.isEmpty())
    }

    @Test
    fun `too few free slots for every root grants none and a fitting count grants all`() {
        val f = Fixture()
        f.fillWith("obj.spade", free = 3)
        val stump = f.stump()
        assertEquals(StumpDig.NO_ROOM, f.finish(99))
        assertEquals(0, f.roots())
        assertEquals(stump, f.state())
        f.player.inv[0] = null
        assertEquals(StumpDig.DONE, f.finish(99))
        assertEquals(4, f.roots())
        assertEquals(1, f.cleared.size)
        assertFalse(f.cleared.single().dead)
    }

    @Test
    fun `a regrown stump grants nothing`() {
        val f = Fixture()
        val stump = f.stump()
        f.regrow()
        assertEquals(Phase.CHECKED, f.state().phase)
        assertEquals(StumpDig.REGROWN, f.finish(99, stump))
        assertEquals(0, f.roots())
        assertTrue(f.cleared.isEmpty())
    }

    @Test
    fun `digging an already emptied patch grants nothing`() {
        val f = Fixture()
        val stump = f.stump()
        assertEquals(StumpDig.DONE, f.finish(99, stump))
        assertEquals(4, f.roots())
        assertEquals(StumpDig.CHANGED, f.finish(99, stump))
        assertEquals(4, f.roots())
        assertEquals(1, f.cleared.size)
    }

    @Test
    fun `deplete stores the stump and regrowth restores the checked tree`() {
        val f = Fixture()
        val checked = f.stump().copy(phase = Phase.CHECKED)
        f.set(checked)
        f.stumps.deplete(f.player, f.patch, checked)
        assertEquals(Phase.STUMP, f.state().phase)
        f.regrow()
        assertEquals(checked, f.state())
    }

    @Test
    fun `a checked tree shows its choppable art and a stump its stump art`() {
        val f = Fixture()
        val stump = f.stump()
        assertEquals(f.crop.art.stump, stump.transmit(f.crop))
        val checked = stump.copy(phase = Phase.CHECKED)
        assertEquals(f.crop.art.produce, checked.transmit(f.crop))
        assertEquals(f.crop.art.healthy.last(), checked.copy(phase = Phase.GROWING).transmit(f.crop))
    }

    @Test
    fun `the regrow timer turns a stump back into its checked tree`() {
        val f = Fixture()
        f.stump()
        f.stumps.resume(f.player)
        f.advance(FarmingTreeStumps.REGROW_TICKS)
        assertEquals(Phase.CHECKED, f.state().phase)
    }

    @Test
    fun `depleting a second patch does not delay the first stump`() {
        val f = Fixture()
        val second = FarmingPatches.all.filter { it.kind == PatchKind.TREE }[1]
        val checked = f.stump().copy(phase = Phase.CHECKED)
        f.set(checked)
        VarPlayerIntMapSetter.set(f.player, second.varp, checked.pack())
        f.stumps.deplete(f.player, f.patch, checked)
        f.advance(5)
        f.stumps.deplete(f.player, second, checked)
        f.advance(10)
        assertEquals(Phase.STUMP, f.state().phase)
        f.advance(1)
        assertEquals(Phase.CHECKED, f.state().phase)
        assertEquals(Phase.STUMP, PatchState.unpack(f.player.vars[second.varp]).phase)
        f.advance(4)
        assertEquals(Phase.STUMP, PatchState.unpack(f.player.vars[second.varp]).phase)
        f.advance(1)
        assertEquals(checked, PatchState.unpack(f.player.vars[second.varp]))
        assertFalse(f.player.softTimerMap.isNotEmpty)
    }

    @Test
    fun `a chop resumed before due timers keeps both stump deadlines`() {
        val f = Fixture()
        val second = FarmingPatches.all.filter { it.kind == PatchKind.TREE }[1]
        val checked = f.stump().copy(phase = Phase.CHECKED)
        f.set(checked)
        VarPlayerIntMapSetter.set(f.player, second.varp, checked.pack())
        f.stumps.deplete(f.player, f.patch, checked)
        f.advance(4)
        f.advance(1) { f.stumps.deplete(f.player, second, checked) }
        f.advance(10)
        assertEquals(Phase.STUMP, f.state().phase)
        f.advance(1)
        assertEquals(Phase.CHECKED, f.state().phase)
        assertEquals(Phase.STUMP, PatchState.unpack(f.player.vars[second.varp]).phase)
        f.advance(4)
        assertEquals(Phase.STUMP, PatchState.unpack(f.player.vars[second.varp]).phase)
        f.advance(1)
        assertEquals(checked, PatchState.unpack(f.player.vars[second.varp]))
    }

    @Test
    fun `counting down during a dig does not invalidate the stump or duplicate roots`() {
        val f = Fixture()
        val checked = f.stump().copy(phase = Phase.CHECKED)
        f.set(checked)
        f.stumps.deplete(f.player, f.patch, checked)
        val stump = f.state()
        f.advance(4)
        assertEquals(StumpDig.DONE, f.finish(99, stump))
        assertEquals(4, f.roots())
        assertEquals(StumpDig.CHANGED, f.finish(99, stump))
        f.advance(FarmingTreeStumps.REGROW_TICKS)
        assertEquals(PatchState(weeds = 3), f.state())
        assertFalse(f.player.softTimerMap.isNotEmpty)
    }

    @Test
    fun `regrowth during a dig still reports the regrown tree`() {
        val f = Fixture()
        val checked = f.stump().copy(phase = Phase.CHECKED)
        f.set(checked)
        f.stumps.deplete(f.player, f.patch, checked)
        val stump = f.state()
        f.advance(FarmingTreeStumps.REGROW_TICKS)
        assertEquals(StumpDig.REGROWN, f.finish(99, stump))
        assertEquals(0, f.roots())
    }

    @Test
    fun `login restarts saved stump countdowns without changing other patches`() {
        val f = Fixture()
        val stump = f.stump().copy(regrowTicks = 5)
        f.set(stump)
        f.stumps.resume(f.player)
        f.advance(FarmingTreeStumps.REGROW_TICKS - 1)
        assertEquals(Phase.STUMP, f.state().phase)
        f.advance(1)
        assertEquals(stump.copy(phase = Phase.CHECKED, regrowTicks = 0), f.state())
    }

    private class Fixture {
        private val events = EventBus()
        private val clock = MapClock()
        private val timers = PlayerTimerProcessor(clock, events, mockk())
        private val random = object : GameRandom {
            override fun of(maxExclusive: Int): Int = maxExclusive - 1
            override fun of(minInclusive: Int, maxInclusive: Int): Int = maxInclusive
            override fun randomDouble(): Double = 0.999
        }
        private val farming = FarmingService(XpModifiers(emptySet()), random, events, mockk<FarmingSiteAccess>())
        val stumps = FarmingTreeStumps(farming)
        val patch = FarmingPatches.all.first { it.kind == PatchKind.TREE }
        val crop = checkNotNull(FarmingCrops.bySeed("obj.plantpot_maple_sapling"))
        val cleared = mutableListOf<FarmingClearEvent>()

        @OptIn(InternalApi::class)
        val player = Player().apply {
            client = SilentClient()
            inv = Inventory(checkNotNull(ServerCacheManager.getInventory("inv.inv".asRSCM())), arrayOfNulls(28))
        }

        init {
            VarPlayerIntMapSetter.set(player, "varp.farming_clock", Int.MAX_VALUE)
            events.subscribeUnbound(FarmingClearEvent::class.java) { cleared += this }
            events.subscribeKeyed(PlayerTimerEvent.Soft::class.java, FarmingTreeStumps.TIMER.asRSCM().toLong()) {
                stumps.tick(player)
            }
        }

        fun advance(ticks: Int, beforeTimers: () -> Unit = {}) {
            repeat(ticks) {
                clock.cycle++
                player.currentMapClock = clock.cycle
                beforeTimers()
                timers.process(player)
            }
        }

        fun set(state: PatchState) = VarPlayerIntMapSetter.set(player, patch.varp, state.pack())
        fun state(): PatchState = PatchState.unpack(player.vars[patch.varp])
        fun stump(): PatchState =
            PatchState(weeds = 3, cropIndex = crop.index, stage = crop.stages, phase = Phase.STUMP)
                .also(::set)
        fun regrow() {
            stumps.resume(player)
            advance(FarmingTreeStumps.REGROW_TICKS)
        }
        fun finish(level: Int, expected: PatchState = state()) =
            farming.finishStumpDig(player, patch, expected, level)
        fun roots(): Int = player.inv.physicalCount("obj.maple_roots")
        fun clearInv() = player.inv.indices.forEach { player.inv[it] = null }
        fun fillWith(obj: String, free: Int = 0) {
            for (slot in 0 until player.inv.size - free) player.inv[slot] = InvObj(obj)
        }
    }

    companion object {
        private val RESTORED = mutableListOf<() -> Unit>()

        @JvmStatic @BeforeAll fun cache() {
            loadFarmingTestCache()
            FarmingTreeRoots.load()
            installFarmingTestInventory(RESTORED)
        }

        @JvmStatic @AfterAll fun restore() {
            RESTORED.asReversed().forEach { it() }
            RESTORED.clear()
        }
    }
}
