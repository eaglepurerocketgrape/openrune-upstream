package org.rsmod.content.skills.fishing.scripts

import jakarta.inject.Inject
import org.rsmod.annotations.InternalApi
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.vars.intVarp
import org.rsmod.api.script.onOpHeldU
import org.rsmod.api.script.onPlayerQueueWithArgs
import org.rsmod.api.table.cooking.CookingFoodsRow
import org.rsmod.api.table.fishing.FishingSpotRow
import org.rsmod.game.entity.Player
import org.rsmod.objtx.TransactionResult
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class FishOffcutsScript @Inject constructor() : PluginScript() {
    // Not `actionDelay`: combat and teleports read it, and a cut must not move it.
    private var Player.nextCutClock by intVarp("varp.fishing_offcuts_next_cut")

    override fun ScriptContext.startup() {
        onPlayerQueueWithArgs<CutTask>(CUT_QUEUE) { cutFish(it.args) }

        val cuttable = CookingFoodsRow.all().mapTo(HashSet()) { it.input.internalName } - UNCUTTABLE_FISH
        val rawFish = FishingSpotRow.all().map { it.fish.internalName }.filterTo(HashSet()) { it in cuttable }

        for (fish in rawFish) {
            val offcut = if (fish in FINE_OFFCUT_FISH) FINE_FISH_OFFCUTS else FISH_OFFCUTS
            for (knife in listOf(KNIFE, FLETCHING_KNIFE)) {
                onOpHeldU(knife, fish) { startCutting(CutTask(knife, fish, offcut)) }
            }
        }
    }

    private fun ProtectedAccess.startCutting(task: CutTask) {
        // A repeated use must not cut sooner than the running cycle would.
        if (player.nextCutClock > mapClock) {
            queueCut(task, player.nextCutClock - mapClock)
        } else {
            cutFish(task)
        }
    }

    @OptIn(InternalApi::class)
    private fun ProtectedAccess.cutFish(task: CutTask) {
        // The weak queue can still run on the tick of a death or logout.
        // A kick sets no `pendingLogout` until the logout process, which runs after queues.
        if (player.hitpoints == 0 || player.pendingLogout || player.isPendingLogout()) {
            return
        }
        if (task.fish !in inv || task.knife !in inv) {
            return
        }
        val result = invReplace(inv, task.fish, 1, task.offcut)
        if (result.failure) {
            if (result.err == TransactionResult.NotEnoughSpace) {
                // UNVERIFIED: Inventory-space refusal wording for a failed cut (guess).
                mes("You don't have enough inventory space to do that.")
            }
            return
        }
        statAdvance("stat.cooking", CUT_XP)
        // UNVERIFIED: Successful cut message wording (guess).
        spam("You cut the fish into offcuts.")
        // UNVERIFIED: The first cut happens on use; the repeats follow (wiki description).
        player.nextCutClock = mapClock + CUT_TICKS
        if (task.fish in inv) {
            queueCut(task, CUT_TICKS)
        }
    }

    // TODO: Cutting animation and sound.
    private fun ProtectedAccess.queueCut(task: CutTask, ticks: Int) {
        // A weak queue counts down once on the tick that adds it.
        weakQueue(CUT_QUEUE, ticks + 1, task)
    }

    private data class CutTask(val knife: String, val fish: String, val offcut: String)

    private companion object {
        private const val KNIFE = "obj.knife"
        private const val FLETCHING_KNIFE = "obj.fletching_knife"
        private const val CUT_QUEUE = "queue.fishing_cut_offcuts"
        private const val CUT_TICKS = 3
        private const val FISH_OFFCUTS = "obj.brut_fish_cuts"
        private const val FINE_FISH_OFFCUTS = "obj.sailing_fine_fish_offcuts"
        private const val CUT_XP = 2.0

        private val UNCUTTABLE_FISH =
            setOf(
                "obj.mort_slimey_eel",
                "obj.raw_cave_eel",
                "obj.raw_lava_eel",
                "obj.hunting_raw_fish_special",
                "obj.tbwt_raw_karambwanji",
            )

        private val FINE_OFFCUT_FISH =
            setOf(
                "obj.raw_shark",
                "obj.raw_seaturtle",
                "obj.raw_anglerfish",
                "obj.raw_dark_crab",
                "obj.raw_mantaray",
                "obj.raw_yellowfin",
                "obj.raw_halibut",
                "obj.raw_bluefin",
                "obj.raw_jumbo_squid",
                "obj.raw_marlin",
            )
    }
}
