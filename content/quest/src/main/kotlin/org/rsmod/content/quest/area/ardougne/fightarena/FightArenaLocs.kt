package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.ServerCacheManager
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
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.ARMOUR_TAKEN
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.CELL_KEYS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.HAS_KEYS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.IN_CUSTODY
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHAZARD_FIGHT
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHAZARD_HELMET
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHAZARD_PLATEMAIL
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OGRE_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SAMMY_FREED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.STARTED
import org.rsmod.content.quest.util.swingThrough
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.loc.LocAngle
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

@Singleton
class FightArenaDoors @Inject constructor(private val locRepo: LocRepository) {

    fun onLocTile(player: Player, coords: CoordGrid, angle: LocAngle): Boolean {
        val (near, far) = sides(coords, angle)
        return player.coords.chebyshevDistance(near) <= player.coords.chebyshevDistance(far)
    }

    fun showOpenChest(chest: BoundLocInfo) {
        locRepo.change(chest, OPEN_CHEST, OPEN_CHEST_TICKS)
    }

    suspend fun ProtectedAccess.swing(door: BoundLocInfo) {
        swingThrough(locRepo, door, OPEN_LEAF, DOOR_SOUND)
    }

    companion object {
        // UNVERIFIED: the west door's open leaf (the east door's is the captured one).
        const val OPEN_LEAF = "loc.inactivepoordoor"
        const val DOOR_SOUND = "synth.door_open"
        const val OPEN_CHEST = "loc.arena_guard_chest_open"
        const val OPEN_CHEST_TICKS = 2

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

internal fun FightArenaQuest.canReturnToArena(player: Player): Boolean {
    val stage = stage(player)
    return stage in SAMMY_FREED..KHAZARD_FIGHT && !(stage == KHAZARD_FIGHT && player.arenaKhazardBeaten)
}

class FightArenaLocs
@Inject
constructor(
    private val quest: FightArenaQuest,
    private val scenes: FightArenaScenes,
    private val doors: FightArenaDoors,
    private val site: ArenaSite,
) : PluginScript() {

    override fun ScriptContext.startup() {
        requireOp(ARMOUR_CHEST, "Search")
        for (door in listOf(GUARDED_DOOR, ARENA_DOOR, PRISON_GATE, SAMMY_GATE)) {
            requireOp(door, "Open")
        }
        requireOp(ESCAPE_DOOR, "Escape")
        requireOp(ESCAPE_DOOR, "Quick-escape", slot = 1)

        onOpLoc1(ARMOUR_CHEST) { searchChest(it.loc) }

        onOpLoc1(GUARDED_DOOR) { openGuardedDoor(it.loc) }

        onOpLoc1(ARENA_DOOR) { arenaDoor() }
        onOpLoc1(ESCAPE_DOOR) { confirmLeave() }
        onOpLoc2(ESCAPE_DOOR) { leaveNow() }

        for (gate in listOf(PRISON_GATE, SAMMY_GATE)) {
            onOpLoc1(gate) { mesbox("The gate is securely locked.") }
            onOpLocU(gate) { mes("Nothing interesting happens.") }
        }
        onOpLocU(PRISON_GATE, CELL_KEYS) { keysOnGate(it.loc, sammysCell = false) }
        onOpLocU(SAMMY_GATE, CELL_KEYS) { keysOnGate(it.loc, sammysCell = true) }
    }

    private fun requireOp(name: String, op: String, slot: Int = 0) {
        val type =
            ServerCacheManager.getObject(name.asRSCM(RSCMType.LOC)) ?: error("Missing loc: $name")
        check(type.actions.getOpOrNull(slot) == op) { "$name has no $op op" }
    }

    private suspend fun ProtectedAccess.searchChest(chest: BoundLocInfo) {
        arriveDelay()
        if (quest.stage(player) < STARTED) {
            mesbox("The chest is securely locked.")
            return
        }
        anim(CHEST_SEQ, delay = 10)
        soundSynth(CHEST_OPEN_SOUND, delay = 10)
        delay(1)
        val needHelmet = player.inv.count(KHAZARD_HELMET) + player.worn.count(KHAZARD_HELMET) == 0
        val needPlate = player.inv.count(KHAZARD_PLATEMAIL) + player.worn.count(KHAZARD_PLATEMAIL) == 0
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
                if (needHelmet) add(target, KHAZARD_HELMET.asRSCM(RSCMType.OBJ), count = 1)
                if (needPlate) add(target, KHAZARD_PLATEMAIL.asRSCM(RSCMType.OBJ), count = 1)
            }
        if (grant.failure) {
            val text =
                "You search the chest and find $found. However, you don't have enough room to " +
                    if (needHelmet && needPlate) "take them." else "take it."
            showFind(needHelmet, needPlate, text)
            return
        }
        grant.commitAll()
        quest.advanceTo(this, ARMOUR_TAKEN)
        doors.showOpenChest(chest)
        soundSynth(CHEST_CLOSE_SOUND, delay = 45)
        soundSynth(PICK_SOUND)
        showFind(needHelmet, needPlate, "You search the chest and find $found.")
    }

    private suspend fun ProtectedAccess.showFind(helmet: Boolean, plate: Boolean, text: String) {
        when {
            helmet && plate -> doubleobjbox(KHAZARD_HELMET, KHAZARD_PLATEMAIL, text)
            helmet -> objbox(KHAZARD_HELMET, text)
            else -> objbox(KHAZARD_PLATEMAIL, text)
        }
    }

    private suspend fun ProtectedAccess.openGuardedDoor(door: BoundLocInfo) {
        arriveDelay()
        faceLoc(door)
        val inside = doors.onLocTile(player, door.coords, door.angle)
        val allowed =
            inside || (player.wearingKhazardArmour && quest.stage(player) >= ARMOUR_TAKEN)
        if (allowed) {
            with(doors) { swing(door) }
            return
        }
        startDialogue {
            chatPlayer(confused, "This door appears to be locked.")
            chatNpcSpecific(
                "Khazard Guard",
                DOOR_GUARD_HEAD,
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
            stage == OGRE_DEFEATED -> with(scenes) { returnToArena() }
            stage == IN_CUSTODY && !player.arenaScorpionIntro -> with(scenes) { sendToCell() }
            quest.canReturnToArena(player) ->
                startDialogue {
                    val back =
                        choice2("Yes.", true, "No.", false, title = "Return to the arena?")
                    if (back) {
                        with(scenes) { access.returnToArena() }
                    }
                }
            else -> {
                if (stage < SAMMY_FREED) {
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
        // UNVERIFIED: Quick-escape plays the same tracks as the confirmed exit (guess).
        with(scenes) { leaveArena() }
    }

    private suspend fun ProtectedAccess.keysOnGate(gate: BoundLocInfo, sammysCell: Boolean) {
        arriveDelay()
        faceLoc(gate)
        val stage = quest.stage(player)
        if (sammysCell && stage == HAS_KEYS) {
            with(scenes) { freeSammyWithDialogue() }
            return
        }
        if (stage >= HAS_KEYS) {
            startDialogue {
                chatPlayer(neutral, "The gate is locked, but Sammy's not in there anyway.")
            }
            return
        }
        mesbox("The gate is securely locked.")
    }

    private companion object {
        const val ARMOUR_CHEST = "loc.arena_guard_chest_shut"
        const val GUARDED_DOOR = "loc.fightarena_door1"
        const val ARENA_DOOR = "loc.fightarena_door2"
        const val ESCAPE_DOOR = "loc.fightarena_door2_escape"
        const val PRISON_GATE = "loc.arena_prisondoor"
        const val SAMMY_GATE = "loc.arena_jeremydoor"
        const val CHEST_SEQ = "seq.human_openchest"
        const val CHEST_OPEN_SOUND = "synth.chest_open"
        const val CHEST_CLOSE_SOUND = "synth.chest_close"
        const val PICK_SOUND = "synth.pick2"
        const val DOOR_GUARD_HEAD = "npc.arena_guard_door_1"
    }
}
