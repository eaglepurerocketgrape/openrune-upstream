package org.rsmod.content.quest.area.ardougne.fightarena

import com.google.inject.AbstractModule
import com.google.inject.Guice
import com.google.inject.Scopes
import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.aconverted.interf.IfSubType
import dev.openrune.types.varp.baseVar
import dev.openrune.types.varp.bits
import io.mockk.every
import io.mockk.mockk
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.startCoroutine
import net.rsprot.protocol.game.outgoing.camera.CamMoveToV3
import net.rsprot.protocol.game.outgoing.camera.CamReset
import net.rsprot.protocol.game.outgoing.camera.CamShake
import net.rsprot.protocol.game.outgoing.camera.CamUnlock
import net.rsprot.protocol.game.outgoing.interfaces.IfCloseSub
import net.rsprot.protocol.game.outgoing.interfaces.IfOpenSub
import net.rsprot.protocol.game.outgoing.misc.client.HideNpcOps
import net.rsprot.protocol.game.outgoing.misc.client.MinimapToggle
import net.rsprot.protocol.game.outgoing.misc.player.MessageGame
import net.rsprot.protocol.game.outgoing.misc.player.RunClientScript
import net.rsprot.protocol.game.outgoing.sound.MidiSongV2
import net.rsprot.protocol.game.outgoing.sound.SynthSound
import net.rsprot.protocol.game.outgoing.specific.NpcAnimSpecific
import net.rsprot.protocol.game.outgoing.varp.VarpLarge
import net.rsprot.protocol.game.outgoing.varp.VarpSmall
import net.rsprot.protocol.game.outgoing.zone.payload.LocAddChangeV3
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.region.InstanceAreaResolver
import org.rsmod.api.inv.storage.PlayerItemStorage
import org.rsmod.api.invtx.InvTransactionsScript
import org.rsmod.api.music.MusicRepository
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.npc.events.NpcQueueEvents
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.player.dialogue.align.TextAlignment
import org.rsmod.api.player.events.interact.LocEvents
import org.rsmod.api.player.events.interact.LocUDefaultEvents
import org.rsmod.api.player.events.interact.LocUEvents
import org.rsmod.api.player.events.interact.NpcEvents
import org.rsmod.api.player.events.interact.NpcUEvents
import org.rsmod.api.player.hook.PlayerTeleportValidator
import org.rsmod.api.player.input.ResumePauseButtonInput
import org.rsmod.api.player.interact.NpcInteractions
import org.rsmod.api.player.music.MusicPlayer
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.protect.ProtectedAccessContextFactory
import org.rsmod.api.player.protect.clearPendingAction
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.random.DefaultGameRandom
import org.rsmod.api.random.GameRandom
import org.rsmod.api.registry.controller.ControllerRegistry
import org.rsmod.api.registry.loc.LocRegistry
import org.rsmod.api.registry.loc.LocRegistryNormal
import org.rsmod.api.registry.loc.LocRegistryRegion
import org.rsmod.api.registry.npc.NpcRegistry
import org.rsmod.api.registry.obj.ObjRegistry
import org.rsmod.api.registry.player.PlayerRegistry
import org.rsmod.api.registry.region.RegionRegistry
import org.rsmod.api.registry.zone.ZonePlayerActivityBitSet
import org.rsmod.api.registry.zone.ZoneUpdateMap
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.repo.region.RegionRepository
import org.rsmod.api.table.MusicRow
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Opponent
import org.rsmod.coroutine.GameCoroutine
import org.rsmod.events.EventBus
import org.rsmod.game.MapClock
import org.rsmod.game.area.AreaIndex
import org.rsmod.game.cheat.CheatCommandMap
import org.rsmod.game.client.Client
import org.rsmod.game.entity.ControllerList
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.NpcList
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.InvVirtualStorageHolder
import org.rsmod.game.inv.Inventory
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocEntity
import org.rsmod.game.loc.LocInfo
import org.rsmod.game.loc.LocShape
import org.rsmod.game.map.Direction
import org.rsmod.game.map.LocZoneStorage
import org.rsmod.game.queue.EngineQueueCache
import org.rsmod.game.region.Region
import org.rsmod.game.region.RegionListLarge
import org.rsmod.game.region.RegionListSmall
import org.rsmod.game.region.RegionListWorldEntity
import org.rsmod.game.region.zone.RegionZoneCopy
import org.rsmod.map.CoordGrid
import org.rsmod.map.zone.ZoneKey
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class FightArenaInteractionTest {

    /* Lady Servil */

    @Test
    fun `accepting Lady Servil's request starts the quest`() {
        val f = Fixture()
        f.talk(LADY)
        f.finish(listOf(1))
        assertEquals(1, f.stage())
        assertEquals(1, f.player.vars["varp.arenaquest"])
        assertTrue(f.output().contains("I'll be waiting here for you"), f.output())
    }

    @Test
    fun `declining or leaving keeps the quest unstarted`() {
        val f = Fixture()
        f.talk(LADY)
        f.finish(listOf(2))
        assertEquals(0, f.stage())
        assertEquals(0, f.player.vars["varp.arenaquest"])
    }

    @Test
    fun `a low combat level is warned about before the prompt`() {
        val f = Fixture()
        f.talk(LADY)
        f.finish(listOf(2))
        assertTrue(f.output().contains("lower than the recommended level"), f.output())
    }

    @Test
    fun `escaping Khazard and reporting to Lady Servil completes the quest once`() {
        val f = Fixture(12)
        f.talk(LADY)
        f.finish()
        f.assertComplete()
        f.talk(LADY)
        f.finish()
        f.assertComplete(scroll = false)
    }

    @Test
    fun `beating Khazard and reporting to Lady Servil completes the quest once`() {
        val f = Fixture(12)
        f.player.arenaKhazardBeaten = true
        f.talk(LADY)
        f.finish()
        f.assertComplete()
        f.talk(LADY)
        f.finish()
        f.assertComplete(scroll = false)
    }

    @Test
    fun `the reward is not repeated after the quest is done`() {
        val f = Fixture(14)
        f.talk(LADY)
        f.finish()
        assertEquals(14, f.stage())
        assertEquals(0, f.player.inv.count(COINS))
        assertEquals(0, f.player.statMap.getXP("stat.attack"))
        assertEquals(0, f.player.vars["varp.qp"])
    }

    @Test
    fun `Lady Servil does not pay out before the arena is done`() {
        for (stage in listOf(1, 5, 6, 9, 10, 11)) {
            val f = Fixture(stage)
            f.talk(LADY)
            f.finish()
            assertEquals(stage, f.stage())
            assertEquals(0, f.player.vars["varp.qp"], "stage $stage")
        }
    }

    @Test
    fun `a full pack leaves the quest incomplete until the reward can be received`() {
        val f = Fixture(12)
        f.fillInventory()
        f.talk(LADY)
        f.finish()
        assertEquals(12, f.stage())
        assertEquals(0, f.player.inv.count(COINS))
        assertEquals(0, f.player.vars["varp.qp"])
        assertEquals(0, f.player.statMap.getXP("stat.attack"))

        f.player.inv[0] = null
        f.talk(LADY)
        f.finish()
        f.assertComplete()
    }

    /* The armour chest */

    @Test
    fun `the chest stays locked until the quest is started`() {
        val f = Fixture(0)
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(0, f.player.inv.count(HELMET))
        assertEquals(0, f.stage())
        assertTrue(f.output().contains("securely locked"), f.output())
    }

    @Test
    fun `searching the chest gives the armour and moves the quest on`() {
        val f = Fixture(1)
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(1, f.player.inv.count(HELMET))
        assertEquals(1, f.player.inv.count(PLATE))
        assertEquals(2, f.stage())
    }

    @Test
    fun `the chest gives nothing while the armour is held or worn`() {
        val f = Fixture(2)
        f.wear()
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(0, f.player.inv.count(HELMET))
        assertEquals(0, f.player.inv.count(PLATE))
        f.player.worn[0] = null
        f.player.worn[4] = null
        f.give(HELMET, 1)
        f.give(PLATE, 1)
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(1, f.player.inv.count(HELMET))
        assertEquals(1, f.player.inv.count(PLATE))
    }

    @Test
    fun `the chest replaces only the piece that is missing`() {
        val f = Fixture(2)
        f.give(HELMET, 1)
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(1, f.player.inv.count(HELMET))
        assertEquals(1, f.player.inv.count(PLATE))
    }

    @Test
    fun `a full inventory leaves the armour in the chest and the stage alone`() {
        val f = Fixture(1)
        f.fillInventory()
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(0, f.player.inv.count(HELMET))
        assertEquals(0, f.player.inv.count(PLATE))
        assertEquals(1, f.stage())
        assertTrue(f.output().contains("don't have enough room"), f.output())
        f.player.inv[0] = null
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(0, f.player.inv.count(HELMET))
        f.player.inv[1] = null
        f.loc(CHEST, CHEST_COORDS)
        assertEquals(1, f.player.inv.count(HELMET))
        assertEquals(1, f.player.inv.count(PLATE))
        assertEquals(2, f.stage())
    }

    @Test
    fun `an undisguised player cannot open the prison door from outside`() {
        val f = Fixture(2)
        f.player.coords = OUTSIDE_WEST
        f.door(DOOR1, WEST_ENTRANCE, LocAngle.West)
        f.finish()
        assertEquals(OUTSIDE_WEST, f.player.coords)
        assertEquals(2, f.stage())
        assertTrue(f.output().contains("This door appears to be locked."), f.output())
    }

    @Test
    fun `the first Head Guard briefing unlocks the brew without offering it`() {
        val f = Fixture(2)
        f.wear()
        f.give(BREW, 1)
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(3, f.stage())
        assertEquals(1, f.player.inv.count(BREW))
        assertEquals(0, f.player.inv.count(KEYS))
    }

    @Test
    fun `the brew buys the keys and the swap is atomic`() {
        val f = Fixture(3)
        f.wear()
        f.give(BREW, 1)
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(0, f.player.inv.count(BREW))
        assertEquals(1, f.player.inv.count(KEYS))
        assertTrue(f.output().contains("The Head Guard gives you some keys."), f.output())
        val messages = f.client.messages
        val log = messages.indexOfFirst { it is MessageGame && "You hand a bottle" in it.message }
        val drink = messages.indexOfFirst { it is NpcAnimSpecific }
        val sound = messages.indexOfFirst { it is SynthSound }
        val box =
            messages.indexOfFirst {
                it is IfOpenSub && it.interfaceId == "interface.objectbox".asRSCM()
            }
        assertTrue(log in 0..<drink && drink < sound && sound < box, "log, drink, sound, box")
        val lines =
            messages.count { it is MessageGame && "You hand a bottle" in it.message }
        assertEquals(1, lines, "one chat line")
    }

    @Test
    fun `the swap is complete even if the player walks away straight after it`() {
        val f = Fixture(3)
        f.wear()
        f.give(BREW, 1)
        f.talk(HEAD_GUARD)
        f.until { f.stage() == 5 }
        f.cancel()
        assertEquals(5, f.stage())
        assertEquals(0, f.player.inv.count(BREW))
        assertEquals(1, f.player.inv.count(KEYS))
    }

    @Test
    fun `the swap works with a full inventory since the brew's slot is freed`() {
        val f = Fixture(3)
        f.wear()
        f.give(BREW, 1)
        f.fillInventory()
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(1, f.player.inv.count(KEYS))
        assertEquals(0, f.player.inv.count(BREW))
    }

    @Test
    fun `the Head Guard refuses a beer and anything else offered for the keys`() {
        val f = Fixture(3)
        f.wear()
        f.give(BEER, 1)
        f.give("obj.logs", 1)
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(3, f.stage())
        assertEquals(1, f.player.inv.count(BEER))
        assertEquals(1, f.player.inv.count("obj.logs"))
        assertEquals(0, f.player.inv.count(KEYS))
    }

    @Test
    fun `a Head Guard who has handed over the keys takes no more brews`() {
        val f = Fixture(5)
        f.wear()
        f.give(KEYS, 1)
        f.give(BREW, 1)
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(1, f.player.inv.count(BREW))
        assertEquals(1, f.player.inv.count(KEYS))
    }

    @Test
    fun `lost keys are replaced once and held keys are not duplicated`() {
        val f = Fixture(5)
        f.wear()
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(1, f.player.inv.count(KEYS))
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(1, f.player.inv.count(KEYS))
    }

    @Test
    fun `a full inventory drops one spare set for the player and no second one`() {
        val f = Fixture(5)
        f.wear()
        f.fillInventory()
        repeat(2) {
            f.talk(HEAD_GUARD)
            f.finish()
        }
        val floor = f.objs.findAll(f.player.coords).toList()
        assertEquals(1, floor.size)
        assertEquals(1, floor.single().count)
        assertEquals("obj.khazard_cellkeys".asRSCM(RSCMType.OBJ), floor.single().type)
        assertEquals(0, f.player.inv.count(KEYS))
    }

    @Test
    fun `using the brew on the Head Guard buys the keys once`() {
        val f = Fixture(3)
        f.wear()
        f.give(BREW, 2)
        f.useBrewOnHeadGuard()
        f.finish()
        f.useBrewOnHeadGuard()
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(1, f.player.inv.count(BREW))
        assertEquals(1, f.player.inv.count(KEYS))
    }

    @Test
    fun `walking away before the barman takes payment moves neither item`() {
        val f = Fixture(3)
        f.give(COINS, 5)
        f.talk(BARMAN)
        f.until { f.output().contains("Hi, what can I get you?") }
        f.until { f.player.ui.containsModal("interface.chatmenu") }
        f.pick(2)
        f.until { f.output().contains("That'll be five coins.") }
        f.cancel()
        assertEquals(5, f.player.inv.count(COINS))
        assertEquals(0, f.player.inv.count(BREW))
    }

    @Test
    fun `coins or room lost after the barman's price line move nothing`() {
        for (coins in listOf(true, false)) {
            val f = Fixture(3)
            f.give(COINS, 12)
            f.talk(BARMAN)
            f.until { f.player.ui.containsModal("interface.chatmenu") }
            f.pick(2)
            f.until { f.output().contains("That'll be five coins.") }
            if (coins) f.player.inv[0] = null else f.fillInventory()
            f.finish()
            assertEquals(if (coins) 0 else 12, f.player.inv.count(COINS))
            assertEquals(0, f.player.inv.count(BREW))
        }
    }

    @Test
    fun `a brew lost during the Head Guard's drink gives no keys`() {
        val f = Fixture(3)
        f.wear()
        f.give(BREW, 1)
        f.talk(HEAD_GUARD)
        f.until { f.output().contains("You hand a bottle of Khali brew") }
        f.player.inv[0] = null
        f.finish()
        assertEquals(3, f.stage())
        assertEquals(0, f.player.inv.count(KEYS))
        assertTrue(f.output().contains("You no longer have the Khali brew."), f.output())
    }

    @Test
    fun `keys lost while talking or during the opening scene do not free Sammy`() {
        for (inScene in listOf(false, true)) {
            val f = Fixture(5)
            f.give(KEYS, 1)
            f.talk(SAMMY)
            f.until {
                if (inScene) f.site.inside else f.output().contains("Sammy look, I have the keys.")
            }
            f.player.inv[0] = null
            f.finish()
            assertEquals(5, f.stage())
            assertFalse(f.site.inside)
            assertEquals(if (inScene) 1 else 0, f.site.entered)
            assertTrue(f.site.engaged.isEmpty())
        }
    }

    @Test
    fun `a drunk Head Guard still sends away a player in no armour`() {
        val f = Fixture(5)
        f.talk(HEAD_GUARD)
        f.finish()
        assertEquals(0, f.player.inv.count(KEYS))
    }

    /* The barman */

    @Test
    fun `the barman sells a Khali brew for five coins`() {
        val f = Fixture(3)
        f.give(COINS, 12)
        f.talk(BARMAN)
        f.finish(listOf(2))
        assertEquals(1, f.player.inv.count(BREW))
        assertEquals(7, f.player.inv.count(COINS))
    }

    @Test
    fun `the barman sells a beer for two coins`() {
        val f = Fixture(0)
        f.give(COINS, 12)
        f.talk(BARMAN)
        f.finish(listOf(1))
        assertEquals(1, f.player.inv.count(BEER))
        assertEquals(10, f.player.inv.count(COINS))
    }

    @Test
    fun `without the coins the barman sells nothing`() {
        val f = Fixture(3)
        f.give(COINS, 4)
        f.talk(BARMAN)
        f.finish(listOf(2))
        assertEquals(0, f.player.inv.count(BREW))
        assertEquals(4, f.player.inv.count(COINS))
        assertTrue(f.output().contains("enough money"), f.output())
        val none = Fixture(3)
        none.talk(BARMAN)
        none.finish(listOf(1))
        assertEquals(0, none.player.inv.count(BEER))
    }

    @Test
    fun `a full inventory cannot take the brew and keeps the coins`() {
        val f = Fixture(3)
        f.give(COINS, 12)
        f.fillInventory()
        f.talk(BARMAN)
        f.finish(listOf(2))
        assertEquals(0, f.player.inv.count(BREW))
        assertEquals(12, f.player.inv.count(COINS))
        assertTrue(f.output().contains("enough room"), f.output())
    }

    @Test
    fun `spending the last five coins frees the slot for the brew`() {
        val f = Fixture(3)
        f.give(COINS, 5)
        f.fillInventory()
        f.talk(BARMAN)
        f.finish(listOf(2))
        assertEquals(0, f.player.inv.count(COINS))
        assertEquals(1, f.player.inv.count(BREW))
    }

    /* Sammy's cell */

    @Test
    fun `the keys on the right door free Sammy and begin the ogre fight`() {
        val f = Fixture(5)
        f.give(KEYS, 1)
        f.player.coords = SAMMY_CORRIDOR
        f.run { openTopLevelTabs() }
        val tabs = f.client.messages.filterIsInstance<IfOpenSub>()
        fun tab(name: String) = tabs.single { it.interfaceId == name.asRSCM() }
        val xpDrops = tab("interface.xp_drops")
        val combat = tab("interface.combat_interface")
        f.client.messages.clear()
        f.useKeysOn(SAMMY_GATE, SAMMY_GATE_COORDS, LocAngle.West)
        f.finish()
        assertEquals(6, f.stage())
        assertEquals(6, f.player.vars["varp.arenaquest"])
        assertEquals(1, f.site.entered)
        assertTrue(f.site.inside)
        assertEquals(0, f.player.inv.count(KEYS))
        f.site.assertSpawned(FightArenaScenes.OGRE, engaged = true)
        assertTrue(f.site.removed.any { it.type.isType(FightArenaScenes.OGRE_CUTSCENE) })
        val modals = f.modals()
        val messagebox = "interface.messagebox".asRSCM(RSCMType.INTERFACE)
        val firstBox = modals.indexOf(messagebox)
        assertTrue(firstBox >= 0, "no blank box was opened")
        assertNotEquals(messagebox, modals[firstBox + 1], "the first blank box is not reopened")
        f.assertMinimapReturnsAfterLastFade()
        val cage = checkNotNull(f.updates[ZoneKey.from(CoordGrid(2607, 3165))])
        assertEquals(
            listOf(7, 6, 7, 6),
            cage.filterIsInstance<LocAddChangeV3>().map { it.xInZone },
            "each open cage leaf is added before its cover",
        )
        val gate = checkNotNull(f.updates[ZoneKey.from(SAMMY_GATE_COORDS)])
        assertEquals(
            listOf(1, 0),
            gate.filterIsInstance<LocAddChangeV3>().map { it.xInZone },
            "Sammy's gate is covered before its open leaf is added",
        )
        val messages = f.client.messages
        fun assertOrder(vararg steps: Pair<String, Int>) {
            steps.forEach { (name, index) -> assertTrue(index >= 0, "$name is missing") }
            steps.asList().zipWithNext { (first, a), (second, b) ->
                assertTrue(a < b, "$first before $second")
            }
        }
        fun script(id: Int) = { it: Any -> it is RunClientScript && it.id == id }
        val shake = messages.indexOfFirst { it is CamShake }
        val entry = messages.indexOf(MinimapToggle(2))
        assertOrder(
            "camera shake reset" to shake,
            "XP drops close" to
                messages.indexOf(
                    IfCloseSub(xpDrops.destinationInterfaceId, xpDrops.destinationComponentId)
                ),
            "draw distance" to messages.indexOfFirst(script(DRAW_DISTANCE_SCRIPT)),
            "side tab close" to
                messages.indexOf(
                    IfCloseSub(combat.destinationInterfaceId, combat.destinationComponentId)
                ),
            "highlighting off" to messages.indexOfFirst(script(HIGHLIGHTING_OFF_SCRIPT)),
            "entry track" to messages.indexOfFirst { it is MidiSongV2 },
            "entry minimap" to entry,
        )
        assertOrder(
            "entry minimap" to entry,
            "XP drops open" to messages.indexOf(xpDrops),
            "exit draw distance" to messages.indexOfLast(script(DRAW_DISTANCE_SCRIPT)),
            "camera unlock" to messages.indexOfLast { it == CamUnlock(false) },
            "camera reset" to messages.indexOfLast { it is CamReset },
            "first side tab" to messages.indexOf(combat),
            "highlighting on" to messages.indexOfFirst(script(HIGHLIGHTING_ON_SCRIPT)),
            "exit minimap" to messages.lastIndexOf(MinimapToggle(2)),
        )
        // The now playing text follows the music tab and, separately, every track.
        assertEquals(
            listOf("dbrow.music_fanfare3", "dbrow.music_attack4").map {
                it.asRSCM(RSCMType.DBROW)
            },
            messages.filterIsInstance<VarpLarge>().filter { it.id == TRACK_VARP }.map { it.value },
        )
        val exitMusic = EXIT_TABS + listOf("track", "text", "hide map")
        val reveal = listOf("shown state") + FADE + listOf("track", "text", "show map")
        assertEquals(
            ENTRY_MUSIC +
                FADE +
                FADE +
                listOf("track state", "track", "text") +
                FADE +
                FADE +
                exitMusic +
                reveal,
            f.musicOrder(),
        )
    }

    @Test
    fun `a scene writes its camera and view vars in the captured order`() {
        val f = Fixture(9)
        f.run { with(f.scenes) { backToArena() } }
        f.finish()
        val writes = f.viewWrites()
        val entry =
            listOf(
                "fov_clamp=3",
                "cutscene_status=1",
                "hide ops",
                "minimap_state=2",
                "gravestone_tli_hide=1",
                "areasounds_volume=25",
                "areasounds=1",
                "draw_distance_max_override=1",
                "option_hide_rooftops_override=1",
                "track",
                "shake",
            )
        assertEquals(entry, writes.take(entry.size))
        // The first exit tick is the toggle alone; the restore writes follow on the next.
        // The one unchanged write is the closing blank box unclamping the chat.
        assertEquals(
            listOf(
                "toggle=2",
                "unchanged write",
                "toggle=2",
                "option_hide_rooftops_override=0",
                "show ops",
            ),
            writes.subList(writes.indexOf("toggle=2"), writes.indexOf("show ops") + 1),
        )
        val exit = writes.indexOf("show ops") - 2
        val restore =
            listOf(
                "toggle=2",
                "option_hide_rooftops_override=0",
                "show ops",
                "minimap_state=0",
                "fov_clamp=0",
                "cutscene_status=0",
                "areasounds_volume=0",
                "areasounds=0",
                "gravestone_tli_hide=0",
                "draw_distance_max_override=0",
                "minimap_state=2",
                "toggle=2",
            )
        assertEquals(restore, writes.subList(exit, exit + restore.size))
    }

    @Test
    fun `a held exit toggles, restores and reveals on their own ticks`() {
        val f = Fixture(9)
        f.run { with(f.scenes) { backToArena() } }
        f.finish()
        val ticks = f.exitTicks()
        val restore = ticks.indexOfFirst { "show ops" in it }
        assertEquals(listOf("toggle=2"), ticks[restore - 1])
        assertEquals(
            listOf("show ops", "state=0", "state=2", "toggle=2"),
            ticks[restore].filter { it != "fade" },
        )
        assertEquals(
            listOf("state=0", "close box", "script1508", "fade", "toggle=0"),
            ticks[restore + 2],
        )
    }

    @Test
    fun `the opening scene unlocks the arena track once and hands it to the music timer`() {
        val row = MusicRow.getRow("dbrow.music_attack4")
        for (alreadyUnlocked in listOf(false, true)) {
            val f = Fixture(5)
            f.give(KEYS, 1)
            if (alreadyUnlocked) music.unlock(f.player, row)
            f.client.messages.clear()
            // A previous track on its last timer cycle.
            VarPlayerIntMapSetter.set(f.player, "varbit.music_curr_id", 1)
            VarPlayerIntMapSetter.set(f.player, "varbit.music_curr_duration", 10)
            VarPlayerIntMapSetter.set(f.player, "varbit.music_curr_clocks", 10)
            f.talk(SAMMY)
            f.finish()
            assertTrue(music.hasUnlocked(f.player, row))
            val message = "You have unlocked a new music track: @mes_hl_red@Attack 4"
            val writes = listOf("unlock", message, "track", "camera", "midi")
            assertEquals(
                if (alreadyUnlocked) writes.drop(2) else writes,
                f.arenaTrackWrites(),
            )
            assertNotEquals(1, f.player.vars["varbit.music_curr_id"])
            assertEquals(row.duration, f.player.vars["varbit.music_curr_duration"])
            assertEquals(0, f.player.vars["varbit.music_curr_clocks"])
            assertEquals(
                listOf(2, 0, 1, 0).map { "option_hide_rooftops_override=$it" },
                f.viewWrites().filter { it.startsWith("option_hide_rooftops_override") },
            )
        }
    }

    @Test
    fun `only the scorpion reveal sends the track again`() {
        val shared = ENTRY_MUSIC + FADE + FADE + EXIT_TABS + listOf("track", "text", "hide map")
        val scorpion = Fixture(9)
        scorpion.run { with(scorpion.scenes) { backToArena() } }
        scorpion.finish()
        val reveal = listOf("shown state") + FADE
        assertEquals(shared + reveal + listOf("track", "text", "show map"), scorpion.musicOrder())

        val bouncer = Fixture(10)
        bouncer.run { with(bouncer.scenes) { returnToArena() } }
        bouncer.finish()
        assertEquals(shared + reveal + "show map", bouncer.musicOrder())
    }

    @Test
    fun `talking to Sammy with the keys does the same`() {
        val f = Fixture(5)
        f.give(KEYS, 1)
        f.talk(SAMMY)
        f.finish()
        assertEquals(6, f.stage())
        assertTrue(f.site.inside)
        assertEquals(0, f.player.inv.count(KEYS))
    }

    @Test
    fun `the keys on any other cell open nothing and cost nothing`() {
        val f = Fixture(5)
        f.give(KEYS, 1)
        f.useKeysOn(PRISON_GATE, CoordGrid(2617, 3163, 0), LocAngle.West)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(0, f.site.entered)
        assertEquals(1, f.player.inv.count(KEYS))
    }

    @Test
    fun `a wrong item on the gate does nothing`() {
        val f = Fixture(5)
        f.give(BEER, 1)
        f.useOnLoc(SAMMY_GATE, SAMMY_GATE_COORDS, LocAngle.West, BEER)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(0, f.site.entered)
        assertEquals(1, f.player.inv.count(BEER))
        assertTrue(f.output().contains("Nothing interesting happens"), f.output())
    }

    @Test
    fun `clicking a cell gate only says that it is locked`() {
        val f = Fixture(5)
        f.give(KEYS, 1)
        f.door(SAMMY_GATE, SAMMY_GATE_COORDS, LocAngle.West)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(0, f.site.entered)
        assertTrue(f.output().contains("securely locked"), f.output())
    }

    @Test
    fun `without the keys Sammy is not freed`() {
        val f = Fixture(5)
        f.talk(SAMMY)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(0, f.site.entered)
    }

    @Test
    fun `a rejected or interrupted arena entry keeps the keys for the next attempt`() {
        val f = Fixture(5)
        f.give(KEYS, 1)
        f.site.available = false
        f.talk(SAMMY)
        f.finish()
        assertEquals(5, f.stage())
        assertEquals(1, f.player.inv.count(KEYS))
        assertFalse(f.site.inside)

        f.site.available = true
        f.talk(SAMMY)
        f.until { f.site.inside }
        f.cancel()
        assertEquals(5, f.stage())
        assertEquals(1, f.player.inv.count(KEYS))
        assertFalse(f.site.inside)

        f.talk(SAMMY)
        f.finish()
        assertEquals(6, f.stage())
        assertEquals(0, f.player.inv.count(KEYS))
        f.site.assertSpawned(FightArenaScenes.OGRE, engaged = true)
    }

    /* The arena door and the guards' offer to go back */

    @Test
    fun `the arena door is locked until Sammy is free and records the attempt`() {
        val f = Fixture(3)
        assertFalse(f.player.arenaTriedDoor)
        f.door(ARENA_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West)
        f.finish()
        assertTrue(f.player.arenaTriedDoor)
        assertEquals(0, f.site.entered)
        assertTrue(f.output().contains("securely locked"), f.output())
    }

    @Test
    fun `the arena door asks before sending the player back into the fights`() {
        val f = Fixture(9)
        f.player.arenaScorpionIntro = true
        f.door(ARENA_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West)
        f.finish(listOf(2))
        assertEquals(0, f.site.entered)
        f.door(ARENA_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West)
        f.finish(listOf(1))
        assertEquals(1, f.site.entered)
        f.site.assertSpawned(FightArenaScenes.SCORPION, engaged = true)
    }

    @Test
    fun `the arena door is locked again once Khazard has been beaten`() {
        val f = Fixture(12)
        f.player.arenaKhazardBeaten = true
        f.door(ARENA_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West)
        f.finish()
        assertEquals(0, f.site.entered)
        assertTrue(f.output().contains("securely locked"), f.output())
    }

    @Test
    fun `the escape door asks first, and its quick option does not`() {
        val f = Fixture(9)
        f.site.inside = true
        f.door(ESCAPE_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West)
        f.finish(listOf(2))
        assertTrue(f.site.inside)
        f.door(ESCAPE_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West)
        f.finish(listOf(1))
        assertFalse(f.site.inside)
        assertEquals(FightArenaPlaces.ARENA_EXIT, f.player.coords)
        f.site.inside = true
        f.door(ESCAPE_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West, slot = 2)
        f.finish()
        assertFalse(f.site.inside)
        assertEquals(9, f.stage())
    }

    @Test
    fun `the ordinary arena door also leaves safely from inside`() {
        val f = Fixture(9)
        f.site.inside = true
        f.door(ARENA_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West)
        f.finish(listOf(1))
        assertFalse(f.site.inside)
    }

    @Test
    fun `a saved ogre kill can resume interrupted custody without another ogre fight`() {
        val f = Fixture(8)
        f.site.inside = true
        f.run { with(f.scenes) { opponentDefeated(Opponent.Ogre) } }
        f.until { f.output().contains("General Khazard, I presume?") }
        assertEquals(listOf(25, 1, 1), f.sceneOverrides())
        f.cancel()
        assertEquals(listOf(0, 0, 0), f.sceneOverrides())
        assertTrue(
            f.client.messages.any { it is RunClientScript && it.id == HIGHLIGHTING_ON_SCRIPT },
            "an interrupted scene restores highlighting",
        )
        assertEquals(8, f.stage())
        assertFalse(f.site.inside)

        f.client.messages.clear()
        f.run { with(f.scenes) { returnToArena() } }
        f.finish()
        val shown = f.client.messages.indexOf(MinimapToggle(0))
        val camera = f.client.messages.indexOfFirst { it is CamReset }
        assertTrue(camera >= 0 && shown > camera, "the cell exit shows the minimap after the camera")
        assertEquals(9, f.stage())
        assertEquals(9, f.player.vars["varp.arenaquest"])
        assertTrue(f.player.arenaScorpionIntro)
        assertTrue(f.site.inside)
        f.site.assertSpawned(FightArenaScenes.SCORPION, engaged = true)
    }

    @Test
    fun `the custody track follows the reveal and refreshes the now playing text`() {
        val f = Fixture(8)
        f.site.inside = true
        f.run { with(f.scenes) { opponentDefeated(Opponent.Ogre) } }
        f.finish()
        val messages = f.client.messages
        val shown = messages.indexOf(MinimapToggle(0))
        val after = messages.drop(shown)
        val reveal = after.indexOfFirst { it is RunClientScript && it.id == FADE_SCRIPT }
        val track = after.indexOfFirst { it is MidiSongV2 }
        assertTrue(shown >= 0 && reveal in 0..<track, "track after the reveal")
        assertEquals(NOW_PLAYING_SCRIPT, (after[track + 1] as RunClientScript).id)
    }

    @Test
    fun `Hengrad starts the scorpion fight without advancing the stage again`() {
        val f = Fixture(9)
        f.player.coords = FightArenaPlaces.HENGRAD_CELL
        f.talk(HENGRAD)
        f.finish()
        assertEquals(9, f.stage())
        assertTrue(f.player.arenaScorpionIntro)
        f.site.assertSpawned(FightArenaScenes.SCORPION, engaged = true)
    }

    @Test
    fun `releasing the Servils lets the player leave without fighting the General`() {
        val f = Fixture(11)
        f.run { with(f.scenes) { returnToArena() } }
        f.finish()
        assertEquals(12, f.stage())
        assertEquals(12, f.player.vars["varp.arenaquest"])
        assertFalse(f.player.arenaKhazardBeaten)
        f.site.assertSpawned(FightArenaScenes.GENERAL, engaged = true)

        f.client.messages.clear()
        f.door(ESCAPE_DOOR, FightArenaPlaces.ARENA_DOOR, LocAngle.West, slot = 2)
        f.finish()
        assertFalse(f.site.inside)
        assertEquals(12, f.stage())
        assertEquals(listOf("track state") + EXIT_PAIRS, f.musicOrder())
        assertEquals(
            "dbrow.music_fanfare3".asRSCM(RSCMType.DBROW),
            f.player.vars["varp.music_current_track"],
        )
    }

    /* Kills and the instance */

    @Test
    fun `a kill counts once the opponent is gone from the player's arena`() {
        val f = Fixture(6)
        f.site.inside = true
        val ogre = f.startDeath(FightArenaScenes.OGRE)
        assertEquals(6, f.stage())
        f.finishDeath(ogre)
        assertEquals(8, f.stage())
        assertEquals(0, f.objs.findAll(ogre.coords).count())
    }

    @Test
    fun `leaving before the opponent is gone does not count the kill`() {
        val f = Fixture(6)
        f.site.inside = true
        val ogre = f.startDeath(FightArenaScenes.OGRE)
        f.site.inside = false
        f.finishDeath(ogre)
        assertEquals(6, f.stage())
    }

    @Test
    fun `a private arena exists only between entering and leaving or aborting`() {
        val f = Fixture(6)
        val arena = f.arenaInstance()
        f.player.coords = FightArenaPlaces.ARENA_EXIT
        f.run { assertTrue(arena.enter(this)) }
        f.finish()
        val first = arena.visit(f.player)
        assertNotNull(first)
        assertTrue(arena.isInside(f.player))
        assertNotNull(arena.resolve(f.player, FightArenaPlaces.SAMMY_CELL))

        VarPlayerIntMapSetter.set(
            f.player,
            "varp.music_current_track",
            "dbrow.music_attack4".asRSCM(RSCMType.DBROW),
        )
        f.client.messages.clear()
        f.run { with(f.scenes(arena)) { leaveArena() } }
        f.finish()
        f.assertMinimapReturnsAfterLastFade()
        assertEquals(
            FADE +
                listOf("hidden state", "hide map", "shown state", "track state") +
                FADE +
                EXIT_PAIRS +
                "show map",
            f.musicOrder(),
        )
        assertEquals(
            listOf("dbrow.music_fanfare3".asRSCM(RSCMType.DBROW)),
            f.client.messages.filterIsInstance<VarpLarge>().filter { it.id == TRACK_VARP }.map {
                it.value
            },
        )
        assertEquals(
            List(3) { "midi.fanfare3".asRSCM(RSCMType.MIDI) },
            f.client.messages.filterIsInstance<MidiSongV2>().map { it.id },
        )
        assertNull(arena.visit(f.player))
        assertFalse(arena.isInside(f.player))

        f.run { assertTrue(arena.enter(this)) }
        f.finish()
        assertNotEquals(first, arena.visit(f.player))
        arena.abort(f.player, f.player.currentMapClock)
        assertNull(arena.visit(f.player))
        assertEquals(FightArenaPlaces.ARENA_EXIT, f.player.coords)
    }

    /* Fixture */

    private class StubSite : ArenaSite {
        var inside = false
        var entered = 0
        var available = true
        val spawned = mutableListOf<Npc>()
        val engaged = mutableListOf<Npc>()
        val removed = mutableListOf<Npc>()

        override fun resolve(player: Player, at: CoordGrid): CoordGrid = at

        override fun visit(player: Player): Any? = if (inside) entered else null

        override suspend fun enter(access: ProtectedAccess, at: CoordGrid, fade: Boolean): Boolean {
            if (!available) {
                access.mes("No arena.")
                return false
            }
            entered++
            inside = true
            access.telejump(at, org.rsmod.api.player.hook.TeleportType.Exempt)
            return true
        }

        override suspend fun leave(
            access: ProtectedAccess,
            dest: CoordGrid,
            beforeReveal: ProtectedAccess.() -> Unit,
            onReveal: ProtectedAccess.() -> Unit,
        ) {
            inside = false
            access.telejump(dest, org.rsmod.api.player.hook.TeleportType.Exempt)
            access.beforeReveal()
            access.onReveal()
        }

        override fun abort(player: Player, mapClock: Int) {
            if (!inside) return
            inside = false
            player.coords = FightArenaPlaces.ARENA_EXIT
        }

        override fun isInside(player: Player): Boolean = inside

        override fun spawn(player: Player, type: String, at: CoordGrid, face: Direction?): Npc? {
            if (!inside) return null
            val npc = Npc(type, at)
            spawned += npc
            return npc
        }

        override fun remove(npc: Npc) {
            removed += npc
        }

        override fun npcsOf(player: Player): List<Npc> = spawned.filter { it !in removed }

        override fun engage(npc: Npc, player: Player) {
            engaged += npc
        }

        override fun owns(npc: Npc): Boolean = npc in spawned

        override fun owns(player: Player, npc: Npc): Boolean = inside && owns(npc)

        fun assertSpawned(type: String, engaged: Boolean = false) {
            val npc = spawned.firstOrNull { it.type.isType(type) }
            assertNotNull(npc, "$type was not spawned: ${spawned.map { it.type.internalName }}")
            if (engaged) {
                assertTrue(this.engaged.contains(npc), "$type was not set on the player")
            }
        }
    }

    private class Fixture(stage: Int = 0) {
        val events = EventBus()
        val client = RecordingClient()
        private val tickStarts = mutableListOf<Int>()
        private val coroutine = GameCoroutine("fight-arena-test")
        private var result: Result<Unit>? = null
        private val collision = CollisionFlagMap()
        private val clock = MapClock(100)
        val updates = ZoneUpdateMap()
        val objs = ObjRepository(clock, ObjRegistry(updates))
        private val storage = LocZoneStorage()
        private val activity = ZonePlayerActivityBitSet()
        private val npcList = NpcList()
        private val playerList = PlayerList()
        private val npcRegistry = NpcRegistry(npcList, collision, events)
        private val playerRegistry = PlayerRegistry(playerList, collision, activity, events)
        private val normal = LocRegistryNormal(updates, collision, storage)
        private val regions =
            RegionRegistry(
                RegionListSmall(),
                RegionListLarge(),
                RegionListWorldEntity(),
                normal,
                collision,
                storage,
                npcRegistry,
                ControllerRegistry(clock, ControllerList()),
                activity,
            )
        private val locRegistry =
            LocRegistry(storage, normal, LocRegistryRegion(updates, collision, storage, regions))
        private val locs = LocRepository(clock, locRegistry, regions)
        private val aiInteractions = AiPlayerInteractions(events, playerList)
        private val context =
            ProtectedAccessContextFactory.empty()
                .copy(
                    getEventBus = { events },
                    getAlignment = { TextAlignment() },
                    getNpcInteractions = { NpcInteractions(events) },
                    getCollision = { collision },
                    getNpcList = { npcList },
                    getTeleportValidator = { PlayerTeleportValidator(emptySet()) },
                    getAreaChecker = { AreaChecker(regions, AreaIndex()) },
                    getRandom = { DefaultGameRandom(1) },
                )

        @OptIn(InternalApi::class)
        val player =
            Player().apply {
                this.client = this@Fixture.client
                uuid = 905L
                observerUUID = 905L
                slotId = 1
                assignUid()
                coords = CoordGrid(2600, 3141, 0)
                currentMapClock = 100
                processedMapClock = 100
                inv =
                    Inventory(
                        checkNotNull(ServerCacheManager.getInventory("inv.inv".asRSCM())),
                        arrayOfNulls(28),
                    )
                worn =
                    Inventory(
                        checkNotNull(ServerCacheManager.getInventory("inv.worn".asRSCM())),
                        arrayOfNulls(14),
                    )
            }

        val quest = FightArenaQuest()
        val site = StubSite()
        val scenes = FightArenaScenes(quest, site, locs, collision, music)
        private val doors = FightArenaDoors(locs)

        fun scenes(site: ArenaSite) = FightArenaScenes(quest, site, locs, collision, music)
        private var nextSlot = 0

        private val npcRepo = NpcRepository(clock, npcRegistry, npcList)

        init {
            playerList[1] = player
            for (x in 2576..2632 step 8) {
                for (z in 3136..3200 step 8) {
                    collision.allocateIfAbsent(x, z, 0)
                }
            }
            val scripts = ScriptContext(events, CheatCommandMap(), EngineQueueCache())
            with(quest) { scripts.startup() }
            with(FightArenaPeople(quest, scenes, aiInteractions, objs)) { scripts.startup() }
            with(FightArenaLocs(quest, scenes, doors, site)) { scripts.startup() }
            val death = NpcDeath(npcRepo, playerList, objs, emptySet(), emptySet())
            with(FightArenaFights(quest, scenes, site, death, playerList)) { scripts.startup() }
            stage(stage)
        }

        fun stage() = quest.quest.getQuestStage(player)

        fun stage(value: Int) {
            VarPlayerIntMapSetter.set(player, "varbit.fight_arena_progress", value)
        }

        fun access() = ProtectedAccess(player, coroutine, context)

        fun give(obj: String, count: Int) {
            val type = checkNotNull(ServerCacheManager.getItem(obj.asRSCM(RSCMType.OBJ)))
            if (type.stackable) {
                player.inv[nextSlot++] = InvObj(obj, count)
            } else {
                repeat(count) { player.inv[nextSlot++] = InvObj(obj, 1) }
            }
        }

        fun wear() {
            player.worn[0] = InvObj(HELMET, 1)
            player.worn[4] = InvObj(PLATE, 1)
        }

        fun fillInventory() {
            for (slot in 0 until 28) {
                if (player.inv[slot] == null) {
                    player.inv[slot] = InvObj("obj.logs", 1)
                }
            }
        }

        fun talk(symbol: String) {
            val npc = Npc(symbol, player.coords.translateZ(1))
            run { assertTrue(events.publish(this, NpcEvents.Op1(npc))) }
        }

        private fun boundLoc(symbol: String, coords: CoordGrid, angle: LocAngle): BoundLocInfo {
            val type = checkNotNull(ServerCacheManager.getObject(symbol.asRSCM(RSCMType.LOC)))
            val shape = if (symbol == CHEST) LocShape.CentrepieceStraight else LocShape.WallStraight
            return BoundLocInfo(
                LocInfo(
                    if (shape == LocShape.WallStraight) 0 else 2,
                    coords,
                    LocEntity(type.id, shape.id, angle.id),
                ),
                type,
            )
        }

        fun loc(symbol: String, coords: CoordGrid, angle: LocAngle = LocAngle.West) {
            val type = checkNotNull(ServerCacheManager.getObject(symbol.asRSCM(RSCMType.LOC)))
            val loc = boundLoc(symbol, coords, angle)
            player.coords = coords.translateX(-1)
            run { assertTrue(events.publish(this, LocEvents.Op1(loc, loc, type))) }
            finish()
        }

        fun door(symbol: String, coords: CoordGrid, angle: LocAngle, slot: Int = 1) {
            val type = checkNotNull(ServerCacheManager.getObject(symbol.asRSCM(RSCMType.LOC)))
            val loc = boundLoc(symbol, coords, angle)
            run {
                val event =
                    if (slot == 2) LocEvents.Op2(loc, loc, type) else LocEvents.Op1(loc, loc, type)
                assertTrue(events.publish(this, event))
            }
        }

        fun useKeysOn(symbol: String, coords: CoordGrid, angle: LocAngle) =
            useOnLoc(symbol, coords, angle, KEYS)

        fun useOnLoc(symbol: String, coords: CoordGrid, angle: LocAngle, obj: String) {
            val type = checkNotNull(ServerCacheManager.getObject(symbol.asRSCM(RSCMType.LOC)))
            val item = checkNotNull(ServerCacheManager.getItem(obj.asRSCM(RSCMType.OBJ)))
            val loc = boundLoc(symbol, coords, angle)
            val slot = (0 until 28).first { player.inv[it]?.id == item.id }
            run {
                val specific = LocUEvents.Op(loc, loc, type, item, slot)
                if (!events.publish(this, specific)) {
                    val default = LocUDefaultEvents.OpType(loc, loc, type, item, slot)
                    assertTrue(events.publish(this, default))
                }
            }
        }

        fun run(block: suspend ProtectedAccess.() -> Unit) {
            while (player.isDelayed) {
                player.currentMapClock++
                player.processedMapClock = player.currentMapClock
            }
            player.clearPendingAction(events)
            result = null
            player.activeCoroutine = coroutine
            val body: suspend () -> Unit = { access().block() }
            body.startCoroutine(
                object : Continuation<Unit> {
                    override val context = EmptyCoroutineContext

                    override fun resumeWith(result: Result<Unit>) {
                        this@Fixture.result = result
                    }
                }
            )
            result?.getOrThrow()
        }

        fun until(predicate: () -> Boolean) {
            repeat(300) {
                if (predicate()) return
                advance(emptyList<Int>().iterator())
            }
            fail<Unit>("Condition was not reached: ${output()}")
        }

        fun finish(options: List<Int> = emptyList()) {
            val selections = options.iterator()
            repeat(300) {
                if (coroutine.isIdle) return
                advance(selections)
            }
            fail<Unit>("Interaction did not finish: ${output()}")
        }

        private fun advance(options: Iterator<Int>) {
            if (coroutine.isAwaiting(ResumePauseButtonInput::class)) {
                val input =
                    when {
                        player.ui.containsModal("interface.chatmenu") ->
                            ResumePauseButtonInput(
                                "component.chatmenu:options",
                                if (options.hasNext()) options.next() else 1,
                            )
                        player.ui.containsModal("interface.objectbox") ->
                            ResumePauseButtonInput("component.objectbox:universe", -1)
                        player.ui.containsModal("interface.objectbox_double") ->
                            ResumePauseButtonInput("component.objectbox_double:pausebutton", -1)
                        else -> {
                            val continueButton =
                                listOf(
                                    "interface.chat_left" to "component.chat_left:continue",
                                    "interface.chat_right" to "component.chat_right:continue",
                                    "interface.messagebox" to "component.messagebox:continue",
                                )
                                    .firstOrNull { player.ui.containsModal(it.first) }
                                    ?.second ?: error("Unknown dialogue: ${output()}")
                            ResumePauseButtonInput(continueButton, -1)
                        }
                    }
                coroutine.resumeWith(input)
            } else {
                player.currentMapClock++
                player.processedMapClock = player.currentMapClock
                tickStarts += client.messages.size
                coroutine.advance()
            }
            result?.getOrThrow()
        }

        fun startDeath(type: String): Npc {
            val npc = checkNotNull(site.spawn(player, type, CoordGrid(2602, 3165, 0), null))
            npcRepo.add(npc, Int.MAX_VALUE)
            npc.currentMapClock = player.currentMapClock
            npc.processedMapClock = player.currentMapClock
            StandardNpcAccess(npc, GameCoroutine("hero"), mockk()).heroPoints(player, 1)
            npc.launch {
                val queue = "queue.death".asRSCM(RSCMType.QUEUE)
                val access = StandardNpcAccess(npc, this, mockk())
                events.publish(access, NpcQueueEvents.Type(npc, null, queue))
            }
            return npc
        }

        fun finishDeath(npc: Npc) {
            repeat(20) {
                npc.currentMapClock++
                npc.processedMapClock = npc.currentMapClock
                npc.advanceActiveCoroutine()
            }
        }

        @OptIn(InternalApi::class)
        fun arenaInstance(): ArenaInstance {
            val base = CoordGrid(10240, 64, 0)
            val region = Region(base, CoordGrid(10303, 127, 0), uid = 1, slot = 1)
            val source = ZoneKey.from(CoordGrid(2560, 3136, 0))
            for (x in 0 until 8) {
                for (z in 0 until 8) {
                    val normal = ZoneKey(source.x + x, source.z + z, 0)
                    val local = base.translate(x * 8, z * 8)
                    region.registerZone(RegionZoneCopy(normal, 0, null), ZoneKey.from(local))
                    collision.allocateIfAbsent(local.x, local.z, 0)
                }
            }
            val regions = mockk<RegionRepository>(relaxed = true) { every { add(any()) } returns region }
            val manager =
                InstanceManager(
                    regions,
                    npcRepo,
                    playerList,
                    events,
                    InstanceAreaResolver(),
                    clock,
                    collision,
                )
            val door =
                checkNotNull(
                    ServerCacheManager.getObject(ArenaInstance.DOOR.asRSCM(RSCMType.LOC))
                )
            val locRepo = mockk<LocRepository>(relaxed = true)
            every { locRepo.findExact(any(), door) } returns
                LocInfo(0, base, LocEntity(door.id, LocShape.WallStraight.id, LocAngle.West.id))
            return ArenaInstance(manager, npcRepo, locRepo, aiInteractions, objs, collision)
        }

        fun useBrewOnHeadGuard() {
            val npc = Npc(HEAD_GUARD, player.coords.translateZ(1))
            val brew = ServerCacheManager.getItem(BREW.asRSCM(RSCMType.OBJ))!!
            run { assertTrue(events.publish(this, NpcUEvents.Op(npc, 0, brew, npc.visType))) }
        }

        fun pick(option: Int) {
            advance(listOf(option).iterator())
        }

        fun cancel() {
            coroutine.cancel()
            assertInstanceOf(CancellationException::class.java, result?.exceptionOrNull())
            result = null
            player.activeCoroutine = null
        }

        fun assertComplete(scroll: Boolean = true) {
            assertEquals(14, stage())
            assertEquals(14, player.vars["varp.arenaquest"])
            assertEquals(2, player.vars["varp.qp"])
            assertEquals(12175, player.statMap.getXP("stat.attack"))
            assertEquals(2175, player.statMap.getXP("stat.thieving"))
            assertEquals(1000, player.inv.count(COINS))
            if (scroll) assertTrue(player.ui.containsModal("interface.questscroll"))
        }

        fun output() = client.messages.joinToString("\n").replace("<br>", " ")

        fun assertMinimapReturnsAfterLastFade() {
            val lastFade =
                client.messages.indexOfLast { it is RunClientScript && it.id == FADE_SCRIPT }
            val restores = client.messages.indices.filter { client.messages[it] == MinimapToggle(0) }
            assertEquals(1, restores.size, "the minimap is restored once")
            assertTrue(restores.single() > lastFade, "the minimap returns before the reveal")
        }

        fun sceneOverrides(): List<Int> =
            listOf(
                    "varp.option_areasounds_override",
                    "varp.areasounds_override",
                    "varbit.option_hide_rooftops_override",
                )
                .map { player.vars[it] }

        /** The exit's client writes, split by the tick they were sent on. */
        fun exitTicks(): List<List<String>> {
            val minimap = checkNotNull(ServerCacheManager.getVarbit("varbit.minimap_state"))
            val box =
                client.messages.filterIsInstance<IfOpenSub>().first {
                    it.interfaceId == "interface.messagebox".asRSCM(RSCMType.INTERFACE)
                }
            val boxClose = IfCloseSub(box.destinationInterfaceId, box.destinationComponentId)
            var state = 0
            return (listOf(0) + tickStarts + client.messages.size).zipWithNext { from, to ->
                client.messages.subList(from, to).mapNotNull {
                    val value =
                        when {
                            it is VarpLarge && it.id == minimap.baseVar.id -> it.value
                            it is VarpSmall && it.id == minimap.baseVar.id -> it.value
                            else -> null
                        }
                    if (value != null) {
                        val bits = minimap.bits
                        val next =
                            (value ushr bits.first) and ((1 shl (bits.last - bits.first + 1)) - 1)
                        if (next == state) return@mapNotNull null
                        state = next
                        return@mapNotNull "state=$next"
                    }
                    when {
                        it is MinimapToggle -> "toggle=${it.minimapState}"
                        it is HideNpcOps && !it.hidden -> "show ops"
                        it == boxClose -> "close box"
                        it !is RunClientScript -> null
                        it.id == CHATBOX_SCRIPT -> "script1508"
                        it.id == FADE_SCRIPT -> "fade"
                        else -> null
                    }
                }
            }
        }

        fun viewWrites(): List<String> {
            val bits =
                listOf(
                        "varbit.fov_clamp",
                        "varbit.cutscene_status",
                        "varbit.minimap_state",
                        "varbit.gravestone_tli_hide",
                        "varbit.draw_distance_max_override",
                        "varbit.option_hide_rooftops_override",
                    )
                    .map {
                        it.removePrefix("varbit.") to checkNotNull(ServerCacheManager.getVarbit(it))
                    }
            val areaSounds =
                mapOf(
                    "varp.option_areasounds_override".asRSCM(RSCMType.VARP) to "areasounds_volume",
                    "varp.areasounds_override".asRSCM(RSCMType.VARP) to "areasounds",
                )
            val values = mutableMapOf<Int, Int>()
            return client.messages.flatMap { message ->
                val (id, value) =
                    when (message) {
                        is VarpLarge -> message.id to message.value
                        is VarpSmall -> message.id to message.value
                        is MinimapToggle -> return@flatMap listOf("toggle=${message.minimapState}")
                        is HideNpcOps ->
                            return@flatMap listOf(if (message.hidden) "hide ops" else "show ops")
                        is CamShake -> return@flatMap listOf("shake")
                        else -> return@flatMap emptyList()
                    }
                if (id == TRACK_VARP) return@flatMap listOf("track")
                areaSounds[id]?.let {
                    return@flatMap listOf("$it=$value")
                }
                if (bits.none { it.second.baseVar.id == id }) return@flatMap emptyList()
                val previous = values.put(id, value)
                val changed =
                    bits
                        .filter { it.second.baseVar.id == id }
                        .mapNotNull { (name, varbit) ->
                            val range = varbit.bits
                            val mask = (1 shl (range.last - range.first + 1)) - 1
                            val next = (value ushr range.first) and mask
                            val old = ((previous ?: 0) ushr range.first) and mask
                            if (next == old) null else "$name=$next"
                        }
                if (previous == value) listOf("unchanged write") else changed
            }
        }

        private val musicTab = "interface.music".asRSCM(RSCMType.INTERFACE)

        fun musicOrder(): List<String> {
            val minimap = checkNotNull(ServerCacheManager.getVarbit("varbit.minimap_state"))
            var state = 0
            return client.messages.mapNotNull {
                // A varp that fits in a byte is sent as the small packet.
                val value =
                    when {
                        it is VarpLarge && it.id == minimap.baseVar.id -> it.value
                        it is VarpSmall && it.id == minimap.baseVar.id -> it.value
                        else -> null
                    }
                if (value != null) {
                    val bits = minimap.bits
                    val next = (value ushr bits.first) and ((1 shl (bits.last - bits.first + 1)) - 1)
                    if (next == state) return@mapNotNull null
                    state = next
                    return@mapNotNull if (next == 0) "shown state" else "hidden state"
                }
                when {
                    it is VarpLarge && it.id == TRACK_VARP -> "track state"
                    it is MidiSongV2 -> "track"
                    it is IfOpenSub && it.interfaceId == musicTab -> "music tab"
                    it == MinimapToggle(2) -> "hide map"
                    it == MinimapToggle(0) -> "show map"
                    it !is RunClientScript -> null
                    it.id == NOW_PLAYING_SCRIPT -> "text"
                    it.id == FADE_SCRIPT -> "fade"
                    it.id == HUD_CLEAR_SCRIPT -> "hud"
                    it.id == HIGHLIGHTING_OFF_SCRIPT -> "highlight off"
                    it.id == HIGHLIGHTING_ON_SCRIPT -> "highlight on"
                    else -> null
                }
            }
        }

        /** The writes from the arena track's unlock or tab change up to its midi. */
        fun arenaTrackWrites(): List<String> {
            val unlockVarp = "varp.musicmulti_1".asRSCM(RSCMType.VARP)
            val arena = "dbrow.music_attack4".asRSCM(RSCMType.DBROW)
            val writes =
                client.messages.mapNotNull {
                    when {
                        it is VarpLarge && it.id == unlockVarp -> "unlock"
                        it is MessageGame -> it.message
                        it is VarpLarge && it.id == TRACK_VARP && it.value == arena -> "track"
                        it is CamMoveToV3 -> "camera"
                        it is MidiSongV2 -> "midi"
                        else -> null
                    }
                }
            val from = writes.indexOfFirst { it == "unlock" || it == "track" }
            val track = writes.indexOf("track")
            val midi = writes.withIndex().indexOfFirst { (i, w) -> i > track && w == "midi" }
            return writes.subList(from, midi + 1)
        }

        fun modals(): List<Int> =
            client.messages
                .filterIsInstance<IfOpenSub>()
                .filter { it.type == IfSubType.Modal.id }
                .map { it.interfaceId }
    }

    private class RecordingClient : Client<Any, Any> {
        val messages = mutableListOf<Any>()

        override fun write(message: Any) {
            messages += message
        }

        override fun close() {}

        override fun read(player: Player) {}

        override fun flush() {}

        override fun flushHighPriority() {}

        override fun unregister(service: Any, player: Player) {}
    }

    companion object {
        private val WEST_ENTRANCE = CoordGrid(2585, 3141, 0)
        private const val FADE_SCRIPT = 948
        private const val CHATBOX_SCRIPT = 1508
        private const val DRAW_DISTANCE_SCRIPT = 6021
        private const val HIGHLIGHTING_OFF_SCRIPT = 5485
        private const val HIGHLIGHTING_ON_SCRIPT = 5487
        private const val NOW_PLAYING_SCRIPT = 3932
        private const val HUD_CLEAR_SCRIPT = 2249
        private val FADE = listOf("fade", "hud")
        private val ENTRY_MUSIC =
            FADE +
                listOf(
                    "hidden state",
                    "track state",
                    "music tab",
                    "text",
                    "highlight off",
                    "track",
                    "text",
                    "hide map",
                )
        private val EXIT_PAIRS = List(3) { listOf("track", "text") }.flatten()
        private val TRACK_VARP
            get() = "varp.music_current_track".asRSCM(RSCMType.VARP)
        private val EXIT_TABS =
            listOf("hide map", "shown state", "hidden state", "music tab", "text", "highlight on")
        private const val LADY = "npc.lady_servil_vis"
        private const val SAMMY = "npc.sammy_servil_vis"
        private const val HEAD_GUARD = "npc.arena_guard2"
        private const val BARMAN = "npc.khazard_barman"
        private const val HENGRAD = "npc.hengrad"

        private const val CHEST = "loc.arena_guard_chest_shut"
        private const val DOOR1 = "loc.fightarena_door1"
        private const val ARENA_DOOR = "loc.fightarena_door2"
        private const val ESCAPE_DOOR = "loc.fightarena_door2_escape"
        private const val PRISON_GATE = "loc.arena_prisondoor"
        private const val SAMMY_GATE = "loc.arena_jeremydoor"

        private const val HELMET = "obj.khazard_helmet"
        private const val PLATE = "obj.khazard_platemail"
        private const val KEYS = "obj.khazard_cellkeys"
        private const val BREW = "obj.khali_brew"
        private const val BEER = "obj.beer"
        private const val COINS = "obj.coins"

        private val CHEST_COORDS = CoordGrid(2613, 3189, 0)
        private val SAMMY_GATE_COORDS = CoordGrid(2617, 3167, 0)
        private val SAMMY_CORRIDOR = CoordGrid(2618, 3167, 0)
        private val OUTSIDE_WEST = CoordGrid(2584, 3141, 0)

        private val restored = mutableListOf<() -> Unit>()
        private lateinit var music: MusicPlayer

        @OptIn(InternalApi::class)
        @JvmStatic
        @BeforeAll
        fun cache() {
            ServerCacheManager.init(243).close()
            val injector =
                Guice.createInjector(
                    object : AbstractModule() {
                        override fun configure() {
                            bind(GameRandom::class.java).toInstance(DefaultGameRandom(1))
                            bind(MusicRepository::class.java).`in`(Scopes.SINGLETON)
                        }
                    }
                )
            injector.getInstance(MusicRepository::class.java).load()
            music = injector.getInstance(MusicPlayer::class.java)
            for ((owner, name) in
                listOf(
                    "org.rsmod.api.invtx.InvTransactionsScriptKt" to "cachedInventoryTransactions",
                    "org.rsmod.api.invtx.VirtualInvTransactionsKt" to "cachedPlayerItemStorage",
                )) {
                val field =
                    Class.forName(owner).getDeclaredField(name).apply { isAccessible = true }
                val old = field.get(null)
                restored += { field.set(null, old) }
            }
            val oldStorage = InvVirtualStorageHolder.instance
            restored += { InvVirtualStorageHolder.instance = oldStorage }
            with(InvTransactionsScript(PlayerItemStorage(emptySet()))) {
                ScriptContext(EventBus(), CheatCommandMap(), EngineQueueCache()).startup()
            }
        }

        @JvmStatic
        @AfterAll
        fun restore() {
            restored.asReversed().forEach { it() }
            restored.clear()
        }
    }
}
