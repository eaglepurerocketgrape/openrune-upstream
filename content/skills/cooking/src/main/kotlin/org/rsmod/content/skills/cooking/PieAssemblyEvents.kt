package org.rsmod.content.skills.cooking

import dev.openrune.rscm.RSCM.asRSCM
import org.rsmod.api.invtx.InvCost
import org.rsmod.api.invtx.InvGain
import org.rsmod.api.invtx.invConsumeAndAdd
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.cookingLvl
import org.rsmod.api.script.onOpHeldU
import org.rsmod.api.table.cooking.CookingFoodsRow
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class PieAssemblyEvents : PluginScript() {

    private val mudPie = CookingFoodsRow.getRow("dbrow.cooking_mud_pie")

    override fun ScriptContext.startup() {
        onOpHeldU("obj.pastry_dough", "obj.piedish") { makePieShell() }

        // Simple pies
        onOpHeldU("obj.pie_shell", "obj.redberries") { fillSimplePie("obj.redberries", "obj.uncooked_redberry_pie") }
        onOpHeldU("obj.pie_shell", "obj.cooked_meat") { fillSimplePie("obj.cooked_meat", "obj.uncooked_meat_pie") }
        onOpHeldU("obj.pie_shell", "obj.cooked_chicken") { fillSimplePie("obj.cooked_chicken", "obj.uncooked_meat_pie") }
        onOpHeldU("obj.pie_shell", "obj.cooking_apple") { fillSimplePie("obj.cooking_apple", "obj.uncooked_apple_pie") }
        onOpHeldU("obj.pie_shell", "obj.golovanova_top") { fillSimplePie("obj.golovanova_top", "obj.uncooked_botanical_pie") }
        onOpHeldU("obj.pie_shell", "obj.fossil_sulliuscep_cap") { fillSimplePie("obj.fossil_sulliuscep_cap", "obj.uncooked_mushroom_pie") }
        onOpHeldU("obj.pie_shell", "obj.dragonfruit") { fillSimplePie("obj.dragonfruit", "obj.uncooked_dragonfruit_pie") }

        // Mud pie
        // TODO: Two-tick action time and repeating the step for more than one pie.
        onOpHeldU("obj.pie_shell", "obj.bucket_compost") { fillMudPie("obj.pie_shell", "obj.bucket_compost", "obj.unfinished_mud_pie_1", "obj.bucket_empty") }
        onOpHeldU("obj.unfinished_mud_pie_1", "obj.bucket_water") { fillMudPie("obj.unfinished_mud_pie_1", "obj.bucket_water", "obj.unfinished_mud_pie_2", "obj.bucket_empty") }
        onOpHeldU("obj.unfinished_mud_pie_2", "obj.clay") { fillMudPie("obj.unfinished_mud_pie_2", "obj.clay", "obj.uncooked_mud_pie") }

        // Garden pie
        onOpHeldU("obj.pie_shell", "obj.tomato") { fillSimplePie("obj.tomato", "obj.unfinished_garden_pie_1") }
        onOpHeldU("obj.unfinished_garden_pie_1", "obj.onion") { fillComplex("obj.unfinished_garden_pie_1", "obj.onion", "obj.unfinished_garden_pie_2") }
        onOpHeldU("obj.unfinished_garden_pie_2", "obj.cabbage") { fillComplex("obj.unfinished_garden_pie_2", "obj.cabbage", "obj.uncooked_garden_pie") }

        // Fish pie
        onOpHeldU("obj.pie_shell", "obj.trout") { fillSimplePie("obj.trout", "obj.unfinished_fish_pie_1") }
        onOpHeldU("obj.unfinished_fish_pie_1", "obj.cod") { fillComplex("obj.unfinished_fish_pie_1", "obj.cod", "obj.unfinished_fish_pie_2") }
        onOpHeldU("obj.unfinished_fish_pie_2", "obj.potato") { fillComplex("obj.unfinished_fish_pie_2", "obj.potato", "obj.uncooked_fish_pie") }

        // Admiral pie
        onOpHeldU("obj.pie_shell", "obj.salmon") { fillSimplePie("obj.salmon", "obj.unfinished_admiral_pie_1") }
        onOpHeldU("obj.unfinished_admiral_pie_1", "obj.tuna") { fillComplex("obj.unfinished_admiral_pie_1", "obj.tuna", "obj.unfinished_admiral_pie_2") }
        onOpHeldU("obj.unfinished_admiral_pie_2", "obj.potato") { fillComplex("obj.unfinished_admiral_pie_2", "obj.potato", "obj.uncooked_admiral_pie") }

        // Wild pie
        onOpHeldU("obj.pie_shell", "obj.raw_bear_meat") { fillSimplePie("obj.raw_bear_meat", "obj.unfinished_wild_pie_1") }
        onOpHeldU("obj.unfinished_wild_pie_1", "obj.raw_chompy") { fillComplex("obj.unfinished_wild_pie_1", "obj.raw_chompy", "obj.unfinished_wild_pie_2") }
        onOpHeldU("obj.unfinished_wild_pie_2", "obj.raw_rabbit") { fillComplex("obj.unfinished_wild_pie_2", "obj.raw_rabbit", "obj.uncooked_wild_pie") }

        // Summer pie
        onOpHeldU("obj.pie_shell", "obj.strawberry") { fillSimplePie("obj.strawberry", "obj.unfinished_summer_pie_1") }
        onOpHeldU("obj.unfinished_summer_pie_1", "obj.watermelon") { fillComplex("obj.unfinished_summer_pie_1", "obj.watermelon", "obj.unfinished_summer_pie_2") }
        onOpHeldU("obj.unfinished_summer_pie_2", "obj.cooking_apple") { fillComplex("obj.unfinished_summer_pie_2", "obj.cooking_apple", "obj.uncooked_summer_pie") }
    }

    private fun ProtectedAccess.makePieShell() {
        invDel(inv, "obj.pastry_dough", 1)
        invDel(inv, "obj.piedish", 1)
        invAdd(inv, "obj.pie_shell", 1)
        mes("You line the pie dish with pastry dough.")
    }

    private fun ProtectedAccess.fillSimplePie(filling: String, result: String) {
        invDel(inv, "obj.pie_shell", 1)
        invDel(inv, filling, 1)
        invAdd(inv, result, 1)
        mes("You add the filling to the pie.")
    }

    private fun ProtectedAccess.fillMudPie(base: String, filling: String, result: String, emptied: String? = null) {
        if (player.cookingLvl < mudPie.level) {
            // UNVERIFIED: Message text (guess).
            mes("You need a Cooking level of ${mudPie.level} to make a mud pie.")
            return
        }
        val exchange = player.invConsumeAndAdd(
            inv = inv,
            consume = listOf(InvCost(base.asRSCM(), 1), InvCost(filling.asRSCM(), 1)),
            obj = result.asRSCM(),
            count = 1,
            byproducts = listOfNotNull(emptied?.let { InvGain(it.asRSCM(), 1) }),
        )
        if (exchange.failure) return
        // UNVERIFIED: Message text (guess).
        mes("You add the filling to the pie.")
    }

    private fun ProtectedAccess.fillComplex(base: String, filling: String, result: String) {
        invDel(inv, base, 1)
        invDel(inv, filling, 1)
        invAdd(inv, result, 1)
        mes("You add the filling to the pie.")
    }
}
