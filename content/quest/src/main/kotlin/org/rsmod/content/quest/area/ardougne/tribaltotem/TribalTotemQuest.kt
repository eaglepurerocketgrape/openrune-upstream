package org.rsmod.content.quest.area.ardougne.tribaltotem

import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.content.quest.manager.ItemRewardDisplay
import org.rsmod.content.quest.manager.QuestScript
import org.rsmod.content.quest.manager.rewards
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext

@Singleton
class TribalTotemQuest @Inject constructor() :
    QuestScript(
        "quest_tribaltotem",
        "varp.totemquest",
        rewards {
            xp("stat.thieving", THIEVING_XP_REWARD)
            extra("$SWORDFISH_REWARD Swordfish")
        },
        ItemRewardDisplay(TOTEM, zoom = 400),
        questVarbit = "varbit.tribal_totem_progress",
        completeJingle = "jingle.quest_complete_3",
    ) {

    override fun ScriptContext.init() {
        check(quest.maxSteps == COMPLETE) {
            "Tribal Totem end state is ${quest.maxSteps} in the cache dbrow, " +
                "but the script completes at $COMPLETE."
        }
    }

    fun stage(player: Player): Int = quest.getQuestStage(player)

    // UNVERIFIED: Quest journal overview and stage 1–5 text (wiki description).
    override fun subTitle(): String =
        "talking to <col=800000>Kangai Mau</col> in the <col=800000>Shrimp and Parrot</col> " +
            "restaurant in <col=800000>Brimhaven</col>."

    override fun questLog(player: ProtectedAccess) =
        questJournal(player) {
            val stage = stage(player.player)
            val inv = player.player.inv
            description(
                "<red>Kangai Mau</red> of the Rantuki tribe wants me to take back the sacred " +
                    "totem that the explorer <red>Lord Handelmort</red> stole from his people " +
                    "and keeps in his house in <red>East Ardougne</red>."
            )
            objective(
                "The front door of Handelmort's mansion is locked. The <red>GPDT depot</red> " +
                    "in East Ardougne holds a crate addressed to Handelmort, and another crate " +
                    "holding Wizard Cromperty's teleport block, bound for the Wizards' Tower."
            ) {
                visibleWhen { stage == STARTED }
                custom(
                    inv.count(ADDRESS_LABEL) > 0,
                    "I have taken the address label. I should put it on the other crate.",
                )
            }
            objective(
                "I have put Handelmort's address on the teleport block's crate. I should ask a " +
                    "<red>GPDT employee</red> to deliver it."
            ) {
                visibleWhen { stage == LABEL_PLACED }
            }
            objective(
                "The teleport block is now in the mansion. <red>Wizard Cromperty</red>, in the " +
                    "north-east of East Ardougne, can teleport me to it. The door code is " +
                    "Handelmort's middle name, and I will need <red>Thieving level 21</red> to " +
                    "spot the trap on the stairs."
            ) {
                visibleWhen { stage == DELIVERED }
            }
            objective("I have reached Handelmort's mansion. The totem is in a <red>chest</red> upstairs.") {
                visibleWhen { stage == MANSION_ENTERED }
                custom(player.player.vars[TRAP_KNOWN] != 0, "I have spotted the trap on the stairs.")
                custom(
                    inv.count(TOTEM) > 0,
                    "I have the totem. I should take it back to <red>Kangai Mau</red> in " +
                        "Brimhaven.",
                )
            }
        }

    override fun completedLog(player: ProtectedAccess): String =
        completionJournal(player) {
            line(
                "Kangai Mau asked me to recover the Rantuki tribe's totem from Lord " +
                    "Handelmort's mansion in East Ardougne."
            )
            line(
                "I had Wizard Cromperty's teleport block delivered to the mansion by changing " +
                    "its address label, and he teleported me inside. I opened the combination " +
                    "lock with Handelmort's middle name, avoided the trap on the stairs, and " +
                    "found the totem in a chest upstairs."
            )
            line("Kangai Mau thanked me and gave me five swordfish.")
        }

    companion object {
        const val STARTED = 1
        const val LABEL_PLACED = 2
        const val DELIVERED = 3
        const val MANSION_ENTERED = 4
        const val TRAP_KNOWN = "varbit.tribal_totem_trap_known"
        const val COMPLETE = 5

        const val THIEVING_XP_REWARD = 1775.0
        const val SWORDFISH_REWARD = 5
        const val TRAP_THIEVING_LEVEL = 21

        const val TOTEM = "obj.tribal_totem"
        const val ADDRESS_LABEL = "obj.tribal_totem_label"
        const val SWORDFISH = "obj.swordfish"

        const val KANGAI_MAU = "npc.kangai_mau"
        const val HORACIO = "npc.horacio"
        const val GPDT_EMPLOYEE = "npc.rpdt_employee"
        const val CROMPERTY_PRE = "npc.cromperty_pre_diary"
        const val CROMPERTY_POST = "npc.cromperty_post_diary"

        // UNVERIFIED: Depot landing tile (wiki description).
        val DEPOT_LANDING = CoordGrid(2649, 3271, 0)
        val MANSION_LANDING = CoordGrid(2638, 3321, 0)
        val STAIRS_TOP = CoordGrid(2632, 3321, 1)

        // UNVERIFIED: Sewer landing tile (wiki description).
        val SEWER_LANDING = CoordGrid(2640, 9697, 0)
    }
}
