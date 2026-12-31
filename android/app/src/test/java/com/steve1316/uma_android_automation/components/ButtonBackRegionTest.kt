package com.steve1316.uma_android_automation.components

import com.steve1316.automation_library.data.SharedData
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("ButtonBack search region tests")
class ButtonBackRegionTest {
    private var savedWidth = 0
    private var savedHeight = 0

    @BeforeEach
    fun saveDimensions() {
        savedWidth = SharedData.displayWidth
        savedHeight = SharedData.displayHeight
        SharedData.displayWidth = 1080
        SharedData.displayHeight = 1920
        Region.refresh()
    }

    @AfterEach
    fun restoreDimensions() {
        SharedData.displayWidth = savedWidth
        SharedData.displayHeight = savedHeight
        Region.refresh()
    }

    private fun contains(region: IntArray, x: Int, y: Int): Boolean {
        val rx = region[0]
        val ry = region[1]
        val rw = region[2]
        val rh = region[3]
        return x >= rx && x < rx + rw && y >= ry && y < ry + rh
    }

    @Test
    fun `bottomLeftFifth covers real footer Back taps and excludes training event false matches`() {
        assertArrayEquals(intArrayOf(0, 1536, 540, 384), Region.bottomLeftFifth)
        assertTrue(ButtonBack.template.region.contentEquals(Region.bottomLeftFifth))

        // Real footer Back button taps observed on 1080x1920
        assertTrue(contains(ButtonBack.template.region, 136, 1844))
        assertTrue(contains(ButtonBack.template.region, 160, 1849))

        // False match on Eyes of Tanzanite choice screen and Option 3 horseshoe row
        assertFalse(contains(ButtonBack.template.region, 562, 1470))
        assertFalse(contains(ButtonBack.template.region, 180, 1342))
    }
}
