package org.rsmod.content.quest.area.ardougne.sheepherder

import dev.openrune.types.MoveRestrict
import jakarta.inject.Inject
import org.rsmod.api.player.hook.PlayerNpcOpHook
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.world.WorldRepository
import org.rsmod.api.route.RouteFactory
import org.rsmod.api.route.walkTo
import org.rsmod.api.script.onNpcTimer
import org.rsmod.api.script.onOpNpc1
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.CATTLEPROD
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.NO_PROTECTION
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.STAGE_CLOTHED
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.interact.InteractionOp
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.StepValidator
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

class SheepHerding
@Inject
constructor(
    private val sheep: SheepHerderQuest,
    private val collision: CollisionFlagMap,
    private val routeFactory: RouteFactory,
    private val worldRepo: WorldRepository,
) : PluginScript(), PlayerNpcOpHook {
    private val steps = StepValidator(collision)
    private val jumping = mutableSetOf<Npc>()

    override fun ScriptContext.startup() {
        for (colour in SheepColour.entries) {
            onOpNpc1(colour.fieldNpc) { prod(it.npc, colour) }
            onOpNpc1(colour.enclosureNpc) { prod(it.npc, colour) }
        }
        onNpcTimer(RESTLESS_TIMER) { restless(npc) }
        onNpcTimer(STUCK_TIMER) { unstick(npc) }
    }

    override val allowsSameTile: Boolean
        get() = true

    override fun claims(player: Player, npc: Npc, op: InteractionOp): Boolean =
        op == InteractionOp.Op1 && player.coords == npc.coords && player.hasMovedThisCycle &&
            player.lastProcessedCoord.level == npc.coords.level &&
            player.lastProcessedCoord.chebyshevDistance(npc.coords) == 1 &&
            SheepColour.entries.any { npc.isType(it.fieldNpc) }

    override suspend fun ProtectedAccess.op(npc: Npc, op: InteractionOp) {
        prod(npc, SheepColour.entries.first { npc.isType(it.fieldNpc) })
    }

    private suspend fun ProtectedAccess.prod(npc: Npc, colour: SheepColour) {
        if (!player.canContinueSheepHerder() || npc in jumping) return
        if (npc.isType(colour.enclosureNpc)) {
            mes("The sheep is already in the enclosure. You don't need to prod it.")
            return
        }
        val problem = prodProblem(player, colour)
        if (problem != null) {
            mes(problem)
            return
        }
        holdForHerding(npc)
        anim(PROD_SEQ)
        npc.say("BAAAAA!")

        val from = npc.coords
        val dir = HerdingRules.direction(coords, from)
            ?: player.lastProcessedCoord
                .takeIf { it.level == from.level && it.chebyshevDistance(from) == 1 }
                ?.let { HerdingRules.direction(it, from) }
        if (dir != null) {
            val path = HerdingRules.push(steps, from, dir, BLOCKERS)
            if (HerdingRules.canJump(from, dir, path)) {
                jump(npc, colour)
                return
            }
            val destination = path.lastOrNull() ?: HerdingRules.nudge(steps, from, dir, BLOCKERS)
            destination?.let { npc.walk(it) }
        }
        worldRepo.soundArea(from, PROD_SOUND)
        npc.timer(RESTLESS_TIMER, RESTLESS_TICKS)
    }

    // UNVERIFIED: refusals for missing cattleprod and inactive quest (port)
    private fun prodProblem(player: Player, colour: SheepColour): String? {
        return when {
            !sheep.isProtected(player) -> NO_PROTECTION
            sheep.stage(player) > STAGE_CLOTHED ->
                "You've done your part. Leave the rest of the flock in peace."
            !sheep.isActive(player) -> "You have no reason to go poking somebody else's sheep."
            colour.bones in player.inv ->
                "You've already got bones from a sheep like this. You don't need to fetch another one now."
            sheep.state(player, colour) != SheepState.LOOSE ->
                "There's already a sheep like this in the pen. You don't need to fetch another " +
                    "one now."
            CATTLEPROD in player.worn -> null
            CATTLEPROD in player.inv -> "You need to wield the cattleprod to herd sheep."
            else ->
                "You need a cattleprod to herd the sheep. There is one lying by the incinerator " +
                    "inside the enclosure."
        }
    }

    private suspend fun ProtectedAccess.jump(npc: Npc, colour: SheepColour) {
        val landing = when (colour) {
            SheepColour.RED -> CoordGrid(2597, 3362, 0)
            SheepColour.GREEN -> CoordGrid(2598, 3361, 0)
            SheepColour.BLUE -> CoordGrid(2597, 3360, 0)
            SheepColour.YELLOW -> CoordGrid(2596, 3359, 0)
        }
        val crossed = CoordGrid(HerdingRules.PEN_MIN_X, landing.z.coerceIn(3361, 3362), 0)
        // UNVERIFIED: final step for the yellow sheep (other colours' jump sequence)
        val arrived = landing.translate(-1, (crossed.z - landing.z).coerceIn(-1, 1))
        val afterCrossing = if (colour == SheepColour.BLUE) crossed.translateZ(1) else crossed
        val uid = npc.uid

        jumping.add(npc)
        try {
            soundSynth(PROD_SOUND)
            npc.teleport(collision, crossed)
            if (afterCrossing != crossed) {
                npc.moveRestrict = MoveRestrict.PassThru
                npc.walk(afterCrossing)
            }
            delay(2)
            if (npc.uid != uid || npc.coords != afterCrossing || !player.canContinueSheepHerder()) return
            npc.teleport(collision, landing)
            npc.moveRestrict = MoveRestrict.PassThru
            npc.walk(arrived)
            delay(2)
            if (npc.uid != uid || npc.coords != arrived || !player.canContinueSheepHerder() ||
                prodProblem(player, colour) != null
            ) return
            sheep.setState(player, colour, SheepState.PENNED)
        } finally {
            jumping.remove(npc)
            if (npc.uid == uid) sendHome(npc)
        }
        mesbox("The sheep obligingly jumps over the gate and into the enclosure!")
    }

    private fun holdForHerding(npc: Npc) {
        npc.clearTimer(RESTLESS_TIMER)
        npc.clearTimer(STUCK_TIMER)
        npc.walk(emptyList()) // Clear any arrival callback as well as the route.
        npc.moveRestrict = npc.type.moveRestrict
        npc.noneMode()
    }

    fun restless(npc: Npc) {
        holdForHerding(npc)
        if (npc.coords == npc.spawnCoords) {
            npc.defaultMode()
            return
        }
        npc.say("Baa")
        worldRepo.soundArea(npc.coords, BLEAT_SOUND)
        npc.timer(STUCK_TIMER, STUCK_TICKS)
        npc.walkTo(routeFactory, npc.spawnCoords) {
            if (npc.coords != npc.spawnCoords) {
                unstick(npc)
                return@walkTo
            }
            npc.clearTimer(STUCK_TIMER)
            npc.defaultMode()
        }
    }

    fun unstick(npc: Npc) {
        sendHome(npc)
    }

    private fun sendHome(npc: Npc) {
        holdForHerding(npc)
        if (npc.coords != npc.spawnCoords) npc.telejump(collision, npc.spawnCoords)
        npc.defaultMode()
    }

    companion object {
        const val PROD_SEQ = "seq.cattleprod"
        const val PROD_SOUND = "synth.cattleprod"
        const val BLEAT_SOUND = "synth.sheepcall1"

        const val RESTLESS_TIMER = "timer.sheepherder_restless"
        const val STUCK_TIMER = "timer.sheepherder_stuck"

        // UNVERIFIED: return and reset timeouts (port)
        const val RESTLESS_TICKS = 40
        const val STUCK_TICKS = 60

        const val BLOCKERS = CollisionFlag.BLOCK_NPCS or CollisionFlag.BLOCK_PLAYERS
    }
}
