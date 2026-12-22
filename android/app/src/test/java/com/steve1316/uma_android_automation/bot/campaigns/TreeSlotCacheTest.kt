package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.utils.Goddess
import com.steve1316.uma_android_automation.utils.Goddess.BLUE
import com.steve1316.uma_android_automation.utils.Goddess.RED
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** An empty Insight Tree. */
private val EMPTY_TREE: List<Goddess?> = List(8) { null }

/** A full blue tree. */
private val FULL_BLUE_TREE: List<Goddess?> = List(8) { BLUE }

/** A tree holding one red fragment. */
private val ONE_RED: List<Goddess?> = listOf(RED) + List(7) { null }

@DisplayName("TreeSlotCache")
class TreeSlotCacheTest {
    @Test
    fun `same day reuses the read`() {
        val cache = TreeSlotCache()
        var reads = 0
        cache.slotsFor(10) {
            reads++
            FULL_BLUE_TREE
        }
        cache.slotsFor(10) {
            reads++
            EMPTY_TREE
        }
        assertEquals(1, reads)
        assertEquals(FULL_BLUE_TREE, cache.last)
    }

    @Test
    fun `a new day reads again`() {
        val cache = TreeSlotCache()
        var reads = 0
        cache.slotsFor(10) {
            reads++
            FULL_BLUE_TREE
        }
        cache.slotsFor(11) {
            reads++
            ONE_RED
        }
        assertEquals(2, reads)
        assertEquals(ONE_RED, cache.last)
    }

    @Test
    fun `an absorb empties the tree and forces a fresh read the same day`() {
        val cache = TreeSlotCache()
        cache.slotsFor(62) { FULL_BLUE_TREE }
        cache.emptied()
        assertEquals(EMPTY_TREE, cache.last)
        assertEquals(ONE_RED, cache.slotsFor(62) { ONE_RED })
    }

    @Test
    fun `a home read stored for the day is reused by the Training screen`() {
        val cache = TreeSlotCache()
        cache.store(30, ONE_RED)
        assertEquals(ONE_RED, cache.slotsFor(30) { error("The stored read should be reused.") })
    }
}
