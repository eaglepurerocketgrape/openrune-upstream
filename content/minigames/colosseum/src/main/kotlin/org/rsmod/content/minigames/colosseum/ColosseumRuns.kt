package org.rsmod.content.minigames.colosseum

import jakarta.inject.Inject
import jakarta.inject.Provider
import jakarta.inject.Singleton
import java.util.IdentityHashMap
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.config.refs.BaseParams
import org.rsmod.api.instances.InstanceId
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.npc.apPlayer2
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.npc.opPlayer2
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.player.vars.intVarp
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.map.CoordGrid

internal var Player.colosseumGlory by intVarp("varp.colosseum_glory")
internal var Player.colosseumWavesCompleted by intVarp("varp.total_colosseum_waves_completed")

// Read by the intermission interface's glory and time summaries.
internal var Player.colosseumCurrentGlory by intVarp("varp.colosseum_current_glory")
internal var Player.colosseumLastWaveDuration by intVarp("varp.colosseum_last_wave_duration")
internal var Player.colosseumTotalDuration by intVarp("varp.colosseum_total_duration")
internal var Player.colosseumLastModifierGlory by intVarp("varp.colosseum_last_modifier_glory")

// UNVERIFIED: unit of the stored best time is game ticks (guess)
internal var Player.colosseumBestTime by intVarp("varp.colosseum_killtime")

internal enum class RunState {
    Waiting,
    Fighting,
    Done,
}

internal class ColosseumRun(val player: Player, val session: InstanceSession) {
    var state = RunState.Waiting
    var cleared = 0
    var glory = 0
    var startTick = -1
    var waveStartTick = 0
    val modifiers: MutableSet<ColosseumModifier> = linkedSetOf()
    val pool: MutableList<ColosseumRewards.Reward> = ArrayList()

    /** The next wave's offered modifiers and reward, rolled once when first shown and kept until used. */
    var offered: List<ColosseumModifier>? = null
    var preview: List<ColosseumRewards.Reward>? = null
    var previous: List<ColosseumRewards.Reward> = emptyList()
    val monsters: MutableSet<Npc> = java.util.Collections.newSetFromMap(IdentityHashMap())

    val nextWave: Int get() = cleared + 1
}

@Singleton
internal class ColosseumRuns
@Inject
constructor(
    private val deps: BossDeps,
    private val instances: InstanceManager,
    private val launcher: ProtectedAccessLauncher,
    private val aiPlayerInteractions: AiPlayerInteractions,
    private val sol: Provider<SolHeredit>,
    private val chest: Provider<ColosseumRewardChest>,
) {
    private val runs = HashMap<InstanceId, ColosseumRun>()
    private val runByNpc = IdentityHashMap<Npc, ColosseumRun>()

    fun runFor(session: InstanceSession): ColosseumRun? = runs[session.id]

    fun start(player: Player, session: InstanceSession) {
        // A run lost to a server stop leaves the flag set, which would skip the next first open.
        player.colosseumLootOpened = false
        runs[session.id] = ColosseumRun(player, session)
    }

    fun end(id: InstanceId) {
        val run = runs.remove(id) ?: return
        run.state = RunState.Done
        run.monsters.forEach { runByNpc.remove(it) }
        chest.get().reset(run.player, run)
    }

    fun offers(run: ColosseumRun): List<ColosseumModifier> =
        run.offered
            ?: (if (run.nextWave > ColosseumWaves.FINAL_REGULAR_WAVE) {
                    emptyList()
                } else {
                    ColosseumModifier.offers(run.modifiers) { deps.random.of(it) }
                })
                .also { run.offered = it }

    fun preview(run: ColosseumRun): List<ColosseumRewards.Reward> =
        run.preview
            ?: ColosseumRewards.forWave(run.nextWave) { deps.random.of(it) }.also { run.preview = it }

    /** Starts the next wave. A wave that has modifiers on offer needs one chosen. */
    fun beginWave(run: ColosseumRun, modifier: ColosseumModifier?) {
        if (run.state != RunState.Waiting) return
        run.offered = null
        if (modifier != null) {
            run.modifiers += modifier
            run.player.colosseumLastModifierGlory = modifier.glory
        }
        run.state = RunState.Fighting
        val wave = run.nextWave
        if (run.startTick < 0) run.startTick = deps.mapClock.cycle
        deps.worldQueues.add(WAVE_START_DELAY) { spawnWave(run, wave) }
    }

    private fun live(run: ColosseumRun, wave: Int): Boolean =
        runs[run.session.id] === run && run.state == RunState.Fighting && run.nextWave == wave

    private fun spawnWave(run: ColosseumRun, wave: Int) {
        if (!live(run, wave)) return
        run.waveStartTick = deps.mapClock.cycle
        if (wave == ColosseumWaves.SOL_WAVE) {
            run.player.mes("<col=e00a19>Sol Heredit jumps down from his seat...</col>")
            val npc = spawnAt(run, ColosseumMonster.Sol, ColosseumArena.SOL) ?: return
            sol.get().start(run, npc)
            return
        }
        run.player.mes("<col=e00a19>Wave: $wave</col>")
        val quartet = ColosseumModifier.Quartet in run.modifiers
        val duo = ColosseumModifier.DynamicDuo in run.modifiers
        val free = ColosseumArena.SPAWN_POINTS.toMutableList()
        val anchor = ColosseumArena.WARBAND_ANCHORS[deps.random.of(ColosseumArena.WARBAND_ANCHORS.size)]
        var warband = 0
        for (monster in ColosseumWaves.main(wave, quartet, duo)) {
            val point =
                if (monster in ColosseumMonster.warband || (monster == ColosseumMonster.Archer && quartet)) {
                    ColosseumArena.warband(anchor, warband++)
                } else {
                    free.removeAt(deps.random.of(free.size))
                }
            spawnAt(run, monster, point)
        }
        if (ColosseumWaves.reinforcements(wave).isNotEmpty()) {
            deps.worldQueues.add(ColosseumWaves.REINFORCEMENT_TICKS) { spawnReinforcements(run, wave) }
        }
    }

    private fun spawnReinforcements(run: ColosseumRun, wave: Int) {
        if (!live(run, wave)) return
        val minimus = instances.resolveCoord(run.session, ColosseumArena.MINIMUS) ?: return
        val at = run.player.coords
        val from = ColosseumArena.MINIMUS.translate(at.x - minimus.x, at.z - minimus.z)
        for ((index, monster) in ColosseumWaves.reinforcements(wave).withIndex()) {
            spawnAt(run, monster, ColosseumArena.gate(from, index))
        }
    }

    private fun spawnAt(run: ColosseumRun, monster: ColosseumMonster, point: CoordGrid): Npc? {
        val coords = instances.resolveCoord(run.session, point) ?: return null
        val type =
            if (monster == ColosseumMonster.Minotaur && ColosseumModifier.RedFlag in run.modifiers) {
                ColosseumMonster.MinotaurRoute.npc
            } else {
                monster.npc
            }
        val npc = Npc(type, coords)
        deps.npcRepo.add(npc, Int.MAX_VALUE)
        npc.respawns = false
        instances.attachNpc(run.session.id, npc)
        runByNpc[npc] = run
        run.monsters += npc
        if (type in RANGED_TYPES) {
            npc.apRangeOverride = RANGED_ATTACK_RANGE
            npc.apPlayer2(run.player, aiPlayerInteractions)
        } else {
            npc.opPlayer2(run.player, aiPlayerInteractions)
        }
        return npc
    }

    suspend fun onDeath(access: StandardNpcAccess, monster: ColosseumMonster) {
        val npc = access.npc
        val run = runByNpc.remove(npc)
        // The clear is decided at death, not after the animation, so a late callback cannot pay twice.
        if (run != null && run.state == RunState.Fighting && run.monsters.remove(npc)) {
            if (monster == ColosseumMonster.Sol) killCount(run, npc)
            if (run.monsters.isEmpty()) waveCleared(run)
        }
        access.noneMode()
        access.hideAllOps()
        access.anim(monster.deathSeq)
        access.delay(monster.deathTicks)
        deps.npcRepo.del(npc, Int.MAX_VALUE)
    }

    private fun killCount(run: ColosseumRun, npc: Npc) {
        val varp = npc.paramOrNull(BaseParams.killcount_varp) ?: return
        val count = run.player.vars[varp] + 1
        VarPlayerIntMapSetter.set(run.player, varp, count)
        run.player.mes("Your Sol Heredit kill count is: <col=ff0000>$count</col>.")
    }

    private fun waveCleared(run: ColosseumRun) {
        val player = run.player
        val wave = run.nextWave
        val duration = deps.mapClock.cycle - run.waveStartTick
        run.cleared = wave
        run.state = if (wave == ColosseumWaves.SOL_WAVE) RunState.Done else RunState.Waiting
        run.glory += ColosseumRewards.glory(wave, run.modifiers)
        val reward = preview(run)
        run.pool += reward
        run.previous = reward
        run.preview = null
        player.colosseumWavesCompleted += 1
        player.colosseumCurrentGlory = run.glory
        player.colosseumLastWaveDuration = duration
        player.colosseumTotalDuration = deps.mapClock.cycle - run.startTick
        player.mes("Wave $wave completed! Wave duration: <col=e00a19>${clock(duration)}</col>")
        if (wave != ColosseumWaves.SOL_WAVE) return
        run.pool += ColosseumRewards.completion { deps.random.of(it) }
        val total = deps.mapClock.cycle - run.startTick
        val best = player.colosseumBestTime
        val record = best == 0 || total < best
        if (record) player.colosseumBestTime = total
        // UNVERIFIED: the message when the time is not a personal best (guess)
        val note = if (record) " (new personal best)" else " (personal best: ${clock(best)})"
        player.mes("Colosseum duration: <col=e00a19>${clock(total)}</col>$note")
        claim(run)
    }

    /** Ends the run and opens its reward chest, or just leaves when nothing was earned. */
    fun claim(run: ColosseumRun) {
        val player = run.player
        if (run.cleared == 0) {
            forfeit(player, run)
            leave(run, player)
            return
        }
        run.state = RunState.Done
        commit(run)
        if (!launcher.launch(player) { chest.get().open(this, run) }) {
            // UNVERIFIED: reminder text when the chest cannot open at once (guess)
            player.mes("Speak to Minimus to collect your rewards.")
        }
    }

    /** Gives up the run from the intermission: loot is lost and the player leaves the arena. */
    fun abandon(run: ColosseumRun) {
        if (runs[run.session.id] !== run) return
        forfeit(run.player, run)
        leave(run, run.player)
    }

    fun forfeit(player: Player, run: ColosseumRun) {
        if (runs[run.session.id] !== run) return
        commit(run)
        run.pool.clear()
        end(run.session.id)
    }

    // The best Glory is committed once, when the run ends.
    private fun commit(run: ColosseumRun) {
        if (run.glory > run.player.colosseumGlory) run.player.colosseumGlory = run.glory
        run.glory = 0
    }

    private fun leave(run: ColosseumRun, player: Player) {
        deps.worldQueues.add(1) {
            if (instances.sessionForPlayer(player)?.id != run.session.id) return@add
            val exit = instances.leave(player, run.session, deps.mapClock.cycle)
            PathingEntityCommon.telejump(player, deps.collision, exit)
        }
    }

    private fun clock(ticks: Int): String {
        val seconds = ticks * 3 / 5
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }

    private companion object {
        const val WAVE_START_DELAY = 6
        const val RANGED_ATTACK_RANGE = 12

        val RANGED_TYPES =
            setOf(
                ColosseumMonster.Seer.npc,
                ColosseumMonster.Archer.npc,
                ColosseumMonster.Shaman.npc,
                ColosseumMonster.Javelin.npc,
                ColosseumMonster.Manticore.npc,
            )
    }
}
