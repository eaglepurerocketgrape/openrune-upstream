package org.rsmod.content.minigames.colosseum

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import java.util.IdentityHashMap
import org.rsmod.api.market.MarketPrices
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stopInvTransmit
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.script.onIfClose
import org.rsmod.api.script.onIfModalButton
import org.rsmod.content.minigames.colosseum.ColosseumRewards.Reward
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.Inventory
import org.rsmod.game.type.uncert
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

// The 1-based modifier button the player has highlighted; 0 is none.
internal var Player.colosseumSelectedModifier by intVarBit("varbit.colosseum_selected_modifier")

/** The between-wave interface: loot preview, modifier buttons, Continue and Claim. */
@Singleton
internal class ColosseumIntermission
@Inject
constructor(private val runs: ColosseumRuns, private val prices: MarketPrices) : PluginScript() {
    private class Open(val run: ColosseumRun) {
        var confirming = false
    }

    private val states = IdentityHashMap<Player, Open>()

    override fun ScriptContext.startup() {
        onIfClose(INTERFACE) {
            states.remove(player)
            stopTransmit(player)
        }
        MOD_BUTTONS.forEachIndexed { index, button ->
            onIfModalButton(button) { onSelect(index + 1) }
        }
        onIfModalButton(CONTINUE) { onContinue() }
        onIfModalButton(CLAIM) { onAskClaim() }
        onIfModalButton(CONFIRM) { onConfirmClaim() }
        onIfModalButton(CANCEL) { onCancelClaim() }
    }

    fun open(access: ProtectedAccess, run: ColosseumRun) {
        if (run.player !== access.player || run.state != RunState.Waiting) return
        val player = access.player
        val offers = runs.offers(run)
        val next = runs.preview(run)
        states[player] = Open(run)
        player.colosseumSelectedModifier = 0
        fill(access, REWARDS_INV, run.pool)
        fill(access, PREVIOUS_INV, run.previous)
        fill(access, FUTURE_INV, next)
        access.invTransmit(inv(player, REWARDS_INV))
        access.invTransmit(inv(player, PREVIOUS_INV))
        access.invTransmit(inv(player, FUTURE_INV))
        access.ifOpenMainModal(INTERFACE)
        sendInit(access, run, offers, next)
        for ((index, button) in MOD_BUTTONS.withIndex()) access.ifSetHide(button, index >= offers.size)
        access.ifSetHide(CONFIRM_PANEL, true)
        access.ifSetEvents(LEFT_LOOT, 0..3, IfEvent.Op1)
        access.ifSetEvents(RIGHT_LOOT, 0..3, IfEvent.Op1)
        access.ifSetEvents(MOD_LIST, 0..26, IfEvent.Op1)
        access.ifSetEvents(REWARDS_LIST, 0..30, IfEvent.Op1)
    }

    // Arguments: waves cleared, three offered modifier ids, last wave's loot value, next wave's
    // loot value, total loot value, active modifier bitmask.
    // UNVERIFIED: the id sent for an unfilled slot, -1 (guess; the capture always offered three)
    private fun sendInit(access: ProtectedAccess, run: ColosseumRun, offers: List<ColosseumModifier>, next: List<Reward>) {
        val ids = List(ColosseumModifier.OFFER_COUNT) { offers.getOrNull(it)?.id ?: -1 }
        access.runClientScript(
            INIT_SCRIPT.asRSCM(RSCMType.CLIENTSCRIPT),
            run.cleared,
            ids[0],
            ids[1],
            ids[2],
            value(run.previous),
            value(next),
            value(run.pool),
            ColosseumModifier.mask(run.modifiers),
        )
    }

    /** The open interface's run, or null when the click is stale: closed, claimed, started or ended. */
    private fun ProtectedAccess.currentOpen(): Open? {
        val state = states[player] ?: return null
        val run = state.run
        val session = run.session
        if (run.state != RunState.Waiting || runs.runFor(session) !== run) return null
        return state
    }

    private fun ProtectedAccess.onSelect(button: Int) {
        val state = currentOpen() ?: return
        if (button > runs.offers(state.run).size) return
        player.colosseumSelectedModifier = button
    }

    private fun ProtectedAccess.onContinue() {
        val state = currentOpen() ?: return
        val run = state.run
        val offers = runs.offers(run)
        val choice = player.colosseumSelectedModifier
        if (offers.isNotEmpty() && choice !in 1..offers.size) {
            mes(CHOICE_REQUIRED)
            sendInit(this, run, offers, runs.preview(run))
            return
        }
        // Closing first drops this interface's state, so a repeated click cannot start a second wave.
        closeUi()
        player.colosseumSelectedModifier = 0
        runs.beginWave(run, offers.getOrNull(choice - 1))
    }

    private fun ProtectedAccess.onAskClaim() {
        val state = currentOpen() ?: return
        // UNVERIFIED: the confirm panel is shown by the server; whether the client also toggles it is not captured
        state.confirming = true
        ifSetHide(CONFIRM_PANEL, false)
    }

    private fun ProtectedAccess.onCancelClaim() {
        val state = currentOpen() ?: return
        state.confirming = false
        ifSetHide(CONFIRM_PANEL, true)
    }

    private fun ProtectedAccess.onConfirmClaim() {
        val state = currentOpen() ?: return
        if (!state.confirming) return
        closeUi()
        runs.claim(state.run)
    }

    private fun ProtectedAccess.closeUi() {
        states.remove(player)
        stopTransmit(player)
        ifCloseSub(INTERFACE)
    }

    private fun stopTransmit(player: Player) {
        for (key in INVS) player.stopInvTransmit(inv(player, key))
    }

    private fun fill(access: ProtectedAccess, key: String, rewards: List<Reward>) {
        val inv = inv(access.player, key)
        access.invClear(inv)
        for (reward in rewards) access.invAdd(inv, reward.obj, reward.count, strict = false)
    }

    private fun value(rewards: List<Reward>): Int {
        var total = 0L
        for (reward in rewards) {
            val type = ServerCacheManager.getItem(reward.obj.asRSCM(RSCMType.OBJ)) ?: continue
            total += (prices[uncert(type)] ?: 0).toLong() * reward.count
        }
        return total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun inv(player: Player, key: String): Inventory = player.invMap.getOrPut(key)

    private companion object {
        const val INTERFACE = "interface.colosseum_intermission_2"
        const val INIT_SCRIPT = "clientscript.[clientscript,colosseum_intermission_2_init]"
        const val REWARDS_INV = "inv.colosseum_rewards"
        const val PREVIOUS_INV = "inv.colosseum_rewards_previous"
        const val FUTURE_INV = "inv.colosseum_rewards_future"
        val INVS = listOf(REWARDS_INV, PREVIOUS_INV, FUTURE_INV)

        val MOD_BUTTONS =
            listOf(
                "component.colosseum_intermission_2:mod_button_1",
                "component.colosseum_intermission_2:mod_button_2",
                "component.colosseum_intermission_2:mod_button_3",
            )
        const val CONTINUE = "component.colosseum_intermission_2:right_button"
        const val CLAIM = "component.colosseum_intermission_2:left_button"
        const val CONFIRM_PANEL = "component.colosseum_intermission_2:confirm"
        const val CONFIRM = "component.colosseum_intermission_2:confirm_confirm"
        const val CANCEL = "component.colosseum_intermission_2:confirm_cancel"
        const val LEFT_LOOT = "component.colosseum_intermission_2:left_loot"
        const val RIGHT_LOOT = "component.colosseum_intermission_2:right_loot"
        const val MOD_LIST = "component.colosseum_intermission_2:tab_content_1_mod_list_content"
        const val REWARDS_LIST = "component.colosseum_intermission_2:tab_content_2_content"
    }
}
