package org.rsmod.content.bosses.fightcaves

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import java.util.Collections
import java.util.IdentityHashMap
import org.rsmod.annotations.InternalApi
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.config.refs.params
import org.rsmod.api.death.DEATH_KILLER_ATTR
import org.rsmod.api.death.PlayerDeathStartingEvent
import org.rsmod.api.instances.InstanceAttributes
import org.rsmod.api.instances.InstanceId
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.instances.events.InstanceLeaveReason
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.npc.apPlayer2
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.npc.opPlayer2
import org.rsmod.api.player.combatClearQueue
import org.rsmod.api.player.death.DEATH_CAUSE_ATTR
import org.rsmod.api.player.dialogue.mesanims
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.isLogoutBlocked
import org.rsmod.api.player.midiJingle
import org.rsmod.api.player.midiSong
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.output.soundSynth
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.statAdd
import org.rsmod.api.player.vars.intVarp
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

private var Player.fightCaveWave by intVarp("varp.fight_cave_wave")
private var Player.fightCaveRotation by intVarp("varp.fight_cave_rotation")
private var Player.lastCombat by intVarp("varp.lastcombat")

internal class FightCaveRun(
    val player: Player,
    val session: InstanceSession,
    val rotation: Int,
    var wave: Int,
) {
    var won = false
    var waveCleared = false
    var pauseRequested = false
    var jadLethalCycle = -1
    var healersSummoned = false
    var jad: Npc? = null
    val monsters: MutableSet<Npc> = Collections.newSetFromMap(IdentityHashMap())
    val dying: MutableSet<Npc> = Collections.newSetFromMap(IdentityHashMap())
    val healers: MutableSet<Npc> = Collections.newSetFromMap(IdentityHashMap())
    val distractedHealers: MutableSet<Npc> = Collections.newSetFromMap(IdentityHashMap())
    val nextHealCycle: MutableMap<Npc, Int> = IdentityHashMap()
}

@OptIn(InternalApi::class)
@Singleton
internal class FightCaveRuns
@Inject
constructor(
    private val deps: BossDeps,
    private val instances: InstanceManager,
    private val rewards: FightCaveRewards,
    private val aiPlayerInteractions: AiPlayerInteractions,
    private val accessLauncher: ProtectedAccessLauncher,
) {
    private val runs = HashMap<InstanceId, FightCaveRun>()
    private val runByNpc = IdentityHashMap<Npc, FightCaveRun>()

    fun runFor(npc: Npc): FightCaveRun? = runByNpc[npc]

    fun runFor(player: Player): FightCaveRun? =
        instances.sessionForPlayer(player)?.id?.let(runs::get)

    fun hasSavedRun(player: Player): Boolean = player.fightCaveWave in 1..FightCaveWaves.FINAL_WAVE

    fun resumeAfterLogin(player: Player, enter: () -> Unit) {
        if (!hasSavedRun(player)) return
        // EngineLogin follows Login and resets the in-instance flag.
        deps.worldQueues.add(1) {
            if (!player.loggingOut && !player.pendingLogout && !player.clientDisconnected.get() &&
                instances.sessionForPlayer(player) == null && hasSavedRun(player)
            ) {
                enter()
            }
        }
    }

    fun start(player: Player, session: InstanceSession, resuming: Boolean) {
        if (session.id in runs) return
        if (!resuming) {
            player.fightCaveWave = 1
            player.fightCaveRotation = FightCaveArena.rotationAt(System.currentTimeMillis() / 60_000)
        }
        val run = FightCaveRun(player, session, player.fightCaveRotation, player.fightCaveWave)
        runs[session.id] = run
        awaitIntro(run)
    }

    private fun awaitIntro(run: FightCaveRun) {
        deps.worldQueues.add(1) {
            if (!active(run)) return@add
            if (run.player.ui.containsModal("interface.chat_left")) {
                awaitIntro(run)
            } else {
                deps.worldQueues.add(1) { spawnWave(run, initial = true) }
            }
        }
    }

    fun end(id: InstanceId, reason: InstanceLeaveReason) {
        val run = runs.remove(id) ?: return
        val player = run.player
        player.combatClearQueue()
        if (!run.won && run.monsters.isNotEmpty() && run.monsters.all { it.hitpoints == 0 && !it.splits() }) {
            advanceWave(run)
        }
        if (reason == InstanceLeaveReason.Logout) {
            player.attr[InstanceAttributes.LOGIN_EXIT_COORD] =
                if (run.won) FightCaveArena.WIN_EXIT.packed else FightCaveArena.RESUME.packed
        }
        run.monsters.forEach(::despawn)
        run.healers.forEach(::despawn)
        if (run.won) {
            rewards.grant(player, FightCaveWaves.FINAL_WAVE)
        } else if (reason != InstanceLeaveReason.Logout) {
            player.fightCaveWave = 0
            rewards.grant(player, run.wave - 1)
        }
    }

    fun requestPause(player: Player): Boolean {
        val run = runFor(player) ?: return false
        if (!active(run) || run.pauseRequested || run.monsters.isEmpty()) return false
        run.pauseRequested = true
        // UNVERIFIED: wording of the initial logout request (wiki logout procedure).
        player.mes("You will be logged out when you finish the current wave.")
        return true
    }

    private fun ownsArena(run: FightCaveRun): Boolean {
        if (runs[run.session.id] !== run || instances.sessionForPlayer(run.player) !== run.session) {
            return false
        }
        val region = instances.regionOf(run.session) ?: return false
        val coords = run.player.coords
        return coords.x in region.southWest.x..region.northEast.x &&
            coords.z in region.southWest.z..region.northEast.z
    }

    private fun active(run: FightCaveRun): Boolean =
        !run.won && run.player.hitpoints > 0 && ownsArena(run)

    private fun spawnWave(run: FightCaveRun, initial: Boolean = false) {
        if (!active(run)) return
        val wave = run.wave
        val monsters = FightCaveWaves.wave(wave)
        val coords = Array(monsters.size) { index ->
            val tile = FightCaveArena.spawnPoint(wave, run.rotation, index)
            checkNotNull(instances.resolveCoord(run.session, tile)) { "Unmapped Fight Cave tile: $tile" }
        }
        run.waveCleared = false
        val player = run.player
        if (!initial) player.waveJingle()
        player.mes("<col=ef1020>Wave: $wave</col>")
        if (wave == FightCaveWaves.FINAL_WAVE) {
            player.mes("<col=ef1020>Final Challenge!</col>")
            accessLauncher.launchLenient(player) {
                chatNpcSpecific(FightCaveInstance.MASTER_NAME, FightCaveInstance.MASTER, mesanims.angry,
                    "Look out, here comes TzTok-Jad!")
            }
        }
        for ((index, monster) in monsters.withIndex()) {
            val type = if (monsters.getOrNull(index - 1) == monster) monster.alternate else monster.npc
            val npc = spawn(run, type, coords[index])
            run.monsters += npc
            if (monster == FightCaveMonster.TzTokJad) run.jad = npc
            if (monster.ranged) {
                npc.apRangeOverride = RANGED_ATTACK_RANGE
                npc.apPlayer2(player, aiPlayerInteractions)
            } else {
                npc.opPlayer2(player, aiPlayerInteractions)
            }
        }
    }

    private fun spawn(run: FightCaveRun, type: String, coords: CoordGrid): Npc {
        val npc = Npc(type, coords)
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        npc.respawns = false
        instances.attachNpc(run.session.id, npc)
        runByNpc[npc] = run
        return npc
    }

    private fun despawn(npc: Npc) {
        runByNpc.remove(npc)
        if (!npc.isSlotAssigned) return
        instances.detachNpc(npc)
        deps.npcRepo.del(npc, Int.MAX_VALUE)
    }

    fun recordJadImpact(npc: Npc) {
        val run = runByNpc[npc] ?: return
        if (npc.hitpoints != 0 || run.jadLethalCycle != -1 || !ownsArena(run)) return
        run.jadLethalCycle = deps.mapClock.cycle
        if (run.player.hitpoints > 0) {
            // Credit before logout can discard the queued death animation.
            acceptVictory(run, npc)
        }
    }

    fun surviveVictory(event: PlayerDeathStartingEvent): Boolean {
        val run = runFor(event.player) ?: return false
        if (event.queuedAt != run.jadLethalCycle || run.jadLethalCycle == -1) return false
        if (!run.won) {
            val jad = run.jad?.takeIf { it.isSlotAssigned } ?: return false
            acceptVictory(run, jad)
        }
        event.player.clearQueue("queue.death")
        event.player.attr.remove(DEATH_CAUSE_ATTR)
        event.player.attr.remove(DEATH_KILLER_ATTR)
        event.player.statAdd("stat.hitpoints", constant = 1, percent = 0)
        return true
    }

    suspend fun onDeath(access: StandardNpcAccess) {
        val npc = access.npc
        val run = runByNpc[npc] ?: return
        if (!ownsArena(run) || !run.dying.add(npc)) return
        val isJad = npc === run.jad
        if (isJad) {
            if (run.jadLethalCycle == -1 && run.player.hitpoints > 0) acceptVictory(run, npc)
            if (run.won) run.player.combatClearQueue()
        } else if (npc in run.monsters && active(run) && run.monsters.all { it.hitpoints == 0 && !it.splits() }) {
            advanceWave(run)
        }

        access.walk(npc.coords)
        access.noneMode()
        access.hideAllOps()
        access.arriveDelay()
        access.paramOrNull(params.death_sound)?.let { run.player.soundSynth(it) }
        val anim = access.param(params.death_anim)
        access.anim(RSCM.getReverseMapping(RSCMType.SEQ, anim.id))
        access.delay(anim)

        val coords = npc.coords
        despawn(npc)
        run.dying.remove(npc)
        run.distractedHealers.remove(npc)
        run.nextHealCycle.remove(npc)
        if (run.healers.remove(npc)) return
        run.monsters.remove(npc)
        if (isJad) {
            if (run.won) deps.worldQueues.add(FINISH_DELAY) { finish(run) }
            return
        }
        if (!active(run)) return
        if (npc.splits()) {
            repeat(2) {
                val spawn = spawn(run, SMALL_TZKEK, coords)
                run.monsters += spawn
                spawn.opPlayer2(run.player, aiPlayerInteractions)
            }
        }
        if (run.monsters.isEmpty()) {
            if (run.pauseRequested) {
                run.player.mes("The Fight Cave has been paused.")
                run.player.lastCombat = 0
                run.player.preventLogoutUntil = Int.MIN_VALUE
                run.player.combatClearQueue()
                pauseLogout(run)
            } else {
                spawnWave(run)
            }
        }
    }

    private fun advanceWave(run: FightCaveRun) {
        if (run.waveCleared || run.wave == FightCaveWaves.FINAL_WAVE) return
        run.waveCleared = true
        run.wave++
        run.player.fightCaveWave = run.wave
    }

    private fun Npc.splits(): Boolean =
        type.internalName == FightCaveMonster.TzKek.npc ||
            type.internalName == FightCaveMonster.TzKek.alternate

    private fun pauseLogout(run: FightCaveRun) {
        deps.worldQueues.add(1) {
            val player = run.player
            if (!active(run) || player.pendingLogout || player.loggingOut || player.pendingShutdown) return@add
            if (!player.isLogoutBlocked()) player.manualLogout = true
            pauseLogout(run)
        }
    }

    private fun acceptVictory(run: FightCaveRun, jad: Npc) {
        run.won = true
        run.player.fightCaveWave = 0
        rewards.creditJad(jad)
        run.healers.forEach(::despawn)
        run.healers.clear()
    }

    private fun finish(run: FightCaveRun) {
        if (!ownsArena(run)) return
        val player = run.player
        if (player.hitpoints == 0) return
        instances.leave(player, run.session, deps.mapClock.cycle)
        player.waveJingle()
        accessLauncher.launchLenient(player) {
            telejump(FightCaveArena.WIN_EXIT, TeleportType.Exempt)
            chatNpcSpecific(FightCaveInstance.MASTER_NAME, FightCaveInstance.MASTER, mesanims.happy,
                "You even defeated TzTok-Jad, I am most impressed!<br>" +
                    "Please accept this gift.<br>Give cape back to me if you not want it.")
        }
    }

    private fun Player.waveJingle() {
        midiSong("midi.silence")
        midiJingle("jingle.arena_wave_complete", lengthMillis = 4974)
    }

    fun summonHealers(run: FightCaveRun, jad: Npc) {
        if (!active(run) || run.healersSummoned) return
        run.healersSummoned = true
        val jadSpawn = FightCaveArena.spawnPoint(FightCaveWaves.FINAL_WAVE, run.rotation, 0)
        val templates = FightCaveArena.healerSpawnPoints(jadSpawn)
        for (template in templates) {
            val tile = checkNotNull(instances.resolveCoord(run.session, template))
            if (run.healers.any { it.spawnCoords == tile }) continue
            val healer = spawn(run, HEALER, tile)
            run.healers += healer
            scheduleHealerTick(run, healer, jad)
        }
    }

    fun distractHealer(run: FightCaveRun, healer: Npc) {
        if (healer in run.healers) run.distractedHealers += healer
    }

    private fun scheduleHealerTick(run: FightCaveRun, healer: Npc, jad: Npc) {
        deps.worldQueues.add(1) { tickHealer(run, healer, jad) }
    }

    private fun tickHealer(run: FightCaveRun, healer: Npc, jad: Npc) {
        if (!active(run) || !healer.isSlotAssigned || healer.hitpoints <= 0 || jad.hitpoints <= 0) return
        val distracted = healer in run.distractedHealers
        if (distracted && !healer.isWithinDistance(run.player, HEALER_LEASH)) {
            run.distractedHealers -= healer
            healer.resetMode()
        }
        if (healer.isWithinDistance(jad, HEALER_HEAL_RANGE)) {
            healJad(run, healer, jad)
        }
        if (healer !in run.distractedHealers && !healer.isWithinDistance(jad, 1) &&
            healer.routeDestination.isEmpty()
        ) {
            healer.walk(jad.coords)
        }
        scheduleHealerTick(run, healer, jad)
    }

    private fun healJad(run: FightCaveRun, healer: Npc, jad: Npc) {
        val now = deps.mapClock.cycle
        if (jad.hitpoints >= jad.baseHitpointsLvl || now < (run.nextHealCycle[healer] ?: 0)) return
        run.nextHealCycle[healer] = now + HEALER_HEAL_INTERVAL
        if (healer !in run.distractedHealers) healer.faceNpc(jad)
        healer.anim(HEAL_SEQ)
        jad.spotanim(HEAL_SPOTANIM, height = 256)
        run.player.soundSynth(HEAL_SOUND)
        jad.hitpoints = (jad.hitpoints + HEALER_HEAL_AMOUNT).coerceAtMost(jad.baseHitpointsLvl)
        if (jad.hitpoints >= jad.baseHitpointsLvl) run.healersSummoned = false
    }

    fun woundedNear(mejKot: Npc): Npc? {
        val run = runByNpc[mejKot] ?: return null
        if (!active(run)) return null
        return run.monsters.firstOrNull {
            it.isSlotAssigned && it.hitpoints > 0 && it.hitpoints * 2 < it.baseHitpointsLvl &&
                (it === mejKot || mejKot.isWithinDistance(it, 1))
        }
    }

    fun mejKotHeal(mejKot: Npc) {
        val target = woundedNear(mejKot) ?: return
        mejKot.anim(HEAL_SEQ)
        if (target !== mejKot) mejKot.faceNpc(target)
        target.spotanim(HEAL_SPOTANIM, height = 64)
        runByNpc[mejKot]?.player?.soundSynth(HEAL_SOUND)
        target.hitpoints = (target.hitpoints + MEJKOT_HEAL_AMOUNT).coerceAtMost(target.baseHitpointsLvl)
    }

    private companion object {
        const val FINISH_DELAY = 3

        // UNVERIFIED: initial ranged pursuit distance (normal Fight Cave attacks).
        const val RANGED_ATTACK_RANGE = 15
        const val SMALL_TZKEK = "npc.tzhaar_fightcave_swarm_2spawn"
        const val HEALER = "npc.tzhaar_fightcave_swarm_boss_cleric"
        const val HEAL_SEQ = "seq.lizard_cleric_heal"
        const val HEAL_SPOTANIM = "spotanim.tzhaar_heal"
        const val HEAL_SOUND = "synth.selfheal"
        const val HEALER_HEAL_AMOUNT = 5
        const val HEALER_HEAL_INTERVAL = 4
        const val HEALER_HEAL_RANGE = 5

        // UNVERIFIED: how far a Yt-HurKot pursues a player before returning to Jad.
        const val HEALER_LEASH = 5
        const val MEJKOT_HEAL_AMOUNT = 10
    }
}
