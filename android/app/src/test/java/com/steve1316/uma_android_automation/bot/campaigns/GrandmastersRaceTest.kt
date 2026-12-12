package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.bot.isPreFinalsPlanDue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** Tests how a lost Grandmasters race is treated. */
class GrandmastersRaceTest {
    @Test
    @DisplayName("year-end race never retries or ends the career")
    fun yearEndRaceNeverRetriesOrEndsTheCareer() {
        assertEquals(false to false, yearEndRaceOutcome(true))
    }

    @Test
    @DisplayName("other races keep the standard loss handling")
    fun otherRacesKeepTheStandardLossHandling() {
        assertEquals(true to true, yearEndRaceOutcome(false))
    }

    @Test
    @DisplayName("the pre-finals skill plan is due on the final race day")
    fun preFinalsPlanIsDueOnTheFinalRaceDay() {
        assertTrue(isPreFinalsPlanDue(day = 78, preFinalsDay = 78, bHandled = false, bEnabled = true))
    }

    @Test
    @DisplayName("the pre-finals skill plan runs once and only when enabled")
    fun preFinalsPlanRunsOnceAndOnlyWhenEnabled() {
        assertFalse(isPreFinalsPlanDue(day = 78, preFinalsDay = 78, bHandled = true, bEnabled = true))
        assertFalse(isPreFinalsPlanDue(day = 78, preFinalsDay = 78, bHandled = false, bEnabled = false))
        assertFalse(isPreFinalsPlanDue(day = 77, preFinalsDay = 78, bHandled = false, bEnabled = true))
    }
}
