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
import org.rsmod.api.player.cinematic.MinimapState
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.script.onEvent
import org.rsmod.content.quest.area.misthalin.toggleMinimap
import org.rsmod.content.quest.area.misthalin.writeMinimapState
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
    suspend fun enter(
        access: ProtectedAccess,
        at: CoordGrid = FightArenaPlaces.ARENA_ENTRY,
        fade: Boolean = true,
    ): Boolean

    fun resolve(player: Player, at: CoordGrid): CoordGrid?

    fun visit(player: Player): Any?

    suspend fun leave(
        access: ProtectedAccess,
        dest: CoordGrid,
        beforeReveal: ProtectedAccess.() -> Unit = {},
        onReveal: ProtectedAccess.() -> Unit = {},
    )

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
        ServerCacheManager.getObject(DOOR.asRSCM(RSCMType.LOC)) ?: error("Missing loc: $DOOR")
    private val escapeDoorType =
        ServerCacheManager.getObject(ESCAPE_DOOR.asRSCM(RSCMType.LOC))
            ?: error("Missing loc: $ESCAPE_DOOR")

    override fun ScriptContext.startup() {
        onEvent<InstancePlayerLeaveEvent>(instanceEventId(KEY)) {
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

    override fun resolve(player: Player, at: CoordGrid): CoordGrid? =
        session(player)?.let { manager.resolveCoord(it, at) }

    override fun visit(player: Player): Any? = session(player)?.id

    override suspend fun enter(access: ProtectedAccess, at: CoordGrid, fade: Boolean): Boolean {
        if (manager.sessionForPlayer(access.player) != null) {
            // UNVERIFIED: Refusal text when the player already holds an instance (guess).
            access.mes("You are already inside an instance.")
            return false
        }
        var finished = false
        try {
            // Without its own fade the caller's blank box stays open through the move.
            if (fade) {
                access.ifCloseChat()
                access.fadeToBlack()
            }
            val entered = createAndEnter(access, at)
            // Without its own fade the caller's scene carries on in the same tick.
            if (entered && fade) access.delay(1)
            if (fade) {
                access.fadeFromBlack()
                access.closeFadeOverlay()
            }
            finished = true
            return entered
        } finally {
            if (!finished) {
                abort(access.player, access.mapClock)
                access.closeFadeOverlayNow()
            }
        }
    }

    override suspend fun leave(
        access: ProtectedAccess,
        dest: CoordGrid,
        beforeReveal: ProtectedAccess.() -> Unit,
        onReveal: ProtectedAccess.() -> Unit,
    ) {
        var finished = false
        try {
            access.fadeOverlay(0, 255, 0, 0, FADE_IN_DURATION)
            access.clearHealthHud()
            access.ifCloseChat()
            access.delay(1)
            access.minimapHideMap()
            access.delay(1)
            val session = session(access.player)
            access.telejump(dest, TeleportType.Exempt)
            if (session != null && access.player.coords == dest) {
                manager.leave(access.player, session, access.mapClock)
            }
            access.delay(2)
            access.writeMinimapState(MinimapState.Normal)
            access.beforeReveal()
            access.fadeFromBlack(sendMinimap = true, beforeMinimap = onReveal)
            access.delay(1)
            access.closeFadeOverlayNow()
            finished = true
        } finally {
            if (!finished) {
                access.minimapReset()
                access.closeFadeOverlayNow()
            }
        }
    }

    override fun abort(player: Player, mapClock: Int) {
        val session = session(player) ?: return
        if (isInside(player)) {
            if (player.hitpoints <= 0 || !player.isSlotAssigned) return
            PathingEntityCommon.telejump(player, collision, FightArenaPlaces.ARENA_EXIT)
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
        manager.sessionForPlayer(player)?.takeIf { it.key == KEY && it.owner == player.uuid }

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
        return manager.sessionForId(id)?.key == KEY
    }

    override fun owns(player: Player, npc: Npc): Boolean {
        val id = manager.instanceForNpc(npc) ?: return false
        return session(player)?.id == id && isInside(player)
    }

    private fun createAndEnter(access: ProtectedAccess, enter: CoordGrid): Boolean {
        val area =
            InstanceArea.copyRegions(
                regionIds = listOf(FightArenaPlaces.ARENA_REGION_ID),
                level = 0,
                enterCoord = RegionLocal(0, enter.mx, enter.mz, enter.lx, enter.lz),
                exitCoord = FightArenaPlaces.ARENA_EXIT,
            )
        val spec =
            InstanceSpec(
                fee = 0,
                maxPlayers = 1,
                reclaimTicks = RECLAIM_TICKS,
                graceTicks = GRACE_TICKS,
                destroyWhenEmpty = true,
                area = area,
                settingsRowId = -1,
                bossName = "General Khazard",
            )
        val created = manager.create(access.player, KEY, spec, InstanceAccess.Private, access.mapClock)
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
        val at = checkNotNull(manager.resolveCoord(session, FightArenaPlaces.ARENA_DOOR))
        val door = checkNotNull(locRepo.findExact(at, doorType))
        locRepo.change(door, escapeDoorType, Int.MAX_VALUE)
    }

    companion object {
        const val KEY = "fightarena"
        const val DOOR = "loc.fightarena_door2"
        const val ESCAPE_DOOR = "loc.fightarena_door2_escape"

        private const val RECLAIM_TICKS = 100
        private const val GRACE_TICKS = 50
    }
}

private const val FADE_OUT_DURATION = 15
private const val FADE_IN_DURATION = 50

internal suspend fun ProtectedAccess.fadeToBlack() {
    fadeOverlay(
        startColour = 0,
        startTransparency = 255,
        endColour = 0,
        endTransparency = 0,
        clientDuration = FADE_OUT_DURATION,
    )
    clearHealthHud()
    delay(3)
}

internal suspend fun ProtectedAccess.fadeFromBlack(
    sendMinimap: Boolean = false,
    beforeMinimap: ProtectedAccess.() -> Unit = {},
) {
    fadeOverlay(
        startColour = 0,
        startTransparency = 0,
        endColour = 0,
        endTransparency = 255,
        clientDuration = FADE_IN_DURATION,
    )
    clearHealthHud()
    beforeMinimap()
    if (sendMinimap) toggleMinimap()
    delay(1)
}
