package org.rsmod.content.drops.tables.shared

import dtx.core.ArgMap
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.droptable.KillRollContext
import org.rsmod.api.droptable.toDropList
import org.rsmod.content.quest.manager.QuestRequirementMode
import org.rsmod.content.quest.manager.QuestRequirementPolicy
import org.rsmod.content.quest.manager.QuestRequirements
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

@ResourceLock("QuestRequirements")
class GemDropTableTest {
    private val previous = QuestRequirements.activePolicy()

    @AfterEach
    fun restorePolicy() {
        QuestRequirements.install(previous)
    }

    @Test
    fun `unfinished Legends replaces the mega-rare slot without changing the pool`() {
        QuestRequirements.install(QuestRequirementPolicy(QuestRequirementMode.RespectProgress))
        for (wealth in listOf(false, true)) {
            for ((z, talisman) in listOf(3200 to "obj.nature_talisman", 9600 to "obj.chaos_talisman")) {
                val player = player(wealth)
                val args = killArgs(z)
                val entries = gemDropTable.selectEntries(player, args)
                assertEquals(if (wealth) 65 else 128, entries.last().rangeEnd)
                val replacement = entries.last().roll(player, args).toDropList().single()
                assertEquals(talisman, replacement.obj)
                assertEquals(1..1, replacement.count)
                val talismanWeight = entries.sumOf { entry ->
                    val drops = entry.roll(player, args).toDropList()
                    if (drops.singleOrNull()?.obj == talisman) entry.weight.toInt() else 0
                }
                assertEquals(4, talismanWeight)
            }
        }
    }

    @Test
    fun `assumed and virtual Legends completion keep access to mega-rare loot`() {
        for (policy in listOf(
            QuestRequirementPolicy(QuestRequirementMode.AssumeCompleted),
            QuestRequirementPolicy(QuestRequirementMode.VirtualCompletions, setOf("quest_legends")),
        )) {
            QuestRequirements.install(policy)
            val player = player(false)
            val args = killArgs(3200)
            val entries = gemDropTable.selectEntries(player, args)
            assertEquals(128, entries.last().rangeEnd)
            val drop = entries.last().roll(player, args).toDropList().single()
            assertTrue(drop.isNothing || drop.obj in setOf("obj.rune_spear", "obj.dragonshield_a", "obj.dragon_spear"))
        }
    }

    private fun player(wealth: Boolean): Player = mockk<Player>(relaxed = true).also {
        every { "obj.ring_of_wealth" in it.worn } returns wealth
        every { "obj.ring_of_wealth_i" in it.worn } returns false
    }

    private fun killArgs(z: Int): ArgMap = ArgMap().apply {
        this[KillRollContext.npc] = mockk<Npc>().also {
            every { it.coords } returns CoordGrid(3200, z)
        }
        this[KillRollContext.areaChecker] = mockk<AreaChecker>()
    }
}
