package org.rsmod.content.bosses.hydra

import dev.openrune.ServerCacheManager
import dev.openrune.types.NpcServerType
import jakarta.inject.Inject
import org.rsmod.api.config.SlayerTaskCredit
import org.rsmod.api.instances.BossInstanceRegistry
import org.rsmod.api.instances.InstanceArea
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceScript
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.forcedWalk
import org.rsmod.api.player.stat.statBase
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.loc.swingTimedDoorLeaf
import org.rsmod.api.repo.region.RegionTemplate
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext

class HydraInstance
@Inject
internal constructor(
    registry: BossInstanceRegistry,
    private val fights: HydraFights,
    private val locs: LocRepository,
) : InstanceScript(registry) {
    override fun settingsRow(): String = SETTINGS_ROW

    override fun area(): InstanceArea = INSTANCE

    override fun destroyWhenEmpty(): Boolean = true

    override fun runsPreludeOnFreshRun(): Boolean = true

    override fun ScriptContext.configure() {
        val hydra = checkNotNull(ServerCacheManager.getNpc(HydraPhase.Serpentine.npc))
        val mirrorDoor = checkNotNull(ServerCacheManager.getObject(MIRROR_DOOR)).id
        onEnterObject { rock(it) }
        onEnterPrelude { result, enter ->
            val x = coords.x.coerceIn(HydraLair.CLIMB_SOUTH.x, HydraLair.CLIMB_SOUTH.x + 1)
            enter()
            val session = when (result) {
                is InstanceManager.Result.Created -> result.session
                is InstanceManager.Result.Joined -> result.session
                else -> return@onEnterPrelude
            }
            fights.spawnHydra(session, player)
            val start = checkNotNull(manager.resolveCoord(session, CoordGrid(x, HydraLair.CLIMB_SOUTH.z, 0)))
            climb(start, start.translateZ(2), FACE_NORTH)
        }
        onOpLoc1(DOOR) { door(it.loc, hydra, quick = false, mirror = mirrorDoor) }
        onOpLoc1(MIRROR_DOOR) { door(it.loc, hydra, quick = false, mirror = mirrorDoor) }
        onOpLoc2(DOOR) { door(it.loc, hydra, quick = true, mirror = mirrorDoor) }
        onOpLoc2(MIRROR_DOOR) { door(it.loc, hydra, quick = true, mirror = mirrorDoor) }
        onInstancePlayerLeave { fights.leave(player, instanceId) }
    }

    private suspend fun ProtectedAccess.rock(loc: BoundLocInfo) {
        val session = manager.sessionForPlayer(player)
        if (session?.key != key) {
            if (coords.z < loc.coords.z) defaultInstanceEntry()
            return
        }
        if (coords.z <= loc.coords.z) return
        val x = coords.x.coerceIn(loc.coords.x, loc.coords.x + 1)
        val start = CoordGrid(x, loc.coords.z + 1, coords.level)
        // UNVERIFIED: southbound exact movement (reverse of observed climb).
        climb(start, start.translateZ(-2), FACE_SOUTH)
        val exit = manager.leave(player, session, worldClock.cycle)
        telejump(exit.translateX(x - loc.coords.x), TeleportType.Exempt)
    }

    private suspend fun ProtectedAccess.climb(start: CoordGrid, end: CoordGrid, face: Int) {
        anim("seq.human_walk_style")
        exactMove(start, end, 0, CLIMB_TICKS * 30, face, TeleportType.Exempt)
        delay(CLIMB_TICKS)
        resetAnim()
        spam("You climb over the rocks.")
    }

    private suspend fun ProtectedAccess.door(loc: BoundLocInfo, hydra: NpcServerType, quick: Boolean, mirror: Int) {
        val session = manager.sessionForPlayer(player)?.takeIf { it.key == key } ?: return
        val goingIn = coords.x <= loc.coords.x
        if (goingIn && !canEnter(hydra)) return
        if (!goingIn && fights.isFighting(session)) {
            // UNVERIFIED: jammed door message (wiki description).
            mes("The door is jammed shut.")
            return
        }
        // UNVERIFIED: the Open confirmation's wording (wiki description).
        if (goingIn && !quick && !choice2(
                "Enter the chamber.", true, "Stay here.", false,
                title = "The doors will not open again until the Hydra is defeated.",
            )
        ) return
        if (goingIn && !canEnter(hydra)) return
        val south = if (loc.id == mirror) loc.coords else loc.coords.translateZ(-1)
        val left = locs.findExact(south.translateZ(1), loc.shape) ?: return
        val right = locs.findExact(south, loc.shape) ?: return
        val outside = loc.coords
        val inside = outside.translateX(1)
        val start = if (goingIn) outside else inside
        val dest = if (goingIn) inside else outside
        if (coords != start) playerWalkWithMinDelay(start)
        if (coords != start) return
        locs.swingTimedDoorLeaf(left, OPEN_DOOR, rotations = 3, duration = DOOR_TICKS)
        locs.swingTimedDoorLeaf(right, OPEN_MIRROR_DOOR, rotations = 1, duration = DOOR_TICKS)
        soundSynth("synth.door_open")
        forcedWalk(dest, crossTiles = 1)
        if (goingIn) {
            midiSong("midi.alchemical_hydra")
            fights.wake(session, player)
        }
    }

    private fun ProtectedAccess.canEnter(hydra: NpcServerType): Boolean {
        // UNVERIFIED: Slayer refusal messages (wiki requirement).
        if (player.statBase("stat.slayer") < HydraLair.SLAYER_LEVEL) {
            mes("You need a Slayer level of ${HydraLair.SLAYER_LEVEL} to enter.")
            return false
        }
        if (!hasHydraTask(player, hydra)) {
            mes("You need to be on a Hydra Slayer task to enter.")
            return false
        }
        return true
    }

    internal companion object {
        const val KEY = "alchemical_hydra"
        const val SETTINGS_ROW = "dbrow.instance_alchemical_hydra"
        private const val DOOR = "loc.karuulm_hydra_room_door"
        private const val MIRROR_DOOR = "loc.karuulm_hydra_room_door_m"
        private const val OPEN_DOOR = "loc.karuulm_hydra_room_door_open"
        private const val OPEN_MIRROR_DOOR = "loc.karuulm_hydra_room_door_m_open"
        private const val CLIMB_TICKS = 2
        private const val DOOR_TICKS = 2
        private const val FACE_SOUTH = 0
        private const val FACE_NORTH = 1024

        private val INSTANCE = InstanceArea.template(
            RegionTemplate.create {
                copy(165, 1278, 0) {
                    zoneWidth = 10
                    zoneLength = 10
                }
            },
        )
    }
}

internal fun hasHydraTask(player: Player, hydra: NpcServerType): Boolean =
    player.vars["varp.slayer_count"] > 0 && SlayerTaskCredit.counts(hydra, SlayerTaskCredit.taskKey(player))
