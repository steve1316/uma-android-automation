package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.bot.Training.Companion.SKIP_HIGH_FAILURE_CHANCE
import com.steve1316.uma_android_automation.bot.Training.Companion.SKIP_POOR_VALUE_FOR_RISK
import com.steve1316.uma_android_automation.bot.Training.Companion.SKIP_WIT_BY_ELIMINATION
import com.steve1316.uma_android_automation.types.StatName
import com.steve1316.uma_android_automation.utils.CustomImageUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/**
 * Unit tests for the low-energy training policy: the minimum-energy rest floor in Campaign, plus the Wit failure-ceiling exemption and the lone low-value training rule in Training.
 * All are pure, so they are verified here without a live Campaign or the Android-coupled analysis pipeline. The shipped defaults are the rest floor off (0), the Wit exemption off,
 * its ceiling 35%, its minimum gain 25, and the lone-training rule on with a minimum gain of 25.
 */
@DisplayName("Low-energy training policy")
class LowEnergyPolicyTest {
    /** Calls the rest floor with it disabled by default, so each test only states the values it actually cares about. */
    private fun restForLowEnergy(energy: Int = 50, minEnergyToTrain: Int = 0, isSummer: Boolean = false, isFinals: Boolean = false) =
        shouldRestForLowEnergy(energy = energy, minEnergyToTrain = minEnergyToTrain, isSummer = isSummer, isFinals = isFinals)

    /** Calls the Wit exemption with the feature on and the shipped 25 gain minimum by default, so gain-path tests only state what they vary. */
    private fun witExempt(stat: StatName = StatName.WIT, mainStatGain: Int = 30, enableWitOverRest: Boolean = true, witOverRestMinStatGain: Int = 25) =
        Training.witExemptFromFailureChance(stat, mainStatGain, enableWitOverRest, witOverRestMinStatGain)

    /** Resolves the failure ceiling a training must clear, wiring the two production helpers together exactly as `processAnalysisResults` does. */
    private fun ceilingFor(
        stat: StatName,
        mainStatGain: Int,
        maximumFailureChance: Int = 20,
        enableRiskyTraining: Boolean = false,
        riskyTrainingMinStatGain: Int = 50,
        riskyTrainingMaxFailureChance: Int = 30,
        enableWitOverRest: Boolean = false,
        witOverRestMinStatGain: Int = 25,
        witOverRestMaxFailureChance: Int = 35,
    ): Int {
        val riskyExempt = Training.riskyExemptFromFailureChance(mainStatGain, enableRiskyTraining, riskyTrainingMinStatGain)
        val witExempt = Training.witExemptFromFailureChance(stat, mainStatGain, enableWitOverRest, witOverRestMinStatGain)
        return Training.baseFailureChanceFor(maximumFailureChance, riskyExempt, riskyTrainingMaxFailureChance, witExempt, witOverRestMaxFailureChance)
    }

    @Test
    @DisplayName("The rest floor is disabled by default, so nothing changes on upgrade")
    fun testFloorDisabledByDefault() {
        assertFalse(restForLowEnergy(energy = 5), "With the floor at 0, even 5% energy keeps training as long as a training survived the failure-chance gate")
    }

    @Test
    @DisplayName("The rest floor fires below the threshold and never at or above it")
    fun testFloorBoundary() {
        assertTrue(restForLowEnergy(energy = 29, minEnergyToTrain = 30), "Energy below the floor rests even though a training was viable")
        assertFalse(restForLowEnergy(energy = 30, minEnergyToTrain = 30), "Energy exactly at the floor is allowed to train")
        assertFalse(restForLowEnergy(energy = 31, minEnergyToTrain = 30), "Energy above the floor trains")
    }

    @Test
    @DisplayName("Summer camp and the finale are exempt from the rest floor")
    fun testFloorExemptions() {
        assertTrue(restForLowEnergy(energy = 10, minEnergyToTrain = 40), "A normal turn below the floor rests")
        assertFalse(restForLowEnergy(energy = 10, minEnergyToTrain = 40, isSummer = true), "Summer turns are worth more than the energy they cost, so the floor never rests through one")
        assertFalse(restForLowEnergy(energy = 10, minEnergyToTrain = 40, isFinals = true), "Energy does not affect race performance, so resting during the finale throws the turn away")
    }

    @Test
    @DisplayName("The Wit exemption opts in only Wit, and only when its gain clears the minimum")
    fun testWitExemptionQualifies() {
        assertTrue(witExempt(mainStatGain = 25), "Gain exactly at the 25 minimum qualifies")
        assertFalse(witExempt(mainStatGain = 24), "A gain just under the minimum does not qualify, so a lower-value Wit turn is not worth the risk")
        assertFalse(witExempt(stat = StatName.SPEED, mainStatGain = 99), "The exemption is Wit-only; Speed never qualifies")
        assertFalse(witExempt(mainStatGain = 99, enableWitOverRest = false), "Off by default, so nothing qualifies")
    }

    @Test
    @DisplayName("The Wit exemption raises only Wit's failure ceiling")
    fun testWitCeiling() {
        assertEquals(20, ceilingFor(StatName.WIT, mainStatGain = 30), "With the exemption off, Wit is held to the same ceiling as everything else")
        assertEquals(35, ceilingFor(StatName.WIT, mainStatGain = 30, enableWitOverRest = true), "A high-gain Wit turn gets its own, more lenient ceiling")
        assertEquals(20, ceilingFor(StatName.WIT, mainStatGain = 24, enableWitOverRest = true), "A Wit turn under the 25 minimum keeps the shared ceiling")
        assertEquals(20, ceilingFor(StatName.SPEED, mainStatGain = 30, enableWitOverRest = true), "The exemption is Wit-only; Speed keeps the shared ceiling")
    }

    @Test
    @DisplayName("The Wit exemption never lowers a ceiling, and risky training still outranks it")
    fun testWitCeilingPrecedence() {
        assertEquals(
            50,
            ceilingFor(StatName.WIT, mainStatGain = 30, maximumFailureChance = 50, enableWitOverRest = true),
            "A user whose shared ceiling already exceeds the Wit ceiling must not have it lowered by turning the exemption on",
        )
        assertEquals(
            30,
            ceilingFor(StatName.WIT, mainStatGain = 55, enableRiskyTraining = true, enableWitOverRest = true),
            "Risky training is checked first, so its ceiling wins when a Wit turn qualifies for both",
        )
    }

    @Test
    @DisplayName("Issue #394: a high-value Wit turn survives the shared failure ceiling once the user tunes the threshold to reach it")
    fun testIssue394HighValueWit() {
        // Wit fails far less often at low energy than the other stats, so at low energy the map often empties with only Wit close to viable. The exemption lets a Wit turn the user
        // considers high-value survive the gate instead of forcing a rest. A user targeting, say, a 20-gain Wit turn at 30% failure sets the minimum to 20 and the ceiling to 35.
        val witFailureChance = 30
        val witGain = 20

        assertTrue(witFailureChance > ceilingFor(StatName.WIT, mainStatGain = witGain), "With the exemption off, Wit's 30% blows past the shared 20% ceiling and is skipped")
        assertTrue(
            witFailureChance <= ceilingFor(StatName.WIT, mainStatGain = witGain, enableWitOverRest = true, witOverRestMinStatGain = 20),
            "With the exemption on and the minimum tuned to 20, the 20-gain Wit turn fits under its own 35% ceiling and is trained instead of rested",
        )
    }

    /** Builds a surviving Wit training with only the fields the lone-training rule reads. */
    private fun option(
        statGains: Map<StatName, Int> = mapOf(StatName.SPEED to 4, StatName.WIT to 15),
        numBars: Int = 0,
        numMaxedBars: Int = 0,
        numSkillHints: Int = 0,
        numRainbow: Int = 0,
        readyToBurst: Int = 0,
    ) = Training.TrainingOption(
        name = StatName.WIT,
        statGains = statGains,
        failureChance = 5,
        relationshipBars =
            ArrayList(List(numBars) { CustomImageUtils.BarFillResult(StatName.WIT, 20.0, 1, "blue") } + List(numMaxedBars) { CustomImageUtils.BarFillResult(StatName.WIT, 100.0, 5, "orange") }),
        numRainbow = numRainbow,
        numSkillHints = numSkillHints,
        extras = mapOf("spiritGaugesReadyToBurst" to readyToBurst),
    )

    /** The four other trainings from the turn 58 log, all skipped for failure chance. */
    private val tiredSkips = listOf(SKIP_HIGH_FAILURE_CHANCE, SKIP_HIGH_FAILURE_CHANCE, SKIP_HIGH_FAILURE_CHANCE, SKIP_POOR_VALUE_FOR_RISK)

    /** Calls the lone-training rule as `processAnalysisResults` does, at the turn 58 energy of 29%, with the feature on and the shipped 25 gain minimum by default. */
    private fun restsOverLone(
        survivor: Training.TrainingOption = option(),
        otherSkipReasons: List<String?> = tiredSkips,
        energy: Int = 29,
        isFinale: Boolean = false,
        enabled: Boolean = true,
        minStatGain: Int = 25,
    ) = Training.restsOverLoneTraining(survivor, otherSkipReasons, energy, isFinale, enabled, minStatGain)

    @Test
    @DisplayName("Turn 58: a lone bare Wit (SPD 4 / WIT 15) left after the rest were too risky is dropped so the bot recovers energy")
    fun testLoneLowValueTrainingDropped() {
        assertTrue(restsOverLone(), "Every other training was skipped for risk and Wit has no supports and only 15 Wit, so the pal date or a rest is worth more")
    }

    @Test
    @DisplayName("The lone training is kept once its main stat gain reaches the minimum")
    fun testLoneTrainingKeptAtMinGain() {
        assertFalse(restsOverLone(option(statGains = mapOf(StatName.WIT to 25))), "A Wit gain exactly at the 25 minimum is worth the turn")
        assertTrue(restsOverLone(option(statGains = mapOf(StatName.WIT to 24))), "A gain just under the minimum is still dropped")
    }

    @Test
    @DisplayName("The lone training is kept when it builds a bond, holds a hint, is a rainbow, or has a burst ready")
    fun testLoneTrainingKeptWithExtraValue() {
        assertFalse(restsOverLone(option(numBars = 1)), "One support bar means the turn also builds a bond")
        assertFalse(restsOverLone(option(numSkillHints = 1)), "A skill hint is value the stat gain does not show")
        assertFalse(restsOverLone(option(numRainbow = 1)), "A rainbow training is never thrown away")
        assertFalse(restsOverLone(option(readyToBurst = 1)), "A ready Spirit Explosion burst is never thrown away")
    }

    @Test
    @DisplayName("Turn 42: a lone Wit (SPD 4 / WIT 14) whose only supports are already maxed is dropped")
    fun testLoneTrainingWithMaxedBarsDropped() {
        assertTrue(restsOverLone(option(statGains = mapOf(StatName.SPEED to 4, StatName.WIT to 14), numMaxedBars = 2)), "Maxed bonds build nothing, so two orange bars add no value")
        assertFalse(restsOverLone(option(numBars = 1, numMaxedBars = 2)), "One bond still growing next to the maxed ones keeps the turn")
    }

    @Test
    @DisplayName("The rule only fires below 50% energy")
    fun testLoneTrainingKeptAtMidEnergy() {
        assertTrue(restsOverLone(energy = 49), "Just under the cap the trainee is tired enough that a rest or the pal date is worth more")
        assertFalse(restsOverLone(energy = 50), "At half energy a rest recovers too little to beat even a small gain")
    }

    @Test
    @DisplayName("The rule only fires when every other training was skipped for risk")
    fun testNonRiskSkipsKept() {
        assertFalse(restsOverLone(otherSkipReasons = emptyList()), "With every other training blacklisted or restricted, the lone one is all that is allowed, not a sign of low energy")
        assertFalse(restsOverLone(otherSkipReasons = listOf(SKIP_HIGH_FAILURE_CHANCE, "low irregular gain")), "One skip was not about risk, so the trainee is not shown to be tired")
        assertTrue(restsOverLone(otherSkipReasons = listOf("$SKIP_HIGH_FAILURE_CHANCE (wit)", "$SKIP_HIGH_FAILURE_CHANCE (risky)")), "The raised-ceiling variants still count as risk skips")
    }

    @Test
    @DisplayName("The Finale and the setting being off keep the lone training")
    fun testFinaleAndDisabledKept() {
        assertFalse(restsOverLone(isFinale = true), "The Finale has its own forced-Wit handling, so this rule stays out of it")
        assertFalse(restsOverLone(enabled = false), "Turning the setting off restores the old behavior")
    }

    private val allPhysicalSkippedForRisk =
        mapOf(
            StatName.SPEED to SKIP_HIGH_FAILURE_CHANCE,
            StatName.STAMINA to SKIP_HIGH_FAILURE_CHANCE,
            StatName.POWER to SKIP_HIGH_FAILURE_CHANCE,
            StatName.GUTS to SKIP_HIGH_FAILURE_CHANCE,
        )

    @Test
    @DisplayName("Wit-by-elimination is dropped when all 4 physical trainings failed the risk gate, even with high Wit gain or supports")
    fun testWitByEliminationDropped() {
        val highGainWitWithBars = option(statGains = mapOf(StatName.SPEED to 15, StatName.WIT to 63), numBars = 4, numSkillHints = 1)
        assertTrue(
            Training.restsOverWitByElimination(
                survivor = highGainWitWithBars,
                skippedReasonsByStat = allPhysicalSkippedForRisk,
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
            ),
            "Even a strong Wit option picked only by elimination should recover energy when all 4 physical trainings failed the risk gate",
        )
        assertTrue(
            Training.restsOverWitByElimination(
                survivor = option(),
                skippedReasonsByStat = allPhysicalSkippedForRisk + (StatName.GUTS to SKIP_POOR_VALUE_FOR_RISK),
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
            ),
            "Poor-value-for-risk counts alongside high-failure-chance when gating out physical trainings",
        )
    }

    @Test
    @DisplayName("Wit-by-elimination honors witExempt, trainWitDuringFinale during URA Finale, lastTrainingTurn, and non-Wit survivors")
    fun testWitByEliminationExemptions() {
        assertFalse(
            Training.restsOverWitByElimination(option(), allPhysicalSkippedForRisk, witExempt = true, trainWitDuringFinale = false, isUraFinale = false, isLastTrainingTurn = false),
            "Explicit Wit-over-rest opt-in keeps the Wit training",
        )
        assertFalse(
            Training.restsOverWitByElimination(option(), allPhysicalSkippedForRisk, witExempt = false, trainWitDuringFinale = true, isUraFinale = true, isLastTrainingTurn = false),
            "trainWitDuringFinale keeps Wit during URA Finale",
        )
        assertTrue(
            Training.restsOverWitByElimination(option(), allPhysicalSkippedForRisk, witExempt = false, trainWitDuringFinale = false, isUraFinale = true, isLastTrainingTurn = false),
            "With trainWitDuringFinale off, URA Finale must not pick Wit by elimination",
        )
        assertTrue(
            Training.restsOverWitByElimination(option(), allPhysicalSkippedForRisk, witExempt = false, trainWitDuringFinale = true, isUraFinale = false, isLastTrainingTurn = false),
            "Non-URA Finale (e.g. Grandmasters turns 75-76) ignores URA trainWitDuringFinale flag",
        )
        assertFalse(
            Training.restsOverWitByElimination(option(), allPhysicalSkippedForRisk, witExempt = false, trainWitDuringFinale = false, isUraFinale = false, isLastTrainingTurn = true),
            "The scenario's last training turn never drops Wit because resting gives zero benefit",
        )
        val nonWit = option().copy(name = StatName.SPEED)
        assertFalse(
            Training.restsOverWitByElimination(nonWit, allPhysicalSkippedForRisk, witExempt = false, trainWitDuringFinale = false, isUraFinale = false, isLastTrainingTurn = false),
            "A non-Wit survivor is never treated as Wit-by-elimination",
        )
        val partialSkips = allPhysicalSkippedForRisk - StatName.GUTS
        assertFalse(
            Training.restsOverWitByElimination(option(), partialSkips, witExempt = false, trainWitDuringFinale = false, isUraFinale = false, isLastTrainingTurn = false),
            "If not all 4 physical trainings were skipped for risk (e.g. one was blacklisted), Wit is not dropped",
        )
    }

    @Test
    @DisplayName("Wit-by-elimination preserves rainbow Wit trainings even when all 4 physical trainings failed the risk gate")
    fun testWitRainbowKeptOverElimination() {
        val rainbowWit = option(statGains = mapOf(StatName.SPEED to 32, StatName.WIT to 66), numBars = 4, numSkillHints = 1).copy(numRainbow = 2)
        assertFalse(
            Training.restsOverWitByElimination(
                survivor = rainbowWit,
                skippedReasonsByStat = allPhysicalSkippedForRisk,
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
            ),
            "A rainbow Wit training (T64 regression: 2 rainbows, 4 bodies, +66 WIT / +32 SPD) must not be dropped in favor of resting",
        )
        assertEquals(15, Training.WIT_RAINBOW_MAX_FAILURE_CHANCE)
        assertTrue(Training.witRainbowExemptFromFailureChance(StatName.WIT, numRainbow = 2, mainStatGain = 66))
        assertFalse(Training.witRainbowExemptFromFailureChance(StatName.WIT, numRainbow = 1, mainStatGain = 66))
        assertFalse(Training.witRainbowExemptFromFailureChance(StatName.WIT, numRainbow = 2, mainStatGain = 35))
        assertFalse(Training.witRainbowExemptFromFailureChance(StatName.SPEED, numRainbow = 2, mainStatGain = 66))

        val singleRainbowWit = option(statGains = mapOf(StatName.WIT to 16), numBars = 2).copy(numRainbow = 1, failureChance = 12)
        assertTrue(
            Training.restsOverWitByElimination(
                survivor = singleRainbowWit,
                skippedReasonsByStat = allPhysicalSkippedForRisk,
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
            ),
            "Single-rainbow low-gain Wit must still be dropped over resting when all 4 physical trainings failed the risk gate",
        )
        assertTrue(
            Training.restsOverWitByElimination(
                survivor = rainbowWit.copy(failureChance = 28),
                skippedReasonsByStat = allPhysicalSkippedForRisk,
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
                maxFailureChance = 15,
            ),
            "Even a multi-rainbow Wit above the allowed failure ceiling must be dropped",
        )
    }

    @Test
    @DisplayName("Prefers safe rainbow Wit over ~10%-fail physical training, never raw non-rainbow Wit or vs multi-rainbow")
    fun testPreferWitAtRiskThreshold() {
        val riskySpeed = option(statGains = mapOf(StatName.SPEED to 30, StatName.POWER to 10)).copy(name = StatName.SPEED, failureChance = 10, numRainbow = 0)
        val rainbowWit = option(statGains = mapOf(StatName.SPEED to 5, StatName.WIT to 18)).copy(name = StatName.WIT, failureChance = 0, numRainbow = 1)
        val nonRainbowWit = option(statGains = mapOf(StatName.SPEED to 5, StatName.WIT to 18)).copy(name = StatName.WIT, failureChance = 0, numRainbow = 0)
        val multiRainbowSpeed = riskySpeed.copy(numRainbow = 2)
        val safeSpeed = riskySpeed.copy(failureChance = 2)

        assertTrue(Training.shouldPreferWitAtRiskThreshold(riskySpeed, 400.0, rainbowWit, 200.0, maxFailureChance = 10))
        assertFalse(Training.shouldPreferWitAtRiskThreshold(riskySpeed, 400.0, nonRainbowWit, 200.0, maxFailureChance = 10))
        assertFalse(Training.shouldPreferWitAtRiskThreshold(safeSpeed, 400.0, rainbowWit, 200.0, maxFailureChance = 10))
        assertFalse(Training.shouldPreferWitAtRiskThreshold(multiRainbowSpeed, 400.0, rainbowWit, 200.0, maxFailureChance = 10))
        assertFalse(Training.shouldPreferWitAtRiskThreshold(riskySpeed, 1000.0, rainbowWit, 200.0, maxFailureChance = 10))
    }

    @Test
    @DisplayName("Turn 30 regression: drops homeless Wit when 3/4 physicals are risk-skipped and 1 weak physical survives, then drops weak physical to recover energy")
    fun testTurn30HomelessWitWithOneSurvivingPhysical() {
        val threePhysicalSkipped =
            mapOf(
                StatName.SPEED to SKIP_HIGH_FAILURE_CHANCE,
                StatName.STAMINA to SKIP_HIGH_FAILURE_CHANCE,
                StatName.POWER to SKIP_HIGH_FAILURE_CHANCE,
            )
        val weakGuts =
            option(
                statGains = mapOf(StatName.SPEED to 3, StatName.POWER to 4, StatName.GUTS to 18),
                numBars = 0,
                numMaxedBars = 1,
                numSkillHints = 0,
            ).copy(name = StatName.GUTS, failureChance = 0)
        val homelessWit =
            option(
                statGains = mapOf(StatName.SPEED to 2, StatName.WIT to 18),
                numBars = 1,
                numSkillHints = 0,
            ).copy(name = StatName.WIT, failureChance = 0, numRainbow = 0)

        // Drops homeless Wit when Guts is the lone surviving physical.
        assertTrue(
            Training.restsOverWitByElimination(
                survivor = homelessWit,
                skippedReasonsByStat = threePhysicalSkipped,
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
                survivingPhysicals = listOf(weakGuts),
            ),
            "Homeless Wit must be dropped when 3/4 physicals were risk-skipped and only 1 physical survived",
        )

        // Once Wit is dropped with SKIP_WIT_BY_ELIMINATION, restsOverLoneTraining must accept it and drop weak Guts.
        val skipReasonsAfterWitDrop =
            listOf(
                SKIP_HIGH_FAILURE_CHANCE,
                SKIP_HIGH_FAILURE_CHANCE,
                SKIP_HIGH_FAILURE_CHANCE,
                SKIP_WIT_BY_ELIMINATION,
            )
        assertTrue(
            Training.restsOverLoneTraining(
                survivor = weakGuts,
                otherSkipReasons = skipReasonsAfterWitDrop,
                energy = 39,
                isFinale = false,
                enabled = true,
                minStatGain = 25,
            ),
            "Weak lone Guts (+18 < 25, orange bar only, E=39%) must be dropped after SKIP_WIT_BY_ELIMINATION so the bot recovers energy",
        )

        // A strong Nakayama 0% physical survives restsOverLoneTraining after homeless Wit is dropped.
        val strongSpeed =
            option(
                statGains = mapOf(StatName.SPEED to 30, StatName.POWER to 12),
                numBars = 0,
                numSkillHints = 0,
            ).copy(name = StatName.SPEED, failureChance = 0, numRainbow = 0)
        assertFalse(
            Training.restsOverLoneTraining(
                survivor = strongSpeed,
                otherSkipReasons = skipReasonsAfterWitDrop,
                energy = 39,
                isFinale = false,
                enabled = true,
                minStatGain = 25,
            ),
            "Strong 0% physical (+30 main gain) must be kept after homeless Wit is dropped",
        )

        // A 1-rainbow physical also survives restsOverLoneTraining after homeless Wit is dropped.
        val rainbowGuts = weakGuts.copy(numRainbow = 1)
        assertFalse(
            Training.restsOverLoneTraining(
                survivor = rainbowGuts,
                otherSkipReasons = skipReasonsAfterWitDrop,
                energy = 39,
                isFinale = false,
                enabled = true,
                minStatGain = 25,
            ),
            "Rainbow 0% physical must be kept after homeless Wit is dropped",
        )

        // Does NOT drop Wit if 2 physicals survived.
        val twoSkipped =
            mapOf(
                StatName.SPEED to SKIP_HIGH_FAILURE_CHANCE,
                StatName.STAMINA to SKIP_HIGH_FAILURE_CHANCE,
            )
        assertFalse(
            Training.restsOverWitByElimination(
                survivor = homelessWit,
                skippedReasonsByStat = twoSkipped,
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
                survivingPhysicals = listOf(strongSpeed, weakGuts),
            ),
            "Wit is not dropped when 2 physicals survived",
        )

        // Does NOT drop Wit if witExempt is true (mainStatGain >= 30).
        val exemptWit = homelessWit.copy(statGains = mapOf(StatName.WIT to 30))
        assertFalse(
            Training.restsOverWitByElimination(
                survivor = exemptWit,
                skippedReasonsByStat = threePhysicalSkipped,
                witExempt = true,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
                survivingPhysicals = listOf(weakGuts),
            ),
            "Explicitly exempt Wit (mainGain >= 30) must be kept",
        )

        // Does NOT drop Wit if it qualifies as multi-rainbow within maxFailureChance.
        val multiRainbowWit = homelessWit.copy(statGains = mapOf(StatName.WIT to 45), numRainbow = 2)
        assertFalse(
            Training.restsOverWitByElimination(
                survivor = multiRainbowWit,
                skippedReasonsByStat = threePhysicalSkipped,
                witExempt = false,
                trainWitDuringFinale = false,
                isUraFinale = false,
                isLastTrainingTurn = false,
                survivingPhysicals = listOf(weakGuts),
            ),
            "Qualifying multi-rainbow Wit must be kept",
        )
    }
}
