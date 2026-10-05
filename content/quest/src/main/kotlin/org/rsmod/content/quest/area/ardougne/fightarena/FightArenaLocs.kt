package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.invtx.add
import org.rsmod.api.invtx.invTransaction
import org.rsmod.api.invtx.select
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpLocU
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.ArmourTaken
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.CellKeys
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.HasKeys
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.InCustody
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KhazardFight
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KhazardHelmet
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KhazardPlatemail
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OgreDefeated
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SammyFreed
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.Started
import org.rsmod.content.quest.util.swingThrough
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.loc.LocAngle
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/** The two guarded doors into the arena's prison, each with a door guard on the outside. */
enum class ArenaEntrance(val coords: CoordGrid) {
    West(CoordGrid(2585, 3141, 0)),
    East(CoordGrid(2617, 3171, 0)),
}

/**
 * The prison doors swing open for two ticks, like the other quest doors: the wall piece turns
 * invisible and the open leaf stands across it while the player walks through.
 */
@Singleton
class FightArenaDoors @Inject constructor(private val locRepo: LocRepository) {

    /** Whether the player stands on the same side of the wall loc as the loc's own tile. */
    fun onLocTile(player: Player, coords: CoordGrid, angle: LocAngle): Boolean {
        val (near, far) = sides(coords, angle)
        return player.coords.chebyshevDistance(near) <= player.coords.chebyshevDistance(far)
    }

    /** The chest stands open for the two ticks the captured search takes. */
    fun showOpenChest(chest: BoundLocInfo) {
        locRepo.change(chest, OpenChest, OpenChestTicks)
    }

    /** Swings the door open and walks across it, in whichever direction the player faces. */
    suspend fun ProtectedAccess.swing(door: BoundLocInfo) {
        swingThrough(locRepo, door, OpenLeaf, DoorSound)
    }

    companion object {
        // UNVERIFIED: the west door's open leaf (the east door's is the captured one).
        const val OpenLeaf = "loc.inactivepoordoor"
        const val DoorSound = "synth.door_open"
        const val OpenChest = "loc.arena_guard_chest_open"
        const val OpenChestTicks = 2

        /** The two tiles either side of a wall loc: the one it stands on, then the one across it. */
        fun sides(coords: CoordGrid, angle: LocAngle): Pair<CoordGrid, CoordGrid> =
            coords to
                when (angle) {
                    LocAngle.West -> coords.translateX(-1)
                    LocAngle.North -> coords.translateZ(1)
                    LocAngle.East -> coords.translateX(1)
                    LocAngle.South -> coords.translateZ(-1)
                }
    }
}

/** Whether the player has an arena fight to go back to: Khazard's one is optional once beaten. */
internal fun FightArenaQuest.canReturnToArena(player: Player): Boolean {
    val stage = stage(player)
    return stage in SammyFreed..KhazardFight && !(stage == KhazardFight && player.arenaKhazardBeaten)
}

/** The chest of guard armour, the prison doors and gates, and the arena door. */
class FightArenaLocs
@Inject
constructor(
    private val quest: FightArenaQuest,
    private val scenes: FightArenaScenes,
    private val doors: FightArenaDoors,
    private val site: ArenaSite,
) : PluginScript() {

    override fun ScriptContext.startup() {
        onOpLoc1(ArmourChest) { searchChest(it.loc) }

        onOpLoc1(GuardedDoor) { openGuardedDoor(it.loc) }

        onOpLoc1(ArenaDoor) { arenaDoor() }
        onOpLoc1(EscapeDoor) { confirmLeave() }
        onOpLoc2(EscapeDoor) { leaveNow() }

        for (gate in listOf(PrisonGate, SammyGate)) {
            onOpLoc1(gate) { mesbox("The gate is securely locked.") }
            onOpLocU(gate) { mes("Nothing interesting happens.") }
        }
        onOpLocU(PrisonGate, CellKeys) { keysOnGate(it.loc, sammysCell = false) }
        onOpLocU(SammyGate, CellKeys) { keysOnGate(it.loc, sammysCell = true) }
    }

    /** Both pieces go in together or not at all; the quest only moves on when they do. */
    private suspend fun ProtectedAccess.searchChest(chest: BoundLocInfo) {
        arriveDelay()
        if (quest.stage(player) < Started) {
            mesbox("The chest is securely locked.")
            return
        }
        anim(ChestSeq, delay = 10)
        soundSynth(ChestOpenSound, delay = 10)
        delay(1)
        val needHelmet = player.inv.count(KhazardHelmet) + player.worn.count(KhazardHelmet) == 0
        val needPlate = player.inv.count(KhazardPlatemail) + player.worn.count(KhazardPlatemail) == 0
        if (!needHelmet && !needPlate) {
            // UNVERIFIED: the empty search message (guess)
            mesbox("You search the chest but find nothing.")
            return
        }
        // UNVERIFIED: Wording and models when only one piece is missing (wiki description).
        val found =
            when {
                needHelmet && needPlate -> "a helmet and platebody"
                needHelmet -> "a helmet"
                else -> "a platebody"
            }
        val grant =
            player.invTransaction(inv, autoCommit = false) {
                val target = select(inv)
                if (needHelmet) add(target, KhazardHelmet.asRSCM(RSCMType.OBJ), count = 1)
                if (needPlate) add(target, KhazardPlatemail.asRSCM(RSCMType.OBJ), count = 1)
            }
        if (grant.failure) {
            val text =
                "You search the chest and find $found. However, you don't have enough room to " +
                    if (needHelmet && needPlate) "take them." else "take it."
            showFind(needHelmet, needPlate, text)
            return
        }
        grant.commitAll()
        quest.advanceTo(this, ArmourTaken)
        doors.showOpenChest(chest)
        soundSynth(ChestCloseSound, delay = 45)
        soundSynth(PickSound)
        showFind(needHelmet, needPlate, "You search the chest and find $found.")
    }

    private suspend fun ProtectedAccess.showFind(helmet: Boolean, plate: Boolean, text: String) {
        when {
            helmet && plate -> doubleobjbox(KhazardHelmet, KhazardPlatemail, text)
            helmet -> objbox(KhazardHelmet, text)
            else -> objbox(KhazardPlatemail, text)
        }
    }

    /**
     * Anyone inside can always leave; a player wearing the armour gets in once they hold it. The
     * guard outside refuses everyone else, and the door stays shut.
     */
    private suspend fun ProtectedAccess.openGuardedDoor(door: BoundLocInfo) {
        arriveDelay()
        faceLoc(door)
        val inside = doors.onLocTile(player, door.coords, door.angle)
        val allowed =
            inside || (player.wearingKhazardArmour && quest.stage(player) >= ArmourTaken)
        if (allowed) {
            with(doors) { swing(door) }
            return
        }
        startDialogue {
            chatPlayer(confused, "This door appears to be locked.")
            chatNpcSpecific(
                "Khazard Guard",
                DoorGuardHead,
                bored,
                "Nice observation guard. You could have just asked to be let in like a normal " +
                    "person.",
            )
        }
    }

    private suspend fun ProtectedAccess.arenaDoor() {
        arriveDelay()
        if (site.isInside(player)) {
            confirmLeave()
            return
        }
        val stage = quest.stage(player)
        when {
            stage == OgreDefeated -> with(scenes) { returnToArena() }
            stage == InCustody && !player.arenaScorpionIntro -> with(scenes) { sendToCell() }
            quest.canReturnToArena(player) ->
                startDialogue {
                    val back =
                        choice2("Yes.", true, "No.", false, title = "Return to the arena?")
                    if (back) {
                        with(scenes) { access.returnToArena() }
                    }
                }
            else -> {
                if (stage < SammyFreed) {
                    player.arenaTriedDoor = true
                }
                mesbox("The door is securely locked.")
            }
        }
    }

    private suspend fun ProtectedAccess.confirmLeave() {
        arriveDelay()
        if (!site.isInside(player)) {
            return
        }
        startDialogue {
            val leave =
                choice2("Yes.", true, "No.", false, title = "Are you sure you want to leave?")
            if (leave) {
                with(scenes) { access.leaveArena() }
            }
        }
    }

    private suspend fun ProtectedAccess.leaveNow() {
        arriveDelay()
        if (!site.isInside(player)) {
            return
        }
        with(scenes) { leaveArena() }
    }

    /** The keys are only spent by the scene that frees Sammy; every other gate keeps them. */
    private suspend fun ProtectedAccess.keysOnGate(gate: BoundLocInfo, sammysCell: Boolean) {
        arriveDelay()
        faceLoc(gate)
        val stage = quest.stage(player)
        if (sammysCell && stage == HasKeys) {
            with(scenes) { freeSammyWithDialogue() }
            return
        }
        if (stage >= HasKeys) {
            startDialogue {
                chatPlayer(neutral, "The gate is locked, but Sammy's not in there anyway.")
            }
            return
        }
        mesbox("The gate is securely locked.")
    }

    private companion object {
        const val ArmourChest = "loc.arena_guard_chest_shut"
        const val GuardedDoor = "loc.fightarena_door1"
        const val ArenaDoor = "loc.fightarena_door2"
        const val EscapeDoor = "loc.fightarena_door2_escape"
        const val PrisonGate = "loc.arena_prisondoor"
        const val SammyGate = "loc.arena_jeremydoor"
        const val ChestSeq = "seq.human_openchest"
        const val ChestOpenSound = "synth.chest_open"
        const val ChestCloseSound = "synth.chest_close"
        const val PickSound = "synth.pick2"
        const val DoorGuardHead = "npc.arena_guard_door_1"
    }
}
