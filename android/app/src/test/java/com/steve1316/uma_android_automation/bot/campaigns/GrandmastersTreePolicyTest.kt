package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.utils.FragmentGem
import com.steve1316.uma_android_automation.utils.FragmentType
import com.steve1316.uma_android_automation.utils.Goddess
import com.steve1316.uma_android_automation.utils.Goddess.BLUE
import com.steve1316.uma_android_automation.utils.Goddess.RED
import com.steve1316.uma_android_automation.utils.Goddess.YELLOW
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** An empty Insight Tree. */
private val EMPTY: List<Goddess?> = List(8) { null }

/** A full tree whose slots 1 and 5 lock it blue. */
private val FULL_BLUE: List<Goddess?> = List(8) { BLUE }

/** A full tree whose slots 1 and 5 lock it red. */
private val FULL_RED: List<Goddess?> = List(8) { RED }

/** A full tree tied between blue and red, so its unknown colour may be red. */
private val TIED_WITH_RED: List<Goddess?> = List(4) { BLUE } + List(4) { RED }

/** A full tree tied between blue and yellow, so its unknown colour cannot be red. */
private val TIED_WITHOUT_RED: List<Goddess?> = List(4) { BLUE } + List(4) { YELLOW }

/**
 * Builds a tree state for a test.
 *
 * @param day The turn.
 * @param blue The blue goddess's Insight Level.
 * @param red The red goddess's Insight Level.
 * @param yellow The yellow goddess's Insight Level.
 * @param slots The eight slots, padded with empty slots when shorter.
 * @param energy The trainee's energy.
 * @param isRaceDay Whether this is a race day.
 * @param turnsHeld Turns the full tree has waited.
 * @param lateDecHasCareerRace Whether the next Late December has a career race.
 * @return The state.
 */
private fun state(
    day: Int,
    blue: Int = 0,
    red: Int = 0,
    yellow: Int = 0,
    slots: List<Goddess?> = EMPTY,
    energy: Int = 80,
    isRaceDay: Boolean = false,
    turnsHeld: Int = 0,
    lateDecHasCareerRace: Boolean = true,
): TreeState = TreeState(day, slots + List(8 - slots.size) { null }, InsightLevels(blue, red, yellow), energy, isRaceDay, turnsHeld, lateDecHasCareerRace)

/** Unit tests for [GrandmastersTreePolicy], the pure Insight Tree decisions. */
@DisplayName("GrandmastersTreePolicy Tests")
class GrandmastersTreePolicyTest {
    @Nested
    @DisplayName("Target colour follows the manual run")
    inner class TargetFromManualRun {
        @Test
        fun `matches the manual run outside the red windows`() {
            // Its trees of turns 39 and 73 are left out, since the windows for turn 48 and the final now decide those.
            val expected =
                listOf(
                    Triple(3, intArrayOf(0, 0, 0), BLUE),
                    Triple(12, intArrayOf(1, 0, 0), YELLOW),
                    Triple(18, intArrayOf(1, 0, 1), RED),
                    Triple(25, intArrayOf(1, 1, 1), BLUE),
                    Triple(32, intArrayOf(2, 1, 1), YELLOW),
                    Triple(49, intArrayOf(2, 2, 2), BLUE),
                    Triple(51, intArrayOf(3, 2, 2), YELLOW),
                    Triple(58, intArrayOf(3, 2, 3), BLUE),
                    Triple(63, intArrayOf(4, 2, 3), RED),
                )
            for ((day, levels, goddess) in expected) {
                assertEquals(goddess, GrandmastersTreePolicy.targetGoddess(state(day, levels[0], levels[1], levels[2])), "Turn $day")
            }
        }

        @Test
        fun `final phase pushes the strongest goddess below 5`() {
            assertEquals(RED, GrandmastersTreePolicy.targetGoddess(state(74, blue = 5, red = 4, yellow = 4)))
            assertEquals(BLUE, GrandmastersTreePolicy.targetGoddess(state(75, blue = 5, red = 5, yellow = 5)))
        }
    }

    @Nested
    @DisplayName("Red reservation for the Late December race days")
    inner class RedReservation {
        @Test
        fun `too early for the last tree before turn 48`() {
            assertNotEquals(RED, GrandmastersTreePolicy.targetGoddess(state(39, 2, 1, 2)))
        }

        @Test
        fun `reserves red when the tree should fill at most two turns before turn 48`() {
            assertEquals(RED, GrandmastersTreePolicy.targetGoddess(state(40, 2, 1, 2)))
        }

        @Test
        fun `a partly filled tree is counted from its free slots`() {
            assertEquals(RED, GrandmastersTreePolicy.targetGoddess(state(43, 2, 1, 2, slots = listOf(YELLOW, YELLOW, YELLOW))))
            assertNotEquals(RED, GrandmastersTreePolicy.targetGoddess(state(43, 2, 1, 2)))
        }

        @Test
        fun `too late for turn 48 targets the next gate`() {
            assertEquals(BLUE, GrandmastersTreePolicy.targetGoddess(state(45, 2, 2, 2)))
        }

        @Test
        fun `isRedReserved is true only inside the windows`() {
            for (day in listOf(40, 42, 63, 66)) assertTrue(GrandmastersTreePolicy.isRedReserved(state(day, 3, 2, 2)), "Turn $day")
            for (day in listOf(39, 43, 62)) assertFalse(GrandmastersTreePolicy.isRedReserved(state(day, 3, 2, 2)), "Turn $day")
        }

        @Test
        fun `a tree that can still fill for the final is reserved for red`() {
            assertTrue(GrandmastersTreePolicy.isRedReserved(state(68, 4, 2, 3)))
            assertTrue(GrandmastersTreePolicy.isRedReserved(state(74, 4, 3, 3)))
            assertFalse(GrandmastersTreePolicy.isRedReserved(state(75, 4, 3, 3)), "eight slots cannot fill in three turns")
        }

        @Test
        fun `a reserved red tree skips the skill hint while a key slot is next`() {
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(40, 2, 1, 2)), "slot 1 is next")
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(67, 3, 2, 2, slots = listOf(RED, BLUE, BLUE, YELLOW))), "slot 5 is next")
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(66, 3, 2, 2, slots = listOf(RED, BLUE))), "slot 3 is not a key slot")
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(20, 1, 0, 1)), "no red reserved")
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(46, 2, 1, 2, slots = FULL_BLUE)), "full tree")
        }

        @Test
        fun `a pending Wisdom skips the skill hint so the Training absorb check runs`() {
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(74, 4, 3, 2, slots = FULL_BLUE), wisdomPending = true))
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(20, 1, 0, 1, slots = FULL_BLUE), wisdomPending = true))
        }

        @Test
        fun `a double from slot 4 can reach slot 5 on a reserved red tree`() {
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(66, 3, 2, 2, slots = listOf(RED, BLUE, BLUE))))
        }

        @Test
        fun `a full reserved tree has no next slot to guard`() {
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(48, 2, 1, 2, slots = FULL_BLUE)))
        }
    }

    @Nested
    @DisplayName("When to absorb a full tree")
    inner class Absorb {
        /**
         * Asks the policy about a full tree on a plain turn 20 unless told otherwise.
         *
         * @param wisdom The Wisdom's colour, or null when unknown.
         * @param point Where the decision is made.
         * @param day The turn.
         * @param slots The full tree.
         * @param energy The trainee's energy.
         * @param isRaceDay Whether this is a race day.
         * @param held Turns the full tree has waited.
         * @param supports Supports on the best facility.
         * @return Whether the policy absorbs now.
         */
        private fun absorbs(
            wisdom: Goddess?,
            point: AbsorbPoint,
            day: Int = 20,
            slots: List<Goddess?> = FULL_BLUE,
            energy: Int = 80,
            isRaceDay: Boolean = false,
            held: Int = 0,
            supports: Int = 0,
        ): Boolean = GrandmastersTreePolicy.shouldAbsorb(state(day, slots = slots, energy = energy, isRaceDay = isRaceDay, turnsHeld = held), wisdom, point, supports)

        @Test
        fun `holds a reserved red until the Late Dec race day`() {
            assertFalse(absorbs(RED, AbsorbPoint.HOME, day = 46, slots = FULL_RED, energy = 30))
            assertFalse(absorbs(RED, AbsorbPoint.HOME, day = 47, slots = FULL_RED, held = 1))
            assertTrue(absorbs(RED, AbsorbPoint.HOME, day = 48, slots = FULL_RED, held = 2, isRaceDay = true))
            assertFalse(absorbs(RED, AbsorbPoint.HOME, day = 71, slots = FULL_RED, held = 1))
            assertTrue(absorbs(RED, AbsorbPoint.HOME, day = 71, slots = FULL_RED, held = 2))
            assertTrue(absorbs(RED, AbsorbPoint.HOME, day = 72, slots = FULL_RED, held = 2, isRaceDay = true))
        }

        @Test
        fun `a red that fills too early for the race day does not wait for it`() {
            for (day in listOf(45, 68)) {
                assertTrue(absorbs(RED, AbsorbPoint.HOME, day = day, slots = FULL_RED, energy = 60), "Turn $day with room for the energy")
                assertFalse(absorbs(RED, AbsorbPoint.HOME, day = day, slots = FULL_RED, energy = 61), "Turn $day with energy to waste")
                assertTrue(absorbs(RED, AbsorbPoint.HOME, day = day + 1, slots = FULL_RED, energy = 100, held = 1), "The turn after $day")
            }
        }

        @Test
        fun `absorbs reserved red the day before when Late Dec has no career race`() {
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(47, slots = FULL_RED, lateDecHasCareerRace = false), RED, AbsorbPoint.HOME))
        }

        @Test
        fun `absorbs an unreserved red once energy is 60 or less`() {
            assertTrue(absorbs(RED, AbsorbPoint.HOME, day = 10, slots = FULL_RED, energy = 60))
            assertFalse(absorbs(RED, AbsorbPoint.HOME, day = 10, slots = FULL_RED, energy = 61))
        }

        @Test
        fun `a red in the final phase waits for the final race`() {
            assertFalse(absorbs(RED, AbsorbPoint.HOME, day = 77, slots = FULL_RED, energy = 30, held = 1))
            assertTrue(absorbs(RED, AbsorbPoint.HOME, day = 77, slots = FULL_RED, energy = 30, held = 2))
            assertTrue(absorbs(RED, AbsorbPoint.HOME, day = 78, slots = FULL_RED, isRaceDay = true))
        }

        @Test
        fun `an unknown colour that may be red is held while energy would waste it`() {
            assertFalse(absorbs(null, AbsorbPoint.HOME, slots = TIED_WITH_RED, energy = 61))
            assertFalse(absorbs(null, AbsorbPoint.TRAINING, slots = TIED_WITH_RED, energy = 61, supports = 4))
        }

        @Test
        fun `an unknown colour that may be red is absorbed at low energy, on a race day, after a turn, or in a red run-up`() {
            assertTrue(absorbs(null, AbsorbPoint.HOME, slots = TIED_WITH_RED, energy = 60))
            assertTrue(absorbs(null, AbsorbPoint.HOME, slots = TIED_WITH_RED, isRaceDay = true))
            assertTrue(absorbs(null, AbsorbPoint.HOME, slots = TIED_WITH_RED, held = 1))
            assertTrue(absorbs(null, AbsorbPoint.HOME, day = 35, slots = TIED_WITH_RED))
            assertFalse(absorbs(null, AbsorbPoint.HOME, day = 34, slots = TIED_WITH_RED))
        }

        @Test
        fun `a tie between blue and yellow follows the blue and yellow rule`() {
            assertFalse(absorbs(null, AbsorbPoint.HOME, slots = TIED_WITHOUT_RED, energy = 30), "low energy only matters for a red")
            assertTrue(absorbs(null, AbsorbPoint.TRAINING, slots = TIED_WITHOUT_RED, energy = 100, supports = 2))
        }

        @Test
        fun `absorbs blue on Training over two supports`() {
            assertTrue(absorbs(BLUE, AbsorbPoint.TRAINING, supports = 2))
            assertFalse(absorbs(BLUE, AbsorbPoint.TRAINING, supports = 1))
        }

        @Test
        fun `a held blue takes any turn that can train, and caps out after two untrainable turns`() {
            assertTrue(absorbs(BLUE, AbsorbPoint.TRAINING, held = 1, supports = 1))
            assertFalse(absorbs(BLUE, AbsorbPoint.TRAINING, held = 1, supports = 0), "nothing can be trained")
            assertTrue(absorbs(BLUE, AbsorbPoint.TRAINING, held = 2, supports = 0), "must not rot past MAX_HOLD_WITHOUT_TRAINING")
            assertTrue(absorbs(BLUE, AbsorbPoint.TRAINING, held = 5, supports = 0), "must stay capped at 2+ untrainable turns")
        }

        @Test
        fun `with energy too low to train a blue is absorbed on the second held turn`() {
            assertFalse(absorbs(BLUE, AbsorbPoint.HOME, energy = 10))
            assertFalse(absorbs(BLUE, AbsorbPoint.HOME, energy = 10, held = 1))
            assertTrue(absorbs(BLUE, AbsorbPoint.HOME, energy = 10, held = 2))
        }

        @Test
        fun `a blue is held through one race, not several`() {
            for (raceDay in listOf(true, false)) {
                assertFalse(absorbs(BLUE, AbsorbPoint.RACE, isRaceDay = raceDay), "First race, career race $raceDay")
                assertTrue(absorbs(BLUE, AbsorbPoint.RACE, isRaceDay = raceDay, held = 1), "Second race, career race $raceDay")
            }
        }

        @Test
        fun `a blue that fills on a red race day still counts for the year-end level`() {
            for (day in listOf(48, 72)) assertTrue(absorbs(BLUE, AbsorbPoint.RACE, day = day, isRaceDay = true), "Turn $day")
            assertFalse(absorbs(BLUE, AbsorbPoint.RACE, day = 24, isRaceDay = true))
        }

        @Test
        fun `a blue or yellow in the run-up to a red race day is used immediately in Classic, or held one turn in Senior when nothing is trainable`() {
            // Classic Year discards the burst to leave the turn-48 red tree enough time.
            for (day in listOf(35, 47)) assertTrue(absorbs(BLUE, AbsorbPoint.TRAINING, day = day), "Turn $day")
            // Senior Year holds for 1 turn when nothing is trainable (e.g. low energy -> rest), then absorbs on the next turn or when trainable.
            for (day in listOf(59, 71)) {
                assertFalse(absorbs(YELLOW, AbsorbPoint.TRAINING, day = day, energy = 20, supports = 0), "Turn $day unheld & untrainable")
                assertTrue(absorbs(YELLOW, AbsorbPoint.TRAINING, day = day, energy = 80, supports = 1), "Turn $day trainable")
                assertTrue(absorbs(YELLOW, AbsorbPoint.TRAINING, day = day, energy = 20, held = 1, supports = 0), "Turn $day already held 1 turn")
            }
            for (day in listOf(34, 58)) assertFalse(absorbs(BLUE, AbsorbPoint.TRAINING, day = day), "Turn $day")
        }

        @Test
        fun `always absorbs a blue, yellow or unread Wisdom on turns 77 and 78`() {
            assertTrue(absorbs(BLUE, AbsorbPoint.HOME, day = 77))
            assertTrue(absorbs(YELLOW, AbsorbPoint.HOME, day = 78))
            // The final race day shows no Fragments panel, so a tree that filled on turn 77 still has an empty slot in the last read.
            val lastRead = List(7) { YELLOW } + null
            assertTrue(absorbs(null, AbsorbPoint.HOME, day = 78, slots = lastRead, energy = 100, isRaceDay = true))
        }

        @Test
        fun `maxWaitTurns 0 never waits for any colour or absorb point`() {
            fun immediate(wisdom: Goddess?, point: AbsorbPoint, day: Int = 20, slots: List<Goddess?> = FULL_BLUE, energy: Int = 100, isRaceDay: Boolean = false) =
                GrandmastersTreePolicy.shouldAbsorb(state(day, slots = slots, energy = energy, isRaceDay = isRaceDay, turnsHeld = 0), wisdom, point, bestSupports = 0, maxWaitTurns = 0)

            assertTrue(immediate(BLUE, AbsorbPoint.HOME))
            assertTrue(immediate(BLUE, AbsorbPoint.TRAINING))
            assertTrue(immediate(BLUE, AbsorbPoint.RACE, isRaceDay = true))
            assertTrue(immediate(YELLOW, AbsorbPoint.HOME))
            assertTrue(immediate(RED, AbsorbPoint.HOME, day = 10, slots = FULL_RED, energy = 100))
            assertTrue(immediate(RED, AbsorbPoint.HOME, day = 46, slots = FULL_RED, energy = 100))
            assertTrue(immediate(RED, AbsorbPoint.HOME, day = 74, slots = FULL_RED, energy = 100))
            assertTrue(immediate(null, AbsorbPoint.HOME, slots = TIED_WITH_RED, energy = 100))
        }

        @Test
        fun `maxWaitTurns 1 holds on turn 0 when warranted and forces absorb at turnsHeld 1`() {
            fun wait1(wisdom: Goddess?, point: AbsorbPoint, day: Int = 20, slots: List<Goddess?> = FULL_BLUE, energy: Int = 80, held: Int = 0, supports: Int = 0) =
                GrandmastersTreePolicy.shouldAbsorb(state(day, slots = slots, energy = energy, turnsHeld = held), wisdom, point, bestSupports = supports, maxWaitTurns = 1)

            // Turn 0 still respects holding conditions.
            assertFalse(wait1(BLUE, AbsorbPoint.HOME, held = 0))
            assertFalse(wait1(BLUE, AbsorbPoint.TRAINING, held = 0, supports = 0))
            assertFalse(wait1(RED, AbsorbPoint.HOME, day = 10, slots = FULL_RED, energy = 80, held = 0))
            assertFalse(wait1(RED, AbsorbPoint.HOME, day = 47, slots = FULL_RED, energy = 80, held = 0))
            assertFalse(wait1(RED, AbsorbPoint.HOME, day = 74, slots = FULL_RED, energy = 80, held = 0))

            // Turn 1 forces absorb across all colours and points.
            assertTrue(wait1(BLUE, AbsorbPoint.HOME, held = 1))
            assertTrue(wait1(BLUE, AbsorbPoint.TRAINING, held = 1, supports = 0))
            assertTrue(wait1(RED, AbsorbPoint.HOME, day = 10, slots = FULL_RED, energy = 80, held = 1))
            assertTrue(wait1(RED, AbsorbPoint.HOME, day = 47, slots = FULL_RED, energy = 80, held = 1))
            assertTrue(wait1(RED, AbsorbPoint.HOME, day = 74, slots = FULL_RED, energy = 80, held = 1))
        }

        @Test
        fun `maxWaitTurns 2 preserves 1-2 turn behavior and caps Late Dec and final-phase red waits`() {
            fun wait2(wisdom: Goddess?, point: AbsorbPoint, day: Int = 20, slots: List<Goddess?> = FULL_BLUE, energy: Int = 80, held: Int = 0, supports: Int = 0) =
                GrandmastersTreePolicy.shouldAbsorb(state(day, slots = slots, energy = energy, turnsHeld = held), wisdom, point, bestSupports = supports, maxWaitTurns = 2)

            assertFalse(wait2(BLUE, AbsorbPoint.HOME, held = 0))
            assertFalse(wait2(BLUE, AbsorbPoint.HOME, held = 1))
            assertTrue(wait2(BLUE, AbsorbPoint.HOME, held = 2))
            assertFalse(wait2(RED, AbsorbPoint.HOME, day = 71, slots = FULL_RED, held = 1))
            assertTrue(wait2(RED, AbsorbPoint.HOME, day = 71, slots = FULL_RED, held = 2))
            assertFalse(wait2(RED, AbsorbPoint.HOME, day = 75, slots = FULL_RED, held = 1))
            assertTrue(wait2(RED, AbsorbPoint.HOME, day = 76, slots = FULL_RED, held = 2))
        }
    }

    @Nested
    @DisplayName("Steering value of a fragment")
    inner class Steering {
        /** A single gem of the given colour. */
        private fun gem(goddess: Goddess, isDouble: Boolean = false) = FragmentGem(goddess, FragmentType.SPEED, isDouble)

        @Test
        fun `target colour into slot 1 earns the key bonus`() {
            assertEquals(0.10, GrandmastersTreePolicy.steeringBonus(EMPTY, RED, gem(RED)), 1e-9)
        }

        @Test
        fun `another colour into slot 1 is penalised`() {
            assertEquals(-0.05, GrandmastersTreePolicy.steeringBonus(EMPTY, RED, gem(BLUE)), 1e-9)
        }

        @Test
        fun `slot 5 is a key slot even when slot 1 missed`() {
            assertEquals(0.10, GrandmastersTreePolicy.steeringBonus(listOf(YELLOW, BLUE, BLUE, BLUE) + List(4) { null }, RED, gem(RED)), 1e-9)
        }

        @Test
        fun `a locked tree ignores colour`() {
            val locked = listOf(RED, BLUE, BLUE, BLUE, RED) + List(3) { null }
            assertEquals(0.0, GrandmastersTreePolicy.steeringBonus(locked, YELLOW, gem(BLUE)), 1e-9)
        }

        @Test
        fun `majority bonus once the key slots cannot both match`() {
            val split = listOf(RED, BLUE, BLUE, BLUE, BLUE) + List(3) { null }
            assertEquals(0.04, GrandmastersTreePolicy.steeringBonus(split, RED, gem(RED)), 1e-9)
        }

        @Test
        fun `no majority bonus for a colour that holds neither key slot`() {
            // Only the colours of slots 1 and 5 can win, so more red fragments cannot make a red Wisdom here.
            val split = listOf(YELLOW, BLUE, BLUE, BLUE, BLUE) + List(3) { null }
            assertEquals(0.0, GrandmastersTreePolicy.steeringBonus(split, RED, gem(RED)), 1e-9)
        }

        @Test
        fun `a double counts both landing slots and its own bonus`() {
            val started = listOf(RED, BLUE, YELLOW) + List(5) { null }
            assertEquals(0.13, GrandmastersTreePolicy.steeringBonus(started, RED, gem(RED, isDouble = true)), 1e-9)
        }

        @Test
        fun `a reserved red raises the key slot stakes`() {
            assertEquals(0.25, GrandmastersTreePolicy.steeringBonus(EMPTY, RED, gem(RED), redReserved = true), 1e-9)
            assertEquals(-0.10, GrandmastersTreePolicy.steeringBonus(EMPTY, RED, gem(BLUE), redReserved = true), 1e-9)
            assertEquals(0.0, GrandmastersTreePolicy.steeringBonus(listOf(RED, BLUE) + List(6) { null }, RED, gem(RED), redReserved = true), 1e-9)
        }

        @Test
        fun `no gem or a full tree is worth nothing`() {
            assertEquals(0.0, GrandmastersTreePolicy.steeringBonus(EMPTY, RED, null), 1e-9)
            assertEquals(0.0, GrandmastersTreePolicy.steeringBonus(FULL_BLUE, RED, gem(RED)), 1e-9)
        }
    }

    @Nested
    @DisplayName("Divine Wisdom colour")
    inner class Wisdom {
        @Test
        fun `matching slots 1 and 5 lock the colour`() {
            assertEquals(YELLOW, GrandmastersTreePolicy.wisdomColour(listOf(YELLOW, BLUE, BLUE, BLUE, YELLOW, BLUE, BLUE, BLUE)))
        }

        @Test
        fun `otherwise the majority wins`() {
            assertEquals(BLUE, GrandmastersTreePolicy.wisdomColour(listOf(BLUE, BLUE, BLUE, BLUE, YELLOW, YELLOW, YELLOW, RED)))
        }

        @Test
        fun `only the colours of slots 1 and 5 can win`() {
            // The turn-11 tree on device: blue held the most fragments, but the Wisdom came out red.
            assertEquals(RED, GrandmastersTreePolicy.wisdomColour(listOf(YELLOW, BLUE, BLUE, RED, RED, BLUE, RED, BLUE)))
        }

        @Test
        fun `a tie between the key colours is unknown`() {
            assertNull(GrandmastersTreePolicy.wisdomColour(listOf(YELLOW, BLUE, BLUE, BLUE, RED, BLUE, BLUE, BLUE)))
        }

        @Test
        fun `a four-four split with mismatched key slots is unknown`() {
            val slots = listOf(BLUE, BLUE, BLUE, BLUE, RED, RED, RED, RED)
            assertNull(GrandmastersTreePolicy.wisdomColour(slots))
            assertEquals("tie (BLUE/RED)", GrandmastersTreePolicy.describeWisdomColour(slots, null))
        }

        @Test
        fun `describeWisdomColour distinguishes hidden incomplete panels and ties from unreadable key slots`() {
            // T46: BYYRRBYY -> B=2, R=2 (tie ignored Y majority)
            val t46 = listOf(BLUE, YELLOW, YELLOW, RED, RED, BLUE, YELLOW, YELLOW)
            assertNull(GrandmastersTreePolicy.wisdomColour(t46))
            assertEquals("tie (BLUE/RED)", GrandmastersTreePolicy.describeWisdomColour(t46, null))

            // T78: hidden panel with incomplete cache
            val t78 = listOf(YELLOW, BLUE, BLUE, RED, BLUE, null, null, null)
            assertEquals("hidden panel (incomplete slots)", GrandmastersTreePolicy.describeWisdomColour(t78, null, panelHidden = true))

            // Unreadable key slot
            val unread = listOf(null, BLUE, BLUE, BLUE, RED, RED, RED, RED)
            assertEquals("unknown colour", GrandmastersTreePolicy.describeWisdomColour(unread, null))
            assertEquals("YELLOW", GrandmastersTreePolicy.describeWisdomColour(t46, YELLOW))
        }
    }

    @Nested
    @DisplayName("Scenario event picks")
    inner class Events {
        @Test
        fun `Change of Pace follows the target colour`() {
            assertEquals(0, GrandmastersTreePolicy.changeOfPaceOption(state(18, 1, 0, 1)))
            assertEquals(1, GrandmastersTreePolicy.changeOfPaceOption(state(3)))
            assertEquals(2, GrandmastersTreePolicy.changeOfPaceOption(state(12, 1, 0, 0)))
        }

        @Test
        fun `Change of Pace takes the SP option with a full tree`() {
            assertEquals(0, GrandmastersTreePolicy.changeOfPaceOption(state(3, slots = FULL_BLUE)))
        }

        @Test
        fun `option labels name their goddess`() {
            assertEquals(BLUE, GrandmastersTreePolicy.goddessFromOptionLabel("Godolphin Barb"))
            assertEquals(RED, GrandmastersTreePolicy.goddessFromOptionLabel("Darley Arabian"))
            assertEquals(YELLOW, GrandmastersTreePolicy.goddessFromOptionLabel("Byer1ey Turk"))
            assertNull(GrandmastersTreePolicy.goddessFromOptionLabel("In return, we must"))
        }

        @Test
        fun `Those Who Ran Before taps the row of the highest goddess`() {
            val levels = InsightLevels(blue = 4, red = 3, yellow = 3)
            assertEquals(0, GrandmastersTreePolicy.thoseWhoRanBeforeOption(listOf(BLUE, RED, YELLOW), levels))
            assertEquals(1, GrandmastersTreePolicy.thoseWhoRanBeforeOption(listOf(RED, BLUE, YELLOW), levels))
        }

        @Test
        fun `one unreadable row is the goddess left over`() {
            assertEquals(1, GrandmastersTreePolicy.thoseWhoRanBeforeOption(listOf(BLUE, null, YELLOW), InsightLevels(2, 4, 2)))
        }

        @Test
        fun `unreadable rows fall back to the order seen on device`() {
            assertEquals(1, GrandmastersTreePolicy.thoseWhoRanBeforeOption(listOf(null, null, null), InsightLevels(2, 4, 2)))
            assertEquals(0, GrandmastersTreePolicy.thoseWhoRanBeforeOption(emptyList(), InsightLevels(4, 2, 2)))
        }
    }

    @Nested
    @DisplayName("Insight Levels")
    inner class Levels {
        @Test
        fun `bumping stops at 5`() {
            assertEquals(InsightLevels(1, 0, 0), InsightLevels(0, 0, 0).bumped(BLUE))
            assertEquals(InsightLevels(0, 5, 0), InsightLevels(0, 5, 0).bumped(RED))
            assertEquals(4, InsightLevels(1, 2, 4).of(YELLOW))
        }
    }
}
