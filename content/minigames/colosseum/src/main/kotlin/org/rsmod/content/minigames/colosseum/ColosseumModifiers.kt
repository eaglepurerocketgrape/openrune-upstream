package org.rsmod.content.minigames.colosseum

// [id] is the modifier's struct id (param 1895) and [glory] its glory points (param 1903).
// UNVERIFIED: how the per-modifier glory points sum into a wave's glory (guess)
// TODO: the remaining modifiers (Mantimayhem, Reentry, Bees!, Volatility, Blasphemy, Relentless,
//  Totemic, Doom, Solarflare, Myopia, Frailty) have no effect here yet, so they are never offered
internal enum class ColosseumModifier(val id: Int, val glory: Int) {
    Quartet(6, 100),
    DynamicDuo(9, 150),
    RedFlag(13, 250),
    ;

    companion object {
        fun offers(taken: Set<ColosseumModifier>, pick: (Int) -> Int): List<ColosseumModifier> {
            val left = entries.filter { it !in taken }.toMutableList()
            val offers = ArrayList<ColosseumModifier>()
            while (left.isNotEmpty() && offers.size < OFFER_COUNT) offers += left.removeAt(pick(left.size))
            return offers
        }

        /** The bitmask the intermission client script reads: bit `id` per active modifier. */
        fun mask(active: Set<ColosseumModifier>): Int = active.fold(0) { acc, it -> acc or (1 shl it.id) }

        const val OFFER_COUNT = 3
    }
}
