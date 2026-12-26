package org.rsmod.content.areas.wilderness

import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.api.death.PvPAttackValidateResult
import org.rsmod.game.entity.Player

class WildernessPvPHookTest {
    @Test
    fun `attacker outside the Wilderness gets an unfiltered refusal`() {
        val hook = WildernessPvPHook(mockk())

        assertEquals(
            PvPAttackValidateResult.Deny(
                "You can't attack players when you're not in the Wilderness.",
                filterable = false,
            ),
            hook.validate(Player(), Player()),
        )
    }
}
