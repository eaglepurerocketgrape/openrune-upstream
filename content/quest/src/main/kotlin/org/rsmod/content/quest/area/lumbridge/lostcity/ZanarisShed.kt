package org.rsmod.content.quest.area.lumbridge.lostcity

import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.forcedWalk
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.script.onOpLoc1
import org.rsmod.content.generic.locs.doors.DoorTranslations
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

@Singleton
class ZanarisShed @Inject constructor(
    private val lostCity: LostCityQuest,
    private val locRepo: LocRepository,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1("loc.fairy_mushroom_ring") { leaveZanaris() }
    }

    suspend fun openShedDoor(access: ProtectedAccess, door: BoundLocInfo): Unit = with(access) {
        arriveDelay()
        val east = door.coords
        val west = DoorTranslations.translateOpen(east, door.shape, door.angle)
        val fromWest = coords.x < east.x
        val approach = if (fromWest) west else east
        if (coords != approach) {
            playerWalkWithMinDelay(approach)
            if (coords != approach) return@with
        }
        if (fromWest && lostCity.wieldsDramenStaff(player)) {
            enterZanaris(east)
            return@with
        }
        locRepo.del(door, DOOR_TICKS)
        locRepo.add(west, "loc.zanarisdoor_open", DOOR_TICKS, door.turnAngle(1), door.shape)
        soundSynth("synth.door_open")
        playerWalkWithMinDelay(if (fromWest) east else west)
    }

    private suspend fun ProtectedAccess.enterZanaris(threshold: CoordGrid) {
        val origin = coords
        faceSquare(threshold)
        mes("The world starts to shimmer...")
        delay(1)
        if (coords != origin || !canTravel()) return
        forcedWalk(threshold, crossTiles = 1)
        if (coords != threshold || !canTravel()) return
        fairyVanish()
        if (coords != threshold || !canTravel() || !lostCity.wieldsDramenStaff(player)) return
        telejump(ZANARIS)
        if (coords != ZANARIS) return
        anim("seq.human_fairy_appear")
        if (lostCity.stage(player) != LostCityQuest.STAGE_STAFF_CRAFTED) return

        // Keep protected access through the arrival so logout cannot save an uncredited crossing.
        delay(2)
        if (coords == ZANARIS && lostCity.stage(player) == LostCityQuest.STAGE_STAFF_CRAFTED) {
            lostCity.quest.completeQuest(this)
        }
    }

    private suspend fun ProtectedAccess.leaveZanaris() {
        arriveDelay()
        val origin = coords
        fairyVanish()
        if (coords != origin || !canTravel()) return
        telejump(SWAMP)
        if (coords == SWAMP) anim("seq.human_fairy_appear")
    }

    private suspend fun ProtectedAccess.fairyVanish() {
        anim("seq.human_fairy_vanish", delay = 30)
        spotanim("spotanim.fairy_flower_ring")
        soundSynth("synth.ft_fairy_teleport")
        delay(3)
    }

    private fun ProtectedAccess.canTravel(): Boolean =
        player.hitpoints > 0 && !player.pendingShutdown && !player.pendingLogout &&
            !player.clientDisconnected.get()

    private companion object {
        const val DOOR_TICKS = 2
        val ZANARIS = CoordGrid(2452, 4473, 0)
        val SWAMP = CoordGrid(3201, 3169, 0)
    }
}
