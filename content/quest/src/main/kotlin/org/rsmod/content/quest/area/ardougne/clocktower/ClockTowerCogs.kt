package org.rsmod.content.quest.area.ardougne.clocktower

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.ItemServerType
import jakarta.inject.Inject
import org.rsmod.api.config.Constants
import org.rsmod.api.invtx.add
import org.rsmod.api.invtx.invTransaction
import org.rsmod.api.invtx.select
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.script.onOpLocU
import org.rsmod.api.script.onOpObj3
import org.rsmod.game.obj.Obj
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class ClockTowerCogs
@Inject
constructor(private val clockTower: ClockTowerQuest, private val objRepo: ObjRepository) :
    PluginScript() {

    override fun ScriptContext.startup() {
        for (cog in Cog.entries) {
            onOpObj3(objType(cog.obj)) { take(it.obj, cog) }
            onOpLocU(cog.brokenSpindle) {
                useOnSpindle(it.objType.internalName, it.invSlot, cog, broken = true)
            }
            onOpLocU(cog.fittedSpindle) {
                useOnSpindle(it.objType.internalName, it.invSlot, cog, broken = false)
            }
        }
    }

    private suspend fun ProtectedAccess.take(obj: Obj, cog: Cog) {
        if (!canTakeCog()) return

        val hot = cog == Cog.BLACK && obj.nullableOwnerId == null && !wearingColdGloves()
        val water = if (hot) WATERS.entries.firstOrNull { it.key in inv } else null
        if (hot && water == null) {
            mesbox(COG_TOO_HOT)
            return
        }
        if (water != null) {
            mesbox(COG_COOLED)
        } else if (coords != obj.coords) {
            delay(1)
            anim(TAKE_SEQ)
        }
        if (!canTakeCog()) return

        val waterId = water?.key?.asRSCM(RSCMType.OBJ)
        val waterSlot = if (waterId != null) inv.indexOfFirst { it?.id == waterId } else -1
        if (water != null && waterSlot < 0) {
            mesbox(COG_TOO_HOT)
            return
        }
        val take = player.invTransaction(inv, autoCommit = false) {
            val inventory = select(inv)
            if (water != null) {
                delete {
                    from = inventory
                    this.obj = waterId
                    strictSlot = waterSlot
                    strictCount = 1
                }
                insert {
                    into = inventory
                    this.obj = water.value.asRSCM(RSCMType.OBJ)
                    strictSlot = waterSlot
                    strictCount = 1
                }
            }
            add(inventory, obj.type, 1)
        }
        if (take.failure) {
            mes(Constants.dm_take_invspace)
            return
        }
        if (!objRepo.del(obj)) {
            mes(Constants.dm_take_taken)
            return
        }
        take.commitAll()
        soundSynth(TAKE_SOUND)
    }

    private fun ProtectedAccess.canTakeCog(): Boolean {
        val message = when {
            clockTower.isComplete(player) -> Constants.dm_default
            Cog.entries.any { it.obj in inv } -> CARRYING_COG
            inv.isFull() -> Constants.dm_take_invspace
            else -> return true
        }
        mes(message)
        return false
    }

    private fun ProtectedAccess.wearingColdGloves(): Boolean = COLD_GLOVES.any { it in player.worn }

    private suspend fun ProtectedAccess.useOnSpindle(
        obj: String,
        slot: Int,
        spindle: Cog,
        broken: Boolean,
    ) {
        val cog = Cog.ofObj(obj)
        if (cog == null) {
            mes(Constants.dm_default)
            return
        }
        arriveDelay()
        when {
            cog != spindle -> mes("The ${cog.label} cog doesn't fit on this spindle.")
            !broken -> mes("This spindle already has a cog on it.")
            !clockTower.isActive(player) -> mes(Constants.dm_default)
            clockTower.isPlaced(player, cog) -> mes("You've already fitted a cog to this spindle.")
            else -> fit(cog, slot)
        }
    }

    private fun ProtectedAccess.fit(cog: Cog, slot: Int) {
        if (invDel(inv, cog.obj, slot = slot).failure) {
            return
        }
        clockTower.place(player, cog)
        clockTower.quest.advanceQuestStage(this)
        mes("The cog fits perfectly.")
    }

    private fun objType(obj: String): ItemServerType =
        checkNotNull(ServerCacheManager.getItem(obj.asRSCM(RSCMType.OBJ))) { "Missing obj: $obj" }

    private companion object {
        const val TAKE_SEQ = "seq.human_pickuptable"
        const val TAKE_SOUND = "synth.pick2"

        // UNVERIFIED: second cog pickup message (wiki description).
        const val CARRYING_COG = "The cogs are too heavy to carry more than one at a time."
        const val COG_TOO_HOT = "The cog is red hot from the flames. You cannot pick it up."
        const val COG_COOLED = "You pour water over the cog. It quickly cools down enough to take."

        val COLD_GLOVES = listOf("obj.ice_gloves", "obj.smithing_uniform_gloves_ice")

        val WATERS =
            linkedMapOf(
                "obj.bucket_water" to "obj.bucket_empty",
                "obj.jug_water" to "obj.jug_empty",
            )
    }
}
