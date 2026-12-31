package com.steve1316.uma_android_automation.types

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("stripEvolveRibbonNoise Tests")
class StripEvolveRibbonNoiseTest {
    @Test
    fun `strips multi-line Ready to evolve ribbon`() {
        assertEquals("Rising Dragon", stripEvolveRibbonNoise("Ready to evolve!\nRising Dragon"))
        assertEquals("Rising Dragon", stripEvolveRibbonNoise("Ready to\nevolve!\nRising Dragon"))
        assertEquals("Rising Dragon", stripEvolveRibbonNoise("Evolvable\nRising Dragon"))
    }

    @Test
    fun `strips inline prefix and suffix ribbon noise with OCR typos`() {
        assertEquals("Rising Dragon", stripEvolveRibbonNoise("Ready to ev0lve! Rising Dragon"))
        assertEquals("Rising Dragon", stripEvolveRibbonNoise("Evolvable Rising Dragon"))
        assertEquals("Rising Dragon", stripEvolveRibbonNoise("Rising Dragon Ready to evolve!"))
        assertEquals("Rising Dragon", stripEvolveRibbonNoise("Rising Dragon Evolvable"))
    }

    @Test
    fun `leaves normal skill names untouched`() {
        assertEquals("Professor of Curvature", stripEvolveRibbonNoise("Professor of Curvature"))
        assertEquals("Standard Distance ○", stripEvolveRibbonNoise("Standard Distance ○"))
        assertEquals("Swinging Maestro", stripEvolveRibbonNoise("Swinging Maestro"))
    }

    @Test
    fun `returns trimmed raw text when only ribbon text is present`() {
        assertEquals("Ready to evolve!", stripEvolveRibbonNoise("  Ready to evolve!  "))
        assertEquals("", stripEvolveRibbonNoise("   "))
    }
}
