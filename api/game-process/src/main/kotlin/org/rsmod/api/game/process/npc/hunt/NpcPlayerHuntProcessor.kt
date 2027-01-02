package org.rsmod.api.game.process.npc.hunt

import dev.openrune.ServerCacheManager
import dev.openrune.types.HuntModeType
import dev.openrune.types.NpcMode
import dev.openrune.types.hunt.HuntCheckNotTooStrong
import dev.openrune.types.hunt.HuntType
import jakarta.inject.Inject
import java.util.BitSet
import org.rsmod.api.config.constants
import org.rsmod.api.game.process.npc.isWithinMaxOpRange
import org.rsmod.api.hunt.Hunt
import org.rsmod.api.npc.aggression.AggressionGate
import org.rsmod.api.npc.aggression.AggressionTolerance
import org.rsmod.api.npc.isValidTarget
import org.rsmod.api.player.isValidTarget
import org.rsmod.api.random.CoreRandom
import org.rsmod.api.random.GameRandom
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.type.getOrNull

public class NpcPlayerHuntProcessor
@Inject
constructor(
    @CoreRandom private val random: GameRandom,
    private val mapClock: MapClock,
    private val hunt: Hunt,
    private val tolerance: AggressionTolerance,
    aggressionGates: Set<AggressionGate>,
) {
    private val aggressionGates = aggressionGates.toTypedArray()
    private val checkedTypes = BitSet()
    private val gatedTypes = BitSet()

    public fun process(npc: Npc) {
        if (!npc.isValidTarget() || npc.isDelayed) {
            return
        }

        if (npc.ignoreCombatInteractions) {
            return
        }

        val huntMode = npc.huntMode
        val huntDisabled = npc.huntRange == 0 || npc.isHuntPaused || huntMode == null
        if (huntDisabled) {
            return
        }

        val skipHunt = !npc.isAnyoneNear()
        if (skipHunt) {
            return
        }

        val huntType = ServerCacheManager.getHunt(huntMode) ?: return
        val huntDelayed = npc.huntClock < huntType.rate - 1
        if (huntDelayed) {
            return
        }

        val isBusy = npc.hasInteraction() || npc.mode == NpcMode.PlayerEscape
        if (huntType.type == HuntType.Player && !isBusy) {
            npc.huntPlayer(huntType)
        }
    }

    private fun Npc.huntPlayer(mode: HuntModeType) {
        var target: Player? = null
        var count = 0

        val gated = isGated()

        // UNVERIFIED: Per-NPC hunt, attack and chase ranges in the NPC overlay (guess).
        val players = hunt.findPlayers(coords, huntRange, mode.checkVis)
        for (player in players) {
            if (!canHunt(player)) {
                continue
            }

            if (tolerance.isTolerant(this, player)) {
                continue
            }

            if (mode.checkNotBusy && player.isBusy) {
                continue
            }

            if (mode.checkAfk && player.isAfk()) {
                continue
            }

            if (mode.checkNotTooStrong == HuntCheckNotTooStrong.OutsideWilderness) {
                if (player.combatLevel > type.combatLevel * 2 && !player.isInWilderness()) {
                    continue
                }
            }

            if (!player.isInMulti()) {
                if (mode.checkNotCombat != -1) {
                    val varp =
                        ServerCacheManager.getVarp(mode.checkNotCombat)
                            ?: error("Error finding varp")
                    val delay = player.vars[varp] + constants.combat_activecombat_delay
                    if (delay > mapClock.cycle) {
                        continue
                    }
                }

                if (mode.checkNotCombatSelf != -1) {
                    val varn =
                        ServerCacheManager.getVarn(mode.checkNotCombatSelf)
                            ?: error("Unable to find varn: ${mode.checkNotCombatSelf}")
                    val delay = vars[varn] + constants.combat_activecombat_delay
                    if (delay > mapClock.cycle) {
                        continue
                    }
                }
            }

            val checkVar1 = mode.checkVar1
            if (checkVar1 != null) {
                val varp =
                    ServerCacheManager.getVarp(checkVar1.varp) ?: error("Error finding varp 1")
                val actual = player.vars[varp]
                if (!checkVar1.evaluate(actual)) {
                    continue
                }
            }

            val checkVar2 = mode.checkVar2
            if (checkVar2 != null) {
                val varp =
                    ServerCacheManager.getVarp(checkVar2.varp) ?: error("Error finding varp 2")
                val actual = player.vars[varp]
                if (!checkVar2.evaluate(actual)) {
                    continue
                }
            }

            val checkVar3 = mode.checkVar3
            if (checkVar3 != null) {
                val varp =
                    ServerCacheManager.getVarp(checkVar3.varp) ?: error("Error finding varp 3")
                val actual = player.vars[varp]
                if (!checkVar3.evaluate(actual)) {
                    continue
                }
            }

            val checkInvObj = mode.checkInvObj
            if (checkInvObj != null) {
                val inventory = player.invMap.backing[checkInvObj.inv]

                val obj = checkInvObj.type
                val count = inventory?.sumOf { if (it?.id == obj) it.count else 0 } ?: 0

                if (!checkInvObj.evaluate(count)) {
                    continue
                }
            }

            val checkInvParam = mode.checkInvParam
            if (checkInvParam != null) {
                val inventory = player.invMap.backing[checkInvParam.inv]
                val param = checkInvParam.type

                var count = 0
                if (inventory != null) {
                    for (invObj in inventory) {
                        val objType = getOrNull(invObj) ?: continue
                        val value = objType.paramMap?.primitiveMap?.get(param) ?: continue
                        if (value !is Int) {
                            val message = "Expected param value to be Int: $value (param=$param)"
                            throw IllegalStateException(message)
                        }
                        count += value
                    }
                }

                if (!checkInvParam.evaluate(count)) {
                    continue
                }
            }

            if (gated && aggressionGates.any { !it.permitsAggression(this, player) }) {
                continue
            }

            count++
            if (random.of(maxExclusive = count) == 0) {
                target = player
            }
        }

        if (target != null) {
            huntPlayer = target.uid
            if (gated) {
                for (gate in aggressionGates) {
                    gate.onAggression(this, target)
                }
            }
        }
    }

    // TODO: Investigate what `checkAfk` actually checks.
    private fun Player.isAfk(): Boolean {
        return false
    }

    // Param reads box their keys, so each type is asked once to keep the hunt allocation-free.
    private fun Npc.isGated(): Boolean {
        val id = type.id
        if (!checkedTypes[id]) {
            gatedTypes[id] = aggressionGates.any { it.appliesTo(type) }
            checkedTypes.set(id)
        }
        return gatedTypes[id]
    }

    private fun Player.isInWilderness(): Boolean = vars["varbit.inside_wilderness"] == 1

    // Hunt can be quite expensive if not careful. We are assuming that using a possibly delayed
    // multiway indicator will not have any inaccuracies in emulation. If it does, we can change
    // this to a dynamic lookup on `AreaIndex` instead.
    private fun Player.isInMulti(): Boolean {
        return vars["varbit.multiway_indicator"] == 1
    }
}

internal fun Npc.canHunt(player: Player): Boolean =
    player.isValidTarget() && isWithinMaxOpRange(player)
