package org.rsmod.content.quest.area.lumbridge.lostcity

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import org.rsmod.api.config.refs.params
import org.rsmod.api.player.righthand
import org.rsmod.api.player.stat.woodcuttingLvl
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.map.collision.isWalkBlocked
import org.rsmod.game.map.collision.isZoneValid
import org.rsmod.game.type.getInvObj
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap

/* Helpers shared by the Lost City scripts. */

internal const val NO_AXE_MESSAGE =
    "You do not have an axe which you have the woodcutting level to use."

private const val AXE_CONTENT = "content.woodcutting_axe"

/**
 * The best axe the player is wielding or carrying that they have the Woodcutting level to use.
 * The regular woodcutting script cannot be reused here because its axe ranking needs the
 * success-rate params that the quest trees do not carry.
 */
internal fun Player.findWoodcuttingAxe(): InvObj? {
    val level = woodcuttingLvl
    var best: InvObj? = null
    var bestReq = 0
    fun consider(obj: InvObj) {
        val type = getInvObj(obj)
        if (!type.isContentType(AXE_CONTENT)) return
        val req = type.axeLevelReq()
        if (req > bestReq && req <= level) {
            best = obj
            bestReq = req
        }
    }
    righthand?.let(::consider)
    for (obj in inv) if (obj != null) consider(obj)
    return best
}

private fun dev.openrune.types.ItemServerType.axeLevelReq(): Int =
    paramOrNull(params.levelrequire) ?: 1

/** The chopping animation the axe's cache params assign to it. */
internal fun InvObj.woodcuttingAnim(): String {
    val seq = getInvObj(this).param(params.skill_anim)
    return RSCM.getReverseMapping(RSCMType.SEQ, seq.id)
}

/** The walkable tile closest to [center] within [radius], or null if there is none. */
internal fun CollisionFlagMap.nearestFree(center: CoordGrid, radius: Int = 2): CoordGrid? {
    val tiles = mutableListOf<CoordGrid>()
    for (dz in -radius..radius) {
        for (dx in -radius..radius) {
            tiles += center.translate(dx, dz)
        }
    }
    return tiles
        .sortedWith(compareBy({ it.chebyshevDistance(center) }, { it.z }, { it.x }))
        .firstOrNull(::walkable)
}

private fun CollisionFlagMap.walkable(coords: CoordGrid): Boolean =
    isZoneValid(coords) && !isWalkBlocked(coords)
