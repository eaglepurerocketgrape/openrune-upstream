package org.rsmod.content.slayer.requirements

import jakarta.inject.Inject
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.config.SlayerTaskCredit
import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.NpcAttackValidateResult
import org.rsmod.api.player.dialogue.mesanims
import org.rsmod.content.slayer.core.SlayerTaskManager
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

class SlayerTaskLockAttackHook @Inject constructor(private val areas: AreaChecker) :
    NpcAttackValidateHook {
    override fun validate(player: Player, npc: Npc): NpcAttackValidateResult {
        if (areas.inArea(SMOKE_DEVIL_DUNGEON, npc.coords) && npc.visType.gameval in SMOKE_DEVILS) {
            if (SlayerTaskManager.isTaskKill(player, npc)) return NpcAttackValidateResult.Pass
            // TODO(content): [diary:western_provinces] Allow the diary's one off-task boss kill.
            return BREIVE_DENIAL
        }
        if (!areas.inArea(KRAKEN_COVE, npc.coords)) return NpcAttackValidateResult.Pass
        if (TENTACLE_MARKER in npc.visType.internalName) return NpcAttackValidateResult.Pass
        if (SlayerTaskCredit.counts(npc.visType, SlayerTaskCredit.taskKey(player))) {
            return NpcAttackValidateResult.Pass
        }
        // TODO(content): [verify:in_game] Confirm Lieve's game message and chat head.
        return NpcAttackValidateResult.Deny(messageFor(npc))
    }

    private fun messageFor(npc: Npc): String =
        if (npc.visType.internalName.startsWith(KRAKEN_PREFIX)) KRAKEN_MESSAGE else FIEND_MESSAGE

    private companion object {
        const val KRAKEN_COVE = "area.kraken_cove"
        const val KRAKEN_PREFIX = "npc.slayer_kraken"
        const val TENTACLE_MARKER = "_tentacle"
        const val KRAKEN_MESSAGE = "Oi, I'm Lieve McCracken and I say leave m' Kraken alone!"
        const val FIEND_MESSAGE = "Oi, I'm Lieve, and I say leave it!"
        const val SMOKE_DEVIL_DUNGEON = "area.yanille_underground"
        val SMOKE_DEVILS = setOf("npc.smoke_devil", "npc.smoke_devil_boss", "npc.superior_smoke_devil")
        val BREIVE_DENIAL = NpcAttackValidateResult.Deny(
            "Breive wants you to stick to your Slayer assignments."
        ) {
            chatNpcSpecific(
                "Breive",
                "npc.smoke_devil_guardian",
                mesanims.confused,
                "<col=0000ff>*cough*</col> that isn't your assignment <col=0000ff>*wheeze*</col>",
            )
        }
    }
}
