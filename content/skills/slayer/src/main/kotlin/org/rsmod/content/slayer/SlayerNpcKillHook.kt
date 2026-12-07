package org.rsmod.content.slayer

import jakarta.inject.Inject
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.config.SlayerTaskCredit
import org.rsmod.api.death.NpcDeathKillContext
import org.rsmod.api.death.NpcDeathKillHook
import org.rsmod.api.npc.owner.isSpawnOwnedBy
import org.rsmod.api.player.events.PlayerSlayerEvents
import org.rsmod.api.player.stat.statAdvance
import org.rsmod.api.random.GameRandom
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.content.slayer.core.SlayerTaskManager
import org.rsmod.content.slayer.items.BraceletOfSlaughter
import org.rsmod.content.slayer.items.ExpeditiousBracelet
import org.rsmod.content.slayer.superior.SlayerSuperiorManager
import org.rsmod.events.EventBus

class SlayerNpcKillHook @Inject constructor(
    private val npcRepo: NpcRepository,
    private val superiors: SlayerSuperiorManager,
    private val areaChecker: AreaChecker,
    private val random: GameRandom,
    private val eventBus: EventBus,
) : NpcDeathKillHook {

    override fun onKill(context: NpcDeathKillContext) {
        val superior = superiors.isSuperior(context.npc)
        val ownedSuperior = superior && context.npc.isSpawnOwnedBy(context.hero)
        if (superior) {
            superiors.onSuperiorDeath(context.npc)
        }

        if (!SlayerTaskManager.isTaskKill(context.hero, context.npc)) {
            if (ownedSuperior) {
                context.hero.statAdvance("stat.slayer", SlayerTaskManager.slayerXpForKill(context.npc))
            }
            return
        }
        if (!SlayerTaskManager.countsKillTowardTask(context.hero, context.npc, areaChecker)) return

        val prepare =
            PlayerSlayerEvents.KillPrepare(
                player = context.hero,
                npc = context.npc,
                extraKills = ExpeditiousBracelet.rollExtraKill(context.hero, random),
                skipDecrement = BraceletOfSlaughter.rollSkipTaskDecrement(context.hero, context.npc, random),
            )
        eventBus.publish(prepare)

        val taskKey = SlayerTaskCredit.taskKey(context.hero)
        val master = SlayerTaskManager.getCurrentAssignedMaster(context.hero)
        if (SlayerTaskManager.decreaseTask(context.hero, context.npc, eventBus, prepare.extraKills, prepare.skipDecrement)) {
            superiors.trySpawnSuperior(context.hero, context.npc, npcRepo, taskKey, master)
        }
    }
}
