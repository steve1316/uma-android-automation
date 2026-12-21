package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.RaceGrade
import com.steve1316.uma_android_automation.types.TrackDistance
import com.steve1316.uma_android_automation.types.TrackSurface
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.opencv.core.Point

/**
 * Unit tests for the extra race row helpers.
 * Each double-star row must give its name, fans and tap point from that same row, even when single-star rows sit between them.
 */
@DisplayName("Extra race rows")
class ExtraRaceRowsTest {
    /**
     * Build a database race with only the fields these tests compare.
     *
     * @param name The race name.
     * @param fans The fans the race gives.
     * @param grade The race grade.
     * @returns The race.
     */
    private fun race(name: String, fans: Int, grade: RaceGrade = RaceGrade.G2): Racing.RaceData =
        Racing.RaceData(name, grade, fans, name, TrackSurface.TURF, TrackDistance.MEDIUM, 33)

    /**
     * Build a row whose star sits at a made-up spot.
     *
     * @param fans The fans the row gives.
     * @param isRival Whether the row carries the Rival Racer label.
     * @returns The row.
     */
    private fun row(fans: Int, isRival: Boolean = false): Racing.ExtraRaceRow = Racing.ExtraRaceRow(Point(881.0, 1000.0), "Race $fans", null, fans, isRival)

    @Test
    @DisplayName("pairFansLabel picks the label on the star's row")
    fun testPairFansLabelPicksSameRow() {
        val label = Racing.pairFansLabel(Point(881.0, 1000.0), listOf(Point(700.0, 990.0), Point(700.0, 1150.0)), 40.0)
        assertEquals(Point(700.0, 990.0), label)
    }

    @Test
    @DisplayName("pairFansLabel returns null when no label is near")
    fun testPairFansLabelNoneNear() {
        assertNull(Racing.pairFansLabel(Point(881.0, 1000.0), listOf(Point(700.0, 1150.0)), 40.0))
    }

    @Test
    @DisplayName("resolveRowRace uses the database fans for one match")
    fun testResolveRowRaceOneMatch() {
        val match = race("Kyoto Shimbun Hai", 5400)
        val result = Racing.resolveRowRace(listOf(match)) { throw AssertionError("OCR must not run for a single match") }
        assertEquals(match to 5400, result)
    }

    @Test
    @DisplayName("resolveRowRace breaks a same-track tie by fans")
    fun testResolveRowRaceTieByFans() {
        val oaks = race("Japanese Oaks", 11000, RaceGrade.G1)
        val derby = race("Tokyo Yushun (Japanese Derby)", 20000, RaceGrade.G1)
        assertEquals(derby to 20000, Racing.resolveRowRace(listOf(oaks, derby)) { 20000 })
    }

    @Test
    @DisplayName("resolveRowRace keeps the first sibling on a failed OCR")
    fun testResolveRowRaceTieFailedOcr() {
        val oaks = race("Japanese Oaks", 11000, RaceGrade.G1)
        val derby = race("Tokyo Yushun (Japanese Derby)", 20000, RaceGrade.G1)
        assertEquals(oaks to 11000, Racing.resolveRowRace(listOf(oaks, derby)) { -1 })
    }

    @Test
    @DisplayName("resolveRowRace falls back to OCR with no match")
    fun testResolveRowRaceNoMatch() {
        assertEquals(null to 3600, Racing.resolveRowRace(emptyList()) { 3600 })
    }

    @Test
    @DisplayName("chooseExtraRaceIndex picks Kyoto Shimbun Hai over Principal Stakes")
    fun testChooseTurn33() {
        assertEquals(0, Racing.chooseExtraRaceIndex(listOf(row(5400), row(2000)), preferTopRow = false))
    }

    @Test
    @DisplayName("chooseExtraRaceIndex prefers the top row when forced")
    fun testChooseForcedTopRow() {
        assertEquals(0, Racing.chooseExtraRaceIndex(listOf(row(2000), row(5400)), preferTopRow = true))
    }

    @Test
    @DisplayName("chooseExtraRaceIndex prefers rivals")
    fun testChoosePrefersRival() {
        assertEquals(1, Racing.chooseExtraRaceIndex(listOf(row(9000), row(3000, isRival = true)), preferTopRow = false))
    }

    @Test
    @DisplayName("chooseExtraRaceIndex returns -1 when every row's fans are unreadable")
    fun testChooseAllUnreadable() {
        assertEquals(-1, Racing.chooseExtraRaceIndex(listOf(row(-1), row(-1)), preferTopRow = false))
        assertEquals(-1, Racing.chooseExtraRaceIndex(emptyList(), preferTopRow = false))
    }

    @Test
    @DisplayName("chooseExtraRaceIndex keeps a lone row with unreadable fans")
    fun testChooseLoneRowUnreadable() {
        assertEquals(0, Racing.chooseExtraRaceIndex(listOf(row(-1)), preferTopRow = false))
    }
}
