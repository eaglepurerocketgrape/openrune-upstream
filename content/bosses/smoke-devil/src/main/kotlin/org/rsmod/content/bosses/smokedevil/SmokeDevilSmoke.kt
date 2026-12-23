package org.rsmod.content.bosses.smokedevil

import jakarta.inject.Inject
import org.rsmod.annotations.InternalApi
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.player.hit.processor.DamageOnlyPlayerHitProcessor
import org.rsmod.api.player.hit.processor.StandardPlayerHitProcessor
import org.rsmod.api.player.hit.takeInstantHit
import org.rsmod.api.player.output.soundSynth
import org.rsmod.api.player.stat.baseHitpointsLvl
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.random.GameRandom
import org.rsmod.api.script.onPlayerAreaEntered
import org.rsmod.api.script.onPlayerAreaExited
import org.rsmod.api.script.onPlayerQueueWithArgs
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.HitType
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class SmokeDevilSmoke
@Inject
constructor(
    private val areas: AreaChecker,
    private val protection: SmokeProtection,
    private val hits: DamageOnlyPlayerHitProcessor,
    private val random: GameRandom,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onPlayerAreaEntered(SmokeDevilDungeon.AREA) {
            player.clearQueue(SMOKE_QUEUE)
            player.queue(SMOKE_QUEUE, SMOKE_INTERVAL, args = false)
        }
        onPlayerAreaExited(SmokeDevilDungeon.AREA) { player.clearQueue(SMOKE_QUEUE) }
        // UNVERIFIED: Smoke during a protected dialogue (the normal queue waits for access).
        onPlayerQueueWithArgs<Boolean>(SMOKE_QUEUE) { player.smoke(impact = it.args) }
    }

    @OptIn(InternalApi::class)
    private fun Player.smoke(impact: Boolean) {
        if (!canProcess || pendingLogout || isPendingLogout() || hitpoints <= 0) return
        if (!areas.inArea(SmokeDevilDungeon.AREA, coords)) return
        if (!impact) {
            // UNVERIFIED: Exact wheeze threshold (low-hitpoints capture).
            if (!protection.isProtected(this) && hitpoints <= baseHitpointsLvl / 3) say("*wheeze*")
            // The queue processor can revisit entries added by this handler in the same cycle.
            queue(SMOKE_QUEUE, 1, args = true, startNextCycle = true)
            return
        }

        queue(SMOKE_QUEUE, SMOKE_INTERVAL - 1, args = false, startNextCycle = true)
        if (protection.isProtected(this)) return
        val damage = (hitpoints - 1).coerceAtMost(10)
        takeInstantHit(HitType.Typeless, damage, hits)
        soundSynth(StandardPlayerHitProcessor.defendSound(this, damage, random), delay = 20)
    }

    private companion object {
        const val SMOKE_QUEUE = "queue.smoke_devil_dungeon_smoke"
        const val SMOKE_INTERVAL = 20
    }
}
