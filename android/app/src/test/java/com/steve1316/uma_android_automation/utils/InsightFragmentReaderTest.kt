package com.steve1316.uma_android_automation.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** Unit tests for the pure parts of [InsightFragmentReader]: the goddess hue bands, the majority vote and the Insight Level text. */
@DisplayName("InsightFragmentReader Tests")
class InsightFragmentReaderTest {
    @Test
    fun `red band wraps around both ends of the hue circle`() {
        assertEquals(Goddess.RED, InsightFragmentReader.goddessForHue(0))
        assertEquals(Goddess.RED, InsightFragmentReader.goddessForHue(10))
        assertNull(InsightFragmentReader.goddessForHue(11))
        assertEquals(Goddess.RED, InsightFragmentReader.goddessForHue(165))
        assertEquals(Goddess.RED, InsightFragmentReader.goddessForHue(179))
    }

    @Test
    fun `yellow band ends at 35`() {
        assertEquals(Goddess.YELLOW, InsightFragmentReader.goddessForHue(15))
        assertEquals(Goddess.YELLOW, InsightFragmentReader.goddessForHue(35))
        assertNull(InsightFragmentReader.goddessForHue(36))
    }

    @Test
    fun `blue band spans 95 to 125`() {
        assertNull(InsightFragmentReader.goddessForHue(94))
        assertEquals(Goddess.BLUE, InsightFragmentReader.goddessForHue(95))
        assertEquals(Goddess.BLUE, InsightFragmentReader.goddessForHue(125))
        assertNull(InsightFragmentReader.goddessForHue(126))
    }

    @Test
    fun `majority picks the goddess with the most pixels`() {
        assertEquals(Goddess.BLUE, InsightFragmentReader.majorityGoddess(mapOf(Goddess.BLUE to 300, Goddess.RED to 40), minPixels = 50))
    }

    @Test
    fun `majority tie gives no goddess`() {
        assertNull(InsightFragmentReader.majorityGoddess(mapOf(Goddess.BLUE to 200, Goddess.YELLOW to 200), minPixels = 50))
    }

    @Test
    fun `majority below the pixel floor gives no goddess`() {
        assertNull(InsightFragmentReader.majorityGoddess(mapOf(Goddess.RED to 49), minPixels = 50))
        assertNull(InsightFragmentReader.majorityGoddess(emptyMap(), minPixels = 50))
    }

    @Test
    fun `level text parses Lvl, MAX and Unobtained`() {
        assertEquals(3, InsightFragmentReader.parseInsightLevel("Lvl 3"))
        assertEquals(4, InsightFragmentReader.parseInsightLevel("LvI 4"))
        assertEquals(5, InsightFragmentReader.parseInsightLevel("MAX"))
        assertEquals(0, InsightFragmentReader.parseInsightLevel("Unobtained"))
        assertNull(InsightFragmentReader.parseInsightLevel(""))
    }
}
