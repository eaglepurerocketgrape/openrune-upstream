package org.rsmod.content.bosses.smokedevil

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.bosses.spec.AccuracyKind
import org.rsmod.api.bosses.spec.DamageExpr
import org.rsmod.api.bosses.spec.Effect
import org.rsmod.api.bosses.spec.HitType
import org.rsmod.api.bosses.validation.SpecValidator

class ThermonuclearSpecTest {
    @Test
    fun `thermy spec is valid`() {
        val errors = SpecValidator.validate(thermySpec())
        assertTrue(errors.isEmpty(), "$errors")
    }

    @Test
    fun `smoke attacks every two ticks and ignores protection prayer`() {
        val spec = thermySpec()
        val smoke = spec.abilities.getValue("smoke") as Effect.Sequence
        val hit = smoke.effects.filterIsInstance<Effect.Projectile>().single().hit
        assertNotNull(hit)
        assertEquals(2, spec.stats.attackRate)
        assertEquals(HitType.Typeless, hit!!.type)
        assertEquals(DamageExpr.Accuracy(DamageExpr.Roll(0..8), kind = AccuracyKind.MagicalRanged), hit.damage)
    }
}
