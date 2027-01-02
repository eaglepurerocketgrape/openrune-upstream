package org.rsmod.api.game.process.npc.hunt

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.types.NpcServerType
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.hunt.Hunt
import org.rsmod.api.npc.aggression.AggressionGate
import org.rsmod.api.npc.aggression.AggressionTolerance
import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.random.DefaultGameRandom
import org.rsmod.api.random.GameRandom
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.npc.NoopNpcInfo
import org.rsmod.game.entity.npc.NpcInfoProtocol
import org.rsmod.game.entity.player.PlayerUid
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class NpcPlayerHuntProcessorTest {
    private val here = CoordGrid(3200, 3200, 0)
    private val clock = MapClock(cycle = 100)
    private val hunt = mockk<Hunt>()
    private val lastRoll = object : GameRandom by DefaultGameRandom(1) {
        override fun of(maxExclusive: Int): Int = maxExclusive - 1

        override fun of(minInclusive: Int, maxInclusive: Int): Int = maxInclusive
    }

    @Test
    fun `one eligible player is always picked and invalid players are ignored`() {
        val hunter = hunter(28)
        val eligible = player(56, 1)
        candidates(player(20, 2).apply { pendingLogout = true }, eligible)
        processor(lastRoll).process(hunter)
        assertEquals(eligible.uid, hunter.huntPlayer)
    }

    @Test
    fun `a player outside the spawn leash cannot displace an eligible pick`() {
        val hunter = hunter(28).apply { coords = here.translateX(5) }
        val eligible = player(56, 1)
        val outside = player(56, 2).apply { coords = here.translateX(9) }
        every { hunt.findPlayers(hunter.coords, 5, any()) } returns sequenceOf(outside, eligible)
        processor(lastRoll).process(hunter)
        assertEquals(eligible.uid, hunter.huntPlayer)
    }

    @Test
    fun `level limit applies only outside the Wilderness`() {
        for ((npcLevel, playerLevel) in listOf(28 to 57, 10 to 100)) {
            val hunter = hunter(npcLevel)
            val player = player(playerLevel, 1)
            candidates(player)
            val processor = processor(lastRoll)
            processor.process(hunter)
            assertEquals(PlayerUid.NULL, hunter.huntPlayer)

            player.insideWilderness = true
            processor.process(hunter)
            assertEquals(player.uid, hunter.huntPlayer)
        }
    }

    @Test
    fun `a gate blocks only the npc types it applies to`() {
        val gate = object : AggressionGate {
            override fun appliesTo(type: NpcServerType) = type.id == 1

            override fun permitsAggression(npc: Npc, player: Player) = false
        }
        val player = player(3, 1)
        candidates(player)
        val processor = processor(lastRoll, setOf(gate))

        val gated = hunter(28, id = 1)
        processor.process(gated)
        assertEquals(PlayerUid.NULL, gated.huntPlayer)

        val ungated = hunter(28, id = 2)
        processor.process(ungated)
        assertEquals(player.uid, ungated.huntPlayer)
    }

    @Test
    fun `either eligible player can be selected regardless of search order`() {
        val hunter = hunter(63)
        val first = player(126, 1)
        val second = player(126, 2)
        candidates(first, second)
        val processor = processor(DefaultGameRandom(42))
        var firstPicks = 0
        repeat(1000) {
            hunter.huntPlayer = PlayerUid.NULL
            processor.process(hunter)
            when (hunter.huntPlayer) {
                first.uid -> firstPicks++
                second.uid -> Unit
                else -> error("Hunt missed both eligible players")
            }
        }
        assertTrue(firstPicks in 440..560, "First player picked $firstPicks times")
    }

    private var Player.insideWilderness by boolVarBit("varbit.inside_wilderness")

    private fun processor(random: GameRandom, gates: Set<AggressionGate> = emptySet()) =
        NpcPlayerHuntProcessor(random, clock, hunt, AggressionTolerance(clock), gates)

    private fun candidates(vararg candidates: Player) {
        every { hunt.findPlayers(here, 5, any()) } answers { candidates.asSequence() }
    }

    private fun hunter(combatLevel: Int, id: Int = 1): Npc =
        Npc(NpcServerType(id = id, combatLevel = combatLevel, huntMode = "hunt.constant_melee".asRSCM()), here)
            .apply {
                slotId = id
                infoProtocol = object : NpcInfoProtocol by NoopNpcInfo {
                    override fun isActive() = true
                }
            }

    private fun player(combatLevel: Int, slot: Int) = Player().apply {
        coords = here.translateX(1)
        slotId = slot
        uuid = slot.toLong()
        assignUid()
        appearance.combatLevel = combatLevel
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun initCache() {
            ServerCacheManager.init(243).close()
        }
    }
}
