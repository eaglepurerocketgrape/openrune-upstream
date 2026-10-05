package org.rsmod.content.quest.area.ardougne.fightarena

import jakarta.inject.Inject
import org.rsmod.api.death.DeathGrave
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathDrops.Companion.DROP_DURATION_PVP_EXTERNAL
import org.rsmod.api.death.PlayerDeathDrops.Companion.DROP_DURATION_STANDARD
import org.rsmod.api.death.PlayerDeathDrops.Companion.PVP_REVEAL_DELAY
import org.rsmod.api.death.PlayerDeathDrops.Companion.standardKeepCount
import org.rsmod.api.death.PlayerDeathDrops.Companion.ultimateIronmanPile
import org.rsmod.api.death.PlayerDeathDrops.Companion.wildernessKeepCount
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.UntradeableHandling

class FightArenaDeathHook @Inject constructor(private val site: ArenaSite) : PlayerDeathHook {
    override val priority: Int = 10

    override fun handleDeath(context: PlayerDeathContext): PlayerDeathHandling? {
        if (!site.isInside(context.player)) {
            return null
        }
        // UNVERIFIED: Exact recovery tile outside the instance (wiki description).
        val exit = FightArenaPlaces.ArenaExit
        val pvp = context.isPvpDeath
        if (context.isUIM && !pvp) return ultimateIronmanPile(context.player, exit)
        return PlayerDeathHandling(
            keepCount =
                if (pvp) wildernessKeepCount(context.isSkulled, context.hasProtectItem)
                else standardKeepCount(context.hasProtectItem),
            dropReceiver = if (pvp) context.killer ?: context.player else context.player,
            dropDuration = if (pvp) DROP_DURATION_PVP_EXTERNAL else DROP_DURATION_STANDARD,
            revealDelay = PVP_REVEAL_DELAY,
            supplyPile = false,
            untradeableHandling = UntradeableHandling.DROP,
            grave = if (pvp) null else DeathGrave(coords = exit),
            dropCoords = exit,
        )
    }
}
