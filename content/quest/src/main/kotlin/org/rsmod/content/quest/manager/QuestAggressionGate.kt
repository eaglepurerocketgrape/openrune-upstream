package org.rsmod.content.quest.manager

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.types.NpcServerType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.config.refs.params
import org.rsmod.api.npc.aggression.AggressionGate
import org.rsmod.api.table.QuestRow
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

@Singleton
internal class QuestAggressionGate @Inject constructor() : AggressionGate {
    private val monkeyMadnessEnd = QuestRow.getRow("dbrow.quest_monkeymadness2").endstate
    private val touristTrapEnd = QuestRow.getRow("dbrow.quest_touristtrap").endstate
    private val bloodMoonEnd = QuestRow.getRow("dbrow.quest_bloodmoonrises").endstate
    private val garlicCocktail = "obj.garlic_cocktail".asRSCM()
    private val mainInventory = "inv.inv".asRSCM()

    override fun appliesTo(type: NpcServerType): Boolean =
        type.paramOrNull(params.aggro_unless_quest) != null

    override fun permitsAggression(npc: Npc, player: Player): Boolean {
        val quest = npc.paramOrNull(params.aggro_unless_quest) ?: return true
        return when (quest) {
            "quest_monkeymadness2" ->
                !QuestRequirements.hasReached(player, quest, "varbit.mm2_progress", monkeyMadnessEnd)
            "quest_touristtrap" ->
                !QuestRequirements.hasReached(player, quest, "varp.desertrescue", touristTrapEnd)
            "quest_bloodmoonrises" ->
                !QuestRequirements.hasReached(player, quest, "varbit.myq6", bloodMoonEnd) ||
                    player.invMap.backing[mainInventory]?.any { it?.id == garlicCocktail } == true
            else -> !QuestRequirements.hasCompleted(player, quest)
        }
    }
}
