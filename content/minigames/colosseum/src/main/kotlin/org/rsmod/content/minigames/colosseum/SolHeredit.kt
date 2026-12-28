package org.rsmod.content.minigames.colosseum

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.SpotanimType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.max
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.player.hit.modifier.NoopPlayerHitModifier
import org.rsmod.api.player.hit.queueHit
import org.rsmod.api.player.interact.WornOp1Hooks
import org.rsmod.api.player.output.ChatType
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.output.soundSynth
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.player.worn.WornUnequipOp
import org.rsmod.api.player.worn.WornUnequipResult
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.HitType
import org.rsmod.map.CoordGrid

private var Player.solGrapplePending by intVarBit("varbit.colosseum_sol_grapple_pending")
private var Player.protectFromMelee by intVarBit("varbit.prayer_protectfrommelee")

private const val ARENA_LAND_SEQ = "seq.npc_colossi_finalboss_01_arena_land"
private const val ARENA_LAND_SPOT = "spotanim.npc_colossi_colossi_01_land"
private const val SPEAR_SEQ = "seq.npc_colossi_finalboss_01_melee_attack_telegraph"
private const val SHIELD_SEQ = "seq.npc_colossi_finalboss_01_shieldslam_telegraph"
private const val GRAPPLE_SEQ = "seq.npc_colossi_finalboss_01_grapple_attack_telegraph"
private const val TRIPLE_SEQ = "seq.npc_colossi_finalboss_tripleattack"
private const val TRIPLE_SPOT = "spotanim.npc_colossi_colossi_tripleattack_01_telegraph"
private const val DEATH_SPOT = "spotanim.npc_colossi_finalboss_01_death"
private const val DUST_SYNTH = "synth.cancel_prayer"
private const val DEATH_SYNTH = "synth.protect_from_missiles"
private val DUST_SPOTS =
    listOf(
        "spotanim.spotanim_colossi_finalboss_01_melee",
        "spotanim.spotanim_colossi_finalboss_02_melee",
        "spotanim.spotanim_colossi_finalboss_03_melee",
    )

private const val INTRO_SAY_TICKS = 3
private const val FIRST_ATTACK_TICKS = 5
private const val ATTACK_PERIOD = 7
private const val AOE_LAND_TICKS = 3
private const val DUST_RADIUS = 8

// UNVERIFIED: how often a special replaces a normal attack (guess from the captured cadence)
private const val SPECIAL_CHANCE = 5
private const val GRAPPLE_WINDOW = 4
private const val GRAPPLE_DAMAGE = 44
private const val AOE_MAX = 44
private const val TRIPLE_GAP = 3

private const val SLOT_LEGS = 7
private const val SLOT_FEET = 10

private enum class Style {
    Spear,
    Shield,
}

private enum class GrappleCue(val shout: String, val slot: Int) {
    Feet("I'LL CUT YOUR <col=ffffff>FEET<col=FF0000> OFF!", SLOT_FEET),
    Legs("I'LL BREAK YOUR <col=ffffff>LEGS<col=FF0000>!", SLOT_LEGS),
}

// Phase index 1..5 is entered below these hitpoint percentages. Lines past phase 3 are not captured.
private val PHASE_PERCENT = intArrayOf(90, 75, 50, 25, 10)
private val PHASE_LINES =
    arrayOf(
        "Not bad. Let's try something else...",
        "Impressive. Let's see how you handle this...",
        "You can't win!",
        // TODO: phase 4 (25%) and phase 5 (10%, enrage) overhead lines are not captured.
        null,
        null,
    )

private class SolFight(val run: ColosseumRun, val npc: Npc) {
    var phase = 0
    var nextAttack = 0
    var lastStyle: Style? = null
    var lastVariant = 0
    var grappleCue: GrappleCue? = null
    var grappleCast = 0
}

@Singleton
internal class SolHeredit
@Inject
constructor(
    private val deps: BossDeps,
    private val unequipOp: WornUnequipOp,
    hooks: WornOp1Hooks,
) {
    private val fights = IdentityHashMap<Player, SolFight>()

    init {
        hooks.add { player, slot, _ -> fights[player]?.let { grappleClick(it, slot) } ?: false }
    }

    fun start(run: ColosseumRun, npc: Npc) {
        val fight = SolFight(run, npc)
        fights[run.player] = fight
        fight.nextAttack = deps.mapClock.cycle + FIRST_ATTACK_TICKS
        npc.anim(ARENA_LAND_SEQ)
        npc.spotanim(ARENA_LAND_SPOT, delay = 15)
        deps.worldQueues.add(INTRO_SAY_TICKS) { say(fight, "Let's start by testing your footwork.") }
        deps.worldQueues.add(1) { tick(fight) }
    }

    private fun say(f: SolFight, text: String) {
        f.npc.say(text)
        f.run.player.mes("Sol Heredit|$text", ChatType.NpcSay)
    }

    private fun live(f: SolFight) = f.run.state == RunState.Fighting && fights[f.run.player] === f

    private fun tick(f: SolFight) {
        if (!live(f)) return end(f)
        if (f.npc.hitpoints <= 0) return die(f)
        phaseCheck(f)
        val now = deps.mapClock.cycle
        if (f.grappleCue == null && now >= f.nextAttack) attack(f, now)
        deps.worldQueues.add(1) { tick(f) }
    }

    private fun end(f: SolFight) {
        if (fights[f.run.player] === f) fights.remove(f.run.player)
        f.run.player.solGrapplePending = 0
        f.grappleCue = null
    }

    private fun die(f: SolFight) {
        say(f, "A worthy... opponent...")
        f.npc.spotanim(DEATH_SPOT)
        f.run.player.soundSynth(DEATH_SYNTH)
        end(f)
    }

    private fun phaseCheck(f: SolFight) {
        val percent = f.npc.hitpoints * 100 / max(1, f.npc.baseHitpointsLvl)
        var target = 0
        while (target < PHASE_PERCENT.size && percent < PHASE_PERCENT[target]) target++
        if (target <= f.phase) return
        f.phase = target
        PHASE_LINES[target - 1]?.let { say(f, it) }
        // Spear always opens a phase.
        f.lastStyle = null
        // TODO: six beams of light around the player that become molten sand after 2 ticks, the
        // rotating crystal and its delayed light sphere, and the enrage at 10% are not captured.
        f.nextAttack = max(f.nextAttack, deps.mapClock.cycle + ATTACK_PERIOD)
    }

    private fun attack(f: SolFight, now: Int) {
        // Triple parry unlocks below 90%, grapple below 75%.
        if (f.phase >= 1 && deps.random.of(SPECIAL_CHANCE) == 0) {
            f.lastStyle = null
            if (f.phase >= 2 && deps.random.of(2) == 0) grapple(f, now) else triple(f, now)
            return
        }
        val style = if (f.lastStyle == null) Style.Spear else Style.entries[deps.random.of(2)]
        val variant = if (style == f.lastStyle && f.lastVariant == 1) 2 else 1
        f.lastStyle = style
        f.lastVariant = variant
        f.npc.anim(if (style == Style.Spear) SPEAR_SEQ else SHIELD_SEQ)
        f.nextAttack = now + ATTACK_PERIOD
        deps.worldQueues.add(AOE_LAND_TICKS - 1) { land(f, style, variant) }
    }

    private fun hazard(f: SolFight, style: Style, variant: Int, x: Int, z: Int): Boolean {
        val centre = f.npc.coords
        val half = f.npc.size / 2
        val dx = x - (centre.x + half)
        val dz = z - (centre.z + half)
        val ring = max(abs(dx), abs(dz))
        // UNVERIFIED: exact tile sets (wiki description: 6x6 spear dust, 7x7/9x9 shield core, one tile gap, arena beyond)
        return when (style) {
            Style.Spear -> if (variant == 1) dx in -2..3 && dz in -2..3 else dx in -3..2 && dz in -3..2
            Style.Shield -> if (variant == 1) ring <= 3 || ring >= 5 else ring <= 4 || ring >= 6
        }
    }

    private fun land(f: SolFight, style: Style, variant: Int) {
        if (!live(f)) return
        val player = f.run.player
        val origin = f.npc.coords
        val half = f.npc.size / 2
        for (dx in -DUST_RADIUS..DUST_RADIUS) {
            for (dz in -DUST_RADIUS..DUST_RADIUS) {
                val x = origin.x + half + dx
                val z = origin.z + half + dz
                if (!hazard(f, style, variant, x, z)) continue
                val spot = SpotanimType(DUST_SPOTS[deps.random.of(DUST_SPOTS.size)].asRSCM(RSCMType.SPOTANIM))
                deps.worldRepo.spotanimMap(spot, CoordGrid(x, z, origin.level), 0, 0)
            }
        }
        player.soundSynth(DUST_SYNTH)
        val at = player.coords
        // UNVERIFIED: damage roll 0..max of the wiki's typeless AOE max hit
        if (hazard(f, style, variant, at.x, at.z)) {
            player.queueHit(f.npc, 1, HitType.Typeless, deps.random.of(0, AOE_MAX), NoopPlayerHitModifier)
        }
    }

    private fun triple(f: SolFight, now: Int) {
        f.npc.anim(TRIPLE_SEQ)
        f.npc.spotanim(TRIPLE_SPOT)
        val enraged = f.npc.hitpoints * 2 < f.npc.baseHitpointsLvl
        val damages = if (enraged) intArrayOf(15, 30, 45) else intArrayOf(15, 25, 35)
        // UNVERIFIED: third hit delay is 4 ticks below 50% (wiki description)
        val gaps = intArrayOf(TRIPLE_GAP, TRIPLE_GAP, if (enraged) TRIPLE_GAP + 1 else TRIPLE_GAP)
        var at = 0
        for (i in 0..2) {
            at += gaps[i]
            deps.worldQueues.add(at - 1) { tripleHit(f, damages[i]) }
        }
        // TODO: praying early against a triple hit should force the prayer off until the hit lands (not captured).
        f.nextAttack = now + at + ATTACK_PERIOD
    }

    private fun tripleHit(f: SolFight, damage: Int) {
        if (!live(f)) return
        val player = f.run.player
        val dealt = if (player.protectFromMelee > 0) 0 else damage
        player.queueHit(f.npc, 1, HitType.Melee, dealt, NoopPlayerHitModifier)
    }

    private fun grapple(f: SolFight, now: Int) {
        val cue = GrappleCue.entries[deps.random.of(GrappleCue.entries.size)]
        f.grappleCue = cue
        f.grappleCast = now
        f.npc.anim(GRAPPLE_SEQ, delay = 30)
        f.npc.say("<col=ff0000>${cue.shout}")
        f.run.player.mes("Sol Heredit: <col=e00a19>${cue.shout}")
        f.run.player.solGrapplePending = 1
        deps.worldQueues.add(GRAPPLE_WINDOW + 1) { if (f.grappleCue === cue && f.grappleCast == now) grappleFailed(f) }
        f.nextAttack = now + GRAPPLE_WINDOW + ATTACK_PERIOD
    }

    // TODO: other body parts' cues (head, body, hands) are not captured; only feet and legs are cast.
    private fun grappleClick(f: SolFight, slot: Int): Boolean {
        val cue = f.grappleCue ?: return false
        val elapsed = deps.mapClock.cycle - f.grappleCast
        if (slot != cue.slot || elapsed > GRAPPLE_WINDOW) {
            grappleFailed(f)
            return true
        }
        f.grappleCue = null
        f.run.player.solGrapplePending = 0
        // UNVERIFIED: the message for a parry before the last tick (wiki description)
        f.run.player.mes(
            if (elapsed == GRAPPLE_WINDOW) {
                "<col=06600c>You perfectly parry Sol Heredit's grapple!"
            } else {
                "<col=06600c>You parry Sol Heredit's grapple."
            }
        )
        // TODO: a perfect parry makes the player's next attack within 5 ticks a guaranteed maximum hit; combat has no hook for it.
        return true
    }

    private fun grappleFailed(f: SolFight) {
        val cue = f.grappleCue ?: return
        f.grappleCue = null
        val player = f.run.player
        player.solGrapplePending = 0
        if (player.worn[cue.slot] != null) {
            val result = unequipOp.unequip(player, cue.slot, player.worn, player.inv)
            // TODO: a full inventory keeps the item worn; the real outcome is not captured.
            if (result is WornUnequipResult.Fail) result.message?.let(player::mes)
        }
        player.queueHit(f.npc, 1, HitType.Typeless, GRAPPLE_DAMAGE, NoopPlayerHitModifier)
    }
}
