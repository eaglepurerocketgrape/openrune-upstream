package org.rsmod.api.death

import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj

/**
 * Takes a storage item's contents out on death, for the "Always empty ... on death" settings and
 * PvP deaths. Runs after the carried items are split, so [selected] tells whether the storage item
 * itself is kept. Anything the hook does not return stays in the storage item.
 *
 * TODO(content): [system:rune_pouch] `varbit.emptyondeath_runepouch`.
 * TODO(content): [system:essence_pouch] `varbit.emptyondeath_essencepouch`.
 * TODO(content): [system:bolt_pouch] `varbit.emptyondeath_boltpouch`.
 * TODO(content): [system:herb_sack] `varbit.emptyondeath_herbsack`.
 * TODO(content): [system:seed_box] `varbit.emptyondeath_seedbox`.
 */
public fun interface PlayerDeathStorageHook {
    public fun empty(
        player: Player,
        isPvpDeath: Boolean,
        selected: PlayerDeathDrops.DeathDropResult,
        handling: PlayerDeathHandling,
    ): List<InvObj>
}
