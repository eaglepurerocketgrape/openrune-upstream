package org.rsmod.content.areas.wilderness

import dev.openrune.ServerCacheManager
import dev.openrune.cache.MAPS
import dev.openrune.map.area.MapAreaDecoder
import dev.openrune.map.area.MapAreaDefinitions
import dev.openrune.map.util.InlineByteBuf
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.types.ItemServerType
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.death.PlayerDeath
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathDrops
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathHandlingResolver
import org.rsmod.api.death.PlayerRespawnPoint
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.death.preparePvpDeath
import org.rsmod.api.market.MarketPrices
import org.rsmod.api.player.hook.GroundItemDropResolver
import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.registry.region.RegionRegistry
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.server.config.GameplayConfig
import org.rsmod.api.server.config.GravestonesYaml
import org.rsmod.api.server.config.ServerConfig
import org.rsmod.game.MapClock
import org.rsmod.game.area.AreaIndex
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory
import org.rsmod.game.obj.Obj
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareKey

@OptIn(InternalApi::class)
@ResourceLock("ServerCacheManager")
class RevenantCaveDeathTest {
    private var Player.insideWilderness by boolVarBit("varbit.inside_wilderness")

    @Test
    fun `a level 31 Revenant Caves PvP death converts an unprotected cape to coins`() {
        val configFile = File("game.yml").takeIf(File::isFile) ?: File("game.example.yml")
        val revision = configFile.useLines { lines ->
            lines.first { it.startsWith("revision:") }.substringAfter(':').trim().substringBefore('.').toInt()
        }
        val tile = CoordGrid(3248, 10160, 0)
        val index = AreaIndex()
        val surfaceWilderness = MapSquareKey.fromAbsolute(3200, 3800)
        val cache = ServerCacheManager.init(revision)
        try {
            for (square in listOf(surfaceWilderness, MapSquareKey.from(tile))) {
                val packedAreas = checkNotNull(cache.data(MAPS, square.id, 7))
                MapAreaDefinitions.putAreas(index, square, MapAreaDecoder.decode(InlineByteBuf(packedAreas)))
            }
        } finally {
            cache.close()
        }
        val areas = AreaChecker(mockk<RegionRegistry>(), index)
        val killer = Player().apply {
            uuid = 101L
            observerUUID = uuid
        }
        val victim = Player().apply {
            uuid = 102L
            observerUUID = uuid
            client = mockk(relaxed = true)
            coords = tile
            inv = Inventory("inv.inv", 28)
            worn = Inventory("inv.worn", 14)
            repeat(4) { inv[it] = InvObj("obj.infernal_cape", 1) }
            insideWilderness = true
            preparePvpDeath(killer)
        }
        val clock = MapClock()
        val ground = mutableListOf<Obj>()
        val objects = mockk<ObjRepository>()
        every { objects.add(capture(ground), any(), any()) } returns true
        val market = mockk<MarketPrices>()
        every { market[any<ItemServerType>()] } returns 100
        val config = mockk<ServerConfig>()
        every { config.gameplay } returns GameplayConfig(gravestones = GravestonesYaml(enabled = false))
        val drops = spyk(
            PlayerDeathDrops(clock, objects, market, GroundItemDropResolver(emptySet()), emptySet(), config),
        )
        val death = PlayerDeath(
            clock, drops, PlayerDeathHandlingResolver(setOf(WildernessDeathHook())),
            emptySet(), emptySet(), emptySet(), PlayerRespawnPoint(emptySet()), emptySet(), areas, mockk(),
        )

        val handle = PlayerDeath::class.java.declaredMethods.single { it.name.startsWith("handleDeathDrops") }
        handle.isAccessible = true
        handle.invoke(death, victim, tile.packed)

        val context = slot<PlayerDeathContext>()
        val handling = slot<PlayerDeathHandling>()
        verify(exactly = 1) { drops.selectDrops(victim, capture(context), capture(handling)) }
        assertEquals(31, context.captured.wildernessLevel)
        assertEquals(UntradeableHandling.COINS, handling.captured.untradeableHandling)
        assertSame(killer, handling.captured.dropReceiver)
        assertEquals(3, victim.inv.count("obj.infernal_cape"))
        assertTrue(ground.none { it.type == "obj.infernal_cape".asRSCM() })
        val coins = ground.single { it.type == "obj.coins".asRSCM() }
        assertEquals(100, coins.count)
        assertTrue(coins.isVisibleTo(killer))
        assertFalse(coins.isVisibleTo(victim))
    }
}
