package com.steve1316.uma_android_automation.bot.career_setup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** Unit tests for Career Setup: finishing a career back to Home, and keeping the last legacy parents. */
@DisplayName("Career Setup")
class CareerSetupTest {
    /**
     * Picks the step for a screen showing only the given buttons.
     *
     * @returns The step.
     */
    private fun step(home: Boolean = false, completeCareer: Boolean = false, next: Boolean = false, confirm: Boolean = false, ok: Boolean = false, close: Boolean = false) =
        completionStep(CompletionScreen(home, completeCareer, next, confirm, ok, close))

    @Test
    @DisplayName("Each screen gets its one forward tap")
    fun forwardTaps() {
        assertEquals(CompletionStep.COMPLETE_CAREER, step(completeCareer = true))
        assertEquals(CompletionStep.NEXT, step(next = true))
        // The Sparks screen shows Confirm beside Reroll Sparks, which costs TP, so only Confirm is ever tapped.
        assertEquals(CompletionStep.CONFIRM, step(confirm = true))
        assertEquals(CompletionStep.OK, step(ok = true))
        assertEquals(CompletionStep.CLOSE, step(close = true))
    }

    @Test
    @DisplayName("Home ends the flow, and a screen with no known button waits for its animation")
    fun doneAndWait() {
        assertEquals(CompletionStep.DONE, step(home = true, close = true))
        assertEquals(CompletionStep.WAIT, step())
    }

    @Test
    @DisplayName("Finish and the Sparks confirmation go forward, every other dialog is closed or cancelled")
    fun dialogs() {
        assertTrue(confirmsCompletionDialog("complete_career"))
        assertTrue(confirmsCompletionDialog("sparks_confirmation"))
        assertFalse(confirmsCompletionDialog("career_complete"))
        assertFalse(confirmsCompletionDialog("event_home"))
        assertFalse(confirmsCompletionDialog("umamusume_details"))
    }

    /** Unit tests for Keep Last, which keeps the game's remembered parents and fills only an empty slot with a Smart pick. */
    @DisplayName("Keep Last legacy parents")
    @Nested
    inner class KeepLastTest {
        @Test
        @DisplayName("An empty slot is told apart by which half of the screen its plus button is on")
        fun emptySlots() {
            assertEquals(listOf(2), emptyLegacySlots(listOf(810.0), screenWidth = 1080))
            assertEquals(listOf(1), emptyLegacySlots(listOf(270.0), screenWidth = 1080))
            assertEquals(listOf(1, 2), emptyLegacySlots(listOf(810.0, 270.0), screenWidth = 1080))
            assertEquals(emptyList<Int>(), emptyLegacySlots(emptyList(), screenWidth = 1080))
        }
    }

    /** Unit tests for Event Boost, which doubles the TP a career costs and is only ticked when the TP covers that. */
    @DisplayName("Event Boost")
    @Nested
    inner class EventBoostTest {
        @Test
        @DisplayName("Ticked when the TP covers double the normal cost, read from either state of the box")
        fun covers() {
            assertTrue(wantsEventBoost(tp = 66, spend = 15, bTicked = false))
            assertTrue(wantsEventBoost(tp = 66, spend = 30, bTicked = true))
            assertTrue(wantsEventBoost(tp = 30, spend = 15, bTicked = false))
        }

        @Test
        @DisplayName("Left off when the TP only covers the normal cost")
        fun doesNotCover() {
            assertFalse(wantsEventBoost(tp = 29, spend = 15, bTicked = false))
            assertFalse(wantsEventBoost(tp = 20, spend = 30, bTicked = true))
            assertFalse(wantsEventBoost(tp = 40, spend = 30, bTicked = false))
        }

        @Test
        @DisplayName("Left off when a number could not be read")
        fun unreadable() {
            assertFalse(wantsEventBoost(tp = null, spend = 15, bTicked = false))
            assertFalse(wantsEventBoost(tp = 66, spend = null, bTicked = true))
        }
    }

    @Nested
    @DisplayName("Reading TP from the Scenario Select counter")
    inner class TpCounter {
        @Test
        @DisplayName("Reads the current TP from a counter that ends in /100")
        fun reads() {
            assertEquals(89, tpFromCounter("89/100"))
            assertEquals(100, tpFromCounter("100 / 100"))
            assertEquals(5, tpFromCounter("5/100"))
            assertEquals(130, tpFromCounter("130/100"))
        }

        @Test
        @DisplayName("Rejects a counter ML Kit read upside down")
        fun upsideDown() {
            // "89/100" and "10/100" turned 180 degrees, as read on device.
            assertEquals(null, tpFromCounter("00L/68"))
            assertEquals(null, tpFromCounter("00L/O"))
            assertEquals(null, tpFromCounter("68"))
        }

        @Test
        @DisplayName("Rejects a counter with a clipped or leading-zero value")
        fun clipped() {
            assertEquals(null, tpFromCounter("00/100"))
            assertEquals(null, tpFromCounter("/100"))
            assertEquals(null, tpFromCounter("89/1000"))
            assertEquals(null, tpFromCounter(""))
        }
    }
}
