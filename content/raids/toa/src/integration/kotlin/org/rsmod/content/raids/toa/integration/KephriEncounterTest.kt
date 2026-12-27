package org.rsmod.content.raids.toa.integration

import com.google.inject.AbstractModule
import com.google.inject.TypeLiteral
import com.google.inject.multibindings.Multibinder
import io.mockk.mockk
import jakarta.inject.Inject
import net.rsprot.protocol.api.NetworkService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.bosses.runtime.encounter
import org.rsmod.api.death.PlayerDeathDrops
import org.rsmod.api.npc.hit.processor.StandardNpcHitProcessor
import org.rsmod.api.npc.hit.queueHit
import org.rsmod.api.script.onNpcQueueWithArgs
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.other.consumables.potion.toa.ToaPotionEffect
import org.rsmod.content.other.gravestones.RetrievalService
import org.rsmod.content.raids.toa.party.ToaLobbyParty
import org.rsmod.content.raids.toa.party.ToaPartySettings
import org.rsmod.content.raids.toa.raid.ToaRaid
import org.rsmod.content.raids.toa.raid.ToaRaidDeps
import org.rsmod.content.raids.toa.raid.ToaRoom
import org.rsmod.content.raids.toa.raid.encounter.ToaRoomScript
import org.rsmod.content.raids.toa.raid.encounter.ToaStage
import org.rsmod.content.raids.toa.raid.encounter.scabaras.kephri.KephriBoss
import org.rsmod.content.raids.toa.raid.encounter.scabaras.kephri.KephriEncounter
import org.rsmod.content.raids.toa.raid.encounter.scabaras.kephri.KephriHitpointsFloor
import org.rsmod.content.raids.toa.raid.encounter.scabaras.kephri.KephriPhases
import org.rsmod.content.raids.toa.raid.encounter.scabaras.kephri.KephriScript
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.hit.HitType
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class KephriEncounterTest {
    @Test
    fun GameTestState.`two queued hits break the first shield without killing Kephri`() =
        withKephri { room, boss ->
            boss.queueHit(player, delay = 1, HitType.Ranged, damage = 25)
            boss.queueHit(player, delay = 2, HitType.Ranged, damage = 25)
            boss.queueHit(player, delay = 3, HitType.Ranged, damage = 25)
            val fight = room.raid.deps.bossDeps.encounter(boss)

            advance(ticks = 1)
            assertEquals(15, boss.hitpoints)
            assertEquals(KephriPhases.OPENING, fight.currentPhaseName)

            advance(ticks = 1)
            assertEquals(1, boss.hitpoints)
            assertEquals(KephriPhases.STUN_1, fight.currentPhaseName)
            assertEquals(ToaStage.STARTED, room.stage)
            assertFalse("queue.death" in boss.queueList)

            room.healKephri(10)
            advance(ticks = 1)
            assertEquals(11, boss.hitpoints)
            assertEquals(KephriPhases.STUN_1, fight.currentPhaseName)
        }

    @Test
    fun GameTestState.`a miss at one hitpoint does not break a shield`() =
        withKephri { room, boss ->
            boss.hitpoints = 1
            val fight = room.raid.deps.bossDeps.encounter(boss)

            boss.queueHit(player, delay = 1, HitType.Ranged, damage = 0)
            advance(ticks = 1)
            assertEquals(KephriPhases.OPENING, fight.currentPhaseName)

            boss.queueHit(player, delay = 1, HitType.Ranged, damage = 1)
            advance(ticks = 1)
            assertEquals(1, boss.hitpoints)
            assertEquals(KephriPhases.STUN_1, fight.currentPhaseName)
        }

    @Test
    fun GameTestState.`lethal damage still completes the final phase`() =
        withKephri { room, boss ->
            check(room.debugMechanic("final", player) == null)
            boss.queueHit(player, delay = 1, HitType.Ranged, damage = boss.hitpoints)

            advance(ticks = 1)
            assertEquals(0, boss.hitpoints)
            advance(ticks = 1)
            assertEquals(ToaStage.COMPLETED, room.stage)
        }

    private fun GameTestState.withKephri(test: GameTestScope.(KephriEncounter, Npc) -> Unit) =
        runInjectedGameTest(
            ToaRaidDeps::class,
            FixtureModule(),
            ToaRoomScript::class,
            KephriBoss::class,
            KephriScript::class,
            HitScript::class,
        ) { deps ->
            val raid = ToaRaid(ToaLobbyParty(player, mapClock.cycle), ToaPartySettings(), deps)
            try {
                val room = raid.advanceTo(ToaRoom.SCABARAS_BOSS) as KephriEncounter
                room.start()
                val boss = checkNotNull(room.kephri)
                boss.hitpoints = 40
                test(room, boss)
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
        private val processor =
            StandardNpcHitProcessor(players, events, emptySet(), setOf(KephriHitpointsFloor()))

        @OptIn(InternalApi::class)
        override fun ScriptContext.startup() {
            onNpcQueueWithArgs("queue.hit") { processQueuedHit(it.args, processor) }
        }
    }
}
