package com.steve1316.uma_android_automation.types

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * Unit tests for [evolveRibbonBand], the frame region searched for a Skills list row's evolve ribbon. The ribbon starts about 12 px above the
 * row's card, so the band has to reach above the card's top edge.
 */
@DisplayName("evolveRibbonBand Tests")
class EvolveRibbonBandTest {
    @Test
    fun `band straddles the card's top-left edge`() {
        assertEquals(BoundingBox(0, 724, 388, 80), evolveRibbonBand(BoundingBox(48, 764, 984, 248), 1080, 1920))
    }

    @Test
    fun `band holds the Ready to evolve ribbon seen on device`() {
        // Capture 350: the ribbon spans (55,752)-(282,782) above a card whose top edge is at y 764.
        val band = evolveRibbonBand(BoundingBox(48, 764, 984, 248), 1080, 1920)
        assertTrue(band.x <= 55 && band.x + band.w >= 282)
        assertTrue(band.y <= 752 && band.y + band.h >= 782)
    }

    @Test
    fun `band is clamped at the top of the frame`() {
        assertEquals(BoundingBox(0, 0, 388, 60), evolveRibbonBand(BoundingBox(48, 20, 984, 248), 1080, 1920))
    }

    @Test
    fun `band is clamped at the bottom and right of the frame`() {
        assertEquals(BoundingBox(852, 1860, 228, 60), evolveRibbonBand(BoundingBox(900, 1900, 180, 20), 1080, 1920))
    }
}
