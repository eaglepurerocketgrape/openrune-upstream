package org.rsmod.content.skills.farming

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.annotations.InternalApi
import org.rsmod.api.enums.SkillGuideEnums
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.script.onPlayerLogin
import org.rsmod.api.script.onPlayerSoftTimer
import org.rsmod.api.table.SkillFeaturesRow
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Each stump keeps its own regrowth countdown in the patch varp. One soft timer advances
 * the countdowns without holding up logout.
 */
@Singleton
class FarmingTreeStumps @Inject constructor(private val farming: FarmingService) {
    @OptIn(InternalApi::class)
    fun deplete(player: Player, patch: PatchDef, state: PatchState) {
        if (farming.stored(player, patch) != state) return
        val timer = player.softTimerMap[TIMER_ID]
        val due = timer != null && player.softTimerMap.extractExpiry(timer) <= player.currentMapClock
        // Resumed chops run before due timers; do not count a new stump's creation tick.
        val ticks = REGROW_TICKS + if (due) 1 else 0
        farming.store(player, patch, state.copy(phase = Phase.STUMP, regrowTicks = ticks))
        if (timer == null) player.softTimer(TIMER, 1)
    }

    internal fun tick(player: Player) {
        var pending = false
        for (patch in TREE_PATCHES) {
            val state = farming.stored(player, patch)
            if (state.phase != Phase.STUMP) continue
            if (state.regrowTicks <= 1) {
                farming.store(player, patch, state.copy(phase = Phase.CHECKED, regrowTicks = 0))
            } else {
                // Countdown changes must not retransmit the unchanged patch art.
                VarPlayerIntMapSetter.set(player, patch.varp, state.copy(regrowTicks = state.regrowTicks - 1).pack())
                pending = true
            }
        }
        if (!pending) player.clearSoftTimer(TIMER)
    }

    // TODO: how a stump saved at logout regrows is uncaptured; until then the countdown restarts.
    internal fun resume(player: Player) {
        var pending = false
        for (patch in TREE_PATCHES) {
            val state = farming.stored(player, patch)
            if (state.phase != Phase.STUMP) continue
            VarPlayerIntMapSetter.set(player, patch.varp, state.copy(regrowTicks = REGROW_TICKS).pack())
            pending = true
        }
        if (pending) player.softTimer(TIMER, 1)
    }

    internal companion object {
        const val TIMER = "timer.farming_tree_regrow"

        // UNVERIFIED: stump regrowth delay is one sample, 16 ticks from chop to regrow (rev 226 capture)
        const val REGROW_TICKS = 16

        private val TIMER_ID = TIMER.asRSCM(RSCMType.TIMER).toShort()

        private val TREE_PATCHES = FarmingPatches.all.filter { it.kind == PatchKind.TREE }
    }
}

class FarmingTreeStumpsScript @Inject constructor(private val stumps: FarmingTreeStumps) :
    PluginScript() {
    override fun ScriptContext.startup() {
        FarmingTreeRoots.load()
        onPlayerLogin { stumps.resume(player) }
        onPlayerSoftTimer(FarmingTreeStumps.TIMER) { stumps.tick(player) }
    }
}

internal object FarmingTreeRoots {
    private lateinit var thresholds: Map<Int, List<Int>>

    fun load() {
        val farming = checkNotNull(ServerCacheManager.getStats(STAT_FARMING.asRSCM(RSCMType.STAT)))
        val guide = checkNotNull(SkillGuideEnums.skill_guide_skill_to_id[farming])
        thresholds =
            SkillFeaturesRow.all()
                .filter { it.skill.firstOrNull() == guide }
                .groupBy({ it.icon.id }, { it.skill[1] })
    }

    fun count(roots: String, level: Int): Int =
        1 + thresholds[roots.asRSCM(RSCMType.OBJ)].orEmpty().count { it <= level }
}

internal enum class StumpDig {
    DONE,
    REGROWN,
    NO_ROOM,
    CHANGED,
}
