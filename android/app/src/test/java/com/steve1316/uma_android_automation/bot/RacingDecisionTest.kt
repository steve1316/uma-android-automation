package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.DateYear
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * Unit tests for pure Racing decision helpers - the extra-race gates extracted out of the Android-coupled Racing class so they can be verified directly.
 */
@DisplayName("Racing decision helpers")
class RacingDecisionTest {
    @Test
    @DisplayName("Any mandatory career goal always uses standard racing across every settings configuration")
    fun testMandatoryRequirementAlwaysUsesStandardRacing() {
        // Regression guard for the Senior-year trophy failure: a fan, trophy, or goal-pts requirement must never
        // route to the Smart Race Solver (which optimizes fans/epithets and drops the requirement). Exhaustively
        // sweep year x solver-enabled x force-racing for each requirement type.
        val requirements = listOf("fan", "trophy", "goalPts")
        for (requirement in requirements) {
            for (year in DateYear.entries) {
                for (solverEnabled in listOf(true, false)) {
                    for (forceRacing in listOf(true, false)) {
                        val useSmart =
                            shouldUseSmartRacing(
                                hasFanRequirement = requirement == "fan",
                                hasTrophyRequirement = requirement == "trophy",
                                hasInsufficientGoalRacePtsRequirement = requirement == "goalPts",
                                year = year,
                                enableSmartRaceSolver = solverEnabled,
                                enableForceRacing = forceRacing,
                            )
                        assertFalse(useSmart, "A $requirement requirement in $year (solver=$solverEnabled, force=$forceRacing) must use standard racing, not the solver")
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("Without a requirement, smart racing follows the solver, year, and force-racing settings")
    fun testNoRequirementRoutingFollowsSettings() {
        fun run(year: DateYear = DateYear.SENIOR, solverEnabled: Boolean = true, forceRacing: Boolean = false) =
            shouldUseSmartRacing(
                hasFanRequirement = false,
                hasTrophyRequirement = false,
                hasInsufficientGoalRacePtsRequirement = false,
                year = year,
                enableSmartRaceSolver = solverEnabled,
                enableForceRacing = forceRacing,
            )

        assertTrue(run(year = DateYear.CLASSIC), "Solver on, Year 2+, force off should use smart racing")
        assertTrue(run(year = DateYear.SENIOR), "Solver on, Year 3, force off should use smart racing")
        assertFalse(run(forceRacing = true), "Force racing off-loads to standard racing even with the solver on")
        assertFalse(run(solverEnabled = false), "A disabled solver never uses smart racing")
        assertFalse(run(year = DateYear.JUNIOR), "Junior year never uses smart racing")
    }

    @Test
    @DisplayName("A G1-only trophy skips racing only when the races DB holds no G1; other requirements always force racing")
    fun testRequirementForcesRacing() {
        fun forces(
            fan: Boolean = false,
            trophy: Boolean = false,
            g1Only: Boolean = false,
            goalPts: Boolean = false,
            hasG1: Boolean,
        ) = requirementForcesRacing(
            hasFanRequirement = fan,
            hasTrophyRequirement = trophy,
            hasG1OnlyRequirement = g1Only,
            hasInsufficientGoalRacePtsRequirement = goalPts,
            hasG1ThisTurn = hasG1,
        )

        // The one skip case: a G1-only trophy on a turn the races DB holds no G1 for - navigating would just cancel.
        assertFalse(forces(trophy = true, g1Only = true, hasG1 = false), "A G1-only trophy with no G1 in the races DB this turn must skip the race-screen round-trip")
        assertTrue(forces(trophy = true, g1Only = true, hasG1 = true), "A G1-only trophy with a G1 in the races DB this turn must force racing")

        // Trophies that accept other grades always force racing, even when the DB holds no G1. This is also the regression guard for the Smart Falcon career loss: a trophy whose criteria line
        // could not be read is NOT proof of a G1-only goal, and treating it as one made the bot train through every turn without a G1 until the goal expired.
        assertTrue(forces(trophy = true, hasG1 = false), "A trophy that is not positively read as G1-only must force racing even with no G1, rather than sit the turn out")

        // Fan and goal-point requirements are met by any race, so they always force racing regardless of G1 availability.
        assertTrue(forces(fan = true, hasG1 = false), "A fan requirement is met by any race, so it must force racing even with no G1")
        assertTrue(forces(goalPts = true, hasG1 = false), "A goal-race-points requirement is met by any race, so it must force racing even with no G1")
        assertTrue(forces(fan = true, trophy = true, g1Only = true, hasG1 = false), "A fan requirement alongside a G1-only trophy is still met by any race, so it must force racing")
        assertTrue(forces(goalPts = true, trophy = true, g1Only = true, hasG1 = false), "A goal-race-points requirement alongside a G1-only trophy must force racing")

        // No requirement active: this gate never forces racing (the caller uses the normal eligibility path instead).
        assertFalse(forces(hasG1 = true), "With no requirement active, this gate must not force racing")
    }

    @Test
    @DisplayName("Fan requirement defers early OP filler races and targets Dec G1s within the deadline window")
    fun testFanRequirementTiming() {
        fun forcesFan(turnsLeft: Int, hasG1Today: Boolean, hasUpcomingG1: Boolean) =
            requirementForcesRacing(
                hasFanRequirement = true,
                hasTrophyRequirement = false,
                hasG1OnlyRequirement = false,
                hasInsufficientGoalRacePtsRequirement = false,
                hasG1ThisTurn = hasG1Today,
                turnsRemainingBeforeGoal = turnsLeft,
                hasUpcomingG1BeforeDeadline = hasUpcomingG1,
            )

        // Turn 11 (13 turns before Junior Late Dec): defer so the bot doesn't run Chukyo Junior Stakes (OP).
        assertFalse(forcesFan(turnsLeft = 13, hasG1Today = false, hasUpcomingG1 = false))
        assertFalse(forcesFan(turnsLeft = 4, hasG1Today = false, hasUpcomingG1 = true))

        // Inside 2..3 turn window: wait on T21/T22 when Asahi Hai FS (T23) / Hopeful Stakes (T24) are upcoming.
        assertFalse(forcesFan(turnsLeft = 3, hasG1Today = false, hasUpcomingG1 = true))
        assertFalse(forcesFan(turnsLeft = 2, hasG1Today = false, hasUpcomingG1 = true))

        // Race immediately inside the window if a G1 is today (T23 Asahi Hai FS) or if no G1 remains before the deadline.
        assertTrue(forcesFan(turnsLeft = 2, hasG1Today = true, hasUpcomingG1 = false))
        assertTrue(forcesFan(turnsLeft = 3, hasG1Today = false, hasUpcomingG1 = false))

        // At most 1 turn left or unreadable countdown: always force racing for safety.
        assertTrue(forcesFan(turnsLeft = 1, hasG1Today = true, hasUpcomingG1 = false))
        assertTrue(forcesFan(turnsLeft = 1, hasG1Today = false, hasUpcomingG1 = true))
        assertTrue(forcesFan(turnsLeft = 0, hasG1Today = true, hasUpcomingG1 = false))
        assertTrue(forcesFan(turnsLeft = -1, hasG1Today = false, hasUpcomingG1 = false))
    }

    @Test
    @DisplayName("Picked races parse into a turn to race name map and tolerate bad input")
    fun testParsePickedRaces() {
        assertEquals(mapOf(50 to "Takarazuka Kinen", 70 to "Arima Kinen"), parsePickedRaces("{\"50\":\"Takarazuka Kinen\",\"70\":\" Arima Kinen \"}"))
        assertEquals(mapOf(50 to "Tenno Sho (Spring)"), parsePickedRaces("{\"50\":\"Tenno Sho (Spring)\",\"abc\":\"Bad Turn\",\"60\":\"\"}"), "Non-numeric turns and blank names are dropped")
        assertEquals(emptyMap<Int, String>(), parsePickedRaces(""), "A blank setting means no picked races")
        assertEquals(emptyMap<Int, String>(), parsePickedRaces("not json"), "Malformed JSON means no picked races")
        assertEquals(emptyMap<Int, String>(), parsePickedRaces("[]"), "A JSON array means no picked races")
    }
}
