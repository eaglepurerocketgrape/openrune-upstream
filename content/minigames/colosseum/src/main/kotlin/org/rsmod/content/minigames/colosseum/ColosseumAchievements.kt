package org.rsmod.content.minigames.colosseum

import org.rsmod.api.player.output.mes
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.game.entity.Player

private var Player.caPoints by intVarBit("varbit.ca_points")
private var Player.caMasterTasks by intVarBit("varbit.ca_total_tasks_completed_master")
private var Player.caColosseumTasks by intVarBit("varbit.ca_total_tasks_completed_colosseum")
private var Player.caEasyTier by intVarBit("varbit.ca_tier_status_easy")

/**
 * Combat Achievement credit for the Colosseum. Only tasks seen in a normal-world capture are
 * awarded.
 */
internal object ColosseumAchievements {
    private const val TASK_VARP = "varp.ca_task_completed_16"
    private const val SPORTSMANSHIP_BIT = 26
    private const val SPORTSMANSHIP_ID = 538
    private const val SPORTSMANSHIP_POINTS = 5

    // UNVERIFIED: points needed to unlock the Easy tier (wiki description)
    private const val EASY_TIER_POINTS = 38

    // TODO: other Colosseum tasks, and unlocking the higher tiers

    /** Credits Sportsmanship (defeat Sol Heredit) once; later calls do nothing. */
    fun awardSportsmanship(player: Player) {
        val mask = 1 shl SPORTSMANSHIP_BIT
        val done = player.vars[TASK_VARP]
        if (done and mask != 0) return
        VarPlayerIntMapSetter.set(player, TASK_VARP, done or mask)
        player.caMasterTasks += 1
        player.caPoints += SPORTSMANSHIP_POINTS
        player.caColosseumTasks += 1
        player.mes(
            "CA_ID:$SPORTSMANSHIP_ID|Congratulations, you've completed a master combat task: " +
                "<col=06600c>Sportsmanship</col> ($SPORTSMANSHIP_POINTS points)."
        )
        if (player.caEasyTier == 0 && player.caPoints >= EASY_TIER_POINTS) {
            player.caEasyTier = 1
            player.mes(
                "You've completed enough Combat Achievement tasks to unlock Easy Tier rewards! " +
                    "You can now claim your rewards from Ghommal."
            )
        }
    }
}
