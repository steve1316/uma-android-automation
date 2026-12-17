package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.bot.isPreFinalsPlanDue
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** Tests how a lost Grandmasters race is treated. */
class GrandmastersRaceTest {
    @Test
    @DisplayName("a lost year-end race is retried while the retry pool lasts")
    fun yearEndRaceIsRetriedWhileThePoolLasts() {
        assertTrue(yearEndRetryAllowed(disableRetries = false, allowFreeRetry = false, freeRetryOffered = false, budgetLeft = true))
        assertFalse(yearEndRetryAllowed(disableRetries = false, allowFreeRetry = true, freeRetryOffered = true, budgetLeft = false))
    }

    @Test
    @DisplayName("with retries disabled only the free daily retry is used")
    fun onlyTheFreeRetryIsUsedWithRetriesDisabled() {
        assertTrue(yearEndRetryAllowed(disableRetries = true, allowFreeRetry = true, freeRetryOffered = true, budgetLeft = true))
        assertFalse(yearEndRetryAllowed(disableRetries = true, allowFreeRetry = true, freeRetryOffered = false, budgetLeft = true))
        assertFalse(yearEndRetryAllowed(disableRetries = true, allowFreeRetry = false, freeRetryOffered = true, budgetLeft = true))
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
