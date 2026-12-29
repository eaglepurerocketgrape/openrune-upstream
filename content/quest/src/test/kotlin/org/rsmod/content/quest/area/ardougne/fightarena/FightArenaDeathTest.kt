package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathDrops
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathHandlingResolver
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.plugin.UimPlayerDeathHook
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.market.MarketPrices
import org.rsmod.api.player.hook.GroundItemDropResolver
import org.rsmod.api.player.ironman.PlayerGamemode
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.registry.obj.ObjRegistry
import org.rsmod.api.registry.zone.ZoneUpdateMap
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.server.config.GameplayConfig
import org.rsmod.api.server.config.GravestonesYaml
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory
import org.rsmod.map.CoordGrid

@OptIn(InternalApi::class)
@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class FightArenaDeathTest {
    @Test
    fun `arena deaths resolve a surface grave before the ordinary instance hook`() {
        val context = context()
        val arena = mockk<ArenaSite> { every { isInside(context.player) } returns true }
        val standard = mockk<PlayerDeathHook> {
            every { priority } returns 0
        }
        val handling =
            PlayerDeathHandlingResolver(setOf(standard, FightArenaDeathHook(arena)), emptySet())
                .resolve(context)
        assertEquals(FightArenaPlaces.ARENA_EXIT, handling.grave?.coords)
        assertEquals(3, handling.keepCount)
        every { arena.isInside(context.player) } returns false
        assertNull(FightArenaDeathHook(arena).handleDeath(context))
    }

    @Test
    fun `ultimate ironmen keep nothing on an arena death after a recent player hit`() {
        val context = context(uim = true).copy(recentPvpDamage = true)

        val handling = resolve(context)

        assertEquals(0, handling.keepCount)
        assertEquals(FightArenaPlaces.ARENA_EXIT, handling.dropCoords)
    }

    @Test
    fun `arena deaths conserve carried and worn items outside the disposable region`() {
        for (uim in listOf(false, true)) {
            val context = context(uim)
            val player = context.player
            VarPlayerIntMapSetter.set(player, "varbit.fight_arena_progress", 9)
            val gear = listOf("obj.rune_scimitar", "obj.rune_platebody", "obj.adamant_platelegs")
            val carried = listOf("obj.bronze_dagger", "obj.lobster", "obj.logs")
            gear.forEachIndexed { slot, type -> player.worn[slot] = InvObj(type, 1) }
            carried.forEachIndexed { slot, type -> player.inv[slot] = InvObj(type, 1) }
            val arena = mockk<ArenaSite> { every { isInside(player) } returns true }
            val handling = resolve(context, arena)
            val clock = MapClock(100)
            val objs = ObjRepository(clock, ObjRegistry(ZoneUpdateMap()))
            val market = mockk<MarketPrices>()
            every { market[any()] } returns null
            val drops = PlayerDeathDrops(
                clock,
                objs,
                    market,
                GroundItemDropResolver(emptySet()),
                emptySet(),
                mockk { every { gameplay } returns GameplayConfig(gravestones = GravestonesYaml(enabled = false)) },
            )
            val selected = drops.selectDrops(player, context, handling)
            drops.applyDrops(player, selected, handling, context.coords)
            val kept = player.inv.objs.filterNotNull() + player.worn.objs.filterNotNull()
            val outside = objs.findAll(FightArenaPlaces.ARENA_EXIT).toList()
            val all = kept.map { it.id } + outside.map { it.type }
            assertEquals((gear + carried).map { it.asRSCM() }.sorted(), all.sorted())
            assertEquals(if (uim) 0 else 3, kept.size)
            assertTrue(outside.all { it.isOriginalOwner(player) && it.neverBecomesPublic == uim })
            assertEquals(0, objs.findAll(context.coords).count())
            assertEquals(9, player.vars["varp.arenaquest"])
        }
    }

    private fun resolve(
        context: PlayerDeathContext,
        arena: ArenaSite = mockk { every { isInside(context.player) } returns true },
    ): PlayerDeathHandling {
        val instances = mockk<InstanceManager> {
            every { exitFor(context.player) } returns FightArenaPlaces.ARENA_EXIT
        }
        val hooks = setOf(UimPlayerDeathHook(instances), FightArenaDeathHook(arena))
        return PlayerDeathHandlingResolver(hooks, emptySet()).resolve(context)
    }

    private fun context(uim: Boolean = false): PlayerDeathContext {
        val player = Player().apply {
            client = mockk(relaxed = true)
            uuid = 950L
            observerUUID = 950L
            inv = Inventory.create("inv.inv")
            worn = Inventory.create("inv.worn")
        }
        return PlayerDeathContext(
            player = player,
            coords = CoordGrid(10245, 70, 0),
            inWilderness = false,
            wildernessLevel = -1,
            inRevenantCaves = false,
            inInstance = true,
            isSkulled = false,
            hasProtectItem = false,
            recentPvpDamage = false,
            gamemode = if (uim) PlayerGamemode.ULTIMATE_IRONMAN else 0,
            killer = null,
        )
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun loadCache() {
            ServerCacheManager.init(243).close()
        }
    }
}
