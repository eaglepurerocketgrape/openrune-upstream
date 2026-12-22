package org.rsmod.content.quest.area.ardougne.hazeelcult

import jakarta.inject.Inject
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.forcedWalk
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.script.onOpHeld1
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpLocU
import org.rsmod.content.generic.locs.doors.DoorTranslations
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.ArmourReturned
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.CarnilleanArmour
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.ChestKey
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.FoodPoisoned
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.HazeelMark
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.HazeelScroll
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.InHideout
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.Poison
import org.rsmod.content.quest.area.ardougne.hazeelcult.HazeelCultQuest.Companion.SideChosen
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class HazeelCultLocs
@Inject
constructor(
    private val quest: HazeelCultQuest,
    private val locRepo: LocRepository,
    private val household: HazeelCultHousehold,
) : PluginScript() {

    override fun ScriptContext.startup() {
        for (valve in SewerValve.entries) {
            onOpLoc1(valve.loc) { turnValve(valve) }
        }
        onOpLoc1(Raft) { boardRaft(it.loc) }
        onOpLoc1(CaveEntrance) {
            arriveDelay()
            anim("seq.human_longcrawl")
            soundSynth("synth.climbing_loop", loops = 2, delay = 4)
            delay(1)
            telejump(HazeelSewers.CaveEntry)
        }
        onOpLoc1(BasementLadderDown) {
            arriveDelay()
            anim("seq.human_pickupfloor")
            delay(1)
            telejump(Basement)
        }
        onOpLoc1(BasementLadderUp) {
            arriveDelay()
            anim(ClimbSeq)
            delay(1)
            telejump(HouseLadderLanding)
        }
        onOpLoc1(MansionStairsUp) {
            arriveDelay()
            telejump(MansionUpperLanding)
        }
        onOpLoc1(MansionStairsDown) {
            arriveDelay()
            telejump(MansionGroundLanding)
        }

        onOpLoc1(Range) { inspectRange() }
        onOpLocU(Range, Poison) { pourPoison() }
        onOpLocU(Range) { warnAwayFromRange() }
        onOpLoc1(Crate) { searchCrate() }

        for (wall in listOf(Wall, WallKnock, WallPush)) {
            onOpLoc1(wall) { knockOnWall(it.loc) }
        }
        for (chest in listOf(AtticChest, AtticChestVisible)) {
            onOpLoc1(chest) { searchAtticChest() }
            onOpLocU(chest, ChestKey) { searchAtticChest() }
        }
        onOpLoc1(HideoutChest) { searchHideoutChest() }

        onOpLoc1(CupboardShut) { toggleCupboard(it.loc, CupboardOpen) }
        onOpLoc1(CupboardOpen) { searchCupboard() }
        onOpLoc2(CupboardOpen) { toggleCupboard(it.loc, CupboardShut) }

        onOpHeld1(HazeelMark) {
            // UNVERIFIED: amulet inspection interface and wording (wiki description).
            mesbox(
                "The amulet is engraved with five sewer valves. From left to right they are " +
                    "turned: ${SewerValve.amuletPattern()}."
            )
        }
    }

    private suspend fun ProtectedAccess.turnValve(valve: SewerValve) {
        arriveDelay()
        val right = valve.isTurnedRight(player)
        val current = if (right) "right" else "left"
        val other = if (right) "left" else "right"
        startDialogue {
            val turn =
                choice2(
                    "Turn it to the $other.",
                    true,
                    "Do nothing.",
                    false,
                    title = "The valve is currently turned to the $current.",
                )
            if (!turn) return@startDialogue
            val flipped = player.vars[valve.varbit] == 1
            VarPlayerIntMapSetter.set(player, valve.varbit, if (flipped) 0 else 1)
            access.soundSynth("synth.drain")
            mesbox(
                "You turn the valve to the $other. Beneath your feet you hear the sudden " +
                    "sound of rushing water."
            )
        }
    }

    private suspend fun ProtectedAccess.boardRaft(raft: BoundLocInfo) {
        arriveDelay()
        if (raft.coords != HazeelSewers.RaftStart) {
            rideRaft(HazeelSewers.RaftLanding, "The raft flows back to the cave entrance.")
            return
        }
        if (player.hazeelClivetLocation == 0 && !player.hazeelSewerChat) {
            startDialogue {
                chatNpcSpecific(
                    "Clivet",
                    ClivetHead,
                    angry,
                    "Hey! I don't remember saying you could use that raft!",
                )
            }
            return
        }
        val correct = SewerValve.correctCount(player)
        val destination = HazeelSewers.destination(correct)
        if (destination == null) {
            mesbox("The current is flowing against the raft. It won't move.")
            return
        }
        val island = HazeelSewers.islandName(correct)
        val description =
            if (island == null) "The raft washes up the sewer until it reaches the end of the passage."
            else "The raft washes up the sewer and stops at the $island island. You'll need to find " +
                "the right combination of the five sewer valves above if you want to go further."
        rideRaft(destination, description)
    }

    private suspend fun ProtectedAccess.rideRaft(destination: CoordGrid, description: String) {
        mesboxNp(description)
        fadeOverlay(0, 255, 0, 0, 50)
        try {
            soundSynth("synth.drain", delay = 30)
            delay(3)
            telejump(destination)
            delay(1)
            fadeOverlay(0, 0, 0, 255, 50)
            closeFadeOverlay(2)
            mesbox(description)
        } finally {
            closeFadeOverlayNow()
        }
    }

    private fun ProtectedAccess.canPoisonSoup(): Boolean =
        !player.sidedWithCeril &&
            quest.stage(player) == SideChosen &&
            player.inv.contains(Poison)

    private suspend fun ProtectedAccess.inspectRange() {
        arriveDelay()
        startDialogue {
            mesbox("A pot of soup is bubbling away on the range.")
            if (!access.canPoisonSoup()) {
                return@startDialogue
            }
            val pour =
                choice2("Yes.", true, "No.", false, title = "Pour the poison into the pot?")
            if (pour) {
                access.poisonSoup()
            }
        }
    }

    private suspend fun ProtectedAccess.pourPoison() {
        arriveDelay()
        when {
            canPoisonSoup() -> poisonSoup()
            !player.sidedWithCeril && quest.stage(player) >= FoodPoisoned ->
                mesbox("You've already done enough poisoning.")
            else -> warnAwayFromRange()
        }
    }

    private suspend fun ProtectedAccess.poisonSoup() {
        if (!canPoisonSoup() || invDel(inv, Poison, 1).failure) {
            return
        }
        player.hazeelDogState = 1
        quest.quest.setQuestStage(this, FoodPoisoned)
        soundSynth("synth.clock_tick_1", loops = 3)
        soundSynth("synth.liquid")
        objbox(Poison, 400, "You pour the poison into the pot and it dissolves into the soup.")
    }

    private suspend fun ProtectedAccess.warnAwayFromRange() {
        startDialogue {
            chatNpcSpecific(
                "Claus the Chef",
                ClausHead,
                angry,
                "Oi - I don't want people messing around with my range!",
            )
        }
    }

    private fun ProtectedAccess.isHuntingScroll(): Boolean =
        !player.sidedWithCeril &&
            quest.stage(player) in InHideout..ArmourReturned &&
            !player.hazeelGivenScroll

    private suspend fun ProtectedAccess.searchCrate() {
        arriveDelay()
        if (!isHuntingScroll() || inv.contains(ChestKey)) {
            mes("You search the crate but find nothing of interest.")
            return
        }
        if (invAdd(inv, ChestKey, 1).failure) {
            // UNVERIFIED: full inventory message (wiki walkthrough).
            objbox(ChestKey, 400, "You don't have enough room to take the key.")
            return
        }
        soundSynth("synth.pick2")
        objbox(ChestKey, 400, "You search the crate and find an old key hidden at the bottom.")
    }

    private suspend fun ProtectedAccess.knockOnWall(wall: BoundLocInfo) {
        arriveDelay()
        val openedTile = DoorTranslations.translateOpen(wall.coords, wall.shape, wall.angle)
        val inside = player.coords.z >= openedTile.z
        if (!inside) {
            startDialogue {
                mesbox(
                    "You knock on the wall. It sounds like there's a hollow space on the other side."
                )
                if (choice2("Yes.", true, "No.", false, title = "Push against the wall?")) {
                    access.swingWall(wall, openedTile, openedTile)
                }
            }
            return
        }
        swingWall(wall, openedTile, wall.coords)
    }

    private suspend fun ProtectedAccess.swingWall(
        wall: BoundLocInfo,
        openedTile: CoordGrid,
        destination: CoordGrid,
    ) {
        val placed = locRepo.findExact(wall.coords, wall.shape) ?: return
        if (placed.entity != wall.entity) return
        soundSynth("synth.door_open")
        locRepo.change(wall, "loc.inviswall", WallOpenTicks)
        locRepo.add(openedTile, "loc.inaccarnilleanbookcase", WallOpenTicks, wall.turnAngle(1), wall.shape)
        forcedWalk(destination, crossTiles = 1)
    }

    private suspend fun ProtectedAccess.searchAtticChest() {
        arriveDelay()
        if (!inv.contains(ChestKey) || !isHuntingScroll()) {
            mes("The chest is locked. It looks like it needs a key.")
            return
        }
        if (inv.contains(HazeelScroll)) {
            mes("You already have the scroll from this chest.")
            return
        }
        animateChest()
        if (!inv.contains(ChestKey) || !isHuntingScroll()) return
        if (invAdd(inv, HazeelScroll, 1).failure) {
            // UNVERIFIED: full inventory message (wiki walkthrough).
            objbox(HazeelScroll, 400, "You don't have enough room to take the scroll.")
            return
        }
        quest.advanceTo(this, ArmourReturned)
        foundInChest(HazeelScroll, "You unlock the chest and find a scroll inside.")
    }

    private suspend fun ProtectedAccess.searchHideoutChest() {
        arriveDelay()
        if (!player.sidedWithCeril) {
            mes("You search the chest but find nothing of interest.")
            return
        }
        if (player.hazeelAlomoneState != 2) {
            startDialogue {
                chatNpcSpecific("Alomone", AlomoneHead, angry, "Get away from that chest!")
            }
            return
        }
        if (quest.stage(player) != InHideout) {
            mes("You search the chest but find nothing of interest.")
            return
        }
        animateChest()
        if (invAdd(inv, CarnilleanArmour, 1).failure) {
            // UNVERIFIED: full inventory message (wiki walkthrough).
            objbox(CarnilleanArmour, 400, "You don't have enough room to take the armour.")
            return
        }
        player.hazeelFoundArmour = true
        foundInChest(CarnilleanArmour, "You find some armour in the chest.")
    }

    private suspend fun ProtectedAccess.animateChest() {
        anim("seq.human_openchest", delay = 10)
        soundSynth("synth.chest_open", delay = 10)
        delay(1)
        soundSynth("synth.chest_close", delay = 45)
    }

    private suspend fun ProtectedAccess.foundInChest(item: String, text: String) {
        soundSynth("synth.pick2")
        objbox(item, 400, text)
    }

    private suspend fun ProtectedAccess.toggleCupboard(cupboard: BoundLocInfo, to: String) {
        arriveDelay()
        if (to == CupboardOpen) anim("seq.human_openchest")
        soundSynth(CupboardSound)
        delay(1)
        val placed = locRepo.findExact(cupboard.coords, cupboard.shape) ?: return
        if (placed.entity == cupboard.entity) {
            locRepo.change(cupboard, to, CupboardOpenTicks)
        }
    }

    private suspend fun ProtectedAccess.searchCupboard() {
        arriveDelay()
        if (!player.sidedWithCeril || quest.stage(player) != ArmourReturned || player.hazeelJonesArrested) {
            mes("You search the cupboard but find nothing of interest.")
            return
        }
        startDialogue {
            doubleobjbox(
                Poison,
                400,
                HazeelMark,
                400,
                "You search the cupboard and find a bottle of poison along with a mysterious amulet.",
            )
            chatPlayer(neutral, "And what do we have here...")
            val dialogue = this
            with(household) { dialogue.accuseJones() }
        }
    }

    private companion object {
        const val Raft = "loc.hazeelsewerraft"
        const val CaveEntrance = "loc.hazeelcultcave"
        const val BasementLadderDown = "loc.carnillean_ladder_down"
        const val BasementLadderUp = "loc.carnillean_ladder_up"
        const val MansionStairsUp = "loc.carnillean_stairs"
        const val MansionStairsDown = "loc.carnillean_stairstop"
        const val Range = "loc.carnilleanrange"
        const val Crate = "loc.carnilleancrate"
        const val Wall = "loc.carnilleanbookcase"
        const val WallKnock = "loc.carnilleanbookcase_knock"
        const val WallPush = "loc.carnilleanbookcase_push"
        const val AtticChest = "loc.carnilleanshutchest"
        const val AtticChestVisible = "loc.carnilleanshutchest_normal"
        const val HideoutChest = "loc.hazeel_chest_closed"
        const val CupboardShut = "loc.hazeelcbshut"
        const val CupboardOpen = "loc.hazeelcbopen"

        const val ClivetHead = "npc.clivet_hazeel_cultist_vis"
        const val ClausHead = "npc.claus_carnillean"
        const val AlomoneHead = "npc.alomone_hazeel_cultist_1op"

        const val ClimbSeq = "seq.human_reachforladder"
        const val CupboardSound = "synth.cupboard_open"
        const val CupboardOpenTicks = 100
        const val WallOpenTicks = 2

        val Basement = CoordGrid(2544, 9695, 0)
        val HouseLadderLanding = CoordGrid(2570, 3268, 0)
        val MansionUpperLanding = CoordGrid(2568, 3267, 1)
        val MansionGroundLanding = CoordGrid(2568, 3271, 0)
    }
}
