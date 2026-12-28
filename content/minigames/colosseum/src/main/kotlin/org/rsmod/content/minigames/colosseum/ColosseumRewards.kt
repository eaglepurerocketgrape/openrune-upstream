package org.rsmod.content.minigames.colosseum

internal object ColosseumRewards {
    class Reward(val obj: String, val count: Int)

    const val FIRST_UNIQUE_WAVE = 4
    const val TONALZTICS_WAVE = 7
    const val SPLINTERS = "obj.sunfiresplinter"
    const val QUIVER = "obj.dizanas_quiver_uncharged"
    const val PET = "obj.solhereditpet"

    // UNVERIFIED: splinter quantity per wave (wiki description)
    private const val SPLINTER_BASE = 50
    private const val SPLINTER_PER_WAVE = 35
    private const val SPLINTER_SPREAD = 50

    // UNVERIFIED: unique chance per wave, 1/90 at wave 4 improving to 1/30 (guess)
    private const val UNIQUE_BASE_ODDS = 90
    private const val UNIQUE_ODDS_STEP = 7
    private const val UNIQUE_MIN_ODDS = 30

    // UNVERIFIED: Smol Heredit chance on the Sol Heredit kill (wiki description)
    private const val PET_ODDS = 200

    private const val WAVE_BONUS = 100
    private const val FINAL_WAVE = 12
    private const val FINAL_WAVE_BONUS = 1000
    private const val SPEED_BONUS_TICKS = 500

    private val armour = listOf("obj.sunfire_helm", "obj.sunfire_body", "obj.sunfire_legs")
    private const val ECHO_CRYSTAL = "obj.echo_crystal"
    private const val TONALZTICS = "obj.tonalztics_of_ralos_uncharged"

    // TODO: roll through the shared drop table system once it can take the run's random source
    fun forWave(wave: Int, roll: (Int) -> Int): List<Reward> {
        val rewards = ArrayList<Reward>()
        rewards += Reward(SPLINTERS, SPLINTER_BASE + SPLINTER_PER_WAVE * wave + roll(SPLINTER_SPREAD))
        if (wave < FIRST_UNIQUE_WAVE) return rewards
        val odds = (UNIQUE_BASE_ODDS - UNIQUE_ODDS_STEP * (wave - FIRST_UNIQUE_WAVE)).coerceAtLeast(UNIQUE_MIN_ODDS)
        if (roll(odds) != 0) return rewards
        // UNVERIFIED: unique pool weights, equal per item (guess)
        val uniques = armour + ECHO_CRYSTAL + if (wave >= TONALZTICS_WAVE) listOf(TONALZTICS) else emptyList()
        rewards += Reward(uniques[roll(uniques.size)], 1)
        return rewards
    }

    fun completion(roll: (Int) -> Int): List<Reward> {
        val rewards = arrayListOf(Reward(QUIVER, 1))
        if (roll(PET_ODDS) == 0) rewards += Reward(PET, 1)
        return rewards
    }

    /**
     * Glory for one cleared wave, as summed by the client's reward summary: wave clear, speed,
     * modifier choice and damage-free bonuses. [waveTicks] is the fight duration (0 if unknown) and
     * [damageTaken] the damage taken in that wave.
     */
    fun glory(
        wave: Int,
        modifiers: Set<ColosseumModifier>,
        waveTicks: Int = 0,
        damageTaken: Int = 1,
    ): Int {
        val clear = WAVE_BONUS * wave + if (wave == FINAL_WAVE) FINAL_WAVE_BONUS else 0
        val speed = if (waveTicks in 1 until SPEED_BONUS_TICKS) (SPEED_BONUS_TICKS - waveTicks) * wave else 0
        // UNVERIFIED: per-modifier glory points (guess)
        val modifier = modifiers.sumOf { it.glory }
        val flawless = if (damageTaken <= 0) WAVE_BONUS * wave else 0
        return clear + speed + modifier + flawless
    }
}
