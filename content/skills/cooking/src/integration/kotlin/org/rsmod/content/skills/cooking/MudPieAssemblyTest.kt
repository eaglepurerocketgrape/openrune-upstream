package org.rsmod.content.skills.cooking

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.player.interact.HeldUInteractions
import org.rsmod.api.player.interact.LocUInteractions
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class MudPieAssemblyTest {
    @Test
    fun GameTestState.`a full pack makes a raw mud pie, keeps both buckets and cooks it on a range`() =
        runInjectedGameTest(Dependencies::class, null, PieAssemblyEvents::class, CookingEvents::class) { deps ->
            prepare(level = 99)

            use(COMPOST, SHELL, deps.heldUses)
            assertPack(COMPOST_PIE to 1, EMPTY to 1, WATER to 1, CLAY to 1, FILLER to 24)

            use(COMPOST_PIE, WATER, deps.heldUses)
            assertPack(WATER_PIE to 1, EMPTY to 2, CLAY to 1, FILLER to 24)

            use(CLAY, WATER_PIE, deps.heldUses)
            assertPack(RAW_PIE to 1, EMPTY to 2, FILLER to 24)

            val range = placeMapLoc(CoordGrid(0, 50, 50, 34, 31), "loc.range")
            val raw = checkNotNull(ServerCacheManager.getItem(id(RAW_PIE)))
            player.withProtectedAccess {
                deps.locUses.interactOp(
                    this, range, range, checkNotNull(ServerCacheManager.getObject(range.id)), raw, inv, slotOf(RAW_PIE),
                )
            }
            assertPack("obj.mud_pie" to 1, EMPTY to 2, FILLER to 24)
        }

    @Test
    fun GameTestState.`a cook below the mud pie level keeps every ingredient`() =
        runInjectedGameTest(Dependencies::class, null, PieAssemblyEvents::class) { deps ->
            prepare(level = 28)
            use(SHELL, COMPOST, deps.heldUses)
            assertPack(SHELL to 1, COMPOST to 1, WATER to 1, CLAY to 1, FILLER to 24)

            player.setCurrentLevel(COOKING, 29)
            use(SHELL, COMPOST, deps.heldUses)
            assertPack(COMPOST_PIE to 1, EMPTY to 1, WATER to 1, CLAY to 1, FILLER to 24)
        }

    private fun GameTestScope.prepare(level: Int) {
        player.setBaseLevel(COOKING, level)
        player.setCurrentLevel(COOKING, level)
        player.fillInv(InvObj(FILLER))
        listOf(SHELL, COMPOST, WATER, CLAY).forEachIndexed { slot, item -> player.inv[slot] = InvObj(item) }
    }

    private fun GameTestScope.use(selected: String, target: String, heldUses: HeldUInteractions) {
        val selectedType = checkNotNull(ServerCacheManager.getItem(id(selected)))
        val targetType = checkNotNull(ServerCacheManager.getItem(id(target)))
        player.withProtectedAccess {
            heldUses.interact(this, inv, selectedType, slotOf(selected), targetType, slotOf(target))
        }
    }

    private fun GameTestScope.slotOf(item: String): Int =
        player.inv.indices.first { player.inv[it]?.id == id(item) }

    private fun GameTestScope.assertPack(vararg expected: Pair<String, Int>) {
        val actual = player.inv.objs.filterNotNull().groupingBy { it.id }.fold(0) { total, obj -> total + obj.count }
        assertEquals(expected.associate { (item, count) -> id(item) to count }, actual)
    }

    private fun id(item: String): Int = item.asRSCM(RSCMType.OBJ)

    class Dependencies @Inject constructor(
        val heldUses: HeldUInteractions,
        val locUses: LocUInteractions,
    )

    private companion object {
        const val COOKING = "stat.cooking"
        const val SHELL = "obj.pie_shell"
        const val COMPOST = "obj.bucket_compost"
        const val WATER = "obj.bucket_water"
        const val CLAY = "obj.clay"
        const val EMPTY = "obj.bucket_empty"
        const val FILLER = "obj.spade"
        const val COMPOST_PIE = "obj.unfinished_mud_pie_1"
        const val WATER_PIE = "obj.unfinished_mud_pie_2"
        const val RAW_PIE = "obj.uncooked_mud_pie"
    }
}
