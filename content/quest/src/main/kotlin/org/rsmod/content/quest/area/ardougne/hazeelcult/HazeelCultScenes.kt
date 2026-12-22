package org.rsmod.content.quest.area.ardougne.hazeelcult

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.region.RegionRepository
import org.rsmod.api.repo.region.RegionTemplate
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onPlayerLogout
import org.rsmod.content.quest.area.misthalin.SceneCamera
import org.rsmod.content.quest.area.misthalin.SceneRegion
import org.rsmod.content.quest.area.misthalin.lockedScene
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.player.SessionStateEvent
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocShape
import org.rsmod.game.region.Region
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

@Singleton
class HazeelCultScenes @Inject constructor(
    private val regions: RegionRepository,
    private val npcs: NpcRepository,
    private val locs: LocRepository,
) : PluginScript() {
    private val leases = mutableMapOf<Player, Region>()

    override fun ScriptContext.startup() {
        onEvent<SessionStateEvent.PrepareLogin> {
            val returnTile = player.hazeelSceneReturn
            if (returnTile != 0) {
                player.coords = CoordGrid(returnTile)
                player.hazeelSceneReturn = 0
                setSceneVars(player, roofs = 0, volume = 0)
            }
        }
        onPlayerLogout { leases.remove(player)?.let(regions::unprotect) }
    }

    suspend fun revival(
        access: ProtectedAccess,
        body: suspend Dialogue.(revive: suspend () -> Unit, vanish: suspend () -> Unit) -> Unit,
    ) {
        var hazeel: Npc? = null
        access.scene(
            RevivalRegion,
            RevivalCamera,
            RevivalVantage,
            HazeelTile,
            RevivalVantage,
            roofs = 1,
        ) {
            replace(ChestTile, "loc.hazeel_chest_closed_noop", LocAngle.South, LocShape.CentrepieceStraight)
            spawn("npc.alomone_hazeel_cultist_cutscene", AlomoneTile, RevivalVantage)
            for ((type, tile) in Cultists) spawn(type, tile, HazeelTile)
            access.startDialogue {
                body(
                    {
                        val actor = spawn("npc.hazeel", HazeelTile, RevivalVantage)
                        hazeel = actor
                        actor.anim("seq.mahjarrat_teleport_appear01")
                        actor.spotanim("spotanim.vfx_mahjarrat_teleport_hazeel")
                        access.soundSynth("synth.sotn_mahjarrat_tele_in_01")
                        access.mesboxNp("")
                        access.delay(3)
                    },
                    {
                        val actor = checkNotNull(hazeel)
                        access.mesboxNp("")
                        access.delay(1)
                        actor.anim("seq.mahjarrat_teleport_disappear01")
                        actor.spotanim("spotanim.vfx_mahjarrat_teleport_hazeel")
                        access.soundSynth("synth.sotn_mahjarrat_tele_out_01")
                        access.delay(2)
                        remove(actor)
                        access.delay(3)
                    },
                )
            }
            access.player.hazeelRevived = true
            access.mesboxNp("")
        }
    }

    suspend fun arrest(
        access: ProtectedAccess,
        body: suspend Dialogue.(callGuard: suspend () -> Unit, escort: suspend () -> Unit) -> Unit,
    ) {
        access.scene(ArrestRegion, ArrestCamera, ArrestVantage, CerilTile, CerilReturn, roofs = 2) {
            replace(CupboardTile, "loc.hazeelcbopen_noop", LocAngle.South, LocShape.CentrepieceStraight)
            replace(WallTile, "loc.carnilleanbookcase_noop", LocAngle.North, LocShape.WallStraight)
            access.delay(4)
            val ceril = spawn("npc.sir_ceril_carnillean_cutscene", StairsTile, ArrestVantage)
            walk(ceril, CerilTile)
            access.delay(3)
            val jones = spawn("npc.butler_jones_hazeel_cultist_cutscene", StairsTile, ArrestVantage)
            walk(jones, JonesTile)
            access.delay(3)
            var guard: Npc? = null
            access.startDialogue(ceril) {
                body(
                    {
                        access.mesboxNp("")
                        access.delay(1)
                        guard = spawn("npc.guard_carnillean_cutscene", StairsTile, JonesTile)
                        access.delay(1)
                    },
                    {
                        val escort = checkNotNull(guard)
                        walk(jones, StairsTile)
                        access.delay(1)
                        walk(escort, StairsTile.translateX(-1))
                        access.delay(5)
                    },
                )
            }
            access.player.hazeelJonesArrested = true
            access.player.hazeelJonesLocation = 1
            access.mesboxNp("")
        }
    }

    private suspend fun ProtectedAccess.scene(
        template: RegionTemplate,
        camera: SceneCamera,
        vantage: CoordGrid,
        faceAt: CoordGrid,
        returnTo: CoordGrid,
        roofs: Int,
        body: suspend SceneActors.() -> Unit,
    ) {
        val region = regions.add(template)
        if (region == null) {
            // UNVERIFIED: local region capacity message (shared quest convention).
            mes("The area is unavailable at the moment. Please try again shortly.")
            return
        }
        regions.protect(region)
        leases[player] = region
        player.hazeelSceneReturn = returnTo.packed
        val tiles = SceneRegion(region)
        val actors = SceneActors(tiles)
        var overridesActive = false
        try {
            mesboxNp("")
            lockedScene(
                vantage = tiles[vantage],
                faceAt = tiles[faceAt],
                camera = tiles.map(camera),
                returnTo = returnTo,
                teardown = {
                    if (overridesActive) setSceneOverrides(roofs = 0, volume = 0)
                    actors.removeAll()
                },
                afterPositioning = {
                    overridesActive = true
                    setSceneOverrides(roofs, volume = 25)
                },
                overlapFades = true,
                fixedCamera = true,
            ) { actors.body() }
            ifCloseChat()
            closeFadeOverlayNow()
        } finally {
            player.hazeelSceneReturn = 0
            leases.remove(player)?.let(regions::unprotect)
        }
    }

    private fun ProtectedAccess.setSceneOverrides(roofs: Int, volume: Int) {
        setSceneVars(player, roofs, volume)
        runClientScript("clientscript.settings_apply_remove_roof".asRSCM(RSCMType.CLIENTSCRIPT))
    }

    private fun setSceneVars(player: Player, roofs: Int, volume: Int) {
        VarPlayerIntMapSetter.set(player, "varbit.option_hide_rooftops_override", roofs)
        VarPlayerIntMapSetter.set(player, "varp.option_areasounds_override", volume)
        VarPlayerIntMapSetter.set(player, "varp.areasounds_override", if (volume == 0) 0 else 1)
    }

    private inner class SceneActors(private val tiles: SceneRegion) {
        private val active = mutableListOf<Npc>()

        fun spawn(type: String, tile: CoordGrid, faceAt: CoordGrid): Npc {
            val npc = Npc(type, tiles[tile])
            npcs.add(npc, SceneLifetime)
            npc.faceSquare(tiles[faceAt])
            active += npc
            return npc
        }

        fun walk(actor: Npc, tile: CoordGrid) = actor.walk(tiles[tile])

        fun replace(tile: CoordGrid, type: String, angle: LocAngle, shape: LocShape) {
            locs.add(tiles[tile], type, SceneLifetime, angle, shape)
        }

        fun remove(actor: Npc) {
            active.remove(actor)
            npcs.del(actor, Int.MAX_VALUE)
        }

        fun removeAll() {
            for (npc in active) npcs.del(npc, Int.MAX_VALUE)
            active.clear()
        }
    }

    private companion object {
        const val SceneLifetime = 3000
        val RevivalVantage = CoordGrid(2606, 9672, 0)
        val AlomoneTile = CoordGrid(2607, 9671, 0)
        val HazeelTile = CoordGrid(2606, 9668, 0)
        val ChestTile = CoordGrid(2611, 9674, 0)
        val Cultists = listOf(
            "npc.hazeel_cultist_cutscene" to CoordGrid(2605, 9675, 0),
            "npc.hazeel_cultist_2_cutscene" to CoordGrid(2606, 9674, 0),
            "npc.hazeel_cultist_cutscene" to CoordGrid(2607, 9675, 0),
            "npc.hazeel_cultist_cutscene" to CoordGrid(2608, 9674, 0),
            "npc.hazeel_cultist_2_cutscene" to CoordGrid(2609, 9675, 0),
        )
        val RevivalCamera = SceneCamera(CoordGrid(2603, 9680, 0), 660, CoordGrid(2608, 9666, 0), 460, 232, 100)
        val RevivalRegion = RegionTemplate.create {
            copy(324, 1207, 0) {
                regionZoneX = 5
                regionZoneZ = 5
                zoneWidth = 4
                zoneLength = 4
            }
        }

        val ArrestVantage = CoordGrid(2574, 3269, 1)
        val StairsTile = CoordGrid(2569, 3267, 1)
        val CerilTile = CoordGrid(2573, 3268, 1)
        val JonesTile = CoordGrid(2570, 3268, 1)
        val CerilReturn = CoordGrid(2566, 3269, 0)
        val CupboardTile = CoordGrid(2573, 3267, 1)
        val WallTile = CoordGrid(2572, 3270, 1)
        val ArrestCamera = SceneCamera(CoordGrid(2567, 3273, 1), 1400, CoordGrid(2571, 3268, 1), 100, 232, 100)
        val ArrestRegion = RegionTemplate.create {
            copy(320, 407, 1) {
                regionZoneX = 5
                regionZoneZ = 5
                zoneWidth = 3
                zoneLength = 3
            }
        }
    }
}
