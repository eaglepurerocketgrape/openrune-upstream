package org.rsmod.content.skills.farming

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.protect.ProtectedAccess

@Singleton
class FarmingScarecrow @Inject constructor(
    private val farming: FarmingService,
    private val siteAccess: FarmingSiteAccess,
) {
    // UNVERIFIED: placement timing and chat messages for occupied, weedy and cleared soil (wiki description)
    fun ProtectedAccess.place(patch: PatchDef, slot: Int) {
        siteAccess.denial(player, patch)?.let { return mes(it) }
        val state = farming.state(player, patch)
        if (state.crop != null || state.scarecrow) return mes("There is already something growing in this patch.")
        if (!state.cleared) return mes("This patch needs weeding first.")
        if (invDel(inv, SCARECROW, 1, slot = slot).failure) return
        farming.store(player, patch, state.copy(scarecrow = true))
        publish(FarmingScarecrowPlacedEvent(player, patch))
        mes("You place the scarecrow in the flower patch.")
    }

    // UNVERIFIED: removal timing and success, missing-spade and full-inventory messages (wiki description)
    fun ProtectedAccess.remove(patch: PatchDef) {
        val state = farming.state(player, patch)
        if (!state.scarecrow) return
        if (SPADE !in inv) return mes("You need a spade to do that.")
        if (invAdd(inv, SCARECROW, 1, strict = true).failure) {
            return mes("You don't have enough inventory space to remove the scarecrow.")
        }
        farming.store(player, patch, state.copy(scarecrow = false))
        mes("You remove the scarecrow from the flower patch.")
    }

    companion object {
        const val SCARECROW = "obj.scarecrow_complete"

        private val ART_BY_WEEDS = listOf(
            listOf("loc.farming_scarecrow_weeds_3", "loc.farming_scarecrow_weeds_3_mory"),
            listOf("loc.farming_scarecrow_weeds_2", "loc.farming_scarecrow_weeds_2_mory"),
            listOf("loc.farming_scarecrow_weeds_1", "loc.farming_scarecrow_weeds_1_mory"),
            listOf("loc.farming_scarecrow"),
        )

        internal fun resolveArt(loc: String): IntArray {
            val transforms = checkNotNull(ServerCacheManager.getObject(loc)?.transforms) {
                "Missing flower patch transforms for $loc"
            }
            return IntArray(ART_BY_WEEDS.size) { weeds ->
                val children = ART_BY_WEEDS[weeds]
                val ids = children.map { it.asRSCM(RSCMType.LOC) }
                val index = transforms.indexOfFirst { it in ids }
                check(index >= 0 && index == transforms.indexOfLast { it in ids }) {
                    "$loc must have exactly one transform for $children"
                }
                index
            }
        }
    }
}
