package org.rsmod.content.minigames.colosseum

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.interf.IfButtonOp
import jakarta.inject.Inject
import jakarta.inject.Singleton
import java.util.IdentityHashMap
import org.rsmod.api.invtx.invClear
import org.rsmod.api.market.MarketPrices
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stopInvTransmit
import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.script.onIfClose
import org.rsmod.api.script.onIfModalButton
import org.rsmod.content.interfaces.collectionlog.CollectionLog
import org.rsmod.content.minigames.colosseum.ColosseumRewards.Reward
import org.rsmod.content.other.pets.PetRewards
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.Inventory
import org.rsmod.game.type.uncert
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

internal var Player.colosseumLootOpened by boolVarBit("varbit.colosseum_loot_opened")

/**
 * The run's pool is the only record of unclaimed rewards. Every move out of it goes through these
 * functions, so a reward is either still in the pool or was delivered, never both and never neither.
 */
internal object RewardLedger {
    /** Stacks entries of the same obj together, keeping first-seen order. */
    fun merge(pool: MutableList<Reward>) {
        val totals = LinkedHashMap<String, Int>()
        for (reward in pool) totals.merge(reward.obj, reward.count, Int::plus)
        pool.clear()
        totals.mapTo(pool) { Reward(it.key, it.value) }
    }

    /** Removes up to [count] of [obj] from [pool]. [deliver] returns how many it actually accepted. */
    fun take(pool: MutableList<Reward>, obj: String, count: Int, deliver: (String, Int) -> Int): Int {
        val index = pool.indexOfFirst { it.obj == obj }
        if (index < 0 || count <= 0) return 0
        val held = pool[index].count
        val want = minOf(count, held)
        val moved = deliver(obj, want).coerceIn(0, want)
        if (moved == held) pool.removeAt(index) else if (moved > 0) pool[index] = Reward(obj, held - moved)
        return moved
    }

    /** Moves everything [deliver] accepts and keeps the rest. */
    fun takeAll(pool: MutableList<Reward>, deliver: (String, Int) -> Int): Int {
        var moved = 0
        for (reward in pool.toList()) moved += take(pool, reward.obj, reward.count, deliver)
        return moved
    }

    /** Empties [pool] and returns how many rewards were thrown away. */
    fun discard(pool: MutableList<Reward>): Int {
        val lost = pool.sumOf { it.count }
        pool.clear()
        return lost
    }
}

@Singleton
class ColosseumRewardChest
@Inject
constructor(private val prices: MarketPrices, private val pets: PetRewards) : PluginScript() {
    private val open = IdentityHashMap<Player, ColosseumRun>()

    override fun ScriptContext.startup() {
        onIfClose(INTERFACE) { close(player) }
        onIfModalButton(ITEMS) { takeItem(it.comsub, it.op) }
        onIfModalButton(TAKE_ALL) { takeAll(toBank = false) }
        onIfModalButton(BANK_ALL) { takeAll(toBank = true) }
        onIfModalButton(DISCARD) { discard() }
    }

    /** Opens the chest for [run]'s owner. The first open credits the collection log. */
    internal fun open(access: ProtectedAccess, run: ColosseumRun) {
        val player = access.player
        if (run.player !== player) return
        if (!player.colosseumLootOpened) firstOpen(access, run)
        open[player] = run
        val chest = chestInv(player)
        sync(access, run, chest)
        access.invTransmit(chest)
        access.ifOpenMainModal(INTERFACE)
        // TODO: second argument is the client's modifier bitmask; it needs the intermission mapping
        access.runClientScript(INIT_SCRIPT.asRSCM(RSCMType.CLIENTSCRIPT), run.cleared, 0)
        refreshValue(access, chest)
        access.ifSetEvents(ITEMS, 0..30, IfEvent.Op1, IfEvent.Op2, IfEvent.Op3, IfEvent.Op4, IfEvent.Op5)
    }

    /** Forgets the run's chest state; call when the run ends. Unclaimed rewards are lost. */
    internal fun reset(player: Player, run: ColosseumRun) {
        open.remove(player)
        player.stopInvTransmit(chestInv(player))
        player.invClear(chestInv(player))
        run.pool.clear()
        player.colosseumLootOpened = false
    }

    private fun firstOpen(access: ProtectedAccess, run: ColosseumRun) {
        val player = access.player
        RewardLedger.merge(run.pool)
        // The pet is given on the spot rather than stored in the chest.
        for (reward in run.pool.filter { it.obj == ColosseumRewards.PET }) {
            RewardLedger.take(run.pool, reward.obj, reward.count) { obj, count ->
                if (pets.give(player, obj)) count else 0
            }
        }
        for (reward in run.pool) CollectionLog.grant(player, reward.obj, reward.count)
        player.colosseumLootOpened = true
    }

    private fun close(player: Player) {
        open.remove(player)
        player.stopInvTransmit(chestInv(player))
    }

    private fun ProtectedAccess.takeItem(slot: Int, op: IfButtonOp) {
        val run = open[player] ?: return
        val chest = chestInv(player)
        val held = chest[slot] ?: return
        val obj = run.pool.firstOrNull { it.obj.asRSCM(RSCMType.OBJ) == held.id }?.obj ?: return
        val requested =
            when (op) {
                IfButtonOp.Op1 -> 1
                IfButtonOp.Op2 -> 5
                IfButtonOp.Op3 -> held.count
                IfButtonOp.Op5 -> return objExamine(chest, slot)
                else -> return
            }
        // TODO: Take-X (Op4) needs a count prompt; it is offered by the client but not handled
        RewardLedger.take(run.pool, obj, requested.coerceAtMost(held.count)) { type, count ->
            invAdd(inv, type, count, strict = false).completed()
        }
        refresh(run)
    }

    private fun ProtectedAccess.takeAll(toBank: Boolean) {
        val run = open[player] ?: return
        val into = if (toBank) bank else inv
        RewardLedger.takeAll(run.pool) { type, count ->
            invAdd(into, type, count, strict = false, uncert = toBank).completed()
        }
        if (toBank) mes("You deposit your items into the bank.")
        refresh(run)
    }

    private suspend fun ProtectedAccess.discard() {
        val run = open[player] ?: return
        if (run.pool.isEmpty()) return
        val confirmed =
            // UNVERIFIED: confirmation presentation (guess)
            choice2("Discard all remaining rewards", true, "Cancel", false, "Discard your rewards?")
        // The click that confirms can arrive after the chest was emptied or the run ended.
        if (!confirmed || open[player] !== run) return
        RewardLedger.discard(run.pool)
        refresh(run)
    }

    private fun ProtectedAccess.refresh(run: ColosseumRun) {
        val chest = chestInv(player)
        sync(this, run, chest)
        refreshValue(this, chest)
    }

    private fun sync(access: ProtectedAccess, run: ColosseumRun, chest: Inventory) {
        access.invClear(chest)
        for (reward in run.pool) access.invAdd(chest, reward.obj, reward.count, strict = false)
    }

    private fun refreshValue(access: ProtectedAccess, chest: Inventory) {
        val total =
            chest.objs.filterNotNull().sumOf { obj ->
                val type = ServerCacheManager.getItem(obj.id) ?: return@sumOf 0L
                (prices[uncert(type)] ?: 0).toLong() * obj.count
            }
        access.runClientScript(
            VALUE_SCRIPT.asRSCM(RSCMType.CLIENTSCRIPT),
            total.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        )
    }

    private fun chestInv(player: Player): Inventory = player.invMap.getOrPut(CHEST_INV)

    private companion object {
        const val INTERFACE = "interface.colosseum_reward_chest_2"
        const val CHEST_INV = "inv.colosseum_rewards"
        const val ITEMS = "component.colosseum_reward_chest_2:tab_content_2_content"
        const val DISCARD = "component.colosseum_reward_chest_2:tab_content_2_button_1"
        const val TAKE_ALL = "component.colosseum_reward_chest_2:tab_content_2_button_2"
        const val BANK_ALL = "component.colosseum_reward_chest_2:tab_content_2_button_3"
        const val INIT_SCRIPT = "clientscript.[clientscript,colosseum_reward_chest_2_init]"
        const val VALUE_SCRIPT = "clientscript.[clientscript,colosseum_reward_chest_2_rewards_update]"
    }
}
