package com.steve1316.uma_android_automation.bot

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SkillDatabaseLookupTest {
    private val canonical =
        listOf(
            "Flashy☆Landing",
            "OMG! (ﾟ∀ﾟ) The Final Sprint! ☆",
            "Corner Connoisseur",
            "Right-Handed ○",
            "Right-Handed ◎",
            "Right-Handed ×",
        )
    private val index = buildNormalizedSkillIndex(canonical)

    @Test
    fun `matches decorative unicode and kaomoji OCR misreads exactly via normalized index`() {
        val noFuzzy: (String, List<String>) -> String? = { _, _ -> null }
        assertEquals(
            "Flashy☆Landing",
            resolveSkillName("Flashy*Landing", canonical, index, fuzzySearch = false, fuzzyMatcher = noFuzzy),
        )
        assertEquals(
            "OMG! (ﾟ∀ﾟ) The Final Sprint! ☆",
            resolveSkillName("OMG! (' ) The Final Sprint! *", canonical, index, fuzzySearch = false, fuzzyMatcher = noFuzzy),
        )
    }

    @Test
    fun `preserves circle, double-circle, and cross tier markers`() {
        assertNotEquals(normalizeSkillLookupKey("Right-Handed ○"), normalizeSkillLookupKey("Right-Handed ◎"))
        assertNotEquals(normalizeSkillLookupKey("Right-Handed ○"), normalizeSkillLookupKey("Right-Handed ×"))
        assertNotEquals(normalizeSkillLookupKey("Right-Handed ◎"), normalizeSkillLookupKey("Right-Handed ×"))

        val noFuzzy: (String, List<String>) -> String? = { _, _ -> null }
        assertEquals("Right-Handed ◎", resolveSkillName("Right-Handed ◎", canonical, index, false, noFuzzy))
        assertEquals("Right-Handed ○", resolveSkillName("Right-Handed ○", canonical, index, false, noFuzzy))
        assertEquals("Right-Handed ×", resolveSkillName("Right-Handed ×", canonical, index, false, noFuzzy))
    }

    @Test
    fun `prefers exact match before normalized and fuzzy fallback`() {
        var fuzzyCalls = 0
        val fuzzy: (String, List<String>) -> String? = { _, _ ->
            fuzzyCalls++
            "Corner Connoisseur"
        }
        assertEquals("Flashy☆Landing", resolveSkillName("Flashy☆Landing", canonical, index, true, fuzzy))
        assertEquals("Flashy☆Landing", resolveSkillName("Flashy*Landing", canonical, index, true, fuzzy))
        assertEquals(0, fuzzyCalls)
    }

    @Test
    fun `falls back to normalized fuzzy match when raw fuzzy fails`() {
        val fuzzy: (String, List<String>) -> String? = { query, choices ->
            if (query == "flashy landng" && "flashy landing" in choices) "flashy landing" else null
        }
        assertEquals(
            "Flashy☆Landing",
            resolveSkillName("Flashy*Landng", canonical, index, fuzzySearch = true, fuzzyMatcher = fuzzy),
        )
        assertNull(resolveSkillName("Flashy*Landng", canonical, index, fuzzySearch = false, fuzzyMatcher = fuzzy))
    }
}
