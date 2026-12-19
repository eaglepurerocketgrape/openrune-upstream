package org.rsmod.content.quest.mudfoot

import dev.openrune.ServerCacheManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.player.cinematic.Cinematic
import org.rsmod.api.player.dialogue.align.TextAlignment
import org.rsmod.api.player.hook.PlayerTeleportValidator
import org.rsmod.api.player.interact.NpcInteractions
import org.rsmod.api.player.protect.ProtectedAccessContextFactory
import org.rsmod.api.player.protect.ProtectedAccessLauncher
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.registry.controller.ControllerRegistry
import org.rsmod.api.registry.loc.LocRegistryNormal
import org.rsmod.api.registry.npc.NpcRegistry
import org.rsmod.api.registry.obj.ObjRegistry
import org.rsmod.api.registry.region.RegionRegistry
import org.rsmod.api.registry.zone.ZonePlayerActivityBitSet
import org.rsmod.api.registry.zone.ZoneUpdateMap
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.repo.region.RegionRepository
import org.rsmod.api.repo.world.WorldRepository
import org.rsmod.content.other.pets.ExternalFollowerForms
import org.rsmod.content.other.pets.PetFollowers
import org.rsmod.content.other.pets.cats.Cats
import org.rsmod.content.quest.manager.ItemRewardDisplay
import org.rsmod.content.quest.manager.Quest
import org.rsmod.content.quest.manager.QuestReward
import org.rsmod.events.EventBus
import org.rsmod.game.MapClock
import org.rsmod.game.area.AreaIndex
import org.rsmod.game.entity.ControllerList
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.NpcList
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.entity.util.EntityFaceAngle
import org.rsmod.game.map.LocZoneStorage
import org.rsmod.game.region.RegionListLarge
import org.rsmod.game.region.RegionListSmall
import org.rsmod.game.region.RegionListWorldEntity
import org.rsmod.game.seq.EntitySeq
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class MudfootFollowerTest {
    @Test
    fun `a pet put down during a fight remains the follower after victory`() {
        val f = Fixture()
        f.startFight()
        val pet = f.spawnPet()

        f.winFight()

        assertEquals(MudfootVis.WOODS, f.player.mudfootVis)
        f.assertSamePet(pet)
    }

    @Test
    fun `Mudfoot returns after victory when the follower slot is free`() {
        val f = Fixture()
        f.startFight()

        f.winFight()

        assertEquals(MudfootVis.FOLLOWING, f.player.mudfootVis)
        assertTrue(checkNotNull(f.pets.follower(f.player)).isType("npc.mba_mudfoot_follower_spear"))
    }

    @Test
    fun `interrupting the store scene does not replace the active pet`() {
        val f = Fixture()
        f.startStoreScene()
        val pet = f.spawnPet()

        f.player.cancelActiveCoroutine()

        assertEquals(STORE_RETURN, f.player.coords)
        assertEquals(MudfootVis.GOBLIN_HOUSE, f.player.mudfootVis)
        f.assertSamePet(pet)
    }

    @Test
    fun `logging out during the store scene does not replace the saved pet`() {
        val f = Fixture()
        f.startStoreScene()
        f.spawnPet()
        f.player.loggingOut = true
        f.pets.onLogout(f.player)

        f.player.cancelActiveCoroutine()
        restoreMudfootLogin(f.player)
        f.player.loggingOut = false
        f.pets.onPostTick(f.player)

        assertEquals(STORE_RETURN, f.player.coords)
        assertEquals(MudfootVis.GOBLIN_HOUSE, f.player.mudfootVis)
        assertTrue(checkNotNull(f.pets.follower(f.player)).isType(f.petForm.npc))
        assertEquals(f.petForm.objId, f.player.vars["varp.follower_obj"])
    }

    @OptIn(InternalApi::class)
    private class Fixture {
        private val fight = MudfootFight.Mage
        private val npcs = NpcList()
        private val clock = MapClock(100)
        private val collision = CollisionFlagMap()
        private val events = EventBus()
        private val updates = ZoneUpdateMap()
        private val storage = LocZoneStorage()
        private val npcRegistry = NpcRegistry(npcs, collision, events)
        private val npcRepo = NpcRepository(clock, npcRegistry, npcs)
        private val regions = RegionRegistry(
            RegionListSmall(), RegionListLarge(), RegionListWorldEntity(),
            LocRegistryNormal(updates, collision, storage), collision, storage, npcRegistry,
            ControllerRegistry(clock, ControllerList()), ZonePlayerActivityBitSet(),
        )
        private val regionRepo = RegionRepository(regions)
        private val context = ProtectedAccessContextFactory.empty().copy(
            getEventBus = { events },
            getCollision = { collision },
            getAlignment = { TextAlignment() },
            getTeleportValidator = { PlayerTeleportValidator(emptySet()) },
            getAreaChecker = { AreaChecker(regions, AreaIndex()) },
        )
        private val launcher = ProtectedAccessLauncher(
            mockk<ProtectedAccessContextFactory> { every { create() } returns context },
        )
        private val forms = ExternalFollowerForms()
        val pets = PetFollowers(npcRepo, npcs, clock, collision, forms)
        private val follower = MudfootFollower(pets, forms)
        private val quest = Quest(
            id = 0, key = "quest_mudfootsbigadventure", rowID = 0, displayName = "Mudfoot's Big Adventure",
            mapElement = null, startCoord = null, maxSteps = MudfootStage.COMPLETE, questPoints = 1,
            questVarp = "varp.mba_primary", rewards = QuestReward(),
            itemDisplay = ItemRewardDisplay("obj.iron_scimitar"), questVarbit = "varbit.mba",
        )
        private val encounters = MudfootEncounters(
            regionRepo, npcRepo, ObjRepository(clock, ObjRegistry(updates)), WorldRepository(updates),
            follower, launcher, NpcInteractions(events), AiPlayerInteractions(events, PlayerList()),
            mockk(), mockk(), mockk(), mockk(), clock, collision,
        ).also { it.quest = quest }
        private val store = MudfootStoreCutscene(regionRepo, npcRepo, follower, mockk()).also { it.quest = quest }
        val petForm = Cats.all.first { it.isKitten }.form
        val player = Player().apply {
            client = mockk(relaxed = true)
            uuid = 456L
            observerUUID = uuid
            slotId = 1
            assignUid()
            coords = fight.playerTile
            currentMapClock = 100
            processedMapClock = 100
            pendingSequence = EntitySeq.NULL
            pendingFaceAngle = EntityFaceAngle.NULL
        }

        fun startFight() {
            allocateZone(fight.playerTile)
            allocateZone(fight.outlawTile)
            allocateZone(fight.mudfootTile)
            VarPlayerIntMapSetter.set(player, "varbit.mba", MudfootStage.MAGE_BRIEFED)
            follower.start(player, spear = true)
            assertTrue(launcher.launch(player) { with(encounters) { startFight(fight) } })
            advanceUntil { player.activeCoroutine?.isSuspended != true }
            assertTrue(encounters.inFight(player))
            assertTrue(player.coords != fight.playerTile)
        }

        fun winFight() {
            npcs.single { it.isType(fight.outlawType) }.hitpoints = 0
            encounters.tick(npcs.single { it.isType(fight.mudfootType) })
            advanceUntil { player.coords == fight.playerTile }
            assertEquals(MudfootStage.MAGE_DEAD, player.mudfootStage)
        }

        fun startStoreScene() {
            allocateZone(STORE_RETURN)
            allocateZone(MudfootAreas.GENERAL_STORE.anchor)
            player.coords = STORE_RETURN
            Cinematic.openTopLevelTabs(player, events)
            VarPlayerIntMapSetter.set(player, "varbit.mba", MudfootStage.SIDEKICK)
            follower.start(player, spear = false)
            assertTrue(launcher.launch(player) { with(store) { play() } })
            advanceUntil { player.coords != STORE_RETURN }
            assertEquals(STORE_RETURN.packed, player.mudfootReturnTile)
        }

        fun spawnPet(): Npc {
            pets.spawn(player, petForm)
            return checkNotNull(pets.follower(player))
        }

        fun assertSamePet(pet: Npc) {
            assertEquals(petForm.objId, player.vars["varp.follower_obj"])
            assertEquals(pet.uid.packed, player.vars["varp.follower_npc"])
            assertSame(pet, pets.follower(player))
        }

        private fun allocateZone(tile: CoordGrid) {
            collision.allocateIfAbsent(tile.x, tile.z, tile.level)
        }

        private fun advanceUntil(reached: () -> Boolean) {
            repeat(20) {
                if (reached()) return
                player.currentMapClock++
                player.processedMapClock = player.currentMapClock
                player.activeCoroutine?.advance()
            }
            error("Mudfoot's scene did not reach the expected state.")
        }
    }

    companion object {
        private val STORE_RETURN = CoordGrid(3218, 3238)

        @JvmStatic
        @BeforeAll
        fun cache() {
            ServerCacheManager.init(240).close()
        }
    }
}
