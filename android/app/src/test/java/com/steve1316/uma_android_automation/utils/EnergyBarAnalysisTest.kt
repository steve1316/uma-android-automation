package com.steve1316.uma_android_automation.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EnergyBarAnalysisTest {
    @Test
    fun `classifies filled, empty, and ignored HSV pixels`() {
        // Bright desaturated gray (Late July brightness shift) must be EMPTY, never FILLED.
        assertEquals(EnergyPixelClass.EMPTY, classifyEnergyHsv(h = 0, s = 0, v = 140))
        assertEquals(EnergyPixelClass.EMPTY, classifyEnergyHsv(h = 90, s = 30, v = 190))

        // Low-hue red/orange bar must be FILLED (previously dropped by H>=5).
        assertEquals(EnergyPixelClass.FILLED, classifyEnergyHsv(h = 2, s = 200, v = 220))
        // Green/yellow bar pixels must be FILLED.
        assertEquals(EnergyPixelClass.FILLED, classifyEnergyHsv(h = 60, s = 180, v = 200))

        // Dark borders and specular highlights are ignored.
        assertEquals(EnergyPixelClass.IGNORE, classifyEnergyHsv(h = 0, s = 0, v = 40))
        assertEquals(EnergyPixelClass.IGNORE, classifyEnergyHsv(h = 0, s = 10, v = 240))
    }

    @Test
    fun `computes fill percentage and returns null when no pixels matched`() {
        assertNull(computeEnergyFillPercent(colorPixels = 0, grayPixels = 0))
        assertEquals(0, computeEnergyFillPercent(colorPixels = 0, grayPixels = 100))
        assertEquals(50, computeEnergyFillPercent(colorPixels = 50, grayPixels = 50))
        assertEquals(100, computeEnergyFillPercent(colorPixels = 80, grayPixels = 0))
    }
}
