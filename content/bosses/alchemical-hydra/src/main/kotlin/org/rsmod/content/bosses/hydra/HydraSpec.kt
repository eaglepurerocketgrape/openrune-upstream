package org.rsmod.content.bosses.hydra

import org.rsmod.api.bosses.dsl.Accuracy
import org.rsmod.api.bosses.dsl.Magic
import org.rsmod.api.bosses.dsl.Ranged
import org.rsmod.api.bosses.dsl.Roll
import org.rsmod.api.bosses.dsl.Typeless
import org.rsmod.api.bosses.dsl.boss
import org.rsmod.api.bosses.dsl.external
import org.rsmod.api.bosses.spec.BossSpec
import org.rsmod.api.bosses.spec.Effect
import org.rsmod.api.bosses.spec.ProjectileConfig

internal const val HYDRA_NEXT_ACTION = "hydra.next_action"
internal const val LIGHTNING_ABILITY = "lightning"
internal const val ENRAGED_ATTACK_RATE = 4
internal const val HYDRA_MAX_POWER = 3

internal fun standardAbility(power: Int, ranged: Boolean, phase: HydraPhase): String =
    "${if (ranged) "ranged" else "magic"}_${phase.ordinal}_$power"

internal fun hydraSpec(): BossSpec =
    boss(*(HydraPhase.entries.map { it.npc } + HydraPhase.entries.mapNotNull { it.transition }).toTypedArray()) {
        stats(attackRate = 6)
        val next = ability("next_action", external(HYDRA_NEXT_ACTION))
        for (phase in HydraPhase.entries) {
            val powers = if (phase == HydraPhase.Enraged) 0..0 else 0..HYDRA_MAX_POWER
            for (power in powers) for (ranged in listOf(true, false)) {
                val heads = when (phase) {
                    HydraPhase.Serpentine -> 2
                    HydraPhase.Electric -> if (ranged) 1 else 2
                    HydraPhase.Flame, HydraPhase.Enraged -> 1
                }
                val maxHit = when {
                    phase == HydraPhase.Enraged -> 55
                    heads == 1 -> 35 + 17 * power / HYDRA_MAX_POWER
                    else -> 17 + 9 * power / HYDRA_MAX_POWER
                }
                ability(standardAbility(power, ranged, phase)) {
                    anim(if (ranged) phase.rangedSeq else phase.magicSeq)
                    repeat(heads) { index ->
                        projectile(
                            spotanim = if (ranged) "spotanim.hydraboss_ranged_proj" else "spotanim.hydraboss_magic_proj",
                            config = ProjectileConfig(
                                startHeight = if (index == 0) 30 else 35,
                                endHeight = 16,
                                // UNVERIFIED: exact distance-to-flight conversion (estimated from packets).
                                startDelay = 30,
                                travelTime = 55,
                                stepMultiplier = 5,
                                angle = 0,
                                progress = if (index == 0 && heads == 2) 64 else 0,
                            ),
                            hit = Effect.Hit(damage = Accuracy(Roll(0..maxHit)), type = if (ranged) Ranged else Magic),
                        )
                    }
                }
            }
        }
        ability(LIGHTNING_ABILITY) {
            hit {
                damage(0..22).roll()
                type(Typeless)
            }
        }
        phase("combat") { weightedSelectorRandom { +random(next, weight = 1) } }
    }
