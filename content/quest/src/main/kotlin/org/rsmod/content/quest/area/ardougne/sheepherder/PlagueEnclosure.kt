package org.rsmod.content.quest.area.ardougne.sheepherder

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.annotations.InternalApi
import org.rsmod.api.player.output.npcAnimSpecific
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.route.BoundValidator
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLocU
import org.rsmod.api.script.onOpNpcU
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.FEED
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.NO_PROTECTION
import org.rsmod.content.quest.util.swingPicketThrough
import org.rsmod.game.entity.Npc
import org.rsmod.game.inv.isType
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.obj.Obj
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class PlagueEnclosure
@Inject
constructor(
    private val sheep: SheepHerderQuest,
    private val locRepo: LocRepository,
    private val objRepo: ObjRepository,
    private val npcs: NpcRepository,
    private val reach: BoundValidator,
) : PluginScript() {
    private val sheepDeath = SHEEP_DEATH_SEQ.asRSCM(RSCMType.SEQ)

    override fun ScriptContext.startup() {
        val feedType = checkNotNull(ServerCacheManager.getItem(FEED))
        val poison = checkNotNull(ServerCacheManager.getItem("obj.poison"))
        onOpLoc1(GATE_LEFT) { gate(it.loc) }
        onOpLoc1(GATE_RIGHT) { gate(it.loc) }
        for (colour in SheepColour.entries) {
            val field = checkNotNull(ServerCacheManager.getNpc(colour.fieldNpc))
            val penned = checkNotNull(ServerCacheManager.getNpc(colour.enclosureNpc))
            onOpNpcU(field, feedType) { outsideFeed() }
            onOpNpcU(penned, feedType) { feed(it.npc, colour, it.invSlot) }
            for (type in listOf(field, penned)) {
                onOpNpcU(type, poison) {
                    // UNVERIFIED: poison refusal interface (wiki transcript)
                    mes("The sheep isn't going to drink the poison from the bottle. Perhaps you should try feeding it something else more appropriate.")
                }
            }
            onOpLocU(INCINERATOR, colour.bones) { incinerate(it.loc, colour, it.invSlot) }
        }
    }

    private suspend fun ProtectedAccess.gate(gate: BoundLocInfo) {
        arriveDelay()
        if (!player.canContinueSheepHerder()) return
        swingPicketThrough(locRepo, gate, GATE_LEFT, GATE_RIGHT, OPEN_LEFT, OPEN_RIGHT) {
            if (!player.canContinueSheepHerder()) {
                false
            } else if (HerdingRules.isInPen(coords) || sheep.isProtected(player)) {
                true
            } else {
                // UNVERIFIED: gate refusal mesanim (wiki transcript)
                startDialogue {
                    chatPlayer(neutral, "It doesn't look very safe in there. I'm not going in without decent protective clothing.")
                }
                false
            }
        }
    }

    private suspend fun ProtectedAccess.outsideFeed() {
        // UNVERIFIED: outside feed refusal mesanim (wiki transcript)
        startDialogue {
            chatPlayer(neutral, "I don't think I should kill the sheep outside the enclosure. The councillor was worried that it might spread the disease.")
        }
    }

    private suspend fun ProtectedAccess.feed(npc: Npc, colour: SheepColour, slot: Int) {
        if (!sheep.isProtected(player)) {
            // UNVERIFIED: protection refusal mesanim (wiki transcript)
            startDialogue { chatPlayer(neutral, NO_PROTECTION) }
            return
        }
        if (!canFeed(npc, colour, slot)) return
        mesbox("You feed some poisoned sheep-food to the sheep.<br>It happily eats it.")
        ifCloseChat()
        if (!canFeed(npc, colour, slot)) return
        player.npcAnimSpecific(npc, sheepDeath)
        delay(FEED_DELAY)
        if (!canFeed(npc, colour, slot)) return
        val bones = Obj.fromOwner(player, npc.coords, colour.bones, 1)
        if (!objRepo.add(bones, BONES_TICKS, reveal = Int.MAX_VALUE)) return
        sheep.setState(player, colour, SheepState.BONES)
        val name = checkNotNull(ServerCacheManager.getItem(colour.bones)).name
        mes("<col=ef1020>Untradeable drop: $name</col>")
        mesbox("You watch as the sheep collapses dead onto the floor.")
    }

    @OptIn(InternalApi::class)
    private fun ProtectedAccess.canFeed(npc: Npc, colour: SheepColour, slot: Int): Boolean =
        player.canContinueSheepHerder() && !player.ui.closeModal &&
            sheep.isActive(player) && sheep.state(player, colour) == SheepState.PENNED &&
            sheep.isProtected(player) && inv[slot].isType(FEED) && coords.level == npc.coords.level &&
            reach.touches(player.avatar, npc.avatar) && npcs.findAll(npc.coords).any { it === npc }

    private suspend fun ProtectedAccess.incinerate(furnace: BoundLocInfo, colour: SheepColour, slot: Int) {
        arriveDelay()
        if (!player.canContinueSheepHerder() || !sheep.isActive(player)) return
        if (sheep.state(player, colour) != SheepState.BONES) {
            mes("You need to kill this sheep yourself.")
            return
        }
        if (!sheep.isProtected(player)) {
            // UNVERIFIED: furnace clothing requirement and refusal (port)
            startDialogue { chatPlayer(neutral, NO_PROTECTION) }
            return
        }
        if (coords.level != furnace.coords.level || !reach.touches(player.avatar, furnace)) return
        if (invDel(inv, colour.bones, 1, slot = slot).failure) return
        faceLoc(furnace)
        anim(FURNACE_SEQ)
        soundSynth(FURNACE_SOUND)
        mes("You put the remains into the furnace.")
        delay(BURN_DELAY)
        if (!player.canContinueSheepHerder() || !sheep.isActive(player)) return
        if (sheep.state(player, colour) != SheepState.BONES) return
        sheep.setState(player, colour, SheepState.BURNED)
        mes("The remains burn to dust.")
    }

    companion object {
        const val GATE_LEFT = "loc.plaguesheep_gatel"
        const val GATE_RIGHT = "loc.plaguesheep_gater"
        private const val OPEN_LEFT = "loc.plaguesheep_gatel_open"
        private const val OPEN_RIGHT = "loc.plaguesheep_gater_open"
        const val INCINERATOR = "loc.plaguesheep_furnace"

        const val FURNACE_SOUND = "synth.furnace"
        const val FURNACE_SEQ = "seq.human_fai_furnace"
        const val SHEEP_DEATH_SEQ = "seq.sheep_update_death"

        private const val FEED_DELAY = 3
        private const val BURN_DELAY = 3
        private const val BONES_TICKS = 200
    }
}
