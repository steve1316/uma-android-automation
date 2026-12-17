package com.steve1316.uma_android_automation.bot.career_setup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.opencv.core.Point

/** Unit tests for the career-end Skill Evolution picks. */
@DisplayName("CareerCompletion")
class CareerCompletionTest {
    @Nested
    @DisplayName("evolutionPickPoints")
    inner class EvolutionPickPoints {
        // Capture 424: the "Don't evolve" labels sit at y 645 and 1458, their evolved cards' radios at y 450 and 1258.
        private val labels = listOf(Point(287.0, 1458.0), Point(287.0, 645.0))

        @Test
        fun `evolving taps the evolved card's radio above each label, top to bottom`() {
            assertEquals(listOf(Point(95.0, 445.0), Point(95.0, 1258.0)), evolutionPickPoints(labels, evolve = true))
        }

        @Test
        fun `not evolving taps each Don't evolve radio, top to bottom`() {
            assertEquals(listOf(Point(95.0, 645.0), Point(95.0, 1458.0)), evolutionPickPoints(labels, evolve = false))
        }

        @Test
        fun `a radio scrolled above the list is left alone`() {
            assertEquals(listOf(Point(95.0, 1258.0)), evolutionPickPoints(labels, evolve = true, minY = 500.0))
        }
    }
}
