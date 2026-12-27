package org.rsmod.content.raids.toa.integration

import com.google.inject.AbstractModule
import com.google.inject.TypeLiteral
import com.google.inject.multibindings.Multibinder
import io.mockk.mockk
import jakarta.inject.Inject
import net.rsprot.protocol.api.NetworkService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.death.PlayerDeathDrops
import org.rsmod.api.npc.hit.processor.StandardNpcHitProcessor
import org.rsmod.api.script.onNpcQueueWithArgs
import org.rsmod.api.testing.GameTestState
import org.rsmod.content.other.consumables.potion.toa.ToaPotionEffect
import org.rsmod.content.other.gravestones.RetrievalService
import org.rsmod.content.raids.toa.party.ToaLobbyParty
import org.rsmod.content.raids.toa.party.ToaPartySettings
import org.rsmod.content.raids.toa.raid.ToaRaid
import org.rsmod.content.raids.toa.raid.ToaRaidDeps
import org.rsmod.content.raids.toa.raid.ToaRoom
import org.rsmod.content.raids.toa.raid.encounter.ToaRoomScript
import org.rsmod.content.raids.toa.raid.encounter.wardens.WardenBoss
import org.rsmod.content.raids.toa.raid.encounter.wardens.WardenCore
import org.rsmod.content.raids.toa.raid.encounter.wardens.WardensEncounter
import org.rsmod.content.raids.toa.raid.encounter.wardens.WardensScript
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.hit.HitType
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

@ResourceLock("ServerCacheManager")
class WardenCoreTest {
    @Test
    fun GameTestState.`lethal core hit on the last exposed tick defeats the Warden`() =
        runInjectedGameTest(
            ToaRaidDeps::class,
            FixtureModule(),
            ToaRoomScript::class,
            WardenBoss::class,
            WardensScript::class,
            HitScript::class,
        ) { deps ->
            val raid = ToaRaid(ToaLobbyParty(player, mapClock.cycle), ToaPartySettings(), deps)
            try {
                val room = raid.advanceTo(ToaRoom.WARDENS_FIRST_ROOM) as WardensEncounter
                room.start()
                val obelisk = checkNotNull(room.obelisk)
                obelisk.queueHit(player, delay = 1, HitType.Ranged, damage = obelisk.hitpoints)
                advance(ticks = 23)

                val god = checkNotNull(room.activeGod)
                val warden = checkNotNull(room.activeWarden)
                warden.queueHit(player, delay = 1, god.phaseTwoStyle, damage = warden.hitpoints)
                advanceUntil({ room.core.state == WardenCore.State.DOWN }, timeoutTicks = 8)
                advance(ticks = 22)
                val coreTile = checkNotNull(room.core.coreTile)
                val core = npcRepo.findAll(coreTile).single { it.type.gameval == god.core }
                room.core.setRealFraction(0.01)
                core.queueHit(player, delay = 1, HitType.Melee, damage = (warden.hitpoints + 4) / 5)

                advance()
                assertEquals(0, warden.hitpoints)
                assertEquals(WardenCore.State.DOWN, room.core.state)
                assertTrue("queue.hit" in warden.queueList)

                advance()
                assertEquals(WardenCore.State.DEFEATED, room.core.state)
                assertEquals(god.other, raid.wardensRestored)
                assertFalse(core.isSlotAssigned)
            } finally {
                raid.destroyAll()
            }
        }

    private class FixtureModule : AbstractModule() {
        override fun configure() {
            bind(object : TypeLiteral<NetworkService<Player>>() {}).toInstance(mockk())
            bind(PlayerDeathDrops::class.java).toInstance(mockk())
            bind(ToaPotionEffect::class.java).toInstance(mockk())
            Multibinder.newSetBinder(binder(), RetrievalService::class.java)
        }
    }

    class HitScript @Inject constructor(players: PlayerList, events: EventBus) : PluginScript() {
        private val processor = StandardNpcHitProcessor(players, events, emptySet(), emptySet())

        @OptIn(InternalApi::class)
        override fun ScriptContext.startup() {
            onNpcQueueWithArgs("queue.hit") { processQueuedHit(it.args, processor) }
        }
    }
}
