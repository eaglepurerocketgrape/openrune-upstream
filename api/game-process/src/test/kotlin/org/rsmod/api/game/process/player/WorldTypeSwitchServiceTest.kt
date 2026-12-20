package org.rsmod.api.game.process.player

import dev.openrune.ServerCacheManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.account.AccountManager
import org.rsmod.api.account.loader.request.AccountLoadAuth
import org.rsmod.api.account.loader.request.AccountLoadCallback
import org.rsmod.api.account.loader.request.AccountLoadResponse
import org.rsmod.api.account.saver.request.AccountSaveCallback
import org.rsmod.api.account.saver.request.AccountSaveResponse
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.registry.account.AccountRegistry
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Player
import org.rsmod.game.world.WorldType
import org.rsmod.map.CoordGrid

@ResourceLock("ServerCacheManager")
class WorldTypeSwitchServiceTest {
    @Test
    fun `cannot switch saves from inside an instance`() {
        val f = Fixture()
        f.enterInstance()

        assertTrue(f.switch() is WorldTypeSwitchService.Result.Busy)

        verify(exactly = 0) { f.accounts.save(f.player, any()) }
        assertFalse(f.service.isSwitching(f.player))
    }

    @Test
    fun `entering an instance after the target loads preserves the source save`() {
        val f = Fixture()
        val saved = slot<AccountSaveCallback>()
        val loaded = slot<AccountLoadCallback>()
        every { f.accounts.save(f.player, capture(saved)) } returns Unit
        every { f.accounts.loadWorldTypeSwitch(f.player.username, TARGET, capture(loaded)) } returns
            true
        assertEquals(WorldTypeSwitchService.Result.Started, f.switch())
        saved.captured(AccountSaveResponse.Success(f.player))
        val response =
            AccountLoadResponse.Ok.LoadAccount(AccountLoadAuth.UnknownDevice, mockk(), emptyList(), TARGET)
        loaded.captured(response)
        f.enterInstance()

        f.registry.handleLogins()

        assertEquals(WorldType.MAIN, f.player.worldType)
        assertEquals(1, f.player.vars[IN_INSTANCE])
        assertFalse(f.player.forceDisconnect)
        assertFalse(f.service.isSwitching(f.player))
    }

    private class Fixture {
        val player =
            Player().apply {
                characterId = 1
                username = "switch_test"
                worldType = WorldType.MAIN
                coords = CoordGrid(2438, 5168, 0)
                currentMapClock = 100
            }
        val accounts = mockk<AccountManager>()
        private val events = EventBus()
        val registry = AccountRegistry(events, mockk(), accounts)
        val service = WorldTypeSwitchService(accounts, registry, events, mockk(), mockk())

        fun switch() = service.switch(player, TARGET, listOf(WorldType.MAIN, TARGET))

        fun enterInstance() = VarPlayerIntMapSetter.set(player, IN_INSTANCE, 1)
    }

    private companion object {
        const val IN_INSTANCE = "varbit.player_in_instance"
        val TARGET = WorldType.GRIDMASTER

        @JvmStatic
        @BeforeAll
        fun cache() {
            ServerCacheManager.init(240).close()
        }
    }
}
