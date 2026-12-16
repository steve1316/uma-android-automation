package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.utils.Goddess
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** Tests the levels kept over an unknown-colour absorb and the full-tree counter reset. */
class GrandmastersReviewFixesTest {
    @Test
    @DisplayName("an unknown-colour absorb keeps the levels read before it instead of dropping them")
    fun unknownAbsorbKeepsTheLevels() {
        val before = InsightLevels(blue = 3, red = 1, yellow = 5)
        assertEquals(before, levelsAfterAbsorb(before, wisdom = null))
        assertEquals(InsightLevels(blue = 4, red = 1, yellow = 5), levelsAfterAbsorb(before, wisdom = Goddess.BLUE))
        assertNull(levelsAfterAbsorb(null, wisdom = null))
    }

    @Test
    @DisplayName("the full-tree counter starts on the first ready badge and clears when home shows none")
    fun fullTreeCounterClearsWithoutTheBadge() {
        assertEquals(40, treeFullSince(current = null, badgeShown = true, point = AbsorbPoint.HOME, day = 40))
        assertEquals(38, treeFullSince(current = 38, badgeShown = true, point = AbsorbPoint.HOME, day = 40))
        assertNull(treeFullSince(current = 38, badgeShown = false, point = AbsorbPoint.HOME, day = 40))
        // A Training-screen miss leaves the count alone, since a popup over the badge there is not proof the tree emptied.
        assertEquals(38, treeFullSince(current = 38, badgeShown = false, point = AbsorbPoint.TRAINING, day = 40))
    }
}
