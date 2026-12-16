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
        fun `matches every tree of the manual run`() {
            val expected =
                listOf(
                    Triple(3, intArrayOf(0, 0, 0), BLUE),
                    Triple(12, intArrayOf(1, 0, 0), YELLOW),
                    Triple(18, intArrayOf(1, 0, 1), RED),
                    Triple(25, intArrayOf(1, 1, 1), BLUE),
                    Triple(32, intArrayOf(2, 1, 1), YELLOW),
                    Triple(39, intArrayOf(2, 1, 2), RED),
                    Triple(49, intArrayOf(2, 2, 2), BLUE),
                    Triple(51, intArrayOf(3, 2, 2), YELLOW),
                    Triple(58, intArrayOf(3, 2, 3), BLUE),
                    Triple(63, intArrayOf(4, 2, 3), RED),
                    Triple(73, intArrayOf(4, 3, 3), BLUE),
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
            assertNotEquals(RED, GrandmastersTreePolicy.targetGoddess(state(35, 2, 1, 2)))
        }

        @Test
        fun `reserves red when the next tree would miss turn 48`() {
            assertEquals(RED, GrandmastersTreePolicy.targetGoddess(state(36, 2, 1, 2)))
        }

        @Test
        fun `a partly filled tree is counted from its free slots`() {
            assertEquals(RED, GrandmastersTreePolicy.targetGoddess(state(38, 2, 1, 2, slots = listOf(YELLOW, YELLOW, YELLOW))))
        }

        @Test
        fun `too late for turn 48 targets the next gate`() {
            assertEquals(BLUE, GrandmastersTreePolicy.targetGoddess(state(45, 2, 2, 2)))
        }

        @Test
        fun `isRedReserved is true only inside the window`() {
            assertTrue(GrandmastersTreePolicy.isRedReserved(state(36, 2, 1, 2)))
            assertTrue(GrandmastersTreePolicy.isRedReserved(state(61, 3, 2, 2)))
            assertFalse(GrandmastersTreePolicy.isRedReserved(state(35, 2, 1, 2)))
            assertFalse(GrandmastersTreePolicy.isRedReserved(state(45, 2, 2, 2)))
            assertFalse(GrandmastersTreePolicy.isRedReserved(state(74, 4, 3, 3)))
        }

        @Test
        fun `a reserved red tree skips the skill hint while a key slot is next`() {
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(36, 2, 1, 2)), "slot 1 is next")
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(64, 3, 2, 2, slots = listOf(RED, BLUE, BLUE, YELLOW))), "slot 5 is next")
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(63, 3, 2, 2, slots = listOf(RED, BLUE))), "slot 3 is not a key slot")
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(20, 1, 0, 1)), "no red reserved")
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(36, 2, 1, 2, slots = FULL_BLUE)), "full tree")
        }

        @Test
        fun `a pending Wisdom skips the skill hint so the Training absorb check runs`() {
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(74, 4, 3, 2, slots = FULL_BLUE), wisdomPending = true))
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(20, 1, 0, 1, slots = FULL_BLUE), wisdomPending = true))
        }

        @Test
        fun `a double from slot 4 can reach slot 5 on a reserved red tree`() {
            assertTrue(GrandmastersTreePolicy.shouldSkipSkillHint(state(64, 3, 2, 2, slots = listOf(RED, BLUE, BLUE))))
        }

        @Test
        fun `a full reserved tree has no next slot to guard`() {
            assertFalse(GrandmastersTreePolicy.shouldSkipSkillHint(state(44, 2, 1, 2, slots = FULL_BLUE)))
        }
    }

    @Nested
    @DisplayName("When to absorb a full tree")
    inner class Absorb {
        @Test
        fun `holds a reserved red until the Late Dec race day`() {
            val red = List(8) { RED }
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(44, slots = red, energy = 30), RED, AbsorbPoint.HOME))
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(47, slots = red), RED, AbsorbPoint.HOME))
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(48, slots = red, isRaceDay = true), RED, AbsorbPoint.HOME))
        }

        @Test
        fun `absorbs reserved red the day before when Late Dec has no career race`() {
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(47, slots = List(8) { RED }, lateDecHasCareerRace = false), RED, AbsorbPoint.HOME))
        }

        @Test
        fun `an unknown colour is held while energy would waste a red`() {
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(19, slots = FULL_BLUE, energy = 78), null, AbsorbPoint.HOME))
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(19, slots = FULL_BLUE, energy = 78), null, AbsorbPoint.TRAINING, bestSupports = 4))
        }

        @Test
        fun `an unknown colour is absorbed at low energy, on a race day, after two turns, or at the end`() {
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(19, slots = FULL_BLUE, energy = 50), null, AbsorbPoint.HOME))
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(20, slots = FULL_BLUE, isRaceDay = true), null, AbsorbPoint.HOME))
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(20, slots = FULL_BLUE, turnsHeld = 2), null, AbsorbPoint.HOME))
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(77, slots = FULL_BLUE, energy = 90), null, AbsorbPoint.HOME))
        }

        @Test
        fun `holds blue at home on a plain turn`() {
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(20, slots = FULL_BLUE, turnsHeld = 1), BLUE, AbsorbPoint.HOME))
        }

        @Test
        fun `absorbs blue on Training only over three supports`() {
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(20, slots = FULL_BLUE), BLUE, AbsorbPoint.TRAINING, bestSupports = 3))
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(20, slots = FULL_BLUE), BLUE, AbsorbPoint.TRAINING, bestSupports = 2))
        }

        @Test
        fun `absorbs blue after holding it two turns`() {
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(20, slots = FULL_BLUE, turnsHeld = 2), BLUE, AbsorbPoint.HOME))
        }

        @Test
        fun `always absorbs on turns 77 and 78`() {
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(77, slots = FULL_BLUE), BLUE, AbsorbPoint.HOME))
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(78, slots = FULL_BLUE), YELLOW, AbsorbPoint.HOME))
        }

        @Test
        fun `a blue or yellow in the run-up to a red race day is used at once`() {
            // Holding it would leave the next tree, the red one, too little time before the race day.
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(66, slots = FULL_BLUE), BLUE, AbsorbPoint.HOME))
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(35, slots = FULL_BLUE), null, AbsorbPoint.HOME))
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(60, slots = List(8) { YELLOW }), YELLOW, AbsorbPoint.HOME))
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(34, slots = FULL_BLUE), BLUE, AbsorbPoint.HOME))
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(52, slots = FULL_BLUE), BLUE, AbsorbPoint.HOME))
        }

        @Test
        fun `absorbs an unreserved red once energy is 50 or less`() {
            val red = List(8) { RED }
            assertTrue(GrandmastersTreePolicy.shouldAbsorb(state(10, slots = red, energy = 50), RED, AbsorbPoint.HOME))
            assertFalse(GrandmastersTreePolicy.shouldAbsorb(state(10, slots = red, energy = 51), RED, AbsorbPoint.HOME))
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
            assertNull(GrandmastersTreePolicy.wisdomColour(listOf(BLUE, BLUE, BLUE, BLUE, RED, RED, RED, RED)))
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
