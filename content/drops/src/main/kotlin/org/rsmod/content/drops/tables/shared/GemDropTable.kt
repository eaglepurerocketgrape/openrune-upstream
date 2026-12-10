package org.rsmod.content.drops.tables.shared

import dtx.rs.RSWeightedTable
import dtx.rs.rsWeightedTable
import org.rsmod.api.droptable.DropRollItem
import org.rsmod.api.droptable.dropRollable
import org.rsmod.api.droptable.ringNothing
import org.rsmod.content.drops.hasCompletedQuest
import org.rsmod.game.entity.Player

public val gemDropTable: RSWeightedTable<Player, DropRollItem> = rsWeightedTable {
    name("Gem drop table")
    63 weight ringNothing()
    32 weight DropRollItem("obj.uncut_sapphire", 1)
    16 weight DropRollItem("obj.uncut_emerald", 1)
    8 weight DropRollItem("obj.uncut_ruby", 1)
    // UNVERIFIED: chaos talisman region bounds (wiki description)
    3 weight dropRollable(
        DropRollItem(
            "obj.chaos_talisman",
            1,
            killCondition = { player, _, areaChecker ->
                areaChecker.inArea("area.gem_drop_table_chaos_talisman", player.coords)
            },
        ),
    )
    3 weight dropRollable(
        DropRollItem(
            "obj.nature_talisman",
            1,
            killCondition = { player, _, areaChecker ->
                !areaChecker.inArea("area.gem_drop_table_chaos_talisman", player.coords)
            },
        ),
    )
    2 weight DropRollItem("obj.uncut_diamond", 1)
    1 weight DropRollItem("obj.rune_javelin", 5)
    1 weight DropRollItem("obj.keyhalf2", 1)
    1 weight DropRollItem("obj.keyhalf1", 1)
    1 weight {
        shouldInclude { player, _ -> player.hasCompletedQuest("quest_legends") }
        selectResult { player, args -> megaRareDropTable.roll(player, args) }
    }
    1 weight dropRollable(
        DropRollItem(
            "obj.chaos_talisman",
            1,
            condition = { player -> !player.hasCompletedQuest("quest_legends") },
            killCondition = { player, _, areaChecker ->
                areaChecker.inArea("area.gem_drop_table_chaos_talisman", player.coords)
            },
        ),
    )
    1 weight dropRollable(
        DropRollItem(
            "obj.nature_talisman",
            1,
            condition = { player -> !player.hasCompletedQuest("quest_legends") },
            killCondition = { player, _, areaChecker ->
                !areaChecker.inArea("area.gem_drop_table_chaos_talisman", player.coords)
            },
        ),
    )
}
