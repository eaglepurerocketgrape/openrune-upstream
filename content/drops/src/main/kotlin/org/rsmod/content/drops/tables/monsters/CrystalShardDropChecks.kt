package org.rsmod.content.drops.tables.monsters

import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

internal val IORWERTH_SHARD_KILL: (Player, Npc, AreaChecker) -> Boolean = { _, npc, areaChecker ->
    areaChecker.inArea("area.iorwerth_dungeon", npc.coords)
}
