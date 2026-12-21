package com.steve1316.uma_android_automation.bot.dailies

import net.ricecode.similarity.LevenshteinDistanceStrategy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.roundToInt

/** Unit tests for matching an OCR'd Club item row to the item chosen in settings. */
@DisplayName("Club item name matching")
class ItemNameMatchingTest {
    /** Every item the app offers, read from the frontend's lists so a new item is checked too. */
    private val items: List<String> by lazy {
        val source = File("../../src/data/dailies.ts").readText()
        namesIn(source, "SHOES") + namesIn(source, "SASHES").map { "$it Winner's Sash" }
    }

    /**
     * Reads one list of names out of the frontend's Dailies data.
     *
     * @param source The text of the data file.
     * @param list The list's constant name.
     * @return The names in the list.
     */
    private fun namesIn(source: String, list: String): List<String> {
        val body = source.substringAfter("export const $list: string[] = [").substringBefore("]")
        return Regex("\"(.*?)\"").findAll(body).map { it.groupValues[1] }.toList()
    }

    @Test
    @DisplayName("Misreads seen on the device still match")
    fun testSeenMisreads() {
        assertTrue(matchItemName("Queen Elizabeth Il Cup Winner's Sash", "Queen Elizabeth II Cup Winner's Sash"), "II is read as Il")
        assertTrue(matchItemName("Tokyo Daishoten VWinner's Sash", "Tokyo Daishoten Winner's Sash"), "One extra letter")
        assertTrue(matchItemName("Hanshin .J.F. Winner's Sash", "Hanshin J.F. Winner's Sash"), "Punctuation is ignored")
        assertTrue(matchItemName("irt Racing Shoes", "Dirt Racing Shoes"), "The first letter is lost at the crop edge")
    }

    @Test
    @DisplayName("Text that is not the item does not match")
    fun testRejects() {
        assertFalse(matchItemName("", "Oka Sho Winner's Sash"), "An empty read")
        assertFalse(matchItemName("Asc", "Oka Sho Winner's Sash"), "The sort button that covers the last row")
        assertFalse(matchItemName("Tokyo Daishoten VVWinner's Sash", "Tokyo Daishoten Winner's Sash"), "Two wrong letters")
        assertFalse(matchItemName("uka Sho Winner's Sash", "Oka Sho Winner's Sash"), "A clipped Shuka Sho is one letter from Oka Sho")
    }

    @Test
    @DisplayName("No row text can match two items")
    fun testItemsStayDistinct() {
        assertEquals(39, items.size, "5 shoes and 34 sashes")
        for (item in items) {
            for (dropped in 0..2) {
                assertEquals(listOf(item), items.filter { matchItemName(item.drop(dropped), it) }, "\"${item.drop(dropped)}\" must match only its own item")
            }
        }
        // Two names that start alike need three edits between them, or one misread letter in each could meet in the middle.
        val names = items.map { normalizeItemName(it) }
        for (a in names) {
            for (b in names.filter { it != a && it.first() == a.first() }) {
                val edits = ((1.0 - LevenshteinDistanceStrategy().score(a, b)) * maxOf(a.length, b.length)).roundToInt()
                assertTrue(edits >= 3, "$a and $b are only $edits edits apart")
            }
        }
    }
}
