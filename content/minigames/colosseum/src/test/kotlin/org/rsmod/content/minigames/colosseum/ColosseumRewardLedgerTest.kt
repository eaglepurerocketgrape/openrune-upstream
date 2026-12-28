package org.rsmod.content.minigames.colosseum

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.content.minigames.colosseum.ColosseumRewards.Reward

class ColosseumRewardLedgerTest {
    private fun pool() = mutableListOf(Reward("a", 3), Reward("b", 1), Reward("a", 2))

    private fun MutableList<Reward>.counts() = groupBy { it.obj }.mapValues { e -> e.value.sumOf { it.count } }

    @Test
    fun `merge keeps totals`() {
        val pool = pool()
        RewardLedger.merge(pool)
        assertEquals(mapOf("a" to 5, "b" to 1), pool.counts())
        assertEquals(2, pool.size)
    }

    @Test
    fun `partial delivery leaves exactly the remainder in the pool`() {
        val pool = pool()
        RewardLedger.merge(pool)
        val given = HashMap<String, Int>()
        RewardLedger.takeAll(pool) { obj, count ->
            val room = if (obj == "a") 2 else count
            given.merge(obj, room, Int::plus)
            room
        }
        assertEquals(mapOf("a" to 2, "b" to 1), given)
        assertEquals(mapOf("a" to 3), pool.counts())
    }

    @Test
    fun `claim then discard never pays twice and never loses a delivered item`() {
        val pool = pool()
        RewardLedger.merge(pool)
        var delivered = 0
        assertEquals(2, RewardLedger.take(pool, "a", 2) { _, c -> delivered += c; c })
        assertEquals(0, RewardLedger.take(pool, "a", 0) { _, c -> delivered += c; c })
        assertEquals(4, RewardLedger.discard(pool))
        assertEquals(0, RewardLedger.discard(pool))
        assertEquals(0, RewardLedger.take(pool, "a", 3) { _, c -> delivered += c; c })
        assertEquals(2, delivered)
        assertEquals(emptyMap<String, Int>(), pool.counts())
    }

    @Test
    fun `full inventory keeps items in the chest`() {
        val pool = pool()
        RewardLedger.merge(pool)
        assertEquals(0, RewardLedger.takeAll(pool) { _, _ -> 0 })
        assertEquals(mapOf("a" to 5, "b" to 1), pool.counts())
    }

    @Test
    fun `delivery cannot exceed the request`() {
        val pool = pool()
        RewardLedger.merge(pool)
        assertEquals(5, RewardLedger.take(pool, "a", 99) { _, _ -> 1000 })
        assertEquals(mapOf("b" to 1), pool.counts())
    }
}
