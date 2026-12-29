package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.MesAnimType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.cinematic.MinimapState
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.midiSong
import org.rsmod.api.player.music.MusicPlayer
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.intVarp
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.table.MusicRow
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.BOUNCER_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.CELL_KEYS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.HAS_KEYS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.IN_CUSTODY
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHAZARD_FIGHT
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OGRE_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SAMMY_FREED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SCORPION_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Opponent
import org.rsmod.content.quest.area.misthalin.SceneCamera
import org.rsmod.content.quest.area.misthalin.lockedScene
import org.rsmod.content.quest.area.misthalin.refreshNowPlaying
import org.rsmod.content.quest.area.misthalin.toggleMinimap
import org.rsmod.content.quest.area.misthalin.writeMinimapState
import org.rsmod.content.quest.area.misthalin.writeRooftops
import org.rsmod.content.quest.util.swing
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.util.PathingEntityCommon
import org.rsmod.game.headbar.Headbar
import org.rsmod.game.hit.Hitmark
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocShape
import org.rsmod.game.map.Direction
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap

// TODO(content): Correct mesanims. The dialogue is from the wiki transcript.
/**
 * The arena scenes. Each one is played inside the player's private instance with its own cast,
 * which is swapped for the live npcs under the closing fade. The stage a scene leads to is saved
 * before it ends, so a scene that is interrupted is picked up again by [returnToArena]. A scene
 * that does not finish closes the arena and puts the player back outside.
 */
@Singleton
class FightArenaScenes
@Inject
constructor(
    private val quest: FightArenaQuest,
    private val site: ArenaSite,
    private val locRepo: LocRepository,
    private val collision: CollisionFlagMap,
    private val musicPlayer: MusicPlayer,
) {
    private var Player.currentTrack by intVarp("varp.music_current_track")
    private val sceneMusic = MusicRow.getRow("dbrow.music_fanfare3")
    private val arenaMusic = MusicRow.getRow("dbrow.music_attack4")

    suspend fun ProtectedAccess.freeSammyWithDialogue() {
        if (!holdsKeys()) {
            return
        }
        startDialogue { sammyKeys() }
        if (!holdsKeys()) {
            ifCloseChat()
            return
        }
        // The overlay is already black when the player is moved into the instance.
        fade(out = true)
        var entered = false
        try {
            mesboxBlank()
            delay(2)
            entered = holdsKeys() && site.enter(this, at = SAMMY_GATE, fade = false)
        } finally {
            if (!entered) {
                closeFadeOverlayNow()
                ifCloseChat()
            }
        }
        if (entered) {
            scene { openingScene() }
        }
    }

    private fun ProtectedAccess.holdsKeys(): Boolean =
        quest.stage(player) == HAS_KEYS && player.inv.count(CELL_KEYS) > 0

    private suspend fun Dialogue.sammyKeys() {
        chatPlayer(happy, "Sammy look, I have the keys.")
        chatNpcSpecific("Sammy Servil", SAMMY_HEAD, happy, "Wow! Please hurry and set me free.")
        chatPlayer(
            neutral,
            "We'll need to wait for the guards to change shift, but don't worry, you'll be out " +
                "soon...",
        )
    }

    suspend fun ProtectedAccess.returnToArena() {
        when (quest.stage(player)) {
            SAMMY_FREED ->
                arenaVisit {
                    populate(withKhazard = false)
                    beginFight(Opponent.Ogre)
                }
            OGRE_DEFEATED -> arenaVisit { custodyScene() }
            IN_CUSTODY ->
                if (player.arenaScorpionIntro) {
                    arenaVisit {
                        populate(withKhazard = true)
                        beginFight(Opponent.Scorpion)
                    }
                } else {
                    // Hengrad's talk leads into the introduction, see backToArena.
                    sendToCell()
                }
            SCORPION_DEFEATED -> arenaVisit { bouncerFight() }
            BOUNCER_DEFEATED -> arenaVisit { khazardConfrontation() }
            KHAZARD_FIGHT ->
                if (!player.arenaKhazardBeaten) {
                    arenaVisit { beginFight(Opponent.General) }
                }
        }
    }

    suspend fun ProtectedAccess.opponentDefeated(opponent: Opponent) {
        if (!site.isInside(player)) {
            return
        }
        scene {
            when (opponent) {
                Opponent.Ogre -> custodyScene()
                Opponent.Scorpion -> bouncerFight()
                Opponent.Bouncer -> khazardConfrontation()
                Opponent.General -> generalDefeated()
            }
        }
    }

    suspend fun ProtectedAccess.backToArena() {
        arenaVisit { scorpionFight() }
    }

    suspend fun ProtectedAccess.leaveArena() {
        site.leave(
            this,
            FightArenaPlaces.ARENA_EXIT,
            beforeReveal = { setTrack(sceneMusic) },
            onReveal = { repeat(3) { song(sceneMusic) } },
        )
    }

    /** Guards drag a player who left in the middle of the jail scene back to their cell. */
    suspend fun ProtectedAccess.sendToCell() {
        site.leave(this, FightArenaPlaces.HENGRAD_CELL)
    }

    /** Hengrad's talk in the cell, both in the custody scene and on a later Talk-to. */
    suspend fun Dialogue.hengradJailTalk() {
        hengrad(quiz, "Hello there. So Khazard got his hands on you too?")
        chatPlayer(sad, "Unfortunately so.")
        hengrad(neutral, "Well if you're lucky, you might last as long as me.")
        chatPlayer(quiz, "How long have you been here?")
        hengrad(
            sad,
            "As long as I can remember. I was a child when his men kidnapped me. My whole life " +
                "has been spent killing and fighting, all in the hope that one day I might " +
                "escape.",
        )
        chatPlayer(sad, "Don't give up.")
        hengrad(happy, "Thanks, friend.")
        hengrad(
            shifty,
            "Wait... sounds like the guard is coming. Looks like you'll be going back into the " +
                "arena. Good luck, friend.",
        )
    }

    private suspend inline fun ProtectedAccess.arenaVisit(block: ProtectedAccess.() -> Unit) {
        if (site.enter(this)) {
            scene(block)
        }
    }

    private inline fun ProtectedAccess.scene(block: ProtectedAccess.() -> Unit) {
        var finished = false
        try {
            block()
            finished = true
        } finally {
            if (!finished) {
                site.abort(player, mapClock)
                ifCloseChat()
                closeFadeOverlayNow()
            }
        }
    }

    /**
     * Plays one scene from [from] and leaves the player on [to]. [live] replaces the cast under
     * the closing fade, and only when [body] ran to the end. The cast appears two ticks after the
     * fade starts, the camera one tick later and the fade lifts one tick after that; on the way out
     * [live] appears on the third tick and the fade lifts on the fourth.
     */
    private suspend fun ProtectedAccess.cutscene(
        from: CoordGrid,
        to: CoordGrid,
        camera: SceneCamera,
        music: MusicRow,
        cast: ProtectedAccess.() -> Unit,
        live: ProtectedAccess.() -> Unit,
        overlayUp: Boolean = false,
        onReveal: () -> Unit = {},
        exitMusic: MusicRow = arenaMusic,
        holdMinimapOnExit: Boolean = true,
        repeatMusicOnReveal: Boolean = false,
        rooftops: Int = 1,
        body: suspend ProtectedAccess.() -> Unit,
    ) {
        // Live fades out before the blank box, so the fade-out is not left to lockedScene.
        if (!overlayUp) {
            fade(out = true)
            mesboxBlank()
            delay(2)
        }
        lockedScene(
            vantage = place(from),
            faceAt = place(camera.lookAt),
            camera =
                SceneCamera(
                    eye = place(camera.eye),
                    eyeHeight = camera.eyeHeight,
                    lookAt = place(camera.lookAt),
                    lookAtHeight = camera.lookAtHeight,
                    rate2 = CAMERA_RATE2,
                ),
            returnTo = place(to),
            afterPositioning = {
                clearScene()
                song(music)
                toggleMinimap()
                cast()
                delay(1)
            },
            teardown = { clearScene() },
            overlayUp = true,
            arenaPacketOrder = true,
            holdMinimapOnExit = holdMinimapOnExit,
            onReveal = onReveal,
            underFadeExit = {
                if (exitMusic == arenaMusic) song(exitMusic)
                toggleMinimap()
                delay(1)
                live()
                delay(1)
                if (holdMinimapOnExit) writeMinimapState(MinimapState.Normal)
                ifCloseChat()
            },
            onExitReveal = {
                if (exitMusic != arenaMusic || repeatMusicOnReveal) song(exitMusic)
            },
            // The music tab reads the track when the scene reopens it.
            beforeTabs = { setTrack(music) },
            rooftops = rooftops,
        ) {
            body()
            mesboxBlank()
        }
    }

    private fun ProtectedAccess.fade(out: Boolean) {
        if (out) {
            fadeOverlay(0, 255, 0, 0, FADE_CYCLES)
        } else {
            fadeOverlay(0, 0, 0, 255, FADE_CYCLES)
        }
        clearHealthHud()
    }

    private fun ProtectedAccess.song(track: MusicRow) {
        // The now playing script reads the varp, so it has to be set first.
        setTrack(track)
        musicPlayer.setCurrent(player, track)
        player.midiSong(track.midi, fadeOutSpeed = MUSIC_FADE, fadeInDelay = MUSIC_FADE)
        refreshNowPlaying()
    }

    private fun ProtectedAccess.setTrack(track: MusicRow) {
        // The varp is sent on every write, so an unchanged track is not written again.
        if (player.currentTrack != track.rowId) {
            player.currentTrack = track.rowId
        }
    }

    private suspend fun ProtectedAccess.openingScene() {
        var keysTaken = false
        var sammy: Npc? = null
        var ogre: Npc? = null
        var justin: Npc? = null
        cutscene(
            from = SAMMY_GATE,
            to = FightArenaPlaces.OGRE_SCENE_END,
            camera = SceneCamera(at(2617, 3158), 500, at(2617, 3170), 220),
            music = sceneMusic,
            cast = { sammy = actor(SAMMY_CUTSCENE, at(2616, 3167), Direction.East) },
            live = {
                if (keysTaken) {
                    populate(withKhazard = false)
                    beginFight(Opponent.Ogre)
                }
            },
            overlayUp = true,
            onReveal = { soundSynth("synth.tol_homonculus_crying") },
            repeatMusicOnReveal = true,
            // The prison view hides more roofs than the arena views that follow it.
            rooftops = PRISON_ROOFTOPS,
        ) {
            startDialogue { chatPlayer(neutral, "Alright, the coast is clear.") }
            mesboxBlank()
            anim("seq.human_opendoor_weapon")
            openSammyGate()
            delay(1)
            jump(sammy, at(2617, 3167))
            delay(2)
            soundSynth("synth.iron_door_close")
            startDialogue {
                chatPlayer(neutral, "Now, let's get you out of here.")
                chatNpcSpecific(
                    "Sammy Servil",
                    SAMMY_CUTSCENE,
                    sad,
                    "Not yet! We need to find my dad!",
                )
            }
            sammy?.walk(place(at(2617, 3160)))
            startDialogue { chatPlayer(shocked, "Sammy, wait!") }
            mesboxBlank()
            delay(1)
            walk(place(at(2617, 3164)))
            delay(2)

            fade(out = true)
            delay(2)
            clearScene()
            PathingEntityCommon.telejump(player, collision, place(at(2608, 3150)))
            walk(place(at(2605, 3153)))
            sammy = actor(SAMMY_CUTSCENE, FightArenaPlaces.SAMMY_ARENA, Direction.North)
            ogre = actor(OGRE_CUTSCENE, at(2608, 3165), Direction.West)
            actor(SCORPION_CUTSCENE, at(2608, 3159), Direction.West)
            actor(BOUNCER_CUTSCENE, at(2608, 3162), Direction.West)
            delay(1)
            writeRooftops(0)
            writeRooftops(1)
            musicPlayer.unlock(player, arenaMusic)
            // The track is written before the camera moves.
            setTrack(arenaMusic)
            camera(at(2601, 3162), 490, at(2606, 3149), 210)
            song(arenaMusic)
            delay(1)
            fade(out = false)
            delay(2)
            startDialogue {
                chatNpcSpecific("Sammy Servil", SAMMY_CUTSCENE, shocked, "Quick, help him!")
            }
            delay(1)
            mesboxBlank()
            justin = actor(JUSTIN_CUTSCENE, at(2601, 3165), Direction.East)
            camera(at(2600, 3161), 490, at(2609, 3167), 15)
            delay(1)
            releaseFromCage(ogre, 3165) {
                camMoveToV3(place(at(2600, 3157)), height = 490, rate = 2, rate2 = 0)
                camLookAtV3(place(at(2602, 3167)), height = 200, rate = 2, rate2 = 0)
            }
            delay(3)
            justin?.anim("seq.human_unarmedblock")
            ogre?.anim("seq.ogre_attack")
            soundSynth("synth.giant_attack")
            delay(1)
            justin?.let(::showJustinHit)
            soundSynth("synth.human_hit")
            delay(3)
            // The keys and the stage change together, with no suspension in between.
            if (holdsKeys() && invDel(player.inv, CELL_KEYS).success) {
                quest.advanceTo(this, SAMMY_FREED)
                keysTaken = true
            }
        }
        if (!keysTaken) {
            site.abort(player, mapClock)
        }
    }

    private suspend fun ProtectedAccess.custodyScene() {
        var saved = false
        cutscene(
            exitMusic = sceneMusic,
            // The cell exit shows the minimap with the move, not with the reveal.
            holdMinimapOnExit = false,
            from = at(2599, 3159),
            to = FightArenaPlaces.HENGRAD_CELL,
            camera = SceneCamera(at(2601, 3165), 600, at(2604, 3149), 300),
            music = sceneMusic,
            cast = {
                val justin = actor(JUSTIN_CUTSCENE, at(2598, 3159), Direction.SouthEast)
                val sammy = actor(SAMMY_CUTSCENE, at(2599, 3160), Direction.SouthEast)
                actor(GENERAL_CUTSCENE, at(2604, 3153), Direction.NorthWest)
                actor(GUARD_CUTSCENE_TWO, at(2605, 3155), Direction.NorthWest)
                actor(GUARD_CUTSCENE, at(2603, 3153), Direction.NorthWest)
                walk(place(at(2602, 3156)))
                justin?.walk(place(at(2601, 3156)))
                sammy?.walk(place(at(2602, 3157)))
            },
            live = {
                if (saved) {
                    actor(HENGRAD, at(2597, 3143), Direction.NorthWest)
                }
            },
        ) {
            delay(1)
            startDialogue { khazardTakesThePlayer() }
            quest.advanceTo(this, IN_CUSTODY)
            saved = true
            // Live sends the blank box twice here: this one and the closing one.
            mesboxBlank()
        }
        startDialogue { hengradJailTalk() }
        scorpionFight()
    }

    private suspend fun Dialogue.khazardTakesThePlayer() {
        khazard(
            quiz,
            "Well, well, well, you seem to be in quite the rush. Do you have somewhere else to " +
                "be?",
        )
        sammy(sad, "Oh no...")
        chatPlayer(angry, "General Khazard, I presume?")
        khazard(
            neutral,
            "You presume correct. I must say, I sense a great air of defiance to you. Does my " +
                "appearance not fill you with fear?",
        )
        chatPlayer(angry, "I've seen worse.")
        khazard(neutral, "How arrogant. No matter though, you will come to learn.")
        khazard(
            neutral,
            "Now, despite your entertaining show, the two individuals you are attempting to " +
                "leave with are my property.",
        )
        chatPlayer(angry, "They belong to nobody!")
        khazard(
            happy,
            "Ha! Well if their freedom is so valuable to you, how about a trade? Fight in my " +
                "arena, and if you win, I'll let them go.",
        )
        chatPlayer(angry, "And what if I refuse your offer?")
        // UNVERIFIED: pronoun variants other than "him" (wiki description)
        val captive =
            when (player.appearance.subjectPronoun()) {
                "He" -> "him"
                "She" -> "her"
                else -> "them"
            }
        khazard(
            happy,
            "Well... I wasn't actually giving you a choice. Guards, take $captive to the cells.",
        )
    }

    private suspend fun ProtectedAccess.scorpionFight() {
        if (player.arenaScorpionIntro) {
            populate(withKhazard = true)
            beginFight(Opponent.Scorpion)
            return
        }
        var guard: Npc? = null
        var scorpion: Npc? = null
        cutscene(
            from = at(2608, 3150),
            to = FightArenaPlaces.ARENA_SPOT,
            camera = SceneCamera(at(2601, 3164), 600, at(2605, 3149), 400),
            music = arenaMusic,
            cast = {
                guard = actor(GUARD_CUTSCENE_TWO, at(2609, 3149), Direction.NorthWest)
                scorpion = actor(SCORPION_CUTSCENE, at(2608, 3159), Direction.West)
                actor(BOUNCER_CUTSCENE, at(2608, 3162), Direction.West)
                onlookers()
                walk(place(at(2606, 3152)))
            },
            live = {
                populate(withKhazard = true)
                beginFight(Opponent.Scorpion)
            },
            onReveal = { jump(guard, at(2607, 3151)) },
            repeatMusicOnReveal = true,
        ) {
            jump(guard, at(2605, 3153))
            walk(place(at(2604, 3155)))
            delay(2)
            startDialogue {
                khazard(
                    happy,
                    "Now watch closely, friends. I fear this may be where your protector dies.",
                )
                justin(sad, "Ignore him! You can do it!")
            }
            delay(1)
            mesboxBlank()
            camera(at(2601, 3156), 500, at(2609, 3161), 100)
            delay(1)
            releaseFromCage(scorpion, 3159)
            player.arenaScorpionIntro = true
        }
    }

    private suspend fun ProtectedAccess.bouncerFight() {
        if (player.arenaBouncerIntro) {
            populate(withKhazard = true)
            beginFight(Opponent.Bouncer)
            return
        }
        var bouncer: Npc? = null
        cutscene(
            from = FightArenaPlaces.ARENA_SPOT,
            to = FightArenaPlaces.ARENA_SPOT,
            camera = SceneCamera(at(2601, 3159), 460, at(2609, 3164), 60),
            music = arenaMusic,
            cast = {
                onlookers()
                bouncer = actor(BOUNCER_CUTSCENE, at(2608, 3162), Direction.West)
            },
            live = {
                populate(withKhazard = true)
                beginFight(Opponent.Bouncer)
            },
        ) {
            startDialogue {
                khazard(
                    happy,
                    "Impressive, but now for a proper challenge. Time for my puppy. Bring on " +
                        "Bouncer!",
                )
            }
            delay(1)
            mesboxBlank()
            delay(1)
            releaseFromCage(bouncer, 3162)
            player.arenaBouncerIntro = true
        }
    }

    /**
     * After Bouncer: Khazard lets the Servils go and comes for the player. The stage moves on
     * to [KHAZARD_FIGHT] when the Servils are led out.
     */
    private suspend fun ProtectedAccess.khazardConfrontation() {
        if (quest.stage(player) != BOUNCER_DEFEATED) {
            beginFight(Opponent.General)
            return
        }
        var sammy: Npc? = null
        var justin: Npc? = null
        var guard: Npc? = null
        cutscene(
            from = at(2601, 3159),
            to = FightArenaPlaces.KHAZARD_SCENE_END,
            camera = SceneCamera(at(2599, 3164), 590, at(2603, 3149), 390),
            music = arenaMusic,
            cast = {
                actor(GENERAL_CUTSCENE, FightArenaPlaces.GENERAL_ARENA, Direction.North)
                guard = actor(GUARD_CUTSCENE, at(2606, 3154), Direction.NorthWest)
                sammy = actor(SAMMY_CUTSCENE, at(2603, 3153), Direction.North)
                justin = actor(JUSTIN_CUTSCENE, at(2602, 3153), Direction.North)
                walk(place(at(2601, 3156)))
            },
            live = {
                if (quest.stage(player) == KHAZARD_FIGHT) {
                    beginFight(Opponent.General)
                }
            },
        ) {
            delay(1)
            startDialogue { khazardTurnsOnThePlayer() }
            jump(sammy, at(2605, 3153))
            jump(justin, at(2604, 3153))
            mesboxBlank()
            delay(2)
            jump(sammy, at(2606, 3152))
            jump(justin, at(2605, 3153))
            delay(1)
            quest.advanceTo(this, KHAZARD_FIGHT)
            jump(guard, at(2604, 3154))
            jump(sammy, at(2608, 3150))
            jump(justin, at(2607, 3151))
        }
    }

    private suspend fun Dialogue.khazardTurnsOnThePlayer() {
        khazard(angry, "Bouncer! No!")
        khazard(angry, "You monster! You'll pay for what you've done!")
        chatPlayer(
            angry,
            "I only did what you asked. I fought in your arena. Now let the Servils go.",
        )
        khazard(
            angry,
            "Fine! I am not a coward who makes false promises. I have no need of them anyway. " +
                "You on the other hand, won't be going anywhere.",
        )
        khazard(
            angry,
            "Guard, escort the Servils out. I'll take great pleasure in dealing with this one " +
                "myself!",
        )
        sammy(sad, "Don't try to fight him! Just run!")
    }

    private suspend fun ProtectedAccess.generalDefeated() {
        delay(1)
        // UNVERIFIED: dialogue expressions (wiki description)
        startDialogue {
            khazard(neutral, "Going somewhere?")
            chatPlayer(shocked, "But... I killed you!")
            khazard(
                laugh,
                "Ha! Arrogant fool! You think you can kill me? I am General Khazard! My power is " +
                    "absolute!",
            )
            khazard(
                neutral,
                "Now, part of me would very much like to kill you for what you've done today, " +
                    "but let it be known that I am not without generosity.",
            )
            khazard(
                neutral,
                "You proved yourself in battle against me. That is something few can boast of. " +
                    "For that, you may leave. However, if you ever oppose me again, I won't " +
                    "hesitate to wipe you from existence!",
            )
            khazard(
                neutral,
                "Now go. I have business to attend to elsewhere that is far more important than " +
                    "you.",
            )
        }
        ifCloseChat()
        site.leave(this, FightArenaPlaces.ARENA_EXIT)
    }

    private fun ProtectedAccess.beginFight(opponent: Opponent) {
        val (type, at) =
            when (opponent) {
                Opponent.Ogre -> OGRE to FightArenaPlaces.OGRE_FIGHT
                Opponent.Scorpion -> SCORPION to FightArenaPlaces.SCORPION_FIGHT
                Opponent.Bouncer -> BOUNCER to FightArenaPlaces.BOUNCER_FIGHT
                Opponent.General -> GENERAL to FightArenaPlaces.GENERAL_FIGHT
            }
        // A setup that was cut short and is retried must not field a second opponent.
        if (site.npcsOf(player).any { it.type.id == type.asRSCM(RSCMType.NPC) }) {
            return
        }
        val face = if (opponent == Opponent.General) Direction.North else Direction.West
        val npc = site.spawn(player, type, at, face) ?: return
        site.engage(npc, player)
    }

    private fun ProtectedAccess.populate(withKhazard: Boolean) {
        actor(SAMMY_PROP, FightArenaPlaces.SAMMY_ARENA, Direction.North)
        if (withKhazard) {
            actor(GENERAL_PROP, FightArenaPlaces.GENERAL_ARENA, Direction.North)
            actor(JUSTIN, FightArenaPlaces.JUSTIN_KHAZARD, Direction.North)
            actor(FAMILY_GUARD, FightArenaPlaces.FAMILY_GUARD, Direction.NorthWest)
        } else {
            actor(JUSTIN, FightArenaPlaces.JUSTIN_ARENA, Direction.East)
        }
    }

    private fun ProtectedAccess.onlookers() {
        actor(SAMMY_CUTSCENE, at(2603, 3153), Direction.North)
        actor(JUSTIN_CUTSCENE, at(2602, 3153), Direction.North)
        actor(GENERAL_CUTSCENE, FightArenaPlaces.GENERAL_ARENA, Direction.North)
        actor(GUARD_CUTSCENE, at(2606, 3154), Direction.NorthWest)
    }

    private fun ProtectedAccess.actor(type: String, at: CoordGrid, face: Direction): Npc? =
        site.spawn(player, type, at, face)

    private fun ProtectedAccess.clearScene() {
        site.npcsOf(player).toList().forEach(site::remove)
    }

    private fun ProtectedAccess.place(at: CoordGrid): CoordGrid =
        checkNotNull(site.resolve(player, at)) { "No arena tile for $at" }

    private fun ProtectedAccess.camera(
        eye: CoordGrid,
        eyeHeight: Int,
        lookAt: CoordGrid,
        lookAtHeight: Int,
    ) {
        camMoveToV3(place(eye), height = eyeHeight, rate = CAMERA_RATE, rate2 = CAMERA_RATE2)
        camLookAtV3(place(lookAt), height = lookAtHeight, rate = CAMERA_RATE, rate2 = CAMERA_RATE2)
    }

    private fun ProtectedAccess.openSammyGate() {
        swingLeaf(at(2617, 3167), LocAngle.West, PRISON_GATE_LEAF, turns = 1, leafFirst = false)
        soundSynth("synth.iron_door_open")
    }

    /**
     * The two leaves of the cage at [z] swing out into the pit, [npc] comes out in three steps and
     * the leaves close again before the last one.
     */
    private suspend fun ProtectedAccess.releaseFromCage(
        npc: Npc?,
        z: Int,
        onSecondStep: () -> Unit = {},
    ) {
        swingLeaf(at(2606, z + 1), LocAngle.East, CAGE_LEAF, turns = 3, leafFirst = true)
        swingLeaf(at(2606, z), LocAngle.East, CAGE_LEAF_RIGHT, turns = 1, leafFirst = true)
        soundSynth("synth.iron_door_open")
        jump(npc, at(2606, z))
        delay(2)
        jump(npc, at(2604, z))
        onSecondStep()
        delay(1)
        soundSynth("synth.iron_door_close")
        delay(1)
        jump(npc, at(2602, z))
    }

    private fun ProtectedAccess.jump(npc: Npc?, to: CoordGrid) {
        npc?.telejump(collision, place(to))
    }

    private fun showJustinHit(justin: Npc) {
        val hit = "hitmark.regular_damage_tint".asRSCM(RSCMType.HITMARK)
        val bar = "headbar.health_30".asRSCM(RSCMType.HEADBAR)
        justin.showHitmark(Hitmark.fromNoSource(hit, hit, hit, damage = 6, delay = 0))
        justin.showHeadbar(
            Headbar.fromNoSource(bar, bar, startFill = 21, endFill = 21, startTime = 0, endTime = 0)
        )
    }

    private fun ProtectedAccess.swingLeaf(
        closed: CoordGrid,
        angle: LocAngle,
        leaf: String,
        turns: Int,
        leafFirst: Boolean,
    ) {
        locRepo.swing(
            place(closed),
            LocShape.WallStraight,
            angle,
            leaf,
            turns,
            openTicks = LOC_OPEN_TICKS,
            cover = INVISIBLE_WALL,
            leafFirst = leafFirst,
        )
    }

    private suspend fun Dialogue.khazard(mesanim: MesAnimType, text: String) =
        chatNpcSpecific("General Khazard", GENERAL_CUTSCENE, mesanim, text)

    private suspend fun Dialogue.sammy(mesanim: MesAnimType, text: String) =
        chatNpcSpecific("Sammy Servil", SAMMY_CUTSCENE, mesanim, text)

    private suspend fun Dialogue.justin(mesanim: MesAnimType, text: String) =
        chatNpcSpecific("Justin Servil", JUSTIN_CUTSCENE, mesanim, text)

    private suspend fun Dialogue.hengrad(mesanim: MesAnimType, text: String) =
        chatNpcSpecific("Hengrad", HENGRAD, mesanim, text)

    private fun at(x: Int, z: Int): CoordGrid = CoordGrid(x, z, 0)

    companion object {
        const val SAMMY_PROP = "npc.sammy_servil_vis_noop"
        const val SAMMY_HEAD = "npc.sammy_servil"
        const val SAMMY_CUTSCENE = "npc.sammy_servil_cutscene"
        const val JUSTIN = "npc.justin_servil_vis"
        const val JUSTIN_CUTSCENE = "npc.justin_servil_cutscene"
        const val GENERAL_PROP = "npc.general_khazard_vis"
        const val GENERAL_CUTSCENE = "npc.general_khazard_cutscene"
        const val GENERAL = "npc.general_khazard"
        const val FAMILY_GUARD = "npc.arena_guard_family_vis"
        const val GUARD_CUTSCENE = "npc.arena_guard4_cutscene"
        const val GUARD_CUTSCENE_TWO = "npc.arena_guard5_cutscene"
        const val HENGRAD = "npc.hengrad"
        const val OGRE_CUTSCENE = "npc.arena_ogre_cutscene"
        const val SCORPION_CUTSCENE = "npc.arena_scorpion_cutscene"
        const val BOUNCER_CUTSCENE = "npc.arena_bouncer_cutscene"
        const val OGRE = "npc.arena_ogre"
        const val SCORPION = "npc.arena_scorpion"
        const val BOUNCER = "npc.arena_bouncer"

        private const val INVISIBLE_WALL = "loc.invisable_nonblocking_wall_noshadow"
        private const val PRISON_GATE_LEAF = "loc.arena_prisondoor_noop"
        private const val CAGE_LEAF = "loc.arena_inactivegate"
        private const val CAGE_LEAF_RIGHT = "loc.arena_inactivegate_r"
        private const val LOC_OPEN_TICKS = 3
        private const val MUSIC_FADE = 60
        private const val PRISON_ROOFTOPS = 2
        private const val FADE_CYCLES = 50
        private const val CAMERA_RATE = 232
        private const val CAMERA_RATE2 = 100

        private val SAMMY_GATE = CoordGrid(2617, 3168, 0)
    }
}
