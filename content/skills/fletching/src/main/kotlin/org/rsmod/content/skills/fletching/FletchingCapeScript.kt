package org.rsmod.content.skills.fletching

import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.script.onOpHeld3
import org.rsmod.api.script.onOpWorn2
import org.rsmod.api.script.onOpWorn3
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

private var Player.fletchingCapeUses by intVarBit("varbit.free_grapple")
private var Player.uncarriedCapeUses by intVarBit("varbit.fletching_cape_uses")
private var Player.fletchingCapeDay by intVarBit("varbit.fletching_cape_day")
private var Player.runeday by intVarBit("varbit.current_runeday")

class FletchingCapeScript : PluginScript() {
    override fun ScriptContext.startup() {
        for (cape in CAPES) {
            onOpWorn2(cape) { boost() }
            onOpWorn3(cape) { search() }
            onOpHeld3(cape) { search() }
        }
    }

    private fun ProtectedAccess.boost() {
        statBoost("stat.fletching", constant = 1, percent = 0)
    }

    // UNVERIFIED: search feedback matches the max cape's grapple search (guess)
    internal fun ProtectedAccess.search() {
        val newDay = player.fletchingCapeDay != player.runeday
        if (newDay) {
            player.fletchingCapeDay = player.runeday
            player.uncarriedCapeUses = 0
        }
        // Older saves hold today's count only in `fletching_cape_uses`.
        val uses = if (newDay) 0 else maxOf(player.fletchingCapeUses, player.uncarriedCapeUses)
        // The parent varp is sent on every write, even without a change.
        if (player.fletchingCapeUses != uses) {
            player.fletchingCapeUses = uses
        }
        if (player.fletchingCapeUses >= DAILY_USES) {
            mes(
                "You may only receive a grapple and crossbow three times per day. " +
                    "Try again tomorrow."
            )
            return
        }
        if (inv.freeSpace() < REWARDS.size) {
            mes("You need at least two inventory spaces to search your cape.")
            return
        }
        REWARDS.forEach { invAdd(inv, it) }
        player.fletchingCapeUses++
        anim("seq.searchcape_grapple")
        mes(
            "You search the cape and find a <col=800000>Bronze crossbow<col=000000> " +
                "and <col=800000>Mithril grapple<col=000000>."
        )
        mes(
            when (DAILY_USES - player.fletchingCapeUses) {
                2 -> "You may search the cape twice more today."
                1 -> "You may search the cape one more time today."
                else -> "You search the cape for the final time today."
            }
        )
    }

    private companion object {
        private val CAPES = listOf("obj.skillcape_fletching", "obj.skillcape_fletching_trimmed")
        private val REWARDS =
            listOf("obj.xbows_crossbow_bronze", "obj.xbows_grapple_tip_bolt_mithril_rope")
        private const val DAILY_USES = 3
    }
}
