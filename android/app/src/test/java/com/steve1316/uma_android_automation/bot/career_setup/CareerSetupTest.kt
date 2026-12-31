package com.steve1316.uma_android_automation.bot.career_setup

import com.steve1316.uma_android_automation.utils.bringIntoViewBounds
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

        @Test
        @DisplayName("Left off when disabled in settings")
        fun disabled() {
            assertFalse(wantsEventBoost(tp = 66, spend = 15, bTicked = false, bEnabled = false))
            assertFalse(wantsEventBoost(tp = 66, spend = 30, bTicked = true, bEnabled = false))
        }
    }

    /** Unit tests for the Recover TP row ladder and per-session refill cap. */
    @DisplayName("Auto-Restore TP")
    @Nested
    inner class AutoRestoreTpTest {
        @Test
        @DisplayName("Picks Toughness 30, then Star Fruit, then Carats, respecting each toggle")
        fun ladderOrder() {
            assertEquals(
                TpRestoreRowChoice.Use(TpRestoreItem.TOUGHNESS_30),
                chooseTpRestoreRow(hasToughness30 = true, allowToughness30 = true, hasStarFruit = true, allowStarFruit = true, hasCarats = true, allowCarats = true),
            )
            assertEquals(
                TpRestoreRowChoice.Use(TpRestoreItem.STAR_FRUIT),
                chooseTpRestoreRow(hasToughness30 = false, allowToughness30 = true, hasStarFruit = true, allowStarFruit = true, hasCarats = true, allowCarats = true),
            )
            assertEquals(
                TpRestoreRowChoice.Use(TpRestoreItem.CARATS),
                chooseTpRestoreRow(hasToughness30 = false, allowToughness30 = true, hasStarFruit = false, allowStarFruit = true, hasCarats = true, allowCarats = true),
            )
            assertEquals(
                TpRestoreRowChoice.Use(TpRestoreItem.CARATS),
                chooseTpRestoreRow(hasToughness30 = true, allowToughness30 = false, hasStarFruit = true, allowStarFruit = false, hasCarats = true, allowCarats = true),
            )
            assertEquals(
                TpRestoreRowChoice.NoneAllowedOrAvailable,
                chooseTpRestoreRow(hasToughness30 = false, allowToughness30 = true, hasStarFruit = false, allowStarFruit = true, hasCarats = true, allowCarats = false),
            )
        }

        @Test
        @DisplayName("Enforces the per-session restore cap before continuing past low TP")
        fun sessionCap() {
            assertEquals(5, DEFAULT_MAX_TP_RESTORES)
            assertFalse(tpRestoreLimitReached(restoresUsed = 4, maxRestores = 5))
            assertTrue(tpRestoreLimitReached(restoresUsed = 5, maxRestores = 5))
            assertTrue(tpRestoreLimitReached(restoresUsed = 0, maxRestores = 0))
            assertFalse(shouldProceedPastLowTpCheck(autoRestoreTp = false, restoresUsed = 0, maxRestores = 5))
            assertTrue(shouldProceedPastLowTpCheck(autoRestoreTp = true, restoresUsed = 4, maxRestores = 5))
            assertFalse(shouldProceedPastLowTpCheck(autoRestoreTp = true, restoresUsed = 5, maxRestores = 5))
        }
    }

    /** Unit tests for reading TP from the fill of the TP bar, with pixel colours taken from device screenshots at 1080x1920. */
    @Nested
    @DisplayName("Reading TP from the Scenario Select TP bar")
    inner class TpBar {
        private val white = 0xFFFFFFFF.toInt()
        private val orange = 0xFFFD911A.toInt()
        private val track = 0xFF514C59.toInt()

        /** The bar is 294 px wide at 1080x1920, its 2 px border on each side included. */
        private val barWidth = 294

        /**
         * Builds one row of pixels across a bar holding `filled` fill pixels, with white on both sides as on screen.
         *
         * @param filled How many pixels of the inner track are filled.
         * @param fill The fill colour.
         * @param edge An optional pixel placed between the fill and the empty track, like the anti-aliased end of the fill.
         * @returns The row, left to right.
         */
        private fun row(filled: Int, fill: Int = orange, edge: Int? = null): IntArray {
            val empty = barWidth - 4 - filled - (if (edge != null) 1 else 0)
            val bar = List(2) { track } + List(filled) { fill } + listOfNotNull(edge) + List(empty) { track } + List(2) { track }
            return (List(16) { white } + bar + List(30) { white }).toIntArray()
        }

        @Test
        @DisplayName("Reads the TP from how much of a row is filled, as measured on device")
        fun reads() {
            // Fill widths from screenshots whose counter read 14, 30, 76, 89, 95 and 100.
            assertEquals(14, tpFromBarRow(row(41), barWidth))
            assertEquals(30, tpFromBarRow(row(87), barWidth))
            assertEquals(76, tpFromBarRow(row(220), barWidth))
            assertEquals(89, tpFromBarRow(row(258), barWidth))
            assertEquals(95, tpFromBarRow(row(276), barWidth))
            assertEquals(100, tpFromBarRow(row(290), barWidth))
        }

        @Test
        @DisplayName("Reads an empty bar as 0, and counts the glowing fill and its blended ends")
        fun edges() {
            assertEquals(0, tpFromBarRow(row(0), barWidth))
            assertEquals(30, tpFromBarRow(row(86, edge = 0xFFA8722E.toInt()), barWidth))
            // A full bar glowing yellow, with the dim end pixel seen on device.
            assertEquals(100, tpFromBarRow(row(289, fill = 0xFFFFC754.toInt(), edge = 0xFFC4C355.toInt()), barWidth))
        }

        @Test
        @DisplayName("Gives no TP for a row dimmed under a dialog, missing, or the wrong width")
        fun rejects() {
            // The bar behind the blurred "Close application?" dialog is grey, which must not read as an empty bar.
            assertEquals(null, tpFromBarRow(row(0).map { if (it == white) 0xFFE2E0E5.toInt() else 0xFF8C8890.toInt() }.toIntArray(), barWidth))
            assertEquals(null, tpFromBarRow(IntArray(340) { white }, barWidth))
            assertEquals(null, tpFromBarRow((List(100) { white } + List(45) { track } + List(195) { white }).toIntArray(), barWidth))
        }

        @Test
        @DisplayName("Takes the middle read of rows that agree, and gives none when they do not")
        fun rows() {
            assertEquals(89, tpFromBar(List(7) { row(258) } + List(2) { row(255) }, barWidth))
            // The bar's top border is solid track colour and reads as empty, so a band that reaches it must not give 0.
            val border = (List(16) { white } + List(barWidth) { track } + List(30) { white }).toIntArray()
            assertEquals(null, tpFromBar(List(2) { border } + List(7) { row(290) }, barWidth))
            assertEquals(null, tpFromBar(List(5) { IntArray(340) { white } } + List(4) { row(290) }, barWidth))
        }
    }

    @Nested
    @DisplayName("bringIntoViewBounds")
    inner class BringIntoViewBoundsTest {
        @Test
        @DisplayName("Uses symmetric margin by default")
        fun symmetricDefault() {
            assertEquals(525..1075, bringIntoViewBounds(regionTop = 300, regionHeight = 1000, margin = 225))
        }

        @Test
        @DisplayName("Asymmetric bottomMargin keeps bottom-region friend rows in view")
        fun asymmetricBottomMargin() {
            val bounds = bringIntoViewBounds(regionTop = 300, regionHeight = 1000, margin = 225, bottomMargin = 40)
            assertEquals(525..1260, bounds)
            assertTrue(1200 in bounds)
        }

        @Test
        @DisplayName("Collapses to midpoint when top exceeds bottom")
        fun collapsesWhenInverted() {
            val bounds = bringIntoViewBounds(regionTop = 300, regionHeight = 200, margin = 150, bottomMargin = 150)
            assertEquals(400..400, bounds)
        }
    }

    @Nested
    @DisplayName("computeFallbackFriendListBox")
    inner class FallbackFriendListBoxTest {
        @Test
        @DisplayName("Uses detected topLeftY when available")
        fun usesTopLeftY() {
            val box =
                computeFallbackFriendListBox(
                    refreshY = 1500,
                    topLeftY = 320,
                    screenWidth = 1080,
                    screenHeight = 1920,
                    relX55 = 55,
                    relW970 = 970,
                    relYMinTop = 260,
                    relYFromRefreshTop = 400,
                    relYBottom = 1613,
                )
            assertEquals(55, box?.x)
            assertEquals(320, box?.y)
            assertEquals(970, box?.w)
            assertEquals(1293, box?.h)
        }

        @Test
        @DisplayName("Falls back to refresh-relative top clamped by minimum top when topLeftY is null")
        fun fallsBackToRefreshRelativeTop() {
            val box =
                computeFallbackFriendListBox(
                    refreshY = 1200,
                    topLeftY = null,
                    screenWidth = 1080,
                    screenHeight = 1920,
                    relX55 = 55,
                    relW970 = 970,
                    relYMinTop = 260,
                    relYFromRefreshTop = 100,
                    relYBottom = 1313,
                )
            assertEquals(260, box?.y)
            assertEquals(1053, box?.h)
        }

        @Test
        @DisplayName("Clamps width and height and returns null for degenerate boxes")
        fun clampsAndRejectsDegenerate() {
            val clamped =
                computeFallbackFriendListBox(
                    refreshY = 1500,
                    topLeftY = 400,
                    screenWidth = 1000,
                    screenHeight = 1920,
                    relX55 = 55,
                    relW970 = 970,
                    relYMinTop = 260,
                    relYFromRefreshTop = 400,
                    relYBottom = 1600,
                )
            assertEquals(945, clamped?.w)

            val tooShort =
                computeFallbackFriendListBox(
                    refreshY = 410,
                    topLeftY = 400,
                    screenWidth = 1080,
                    screenHeight = 1920,
                    relX55 = 55,
                    relW970 = 970,
                    relYMinTop = 260,
                    relYFromRefreshTop = 400,
                    relYBottom = 415,
                )
            assertEquals(null, tooShort)

            val tooNarrow =
                computeFallbackFriendListBox(
                    refreshY = 1500,
                    topLeftY = 400,
                    screenWidth = 65,
                    screenHeight = 1920,
                    relX55 = 55,
                    relW970 = 970,
                    relYMinTop = 260,
                    relYFromRefreshTop = 400,
                    relYBottom = 1600,
                )
            assertEquals(null, tooNarrow)
        }
    }

    @Nested
    @DisplayName("isOutsideCareerState")
    inner class IsOutsideCareerStateTest {
        @Test
        @DisplayName("Detects Home, setup headers, final_confirmation, and borrow_card")
        fun detectsOutsideStates() {
            assertTrue(CareerSetup.isOutsideCareerState(hasMenuBarHome = true, hasCareerSetupHeader = false, dialogName = null))
            assertTrue(CareerSetup.isOutsideCareerState(hasMenuBarHome = false, hasCareerSetupHeader = true, dialogName = null))
            assertTrue(CareerSetup.isOutsideCareerState(hasMenuBarHome = false, hasCareerSetupHeader = false, dialogName = "final_confirmation"))
            assertTrue(CareerSetup.isOutsideCareerState(hasMenuBarHome = false, hasCareerSetupHeader = false, dialogName = "borrow_card"))
        }

        @Test
        @DisplayName("Returns false inside career or unrelated dialogs")
        fun rejectsInsideStates() {
            assertFalse(CareerSetup.isOutsideCareerState(hasMenuBarHome = false, hasCareerSetupHeader = false, dialogName = null))
            assertFalse(CareerSetup.isOutsideCareerState(hasMenuBarHome = false, hasCareerSetupHeader = false, dialogName = "rest"))
        }
    }
}
