import { calculateStatEfficiencyScore } from "../scoring"
import { DEFAULT_TRAINING_SCORING_CONSTANTS, DateYear, StatName, TrainingConfig, TrainingOption } from "../types"

function makeConfig(overrides: Partial<TrainingConfig> = {}): TrainingConfig {
    return {
        currentStats: { [StatName.SPEED]: 100, [StatName.STAMINA]: 100, [StatName.POWER]: 100, [StatName.GUTS]: 100, [StatName.WIT]: 100 },
        statPrioritization: [StatName.WIT, StatName.SPEED, StatName.POWER, StatName.STAMINA, StatName.GUTS],
        summerTrainingStatPriority: [],
        statTargets: { [StatName.SPEED]: 1200, [StatName.STAMINA]: 1200, [StatName.POWER]: 1200, [StatName.GUTS]: 1200, [StatName.WIT]: 1200 },
        currentDate: { year: DateYear.CLASSIC, day: 1, bIsPreDebut: false, isSummer: false },
        scenario: "URA",
        enableRainbowTrainingBonus: true,
        blacklist: [],
        disableTrainingOnMaxedStat: false,
        trainingOptions: [],
        skillHintsPerLocation: {},
        enablePrioritizeSkillHints: false,
        enableTrainingLevelWeighting: false,
        disableStatTargets: false,
        enablePrioritizeNearMaxFriendship: true,
        statsTrainedOverBuffer: new Set(),
        scoring: { ...DEFAULT_TRAINING_SCORING_CONSTANTS, useMarginalRatingScoring: false },
        ...overrides,
    }
}

function makeTraining(overrides: Partial<TrainingOption> = {}): TrainingOption {
    return {
        name: StatName.WIT,
        statGains: { [StatName.WIT]: 10 },
        failureChance: 0,
        relationshipBars: [],
        numRainbow: 0,
        numSkillHints: 0,
        trainingLevel: 1,
        ...overrides,
    }
}

describe("calculateStatEfficiencyScore", () => {
    test("returns 0 when no stat gains", () => {
        const score = calculateStatEfficiencyScore(makeConfig(), makeTraining({ statGains: {} }))
        expect(score).toBe(0)
    })

    test("Wit main-stat bonus does NOT fire at 15 gain (threshold 25)", () => {
        const score = calculateStatEfficiencyScore(makeConfig(), makeTraining({ statGains: { [StatName.WIT]: 15 } }))
        // completion=100/1200*100=8.33%, ratioMultiplier=5.0 (bucket <15)
        // priorityMultiplier = 1 + 0.5*(5-0) = 3.5 (Wit is index 0 in priority)
        // mainStatBonus = 1.0 (gain < threshold 25)
        // score = 15 * 5 * 3.5 * 1 * 1 = 262.5
        expect(score).toBeCloseTo(262.5, 6)
    })

    test("Wit main-stat bonus fires at 25 gain (threshold 25)", () => {
        const score = calculateStatEfficiencyScore(makeConfig(), makeTraining({ statGains: { [StatName.WIT]: 25 } }))
        // ratio*priority = 5 * 3.5 = 17.5; mainStatBonus = 2; raw = 25 * 17.5 * 2 = 875
        expect(score).toBeCloseTo(875, 6)
    })

    test("uses summer priority list when summer", () => {
        const summerConfig = makeConfig({
            currentDate: { year: DateYear.CLASSIC, day: 50, bIsPreDebut: false, isSummer: true },
            summerTrainingStatPriority: [StatName.SPEED, StatName.STAMINA, StatName.POWER, StatName.GUTS, StatName.WIT],
        })
        // Wit is now index 4 in summer priority; priorityMultiplier = 1 + 0.5*(5-4) = 1.5
        // gain=10, ratio=5.0, mainStatBonus=1.0 -> 10 * 5 * 1.5 = 75
        const score = calculateStatEfficiencyScore(summerConfig, makeTraining({ statGains: { [StatName.WIT]: 10 } }))
        expect(score).toBeCloseTo(75, 6)
    })

    test("marginal rating scoring (default) picks T66 Speed (+113) over Guts (+83)", () => {
        const config = makeConfig({
            currentStats: {
                [StatName.SPEED]: 1179,
                [StatName.STAMINA]: 372,
                [StatName.POWER]: 928,
                [StatName.GUTS]: 517,
                [StatName.WIT]: 689,
            },
            statPrioritization: [StatName.SPEED, StatName.POWER, StatName.WIT, StatName.STAMINA, StatName.GUTS],
            statTargets: {
                [StatName.SPEED]: 1500,
                [StatName.STAMINA]: 600,
                [StatName.POWER]: 1150,
                [StatName.GUTS]: 1050,
                [StatName.WIT]: 1200,
            },
            scenario: "Grandmasters",
            scoring: DEFAULT_TRAINING_SCORING_CONSTANTS,
        })
        const speed = makeTraining({ name: StatName.SPEED, statGains: { [StatName.SPEED]: 75, [StatName.POWER]: 38 }, numRainbow: 2 })
        const guts = makeTraining({ name: StatName.GUTS, statGains: { [StatName.SPEED]: 21, [StatName.POWER]: 26, [StatName.GUTS]: 36 }, numRainbow: 1 })
        expect(calculateStatEfficiencyScore(config, speed)).toBeGreaterThan(calculateStatEfficiencyScore(config, guts))
    })

    test("staminaFloorBonus defaults to 1 and skillPointGain adds skillPointWeight per SP", () => {
        expect(DEFAULT_TRAINING_SCORING_CONSTANTS.staminaFloorBonus).toBe(1)
        expect(DEFAULT_TRAINING_SCORING_CONSTANTS.skillPointWeight).toBeCloseTo(0.75, 6)
        const config = makeConfig({ scoring: DEFAULT_TRAINING_SCORING_CONSTANTS })
        const withoutSp = makeTraining({ name: StatName.SPEED, statGains: { [StatName.SPEED]: 20 }, skillPointGain: 0 })
        const withSp = makeTraining({ name: StatName.SPEED, statGains: { [StatName.SPEED]: 20 }, skillPointGain: 20 })
        expect(calculateStatEfficiencyScore(config, withSp) - calculateStatEfficiencyScore(config, withoutSp)).toBeCloseTo(15, 6)
    })
})
