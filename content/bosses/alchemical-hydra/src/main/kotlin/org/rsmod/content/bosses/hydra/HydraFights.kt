package org.rsmod.content.bosses.hydra

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.SpotanimType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import kotlin.math.abs
import kotlin.random.Random
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.runtime.bossProjectile
import org.rsmod.api.bosses.runtime.encounter
import org.rsmod.api.bosses.runtime.runAbility
import org.rsmod.api.bosses.runtime.suppressAttacks
import org.rsmod.api.instances.InstanceId
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.mechanics.toxins.impl.PlayerPoison
import org.rsmod.api.npc.apPlayer2
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.player.hit.modifier.NoopPlayerHitModifier
import org.rsmod.api.player.hit.queueHit
import org.rsmod.api.player.output.ChatType
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.route.RouteFactory
import org.rsmod.api.route.walkTo
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.player.PlayerUid
import org.rsmod.game.hit.HitBuilder
import org.rsmod.game.hit.HitType
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey

internal class HydraFight(val playerUid: PlayerUid, val session: InstanceSession, val npc: Npc) {
    var phase = HydraPhase.Serpentine
    var weakened = false
    var power = 0
    var transitioning = false
    var untilSpecial = 3
    var ranged = Random.nextBoolean()
    var lastRanged: Boolean? = null
    var styleCount = 0
    var started = false
}

@Singleton
internal class HydraFights
@Inject
constructor(
    private val deps: BossDeps,
    private val instances: InstanceManager,
    private val aiPlayerInteractions: AiPlayerInteractions,
    private val routes: RouteFactory,
    private val objects: ObjRepository,
) {
    private val fights = mutableMapOf<InstanceId, HydraFight>()
    private val runningVents = mutableSetOf<InstanceId>()
    private val burning = mutableSetOf<InstanceId>()
    private val poisoned = mutableSetOf<InstanceId>()

    fun fightFor(npc: Npc): HydraFight? =
        instances.instanceForNpc(npc)?.let(fights::get)?.takeIf { it.npc === npc }

    fun spawnHydra(session: InstanceSession, player: Player) {
        val coords = checkNotNull(instances.resolveCoord(session, HydraLair.SPAWN))
        val type = checkNotNull(ServerCacheManager.getNpc(HydraPhase.Serpentine.npc))
        val hydra = Npc(type, coords)
        deps.npcRepo.add(hydra, Int.MAX_VALUE)
        hydra.respawns = false
        hydra.apRangeOverride = ATTACK_RANGE
        instances.attachNpc(session.id, hydra)
        fights[session.id] = HydraFight(player.uid, session, hydra)
        if (inLair(session, player.coords) && hasHydraTask(player, type)) wake(session, player)
    }

    fun wake(session: InstanceSession, player: Player) {
        val fight = fights[session.id] ?: return
        if (fight.started) return
        fight.started = true
        instances.startBossFight(fight.npc)
        fight.npc.apPlayer2(player, aiPlayerInteractions)
        if (!runningVents.add(session.id)) return
        val uid = player.uid
        deps.worldQueues.add(FIRST_VENT_TICKS) { ventPulse(session, uid) }
    }

    fun isFighting(session: InstanceSession): Boolean = fights[session.id]?.started == true

    fun remove(npc: Npc) {
        val id = instances.instanceForNpc(npc) ?: return
        fights.remove(id)
        instances.detachNpc(npc)
    }

    fun leave(player: Player, id: InstanceId) {
        fights.remove(id)
        runningVents.remove(id)
        burning.remove(id)
        if (poisoned.remove(id)) PlayerPoison.clear(player)
        val session = instances.sessionForId(id) ?: return
        val region = instances.regionOf(session) ?: return
        val start = ZoneKey.from(region.southWest)
        val end = ZoneKey.from(region.northEast)
        for (x in start.x..end.x) for (z in start.z..end.z) {
            for (obj in objects.findAll(ZoneKey(x, z, start.level)).toList()) {
                objects.del(obj, Int.MAX_VALUE)
            }
        }
    }

    fun respawnLater(fight: HydraFight) {
        withPlayerLater(fight, RESPAWN_TICKS) { spawnHydra(fight.session, it) }
    }

    fun onIncomingHit(hydra: Npc, hit: HitBuilder) {
        val fight = fightFor(hydra) ?: return
        if (!fight.started || fight.transitioning) {
            hit.damage = 0
        } else if (fight.phase.weakness != null && !fight.weakened && hit.damage > 0) {
            fight.playerUid.resolve(deps.playerList)?.mes(
                "The Alchemical Hydra's defences partially absorb your attack!", ChatType.Spam,
            )
            hit.damage /= 4
        }
    }

    fun hitpointsFloor(hydra: Npc): Int {
        val fight = fightFor(hydra) ?: return 0
        return if (!fight.started || fight.transitioning) hydra.hitpoints else fight.phase.floor
    }

    fun onDamage(hydra: Npc) {
        val fight = fightFor(hydra) ?: return
        val next = fight.phase.next ?: return
        if (fight.transitioning || hydra.hitpoints > fight.phase.floor) return
        fight.transitioning = true
        hydra.routeDestination.clear()
        hydra.movementLocked = true
        deps.suppressAttacks(hydra, TRANSITION_TICKS + 1)
        hydra.anim(fight.phase.transitionSeq)
        fightLater(fight, TRANSITION_TICKS) { player ->
            morph(hydra, checkNotNull(fight.phase.transition))
            hydra.anim(checkNotNull(next.spawnSeq))
            if (next == HydraPhase.Enraged) player.mes("The Alchemical Hydra becomes enraged!")
            fightLater(fight, TRANSFORM_TICKS) {
                fight.phase = next
                fight.weakened = false
                fight.power = 0
                fight.transitioning = false
                fight.styleCount = 0
                fight.untilSpecial = FIRST_SPECIAL
                if (next == HydraPhase.Enraged) {
                    fight.ranged = fight.lastRanged != true
                    deps.encounter(hydra).attackRateOverride = ENRAGED_ATTACK_RATE
                }
                morph(hydra, next.npc)
                hydra.movementLocked = false
                hydra.apPlayer2(player, aiPlayerInteractions)
            }
        }
    }

    fun nextAction(hydra: Npc, target: Player) {
        val fight = fightFor(hydra) ?: return
        if (!fight.started || fight.transitioning || !inLair(fight.session, target.coords)) return
        if (fight.untilSpecial == 0) {
            fight.untilSpecial = SPECIAL_EVERY
            when (fight.phase) {
                HydraPhase.Serpentine, HydraPhase.Enraged -> poison(fight, target)
                HydraPhase.Electric -> lightning(fight)
                HydraPhase.Flame -> flames(fight)
            }
            return
        }
        fight.untilSpecial--
        deps.runAbility(hydra, target, standardAbility(fight.power, fight.ranged, fight.phase))
        fight.lastRanged = fight.ranged
        val enraged = fight.phase == HydraPhase.Enraged
        if (enraged || ++fight.styleCount >= STYLE_SWITCH) {
            fight.styleCount = 0
            fight.ranged = !fight.ranged
            if (!enraged && fight.untilSpecial > 0) {
                val phase = fight.phase
                fightLater(fight, STYLE_SWITCH_ANIM_DELAY) {
                    if (!fight.transitioning && fight.phase == phase) hydra.anim(phase.switchSeq)
                }
            }
        }
    }

    private fun poison(fight: HydraFight, target: Player) {
        fight.npc.anim(fight.phase.specialSeq)
        val centre = target.coords
        val other = buildList {
            for (x in -2..2) for (z in -2..2) {
                if (x == 0 && z == 0) continue
                val tile = centre.translate(x, z)
                if (inLair(fight.session, tile)) add(tile)
            }
        }.shuffled().take(4)
        for ((index, tile) in (listOf(centre) + other).withIndex()) {
            deps.bossProjectile(
                spotanim = POISON_ORB.asRSCM(RSCMType.SPOTANIM),
                src = centre(fight.npc), target = tile,
                startHeight = 40, endHeight = 31, delay = 30,
                travel = 60 + 5 * centre.chebyshevDistance(tile), curve = 0,
            )
            spotanim(POISON_SPLASH, tile, delay = 90 + 5 * centre.chebyshevDistance(tile))
            withPlayerLater(fight, POISON_LAND_TICKS) { player ->
                spotanim(POISON_LANDING, tile)
                if (player.coords.chebyshevDistance(tile) <= 1) {
                    PlayerPoison.incidentalPoisonHit(player, Random.nextInt(1, 8))
                    if (PlayerPoison.tryPoison(player, initialDamage = if (index == 0) 6 else 4)) {
                        poisoned.add(fight.session.id)
                    }
                }
                poisonPool(fight, tile, POOL_TICKS)
            }
        }
    }

    private fun poisonPool(fight: HydraFight, tile: CoordGrid, remaining: Int) {
        if (remaining == 0) return
        withPlayerLater(fight, 1) { player ->
            spotanim(POOL, tile)
            if (player.coords == tile) PlayerPoison.incidentalPoisonHit(player, Random.nextInt(1, 13))
            poisonPool(fight, tile, remaining - 1)
        }
    }

    private fun lightning(fight: HydraFight) {
        val origin = instanceTile(fight.session, HydraLair.CENTRE).translate(3, 3)
        fight.npc.anim(fight.phase.specialSeq)
        spotanim(LIGHTNING_CASTER, origin)
        fightLater(fight, 3) {
            if (fight.transitioning || fight.phase != HydraPhase.Electric) return@fightLater
            for ((index, corner) in HydraLair.CORNERS.withIndex()) {
                val tile = instanceTile(fight.session, corner)
                deps.bossProjectile(
                    spotanim = LIGHTNING_ORB.asRSCM(RSCMType.SPOTANIM), src = origin, target = tile,
                    startHeight = 63, endHeight = 0, delay = 15 + 30 * index, travel = 15, curve = 0,
                )
                fightLater(fight, index + 1) { chaseLightning(fight, tile, LIGHTNING_TICKS) }
            }
        }
    }

    private fun chaseLightning(fight: HydraFight, from: CoordGrid, remaining: Int) {
        if (remaining == 0) return
        fightLater(fight, 1) { player ->
            if (fight.transitioning || fight.phase != HydraPhase.Electric) return@fightLater
            val tile = step(from, player.coords)
            spotanim(LIGHTNING_TRAVEL, tile)
            if (tile == player.coords) {
                deps.runAbility(fight.npc, player, LIGHTNING_ABILITY)
                player.frozen = true
                player.routeDestination.clear()
                // UNVERIFIED: lightning bind duration (wiki description).
                player.timer("timer.combat_freeze", 5)
            } else {
                chaseLightning(fight, tile, remaining - 1)
            }
        }
    }

    private fun flames(fight: HydraFight) {
        val hydra = fight.npc
        val centre = instanceTile(fight.session, HydraLair.CENTRE)
        deps.suppressAttacks(hydra, FLAME_APPROACH_TICKS)
        hydra.clearInteraction()
        hydra.walkTo(routes, centre) {
            val player = activePlayer(fight) ?: return@walkTo
            if (fight.transitioning || fight.phase != HydraPhase.Flame) return@walkTo
            if (hydra.coords != centre) {
                hydra.apPlayer2(player, aiPlayerInteractions)
                return@walkTo
            }
            val origin = centre(hydra)
            val dx = player.coords.x - origin.x
            val dz = player.coords.z - origin.z
            val east = if (abs(dx) > abs(dz)) dx.sign() else 0
            val north = if (east == 0) dz.sign().takeUnless { it == 0 } ?: 1 else 0
            player.mes("The Alchemical Hydra temporarily stuns you.")
            player.frozen = true
            player.routeDestination.clear()
            player.timer("timer.combat_freeze", FLAME_START_TICKS)
            deps.suppressAttacks(hydra, FLAME_RESUME_TICKS)
            flameWall(fight, origin, east, north, FLAME_START_TICKS)
            flameWall(fight, origin, north, -east, FLAME_START_TICKS + 3)
            fightLater(fight, FLAME_START_TICKS + 6) {
                if (!fight.transitioning && fight.phase == HydraPhase.Flame) {
                    hydra.anim(HydraPhase.Flame.specialSeq)
                    chaseFlame(fight, origin.translate(east * 3, north * 3), FLAME_TICKS)
                }
            }
            fightLater(fight, FLAME_RESUME_TICKS) {
                if (fight.phase == HydraPhase.Flame && !fight.transitioning) hydra.apPlayer2(it, aiPlayerInteractions)
            }
        }
    }

    private fun flameWall(fight: HydraFight, origin: CoordGrid, dx: Int, dz: Int, delay: Int) {
        fightLater(fight, delay) {
            if (fight.transitioning || fight.phase != HydraPhase.Flame) return@fightLater
            fight.npc.anim(HydraPhase.Flame.specialSeq)
            for (offset in -2..1) {
                val start = origin.translate(dx * 3 - dz * offset, dz * 3 + dx * offset)
                deps.bossProjectile(
                    spotanim = FLAME_ORB.asRSCM(RSCMType.SPOTANIM), src = origin, target = start,
                    startHeight = 35, endHeight = 0, delay = 30, travel = 15, curve = 0,
                )
                for (index in 0..7) {
                    val tile = start.translate(dx * index, dz * index)
                    if (!inLair(fight.session, tile)) break
                    val cycles = 45 + 5 * index
                    spotanim(FIRE, tile, delay = cycles)
                    withPlayerLater(fight, (cycles + 29) / 30) { fireTile(fight, tile, LAID_FIRE_TICKS) }
                }
            }
        }
    }

    private fun fireTile(fight: HydraFight, tile: CoordGrid, remaining: Int) {
        if (remaining == 0) return
        withPlayerLater(fight, 1) { player ->
            if (player.coords == tile) burn(fight, player)
            fireTile(fight, tile, remaining - 1)
        }
    }

    private fun chaseFlame(fight: HydraFight, from: CoordGrid, remaining: Int) {
        if (remaining == 0) return
        fightLater(fight, 1) { player ->
            if (fight.transitioning || fight.phase != HydraPhase.Flame) return@fightLater
            val tile = step(from, player.coords)
            if (!inLair(fight.session, tile)) return@fightLater
            spotanim(FIRE, tile)
            fireTile(fight, tile, LAID_FIRE_TICKS)
            if (tile == player.coords) burn(fight, player)
            else chaseFlame(fight, tile, remaining - 1)
        }
    }

    private fun burn(fight: HydraFight, player: Player) {
        if (!burning.add(fight.session.id)) return
        damage(player, Random.nextInt(1, 26))
        player.mes("The fire scorches you leaving a lingering burn...", ChatType.Spam)
        burnTick(fight, BURN_HITS)
    }

    private fun burnTick(fight: HydraFight, remaining: Int) {
        withPlayerLater(fight, BURN_INTERVAL) { player ->
            damage(player, BURN_DAMAGE)
            if (remaining > 1) {
                player.mes("You continue to suffer from the burn.", ChatType.Spam)
                burnTick(fight, remaining - 1)
            } else {
                player.mes("The burn clears up.", ChatType.Spam)
                burning.remove(fight.session.id)
            }
        }
    }

    private fun damage(player: Player, amount: Int) {
        player.queueHit(1, HitType.Typeless, amount, NoopPlayerHitModifier)
    }

    private fun ventPulse(session: InstanceSession, uid: PlayerUid) {
        if (activePlayer(session, uid) == null) return
        ventAnim(session, "seq.hydra_geyser")
        deps.worldQueues.add(VENT_LAND_TICKS) {
            val active = fights[session.id]
            val player = activePlayer(session, uid)
            if (player != null && active != null && active.started && !active.transitioning && active.npc.hitpoints > 0) {
                sprayVents(active, player)
            }
        }
        deps.worldQueues.add(VENT_CLOSE_TICKS) {
            if (activePlayer(session, uid) != null) ventAnim(session, "seq.hydra_geyser_off")
        }
        deps.worldQueues.add(VENT_PERIOD) { ventPulse(session, uid) }
    }

    private fun ventAnim(session: InstanceSession, seq: String) {
        for (vent in HydraVent.entries) {
            val tile = instanceTile(session, vent.tile)
            deps.locRepo.findExact(tile, LocShape.CentrepieceStraight)?.let { deps.worldRepo.locAnim(it, seq) }
        }
    }

    private fun sprayVents(fight: HydraFight, player: Player) {
        val weakness = fight.phase.weakness ?: return
        val hydra = fight.npc
        for (vent in HydraVent.entries) {
            val tile = instanceTile(fight.session, vent.tile)
            val x = tile.x.coerceIn(hydra.coords.x, hydra.coords.x + HYDRA_SIZE - 1)
            val z = tile.z.coerceIn(hydra.coords.z, hydra.coords.z + HYDRA_SIZE - 1)
            if (CoordGrid(x, z, tile.level).chebyshevDistance(tile) > VENT_RADIUS) continue
            if (vent == weakness) {
                if (!fight.weakened) player.mes("The chemicals neutralise the Alchemical Hydra's defences!", ChatType.Spam)
                fight.weakened = true
            } else {
                fight.power = minOf(HYDRA_MAX_POWER, fight.power + 1)
                player.mes("The chemicals are absorbed by the Alchemical Hydra, empowering it further!", ChatType.Spam)
            }
        }
    }

    fun inLair(session: InstanceSession, tile: CoordGrid): Boolean {
        val base = instances.resolveCoord(session, HydraLair.CENTRE) ?: return false
        val x = tile.x - base.x + HydraLair.CENTRE.x
        val z = tile.z - base.z + HydraLair.CENTRE.z
        return tile.level == base.level && x in HydraLair.MIN_X..HydraLair.MAX_X && z in HydraLair.MIN_Z..HydraLair.MAX_Z
    }

    private fun Int.sign(): Int = compareTo(0)

    private fun centre(npc: Npc): CoordGrid = npc.coords.translate(3, 3)

    private fun step(from: CoordGrid, to: CoordGrid): CoordGrid =
        from.translate((to.x - from.x).sign(), (to.z - from.z).sign())

    private fun spotanim(name: String, tile: CoordGrid, delay: Int = 0) {
        deps.worldRepo.spotanimMap(SpotanimType(name.asRSCM(RSCMType.SPOTANIM)), tile, delay = delay)
    }

    private fun morph(npc: Npc, into: String) {
        npc.transmog(checkNotNull(ServerCacheManager.getNpc(into)), Int.MAX_VALUE)
    }

    private fun instanceTile(session: InstanceSession, tile: CoordGrid): CoordGrid =
        checkNotNull(instances.resolveCoord(session, tile))

    private fun activePlayer(fight: HydraFight): Player? = activePlayer(fight.session, fight.playerUid)

    private fun activePlayer(session: InstanceSession, uid: PlayerUid): Player? {
        val player = uid.resolve(deps.playerList) ?: return null
        if (player.hitpoints <= 0 || instances.sessionForPlayer(player) !== session) return null
        val region = instances.regionOf(session) ?: return null
        if (player.coords.x !in region.southWest.x..region.northEast.x ||
            player.coords.z !in region.southWest.z..region.northEast.z
        ) return null
        return player
    }

    private fun withPlayerLater(fight: HydraFight, ticks: Int, action: (Player) -> Unit) {
        deps.worldQueues.add(ticks) { activePlayer(fight)?.let(action) }
    }

    private fun fightLater(fight: HydraFight, ticks: Int, action: (Player) -> Unit) {
        withPlayerLater(fight, ticks) {
            if (fights[fight.session.id] === fight && fight.npc.isSlotAssigned && fight.npc.hitpoints > 0) action(it)
        }
    }

    private companion object {
        const val POISON_ORB = "spotanim.hydraboss_pools_proj"
        const val POISON_SPLASH = "spotanim.hydraboss_pools_splash"
        const val POISON_LANDING = "spotanim.hydraboss_pools_landing_0"
        const val POOL = "spotanim.hydraboss_pools_landed_0"
        const val LIGHTNING_CASTER = "spotanim.hydraboss_lightning_caster"
        const val LIGHTNING_ORB = "spotanim.hydraboss_lightning_travel"
        const val LIGHTNING_TRAVEL = "spotanim.hydraboss_shockwave"
        const val FIRE = "spotanim.hydraboss_fire"
        const val FLAME_ORB = "spotanim.hydraboss_fire_travel"
        const val HYDRA_SIZE = 6
        const val ATTACK_RANGE = 10
        const val RESPAWN_TICKS = 42
        const val STYLE_SWITCH = 3
        const val STYLE_SWITCH_ANIM_DELAY = 4
        const val FIRST_SPECIAL = 3
        const val SPECIAL_EVERY = 9
        const val TRANSITION_TICKS = 3
        const val TRANSFORM_TICKS = 1
        const val FIRST_VENT_TICKS = 6
        const val VENT_PERIOD = 8
        const val VENT_LAND_TICKS = 2
        const val VENT_CLOSE_TICKS = 5

        // UNVERIFIED: vent footprint tolerance and empowerment scaling (wiki description).
        const val VENT_RADIUS = 1
        const val POISON_LAND_TICKS = 3

        // UNVERIFIED: full poison-pool and lightning duration (estimated from packets).
        const val POOL_TICKS = 30
        const val LIGHTNING_TICKS = 20
        const val FLAME_START_TICKS = 2

        // UNVERIFIED: chase path, movement collision and fire decay (wiki description).
        const val FLAME_APPROACH_TICKS = 20
        const val FLAME_RESUME_TICKS = 15
        const val FLAME_TICKS = 10
        const val LAID_FIRE_TICKS = 35
        const val BURN_HITS = 5
        const val BURN_DAMAGE = 5
        const val BURN_INTERVAL = 5
    }
}
