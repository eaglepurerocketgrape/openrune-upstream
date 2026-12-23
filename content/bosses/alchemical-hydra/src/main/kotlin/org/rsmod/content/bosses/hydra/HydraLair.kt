package org.rsmod.content.bosses.hydra

import org.rsmod.map.CoordGrid

internal object HydraLair {
    const val SLAYER_LEVEL = 95

    val OUTSIDE = CoordGrid(1351, 10250, 0)
    val INSIDE = CoordGrid(1356, 10259, 0)
    val SPAWN = CoordGrid(1364, 10265, 0)
    val CLIMB_SOUTH = CoordGrid(1351, 10250, 0)
    val CLIMB_NORTH = CoordGrid(1351, 10252, 0)

    val CORNERS =
        listOf(
            CoordGrid(1357, 10257, 0),
            CoordGrid(1375, 10257, 0),
            CoordGrid(1358, 10278, 0),
            CoordGrid(1375, 10278, 0),
        )
    val CENTRE = CoordGrid(1364, 10265, 0)

    const val MIN_X = 1356
    const val MAX_X = 1377
    const val MIN_Z = 10257
    const val MAX_Z = 10278
}

internal enum class HydraVent(val tile: CoordGrid, val loc: String) {
    Red(CoordGrid(1371, 10263, 0), "loc.karuulm_hydra_room_floor_vent_middle_red"),
    Green(CoordGrid(1371, 10272, 0), "loc.karuulm_hydra_room_floor_vent_middle_green"),
    Blue(CoordGrid(1362, 10272, 0), "loc.karuulm_hydra_room_floor_vent_middle_blue"),
}

internal enum class HydraPhase(
    val npc: String,
    val transition: String?,
    val weakness: HydraVent?,
    val floor: Int,
    val rangedSeq: String,
    val magicSeq: String,
    val switchSeq: String,
    val specialSeq: String,
    val transitionSeq: String,
    val spawnSeq: String?,
) {
    Serpentine(
        "npc.hydraboss", "npc.hydraboss_p1_transition", HydraVent.Red, 825,
        "seq.hydra_stage_1_attack_ranged", "seq.hydra_stage_1_attack_magic", "seq.hydra_stage_1_switch_attack",
        "seq.hydra_stage_1_attack_special", "seq.hydra_stage_1_death", null,
    ),
    Electric(
        "npc.hydraboss_4", "npc.hydraboss_p2_transition", HydraVent.Green, 550,
        "seq.hydra_stage_2_attack_ranged", "seq.hydra_stage_2_attack_magic", "seq.hydra_stage_2_switch_attack",
        "seq.hydra_stage_2_attack_special", "seq.hydra_stage_2_death", "seq.hydra_stage_2_spawn",
    ),
    Flame(
        "npc.hydraboss_3", "npc.hydraboss_p3_transition", HydraVent.Blue, 275,
        "seq.hydra_stage_3_attack_ranged", "seq.hydra_stage_3_attack_magic", "seq.hydra_stage_3_switch_attack",
        "seq.hydra_stage_3_attack_special", "seq.hydra_stage_3_death", "seq.hydra_stage_3_spawn",
    ),
    Enraged(
        "npc.hydraboss_2", null, null, 0,
        "seq.hydra_stage_4_attack_ranged", "seq.hydra_stage_4_attack_magic", "seq.hydra_stage_4_switch_attack",
        "seq.hydra_stage_4_attack_magic", "seq.hydra_stage_4_death", "seq.hydra_stage_4_spawn",
    );

    val next: HydraPhase?
        get() = entries.getOrNull(ordinal + 1)
}
