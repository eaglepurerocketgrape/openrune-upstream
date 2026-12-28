package org.rsmod.content.minigames.colosseum

import jakarta.inject.Inject
import org.rsmod.api.instances.BossInstanceRegistry
import org.rsmod.api.instances.InstanceArea
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceNpc
import org.rsmod.api.instances.InstanceScript
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.plugin.scripts.ScriptContext

class ColosseumInstance
@Inject
internal constructor(registry: BossInstanceRegistry, private val runs: ColosseumRuns) :
    InstanceScript(registry) {

    override fun settingsRow(): String = SETTINGS_ROW

    override fun area(): InstanceArea = INSTANCE

    override fun runsPreludeOnFreshRun(): Boolean = true

    override fun destroyWhenEmpty(): Boolean = true

    override fun ScriptContext.configure() {
        onEnterPrelude { result, enter ->
            val session =
                when (result) {
                    is InstanceManager.Result.Created -> result.session
                    is InstanceManager.Result.Joined -> result.session
                    else -> return@onEnterPrelude
                }
            enter()
            runs.start(player, session)
        }
        onEnterObject { enterColosseum() }
        onExitObject { leave() }
        onInstanceEnded { runs.end(instanceId) }
        onInstancePlayerLeave { runs.end(instanceId) }
    }

    private suspend fun ProtectedAccess.enterColosseum() {
        if (!player.colosseumIntro) {
            startDialogue {
                minimus(
                    happy,
                    "Oi! Where d'you think you're going? Come and speak to me before you go wondering through there. You'll get yourself killed!",
                )
            }
            return
        }
        if (!player.colosseumEntryWarning && manager.sessionForPlayer(player) == null) {
            mesbox(
                "You are about to enter the Fortis Colosseum. Within, you will face multiple waves of <col=b30000>deadly foes</col>. Dying at any point is <col=b30000>not considered a <col=b30000>safe death</col>. Apart from between waves, there is no exit within the Colosseum, but teleporting out is allowed."
            )
            val answer =
                choice3(
                    "Yes, I understand the risks.", 1,
                    "Yes, and don't ask again.", 2,
                    "No.", 3,
                    title = "Are you sure you wish to enter the Fortis Colosseum?",
                )
            if (answer == 3) return
            if (answer == 2) player.colosseumEntryWarning = true
        }
        // TODO: gate entry on Children of the Sun
        defaultInstanceEntry()
    }

    private suspend fun ProtectedAccess.leave() {
        val session = manager.sessionForPlayer(player) ?: return
        val run = runs.runFor(session)
        if (run != null && run.state == RunState.Fighting) {
            // UNVERIFIED: refusal text (guess)
            mes("You can't leave until the end of the wave.")
            return
        }
        if (run != null && run.pool.isNotEmpty()) {
            val sure =
                choice2(
                    "Yes, leave the Colosseum.", true,
                    "No, keep fighting.", false,
                    title = "Really leave? Unclaimed rewards will be lost.",
                )
            if (!sure) return
        }
        if (run != null) runs.forfeit(player, run)
        defaultLeaveFlow()
    }

    internal companion object {
        const val SETTINGS_ROW = "dbrow.instance_colosseum"

        private val INSTANCE =
            InstanceArea.copyRegions(
                centerRegionId = ColosseumArena.REGION,
                npcSpawns = listOf(InstanceNpc(MINIMUS_NPC, ColosseumArena.MINIMUS)),
            )
    }
}

internal const val MINIMUS_NPC = "npc.colosseum_master"
