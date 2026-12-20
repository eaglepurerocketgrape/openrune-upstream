package org.rsmod.content.bosses.fightcaves

import org.rsmod.api.bosses.dsl.*
import org.rsmod.api.bosses.dsl.soundTo as soundEffect
import org.rsmod.api.bosses.spec.BossSpec
import org.rsmod.api.bosses.spec.Condition
import org.rsmod.api.bosses.spec.DamageExpr
import org.rsmod.api.bosses.spec.ImpactRounding
import org.rsmod.api.bosses.spec.ProjectileConfig
import org.rsmod.api.player.isValidTarget

internal const val MEJKOT_HEAL_HANDLER = "fightcaves.mejkot_heal"
internal const val JAD_HEALER = "npc.tzhaar_fightcave_swarm_boss_cleric"

private const val JAD_TELL_TICKS = 3
private const val JAD_IMPACT_SOUND = "synth.firewave_hit"

private val ValidTarget = Condition.Custom { _, target -> target?.isValidTarget() == true }

private fun waveProjectileConfig(height: Int, delay: Int): ProjectileConfig =
    ProjectileConfig(
        startHeight = height,
        endHeight = 124,
        startDelay = delay,
        travelTime = 0,
        angle = 16,
        progress = 32,
        stepMultiplier = 8,
    )

internal fun tzKihSpec(): BossSpec =
    boss("npc.tzhaar_fightcave_swarm_1a", "npc.tzhaar_fightcave_swarm_1b") {
        stats(attackRate = 4)
        val bite =
            ability("bite") {
                anim("seq.firebat_attack")
                soundTo("synth.firebat_attack")
                hit(damage = accurate(4, MeleeAttackType.Stab), type = Melee)
                statDrain("stat.prayer", amount = 1)
            }
        phase("combat") {
            weightedSelectorRandom { +random(bite, weight = 1, requires = WithinMeleeRange and ValidTarget) }
        }
    }

internal fun tzKekSpec(): BossSpec =
    boss("npc.tzhaar_fightcave_swarm_2a", "npc.tzhaar_fightcave_swarm_2b") {
        stats(attackRate = 4)
        val bite = meleeAbility("bite", "seq.lavabeast_attack", "synth.lavabeast_attack", 7, MeleeAttackType.Crush)
        val recoil =
            ability("recoil") {
                hit {
                    damage(Fixed(1))
                    type(Typeless)
                    hazard()
                }
            }
        phase("combat") { weightedSelectorRandom { +random(bite, weight = 1, requires = WithinMeleeRange) } }
        onIncomingHit(recoil, requires = hitStyle(Melee) and ValidTarget)
    }

internal fun smallTzKekSpec(): BossSpec =
    boss("npc.tzhaar_fightcave_swarm_2spawn") {
        stats(attackRate = 4)
        val bite = meleeAbility("bite", "seq.lavabeast_attack", "synth.lavabeast_attack", 4, MeleeAttackType.Crush)
        phase("combat") { weightedSelectorRandom { +random(bite, weight = 1, requires = WithinMeleeRange) } }
    }

internal fun tokXilSpec(): BossSpec =
    boss("npc.tzhaar_fightcave_swarm_3a", "npc.tzhaar_fightcave_swarm_3b") {
        stats(attackRate = 4)
        val punch = meleeAbility("punch", "seq.magmaquris_punch", "synth.magmaquiris_attack", 13, MeleeAttackType.Crush)
        val spines =
            ability("spines") {
                anim("seq.magmaquris_spine_attack")
                soundTo("synth.magmaquiris_spines", delay = 15)
                projectile {
                    spotanim = "spotanim.tzhaar_spine_attack"
                    config = waveProjectileConfig(height = 256, delay = 32)
                    from = Centre
                    impactRounding = ImpactRounding.FlightEnd
                    onImpact = whenever(ValidTarget, soundEffect("synth.acid_burn"))
                    hit(damage = accurate(14), type = Ranged)
                }
            }
        phase("combat") {
            weightedSelectorRandom {
                +random(punch, weight = 1, requires = WithinMeleeRange)
                +random(spines, weight = 1, requires = !WithinMeleeRange)
            }
        }
    }

internal fun ytMejKotSpec(canHeal: Condition): BossSpec =
    boss("npc.tzhaar_fightcave_swarm_4a", "npc.tzhaar_fightcave_swarm_4b") {
        stats(attackRate = 4)
        val smash =
            meleeAbility("smash", "seq.lizard_cleric_attack", "synth.lizard_cleric_attack", 25, MeleeAttackType.Crush)
        val heal = ability("heal", external(MEJKOT_HEAL_HANDLER))
        phase("combat") {
            weightedSelectorRandom {
                +random(smash, weight = 1, requires = WithinMeleeRange)
                // UNVERIFIED: heal selection odds (wiki describes it replacing a melee attack).
                +random(heal, weight = 1, requires = WithinMeleeRange and ValidTarget and canHeal)
            }
        }
    }

internal fun ketZekSpec(): BossSpec =
    boss("npc.tzhaar_fightcave_swarm_5a", "npc.tzhaar_fightcave_swarm_5b") {
        stats(attackRate = 4)
        // UNVERIFIED: melee sound (shares the observed ranged attack's synth).
        val melee = meleeAbility("melee", "seq.igniferum_attack", "synth.magmaquiris_attack", 55, MeleeAttackType.Stab)
        val fireball =
            ability("fireball") {
                anim("seq.igniferum_ranged")
                soundTo("synth.magmaquiris_attack")
                projectile {
                    spotanim = "spotanim.tzhaar_fire_launch_travel"
                    config = waveProjectileConfig(height = 512, delay = 28)
                    from = Centre
                    impactRounding = ImpactRounding.FlightEnd
                    hit {
                        damage(accurate(49))
                        type(Magic)
                        spotanim("spotanim.tzhaar_fire_launch_impact")
                        missSpotanim("spotanim.tzhaar_fire_launch_impact")
                    }
                }
            }
        phase("combat") {
            weightedSelectorRandom {
                +random(melee, weight = 1, requires = WithinMeleeRange)
                +random(fireball, weight = 1, requires = !WithinMeleeRange)
            }
        }
    }

internal fun tzTokJadSpec(): BossSpec =
    boss("npc.tzhaar_fightcave_swarm_boss") {
        stats(attackRate = 8)
        val bite =
            ability("bite") {
                attackDelay = 4
                anim("seq.lordmagmus_attack")
                // UNVERIFIED: melee sound (the same dragon sound set as Jad's defend and death).
                soundTo("synth.dragon_attack")
                hit(damage = accurate(97, MeleeAttackType.Stab), type = Melee)
            }
        val fire =
            ability("fire") {
                anim("seq.lordmagmus_fire")
                soundTo("synth.firebreath")
                wait(JAD_TELL_TICKS)
                include(whenever(ValidTarget, jadFire()))
            }
        val boulder =
            ability("boulder") {
                anim("seq.lordmagmus_smash")
                wait(JAD_TELL_TICKS)
                include(whenever(ValidTarget, jadBoulder()))
            }
        phase("combat") {
            weightedSelectorRandom {
                // UNVERIFIED: attack weights (wiki confirms melee is only used at close range).
                +random(bite, weight = 2, requires = WithinMeleeRange and ValidTarget)
                +random(fire, weight = 1, requires = ValidTarget)
                +random(boulder, weight = 1, requires = ValidTarget)
            }
        }
    }

internal fun ytHurKotSpec(): BossSpec =
    boss(JAD_HEALER) {
        stats(attackRate = 4)
        val smash =
            meleeAbility("smash", "seq.lizard_cleric_attack", "synth.lizard_cleric_attack", 14, MeleeAttackType.Crush)
        phase("combat") { weightedSelectorRandom { +random(smash, weight = 1, requires = WithinMeleeRange) } }
    }

internal fun fightCaveSpecs(canHeal: Condition): List<BossSpec> =
    listOf(
        tzKihSpec(),
        tzKekSpec(),
        smallTzKekSpec(),
        tokXilSpec(),
        ytMejKotSpec(canHeal),
        ketZekSpec(),
        tzTokJadSpec(),
        ytHurKotSpec(),
    )

private fun accurate(max: Int, melee: MeleeAttackType? = null): DamageExpr =
    Accuracy(Roll(0..max), meleeAttackType = melee)

private fun BossSpecBuilder.meleeAbility(
    name: String,
    seq: String,
    synth: String,
    max: Int,
    type: MeleeAttackType,
) = ability(name) {
    anim(seq)
    soundTo(synth)
    hit(damage = accurate(max, type), type = Melee)
}

// Queue damage when the tell resolves to lock in prayer. The hit queue counts the launch tick.
private fun jadFire() =
    sequence(
        spotanim("spotanim.tzhaar_fire_spit_launch", height = 512),
        jadFlame("spotanim.tzhaar_fire_spit_travel", 2, 56),
        jadFlame("spotanim.tzhaar_fire_spit_follow_travel", 6, 56),
        jadFlame("spotanim.tzhaar_fire_spit_end_travel", 10, 58),
        soundEffect("synth.firewave_cast_and_fire"),
        soundEffect(JAD_IMPACT_SOUND, delay = 58),
        hit(damage = accurate(95), type = Magic, delay = 2),
    )

private fun jadBoulder() =
    sequence(
        mapSpotanim("spotanim.tzhaar_rock_smash", CurrentTargetTile, height = 92),
        soundEffect(JAD_IMPACT_SOUND),
        hit(damage = accurate(97), type = Ranged, delay = 3),
    )

private fun jadFlame(spot: String, start: Int, travel: Int) =
    projectile(spot, config = ProjectileConfig.fixed(512, 124, start, travel, 16, 32), from = Centre)
