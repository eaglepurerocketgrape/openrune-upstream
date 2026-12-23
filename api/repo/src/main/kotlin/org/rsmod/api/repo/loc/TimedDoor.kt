package org.rsmod.api.repo.loc

import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocInfo

public fun LocRepository.swingTimedDoorLeaf(leaf: LocInfo, opened: String, rotations: Int, duration: Int) {
    val coords = leaf.coords
    val swung = when (leaf.angle) {
        LocAngle.West -> coords.translate(-1, 0)
        LocAngle.North -> coords.translate(0, 1)
        LocAngle.East -> coords.translate(1, 0)
        LocAngle.South -> coords.translate(0, -1)
    }
    del(leaf, duration)
    add(coords, "loc.inviswall", duration, leaf.angle, leaf.shape)
    add(swung, opened, duration, leaf.angle.turn(rotations), leaf.shape)
}
