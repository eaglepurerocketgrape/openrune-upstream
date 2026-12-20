package org.rsmod.content.bosses.fightcaves

import jakarta.inject.Inject
import org.rsmod.api.death.PlayerDeathStartingEvent
import org.rsmod.api.instances.BossInstanceRegistry
import org.rsmod.api.instances.InstanceArea
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceScript
import org.rsmod.api.instances.events.InstanceLeaveReason
import org.rsmod.api.player.dialogue.mesanims
import org.rsmod.api.player.hook.TeleportType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.script.onEvent
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onPlayerLogin
import org.rsmod.api.table.MusicRow
import org.rsmod.plugin.scripts.ScriptContext

class FightCaveInstance
@Inject
internal constructor(
    registry: BossInstanceRegistry,
    private val runs: FightCaveRuns,
    private val accessLauncher: ProtectedAccessLauncher,
) : InstanceScript(registry) {

    override fun settingsRow(): String = SETTINGS_ROW

    override fun area(): InstanceArea = INSTANCE

    override fun runsPreludeOnFreshRun(): Boolean = true

    override fun destroyWhenEmpty(): Boolean = true

    override fun ScriptContext.configure() {
        val caveMusic = MusicRow.getRow("dbrow.music_tzhaar")
        onEvent<PlayerDeathStartingEvent> {
            if (runs.surviveVictory(this)) cancelled = true
        }
        onEvent<ProtectedAccess.LogoutRequest> {
            if (!handled) handled = runs.requestPause(player)
        }
        onPlayerLogin {
            runs.resumeAfterLogin(player) {
                accessLauncher.launch(player) { defaultInstanceEntry() }
            }
        }
        onEnterPrelude { result, enter ->
            val session =
                when (result) {
                    is InstanceManager.Result.Created -> result.session
                    is InstanceManager.Result.Joined -> result.session
                    else -> return@onEnterPrelude
                }
            val resuming = runs.hasSavedRun(player)
            if (resuming) {
                val resume = checkNotNull(manager.resolveCoord(session, FightCaveArena.RESUME))
                telejump(resume, TeleportType.Exempt)
                manager.finalizeEntry(player, session, worldClock.cycle)
            } else {
                enter()
            }
            runs.start(player, session, resuming)
            musicPlay(caveMusic)
            chatNpcSpecific(
                MASTER_NAME, MASTER, mesanims.angry,
                "You're on your own now JalYt, prepare to fight for<br>your life!",
            )
        }
        onEnterObject { defaultInstanceEntry() }
        onExitObject { leave(confirm = true) }
        onOpLoc2(EXIT_LOC) { leave(confirm = false) }
        onInstanceEnded { runs.end(instanceId, InstanceLeaveReason.Removed) }
        onInstancePlayerLeave { runs.end(instanceId, reason) }
    }

    private suspend fun ProtectedAccess.leave(confirm: Boolean) {
        val run = runs.runFor(player) ?: return
        if (run.won || player.hitpoints == 0) return
        if (confirm) {
            // UNVERIFIED: the exact wording of the normal exit confirmation.
            val sure = choice2(
                "Yes, leave the cave.", true,
                "No, keep fighting.", false,
                title = "Really leave? Your run will end.",
            )
            if (!sure || runs.runFor(player) !== run || run.won || player.hitpoints == 0) return
        }
        defaultLeaveFlow()
        val message = if (run.wave == 1) {
            "Well I suppose you tried... better luck next time."
        } else {
            // UNVERIFIED: partial-reward dialogue for completed waves.
            "Well done in the cave, here, take TokKul as reward."
        }
        chatNpcSpecific(MASTER_NAME, MASTER, mesanims.sad, message)
    }

    internal companion object {
        const val SETTINGS_ROW = "dbrow.instance_fight_caves"
        const val MASTER = "npc.tzhaar_fightcave_master"
        const val MASTER_NAME = "TzHaar-Mej-Jal"
        private const val EXIT_LOC = "loc.tzhaar_fightcave_wall_exit"

        private val INSTANCE = InstanceArea.copyRegions(centerRegionId = FightCaveArena.REGION)
    }
}
