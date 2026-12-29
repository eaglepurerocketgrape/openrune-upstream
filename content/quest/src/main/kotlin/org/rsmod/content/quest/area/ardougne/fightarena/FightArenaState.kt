package org.rsmod.content.quest.area.ardougne.fightarena

import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.player.vars.boolVarp
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

var Player.arenaMetSammy: Boolean by boolVarBit("varbit.arenaquest_met_sammy")
var Player.arenaScorpionIntro: Boolean by boolVarBit("varbit.arenaquest_scorpion_cutscene")
var Player.arenaBouncerIntro: Boolean by boolVarBit("varbit.arenaquest_bouncer_cutscene")
var Player.arenaKhazardBeaten: Boolean by boolVarp("varp.fight_arena_khazard_beaten")
var Player.arenaTriedDoor: Boolean by boolVarBit("varbit.arenaquest_attempted_entry")

val Player.wearingKhazardArmour: Boolean
    get() =
        worn.count(FightArenaQuest.KHAZARD_HELMET) > 0 &&
            worn.count(FightArenaQuest.KHAZARD_PLATEMAIL) > 0

object FightArenaPlaces {
    val HENGRAD_CELL = CoordGrid(2598, 3143, 0)

    val ARENA_EXIT = CoordGrid(2607, 3151, 0)

    val ARENA_ENTRY = CoordGrid(2604, 3155, 0)
    val ARENA_DOOR = CoordGrid(2606, 3152, 0)
    val SAMMY_CELL = CoordGrid(2616, 3168, 0)

    val OGRE_SCENE_END = CoordGrid(2605, 3153, 0)
    val ARENA_SPOT = CoordGrid(2604, 3155, 0)
    val KHAZARD_SCENE_END = CoordGrid(2601, 3156, 0)

    val SAMMY_ARENA = CoordGrid(2603, 3153, 0)
    val JUSTIN_ARENA = CoordGrid(2600, 3166, 0)
    val JUSTIN_KHAZARD = CoordGrid(2602, 3153, 0)
    val GENERAL_ARENA = CoordGrid(2600, 3153, 0)
    val FAMILY_GUARD = CoordGrid(2606, 3154, 0)

    val OGRE_FIGHT = CoordGrid(2602, 3165, 0)
    val SCORPION_FIGHT = CoordGrid(2601, 3159, 0)
    val BOUNCER_FIGHT = CoordGrid(2603, 3162, 0)
    val GENERAL_FIGHT = GENERAL_ARENA

    const val ARENA_REGION_ID = 10289
}
