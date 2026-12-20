package org.rsmod.content.quest.util

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.forcedWalk
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.content.generic.locs.doors.DoorTranslations
import org.rsmod.content.generic.locs.gate.GateTranslations
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid

/**
 * Walks the player through a one-way quest door the way Jagex does it: the wall becomes an
 * invisible wall and the open leaf stands on the tile across the wall, turned a quarter clockwise.
 * A player who clicked the door from the tile beside it steps in front of it first.
 */
internal suspend fun ProtectedAccess.swingThrough(
    locRepo: LocRepository,
    door: BoundLocInfo,
    openLeaf: String,
    sound: String,
) {
    val (near, far) = doorCrossing(coords, door.coords, door.shape, door.angle)
    stepInFront(near)
    soundSynth(sound)
    locRepo.swing(door.coords, door.shape, door.angle, openLeaf, turns = 1)
    forcedWalk(far, 1)
}

/**
 * As [swingThrough], with the left leaf turned the other way so the pair folds apart. The player
 * goes through the [clicked] leaf, which also moves first.
 */
internal suspend fun ProtectedAccess.swingDoubleThrough(
    locRepo: LocRepository,
    left: LocInfo?,
    leftOpen: String,
    right: LocInfo?,
    rightOpen: String,
    clicked: BoundLocInfo,
    sound: String,
) {
    val (near, far) = doorCrossing(coords, clicked.coords, clicked.shape, clicked.angle)
    stepInFront(near)
    soundSynth(sound)
    val leaves = listOf(Triple(left, leftOpen, 3), Triple(right, rightOpen, 1))
    val leftClicked = left?.coords == clicked.coords
    for ((leaf, open, turns) in if (leftClicked) leaves else leaves.asReversed()) {
        leaf?.let { locRepo.swing(it.coords, it.shape, it.angle, open, turns) }
    }
    forcedWalk(far, 1)
}

/** Swings a pair of picket gates without opening the collision wall to other players. */
internal suspend fun ProtectedAccess.swingPicketThrough(
    locRepo: LocRepository,
    clicked: BoundLocInfo,
    leftClosed: String,
    rightClosed: String,
    leftOpen: String,
    rightOpen: String,
    canEnter: suspend () -> Boolean,
) {
    val leftId = leftClosed.asRSCM(RSCMType.LOC)
    val rightId = rightClosed.asRSCM(RSCMType.LOC)
    val leftClicked = clicked.id == leftId
    if (!leftClicked && clicked.id != rightId) return

    val (near, far) = doorCrossing(coords, clicked.coords, clicked.shape, clicked.angle)
    stepInFront(near)
    if (!canEnter()) return

    val shape = clicked.shape
    val angle = clicked.angle
    val pair = GateTranslations.leftGateRightPair(shape, angle)
    val leftCoords = if (leftClicked) clicked.coords else clicked.coords - pair
    val rightCoords = leftCoords + pair
    val left = locRepo.findExact(leftCoords, shape) ?: return
    val right = locRepo.findExact(rightCoords, shape) ?: return
    if (left.id != leftId || right.id != rightId || left.angle != angle || right.angle != angle) return

    soundSynth("synth.gate_open")
    val first = if (leftClicked) left else right
    val second = if (leftClicked) right else left
    locRepo.swing(first.coords, shape, angle, leftOpen, 3, leftCoords + GateTranslations.leftGateOpen(shape, angle))
    locRepo.swing(second.coords, shape, angle, rightOpen, 3, rightCoords + GateTranslations.rightGateOpen(shape, angle))
    forcedWalk(far, 1)
}

/** The tile in front of the door on the side of [from], then the tile across the wall. */
internal fun doorCrossing(
    from: CoordGrid,
    door: CoordGrid,
    shape: LocShape,
    angle: LocAngle,
): Pair<CoordGrid, CoordGrid> {
    val beyond = DoorTranslations.translateOpen(door, shape, angle)
    val towardsBeyond =
        (from.x - door.x) * (beyond.x - door.x) + (from.z - door.z) * (beyond.z - door.z)
    return if (towardsBeyond > 0) beyond to door else door to beyond
}

private suspend fun ProtectedAccess.stepInFront(near: CoordGrid) {
    if (coords != near) forcedWalk(near, 1)
}

private fun LocRepository.swing(
    coords: CoordGrid,
    shape: LocShape,
    angle: LocAngle,
    openLeaf: String,
    turns: Int,
    opened: CoordGrid = DoorTranslations.translateOpen(coords, shape, angle),
) {
    add(coords, INVISIBLE_WALL, DOOR_OPEN_TICKS, angle, shape)
    add(opened, openLeaf, DOOR_OPEN_TICKS, angle.turn(turns), shape)
}

private const val INVISIBLE_WALL = "loc.inviswall"
private const val DOOR_OPEN_TICKS = 2
