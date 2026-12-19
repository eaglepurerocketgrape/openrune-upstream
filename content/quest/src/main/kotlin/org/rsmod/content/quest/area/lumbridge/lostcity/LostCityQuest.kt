package org.rsmod.content.quest.area.lumbridge.lostcity

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.ItemServerType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.hook.HeldEquipValidateHook
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.righthand
import org.rsmod.content.quest.manager.ItemRewardDisplay
import org.rsmod.content.quest.manager.QuestRequirements
import org.rsmod.content.quest.manager.QuestScript
import org.rsmod.content.quest.manager.rewards
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.ScriptContext

@Singleton
class LostCityQuest : QuestScript(
    KEY,
    "varp.zanaris",
    rewards {
        extra("Access to Zanaris", beforeRewards = true)
        xp("stat.woodcutting", 1_500.0)
        xp("stat.crafting", 1_500.0)
    },
    ItemRewardDisplay(DRAMEN_STAFF, zoom = 400, x = 78, y = 128),
    questVarbit = PROGRESS,
) {
    private val staffIds = listOf(DRAMEN_STAFF, "obj.lunar_moonclan_liminal_staff")
        .map { it.asRSCM(RSCMType.OBJ) }.toSet()

    override fun ScriptContext.init() {
        check(quest.maxSteps == STAGE_COMPLETE)
    }

    override fun subTitle(): String =
        "talking to the <col=800000>Adventurers</col> in their camp in " +
            "<col=800000>Lumbridge Swamp</col>."

    override fun questLog(player: ProtectedAccess): String =
        questJournal(player) {
            val stage = stage(player.player)
            if (stage >= STAGE_STARTED) strike(ADVENTURERS)
            if (stage >= STAGE_MET_SHAMUS) strike(FOUND_SHAMUS)
            if (stage >= STAGE_SPIRIT_DEFEATED) {
                strike(SHAMUS_DIRECTIONS)
                strike(SPIRIT)
            }
            if (stage >= STAGE_STAFF_CRAFTED) strike(CARVED_STAFF)
            when (stage) {
                STAGE_STARTED -> line(
                    "Apparently there is a leprechaun hiding in a tree nearby who " +
                        "can tell me how to enter the Lost City of Zanaris"
                )
                STAGE_MET_SHAMUS -> {
                    line(SHAMUS_DIRECTIONS.removeSuffix("."))
                    line("I can find a Dramen Tree in a cave on Entrana somewhere")
                }
                STAGE_SPIRIT_DEFEATED -> line("With the Spirit defeated I can cut a branch from the tree")
                STAGE_BRANCH_CUT -> line("I should craft the branch from the tree into a staff")
                STAGE_STAFF_CRAFTED -> line(
                    "I should enter Zanaris by going to the shed in Lumbridge Swamp " +
                        "while keeping the Dramen staff with me"
                )
                else -> Unit
            }
        }

    override fun completedLog(player: ProtectedAccess): String =
        completionJournal(player) {
            line(ADVENTURERS)
            line(FOUND_SHAMUS)
            line(SHAMUS_DIRECTIONS)
            line(SPIRIT)
            line(CARVED_STAFF)
            line(
                "With the mystical Dramen Staff in my possession I was able to " +
                    "enter Zanaris through the shed in Lumbridge swamp."
            )
        }

    fun stage(player: Player): Int = quest.getQuestStage(player)

    fun wieldsDramenStaff(player: Player): Boolean {
        val weapon = player.righthand ?: return false
        return weapon.id in staffIds
    }

    companion object {
        const val KEY = "quest_lostcity"
        const val PROGRESS = "varbit.lost_city_progress"
        const val STAGE_STARTED = 1
        const val STAGE_MET_SHAMUS = 2
        const val STAGE_SPIRIT_DEFEATED = 3
        const val STAGE_BRANCH_CUT = 4
        const val STAGE_STAFF_CRAFTED = 5
        const val STAGE_COMPLETE = 6

        const val CRAFTING_REQ = 31
        const val WOODCUTTING_REQ = 36
        const val RECOMMENDED_COMBAT = 45

        const val DRAMEN_BRANCH = "obj.dramen_branch"
        const val DRAMEN_STAFF = "obj.dramen_staff"

        fun staffCarved(access: ProtectedAccess) {
            if (access.vars[PROGRESS] == STAGE_BRANCH_CUT) {
                access.vars[PROGRESS] = STAGE_STAFF_CRAFTED
            }
        }

        private const val ADVENTURERS =
            "According to one of the adventurers in Lumbridge Swamp the entrance to Zanaris is somewhere around there."
        private const val FOUND_SHAMUS = "I found a Leprechaun hiding in a nearby tree."
        private const val SHAMUS_DIRECTIONS =
            "He told me that the entrance to Zanaris is in the shed in Lumbridge swamp but only if I am carrying a Dramen Staff."
        private const val SPIRIT = "The Dramen Tree was guarded by a powerful Tree Spirit."
        private const val CARVED_STAFF = "I cut a branch from the tree and crafted a Dramen Staff."
    }
}

class LostCityWearHook @Inject constructor() : HeldEquipValidateHook {
    private val locked = setOf(
        "obj.dragon_longsword",
        "obj.dragon_dagger",
        "obj.dragon_dagger_p",
        "obj.dragon_dagger_p+",
        "obj.dragon_dagger_p++",
    ).map { it.asRSCM(RSCMType.OBJ) }.toSet()

    override fun validate(player: Player, type: ItemServerType): String? =
        if (type.id in locked && !QuestRequirements.hasCompleted(player, LostCityQuest.KEY)) {
            "You need to complete the Lost City of Zanaris Quest."
        } else {
            null
        }
}
