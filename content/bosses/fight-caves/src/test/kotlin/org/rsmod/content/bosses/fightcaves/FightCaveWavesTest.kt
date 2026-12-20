package org.rsmod.content.bosses.fightcaves

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.content.bosses.fightcaves.FightCaveMonster.KetZek
import org.rsmod.content.bosses.fightcaves.FightCaveMonster.TokXil
import org.rsmod.content.bosses.fightcaves.FightCaveMonster.TzKek
import org.rsmod.content.bosses.fightcaves.FightCaveMonster.TzKih
import org.rsmod.content.bosses.fightcaves.FightCaveMonster.TzTokJad
import org.rsmod.content.bosses.fightcaves.FightCaveMonster.YtMejKot
import org.rsmod.map.CoordGrid

class FightCaveWavesTest {
    @Test
    fun `waves follow the wiki table`() {
        assertEquals(listOf(TzKih), FightCaveWaves.wave(1))
        assertEquals(listOf(TzKih, TzKih), FightCaveWaves.wave(2))
        assertEquals(listOf(TzKek), FightCaveWaves.wave(3))
        assertEquals(listOf(TzKek, TzKih, TzKih), FightCaveWaves.wave(5))
        assertEquals(listOf(TzKek, TzKek), FightCaveWaves.wave(6))
        assertEquals(listOf(TokXil), FightCaveWaves.wave(7))
        assertEquals(listOf(TokXil, TokXil), FightCaveWaves.wave(14))
        assertEquals(listOf(YtMejKot), FightCaveWaves.wave(15))
        assertEquals(listOf(YtMejKot, YtMejKot), FightCaveWaves.wave(30))
        assertEquals(listOf(KetZek), FightCaveWaves.wave(31))
        assertEquals(listOf(KetZek, YtMejKot, TokXil, TokXil), FightCaveWaves.wave(60))
        assertEquals(listOf(KetZek, YtMejKot, YtMejKot), FightCaveWaves.wave(61))
        assertEquals(listOf(KetZek, KetZek), FightCaveWaves.wave(62))
        assertEquals(listOf(TzTokJad), FightCaveWaves.wave(FightCaveWaves.FINAL_WAVE))
    }

    @Test
    fun `strongest monster spawns first in every wave`() {
        for (wave in 1..FightCaveWaves.FINAL_WAVE) {
            val monsters = FightCaveWaves.wave(wave)
            assertEquals(monsters.sortedByDescending { it.ordinal }, monsters, "wave $wave")
        }
    }

    @Test
    fun `tokkul matches the wiki`() {
        assertEquals(2, FightCaveWaves.tokkulFor(1))
        assertEquals(4, FightCaveWaves.tokkulFor(2) - FightCaveWaves.tokkulFor(1))
        assertEquals(8032, FightCaveWaves.tokkulFor(FightCaveWaves.FINAL_WAVE))
        assertEquals(0, FightCaveWaves.tokkulFor(0))
    }

    @Test
    fun `orange Ket-Zek and Jad mark the wave three spawn in every rotation`() {
        for (rotation in 1..15) {
            val kek = FightCaveArena.spawnPoint(3, rotation, 0)
            assertEquals(kek, FightCaveArena.spawnPoint(62, rotation, 1))
            assertEquals(kek, FightCaveArena.spawnPoint(63, rotation, 0))
        }
    }

    @Test
    fun `observed rotation eleven positions match their template tiles`() {
        assertEquals(CoordGrid(2418, 5081, 0), FightCaveArena.spawnPoint(1, 11, 0))
        assertEquals(CoordGrid(2378, 5071, 0), FightCaveArena.spawnPoint(2, 11, 0))
        assertEquals(CoordGrid(2398, 5086, 0), FightCaveArena.spawnPoint(2, 11, 1))
        assertEquals(CoordGrid(2403, 5071, 0), FightCaveArena.spawnPoint(7, 11, 0))
    }

    @Test
    fun `wave four distinguishes the two rotations with the same first three waves`() {
        for (wave in 1..3) {
            for (index in FightCaveWaves.wave(wave).indices) {
                assertEquals(FightCaveArena.spawnPoint(wave, 7, index), FightCaveArena.spawnPoint(wave, 8, index))
            }
        }
        assertEquals(CoordGrid(2403, 5071, 0), FightCaveArena.spawnPoint(4, 7, 0))
        assertEquals(CoordGrid(2418, 5081, 0), FightCaveArena.spawnPoint(4, 8, 0))
    }

    @Test
    fun `minute schedule moves through the double rotation across the cycle boundary`() {
        assertEquals(7, FightCaveArena.rotationAt(30))
        assertEquals(4, FightCaveArena.rotationAt(31))
        assertEquals(4, FightCaveArena.rotationAt(32))
        assertEquals(2, FightCaveArena.rotationAt(33))
    }

    @Test
    fun `healers approach a centre Jad from the other four spawn locations`() {
        val jad = FightCaveArena.spawnPoint(63, 11, 0)
        assertEquals(
            setOf(CoordGrid(2379, 5105, 0), CoordGrid(2417, 5082, 0),
                CoordGrid(2379, 5072, 0), CoordGrid(2402, 5072, 0)),
            FightCaveArena.healerSpawnPoints(jad).toSet(),
        )
    }
}
