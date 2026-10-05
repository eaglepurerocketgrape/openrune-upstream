package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.NpcMode
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.instances.InstanceAccess
import org.rsmod.api.instances.InstanceArea
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.instances.InstanceSpec
import org.rsmod.api.instances.RegionLocal
import org.rsmod.api.instances.events.InstancePlayerLeaveEvent
import org.rsmod.api.instances.events.instanceEventId
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.npc.opPlayer2
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.script.onEvent
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.npc.NpcStateEvents
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.map.Direction
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap

interface ArenaSite {
    suspend fun enter(access: ProtectedAccess): Boolean

    suspend fun leave(access: ProtectedAccess, dest: CoordGrid)

    fun abort(player: Player, mapClock: Int)

    fun isInside(player: Player): Boolean

    fun spawn(player: Player, type: String, at: CoordGrid, face: Direction? = null): Npc?

    fun remove(npc: Npc)

    fun npcsOf(player: Player): List<Npc>

    fun engage(npc: Npc, player: Player)

    fun owns(npc: Npc): Boolean

    fun owns(player: Player, npc: Npc): Boolean
}

@Singleton
class ArenaInstance
@Inject
constructor(
    private val manager: InstanceManager,
    private val npcRepo: NpcRepository,
    private val locRepo: LocRepository,
    private val aiInteractions: AiPlayerInteractions,
    private val objRepo: ObjRepository,
    private val collision: CollisionFlagMap,
) : PluginScript(), ArenaSite {

    private val doorType =
        ServerCacheManager.getObject(Door.asRSCM(RSCMType.LOC)) ?: error("Missing loc: $Door")
    private val escapeDoorType =
        ServerCacheManager.getObject(EscapeDoor.asRSCM(RSCMType.LOC))
            ?: error("Missing loc: $EscapeDoor")

    override fun ScriptContext.startup() {
        onEvent<InstancePlayerLeaveEvent>(instanceEventId(Key)) {
            val session = manager.sessionForId(instanceId) ?: return@onEvent
            val region = manager.regionOf(session) ?: return@onEvent
            for (zone in region.toZoneList()) {
                for (obj in objRepo.findAll(zone).toList()) {
                    objRepo.del(obj, Int.MAX_VALUE)
                }
            }
        }
        onEvent<NpcStateEvents.Delete> {
            if (owns(npc)) manager.detachNpc(npc)
        }
    }

    override suspend fun enter(access: ProtectedAccess): Boolean {
        if (manager.sessionForPlayer(access.player) != null) {
            // UNVERIFIED: Refusal text when the player already holds an instance (guess).
            access.mes("You are already inside an instance.")
            return false
        }
        var finished = false
        try {
            access.ifCloseChat()
            access.fadeToBlack()
            val entered = createAndEnter(access)
            if (entered) access.delay(1)
            access.fadeFromBlack()
            access.closeFadeOverlay()
            finished = true
            return entered
        } finally {
            if (!finished) {
                abort(access.player, access.mapClock)
                access.closeFadeOverlayNow()
            }
        }
    }

    override suspend fun leave(access: ProtectedAccess, dest: CoordGrid) {
        var finished = false
        try {
            access.ifCloseChat()
            access.fadeToBlack()
            val session = session(access.player)
            access.telejump(dest, TeleportType.Exempt)
            if (session != null && access.player.coords == dest) {
                manager.leave(access.player, session, access.mapClock)
            }
            access.delay(1)
            access.fadeFromBlack()
            access.closeFadeOverlay()
            finished = true
        } finally {
            if (!finished) {
                access.closeFadeOverlayNow()
            }
        }
    }

    override fun abort(player: Player, mapClock: Int) {
        val session = session(player) ?: return
        if (isInside(player)) {
            if (player.hitpoints <= 0 || !player.isSlotAssigned) return
            PathingEntityCommon.telejump(player, collision, FightArenaPlaces.ArenaExit)
        }
        manager.leave(player, session, mapClock)
    }

    override fun isInside(player: Player): Boolean {
        val region = session(player)?.let(manager::regionOf) ?: return false
        val coords = player.coords
        return coords.x in region.southWest.x until region.northEast.x &&
            coords.z in region.southWest.z until region.northEast.z
    }

    private fun session(player: Player): InstanceSession? =
        manager.sessionForPlayer(player)?.takeIf { it.key == Key && it.owner == player.uuid }

    override fun spawn(player: Player, type: String, at: CoordGrid, face: Direction?): Npc? {
        val session = session(player) ?: return null
        val coords = manager.resolveCoord(session, at) ?: return null
        val npc = Npc(type, coords)
        npc.mode = NpcMode.None
        npc.ignoreCombatInteractions = true
        if (face != null) {
            npc.respawnDir = face
        }
        npcRepo.add(npc, Int.MAX_VALUE)
        npc.respawns = false
        manager.attachNpc(session.id, npc)
        if (face != null) {
            npc.lockFacingDirection(face)
        }
        return npc
    }

    override fun remove(npc: Npc) {
        if (npc.isSlotAssigned) {
            npcRepo.del(npc, Int.MAX_VALUE)
        }
    }

    override fun npcsOf(player: Player): List<Npc> {
        val session = session(player) ?: return emptyList()
        return manager.npcsForInstance(session.id)
    }

    override fun engage(npc: Npc, player: Player) {
        npc.clearFacingLock()
        npc.ignoreCombatInteractions = false
        npc.mode = npc.type.defaultMode
        npc.opPlayer2(player, aiInteractions)
    }

    override fun owns(npc: Npc): Boolean {
        val id = manager.instanceForNpc(npc) ?: return false
        return manager.sessionForId(id)?.key == Key
    }

    override fun owns(player: Player, npc: Npc): Boolean {
        val id = manager.instanceForNpc(npc) ?: return false
        return session(player)?.id == id && isInside(player)
    }

    private fun createAndEnter(access: ProtectedAccess): Boolean {
        val enter = FightArenaPlaces.ArenaEntry
        val area =
            InstanceArea.copyRegions(
                regionIds = listOf(FightArenaPlaces.ArenaRegionId),
                level = 0,
                enterCoord = RegionLocal(0, enter.mx, enter.mz, enter.lx, enter.lz),
                exitCoord = FightArenaPlaces.ArenaExit,
            )
        val spec =
            InstanceSpec(
                fee = 0,
                maxPlayers = 1,
                reclaimTicks = ReclaimTicks,
                graceTicks = GraceTicks,
                destroyWhenEmpty = true,
                area = area,
                settingsRowId = -1,
                bossName = "General Khazard",
            )
        val created = manager.create(access.player, Key, spec, InstanceAccess.Private, access.mapClock)
        val (arena, entry) =
            when (created) {
                is InstanceManager.Result.Failed -> {
                    access.mes(created.reason)
                    return false
                }
                is InstanceManager.Result.Created -> created.session to created.enter
                is InstanceManager.Result.Joined -> created.session to created.enter
            }
        var entered = false
        try {
            swapEscapeDoor(arena)
            access.telejump(entry, TeleportType.Exempt)
            if (access.player.coords != entry) return false
            manager.finalizeEntry(access.player, arena, access.mapClock)
            entered = true
            return true
        } finally {
            if (!entered) {
                if (session(access.player) == arena) {
                    abort(access.player, access.mapClock)
                } else {
                    manager.cancelPendingEntry(access.player, access.mapClock)
                }
            }
        }
    }

    private fun swapEscapeDoor(session: InstanceSession) {
        val at = checkNotNull(manager.resolveCoord(session, FightArenaPlaces.ArenaDoor))
        val door = checkNotNull(locRepo.findExact(at, doorType))
        locRepo.change(door, escapeDoorType, Int.MAX_VALUE)
    }

    companion object {
        const val Key = "fightarena"
        const val Door = "loc.fightarena_door2"
        const val EscapeDoor = "loc.fightarena_door2_escape"

        private const val ReclaimTicks = 100
        private const val GraceTicks = 50
    }
}

private const val FadeOutDuration = 15
private const val FadeInDuration = 50

internal suspend fun ProtectedAccess.fadeToBlack() {
    fadeOverlay(
        startColour = 0,
        startTransparency = 255,
        endColour = 0,
        endTransparency = 0,
        clientDuration = FadeOutDuration,
    )
    delay(3)
}

internal suspend fun ProtectedAccess.fadeFromBlack() {
    fadeOverlay(
        startColour = 0,
        startTransparency = 0,
        endColour = 0,
        endTransparency = 255,
        clientDuration = FadeInDuration,
    )
    delay(1)
}
