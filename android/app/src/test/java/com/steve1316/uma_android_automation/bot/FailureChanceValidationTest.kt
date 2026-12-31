package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.StatName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * Unit tests for the failure-chance sanity clamp in `Training.crossValidateFailureChances`. It rejects an OCR read that sits far above the energy-based estimate (e.g. 99% at
 * 100% energy), which was stranding the bot in energy recovery on full-energy turns after a bogus read got cached.
 */
@DisplayName("Failure-chance cross-validation")
class FailureChanceValidationTest {
    @Test
    @DisplayName("Impossible high reads at full energy are clamped to the energy estimate (0%)")
    fun testClampsImplausibleReadsAtFullEnergy() {
        // The exact reported failure: at 100% energy the estimate is 0% for every stat, so a read of 99% (physicals) / 62% (Wit) is an OCR misread and must clamp to 0.
        val input =
            listOf(
                StatName.SPEED to 99,
                StatName.STAMINA to 99,
                StatName.POWER to 99,
                StatName.GUTS to 99,
                StatName.WIT to 62,
            )
        val corrected = Training.crossValidateFailureChances(input, currentEnergy = 100)
        for (stat in StatName.entries) {
            assertEquals(0, corrected[stat], "$stat must clamp to 0% at 100% energy (impossible 99%/62% read)")
        }
    }

    @Test
    @DisplayName("Genuinely high reads at low energy are left unchanged")
    fun testLeavesPlausibleHighReadsAtLowEnergy() {
        // At 20% energy the physical estimate is (50-20)*2 = 60% and Wit ~24%, so these monotonic reads are within tolerance and must NOT be clamped down.
        val input =
            listOf(
                StatName.SPEED to 60,
                StatName.STAMINA to 62,
                StatName.POWER to 64,
                StatName.GUTS to 66,
                StatName.WIT to 30,
            )
        val corrected = Training.crossValidateFailureChances(input, currentEnergy = 20)
        assertEquals(60, corrected[StatName.SPEED])
        assertEquals(62, corrected[StatName.STAMINA])
        assertEquals(64, corrected[StatName.POWER])
        assertEquals(66, corrected[StatName.GUTS])
        assertEquals(30, corrected[StatName.WIT])
    }

    @Test
    @DisplayName("Agreeing elevated physical reads (T62 Summer transition) are not clamped to 0% by a misread E=100%")
    fun testDoesNotClampAgreeingPhysicalReadsWhenEnergyMisread() {
        // Exact T62 readings when energy was misread as 100%: all 4 physical trainings agree at 55-60% and Wit is 17% (true energy ~21%).
        val input =
            listOf(
                StatName.SPEED to 57,
                StatName.STAMINA to 55,
                StatName.POWER to 57,
                StatName.GUTS to 60,
                StatName.WIT to 17,
            )
        val corrected = Training.crossValidateFailureChances(input, currentEnergy = 100)
        assertEquals(57, corrected[StatName.SPEED])
        assertEquals(55, corrected[StatName.STAMINA])
        assertEquals(57, corrected[StatName.POWER])
        assertEquals(60, corrected[StatName.GUTS])
        assertEquals(17, corrected[StatName.WIT])
    }

    @Test
    @DisplayName("An isolated elevated OCR spike at full energy is still clamped to 0%")
    fun testClampsIsolatedSpikeAtFullEnergy() {
        val input =
            listOf(
                StatName.SPEED to 57,
                StatName.STAMINA to 0,
                StatName.POWER to 0,
                StatName.GUTS to 0,
                StatName.WIT to 0,
            )
        val corrected = Training.crossValidateFailureChances(input, currentEnergy = 100)
        assertEquals(0, corrected[StatName.SPEED])
    }

    @Test
    @DisplayName("Preserves 0% failure chance when a support card is present (e.g. Nakayama Festa) or burst is ready")
    fun testPreservesZeroFailureChanceWithSupportOrBurst() {
        assertEquals(true, Training.shouldPreserveZeroFailureChance(failureChance = 0, hasSupport = true, isBurstReady = false))
        assertEquals(false, Training.shouldPreserveZeroFailureChance(failureChance = 0, hasSupport = false, isBurstReady = false))
        assertEquals(false, Training.shouldPreserveZeroFailureChance(failureChance = 15, hasSupport = true, isBurstReady = false))
        assertEquals(true, Training.shouldPreserveZeroFailureChance(failureChance = 0, hasSupport = false, isBurstReady = true))
    }

    @Test
    @DisplayName("Infers lower actual energy when agreeing physical failure chances contradict misread E=100%")
    fun testInfersEnergyFromAgreeingPhysicalReads() {
        val t62 =
            listOf(
                StatName.SPEED to 57,
                StatName.STAMINA to 55,
                StatName.POWER to 57,
                StatName.GUTS to 60,
                StatName.WIT to 17,
            )
        val inferred = Training.inferEnergyFromFailureChances(t62, currentEnergy = 100)
        assertEquals(true, inferred != null && inferred in 15..30, "Expected inferred energy in 15..30, got $inferred")

        // Isolated spike must not trigger energy inference.
        val spike =
            listOf(
                StatName.SPEED to 57,
                StatName.STAMINA to 0,
                StatName.POWER to 0,
                StatName.GUTS to 0,
                StatName.WIT to 0,
            )
        assertEquals(null, Training.inferEnergyFromFailureChances(spike, currentEnergy = 100))

        // Backward monotonicity pass with misread energy must not overwrite a genuine agreeing 57% read down to 0%.
        val misreadWithJump =
            listOf(
                StatName.SPEED to 10,
                StatName.STAMINA to 55,
                StatName.POWER to 57,
                StatName.GUTS to 60,
                StatName.WIT to 17,
            )
        val corrected = Training.crossValidateFailureChances(misreadWithJump, currentEnergy = 100)
        assertEquals(true, (corrected[StatName.SPEED] ?: 0) >= 40, "Expected SPEED to be corrected toward inferred energy (~50%+), got ${corrected[StatName.SPEED]}")
    }

    @Test
    @DisplayName("Forward monotonicity corrects trailing GUTS 0% outlier (01_48_50 T75)")
    fun testForwardPassCorrectsTrailingGutsZero() {
        val input =
            listOf(
                StatName.SPEED to 39,
                StatName.STAMINA to 39,
                StatName.POWER to 41,
                StatName.GUTS to 0,
                StatName.WIT to 5,
            )
        val corrected = Training.crossValidateFailureChances(input, currentEnergy = 30)
        assertEquals(true, (corrected[StatName.GUTS] ?: 0) >= 35, "Expected GUTS to be corrected upward toward ~40%, got ${corrected[StatName.GUTS]}")
        assertEquals(39, corrected[StatName.SPEED])
        assertEquals(39, corrected[StatName.STAMINA])
        assertEquals(41, corrected[StatName.POWER])
        assertEquals(5, corrected[StatName.WIT])
    }

    @Test
    @DisplayName("3-of-4 physical consensus suggests 17% for lone GUTS 0% on Turn 30 (empty facilities corrected, occupied preserved by caller)")
    fun testThreeOfFourConsensusOnTurn30() {
        val input =
            listOf(
                StatName.SPEED to 17,
                StatName.STAMINA to 15,
                StatName.POWER to 17,
                StatName.GUTS to 0,
                StatName.WIT to 0,
            )
        val corrected = Training.crossValidateFailureChances(input, currentEnergy = 39)
        assertEquals(17, corrected[StatName.GUTS], "Expected 3-of-4 consensus median 17% for lone GUTS 0% read")
        assertEquals(17, corrected[StatName.SPEED])
        assertEquals(15, corrected[StatName.STAMINA])
        assertEquals(17, corrected[StatName.POWER])
        assertEquals(0, corrected[StatName.WIT])
    }

    @Test
    @DisplayName("Low-risk turns are not altered by 3-of-4 consensus check")
    fun testLowRiskTurnNotAlteredByConsensus() {
        val input =
            listOf(
                StatName.SPEED to 4,
                StatName.STAMINA to 2,
                StatName.POWER to 4,
                StatName.GUTS to 0,
                StatName.WIT to 0,
            )
        val corrected = Training.crossValidateFailureChances(input, currentEnergy = 48)
        assertEquals(0, corrected[StatName.GUTS])
        assertEquals(4, corrected[StatName.SPEED])
        assertEquals(2, corrected[StatName.STAMINA])
        assertEquals(4, corrected[StatName.POWER])
    }
}
