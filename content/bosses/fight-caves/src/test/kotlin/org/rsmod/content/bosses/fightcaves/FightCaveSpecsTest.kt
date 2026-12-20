package org.rsmod.content.bosses.fightcaves

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.bosses.spec.BossSpec
import org.rsmod.api.bosses.spec.Condition
import org.rsmod.api.bosses.spec.Effect
import org.rsmod.api.bosses.spec.HitType
import org.rsmod.api.bosses.spec.ImpactRounding
import org.rsmod.api.bosses.spec.TargetExpr
import org.rsmod.api.bosses.validation.SpecValidator

class FightCaveSpecsTest {
    @Test
    fun `every monster spec is valid`() {
        for (spec in fightCaveSpecs(Condition.Always)) {
            val errors = SpecValidator.validate(spec)
            assertTrue(errors.isEmpty(), "${spec.npcTypes}: $errors")
        }
    }

    @Test
    fun `every fight cave npc has a spec`() {
        val covered = fightCaveSpecs(Condition.Always).flatMap { it.npcTypes }
        val expected =
            listOf("1a", "1b", "2a", "2b", "2spawn", "3a", "3b", "4a", "4b", "5a", "5b", "boss", "boss_cleric")
                .map { "npc.tzhaar_fightcave_swarm_$it" }
        assertEquals(expected.sorted(), covered.sorted())
    }

    @Test
    fun `Jad samples protection at the end of the tell before each hit lands`() {
        val abilities = tzTokJadSpec().abilities

        assertJadHit(abilities.getValue("bite"), HitType.Melee, prayerTick = 0, hitTick = 0)
        assertJadHit(abilities.getValue("fire"), HitType.Magic, prayerTick = 3, hitTick = 4)
        assertJadHit(abilities.getValue("boulder"), HitType.Ranged, prayerTick = 3, hitTick = 5)
    }

    @Test
    fun `wave bolts check prayer at launch and hit on the tick their flight ends`() {
        assertWaveProjectile(tokXilSpec(), "spines", centreDistance = 3, endCycle = 56)
        assertWaveProjectile(ketZekSpec(), "fireball", centreDistance = 7, endCycle = 84)
        assertWaveProjectile(ketZekSpec(), "fireball", centreDistance = 17, endCycle = 164)
    }

    private fun assertWaveProjectile(spec: BossSpec, ability: String, centreDistance: Int, endCycle: Int) {
        val timeline = spec.abilities.getValue(ability) as Effect.Sequence
        val projectile = timeline.effects.filterIsInstance<Effect.Projectile>().single()
        val config = checkNotNull(projectile.config)
        assertEquals(TargetExpr.Centre, projectile.from)
        assertEquals(endCycle, config.startDelay + config.travelTime + centreDistance * config.stepMultiplier)
        assertEquals(ImpactRounding.FlightEnd, projectile.impactRounding)
        assertFalse(projectile.resolveOnImpact)
    }

    private fun assertJadHit(ability: Effect, type: HitType, prayerTick: Int, hitTick: Int) {
        val timeline = (ability as Effect.Sequence).effects
        var tick = 0
        val hits = mutableListOf<Pair<Int, Effect.Hit>>()
        for (effect in timeline) {
            when (effect) {
                is Effect.Wait -> tick += effect.ticks
                is Effect.Hit -> hits += tick to effect
                is Effect.Whenever ->
                    (effect.then as Effect.Sequence).effects.filterIsInstance<Effect.Hit>().forEach {
                        hits += tick to it
                    }
                else -> Unit
            }
        }
        val (queuedTick, hit) = hits.single()
        assertEquals(type, hit.type)
        assertEquals(prayerTick, queuedTick)
        // Player queues decrement once on the tick the hit is queued.
        assertEquals(hitTick, queuedTick + hit.delay.coerceAtLeast(1) - 1)
        assertFalse(hit.resolveOnImpact)
    }
}
