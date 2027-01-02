package org.rsmod.content.quest.area.portsarim.piratestreasure

import com.google.inject.AbstractModule
import com.google.inject.multibindings.Multibinder
import net.rsprot.protocol.game.outgoing.misc.client.HintArrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.death.NpcDeathDropHook
import org.rsmod.api.death.NpcDeathKillHook
import org.rsmod.api.death.plugin.NpcDeathScript
import org.rsmod.api.hit.plugin.NpcHitScript
import org.rsmod.api.player.output.MiscOutput
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.capture.CaptureClient
import org.rsmod.game.hit.HitType
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
class PiratesTreasureGardenerTest {
    @Test
    fun GameTestState.`the gardener clears the owner's arrow when his lifetime ends`() =
        runInjectedGameTest(PiratesTreasureDig::class, null, PiratesTreasureDig::class) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()
            assertEquals(
                listOf(
                    HintArrow(HintArrow.ResetHintArrow),
                    HintArrow(HintArrow.NpcHintArrow(gardener.slotId)),
                ),
                client.filterIsInstance<HintArrow>(),
            )

            repeat(499) {
                advance()
                assertTrue(client.hasNone<HintArrow>())
            }
            assertTrue(gardener.isSlotAssigned)

            advance()
            assertFalse(gardener.isSlotAssigned)
            assertEquals(HintArrow(HintArrow.ResetHintArrow), client.single<HintArrow>())
        }

    @Test
    fun GameTestState.`an arrow set after the gardener's survives his expiry`() =
        runInjectedGameTest(PiratesTreasureDig::class, null, PiratesTreasureDig::class) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()

            advance(499)
            MiscOutput.hintArrowNpc(player, gardener.slotId + 1)
            advance()

            assertFalse(gardener.isSlotAssigned)
            assertTrue(client.hasNone<HintArrow>())
        }

    @Test
    fun GameTestState.`leaving the leash resets the gardener's arrow once`() =
        runInjectedGameTest(PiratesTreasureDig::class, null, PiratesTreasureDig::class) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()
            advance()

            player.placeAt(digSpot.translateX(-30))
            val arrows = buildList {
                repeat(10) {
                    advance()
                    addAll(client.filterIsInstance<HintArrow>())
                }
            }

            assertFalse(gardener.isSlotAssigned)
            assertEquals(listOf(HintArrow(HintArrow.ResetHintArrow)), arrows)
        }

    @Test
    fun GameTestState.`killing the gardener sends no arrow packet`() =
        runInjectedGameTest(
            PiratesTreasureDig::class,
            DeathHooks(),
            PiratesTreasureDig::class,
            NpcHitScript::class,
            NpcDeathScript::class,
        ) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.observerUUID = 1L
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()
            advance()

            gardener.queueHit(player, 1, HitType.Melee, gardener.hitpoints)
            val arrows = buildList {
                repeat(20) {
                    advance()
                    addAll(client.filterIsInstance<HintArrow>())
                }
            }

            assertFalse(gardener.isSlotAssigned)
            assertTrue(arrows.isEmpty())
        }

    @Test
    fun GameTestState.`leaving the leash after a lethal hit resets the arrow once`() =
        runInjectedGameTest(
            PiratesTreasureDig::class,
            DeathHooks(),
            PiratesTreasureDig::class,
            NpcHitScript::class,
            NpcDeathScript::class,
        ) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.observerUUID = 1L
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()
            advance()

            gardener.queueHit(player, 1, HitType.Melee, gardener.hitpoints)
            advanceUntil({ gardener.killingHit != null })
            assertTrue(gardener.isSlotAssigned)

            player.placeAt(digSpot.translateX(-30))
            val arrows = buildList {
                repeat(20) {
                    advance()
                    addAll(client.filterIsInstance<HintArrow>())
                }
            }

            assertFalse(gardener.isSlotAssigned)
            assertEquals(listOf(HintArrow(HintArrow.ResetHintArrow)), arrows)
        }

    @Test
    fun GameTestState.`a lifetime that ends during the death resets the arrow once`() =
        runInjectedGameTest(
            PiratesTreasureDig::class,
            DeathHooks(),
            PiratesTreasureDig::class,
            NpcHitScript::class,
            NpcDeathScript::class,
        ) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.observerUUID = 1L
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()

            advance(498)
            gardener.queueHit(player, 1, HitType.Melee, gardener.hitpoints)
            val arrows = buildList {
                repeat(20) {
                    advance()
                    addAll(client.filterIsInstance<HintArrow>())
                }
            }

            assertFalse(gardener.isSlotAssigned)
            assertEquals(listOf(HintArrow(HintArrow.ResetHintArrow)), arrows)
        }

    @Test
    fun GameTestState.`the gardener is removed while his owner is logged out`() =
        runInjectedGameTest(PiratesTreasureDig::class, null, PiratesTreasureDig::class) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()
            advance()

            val uuid = player.uuid
            val slot = player.slotId
            unregisterPlayer(player)
            advance(5)
            assertFalse(gardener.isSlotAssigned)

            val relogged = registerPlayer(digSpot, slot = slot, uuid = uuid)
            val relog = relogged.client as CaptureClient
            advance()
            assertTrue(relog.filterIsInstance<HintArrow>().isEmpty())
        }

    @Test
    fun GameTestState.`a same-tick relog gets no arrow packet from the old gardener`() =
        runInjectedGameTest(PiratesTreasureDig::class, null, PiratesTreasureDig::class) { questDig ->
            val digSpot = CoordGrid(2999, 3383, 0)
            player.placeAt(digSpot)
            player.withProtectedAccess { with(questDig) { beforeDig() } }
            val gardener =
                npcRepo.findAll(digSpot.translateX(PiratesTreasureDig.SPAWN_OFFSET_X)).single()
            advance()

            val uuid = player.uuid
            val slot = player.slotId
            unregisterPlayer(player)
            // Same uid as before, so the gardener's owner resolves to the new session.
            val relogged = registerPlayer(digSpot.translateX(-30), slot = slot, uuid = uuid)
            val relog = relogged.client as CaptureClient
            val arrows = buildList {
                repeat(5) {
                    advance()
                    addAll(relog.filterIsInstance<HintArrow>())
                }
            }

            assertFalse(gardener.isSlotAssigned)
            assertTrue(arrows.isEmpty())
        }

    private class DeathHooks : AbstractModule() {
        override fun configure() {
            Multibinder.newSetBinder(binder(), NpcDeathDropHook::class.java)
            Multibinder.newSetBinder(binder(), NpcDeathKillHook::class.java)
        }
    }
}
