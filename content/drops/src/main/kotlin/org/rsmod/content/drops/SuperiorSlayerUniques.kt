package org.rsmod.content.drops

import dtx.core.ArgMap
import dtx.rs.RSWeightedTable
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.config.refs.BaseParams
import org.rsmod.api.droptable.DropRateModifiers
import org.rsmod.api.droptable.DropRollItem
import org.rsmod.api.droptable.nothing
import org.rsmod.api.droptable.rsPlayerWeightedTable
import org.rsmod.api.droptable.toDropList
import org.rsmod.api.random.GameRandom
import org.rsmod.content.slayer.core.MortimerAssignment
import org.rsmod.content.slayer.requirements.SlayerLevelGate
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

private val STAFF_TABLE: RSWeightedTable<Player, DropRollItem> =
    rsPlayerWeightedTable(total = 16) {
        name("Superior Slayer staff table")
        7 weight "obj.mist_battlestaff" count 1
        7 weight "obj.dust_battlestaff" count 1
        2 weight "obj.imbued_heart" count 1
    }

private val GEM_TABLE: RSWeightedTable<Player, DropRollItem> =
    rsPlayerWeightedTable(total = 8) {
        name("Superior Slayer gem table")
        1 weight "obj.slayer_eternal_gem" count 1
        7 weight nothing()
    }

/** The two unique tables every superior Slayer monster shares. */
@Singleton
public class SuperiorSlayerUniques @Inject constructor(private val random: GameRandom) {
    /** Null when no unique table is hit; empty when the gem table is hit and gives nothing. */
    public fun roll(player: Player, npc: Npc): List<DropRollItem>? {
        val type = npc.type
        if (!type.hasParam(BaseParams.slayer_superior_form)) {
            return null
        }
        val level =
            checkNotNull(SlayerLevelGate.required(type)) {
                "No Slayer level for superior ${type.gameval}"
            }
        val mortimer = MortimerAssignment.superiorDropRateBoostPercent(player, npc)
        val boost = DropRateModifiers.multiplierFor(player) * (100 + mortimer) / 100
        // UNVERIFIED: unique rates and how Mortimer's modifier scales them (wiki description)
        val rate = (denominator(level) / boost).toInt().coerceAtLeast(2)
        val table =
            when (random.of(rate)) {
                0 -> STAFF_TABLE
                1 -> GEM_TABLE
                else -> return null
            }
        return table.roll(player, ArgMap()).toDropList()
    }

    internal companion object {
        fun denominator(slayerLevel: Int): Int =
            200 - (slayerLevel + 55) * (slayerLevel + 55) / 125
    }
}
