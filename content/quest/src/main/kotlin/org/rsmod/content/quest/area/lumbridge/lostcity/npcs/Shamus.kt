package org.rsmod.content.quest.area.lumbridge.lostcity.npcs

import dev.openrune.types.NpcMode
import dev.openrune.types.hunt.HuntVis
import jakarta.inject.Inject
import org.rsmod.api.hunt.NpcSearch
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.world.WorldRepository
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onPlayerHitpointsChanged
import org.rsmod.api.script.onPlayerLogout
import org.rsmod.api.script.onPlayerQueueWithArgs
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_STARTED
import org.rsmod.content.quest.area.lumbridge.lostcity.NO_AXE_MESSAGE
import org.rsmod.content.quest.area.lumbridge.lostcity.findWoodcuttingAxe
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.map.Direction
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Shamus, the leprechaun who lives in the tree west of the adventurers' camp. The tree is the
 * one with a plain `Chop` option; taking an axe to it makes him pop out beside it, and he
 * vanishes again as soon as he has finished talking.
 */
class Shamus
@Inject
constructor(
    private val lostCity: LostCityQuest,
    private val npcRepo: NpcRepository,
    private val search: NpcSearch,
    private val worldRepo: WorldRepository,
    private val clock: MapClock,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1(TREE) { chopTree(it.loc) }
        onOpNpc1(SHAMUS) { talkToShamus(it.npc) }
        onPlayerQueueWithArgs<Chop>(CHOP_QUEUE) { summon(it.args) }
        onPlayerHitpointsChanged {
            if (newHitpoints <= 0) player.clearWeakQueue(CHOP_QUEUE)
        }
        onPlayerLogout { player.clearWeakQueue(CHOP_QUEUE) }
    }

    private suspend fun ProtectedAccess.chopTree(tree: BoundLocInfo) {
        if (player.hitpoints <= 0 || player.pendingLogout) return
        faceLoc(tree)
        val outside = findShamus(tree.coords)
        if (outside != null) {
            outside.facePlayer(player)
            startDialogue(outside) {
                chatNpc(angry, "Hey! Yer big elephant! Don't go choppin' down me house, now!")
            }
            return
        }
        if (player.findWoodcuttingAxe() == null) {
            mes(NO_AXE_MESSAGE)
            return
        }
        weakQueue(CHOP_QUEUE, 1, Chop(tree.coords, player.coords))
    }

    private fun ProtectedAccess.summon(chop: Chop) {
        if (player.coords != chop.from || player.hitpoints <= 0 || player.pendingLogout ||
            findShamus(chop.tree) != null
        ) return
        if (player.findWoodcuttingAxe() == null) {
            mes(NO_AXE_MESSAGE)
            return
        }

        // Rev 242: spawn (3139, 3211), then walk east twice before the player's Talk-to.
        val tile = chop.tree.translate(1, -1)
        val shamus = Npc(SHAMUS, tile)
        shamus.mode = NpcMode.None
        shamus.respawnDir = Direction.South
        npcRepo.add(shamus, SHAMUS_TICKS)
        shamus.walk(tile.translate(2, 0))
    }

    private fun findShamus(tree: CoordGrid): Npc? =
        search.find(tree, SHAMUS, SEARCH_RADIUS, HuntVis.Off)

    private suspend fun ProtectedAccess.talkToShamus(npc: Npc) {
        val expiry = npc.lifecycleDelCycle
        if (!npc.isSlotAssigned || expiry < 0) return
        npc.lifecycleDelCycle = -1
        try {
            startDialogue(npc) { shamus(npc) }
        } finally {
            if (npc.isSlotAssigned) npc.lifecycleDelCycle = maxOf(expiry, clock.cycle + 1)
        }
    }

    private suspend fun Dialogue.shamus(npc: Npc) {
        val stage = lostCity.stage(player)
        chatNpc(angry, "Ay yer big elephant! Yer've caught me, to be sure! What would an elephant like yer be wanting wid ol' Shamus then?")
        when (stage) {
            0 -> {
                chatPlayer(confused, "I'm not sure.")
                chatNpc(angry, "Well you'll have to be catchin' me again when yer are, elephant!")
            }
            STAGE_STARTED -> firstTalk()
            else -> laterTalks()
        }
        if (!npc.isSlotAssigned || player.hitpoints <= 0 || player.pendingLogout) return
        val tile = npc.coords
        npcRepo.del(npc, Int.MAX_VALUE)
        if (stage == STAGE_STARTED && lostCity.stage(player) == STAGE_STARTED) {
            lostCity.quest.advanceQuestStage(access)
        }
        // UNVERIFIED: puff presentation; the captured dialogue confirms the disappearance.
        access.spotanimMap(worldRepo, PUFF, tile)
        access.soundSynth(PUFF_SOUND)
        mesbox("The leprechaun magically disappears.")
    }

    private suspend fun Dialogue.firstTalk() {
        chatPlayer(neutral, "I want to find Zanaris.")
        chatNpc(neutral, "Zanaris is it now? Well well well... Yer'll be needing to be going to that funny little shed out there in the swamp, so you will.")
        chatPlayer(confused, "...but... I thought... Zanaris was a city...?")
        chatNpc(neutral, "Aye that it is!")
        when (
            choice2(
                "How does it fit in a shed then?", 1,
                "I've been in that shed, I didn't see a city.", 2,
            )
        ) {
            1 -> {
                chatPlayer(confused, "...How does it fit in a shed then?")
                chatNpc(angry, "Ah yer stupid elephant! The city isn't IN the shed! The doorway to the shed is being a portal to Zanaris, so it is.")
                chatPlayer(confused, "So I just walk into the shed and end up in Zanaris then?")
            }
            2 -> chatPlayer(neutral, "I've been in that shed. I didn't see a city.")
        }
        chatNpc(neutral, "Oh, was I fergetting to say? Yer need to be carrying a Dramenwood staff to be getting there! Otherwise Yer'll just be ending up in the shed.")
        chatPlayer(quiz, "So where would I get a staff?")
        chatNpc(neutral, "Dramenwood staffs are crafted from branches of the Dramen tree, so they are. I hear there's a Dramen tree over on the island of Entrana in a cave")
        chatNpc(neutral, "or some such. There would probably be a good place for an elephant like yer to be starting looking I reckon.")
        chatNpc(neutral, "The monks are running a ship from Port Sarim to Entrana, I hear too. Now leave me alone yer elephant!")
    }

    private suspend fun Dialogue.laterTalks() {
        when (
            choice2(
                "I'm not sure.", 1,
                "How do I get to Zanaris again?", 2,
            )
        ) {
            1 -> {
                chatPlayer(confused, "I'm not sure.")
                chatNpc(laugh, "Ha! Look at yer! Look at the stupid elephant who tries to go catching a leprechaun when he don't even be knowing what he wants!")
            }
            2 -> {
                chatPlayer(quiz, "How do I get to Zanaris again?")
                chatNpc(angry, "Yer stupid elephant! I'll tell yer again! Yer need to be entering the shed in the middle of the swamp while holding a dramenwood staff! Yer can make the Dramen staff")
                chatNpc(angry, "from a dramen tree branch, and there's a Dramen tree on Entrana! Now leave me alone yer great elephant!")
            }
        }
    }

    private data class Chop(val tree: CoordGrid, val from: CoordGrid)

    private companion object {
        const val TREE = "loc.leprechauntree"
        const val SHAMUS = "npc.zanarisleprechaun"
        const val CHOP_QUEUE = "queue.lost_city_shamus_chop"
        const val PUFF = "spotanim.smokepuff"
        const val PUFF_SOUND = "synth.smokepuff"
        const val SHAMUS_TICKS = 100
        const val SEARCH_RADIUS = 6
    }
}
