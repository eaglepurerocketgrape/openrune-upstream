package org.rsmod.content.quest.area.lumbridge.lostcity

import dev.openrune.ServerCacheManager
import jakarta.inject.Inject
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.npc.opPlayer2
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.woodcuttingLvl
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onNpcQueue
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onPlayerCoordsChanged
import org.rsmod.api.script.onPlayerHitpointsChanged
import org.rsmod.api.script.onPlayerLogout
import org.rsmod.api.script.onPlayerQueueWithArgs
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.DRAMEN_BRANCH
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.PROGRESS
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_COMPLETE
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_MET_SHAMUS
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_SPIRIT_DEFEATED
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.WOODCUTTING_REQ
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.npc.NpcStateEvents
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.map.Direction
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/** The Dramen tree and its guardian in the dungeon beneath Entrana. */
class DramenTree
@Inject
constructor(
    private val lostCity: LostCityQuest,
    private val npcRepo: NpcRepository,
    private val aiInteractions: AiPlayerInteractions,
    private val death: NpcDeath,
    private val launcher: ProtectedAccessLauncher,
) : PluginScript() {
    private val spiritType = checkNotNull(ServerCacheManager.getNpc(TREE_SPIRIT))
    private val encounters = mutableMapOf<Player, Encounter>()

    private class Encounter(val spirit: Npc, var finishing: Boolean = false)

    override fun ScriptContext.startup() {
        onOpLoc1(TREE) { chop(it.loc) }
        onPlayerQueueWithArgs<CoordGrid>(CHOP_QUEUE) { deliverBranch(it.args) }
        onNpcQueue(spiritType, "queue.death") { spiritDefeated() }
        onEvent<NpcStateEvents.Delete> {
            if (npc.id == spiritType.id) {
                encounters.entries.removeIf { it.value.spirit === npc && !it.value.finishing }
            }
        }
        onPlayerCoordsChanged {
            if (encounters.isNotEmpty() && player.coords != lastKnownCoords && !player.inTreeRoom()) {
                abandonSpirit(player)
            }
        }
        onPlayerHitpointsChanged {
            if (newHitpoints <= 0) {
                player.clearWeakQueue(CHOP_QUEUE)
                abandonSpirit(player)
            }
        }
        onPlayerLogout {
            player.clearWeakQueue(CHOP_QUEUE)
            abandonSpirit(player)
        }
    }

    private suspend fun ProtectedAccess.chop(tree: BoundLocInfo) {
        arriveDelay()
        if (player.hitpoints <= 0 || player.pendingLogout) return
        faceLoc(tree)
        val axe = dramenAxe() ?: return
        when (lostCity.stage(player)) {
            STAGE_MET_SHAMUS -> provokeSpirit(tree)
            in STAGE_SPIRIT_DEFEATED..STAGE_COMPLETE -> {
                anim(axe.woodcuttingAnim())
                weakQueue(CHOP_QUEUE, SWING_TICKS, player.coords)
            }
            // UNVERIFIED: refusal wording before the player has learned about the tree.
            else -> mes("You have no reason to chop down this tree.")
        }
    }

    private fun ProtectedAccess.dramenAxe() =
        if (player.woodcuttingLvl < WOODCUTTING_REQ) {
            mes("You need a Woodcutting level of $WOODCUTTING_REQ to chop down this tree.")
            null
        } else {
            player.findWoodcuttingAxe() ?: run {
                mes(NO_AXE_MESSAGE)
                null
            }
        }

    private fun ProtectedAccess.deliverBranch(from: CoordGrid) {
        if (player.coords != from || player.hitpoints <= 0 || player.pendingLogout) return
        val stage = lostCity.stage(player)
        if (stage < STAGE_SPIRIT_DEFEATED) return
        resetAnim()
        if (dramenAxe() == null) return
        if (!invAdd(inv, DRAMEN_BRANCH).success) {
            mes("Your inventory is too full to hold any more dramen branches.")
            return
        }
        mes("You cut a branch from the Dramen tree.")
        if (stage == STAGE_SPIRIT_DEFEATED) lostCity.quest.advanceQuestStage(this)
    }

    private fun ProtectedAccess.provokeSpirit(tree: BoundLocInfo) {
        val encounter = encounters[player]
        if (encounter != null) {
            if (encounter.spirit.hitpoints > 0) encounter.spirit.say(CHALLENGE)
            return
        }
        // Rev 242: the spirit appears three tiles north of the tree, then approaches.
        val spirit = Npc(spiritType, tree.coords.translate(0, 3))
        spirit.respawnDir = Direction.South
        npcRepo.add(spirit, SPIRIT_LINGER_TICKS)
        encounters[player] = Encounter(spirit)
        spirit.say(CHALLENGE)
        spirit.opPlayer2(player, aiInteractions)
    }

    private fun abandonSpirit(player: Player) {
        val spirit = encounters.remove(player)?.spirit ?: return
        if (spirit.hitpoints > 0) npcRepo.del(spirit, Int.MAX_VALUE)
    }

    private suspend fun StandardNpcAccess.spiritDefeated() {
        val entry = encounters.entries.firstOrNull { it.value.spirit === npc }
        val summoner = entry?.key
        val encounter = entry?.value
        if (encounter == null || summoner == null) {
            death.deathWithDrops(this)
            return
        }

        encounter.finishing = true
        npc.lifecycleDelCycle = -1
        try {
            death.deathWithDrops(this)
            if (encounters[summoner] !== encounter || summoner.hitpoints <= 0 ||
                summoner.pendingLogout || !summoner.inTreeRoom() ||
                lostCity.stage(summoner) != STAGE_MET_SHAMUS || npc.killingHit == null ||
                npc.damageContributions.damageBy(summoner) <= 0
            ) {
                return
            }

            // Multiplayer credit is inferred: the summoner must contribute, but help is allowed.
            VarPlayerIntMapSetter.set(summoner, PROGRESS, STAGE_SPIRIT_DEFEATED)
            launcher.launch(summoner) {
                mesbox("With the Tree Spirit defeated you can now chop the tree.")
            }
        } finally {
            encounters.remove(summoner, encounter)
        }
    }

    // UNVERIFIED: room boundary inferred from the captured tree, safespot and demon passage.
    private fun Player.inTreeRoom(): Boolean =
        coords.level == 0 && coords.x in 2848..2871 && coords.z in 9728..9740

    private companion object {
        const val TREE = "loc.dramentree"
        const val TREE_SPIRIT = "npc.tree_spirit"
        const val CHOP_QUEUE = "queue.lost_city_tree_chop"
        const val CHALLENGE = "You must defeat me before touching the tree!"
        const val SPIRIT_LINGER_TICKS = 1000
        const val SWING_TICKS = 2
    }
}
