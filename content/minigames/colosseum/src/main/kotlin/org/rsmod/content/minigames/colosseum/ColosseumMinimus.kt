package org.rsmod.content.minigames.colosseum

import dev.openrune.types.MesAnimType
import jakarta.inject.Inject
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.script.onOpNpc1
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

internal var Player.colosseumIntro by boolVarBit("varbit.colosseum_master_intro")
internal var Player.colosseumEntryWarning by boolVarBit("varbit.colosseum_entry_warning")

internal const val MINIMUS_OUTSIDE_NPC = "npc.colosseum_master_outside"
internal const val CHOICE_REQUIRED = "You must make a choice before continuing!"

internal suspend fun Dialogue.minimus(anim: MesAnimType, text: String) =
    chatNpcSpecific("Minimus", MINIMUS_OUTSIDE_NPC, anim, text)

class ColosseumMinimus
@Inject
internal constructor(private val instances: InstanceManager, private val runs: ColosseumRuns) :
    PluginScript() {
    override fun ScriptContext.startup() {
        onOpNpc1(MINIMUS_NPC) { talk() }
        onOpNpc1(MINIMUS_OUTSIDE_NPC) { startDialogue { outside() } }
    }

    private suspend fun Dialogue.outside() {
        chatPlayer(neutral, "Hello there.")
        minimus(neutral, "Welcome, Rookie.")
        if (access.player.colosseumIntro) {
            // TODO: the topic answers were not in the capture
            val topic =
                choice5(
                    "Can you tell me about modifiers?", 1,
                    "How do I get rewarded?", 2,
                    "What is Glory?", 3,
                    "What do you do around here?", 4,
                    "Goodbye.", 5,
                )
            if (topic != 5) minimus(neutral, "Ask me again once I've had time to think about it.")
            return
        }
        chatPlayer(quiz, "What is this place?")
        minimus(happy, "This place...? Why, This is the great Fortis Colosseum!")
        minimus(happy, "Adventurers come from near and far to test their might within these walls.")
        chatPlayer(happy, "That sounds exciting!")
        minimus(
            happy,
            "Indeed it is. If you are victorious in the Colosseum, the whole of Varlamore shall hear of your name.",
        )
        chatPlayer(neutral, "I imagine it's quite the challenge then?")
        minimus(happy, "It'll put your skills to the test alright.")
        chatPlayer(quiz, "How do I participate?")
        minimus(
            neutral,
            "Just head through that tunnel behind me and we'll get the show started! Make sure you've got everything you need. Once you're in you can't leave until the end of a wave!",
        )
        minimus(happy, "Come and ask if you have any other questions.")
        // UNVERIFIED: the intro flag is set when the introduction ends (guess; the set tick was not captured)
        access.player.colosseumIntro = true
    }

    private suspend fun ProtectedAccess.talk() {
        val session = instances.sessionForPlayer(player) ?: return
        val run = runs.runFor(session) ?: return
        when (run.state) {
            RunState.Fighting -> mes("Finish the wave first.")
            RunState.Done -> Unit
            RunState.Waiting -> intermission(run)
        }
    }

    private suspend fun ProtectedAccess.intermission(run: ColosseumRun) {
        // TODO: the live flow is the native intermission interface (loot preview, modifier list and
        // continue/claim buttons); this reproduces its rules with dialogue choices.
        val start =
            if (run.cleared == 0) {
                choice2("Begin the first wave.", true, "Leave the arena.", false)
            } else {
                choice2(
                    "Fight wave ${run.nextWave}.", true,
                    "Claim rewards and leave.", false,
                    title = "Wave ${run.cleared} cleared.",
                )
            }
        if (!start) {
            if (run.cleared > 0) {
                val sure =
                    choice2(
                        "Yes, end the run.", true,
                        "No, keep fighting.", false,
                        title = "End the run and open the reward chest?",
                    )
                if (!sure) return
            }
            runs.claim(run)
            return
        }
        val offers = runs.offers(run)
        if (offers.isEmpty()) {
            runs.beginWave(run, null)
            return
        }
        val modifier = pickModifier(offers)
        if (modifier == null) {
            mes(CHOICE_REQUIRED)
            return
        }
        runs.beginWave(run, modifier)
    }

    private suspend fun ProtectedAccess.pickModifier(offers: List<ColosseumModifier>): ColosseumModifier? {
        val title = "Choose a modifier."
        val none = "Continue without choosing."
        return when (offers.size) {
            1 -> choice2(offers[0].title, offers[0], none, null, title = title)
            2 -> choice3(offers[0].title, offers[0], offers[1].title, offers[1], none, null, title = title)
            else ->
                choice4(
                    offers[0].title, offers[0],
                    offers[1].title, offers[1],
                    offers[2].title, offers[2],
                    none, null,
                    title = title,
                )
        }
    }
}
