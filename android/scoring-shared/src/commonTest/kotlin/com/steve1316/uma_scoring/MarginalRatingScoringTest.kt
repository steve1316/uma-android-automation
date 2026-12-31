package com.steve1316.uma_scoring

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarginalRatingScoringTest {
    private val mileTargets =
        mapOf(
            StatName.SPEED to 1500,
            StatName.STAMINA to 600,
            StatName.POWER to 1150,
            StatName.GUTS to 1050,
            StatName.WIT to 1200,
        )

    private val priority = listOf(StatName.SPEED, StatName.POWER, StatName.WIT, StatName.STAMINA, StatName.GUTS)

    @Test
    fun t66SpeedBeatsGutsUnderMarginalRatingScoring() {
        val currentStats =
            mapOf(
                StatName.SPEED to 1179,
                StatName.STAMINA to 372,
                StatName.POWER to 928,
                StatName.GUTS to 517,
                StatName.WIT to 689,
            )
        val config =
            TrainingConfig(
                currentStats = currentStats,
                statPrioritization = priority,
                summerTrainingStatPriority = priority,
                statTargets = mileTargets,
                currentDate = GameDateSnapshot(year = DateYear.SENIOR, day = 66),
                scenario = "Grandmasters",
                enableRainbowTrainingBonus = true,
            )
        val speedTraining =
            TrainingOption(
                name = StatName.SPEED,
                statGains = mapOf(StatName.SPEED to 75, StatName.POWER to 38),
                relationshipBars = emptyList(),
                numRainbow = 2,
            )
        val gutsTraining =
            TrainingOption(
                name = StatName.GUTS,
                statGains = mapOf(StatName.SPEED to 21, StatName.POWER to 26, StatName.GUTS to 36),
                relationshipBars = emptyList(),
                numRainbow = 1,
            )

        val speedScore = calculateStatEfficiencyScore(config, speedTraining)
        val gutsScore = calculateStatEfficiencyScore(config, gutsTraining)
        assertTrue(speedScore > gutsScore, "T66 Speed (+113) must beat Guts (+83): speed=$speedScore guts=$gutsScore")

        // Also check with equal priority (no priority distortion): Speed still wins cleanly on marginal rating + total gain.
        val flatConfig = config.copy(scoring = config.scoring.copy(priorityCoefficient = 0.0, mainStatBonusMagnitude = 1.0))
        val flatSpeed = calculateStatEfficiencyScore(flatConfig, speedTraining)
        val flatGuts = calculateStatEfficiencyScore(flatConfig, gutsTraining)
        assertTrue(flatSpeed > flatGuts, "Even without priority/main-stat bonus, T66 Speed must beat Guts: speed=$flatSpeed guts=$flatGuts")
    }

    @Test
    fun overflowAboveCapContributesZero() {
        assertEquals(0, marginalStatRatingGain(currentStat = 1500, statGain = 40, statCap = 1500))
        val config =
            TrainingConfig(
                currentStats = mapOf(StatName.SPEED to 1500),
                statPrioritization = priority,
                summerTrainingStatPriority = priority,
                statTargets = mileTargets,
                currentDate = GameDateSnapshot(year = DateYear.SENIOR, day = 70),
                scenario = "Grandmasters",
                enableRainbowTrainingBonus = true,
            )
        val cappedTraining = TrainingOption(name = StatName.SPEED, statGains = mapOf(StatName.SPEED to 50), relationshipBars = emptyList(), numRainbow = 1)
        assertEquals(0.0, calculateStatEfficiencyScore(config, cappedTraining))
    }

    @Test
    fun staminaFloorBonusAppliesOnlyBelowTarget() {
        val belowConfig =
            TrainingConfig(
                currentStats = mapOf(StatName.STAMINA to 400),
                statPrioritization = listOf(StatName.STAMINA),
                summerTrainingStatPriority = listOf(StatName.STAMINA),
                statTargets = mapOf(StatName.STAMINA to 600),
                currentDate = GameDateSnapshot(year = DateYear.CLASSIC, day = 35),
                scenario = "Grandmasters",
                enableRainbowTrainingBonus = true,
                scoring = TrainingScoringConstants(staminaFloorBonus = 1.5, marginalRatingWeight = 0.0, totalGainWeight = 1.0, mainStatBonusMagnitude = 1.0),
            )
        val atTargetConfig = belowConfig.copy(currentStats = mapOf(StatName.STAMINA to 600))
        val staTraining = TrainingOption(name = StatName.STAMINA, statGains = mapOf(StatName.STAMINA to 20), relationshipBars = emptyList(), numRainbow = 0)
        assertEquals(calculateStatEfficiencyScore(atTargetConfig, staTraining) * 1.5, calculateStatEfficiencyScore(belowConfig, staTraining), 1e-6)
    }

    @Test
    fun legacyRatioModeRemainsAvailable() {
        val legacyConfig =
            TrainingConfig(
                currentStats = mapOf(StatName.WIT to 100),
                statPrioritization = listOf(StatName.WIT, StatName.SPEED, StatName.POWER, StatName.STAMINA, StatName.GUTS),
                summerTrainingStatPriority = emptyList(),
                statTargets = mapOf(StatName.WIT to 1200),
                currentDate = GameDateSnapshot(year = DateYear.CLASSIC, day = 1),
                scenario = "URA",
                enableRainbowTrainingBonus = true,
                scoring = TrainingScoringConstants(useMarginalRatingScoring = false),
            )
        val wit = TrainingOption(name = StatName.WIT, statGains = mapOf(StatName.WIT to 15), relationshipBars = emptyList(), numRainbow = 0)
        assertEquals(262.5, calculateStatEfficiencyScore(legacyConfig, wit), 1e-6)
    }

    @Test
    fun staminaFloorIsNeutralByDefaultAndSkillPointsAddValue() {
        val defaults = TrainingScoringConstants()
        assertEquals(1.0, defaults.staminaFloorBonus, 1e-6)
        assertEquals(0.75, defaults.skillPointWeight, 1e-6)

        val config =
            TrainingConfig(
                currentStats = mapOf(StatName.SPEED to 700),
                statPrioritization = priority,
                summerTrainingStatPriority = priority,
                statTargets = mileTargets,
                currentDate = GameDateSnapshot(year = DateYear.CLASSIC, day = 40),
                scenario = "Grandmasters",
                enableRainbowTrainingBonus = true,
            )
        val withoutSp = TrainingOption(name = StatName.SPEED, statGains = mapOf(StatName.SPEED to 20), relationshipBars = emptyList(), numRainbow = 0, skillPointGain = 0)
        val withSp = withoutSp.copy(skillPointGain = 20)
        assertEquals(15.0, calculateStatEfficiencyScore(config, withSp) - calculateStatEfficiencyScore(config, withoutSp), 1e-6)
    }
}
