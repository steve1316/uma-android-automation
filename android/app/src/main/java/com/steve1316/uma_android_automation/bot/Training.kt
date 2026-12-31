package com.steve1316.uma_android_automation.bot

import android.graphics.Bitmap
import android.util.Log
import com.steve1316.automation_library.utils.BotHold
import com.steve1316.automation_library.utils.BotService
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.solver.CharacterMandatoryRace
import com.steve1316.uma_android_automation.bot.solver.MandatoryRaces
import com.steve1316.uma_android_automation.components.ButtonBack
import com.steve1316.uma_android_automation.components.ButtonOk
import com.steve1316.uma_android_automation.components.ButtonTraining
import com.steve1316.uma_android_automation.components.ButtonTrainingGuts
import com.steve1316.uma_android_automation.components.ButtonTrainingPower
import com.steve1316.uma_android_automation.components.ButtonTrainingSpeed
import com.steve1316.uma_android_automation.components.ButtonTrainingStamina
import com.steve1316.uma_android_automation.components.ButtonTrainingWit
import com.steve1316.uma_android_automation.components.ComponentInterface
import com.steve1316.uma_android_automation.components.IconStatSkillHint
import com.steve1316.uma_android_automation.components.IconTrainingHeaderGuts
import com.steve1316.uma_android_automation.components.IconTrainingHeaderPower
import com.steve1316.uma_android_automation.components.IconTrainingHeaderSpeed
import com.steve1316.uma_android_automation.components.IconTrainingHeaderStamina
import com.steve1316.uma_android_automation.components.IconTrainingHeaderWit
import com.steve1316.uma_android_automation.components.LabelEnergy
import com.steve1316.uma_android_automation.components.LabelStatTableHeaderSkillPoints
import com.steve1316.uma_android_automation.components.LabelTrainingCannotPerform
import com.steve1316.uma_android_automation.components.LabelTrainingFailureChance
import com.steve1316.uma_android_automation.types.Aptitude
import com.steve1316.uma_android_automation.types.DateYear
import com.steve1316.uma_android_automation.types.GameDate
import com.steve1316.uma_android_automation.types.StatName
import com.steve1316.uma_android_automation.types.TrackDistance
import com.steve1316.uma_android_automation.types.applyRunningStyleStaminaFactor
import com.steve1316.uma_android_automation.types.fuzzyBestMatchIndex
import com.steve1316.uma_android_automation.utils.CustomImageUtils
import com.steve1316.uma_android_automation.utils.TrainingPanelRead
import com.steve1316.uma_scoring.RawScoreBreakdown
import com.steve1316.uma_scoring.TrainingScoringConstants
import org.opencv.core.Point
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.pow
import com.steve1316.uma_scoring.calculateMiscScore as sharedCalculateMiscScore
import com.steve1316.uma_scoring.calculateRawTrainingScore as sharedCalculateRawTrainingScore
import com.steve1316.uma_scoring.calculateRelationshipScore as sharedCalculateRelationshipScore
import com.steve1316.uma_scoring.calculateStatEfficiencyScore as sharedCalculateStatEfficiencyScore
import com.steve1316.uma_scoring.estimateFailureChanceFromEnergy as sharedEstimateFailureChanceFromEnergy
import com.steve1316.uma_scoring.getCurrentStatCap as sharedGetCurrentStatCap
import com.steve1316.uma_scoring.getFinaleStatBonus as sharedGetFinaleStatBonus
import com.steve1316.uma_scoring.getRemainingFinaleRaces as sharedGetRemainingFinaleRaces
import com.steve1316.uma_scoring.getScenarioStatCap as sharedGetScenarioStatCap
import com.steve1316.uma_scoring.levelBoostMultiplier as sharedLevelBoostMultiplier
import com.steve1316.uma_scoring.rawTrainingScoreComponents as sharedRawTrainingScoreComponents
import com.steve1316.uma_scoring.scoringConstantsFromMap as sharedScoringConstantsFromMap
import com.steve1316.uma_scoring.softCapEffectivenessMultiplier as sharedSoftCapEffectivenessMultiplier

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Long goal Stamina

/** Stamina a trainee needs before a Long goal race. Game8 puts Tenno Sho (Spring) at 500 or more. */
internal const val LONG_GOAL_STAMINA_FLOOR = 500

/** How many turns before a Long goal race the Stamina floor starts to apply. */
internal const val LONG_GOAL_FLOOR_WINDOW = 12

/** How closely the OCR'd trainee name must match a character name to use that character's Long goal races. */
private const val LONG_GOAL_NAME_MATCH = 0.9

/** How many times a training tab switch taps or looks for the button before it gives up. */
private const val TAB_SWITCH_ATTEMPTS = 3

/**
 * Finds the turns of a trainee's goal races that are always Long. A choice only counts when every option is Long, since otherwise the shorter race can be taken.
 *
 * @param goals The trainee's goal races.
 * @return The goal turns, earliest first.
 */
internal fun longGoalTurns(goals: List<CharacterMandatoryRace>): List<Int> =
    goals.filter { goal -> goal.options.isNotEmpty() && goal.options.all { it.distanceType == TrackDistance.LONG } }.map { it.turn }.sorted()

/**
 * Finds the next Long goal race that has not been run yet.
 *
 * @param goalTurns The Long goal turns, earliest first.
 * @param currentDay The current turn.
 * @return The next Long goal turn, or null when none are left.
 */
internal fun nextLongGoalTurn(goalTurns: List<Int>, currentDay: Int): Int? = goalTurns.firstOrNull { it >= currentDay }

/**
 * Raises the Stamina target to the Long target while a Long goal race is ahead. Training otherwise aims at the trainee's best distance, which for a Mile trainee asks
 * for far less Stamina than a 3200m goal race needs.
 *
 * @param targets The stat targets for the trainee's best distance.
 * @param longStaminaTarget The Long Stamina target for this year, or null when no Long goal is ahead.
 * @return The targets with Stamina raised, or unchanged when the Long target is not higher.
 */
internal fun applyLongGoalStaminaTarget(targets: Map<StatName, Int>, longStaminaTarget: Int?): Map<StatName, Int> {
    val stamina = targets[StatName.STAMINA] ?: return targets
    if (longStaminaTarget == null || longStaminaTarget <= stamina) return targets
    return targets + (StatName.STAMINA to longStaminaTarget)
}

/**
 * Whether the trainee is close enough to a Long goal race, and short enough on Stamina, for Stamina training to come first.
 *
 * @param stamina The trainee's current Stamina.
 * @param turnsToGoal Turns until the next Long goal race, or null when none are left.
 * @return True while the Stamina floor applies.
 */
internal fun isStaminaFloorActive(stamina: Int, turnsToGoal: Int?): Boolean = turnsToGoal in 0..LONG_GOAL_FLOOR_WINDOW && stamina < LONG_GOAL_STAMINA_FLOOR

/**
 * Moves Stamina to the front of a stat priority list, keeping the others in order.
 *
 * @param priority The stat priority list.
 * @return The list with Stamina first.
 */
internal fun staminaFirst(priority: List<StatName>): List<StatName> = listOf(StatName.STAMINA) + (priority - StatName.STAMINA)

/**
 * Picks the skill hint the hint shortcut takes: the first one that is not on a skipped training. A hint that matched no training button counts as
 * usable, so the caller still reports it.
 *
 * @param hintStats Each hint's training in screen order, null when it matched no training button.
 * @param skipped The trainings whose hints are passed over.
 * @return The index of the hint to take, or null when every hint is on a skipped training.
 */
internal fun firstUsableHint(hintStats: List<StatName?>, skipped: Collection<StatName?>): Int? = hintStats.indices.firstOrNull { hintStats[it] == null || hintStats[it] !in skipped }

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Training tab switch

/**
 * Taps a training button and waits for its header, tapping again only after the header had [headerWaitMs] to show.
 *
 * A tap on the training that is already selected starts it, so a header that is merely slow must not lead to a second tap. A tap that did not land is still
 * retried, so one dropped tap does not cost the switch. A tap also needs another training's header on screen. When no header matches, the selected
 * training is unknown and may be this one, so the attempt only waits.
 *
 * @param tap Finds and taps the button. False when the button was not found, so nothing was tapped and it is safe to look again.
 * @param headerShown Whether the training's header shows.
 * @param pause Waits between looks.
 * @param elsewhere Whether another training's header shows, which makes a tap safe.
 * @param onMiss Runs after each attempt that did not show the header, like forgetting a saved tap spot so the button is matched again.
 * @param headerWaitMs How long to wait for the header after each tap before tapping again.
 * @param nowMs The current time in milliseconds.
 * @return True if the header showed.
 */
internal fun switchTrainingTab(
    tap: () -> Boolean,
    headerShown: () -> Boolean,
    pause: () -> Unit,
    elsewhere: () -> Boolean = { true },
    onMiss: () -> Unit = {},
    headerWaitMs: Long = 1000L,
    nowMs: () -> Long = System::currentTimeMillis,
): Boolean {
    repeat(TAB_SWITCH_ATTEMPTS) {
        if (!elsewhere() || tap()) {
            // After a tap, or with no header known, wait the full header time. Without a known header nothing is tapped.
            val deadline = nowMs() + headerWaitMs
            do {
                if (headerShown()) return true
                pause()
            } while (nowMs() < deadline)
        } else {
            pause()
        }
        onMiss()
    }
    return false
}

/**
 * Handle the training process, including analysis of options, scoring recommendations, and execution.
 *
 * @property game The [Game] instance for interacting with the game state.
 * @property campaign The [Campaign] instance for accessing campaign-specific data.
 */

/**
 * Identifies which branch of `recommendTraining` produced the most recent selection so that
 * callers (and the logs) can distinguish an analysis-driven pick from a fallback pick.
 */
enum class SelectionSource {
    /** Returned the highest-scoring training from `trainingScores` (normal happy path). */
    ANALYSIS,

    /** Analysis rejected everything; `forceSelection=true` picked the highest-scored skipped training. */
    FORCED_FROM_SKIPPED,

    /** Analysis rejected everything and no skipped scores existed; `forceSelection=true` defaulted to first non-blacklisted. */
    FORCED_DEFAULT,

    /** Analysis returned no winner and `forceSelection=false`; first non-blacklisted returned for the caller to handle. */
    UNFORCED_DEFAULT,

    /** A skill hint was tapped during analysis, which trained its facility before any scoring ran. */
    SKILL_HINT,
}

/**
 * Identifies which scoring algorithm produced a training recommendation, so the log's scoring-mode line and the
 * per-mode key-factor explanation always match the scorer that actually ran. The `label` is the human-readable log string.
 */
enum class TrainingScoringMode(val label: String) {
    /** Pre-debut / Junior year: `scoreFriendshipTraining` prioritizes building relationship bars. */
    FRIENDSHIP("Friendship (Pre-Debut/Junior)"),

    /** Classic / Senior year (default campaign): `calculateRawTrainingScore` stat-efficiency composition. */
    STAT_EFFICIENCY("Stat Efficiency (Year 2+)"),

    /** Unity Cup (year < Senior): `scoreUnityCupTraining` spirit-gauge burst/fill priority. */
    UNITY_CUP("Unity Cup (Spirit Gauge)"),

    /** Trackblazer irregular-training evaluation: the standard scorer with a minimum main-stat-gain filter. */
    TRACKBLAZER_IRREGULAR("Trackblazer (Irregular Training)"),
}

open class Training(protected val game: Game, protected val campaign: Campaign) {
    /** Map to store detected training options. */
    internal var trainingMap: MutableMap<StatName, TrainingOption> = mutableMapOf()

    /** Map to store training options that were skipped. */
    internal var skippedTrainingMap: MutableMap<StatName, TrainingOption> = mutableMapOf()

    /** Records which branch of `recommendTraining` produced the most recent selection (analysis vs. fallback). */
    var lastSelectionSource: SelectionSource? = null
        private set

    /** The facility a skill hint tap trained during the last analysis, or null. The tap starts the training, so nothing is left to pick or execute. */
    var hintTrainingExecuted: StatName? = null
        private set

    /** The failure chance read on the hinted facility right before its hint was tapped. Only meaningful while [hintTrainingExecuted] is set. */
    private var hintTrainingFailureChance: Int = -1

    /** Training names that cannot be picked this turn: restricted by the game (cannot-perform) or ruled out by the scenario. */
    private var restrictedTrainingNames: MutableSet<StatName> = mutableSetOf()

    /** List of analysis results cached for reuse during the current turn. */
    var cachedAnalysisResults: List<TrainingAnalysisResult>? = null
        private set

    /** The turn (`campaign.date.day`) the cached analysis was computed for. The cache is reused only when this matches the current turn, so a prior turn's analysis never leaks. */
    private var cachedAnalysisTurn: Int? = null

    /** The training selection button for each stat's facility. Scenarios whose facility buttons do not match these templates override this with their own set. */
    internal open val trainingButtons: Map<StatName, ComponentInterface> =
        mapOf(
            StatName.SPEED to ButtonTrainingSpeed,
            StatName.STAMINA to ButtonTrainingStamina,
            StatName.POWER to ButtonTrainingPower,
            StatName.GUTS to ButtonTrainingGuts,
            StatName.WIT to ButtonTrainingWit,
        )

    /** The header icon confirming each stat's facility is the selected one on the Training screen. */
    internal val iconTrainingHeaders: Map<StatName, ComponentInterface> =
        mapOf(
            StatName.SPEED to IconTrainingHeaderSpeed,
            StatName.STAMINA to IconTrainingHeaderStamina,
            StatName.POWER to IconTrainingHeaderPower,
            StatName.GUTS to IconTrainingHeaderGuts,
            StatName.WIT to IconTrainingHeaderWit,
        )

    /** The current training scenario name. */
    private val scenario = game.scenario

    /** The current stat prioritization settings. */
    private val statPrioritizationRaw: List<StatName> = SettingsHelper.getStringArraySetting("training", "statPrioritization").mapNotNull { StatName.fromName(it) }

    /** The final stat prioritization list. */
    internal val statPrioritization: List<StatName> = statPrioritizationRaw.ifEmpty { StatName.entries }

    /** The raw stat prioritization list for in-game event choices, sourced from user settings. */
    private val eventChoiceStatPriorityRaw: List<StatName> = SettingsHelper.getStringArraySetting("training", "eventChoiceStatPriority").mapNotNull { StatName.fromName(it) }

    /** The final stat prioritization list applied to event choice scoring. Falls back to [statPrioritization] if unset. */
    internal val eventChoiceStatPriority: List<StatName> = eventChoiceStatPriorityRaw.ifEmpty { statPrioritization }

    /** The raw stat prioritization list for Summer Training, sourced from user settings. */
    private val summerTrainingStatPriorityRaw: List<StatName> = SettingsHelper.getStringArraySetting("training", "summerTrainingStatPriority").mapNotNull { StatName.fromName(it) }

    /** The final stat prioritization list applied during Summer Training. Falls back to [statPrioritization] if unset. */
    internal val summerTrainingStatPriority: List<StatName> = summerTrainingStatPriorityRaw.ifEmpty { statPrioritization }

    /** The maximum allowed failure chance for training. */
    protected val maximumFailureChance: Int = SettingsHelper.getIntSetting("training", "maximumFailureChance")

    /** Unity Cup only: the failure-chance ceiling a training with a Spirit Explosion gauge ready to burst may reach before being skipped. 0 (default) disables the exemption. */
    private val unityCupBurstMaxFailureChance: Int = SettingsHelper.getIntSetting("scenarioOverrides", "unityCupBurstMaxFailureChance", 0)

    /** Unity Cup only: minimum projected main-stat gain a facility must have before its Extreme Spirit Burst is prioritized. 0 (default) always executes available extreme bursts. */
    private val unityCupExtremeBurstMinStatGain: Int = SettingsHelper.getIntSetting("scenarioOverrides", "unityCupExtremeBurstMinStatGain", 0)

    /** Unity Cup only: after Junior Year, only prioritize Spirit Explosion bursts (normal and extreme) on facilities whose stat is in the top 3 prioritized stats. false (default) is unrestricted. */
    private val unityCupBurstTopStatsOnlyAfterJunior: Boolean = SettingsHelper.getBooleanSetting("scenarioOverrides", "unityCupBurstTopStatsOnlyAfterJunior", false)

    /** Whether to skip training for stats at their cap. */
    private val disableTrainingOnMaxedStat: Boolean = SettingsHelper.getBooleanSetting("training", "disableTrainingOnMaxedStat")

    /** Whether the rainbow training bonus is active. */
    private val enableRainbowTrainingBonus: Boolean = SettingsHelper.getBooleanSetting("training", "enableRainbowTrainingBonus")

    /** Whether to apply an anticipatory rainbow multiplier in Year 2+ when a training has multiple near-max (green/blue) friendship bars. */
    private val enablePrioritizeNearMaxFriendship: Boolean = SettingsHelper.getBooleanSetting("training", "enablePrioritizeNearMaxFriendship", true)

    /** Whether to enable risky training logic. */
    private val enableRiskyTraining: Boolean = SettingsHelper.getBooleanSetting("training", "enableRiskyTraining")

    /** The minimum stat gain required for risky training. */
    private val riskyTrainingMinStatGain: Int = SettingsHelper.getIntSetting("training", "riskyTrainingMinStatGain")

    /** The maximum failure chance allowed for risky training. */
    private val riskyTrainingMaxFailureChance: Int = SettingsHelper.getIntSetting("training", "riskyTrainingMaxFailureChance")

    /**
     * Whether Wit gets its own, more lenient failure ceiling so a good Wit turn survives the gate instead of being rejected alongside the other stats. Wit's failure chance decays far
     * more slowly with energy than the other four (see `estimateFailureChanceFromEnergy`), so the shared ceiling rejects Wit turns that are still worth taking over a rest.
     */
    private val enableWitOverRest: Boolean = SettingsHelper.getBooleanSetting("training", "enableWitOverRest", true)

    /** The failure ceiling applied to Wit when [enableWitOverRest] is on. Kept separate from [maximumFailureChance] because Wit tolerates low energy far better. */
    private val witOverRestMaxFailureChance: Int = SettingsHelper.getIntSetting("training", "witOverRestMaxFailureChance", 35)

    /** The main-stat gain Wit must reach before its raised ceiling applies, so only a genuinely high-value Wit turn survives a failure chance the other stats could not. */
    private val witOverRestMinStatGain: Int = SettingsHelper.getIntSetting("training", "witOverRestMinStatGain", 25)

    /** Whether a lone low-value training left after the others were skipped for risk is dropped, so the bot takes the pal date or rests instead. */
    private val enableRestOverLowValueTraining: Boolean = SettingsHelper.getBooleanSetting("training", "enableRestOverLowValueTraining", true)

    /** The main stat gain at or above which that lone training is kept anyway. */
    private val restOverLowValueMinStatGain: Int = SettingsHelper.getIntSetting("training", "restOverLowValueMinStatGain", 25)

    /** Whether the expected-value failure gate is active. When on, trainings whose total stat gain is poor value for their failure chance are skipped. */
    private val enableExpectedValueGate: Boolean = SettingsHelper.getBooleanSetting("training", "enableExpectedValueGate", true)

    /** Required total stat gain per percent of failure chance for the expected-value gate (community rule of thumb: 2.0, i.e. gain must be >= 2x the fail chance). */
    private val expectedValueGainPerFailPercent: Double = SettingsHelper.getDoubleSetting("training", "expectedValueGainPerFailPercent", 2.0)

    /** Failure chance below which the expected-value gate never fires (low-risk trainings are always allowed). */
    private val expectedValueMinFailureChance: Int = SettingsHelper.getIntSetting("training", "expectedValueMinFailureChance", 10)

    /** Whether to put Stamina first ahead of a Long goal race while it is short of the floor. */
    private val enableLongGoalStaminaFloor: Boolean = SettingsHelper.getBooleanSetting("training", "enableLongGoalStaminaFloor", false)

    /** Each character's goal turns that are always Long races, from the objectives data the app saves at startup. */
    private val longGoalTurnsByCharacter: Map<String, List<Int>> by lazy {
        runCatching { MandatoryRaces.parse(SettingsHelper.getStringSetting("racing", "characterObjectivesData").ifEmpty { "{}" }).mapValues { longGoalTurns(it.value) } }
            .getOrElse {
                MessageLog.e(TAG, "[ERROR] Could not read the character objectives for Long goal Stamina: ${it.message}")
                emptyMap()
            }
    }

    /** Whether to scale the stamina target by the trainee's running style (Front Runners need more stamina than Late/End Closers). Applies only once the running style is detected. */
    private val enableRunningStyleStaminaAdjustment: Boolean = SettingsHelper.getBooleanSetting("training", "enableRunningStyleStaminaAdjustment", false)

    /** Whether to force Wit training during the Finale. */
    private val trainWitDuringFinale: Boolean = SettingsHelper.getBooleanSetting("training", "trainWitDuringFinale")

    /** Whether to prioritize skill hints. */
    private val enablePrioritizeSkillHints: Boolean = SettingsHelper.getBooleanSetting("training", "enablePrioritizeSkillHints")

    /** Whether to weight training scores by the OCR-detected training level (1-5) of the priority-list stats. */
    internal val enableTrainingLevelWeighting: Boolean = SettingsHelper.getBooleanSetting("training", "enableTrainingLevelWeighting", false)

    /** Whether to ignore per-distance stat targets and treat every stat's target as the scenario stat cap. When ON, the bot keeps the ratio multiplier in the "encourage training" band for every stat. */
    internal val disableStatTargets: Boolean = SettingsHelper.getBooleanSetting("training", "disableStatTargets", false)

    /** When true, live per-stat caps OCR'd from the career / training screen override the static per-scenario cap table. Disable to always use the fixed per-scenario caps if the reading misbehaves. */
    internal val useDynamicStatCaps: Boolean = SettingsHelper.getBooleanSetting("training", "useDynamicStatCaps", true)

    /** Cached screen location of the Energy label, used as the anchor for training level OCR. Resolved lazily on first use, reused for the rest of the bot session. */
    private var cachedEnergyLocation: Point? = null

    /** Where each facility button was found while it was not the selected one. The buttons do not move, so a switch taps the saved spot instead of matching again. */
    private val unselectedButtonLocations = mutableMapOf<StatName, Point>()

    /** Whether to enable validation of training analysis. */
    private val enableTrainingAnalysisValidation: Boolean = SettingsHelper.getBooleanSetting("training", "enableTrainingAnalysisValidation")

    /** Classic Year milestone percentage (applied to primary stat targets during Junior Year). */
    private val classicMilestonePct: Int = SettingsHelper.getIntSetting("training", "classicMilestonePercent", 33)

    /** Senior Year milestone percentage (applied to primary stat targets during Classic Year). */
    private val seniorMilestonePct: Int = SettingsHelper.getIntSetting("training", "seniorMilestonePercent", 66)

    /** Map of current stat targets. */
    private var statTargets: Map<StatName, Int> = emptyMap()

    /** Whether to ignore the stat cap when training. */
    private var ignoreStatCap: Boolean = false

    /** Set of stats that have already exceeded their cap buffer. */
    private val statsTrainedOverBuffer: MutableSet<StatName> = mutableSetOf()

    /** List of stat trainings to ignore. */
    internal val blacklist: List<StatName?> = SettingsHelper.getStringArraySetting("training", "trainingBlacklist").map { StatName.fromName(it) }

    /** Whether every training is unavailable because it is restricted, scenario-excluded, or blacklisted. Resting cannot fix that, so it is not an energy problem. */
    private val allTrainingsRestrictedOrBlacklisted: Boolean
        get() = restrictedTrainingNames.size == StatName.entries.size || (restrictedTrainingNames.size + effectiveBlacklist().size) >= StatName.entries.size

    /** Whether the last analysis produced no viable training (failure chances too high, or energy depleted), so energy recovery is warranted. */
    var needsEnergyRecovery: Boolean = false

    /** Whether this is the first training check of the turn. */
    internal var firstTrainingCheck = true

    /**
     * Finds the next Long goal race for the current trainee. A trainee whose Long grade is D or worse is left alone, since Stamina will not win her the race.
     *
     * @return The turn of the next Long goal race, or null when the setting is off, she has none left, or her name or grade is not known yet.
     */
    private fun upcomingLongGoalTurn(): Int? {
        if (!enableLongGoalStaminaFloor) return null
        val longGrade = campaign.trainee.trackDistanceAptitudes[TrackDistance.LONG] ?: return null
        if (longGrade < Aptitude.C) return null
        val name = campaign.trainee.name.ifEmpty { return null }
        // The name is read off the screen, so an exact match is tried first and then a loose one.
        val turns =
            longGoalTurnsByCharacter[name]
                ?: longGoalTurnsByCharacter.keys.toList().let { names -> fuzzyBestMatchIndex(name, names, LONG_GOAL_NAME_MATCH)?.let { longGoalTurnsByCharacter[names[it]] } }
                ?: return null
        return nextLongGoalTurn(turns, campaign.date.day)
    }

    /**
     * Whether the trainee is short on Stamina with a Long goal race close enough for Stamina training to come first.
     *
     * @param longGoalTurn The next Long goal turn from [upcomingLongGoalTurn], or null when there is none.
     * @return True while the Long goal Stamina floor applies.
     */
    private fun isStaminaFloorActiveNow(longGoalTurn: Int?): Boolean =
        isStaminaFloorActive(campaign.trainee.getStat(StatName.STAMINA), longGoalTurn?.let { it - campaign.date.day })

    /**
     * Retrieve the current stat cap for a given stat: the OCR'd cap when dynamic caps are enabled and it is at least the scenario base (a below-base read is a misread), otherwise the
     * per-scenario table value. Mirrors the resolution used by the shared scorer and [com.steve1316.uma_android_automation.types.Trainee.logInfo].
     *
     * @param statName The stat name.
     * @return The current maximum value for the specified stat.
     */
    private fun getCurrentStatCap(statName: StatName): Int {
        val base = getScenarioStatCap(game.scenario, statName)
        return if (useDynamicStatCaps) plausibleStatCap(base, campaign.trainee.statCaps[statName]) else base
    }

    /** The blacklist that applies this turn - empty in the Pre-Debut / Junior Friendship window so bonds can be built on blacklisted facilities, else the configured [blacklist]. */
    private fun effectiveBlacklist(): List<StatName?> = computeEffectiveBlacklist(blacklist, campaign.date.bIsPreDebut, campaign.date.year)

    /**
     * Store analysis results for a training during parallel processing.
     *
     * @property name The [StatName] associated with this training.
     * @property latch The [CountDownLatch] used for thread synchronization.
     * @property startTime The system time when the analysis started.
     */
    data class TrainingAnalysisResult(val name: StatName, val latch: CountDownLatch, val startTime: Long) {
        /** Map of stat names to their detected gain values. */
        var statGains: Map<StatName, Int> = mapOf()

        /** Map of stat names to their raw row values from OCR. */
        var statGainRowValues: Map<StatName, List<Int>> = emptyMap()

        /** List of stats that required manual correction during analysis. */
        var correctedStats: List<StatName> = emptyList()

        /** The detected failure chance percentage. */
        var failureChance: Int = -1

        /** List of detected relationship bar fill levels. */
        var relationshipBars: ArrayList<CustomImageUtils.BarFillResult> = arrayListOf()

        /** Total number of rainbow trainings detected. */
        var numRainbow: Int = 0

        /** Total number of detected skill hints. */
        var numSkillHints: Int = 0

        /** The OCR-detected training level (1-5) for this stat, or null if the feature is disabled or OCR failed. */
        var trainingLevel: Int? = null

        /** The OCR-detected Skill Points gained from this training (0 when unavailable). */
        var skillPointGain: Int = 0

        /** Scenario-specific extra data populated by [runExtraTrainingAnalysis]. */
        val extras: MutableMap<String, Any?> = mutableMapOf()

        /**
         * Why a scenario ruled this training out this turn, or null to keep it. Set from [runExtraTrainingAnalysis], so a scenario that threads its
         * extra analysis must set it before counting down the latch. An excluded training is recorded as restricted and never analyzed further.
         */
        var exclusionReason: String? = null

        /**
         * Convert this completed analysis into a [TrainingOption] flagged as skipped for [reason]. Used only to record why a training was passed over, for the decision log.
         *
         * @param reason The human-readable skip reason.
         * @return A [TrainingOption] carrying this analysis's stats plus the skip reason.
         */
        fun toSkippedOption(reason: String): TrainingOption =
            TrainingOption(
                name = name,
                statGains = statGains,
                correctedStats = correctedStats,
                failureChance = failureChance,
                relationshipBars = relationshipBars,
                numRainbow = numRainbow,
                extras = extras,
                numSkillHints = numSkillHints,
                trainingLevel = trainingLevel,
                skillPointGain = skillPointGain,
                skipReason = reason,
            )

        /** Whether this training has a Unity Cup Spirit Explosion gauge ready to burst (normal or extreme) - a guaranteed-success turn that must not be skipped or normalized away. */
        val isBurstReady: Boolean
            get() = (extras["spiritGaugesReadyToBurst"] as? Int ?: 0) > 0 || (extras["spiritGaugesReadyToExtremeBurst"] as? Int ?: 0) > 0

        /** The projected gain for this training's own stat, which is the value the risky-training and Unity Cup burst gates compare against. */
        val mainStatGain: Int
            get() = statGains[name] ?: 0
    }

    /**
     * Store a completed training option with all its analyzed properties.
     *
     * @property name The [StatName] associated with this training.
     * @property statGains Map of stat names to their detected gain values.
     * @property correctedStats List of stats that required manual correction.
     * @property failureChance The detected failure chance percentage.
     * @property relationshipBars List of detected relationship bar fill levels.
     * @property numRainbow Total number of rainbow trainings detected.
     * @property numSkillHints Total number of detected skill hints.
     * @property extras Scenario-specific extra data from [runExtraTrainingAnalysis].
     * @property trainingLevel OCR-detected training level (1-5) for this option's primary stat, or null if unknown.
     * @property skipReason Optional reason if this training was skipped during recommendation.
     */
    data class TrainingOption(
        val name: StatName,
        val statGains: Map<StatName, Int>,
        val correctedStats: List<StatName> = emptyList(),
        val failureChance: Int,
        val relationshipBars: ArrayList<CustomImageUtils.BarFillResult>,
        val numRainbow: Int,
        val numSkillHints: Int = 0,
        val extras: Map<String, Any?> = emptyMap(),
        val trainingLevel: Int? = null,
        val skillPointGain: Int = 0,
        val skipReason: String? = null,
    ) {
        /** The projected gain for this training's own stat, which is the value the Unity Cup burst gates compare against. */
        val mainStatGain: Int
            get() = statGains[name] ?: 0

        /** Whether this training has a Unity Cup Spirit Explosion gauge ready to burst (normal or extreme), mirroring the same flag on the analysis result it was built from. */
        val isBurstReady: Boolean
            get() = (extras["spiritGaugesReadyToBurst"] as? Int ?: 0) > 0 || (extras["spiritGaugesReadyToExtremeBurst"] as? Int ?: 0) > 0

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as TrainingOption

            if (failureChance != other.failureChance) return false
            if (name != other.name) return false
            if (statGains != other.statGains) return false
            if (correctedStats != other.correctedStats) return false
            if (relationshipBars != other.relationshipBars) return false
            if (numRainbow != other.numRainbow) return false
            if (numSkillHints != other.numSkillHints) return false
            if (extras != other.extras) return false
            if (trainingLevel != other.trainingLevel) return false
            if (skipReason != other.skipReason) return false

            return true
        }

        override fun hashCode(): Int {
            var result = failureChance
            result = 31 * result + name.hashCode()
            result = 31 * result + statGains.entries.hashCode()
            result = 31 * result + correctedStats.hashCode()
            result = 31 * result + relationshipBars.hashCode()
            result = 31 * result + numRainbow
            result = 31 * result + numSkillHints
            result = 31 * result + extras.hashCode()
            result = 31 * result + (trainingLevel ?: 0)
            result = 31 * result + (skipReason?.hashCode() ?: 0)
            return result
        }
    }

    /**
     * Store configuration for training scoring calculations.
     *
     * @property currentStats Map of current character stats.
     * @property statPrioritization Ordered list of stat priorities for regular training.
     * @property eventChoiceStatPriority Ordered list of stat priorities used when scoring in-game event choices.
     * @property summerTrainingStatPriority Ordered list of stat priorities applied during Summer Training.
     * @property statTargets Map of target values for each stat.
     * @property currentDate The current in-game date.
     * @property scenario The current training scenario name.
     * @property enableRainbowTrainingBonus Whether the rainbow training bonus is active.
     * @property blacklist List of stat trainings to ignore.
     * @property disableTrainingOnMaxedStat Whether to skip training for stats at their cap.
     * @property trainingOptions List of all analyzed training options.
     * @property skillHintsPerLocation Map of detected skill hints for each training.
     * @property enablePrioritizeSkillHints Whether to prioritize skill hints.
     * @property enableTrainingLevelWeighting Whether to amplify priority-list stat scores by their OCR-detected training level (1-5).
     * @property disableStatTargets Whether per-distance stat targets are overridden by the scenario stat cap for all stats.
     * @property enablePrioritizeNearMaxFriendship Whether to apply an anticipatory rainbow multiplier in Year 2+ when a training has multiple near-max (green/blue) friendship bars.
     * @property statsTrainedOverBuffer Set of stats that have already exceeded their cap buffer.
     * @property scoring All tunable numeric constants for the scoring math. Defaults to current hardcoded values.
     * @property statCaps Live per-stat caps OCR'd from the career/training screen. A present entry overrides the static per-scenario cap table in scoring.
     * @property unityCupExtremeBurstMinStatGain Unity Cup only: minimum projected main-stat gain a facility must have before its Extreme Spirit Burst is prioritized. 0 (default) always
     *   executes available extreme bursts.
     * @property unityCupBurstTopStatsOnlyAfterJunior Unity Cup only: after Junior Year, only prioritize bursts (normal and extreme) on facilities whose stat is in the top 3 prioritized
     *   stats. false (default) is unrestricted.
     */
    data class TrainingConfig(
        // Global configuration.
        val currentStats: Map<StatName, Int>,
        val statPrioritization: List<StatName>,
        val eventChoiceStatPriority: List<StatName>,
        val summerTrainingStatPriority: List<StatName>,
        val statTargets: Map<StatName, Int>,
        val currentDate: GameDate,
        val scenario: String,
        val enableRainbowTrainingBonus: Boolean,
        val blacklist: List<StatName?> = emptyList(),
        val disableTrainingOnMaxedStat: Boolean = false,
        val trainingOptions: List<TrainingOption>,
        val skillHintsPerLocation: Map<StatName, Int> = StatName.entries.associateWith { 0 },
        val enablePrioritizeSkillHints: Boolean = false,
        val enableTrainingLevelWeighting: Boolean = false,
        val disableStatTargets: Boolean = false,
        val enablePrioritizeNearMaxFriendship: Boolean = true,
        val statsTrainedOverBuffer: Set<StatName> = emptySet(),
        val scoring: TrainingScoringConstants = TrainingScoringConstants(),
        val statCaps: Map<StatName, Int> = emptyMap(),
        val unityCupExtremeBurstMinStatGain: Int = 0,
        val unityCupBurstTopStatsOnlyAfterJunior: Boolean = false,
    )

    companion object {
        /** The logging tag for this class. */
        internal val TAG: String = "[${MainActivity.loggerTag}]Training"

        /**
         * Build a [TrainingScoringConstants] from an arbitrary settings map keyed by the same strings used by the TypeScript counterpart
         * `scoringConstantsFromSettings()` in `src/lib/training/scoring/scoringConstantsFromSettings.ts`. Any missing or non-numeric value falls back to the
         * matching field in [defaults]. This pure function exists so unit tests can exercise the mapping without needing a live [SettingsHelper].
         *
         * @param settings Map of setting key to value. Numeric values are read as [Number] and converted to Double or Int as appropriate.
         * @param defaults Defaults used when a key is missing or non-numeric. Almost always [TrainingScoringConstants] with no args.
         * @return A fully populated [TrainingScoringConstants] mirroring the supplied overrides.
         */
        fun scoringConstantsFromMap(settings: Map<String, Any?>, defaults: TrainingScoringConstants = TrainingScoringConstants()): TrainingScoringConstants =
            sharedScoringConstantsFromMap(settings, defaults)

        /**
         * Build a [TrainingScoringConstants] from persisted settings under the `training` namespace via [SettingsHelper]. Any missing key falls back to the
         * default value on a freshly-constructed [TrainingScoringConstants]. Mirrors the TypeScript `scoringConstantsFromSettings()` exactly key-for-key.
         *
         * @return A fully populated [TrainingScoringConstants] mirroring the user's saved overrides.
         */
        fun scoringConstantsFromSettings(): TrainingScoringConstants {
            val defaults = TrainingScoringConstants()
            val keys =
                listOf(
                    "ratioMultiplier1",
                    "ratioMultiplier2",
                    "ratioMultiplier3",
                    "ratioMultiplier4",
                    "ratioMultiplier5",
                    "ratioMultiplier6",
                    "ratioMultiplier7",
                    "priorityCoefficient",
                    "levelBoostRank1Factor",
                    "levelBoostRank2Factor",
                    "levelBoostRank3Factor",
                    "mainStatBonusMagnitude",
                    "relationshipOrangeValue",
                    "relationshipGreenValue",
                    "relationshipBlueValue",
                    "relationshipDiminishingFactor",
                    "relationshipEarlyGameBonus",
                    "relationshipTrainerSupportBonus",
                    "skillHintPerHintScore",
                    "skillHintOverrideScore",
                    "statWeightWithBars",
                    "statWeightWithoutBars",
                    "relationshipWeightWithBars",
                    "miscWeight",
                    "juniorEarlyGameFlatBonus",
                    "relationshipScale",
                    "rainbowMultiplierEnabled",
                    "rainbowMultiplierDisabled",
                    "rainbowPerInstanceBase",
                    "rainbowPerInstanceDecay",
                    "anticipatoryMinFillPercent",
                    "anticipatoryCoefficient",
                    "anticipatoryCap",
                    "unityFillBaseBonus",
                    "unityFillPerGaugeBonus",
                    "unityBurstBaseBonus",
                    "unityBurstPerGaugeBonus",
                    "unityFillEnergyPenaltyPerGauge",
                    "unityBurstEnergyPenaltyPerGauge",
                    "unityExtremeBurstBaseBonus",
                    "unityExtremeBurstPerGaugeBonus",
                    "marginalRatingWeight",
                    "totalGainWeight",
                    "staminaFloorBonus",
                    "skillPointWeight",
                )
            val intKeys = listOf("mainStatThresholdSpeed", "mainStatThresholdStamina", "mainStatThresholdPower", "mainStatThresholdGuts", "mainStatThresholdWit")
            // Use NaN as the per-key default so we can distinguish "user set it" from "missing"; scoringConstantsFromMap drops NaN via isFinite check.
            val map: MutableMap<String, Any?> = mutableMapOf()
            for (k in keys) {
                val v = SettingsHelper.getDoubleSetting("training", k, Double.NaN)
                if (!v.isNaN()) map[k] = v
            }
            for (k in intKeys) {
                // Sentinel of Int.MIN_VALUE marks "missing"; any real override is in [0, 9999].
                val v = SettingsHelper.getIntSetting("training", k, Int.MIN_VALUE)
                if (v != Int.MIN_VALUE) map[k] = v
            }
            map["useMarginalRatingScoring"] = SettingsHelper.getBooleanSetting("training", "useMarginalRatingScoring", defaults.useMarginalRatingScoring)
            return scoringConstantsFromMap(map, defaults)
        }

        /** Adapter for the shared `getScenarioStatCap`. Currently a flat 1200 across scenarios; kept here so call sites in `:app` resolve the existing companion symbol. */
        fun getScenarioStatCap(scenario: String, statName: StatName): Int = sharedGetScenarioStatCap(scenario, statName)

        /** Adapter for the shared `getCurrentStatCap`. Converts the Android-rich `TrainingConfig` at the boundary. */
        fun getCurrentStatCap(statName: StatName, config: TrainingConfig): Int = sharedGetCurrentStatCap(statName, config.toScoring())

        /**
         * Reject an OCR'd stat cap that reads below the scenario's base cap as a misread, since sparks / inheritance / duels / extreme bursts only ever raise a cap above the base.
         *
         * @param base The scenario's base cap for the stat, used as both the floor and the fallback.
         * @param ocrCap The OCR'd cap, or null if none was read.
         * @return `ocrCap` when it is at least `base`, otherwise `base`.
         */
        fun plausibleStatCap(base: Int, ocrCap: Int?): Int = ocrCap?.takeIf { it >= base } ?: base

        /** Adapter for the shared `softCapEffectivenessMultiplier`. */
        fun softCapEffectivenessMultiplier(currentStat: Int, statGain: Int, statCap: Int): Double = sharedSoftCapEffectivenessMultiplier(currentStat, statGain, statCap)

        /** Adapter for the shared `getRemainingFinaleRaces`. */
        fun getRemainingFinaleRaces(currentDay: Int): Int = sharedGetRemainingFinaleRaces(currentDay)

        /** Adapter for the shared `getFinaleStatBonus`. */
        fun getFinaleStatBonus(currentDay: Int): Int = sharedGetFinaleStatBonus(currentDay)

        /** Adapter for the shared `estimateFailureChanceFromEnergy`. */
        fun estimateFailureChanceFromEnergy(currentEnergy: Int, statName: StatName? = null): Int = sharedEstimateFailureChanceFromEnergy(currentEnergy, statName)

        /**
         * Cross-validate failure chances and return corrected values.
         *
         * Failure chances are monotonically non-decreasing in training order:
         * Speed <= Stamina <= Power <= Guts. Wit is excluded because it naturally
         * has a lower failure chance than the other trainings.
         *
         * First, any facility (including Wit) whose read is far ABOVE the energy-based estimate is clamped down to the estimate,
         * which catches a gross OCR misread such as 99% at 100% energy. Then, if an earlier training's failure chance is
         * significantly lower than the next, it is validated against the mathematically expected energy curve and corrected if it deviates heavily.
         *
         * @param failureChances List of ([StatName], failureChance) pairs with valid (>= 0) values.
         * @param currentEnergy The character's current energy level.
         * @param suspiciousJumpThreshold Minimum difference to consider suspicious.
         * @param outlierTolerance Maximum allowable deviation from the expected math before an OCR correction is applied.
         * @return Map of [StatName] to corrected failure chance.
         */
        fun crossValidateFailureChances(
            failureChances: List<Pair<StatName, Int>>,
            currentEnergy: Int,
            suspiciousJumpThreshold: Int = 20,
            outlierTolerance: Int = 30,
        ): Map<StatName, Int> {
            // If 3+ physical readings are all elevated above the energy estimate, agree closely with each other, and are not saturation artifacts (>=95%),
            // trust the multiple independent failure bubbles over a likely stale/misread energy value (e.g. E=100% on Summer transition with 55-60% physical fails).
            val physicalEntries = failureChances.filter { it.first != StatName.WIT }
            val elevatedPhysical =
                physicalEntries.filter { (name, chance) ->
                    chance - estimateFailureChanceFromEnergy(currentEnergy, name) > outlierTolerance
                }
            val energyLikelyMisread =
                elevatedPhysical.size >= 3 &&
                    elevatedPhysical.all { it.second < 95 } &&
                    (elevatedPhysical.maxOf { it.second } - elevatedPhysical.minOf { it.second }) <= 15

            // Absolute plausibility clamp (all facilities incl Wit): a read far above the energy-based estimate is an OCR misread
            // (e.g. 99% at 100% energy, where the estimate is 0%), so clamp it down to the estimate. Genuine high reads at low energy
            // stay within outlierTolerance of the (also-high) estimate and are left alone.
            val clamped =
                if (energyLikelyMisread) {
                    failureChances
                } else {
                    failureChances.map { (name, chance) ->
                        val estimate = estimateFailureChanceFromEnergy(currentEnergy, name)
                        name to if (chance - estimate > outlierTolerance) estimate else chance
                    }
                }

            // Wit is excluded from cross-validation as it naturally has a lower failure chance.
            val witEntry = clamped.filter { it.first == StatName.WIT }
            val withoutWit = clamped.filter { it.first != StatName.WIT }

            if (withoutWit.size < 2) return clamped.toMap()

            val sorted = withoutWit.sortedBy { it.first.ordinal }.toMutableList()

            val effectiveEnergy =
                if (energyLikelyMisread) {
                    inferEnergyFromFailureChances(failureChances, currentEnergy, outlierTolerance) ?: currentEnergy
                } else {
                    currentEnergy
                }

            // Walk backwards: correct any value that is suspiciously lower than its successor.
            for (i in sorted.size - 2 downTo 0) {
                val (currentName, currentChance) = sorted[i]
                val (_, nextChance) = sorted[i + 1]

                // Trigger: Is the current chance suspiciously lower than the next?
                if (nextChance - currentChance > suspiciousJumpThreshold) {
                    // Validation: Check expected math based on character energy
                    val expectedChance = estimateFailureChanceFromEnergy(effectiveEnergy, currentName)

                    // If the read chance is wildly different from the expected math, it's an OCR error
                    if (kotlin.math.abs(currentChance - expectedChance) > outlierTolerance) {
                        sorted[i] = currentName to expectedChance
                    }
                    // Otherwise, it's a valid in-game Support Card buff and we leave it alone.
                }
            }

            // Walk forwards: validate trailing physical stats (especially GUTS) that read suspiciously lower than their predecessor.
            for (i in 1 until sorted.size) {
                val (currentName, currentChance) = sorted[i]
                val (_, prevChance) = sorted[i - 1]

                if (prevChance - currentChance > suspiciousJumpThreshold) {
                    val expectedChance = estimateFailureChanceFromEnergy(effectiveEnergy, currentName)
                    if (kotlin.math.abs(currentChance - expectedChance) > outlierTolerance) {
                        sorted[i] = currentName to expectedChance
                    }
                }
            }

            // 3-of-4 physical consensus: if exactly one physical facility reads 0% while the other three agree at >= 12%
            // within a 10-point band (and energy predicts >= 10%), suggest the median of the three. Callers still guard
            // occupied facilities via shouldPreserveZeroFailureChance (e.g. Nakayama Festa).
            if (sorted.size == 4) {
                val zeroIndices = sorted.indices.filter { sorted[it].second == 0 }
                if (zeroIndices.size == 1) {
                    val idx = zeroIndices[0]
                    val others = sorted.filterIndexed { i, _ -> i != idx }.map { it.second }.sorted()
                    val expectedChance = estimateFailureChanceFromEnergy(effectiveEnergy, sorted[idx].first)
                    if (others.first() >= 12 && (others.last() - others.first()) <= 10 && expectedChance >= 10) {
                        sorted[idx] = sorted[idx].first to others[1]
                    }
                }
            }

            return (sorted + witEntry).toMap()
        }

        /**
         * The blacklist that actually applies on a given turn. During the Pre-Debut / Junior Friendship window it is empty so blacklisted facilities can still be trained to build
         * support-card bonds; outside the window it is the configured blacklist. Mirrors the window that [scoreTraining] uses to select [scoreFriendshipTraining].
         *
         * @param blacklist The user-configured training blacklist.
         * @param bIsPreDebut Whether the current turn is Pre-Debut.
         * @param year The current campaign year.
         * @return The effective blacklist for the turn.
         */
        fun computeEffectiveBlacklist(blacklist: List<StatName?>, bIsPreDebut: Boolean, year: DateYear): List<StatName?> =
            if (bIsPreDebut || year == DateYear.JUNIOR) emptyList() else blacklist

        /**
         * Score the training option based on friendship bar progress.
         *
         * This method prefers training options with the least relationship progress, specifically focusing on blue bars.
         *
         * @param training The [TrainingOption] to score.
         * @return A score representing the relationship-building value.
         */
        fun scoreFriendshipTraining(training: TrainingOption): Double {
            // Ignore the blacklist in favor of making sure we build up the relationship bars as fast as possible.
            MessageLog.v(TAG, "\n[TRAINING] Starting process to score ${training.name} Training with a focus on building relationship bars.")

            val barResults = training.relationshipBars
            if (barResults.isEmpty()) return Double.NEGATIVE_INFINITY

            var score = 0.0
            for (bar in barResults) {
                // Note: these bar weights are intentionally independent of `TrainingScoringConstants.relationship*Value` because `scoreFriendshipTraining` is a separate scorer that does not take a `TrainingConfig`.
                val baseContribution =
                    when (bar.dominantColor) {
                        "orange" -> if (bar.isGroupSupport) 0.5 else 0.0
                        "green" -> 1.0
                        "blue" -> 2.5
                        else -> 0.0
                    }
                // Count group/goddess/ancestor and trainer support cards as 1.5x cards so they are prioritized alongside regular supports.
                val multiplier = if (bar.isTrainerSupport) 1.5 else 1.0
                score += baseContribution * multiplier
            }

            val scoreString: String = String.format("%.2f", score)
            MessageLog.i(TAG, "[TRAINING] ${training.name} Training has a score of $scoreString with a focus on building ${barResults.size} relationship bars.")
            return score
        }

        /**
         * Score a training option during Pre-Debut / Junior Year.
         *
         * Keeps friendship-bar building as the primary driver (via [scoreFriendshipTraining], including 1.5x for group/goddess/ancestor and trainer cards),
         * while also rewarding total stat gains, Skill Points, and Junior rainbows so a weak 1-support non-rainbow does not beat a strong rainbow or much bigger stat gain.
         *
         * @param training The [TrainingOption] to score.
         * @return Combined Junior Year score.
         */
        fun scoreJuniorTraining(training: TrainingOption): Double {
            val baseFriendship = scoreFriendshipTraining(training)
            if (baseFriendship == Double.NEGATIVE_INFINITY && training.numRainbow == 0) return Double.NEGATIVE_INFINITY
            val friendshipScore = if (baseFriendship == Double.NEGATIVE_INFINITY) 0.0 else baseFriendship
            val totalStatGain = training.statGains.values.sumOf { it.coerceAtLeast(0) }
            val spGain = training.skillPointGain.coerceAtLeast(0)
            val statBonus = totalStatGain * 0.06 + spGain * 0.04
            val rainbowBonus = if (training.numRainbow > 0) 2.5 + (training.numRainbow - 1) * 1.0 else 0.0
            val total = friendshipScore + statBonus + rainbowBonus
            MessageLog.i(
                TAG,
                "[TRAINING] [JUNIOR] ${training.name} score=${String.format("%.2f", total)} " +
                    "(friend=${String.format("%.2f", friendshipScore)}, totalStats=$totalStatGain, sp=$spGain, rainbows=${training.numRainbow}).",
            )
            return total
        }

        /**
         * Score training options for the Unity Cup scenario based on a redirected priority system.
         *
         * The priority order is as follows:
         * 1. Stat Efficiency: Raw stat gains toward targets.
         * 2. Extreme Spirit Burst: A support ready for an Extreme Spirit Burst (biggest boost, raises caps, 0% fail, one-time).
         * 3. Spirit Explosion: Trainings with gauges ready to burst.
         * 4. Gauge Filling: Trainings that can fill Spirit Explosion gauges.
         * 5. Relationship: Relationship building.
         *
         * @param config The [TrainingConfig] containing global scoring inputs.
         * @param training The [TrainingOption] to score.
         * @return A score representing the Unity Cup training value.
         */
        fun scoreUnityCupTraining(config: TrainingConfig, training: TrainingOption): Double {
            MessageLog.v(TAG, "\n[TRAINING] Starting process to score ${training.name} Training for Unity Cup with redirected priority: Stats > Extreme > Burst > Filling.")

            val numSpiritGaugesCanFill = training.extras["spiritGaugesCanFill"] as? Int ?: 0
            val rawReadyToBurst = training.extras["spiritGaugesReadyToBurst"] as? Int ?: 0
            val rawReadyToExtremeBurst = training.extras["spiritGaugesReadyToExtremeBurst"] as? Int ?: 0

            // A burst blocked by one of the optional Unity Cup gates is treated as absent, so zero its count once here (the same idiom processAnalysisResults uses) rather than threading
            // the gates through each bonus block below. An extreme burst must clear the minimum projected main-stat gain so a weak stat turn does not waste the one-time burst, and after
            // Junior Year both burst tiers must land on a top 3 prioritized stat when that override is on. Both default to off, leaving the counts untouched.
            // Scoring deliberately does not apply the risky minimum-main-stat-gain gate that burstFailureExemptionAllowed applies. That gate governs only the failure-chance ceiling, and
            // TrainingConfig carries no risk settings by design. A low-gain burst at a safe failure chance should still win on burst value, so gating it here would gut Unity Cup mode.
            val numSpiritGaugesReadyToExtremeBurst = if (extremeBurstAllowed(config, training)) rawReadyToExtremeBurst else 0
            val numSpiritGaugesReadyToBurst = if (burstAllowedForStat(config, training.name)) rawReadyToBurst else 0
            if (rawReadyToExtremeBurst > 0 && numSpiritGaugesReadyToExtremeBurst == 0) {
                MessageLog.i(TAG, "[TRAINING] [${training.name}] Skipping EXTREME burst priority: ${extremeBurstSkipReason(config, training)}.")
            }
            if (rawReadyToBurst > 0 && numSpiritGaugesReadyToBurst == 0) {
                MessageLog.i(TAG, "[TRAINING] [${training.name}] Skipping burst priority: not a top 3 prioritized stat after Junior Year.")
            }

            // 1. Primary Priority: Stat Efficiency.
            var score = calculateStatEfficiencyScore(config, training)
            MessageLog.i(TAG, "[TRAINING] [${training.name}] Base stat efficiency score: ${String.format("%.2f", score)}")

            // 2. Highest bonus: Extreme Spirit Burst. Much larger than a normal burst, raises stat caps, cannot fail, and is one-time, so it always outranks a normal burst. Applied as a
            // strictly larger, stat-agnostic bonus (no facility preference) so the extreme facility is picked whenever it is present.
            if (numSpiritGaugesReadyToExtremeBurst > 0) {
                val bonus = extremeBurstBonus(config.scoring, numSpiritGaugesReadyToExtremeBurst)
                score += bonus
                MessageLog.i(TAG, "[TRAINING] [${training.name}] Adding EXTREME burst bonus for $numSpiritGaugesReadyToExtremeBurst gauge(s): $bonus")
            }

            // 3. Trainings with Spirit Explosion Gauges ready to burst.
            if (numSpiritGaugesReadyToBurst > 0) {
                // We give a significant bonus for bursting, but not so much that it always overrides huge stat gains elsewhere. The optional energy penalty reflects the extra energy a
                // Special Training burst costs, scaled by the number of gauges involved (default 0, so behavior is unchanged unless the user tunes it).
                val burstBonus = config.scoring.unityBurstBaseBonus + (numSpiritGaugesReadyToBurst * (config.scoring.unityBurstPerGaugeBonus - config.scoring.unityBurstEnergyPenaltyPerGauge))
                score += burstBonus
                MessageLog.i(TAG, "[TRAINING] [${training.name}] Adding burst bonus for $numSpiritGaugesReadyToBurst gauge(s): $burstBonus")

                // Facility preference bonuses for bursting.
                when (training.name) {
                    StatName.SPEED -> {
                        score += 200.0
                    }

                    // Best for increased speed stat gains.
                    StatName.WIT -> {
                        score += 200.0
                    }

                    // Best for energy recovery and slightly increased speed stat gain.
                    StatName.STAMINA, StatName.POWER -> {
                        val currentStat = config.currentStats[training.name] ?: 0
                        val targetStat = config.statTargets[training.name] ?: 600
                        // Can be exploded if lacking stats.
                        if (currentStat < targetStat * 0.8) {
                            score += 150.0
                        }
                    }

                    StatName.GUTS -> {
                        // Guts is not ideal, but can be worth it if building up gauges to max them out for bursting.
                        if (numSpiritGaugesCanFill >= 2) {
                            score += 100.0 // Building up multiple gauges to allow for bursting.
                        } else {
                            score -= 50.0 // Not ideal without building up multiple gauges.
                        }
                    }
                }
            }

            // 4. Trainings that can fill Spirit Explosion Gauges (not at 100% yet).
            if (numSpiritGaugesCanFill > 0) {
                // Score increases with number of gauges that can be filled. Kept on the stat-efficiency scale so a strong stat turn still outranks pure gauge-filling.
                // Each gauge fills by 25% per training execution. The optional energy penalty (default 0) reflects the extra energy filling costs, scaled by the number of gauges involved.
                val fillBonus = config.scoring.unityFillBaseBonus + (numSpiritGaugesCanFill * (config.scoring.unityFillPerGaugeBonus - config.scoring.unityFillEnergyPenaltyPerGauge))
                score += fillBonus
                MessageLog.i(TAG, "[TRAINING] [${training.name}] Training can fill $numSpiritGaugesCanFill Spirit Explosion Gauge(s). Adding fill bonus: $fillBonus")

                // Early game: If gauges can be filled for deprioritized stat trainings, ignore stat prioritization.
                if (config.currentDate.year == DateYear.JUNIOR) {
                    score += config.scoring.juniorEarlyGameFlatBonus
                    MessageLog.i(TAG, "[TRAINING] [${training.name}] Early game bonus for gauge filling.")
                }
            }

            // 5. Relationship bars.
            if (training.relationshipBars.isNotEmpty()) {
                val relationshipScore = calculateRelationshipScore(config, training)
                val scaledRelationshipScore = relationshipScore * config.scoring.relationshipScale // Scaled to be a significant bonus but below bursting.
                score += scaledRelationshipScore
                MessageLog.i(TAG, "[TRAINING] [${training.name}] Adding relationship bonus: ${String.format("%.2f", scaledRelationshipScore)}.")
            }

            // Rainbow Training Bonus synergy.
            if (training.numRainbow > 0 && config.currentDate.year > DateYear.JUNIOR) {
                var rainbowBonusScore = 0.0
                for (i in 1 until training.numRainbow + 1) {
                    rainbowBonusScore += config.scoring.rainbowPerInstanceBase * config.scoring.rainbowPerInstanceDecay.pow(i)
                }
                if (rainbowBonusScore > 0) {
                    MessageLog.i(TAG, "[TRAINING] [${training.name}] Adding bonus score for ${training.numRainbow} rainbow trainings: $rainbowBonusScore")
                    score += rainbowBonusScore
                }
            }

            val scoreString: String = String.format("%.2f", score)
            MessageLog.v(TAG, "[TRAINING] [${training.name}] Training has a Unity Cup score of $scoreString.")
            return score
        }

        /** Adapter for the shared `levelBoostMultiplier`. Signature unchanged so existing call sites resolve. */
        fun levelBoostMultiplier(priorityRank: Int, trainingLevel: Int?, constants: TrainingScoringConstants = TrainingScoringConstants()): Double =
            sharedLevelBoostMultiplier(priorityRank, trainingLevel, constants)

        /** Adapter for the shared `calculateStatEfficiencyScore`. Converts the Android-rich config + training at the boundary. */
        fun calculateStatEfficiencyScore(config: TrainingConfig, training: TrainingOption): Double = sharedCalculateStatEfficiencyScore(config.toScoring(), training.toScoring())

        /** Adapter for the shared `calculateRelationshipScore`. */
        fun calculateRelationshipScore(config: TrainingConfig, training: TrainingOption): Double = sharedCalculateRelationshipScore(config.toScoring(), training.toScoring())

        /** Adapter for the shared `calculateMiscScore`. */
        fun calculateMiscScore(config: TrainingConfig, training: TrainingOption): Double = sharedCalculateMiscScore(config.toScoring(), training.toScoring())

        /** Adapter for the shared `calculateRawTrainingScore`. The shared function applies the full composition pipeline (stat efficiency + relationship + misc, rainbow + anticipatory multipliers). */
        fun calculateRawTrainingScore(config: TrainingConfig, training: TrainingOption): Double = sharedCalculateRawTrainingScore(config.toScoring(), training.toScoring())

        /** Adapter for the shared `rawTrainingScoreComponents`. Returns the per-factor decomposition whose `total` equals `calculateRawTrainingScore` for the same inputs. */
        fun rawTrainingScoreComponents(config: TrainingConfig, training: TrainingOption): RawScoreBreakdown = sharedRawTrainingScoreComponents(config.toScoring(), training.toScoring())

        /**
         * Resolve the default scoring mode from the campaign date. Pure so the mode selection can be unit-tested without a live [Game] / [Campaign].
         *
         * @param bIsPreDebut Whether the trainee is still pre-debut.
         * @param year The current in-game year.
         * @return The scoring mode the default campaign uses for this date.
         */
        fun defaultScoringModeFor(bIsPreDebut: Boolean, year: DateYear): TrainingScoringMode =
            if (bIsPreDebut || year == DateYear.JUNIOR) TrainingScoringMode.FRIENDSHIP else TrainingScoringMode.STAT_EFFICIENCY

        /**
         * Expected-value failure gate. A training is poor value when its total stat gain is worth less than the risk it carries - the community rule of thumb "don't train if the
         * total stat gain is less than `gainPerFailPercent` times the fail chance" (typically 2x). Only bites at or above `minFailureChance`, so low-risk trainings are never gated.
         * Source: https://docs.google.com/document/d/11X2P7pLuh-k9E7PhRiD20nDX22rNWtCpC1S4IMx_8pQ/edit?tab=t.chehxs4igdlt ("if the stats you gain are less than double the fail chance, don't do it").
         *
         * @param totalStatGain Sum of all stat gains from the training.
         * @param failureChance The training's failure chance percent.
         * @param gainPerFailPercent Required stat gain per percent of failure chance (e.g. 2.0).
         * @param minFailureChance Failure chance below which the gate never fires.
         * @return True when the training should be skipped as poor value for its risk.
         */
        fun failsExpectedValueGate(totalStatGain: Int, failureChance: Int, gainPerFailPercent: Double, minFailureChance: Int): Boolean =
            failureChance >= minFailureChance && totalStatGain < gainPerFailPercent * failureChance

        /**
         * The rejected training that `forceSelection` falls back to: the highest scored one whose failure chance was read. An unread one carries -1,
         * which the failure chance checks on a forced pick would take as safe.
         *
         * @param skippedScores Scores of the rejected trainings.
         * @returns The highest scored rejected training with a read failure chance, or null when there is none.
         */
        fun highestScoredReadableSkip(skippedScores: Map<TrainingOption, Double>): Map.Entry<TrainingOption, Double>? =
            skippedScores.entries.filter { it.key.failureChance >= 0 }.maxByOrNull { it.value }

        /**
         * Unity Cup burst exemption. An Extreme Spirit Burst is a guaranteed-success (0% fail) turn and the single best action, so it is never skipped for failure chance regardless
         * of the setting. Short of that, a training with a normal Spirit Explosion gauge ready to burst may be worth a higher failure chance than the base ceiling, so this raises
         * the ceiling to `burstMax` when a gauge is ready. No-op when no gauge is ready or when `burstMax` is below the base, keeping the default (0) a pure pass-through. Pure and
         * unit-testable.
         *
         * @param baseFailureChance The normal (or risky) failure-chance ceiling for this training.
         * @param readyToBurst The number of Spirit Explosion gauges ready to burst on this training.
         * @param burstMax The Unity Cup burst failure-chance ceiling from settings. 0 disables the exemption.
         * @param readyToExtremeBurst The number of Spirit Explosion gauges ready for an Extreme Spirit Burst on this training. When above 0, the ceiling is always 100.
         * @return The effective failure-chance ceiling to apply to this training.
         */
        fun burstExemptFailureChance(baseFailureChance: Int, readyToBurst: Int, burstMax: Int, readyToExtremeBurst: Int = 0): Int =
            if (readyToExtremeBurst > 0) {
                100
            } else if (readyToBurst > 0) {
                maxOf(baseFailureChance, burstMax)
            } else {
                baseFailureChance
            }

        /**
         * The failure-chance ceiling a single training must clear, before any Unity Cup burst exemption raises it further. Risky training raises the ceiling for any high-gain training.
         * The Wit exemption raises it for Wit alone, because Wit's failure chance decays far more slowly with energy than the other four (see `estimateFailureChanceFromEnergy`), so the
         * shared ceiling otherwise rejects Wit turns that are still worth taking over a rest. Risky training is checked first, so it wins when a Wit training qualifies for both. The Wit
         * branch takes the larger of the two ceilings so enabling it can never lower a ceiling the user already raised. Pure and unit-testable.
         *
         * @param maximumFailureChance The shared failure-chance ceiling from settings.
         * @param riskyExempt Whether risky training opted into this training.
         * @param riskyTrainingMaxFailureChance The risky-training ceiling from settings.
         * @param witExempt Whether the Wit exemption opted into this training.
         * @param witOverRestMaxFailureChance The Wit ceiling from settings.
         * @return The failure-chance ceiling to apply to this training.
         */
        fun baseFailureChanceFor(maximumFailureChance: Int, riskyExempt: Boolean, riskyTrainingMaxFailureChance: Int, witExempt: Boolean, witOverRestMaxFailureChance: Int): Int =
            when {
                riskyExempt -> riskyTrainingMaxFailureChance
                witExempt -> maxOf(maximumFailureChance, witOverRestMaxFailureChance)
                else -> maximumFailureChance
            }

        /**
         * Whether Riskier Training opts into this training, raising its failure ceiling for a high enough main stat gain. Pure so both the analysis gate and the selection log share one
         * definition instead of respelling the predicate.
         *
         * @param mainStatGain The training's projected gain for its own stat.
         * @param enableRiskyTraining Whether the user turned Riskier Training on.
         * @param riskyTrainingMinStatGain The main stat gain the training must reach to qualify.
         * @return True when this training gets the Riskier Training failure ceiling.
         */
        fun riskyExemptFromFailureChance(mainStatGain: Int, enableRiskyTraining: Boolean, riskyTrainingMinStatGain: Int): Boolean =
            enableRiskyTraining && mainStatGain >= riskyTrainingMinStatGain

        /**
         * Whether the Wit failure-ceiling exemption opts into this training. Wit only, and only when its own gain clears the minimum, so a low-value Wit turn is never worth the extra
         * risk the raised ceiling accepts. Pure and unit-testable.
         *
         * @param stat The training being gated.
         * @param mainStatGain The training's projected gain for its own stat.
         * @param enableWitOverRest Whether the user turned the exemption on.
         * @param witOverRestMinStatGain The main stat gain the Wit training must reach to qualify.
         * @return True when this training gets Wit's raised failure ceiling.
         */
        fun witExemptFromFailureChance(stat: StatName, mainStatGain: Int, enableWitOverRest: Boolean, witOverRestMinStatGain: Int): Boolean =
            enableWitOverRest && stat == StatName.WIT && mainStatGain >= witOverRestMinStatGain

        /** Skip reason for a training over its failure-chance ceiling. The raised-ceiling variants append a suffix, so match it as a prefix. */
        const val SKIP_HIGH_FAILURE_CHANCE = "high failure chance"

        /** How long to keep taking frames for a facility's failure bubble after switching to it, in milliseconds. */
        const val FAILURE_BUBBLE_WAIT_MS = 600L

        /** How long to wait after the failure label shows before reading it, in seconds. The label shows before its number renders. */
        const val FAILURE_BUBBLE_SETTLE_S = 0.2

        /** Skip reason for a training whose failure chance could not be read. */
        const val SKIP_UNREADABLE_FAILURE_CHANCE = "unreadable failure chance"

        /** Skip reason for a training whose total gain is poor value for its failure chance. */
        const val SKIP_POOR_VALUE_FOR_RISK = "poor value for risk"

        /** Skip reason for a lone low-value training dropped so a tired trainee recovers energy instead. */
        const val SKIP_LOW_VALUE_WHILE_TIRED = "low value while tired"

        /** Skip reason for a lone surviving Wit training dropped because every physical training was gated out by risk. */
        const val SKIP_WIT_BY_ELIMINATION = "wit by elimination (physical trainings too risky)"

        /** The four physical (non-Wit) trainings whose collective risk-gating indicates the trainee is too tired to train normally. */
        private val PHYSICAL_STATS = listOf(StatName.SPEED, StatName.STAMINA, StatName.POWER, StatName.GUTS)

        /** Energy at or above which a lone low-value training is always kept, because a rest from there recovers too little to beat even a small gain. */
        const val REST_OVER_LONE_TRAINING_MAX_ENERGY = 50

        /** Infers a likely actual energy level when 3+ physical failure readings strongly disagree with [currentEnergy]. */
        fun inferEnergyFromFailureChances(
            failureChances: List<Pair<StatName, Int>>,
            currentEnergy: Int,
            outlierTolerance: Int = 30,
        ): Int? {
            val physicalEntries = failureChances.filter { it.first != StatName.WIT }
            val elevatedPhysical =
                physicalEntries.filter { (name, chance) ->
                    chance - estimateFailureChanceFromEnergy(currentEnergy, name) > outlierTolerance
                }
            val energyLikelyMisread =
                elevatedPhysical.size >= 3 &&
                    elevatedPhysical.all { it.second < 95 } &&
                    (elevatedPhysical.maxOf { it.second } - elevatedPhysical.minOf { it.second }) <= 15
            if (!energyLikelyMisread) return null

            val bestEnergy =
                (0..100).minByOrNull { energy ->
                    elevatedPhysical.sumOf { (stat, chance) ->
                        val diff = chance - estimateFailureChanceFromEnergy(energy, stat)
                        diff * diff
                    }
                } ?: return null
            return if (bestEnergy < currentEnergy - 10) bestEnergy else null
        }

        /** Failure-chance ceiling allowed for a qualifying multi-rainbow Wit training. */
        const val WIT_RAINBOW_MAX_FAILURE_CHANCE = 15

        /** Minimum rainbow count required for a Wit training to bypass the normal failure-chance limit. */
        const val WIT_RAINBOW_MIN_COUNT = 2

        /** Minimum main stat gain required for a multi-rainbow Wit training to bypass the normal failure-chance limit. */
        const val WIT_RAINBOW_MIN_MAIN_GAIN = 40

        /** Whether a Wit training qualifies for the raised rainbow failure-chance ceiling. */
        fun witRainbowExemptFromFailureChance(statName: StatName, numRainbow: Int, mainStatGain: Int): Boolean =
            statName == StatName.WIT && numRainbow >= WIT_RAINBOW_MIN_COUNT && mainStatGain >= WIT_RAINBOW_MIN_MAIN_GAIN

        /** Physical failure-chance threshold (~10%) at or above which a safe rainbow Wit turn is preferred to recover energy instead of draining energy at risk. */
        const val WIT_PREFERRED_MIN_PHYSICAL_FAIL = 8

        /** Minimum Wit-to-picked score ratio required to swap from a ~10%-fail physical training to rainbow Wit. */
        const val WIT_PREFERRED_MIN_SCORE_RATIO = 0.35

        /**
         * Whether to preserve a read of `0%` failure chance instead of overwriting it upward in cross-validation.
         * Covers both Unity Cup bursts (guaranteed 0%) and any facility with support cards present (e.g. Nakayama Festa SSR Wit's
         * `[Trusting the Dice]` unique effect, which can drop any occupied facility's failure chance to 0%).
         * Low-value lone 0% turns are still dropped later by [restsOverLoneTraining].
         */
        fun shouldPreserveZeroFailureChance(failureChance: Int, hasSupport: Boolean, isBurstReady: Boolean): Boolean =
            isBurstReady || (failureChance == 0 && hasSupport)

        /**
         * When the top-scored training is a physical facility sitting around ~10%+ failure risk (non-multi-rainbow),
         * prefer a safe **rainbow** Wit turn (`numRainbow > 0`, `fail <= maxWitFail`) that recovers energy instead of
         * draining it, provided Wit is genuinely competitive in value. Raw non-rainbow Wit is never swapped in.
         */
        fun shouldPreferWitAtRiskThreshold(
            picked: TrainingOption,
            pickedScore: Double,
            wit: TrainingOption,
            witScore: Double,
            maxFailureChance: Int,
        ): Boolean {
            if (picked.name == StatName.WIT || wit.name != StatName.WIT) return false
            if (picked.failureChance < WIT_PREFERRED_MIN_PHYSICAL_FAIL) return false
            if (picked.numRainbow >= 2) return false
            if (wit.numRainbow <= 0) return false
            val maxWitFail = maxOf(maxFailureChance, 5)
            if (wit.failureChance < 0 || wit.failureChance > maxWitFail) return false
            return pickedScore <= 0.0 || witScore >= pickedScore * WIT_PREFERRED_MIN_SCORE_RATIO
        }

        /**
         * Whether to drop a surviving Wit training when all four physical trainings (Speed, Stamina, Power, Guts) were gated out by failure chance or poor value for risk,
         * OR when three of four physical trainings were gated out by risk and a single physical training survived alongside Wit (e.g. Nakayama Festa 0% proc on Guts or a lone
         * physical under threshold). Dropping Wit lets the bot either recover energy (when the lone physical is also weak and dropped by [restsOverLoneTraining]) or take a
         * genuinely strong 0% physical training instead of picking homeless Wit.
         *
         * Preserved when the Wit training qualifies as a multi-rainbow ([witRainbowExemptFromFailureChance] within [maxFailureChance]), when the user explicitly opted into
         * [witExempt] (Wit-over-rest setting meeting its minimum gain), when [trainWitDuringFinale] is on during the URA Finale, or on the scenario's last training turn where
         * recovering energy gives zero benefit. Pure and unit-testable.
         *
         * @param survivor The Wit training option being evaluated.
         * @param skippedReasonsByStat Map of skipped training stats to their skip reasons.
         * @param witExempt Whether `enableWitOverRest` explicitly opted into this Wit training.
         * @param trainWitDuringFinale Whether the `trainWitDuringFinale` setting is enabled.
         * @param isUraFinale Whether it is the URA Finale (where `trainWitDuringFinale` applies).
         * @param isLastTrainingTurn Whether it is the scenario's last training turn.
         * @param maxFailureChance Maximum failure chance allowed for a qualifying multi-rainbow Wit training.
         * @param survivingPhysicals Physical trainings that also survived filtering this turn.
         * @return True when the Wit training should be dropped.
         */
        fun restsOverWitByElimination(
            survivor: TrainingOption,
            skippedReasonsByStat: Map<StatName, String?>,
            witExempt: Boolean,
            trainWitDuringFinale: Boolean,
            isUraFinale: Boolean,
            isLastTrainingTurn: Boolean,
            maxFailureChance: Int = WIT_RAINBOW_MAX_FAILURE_CHANCE,
            survivingPhysicals: List<TrainingOption> = emptyList(),
        ): Boolean {
            if (survivor.name != StatName.WIT) return false
            if (witRainbowExemptFromFailureChance(survivor.name, survivor.numRainbow, survivor.mainStatGain) && survivor.failureChance <= maxFailureChance) return false
            if (witExempt || isLastTrainingTurn || (trainWitDuringFinale && isUraFinale)) return false
            val isRiskSkip = { reason: String? ->
                reason != null && (reason.startsWith(SKIP_HIGH_FAILURE_CHANCE) || reason == SKIP_POOR_VALUE_FOR_RISK)
            }
            val riskSkippedCount = PHYSICAL_STATS.count { stat -> isRiskSkip(skippedReasonsByStat[stat]) }
            if (riskSkippedCount == PHYSICAL_STATS.size) return true
            // When 3 of 4 physical trainings were gated out by risk and the 4th physical survived alongside Wit
            // (e.g. Nakayama Festa 0% proc on Guts or a lone physical under threshold), a non-exempt non-qualifying Wit
            // must still be dropped so it cannot steal the turn over resting or over a strong 0% physical training.
            val survivingPhysicalNames = survivingPhysicals.map { it.name }.toSet()
            val allPhysicalsAccountedFor =
                PHYSICAL_STATS.all { stat -> isRiskSkip(skippedReasonsByStat[stat]) || stat in survivingPhysicalNames }
            return riskSkippedCount >= 3 && survivingPhysicalNames.size == 1 && allPhysicalsAccountedFor
        }

        /**
         * Whether to drop the only training left this turn so the empty map backs out to energy recovery (the pal date or a rest). It fires only when every other analyzed training
         * was skipped for risk, which shows the trainee is tired, and the survivor carries nothing but a small main stat gain. Pure and unit-testable.
         *
         * @param survivor The one training that passed every filter this turn.
         * @param otherSkipReasons The skip reasons of the analyzed trainings that did not pass. Blacklisted and restricted trainings are never analyzed, so they are not here.
         * @param energy The trainee's current energy percentage.
         * @param isFinale Whether it is the Finale, whose forced-Wit handling owns these turns.
         * @param enabled Whether the user turned the rule on.
         * @param minStatGain The main stat gain at or above which the lone training is kept.
         * @return True when the lone training should be dropped in favor of recovering energy.
         */
        fun restsOverLoneTraining(survivor: TrainingOption, otherSkipReasons: List<String?>, energy: Int, isFinale: Boolean, enabled: Boolean, minStatGain: Int): Boolean {
            if (!enabled || isFinale || otherSkipReasons.isEmpty() || energy >= REST_OVER_LONE_TRAINING_MAX_ENERGY) return false
            if (!otherSkipReasons.all { it != null && (it.startsWith(SKIP_HIGH_FAILURE_CHANCE) || it == SKIP_POOR_VALUE_FOR_RISK || it == SKIP_WIT_BY_ELIMINATION) }) return false
            // A maxed (orange) bond builds nothing more, so only bars still growing count as support value.
            return survivor.relationshipBars.none { it.dominantColor != "orange" } &&
                survivor.numSkillHints == 0 &&
                survivor.numRainbow == 0 &&
                !survivor.isBurstReady &&
                survivor.mainStatGain < minStatGain
        }

        /**
         * The additive Unity Cup Extreme Spirit Burst score bonus for `count` supports ready to extreme-burst. Shared by the Junior/Classic Unity scorer and the Senior-year path so the
         * formula has a single home.
         *
         * @param scoring The active [TrainingScoringConstants].
         * @param count The number of supports ready for an Extreme Spirit Burst.
         * @return The additive extreme-burst bonus.
         */
        fun extremeBurstBonus(scoring: TrainingScoringConstants, count: Int): Double = scoring.unityExtremeBurstBaseBonus + (count * scoring.unityExtremeBurstPerGaugeBonus)

        /**
         * Whether a Spirit Explosion burst (normal or extreme) should be prioritized for `stat`. When the "top stats only after Junior" override is on, a burst is only allowed after
         * Junior Year on facilities whose stat is in the top 3 prioritized stats. Junior Year and the disabled default are always allowed. Pure and unit-testable.
         *
         * @param enabled Whether the "burst only top 3 stats after Junior" override is on.
         * @param year The current career year.
         * @param prioritization The ordered stat prioritization list (already empty-normalized to all stats).
         * @param stat The facility's stat being considered for a burst.
         * @return True if a burst may be prioritized for this stat, false if it should be treated as no burst.
         */
        fun burstAllowedForStat(enabled: Boolean, year: DateYear, prioritization: List<StatName>, stat: StatName): Boolean =
            !enabled || year == DateYear.JUNIOR || prioritization.take(3).contains(stat)

        /**
         * Config-shaped overload of [burstAllowedForStat] for the pure scorers, which already hold the whole [TrainingConfig]. The primitive overload stays for `processAnalysisResults`,
         * which works from instance state and has no config.
         *
         * @param config The active [TrainingConfig].
         * @param stat The facility's stat being considered for a burst.
         * @return True if a burst may be prioritized for this stat, false if it should be treated as no burst.
         */
        fun burstAllowedForStat(config: TrainingConfig, stat: StatName): Boolean =
            burstAllowedForStat(config.unityCupBurstTopStatsOnlyAfterJunior, config.currentDate.year, config.statPrioritization, stat)

        /**
         * Whether an available Extreme Spirit Burst should be prioritized. It must clear both Unity Cup gates: the "top 3 stats after Junior" override (already resolved into
         * `burstAllowed`) and the minimum projected main-stat gain. Primitive overload for `processAnalysisResults`, which works from instance state and has no config.
         *
         * @param burstAllowed Whether a burst is allowed on this facility's stat, from [burstAllowedForStat].
         * @param mainStatGain The training's projected gain in its own main stat.
         * @param minStatGain The Unity Cup extreme-burst minimum main stat gain from settings.
         * @return True if the extreme burst may be prioritized, false if it should be treated as absent.
         */
        fun extremeBurstAllowed(burstAllowed: Boolean, mainStatGain: Int, minStatGain: Int): Boolean = burstAllowed && mainStatGain >= minStatGain

        /**
         * Config-shaped overload of [extremeBurstAllowed] for the pure scorers, which already hold the whole [TrainingConfig]. Shared by the Junior/Classic Unity scorer and the
         * Senior-year path so the gate has a single home.
         *
         * @param config The active [TrainingConfig].
         * @param training The training option being considered.
         * @return True if the extreme burst may be prioritized, false if it should be treated as absent.
         */
        fun extremeBurstAllowed(config: TrainingConfig, training: TrainingOption): Boolean =
            extremeBurstAllowed(burstAllowedForStat(config, training.name), training.mainStatGain, config.unityCupExtremeBurstMinStatGain)

        /**
         * Whether an available normal Spirit Explosion burst has earned the raised failure-chance ceiling that feeds [burstExemptFailureChance]. It must clear the "top 3 stats after
         * Junior" override (already resolved into `burstAllowed`) and, when Risky Training is on, the Minimum Main Stat Gain Threshold. A training too weak to earn the risky ceiling
         * is too weak to earn the burst ceiling, so its burst is treated as absent. Inert when Risky Training is off, since the threshold is only meaningful alongside it.
         *
         * This gates the failure-chance ceiling only. The scorer does not consult it, and the expected-value gate deliberately does not either.
         *
         * @param burstAllowed Whether a burst is allowed on this facility's stat, from [burstAllowedForStat].
         * @param enableRiskyTraining Whether Risky Training is enabled.
         * @param mainStatGain The training's projected gain in its own main stat.
         * @param minStatGain The Minimum Main Stat Gain Threshold from settings.
         * @return True if the burst may raise this training's failure-chance ceiling.
         */
        fun burstFailureExemptionAllowed(burstAllowed: Boolean, enableRiskyTraining: Boolean, mainStatGain: Int, minStatGain: Int): Boolean =
            burstAllowed && (!enableRiskyTraining || mainStatGain >= minStatGain)

        /**
         * Why an available Extreme Spirit Burst was not prioritized. Only meaningful when [extremeBurstAllowed] returned false.
         *
         * @param config The active [TrainingConfig].
         * @param training The training option being considered.
         * @return The skip reason for the log.
         */
        fun extremeBurstSkipReason(config: TrainingConfig, training: TrainingOption): String =
            if (!burstAllowedForStat(config, training.name)) {
                "not a top 3 prioritized stat after Junior Year"
            } else {
                "main stat gain ${training.mainStatGain} is below the minimum ${config.unityCupExtremeBurstMinStatGain}"
            }

        /**
         * Key factors for the Friendship scoring mode. Mirrors `scoreFriendshipTraining`, which ranks purely by relationship-bar color.
         *
         * @param selected The selected training option.
         * @return The list of key-factor strings.
         */
        fun friendshipKeyFactors(selected: TrainingOption): List<String> {
            val factors = mutableListOf<String>()
            val blueCount = selected.relationshipBars.count { it.dominantColor == "blue" }
            val greenCount = selected.relationshipBars.count { it.dominantColor == "green" }
            if (blueCount > 0 || greenCount > 0) {
                factors.add("Has $blueCount blue and $greenCount green relationship bar(s) to build.")
            }
            return factors
        }

        /**
         * Key factors for the Stat Efficiency scoring mode. Each factor mirrors a term the shared `calculateRawTrainingScore` actually applies, so the
         * anticipatory factor uses the exact `anticipatoryMinFillPercent` threshold and year/rainbow gates rather than a divergent hardcoded threshold.
         *
         * @param config The current training configuration.
         * @param selected The selected training option.
         * @return The list of key-factor strings.
         */
        fun statEfficiencyKeyFactors(config: TrainingConfig, selected: TrainingOption): List<String> {
            val factors = mutableListOf<String>()
            if (selected.numRainbow > 0) {
                factors.add("Rainbow training detected (multiplier applied).")
            }
            // Mirror the exact anticipatory predicate from calculateRawTrainingScore so the explanation never claims a multiplier the scorer did not apply.
            if (config.enablePrioritizeNearMaxFriendship && selected.numRainbow == 0 && config.currentDate.year > DateYear.JUNIOR) {
                val threshold = config.scoring.anticipatoryMinFillPercent
                val nearMaxCount = selected.relationshipBars.count { (it.dominantColor == "green" || it.dominantColor == "blue") && it.fillPercent > threshold }
                if (nearMaxCount > 0) {
                    factors.add("$nearMaxCount friendship bar(s) above ${threshold.toInt()}% fill (anticipatory rainbow multiplier applied).")
                }
            }
            val mainGain = selected.statGains[selected.name] ?: 0
            val currentVal = config.currentStats[selected.name] ?: 0
            val targetVal = config.statTargets[selected.name] ?: 600
            val completion = if (targetVal > 0) (currentVal.toDouble() / targetVal * 100.0) else 100.0
            val behindTargetCalloutPercent = 70.0 // Target-completion % below which the explanation flags a stat as behind. Log-only, not a scoring input.
            if (completion < behindTargetCalloutPercent) {
                factors.add("${selected.name} stat is at ${String.format("%.0f", completion)}% of target (below ${behindTargetCalloutPercent.toInt()}%, higher priority).")
            }
            val mainThreshold = config.scoring.mainStatThresholds[selected.name] ?: error("No mainStatThresholds entry for ${selected.name}")
            if (mainGain >= mainThreshold && selected.numRainbow == 0) {
                factors.add("Main stat gain $mainGain >= threshold $mainThreshold: ${config.scoring.mainStatBonusMagnitude}x main-stat bonus applied.")
            }
            val secondaryGainCalloutThreshold = 20 // Secondary-stat gain at or above which the explanation calls it out. Log-only, not a scoring input.
            for ((statName, gain) in selected.statGains) {
                if (statName != selected.name && gain >= secondaryGainCalloutThreshold) {
                    factors.add("High secondary $statName gain of $gain (>= $secondaryGainCalloutThreshold).")
                }
            }
            return factors
        }

        /**
         * Key factors for the Unity Cup scoring mode. Mirrors `scoreUnityCupTraining`'s spirit-gauge priority (burst outranks fill) and never references the
         * anticipatory / rainbow multiplier, which the Unity Cup scorer does not apply.
         *
         * @param selected The selected training option.
         * @return The list of key-factor strings.
         */
        fun unityCupKeyFactors(selected: TrainingOption): List<String> {
            val readyToExtremeBurst = selected.extras["spiritGaugesReadyToExtremeBurst"] as? Int ?: 0
            val readyToBurst = selected.extras["spiritGaugesReadyToBurst"] as? Int ?: 0
            val canFill = selected.extras["spiritGaugesCanFill"] as? Int ?: 0
            return when {
                readyToExtremeBurst > 0 -> listOf("Has $readyToExtremeBurst support(s) ready for an Extreme Spirit Burst (highest priority).")
                readyToBurst > 0 -> listOf("Has $readyToBurst Spirit Gauge(s) ready to burst (high priority).")
                canFill > 0 -> listOf("Can fill $canFill Spirit Gauge(s).")
                else -> emptyList()
            }
        }

        /**
         * Key factors for the Trackblazer irregular-training evaluation, which reuses the standard scorer behind a minimum main-stat-gain filter.
         *
         * @param selected The selected training option.
         * @param minIrregularGain The minimum main-stat gain that qualifies a training for irregular evaluation.
         * @return The list of key-factor strings.
         */
        fun trackblazerIrregularKeyFactors(selected: TrainingOption, minIrregularGain: Int): List<String> {
            val factors = mutableListOf<String>()
            val mainGain = selected.statGains[selected.name] ?: 0
            if (mainGain >= minIrregularGain) {
                factors.add("Met irregular training main stat gain threshold ($mainGain >= $minIrregularGain).")
            }
            if (selected.numRainbow > 0) {
                factors.add("Rainbow training detected (multiplier applied).")
            }
            return factors
        }

        /**
         * A cross-mode key factor for when WIT was the only training that survived the failure-chance gate. At low energy every stat except WIT tends to fail, so WIT gets chosen by
         * elimination rather than merit. Surfacing this explains a low-value WIT pick and flags that the trainee is running low on energy.
         *
         * @param selected The selected training stat.
         * @param passedStats The stats whose trainings passed the failure-chance gate.
         * @param anySkipped Whether any training was skipped by the failure-chance gate.
         * @param energy The trainee's current energy percentage.
         * @return The WIT-only factor string, or null when WIT was not the sole survivor.
         */
        fun witOnlyKeyFactor(selected: StatName, passedStats: Set<StatName>, anySkipped: Boolean, energy: Int): String? =
            if (selected == StatName.WIT && anySkipped && passedStats == setOf(StatName.WIT)) {
                "Only WIT passed the failure-chance gate at $energy% energy (picked by elimination, not merit)."
            } else {
                null
            }

        /**
         * Format the selection ranking line for the explanation log. Training scores live on an internal, mode-specific scale that is not comparable across
         * modes, so this reports the absolute scores plus a ratio and the mode label rather than an unlabeled "N points" difference that reads as meaningful.
         *
         * @param selectedName The selected training stat.
         * @param selectedScore The selected training's score.
         * @param runnerUpName The runner-up training stat.
         * @param runnerUpScore The runner-up training's score.
         * @param modeLabel The scoring mode label.
         * @param numExcluded The number of trainings excluded from the ranking (skipped before scoring).
         * @return The formatted ranking line.
         */
        fun formatSelectionRankingLine(selectedName: StatName, selectedScore: Double, runnerUpName: StatName, runnerUpScore: Double, modeLabel: String, numExcluded: Int): String {
            val ratioNote = if (runnerUpScore > 0.0) ", ${String.format("%.2f", selectedScore / runnerUpScore)}x higher" else ""
            val excludedNote = if (numExcluded > 0) " ($numExcluded training(s) excluded from ranking: skipped)" else ""
            return "Selected $selectedName (score ${String.format(
                "%.2f",
                selectedScore,
            )}) over runner-up $runnerUpName (score ${String.format("%.2f", runnerUpScore)})$ratioNote [mode: $modeLabel]$excludedNote"
        }

        /**
         * Format a compact, greppable decision-trace line: the scoring mode, the selection, and every candidate's final score highest-first. This gives a reader (or a log tool)
         * the full ranking behind a pick in one line, which is the machine-readable answer to "why was this training chosen?".
         *
         * @param modeLabel The scoring mode label.
         * @param selectedName The selected training stat, or null if none was selected.
         * @param scores Map of each candidate training stat to its final score.
         * @return The formatted decision-trace line.
         */
        fun formatDecisionTrace(modeLabel: String, selectedName: StatName?, scores: Map<StatName, Double>): String {
            val ranked = scores.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key}=${String.format("%.2f", it.value)}" }
            return "Decision trace | mode=$modeLabel | selected=${selectedName ?: "none"} | scores: $ranked"
        }

        /**
         * Format the per-factor breakdown of a stat-efficiency raw score: each weighted component and the multipliers that were applied, ending in the total. Only meaningful for
         * the stat-efficiency composition (the mode whose score is built by [rawTrainingScoreComponents]).
         *
         * @param name The training stat this breakdown is for.
         * @param breakdown The per-factor decomposition from [rawTrainingScoreComponents].
         * @return The formatted breakdown line.
         */
        fun formatScoreBreakdown(name: StatName, breakdown: RawScoreBreakdown): String =
            "Breakdown [$name]: statEff=${String.format("%.2f", breakdown.statScoreWeighted)}, rel=${String.format("%.2f", breakdown.relationshipScoreWeighted)}, " +
                "misc=${String.format("%.2f", breakdown.miscScoreWeighted)}, xRainbow=${String.format("%.2f", breakdown.rainbowMultiplier)}, " +
                "xAnticip=${String.format("%.2f", breakdown.anticipatoryMultiplier)} => ${String.format("%.2f", breakdown.total)}"
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Debug Tests

    /**
     * Start a single training OCR test for debugging.
     *
     * This method performs OCR on a single training screen and prints the results to the log.
     */
    fun startSingleTrainingOCRTest() {
        MessageLog.v(TAG, "[TEST] Starting Single Training OCR Test.")

        // Detect which training is currently selected on screen.
        val trainingName =
            when {
                IconTrainingHeaderSpeed.check(game.imageUtils) -> {
                    StatName.SPEED
                }

                IconTrainingHeaderStamina.check(game.imageUtils) -> {
                    StatName.STAMINA
                }

                IconTrainingHeaderPower.check(game.imageUtils) -> {
                    StatName.POWER
                }

                IconTrainingHeaderGuts.check(game.imageUtils) -> {
                    StatName.GUTS
                }

                IconTrainingHeaderWit.check(game.imageUtils) -> {
                    StatName.WIT
                }

                else -> {
                    MessageLog.e(TAG, "[ERROR] startSingleTrainingOCRTest:: Could not detect which training is currently selected on screen. Aborting test.")
                    return
                }
            }

        // Pass "test" so the analyzer does not skip the training on failure-chance / minimum-gain thresholds - this is a debug read.
        analyzeTrainings(mapOf("singleTraining" to true, "test" to true))
        val result = trainingMap[trainingName]
        if (result != null) {
            MessageLog.i(TAG, "[TEST] Single Training OCR Result:\n${formatTrainingMatrix(listOf(trainingName to result))}")
        } else {
            MessageLog.e(TAG, "[ERROR] startSingleTrainingOCRTest:: OCR failed for $trainingName.")
        }
    }

    /**
     * Three-letter column heading for a stat in the training OCR matrix.
     *
     * @param stat The stat.
     * @return The stat's short heading.
     */
    private fun statAbbrev(stat: StatName): String =
        when (stat) {
            StatName.SPEED -> "Spd"
            StatName.STAMINA -> "Sta"
            StatName.POWER -> "Pow"
            StatName.GUTS -> "Gut"
            StatName.WIT -> "Wit"
        }

    /**
     * Render analyzed trainings as a fixed-width matrix for the OCR debug tests: one row per facility, one right-aligned column
     * per stat gain, then the failure chance, skill-hint, and rainbow counts. A null option prints "-" across its row.
     *
     * @param options The analyzed trainings keyed by facility, in print order.
     * @return The header row followed by one indented row per facility, newline-separated.
     */
    private fun formatTrainingMatrix(options: List<Pair<StatName, TrainingOption?>>): String {
        val header =
            buildString {
                append("  ").append("Facility".padEnd(9))
                StatName.entries.forEach { append(statAbbrev(it).padStart(6)) }
                append("Fail".padStart(7)).append("Hints".padStart(7)).append("Rainbow".padStart(9))
            }
        val rows =
            options.map { (stat, option) ->
                buildString {
                    append("  ").append(stat.name.padEnd(9))
                    StatName.entries.forEach { s -> append((option?.let { (it.statGains[s] ?: 0).toString() } ?: "-").padStart(6)) }
                    append((option?.let { "${it.failureChance}%" } ?: "-").padStart(7))
                    append((option?.numSkillHints?.toString() ?: "-").padStart(7))
                    append((option?.numRainbow?.toString() ?: "-").padStart(9))
                }
            }
        return (listOf(header) + rows).joinToString("\n")
    }

    /**
     * Start a comprehensive training OCR test for debugging.
     *
     * This method performs OCR on all available training screens and prints the results to the log.
     */
    fun startComprehensiveTrainingOCRTest() {
        MessageLog.v(TAG, "[TEST] Starting Comprehensive Training OCR Test.")

        // Pass "test" so the analyzer keeps every training in the map regardless of skip thresholds - this is a debug read.
        analyzeTrainings(mapOf("test" to true))
        val matrix = formatTrainingMatrix(StatName.entries.map { it to trainingMap[it] })
        MessageLog.i(TAG, "[TEST] Comprehensive Training OCR Results:\n$matrix")
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////

    /**
     * Taps a facility button that is not the selected one, reusing the spot it was last found at. Only call this for a facility that is not on screen,
     * since that is the state the spot was saved in.
     *
     * @param statName The facility to tap.
     * @return True if the button was tapped.
     */
    private fun tapUnselectedTrainingButton(statName: StatName): Boolean {
        val button: ComponentInterface = trainingButtons[statName]!!
        val location: Point = unselectedButtonLocations[statName] ?: button.find(game.imageUtils).first?.also { unselectedButtonLocations[statName] = it } ?: return false
        button.tap(location.x, location.y, button.template.path)
        return true
    }

    /**
     * Whether another facility's header shows, which proves `statName` is not selected and a tap on its button cannot start it.
     *
     * @param statName The facility about to be tapped.
     * @return True if one of the other four headers matches the current screen.
     */
    private fun otherHeaderShown(statName: StatName): Boolean {
        val bitmap = game.imageUtils.getSourceBitmap()
        return iconTrainingHeaders.any { (stat, header) -> stat != statName && header.check(game.imageUtils, sourceBitmap = bitmap) }
    }

    /**
     * Switches the Training screen to a facility that is not selected, checking its header after each tap. A tap needs another facility's header
     * on screen first, since a tap on the selected facility trains it.
     *
     * @param statName The facility to switch to.
     * @param knownElsewhere Whether the caller just confirmed another facility's header, which spares the first check.
     * @return True once the facility's header shows.
     */
    private fun switchToFacility(statName: StatName, knownElsewhere: Boolean = false): Boolean {
        val header: ComponentInterface = iconTrainingHeaders[statName]!!
        var confirmed = knownElsewhere
        // A miss means the tap at the saved spot did not land, so the next tap matches the button again.
        if (
            switchTrainingTab(
                { tapUnselectedTrainingButton(statName) },
                { header.check(game.imageUtils) },
                { game.wait(0.2, skipWaitingForLoading = true) },
                elsewhere = {
                    // The caller's confirmation covers the first tap only. Later taps need a fresh look.
                    if (confirmed) {
                        confirmed = false
                        true
                    } else {
                        otherHeaderShown(statName)
                    }
                },
                onMiss = { unselectedButtonLocations.remove(statName) },
            )
        ) {
            return true
        }
        MessageLog.w(TAG, "[WARN] switchToFacility:: Failed to go to $statName on training screen after $TAB_SWITCH_ATTEMPTS attempts.")
        return false
    }

    /**
     * Where a facility's failure bubble can show: the column above its button, in the bottom half. On a switch, the old facility's bubble fades out
     * above its own button while the header already shows the new one. Searching only this column keeps that fading bubble from being read.
     *
     * @param statName The facility whose bubble to look for.
     * @return The search region, or the whole bottom half while the button's spot is not known yet.
     */
    private fun failureBubbleRegion(statName: StatName): IntArray {
        val bottomHalf = game.imageUtils.regionBottomHalf
        val buttonX = unselectedButtonLocations[statName]?.x?.toInt() ?: return bottomHalf
        val columnWidth = game.imageUtils.displayWidth / StatName.entries.size
        val left = (buttonX - columnWidth / 2).coerceIn(0, game.imageUtils.displayWidth - columnWidth)
        return intArrayOf(left, bottomHalf[1], columnWidth, bottomHalf[3])
    }

    /**
     * Finds the failure chance bubble of the selected facility. The bubble fades in after the facility header shows, so a frame taken right after the
     * switch can miss it. Fresh frames are taken until the bubble shows or [FAILURE_BUBBLE_WAIT_MS] passes. The label shows before its number renders,
     * so once it is found a fresh frame is taken after [FAILURE_BUBBLE_SETTLE_S].
     *
     * @param firstFrame The frame taken right after the switch.
     * @param statName The selected facility. Only the column above its button is searched, see [failureBubbleRegion].
     * @param settleS How long to let the number render once the label shows.
     * @return The settled frame with the bubble's label location, or the last frame taken with null if the bubble never showed.
     */
    private fun waitForFailureBubble(firstFrame: Bitmap, statName: StatName, settleS: Double = FAILURE_BUBBLE_SETTLE_S): Pair<Bitmap, Point?> {
        val region = failureBubbleRegion(statName)
        var frame = firstFrame
        var location = LabelTrainingFailureChance.findImageWithBitmap(game.imageUtils, frame, region)
        val deadline = System.currentTimeMillis() + FAILURE_BUBBLE_WAIT_MS
        while (location == null && System.currentTimeMillis() < deadline) {
            game.wait(0.1, skipWaitingForLoading = true)
            frame = game.imageUtils.getSourceBitmap()
            location = LabelTrainingFailureChance.findImageWithBitmap(game.imageUtils, frame, region)
        }
        if (location != null) {
            game.wait(settleS, skipWaitingForLoading = true)
            frame = game.imageUtils.getSourceBitmap()
            // A label found mid-slide sits up to ~20 px off its resting place, which crops the number in half.
            location = LabelTrainingFailureChance.findImageWithBitmap(game.imageUtils, frame, region) ?: location
        }
        return Pair(frame, location)
    }

    /**
     * Reads the selected facility's failure chance from its own bubble. Only the facility's column is searched, so a bubble still fading out
     * over the previous facility is never read. The bubble is waited for once, and each retry takes a fresh frame.
     *
     * @param statName The selected facility.
     * @param tries The number of frames to try.
     * @param settleS How long to let the number render once the label shows.
     * @param requirePercent True to count a read with no "%" sign as a failed try.
     * @return The failure chance, or -1 if no try gave a valid read.
     */
    private fun readFailureChance(statName: StatName, tries: Int, settleS: Double = FAILURE_BUBBLE_SETTLE_S, requirePercent: Boolean = false): Int {
        var (frame, location) = waitForFailureBubble(game.imageUtils.getSourceBitmap(), statName, settleS)
        for (attempt in 1..tries) {
            if (attempt > 1) {
                frame = game.imageUtils.getSourceBitmap()
                location = LabelTrainingFailureChance.findImageWithBitmap(game.imageUtils, frame, failureBubbleRegion(statName))
            }
            val value = location?.let { game.imageUtils.findTrainingFailureChance(frame, it, requirePercent) } ?: -1
            if (value != -1) return value
            MessageLog.w(TAG, "[WARN] readFailureChance:: No valid $statName failure chance read (attempt $attempt of $tries).")
        }
        return -1
    }

    /**
     * Analyze all available training options to determine their stat gains, relationship progress, and other details.
     *
     * @param args A map containing optional parameters:
     *             - "test" (Boolean): Whether to force high failure chance trainings through for testing purposes.
     *             - "singleTraining" (Boolean): Whether to analyze only the currently displayed training on the screen.
     *             - "ignoreFailureChance" (Boolean): Whether to bypass the failure chance threshold check.
     *             - "isIrregularEvaluation" (Boolean): Whether this analysis is for an irregular training evaluation.
     *             - "minStatGainForCharm" (Int): Minimum stat gain to allow training with Good-Luck Charm (default 30).
     *             - "irregularTrainingMinStatGain" (Int): Minimum stat gain for irregular training evaluation (default 30).
     */
    fun analyzeTrainings(args: Map<String, Any?> = emptyMap()) {
        needsEnergyRecovery = false
        hintTrainingExecuted = null
        val test = args["test"] as? Boolean ?: false
        val singleTraining = args["singleTraining"] as? Boolean ?: false
        val ignoreFailureChance = args["ignoreFailureChance"] as? Boolean ?: false

        // Skip training analysis entirely when energy is depleted and no charm is available to offset the failure chance.
        if (!test && !ignoreFailureChance && !campaign.checkFinals() && campaign.trainee.energy <= 0) {
            MessageLog.i(TAG, "[TRAINING] Skipping training analysis as energy is ${campaign.trainee.energy}% with no Good-Luck Charm to offset failure chance.")
            needsEnergyRecovery = true
            trainingMap.clear()
            skippedTrainingMap.clear()
            return
        }

        if (test) {
            MessageLog.v(TAG, "\n[TRAINING] Now starting process to analyze all 5 Trainings for Testing.")
        } else if (singleTraining) {
            MessageLog.v(TAG, "\n[TRAINING] Now starting process to analyze the training on screen.")
        } else if (cachedAnalysisResults != null && cachedAnalysisTurn == campaign.date.day) {
            MessageLog.i(TAG, "[TRAINING] Using cached training analysis results for this turn.")
            processAnalysisResults(cachedAnalysisResults!!, ignoreFailureChance, test, args)
            return
        } else {
            MessageLog.v(TAG, "\n[TRAINING] Now starting process to analyze all 5 Trainings.")
            // Clear stale results before a fresh scan so any early abort never leaks the prior turn's map.
            trainingMap.clear()
            skippedTrainingMap.clear()
        }

        /**
         * Detects the current active (selected) stat in the training screen.
         *
         * @param timeoutMs The max time (in milliseconds) for the operation to run before it times out.
         * @return On success, the [StatName] of the active stat. On error or timeout, null is returned.
         */
        fun getActiveStat(timeoutMs: Int = 5000): StatName? {
            val startTime = System.currentTimeMillis()
            while (System.currentTimeMillis() - startTime < timeoutMs) {
                val bitmap: Bitmap = game.imageUtils.getSourceBitmap()

                // Using threads here is slower only if the active tab is Speed.
                // Stamina was about even, then each stat after that using threads gained an additional 100ms improvement.
                val waitLatch = CountDownLatch(5)
                val matchFound = AtomicBoolean(false)
                val matchMap = ConcurrentHashMap<StatName, Boolean>()
                for ((statName, header) in iconTrainingHeaders) {
                    Thread {
                        try {
                            if (!BotService.isRunning) {
                                return@Thread
                            }

                            // Exit thread early if we already found a match.
                            if (matchFound.get()) {
                                return@Thread
                            }
                            // Return immediately if we get a match.
                            val bIsFound = header.check(game.imageUtils, sourceBitmap = bitmap)
                            matchMap[statName] = bIsFound
                            if (bIsFound) {
                                matchFound.set(true)
                                return@Thread
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "[ERROR] getActiveStat:: Error detecting stat header $statName: ${e.stackTraceToString()}")
                            matchMap[statName] = false
                        } finally {
                            waitLatch.countDown()
                        }
                    }.apply { isDaemon = true }.start()
                }

                // Collect our threads.
                try {
                    waitLatch.await(5, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    MessageLog.e(TAG, "[ERROR] getActiveStat:: Stat header detection threads timed out.")
                }

                // If we got a match, then return it. Otherwise, continue the loop.
                val match = matchMap.entries.firstOrNull { it.value }
                if (match != null) {
                    return match.key
                }
            }

            MessageLog.w(TAG, "[WARN] getActiveStat:: Timed out while trying to detect the active stat.")
            return null
        }

        /**
         * Navigates to the specified training stat page in the training screen.
         *
         * @param statName The stat to switch to.
         * @param timeoutMs The max time (in milliseconds) for the operation to run before it times out.
         * @param selectedStat The stat whose header was last confirmed on screen, or null if unknown. A known stat skips the early header check.
         * @return Whether we successfully navigated to the specified training page.
         */
        fun goToStat(statName: StatName, timeoutMs: Int = 5000, selectedStat: StatName? = null): Boolean {
            val startTime = System.currentTimeMillis()

            // KeyError indicates programmer error.
            val header: ComponentInterface = iconTrainingHeaders[statName]!!
            val button: ComponentInterface = trainingButtons[statName]!!

            // Fast early check if we're already at the stat.
            // Helps to do this before calling getActiveStat so we can save time.
            if (selectedStat == statName || (selectedStat == null && header.check(game.imageUtils))) {
                return true
            }

            // If this option isn't enabled, then we just do a fast lazy validation.
            if (!enableTrainingAnalysisValidation) {
                return switchToFacility(statName, knownElsewhere = selectedStat != null)
            }

            // Perform full validation.

            // Give getActiveStat a dedicated sub-budget so it cannot consume the entire
            // timeout before the click and header poll have a chance to run.
            // Reserve at least POST_CLICK_BUDGET_MS for the header detection loop after clicking.
            val postClickBudgetMs = 3000
            val activeStatBudgetMs = (timeoutMs - postClickBudgetMs).coerceAtLeast(1000)

            val activeStat: StatName? = getActiveStat(activeStatBudgetMs)
            if (activeStat == null) {
                MessageLog.w(TAG, "[WARN] goToStat:: getActiveStat returned null.")
                return false
            }

            // If we're already at the stat, return early.
            // Otherwise, we may accidentally click the button to train the stat.
            if (activeStat == statName) {
                return true
            }

            // Now click on the desired stat button. Its spot is kept so the failure chance read only searches this facility's column.
            button.find(game.imageUtils).first?.let { location ->
                unselectedButtonLocations[statName] = location
                button.tap(location.x, location.y, button.template.path)
            }

            // Small delay to allow the stats to appear before checking to avoid accidental skips
            game.wait(0.1, skipWaitingForLoading = true)

            // Poll for the header using whatever budget remains, with a guaranteed
            // minimum of postClickBudgetMs regardless of how long getActiveStat took.

            val postClickDeadline = System.currentTimeMillis() + postClickBudgetMs
            do {
                if (header.check(game.imageUtils)) {
                    return true
                }
            } while (System.currentTimeMillis() < postClickDeadline)

            MessageLog.w(TAG, "[WARN] goToStat:: Timed out while waiting for $statName training header.")
            return false
        }

        /**
         * Recover from a failed first failure-chance detection by backing out to the Main screen and re-entering the Training screen, then retry once.
         *
         * @return The retried failure chance, or -1 if recovery or retry failed.
         */
        fun recoverAndRetryFailureChance(): Int {
            // Back out to the Main screen.
            ButtonBack.click(game.imageUtils)
            game.wait(1.0)
            if (!campaign.checkMainScreen()) {
                MessageLog.w(TAG, "[WARN] recoverAndRetryFailureChance:: Could not confirm Main screen after backing out. Aborting recovery.")
                return -1
            }

            // Re-enter the Training screen.
            if (!ButtonTraining.click(game.imageUtils)) {
                MessageLog.w(TAG, "[WARN] recoverAndRetryFailureChance:: Could not click Training button to re-enter Training screen.")
                return -1
            }
            game.wait(0.5)

            // Re-establish SPEED as the active stat.
            if (!goToStat(StatName.SPEED)) {
                MessageLog.w(TAG, "[WARN] recoverAndRetryFailureChance:: goToStat(SPEED) failed after re-entering Training screen.")
                return -1
            }

            val retried = readFailureChance(StatName.SPEED, tries = 3)
            if (retried == -1) {
                MessageLog.w(TAG, "[WARN] recoverAndRetryFailureChance:: Retry of findTrainingFailureChance still returned -1.")
            } else {
                MessageLog.i(TAG, "[TRAINING] Recovery succeeded. Failure chance detected on retry: $retried%.")
            }
            return retried
        }

        // If not doing single training and speed training isn't active, make it active.
        if (!singleTraining && !goToStat(StatName.SPEED)) {
            MessageLog.w(TAG, "[WARN] analyzeTrainings:: Skipping training due to not being able to confirm whether the bot is at the training screen.")
            return
        }

        // List to store all training analysis results for parallel processing.
        val analysisResults = mutableListOf<TrainingAnalysisResult>()

        // The training level only feeds the Year 2+ Stat Efficiency boost, and Summer puts every facility at Lvl 5, so it is skipped before Year 2 and in Summer.
        val readLevels = enableTrainingLevelWeighting && !campaign.date.bIsPreDebut && campaign.date.year != DateYear.JUNIOR && !campaign.date.isSummer()
        val levelAnchor: Point? = if (readLevels) cachedEnergyLocation ?: LabelEnergy.find(game.imageUtils).first?.also { cachedEnergyLocation = it } else null
        if (readLevels && levelAnchor == null) {
            MessageLog.w(TAG, "[WARN] analyzeTrainings:: Failed to locate Energy label anchor for training level OCR. Falling back to no level boost.")
        }

        // Read Speed's failure chance and level with one OCR call. The Speed step below reuses this read instead of reading the same panel again.
        var speedRead: TrainingPanelRead? = null
        if (!singleTraining) {
            game.waitForLoading()
            val (speedBitmap, failureAnchor) = waitForFailureBubble(game.imageUtils.getSourceBitmap(), StatName.SPEED)
            if (failureAnchor != null) {
                speedRead = game.imageUtils.readTrainingFailureAndLevel(speedBitmap, failureAnchor, levelAnchor).takeIf { it.failureChance != -1 }
            }
        }
        var failureChance = speedRead?.failureChance ?: readFailureChance(StatName.SPEED, tries = 3)
        if (failureChance == -1 && !singleTraining) {
            MessageLog.w(
                TAG,
                "[WARN] analyzeTrainings:: First failure chance detection failed all attempts. Attempting recovery by backing out to the Main screen and re-entering the Training screen.",
            )
            failureChance = recoverAndRetryFailureChance()
        }
        if (failureChance == -1) {
            MessageLog.w(TAG, "[WARN] analyzeTrainings:: Skipping training due to not being able to confirm whether or not the bot is at the Training screen.")
            return
        }
        // The whole-turn train/rest decision is made from the full analysis below, not from this single Speed probe. Speed is the
        // first facility shown, but the code models Wit as the safest (normalizeFailureChances excludes it), so a high Speed reading
        // does not mean every facility is too risky. Analyze all five and let handleTraining rest only when trainingMap ends up empty
        // (every facility filtered out). The Speed reading above still seeds the per-facility OCR-misread fallback.
        if (!test) {
            MessageLog.i(TAG, "[TRAINING] Initial Speed failure chance $failureChance%. Analyzing all 5 trainings...")
        }

        // Early skill hint detection: If prioritization is enabled, scan for skill hints before analyzing trainings.
        // This ensures skill hints are detected even if some trainings are blacklisted, unless the scenario makes hints obey the blacklist.
        if (!test && enablePrioritizeSkillHints && !skipSkillHintPriority()) {
            val isFinals = campaign.checkFinals()
            MessageLog.v(TAG, "[TRAINING] Skill hint prioritization is enabled. Scanning for skill hints before training analysis...")
            val hintSourceBitmap = game.imageUtils.getSourceBitmap()
            val skillHintLocations: ArrayList<Point> = IconStatSkillHint.findAll(game.imageUtils, sourceBitmap = hintSourceBitmap, region = game.imageUtils.regionBottomHalf)
            if (skillHintLocations.isNotEmpty()) {
                // Map each hint icon to the nearest training button to learn which stat it belongs to.
                val buttonLocations: List<Pair<StatName, Point>> =
                    trainingButtons.entries.mapNotNull { (statName, button) ->
                        button.findImageWithBitmap(game.imageUtils, hintSourceBitmap, region = game.imageUtils.regionBottomHalf)?.let { statName to it }
                    }
                val hintStats: List<StatName?> =
                    skillHintLocations.map { hint ->
                        buttonLocations
                            .minByOrNull { (_, button) ->
                                val dx = button.x - hint.x
                                val dy = button.y - hint.y
                                dx * dx + dy * dy
                            }?.first
                    }
                val hintIndex: Int? = firstUsableHint(hintStats, if (skillHintsObeyBlacklist()) effectiveBlacklist() else emptyList())
                val hintStat: StatName? = hintIndex?.let { hintStats[it] }

                if (hintIndex == null) {
                    MessageLog.i(TAG, "[TRAINING] Every skill hint is on a blacklisted training. Proceeding with normal training analysis.")
                } else if (hintStat == null) {
                    MessageLog.w(
                        TAG,
                        "[WARN] analyzeTrainings:: Found ${skillHintLocations.size} skill hint(s) but could not map any to a training button. Falling back to normal training analysis.",
                    )
                } else if (!goToStat(hintStat)) {
                    MessageLog.w(
                        TAG,
                        "[WARN] analyzeTrainings:: Found a skill hint on $hintStat training but could not navigate to it to read its failure chance. Falling back to normal training analysis.",
                    )
                } else {
                    // Read the hinted training's failure chance before committing to it.
                    val hintFailureChance: Int = readFailureChance(hintStat, tries = 3)
                    val effectiveFailureChance = if (enableRiskyTraining) riskyTrainingMaxFailureChance else maximumFailureChance
                    val bypassThreshold = isFinals || ignoreFailureChance
                    if (hintFailureChance == -1) {
                        MessageLog.w(
                            TAG,
                            "[WARN] analyzeTrainings:: Could not read the failure chance for the hinted $hintStat training. Falling back to normal training analysis instead of tapping the hint blindly.",
                        )
                    } else if (bypassThreshold || hintFailureChance <= effectiveFailureChance) {
                        val reason =
                            if (bypassThreshold) {
                                "the failure chance check is bypassed (${if (isFinals) "Finals" else "Good-Luck Charm active"})"
                            } else {
                                "its failure chance ($hintFailureChance%) is within the threshold ($effectiveFailureChance%)"
                            }
                        MessageLog.i(TAG, "[TRAINING] Tapping skill hint on $hintStat training because $reason. Skipping further training analysis.")
                        val hintLocation = skillHintLocations[hintIndex]
                        game.tap(hintLocation.x, hintLocation.y, IconStatSkillHint.template.path, taps = 3)
                        hintTrainingExecuted = hintStat
                        hintTrainingFailureChance = hintFailureChance
                        game.waitForLoading()
                        MessageLog.v(TAG, "[TRAINING] Process to execute skill hint training completed.")
                        return
                    } else {
                        MessageLog.i(
                            TAG,
                            "[TRAINING] Not tapping skill hint on $hintStat training because its failure chance ($hintFailureChance%) exceeds the threshold ($effectiveFailureChance%). Falling back to normal training analysis to pick a safer training.",
                        )
                    }
                }
            } else {
                MessageLog.i(TAG, "[TRAINING] No skill hints found. Proceeding with normal training analysis.")
            }
        }

        // Now analyze each stat. The effective blacklist is empty in the Pre-Debut / Junior Friendship window, so blacklisted facilities are still analyzed to build bonds.
        val activeBlacklist = effectiveBlacklist()
        // The stat table does not move between facilities, so its anchor is found once per analysis.
        var skillPointsAnchor: Point? = null
        // The facility whose header the loop last confirmed. Nothing is tapped between facilities, so the next switch can skip its early header check.
        var selectedStat: StatName? = null
        for (statName in StatName.entries) {
            if (!test && statName in activeBlacklist) {
                MessageLog.i(TAG, "[TRAINING] Skipping $statName training due to being blacklisted.")
                continue
            }

            // Keep iterating until the current training is found.
            if (singleTraining) {
                val iconTrainingHeader = iconTrainingHeaders[statName]!!
                if (!iconTrainingHeader.check(game.imageUtils)) {
                    continue
                }
                MessageLog.i(TAG, "[TRAINING] The $statName training is currently selected on the screen.")
            }

            // Only go to a different stat if we aren't doing single training.
            if (!singleTraining && !goToStat(statName, selectedStat = selectedStat)) {
                MessageLog.e(TAG, "[ERROR] analyzeTrainings:: Failed to click training button for $statName. Aborting training...")
                return
            }
            selectedStat = statName

            // Check if the currently selected training is restricted. A restricted facility has no failure bubble, so this runs before waiting for one.
            val firstFrame = game.imageUtils.getSourceBitmap()
            if (LabelTrainingCannotPerform.check(game.imageUtils, sourceBitmap = firstFrame)) {
                MessageLog.i(TAG, "[TRAINING] The currently selected $statName training is restricted and cannot be performed.")
                restrictedTrainingNames.add(statName)
                continue
            }

            // One frame with the failure bubble on it. The anchors and the reads on the threads below all use it.
            val (sourceBitmap, failureChanceLocation) = waitForFailureBubble(firstFrame, statName)
            val skillPointsLocation = skillPointsAnchor ?: LabelStatTableHeaderSkillPoints.findImageWithBitmap(game.imageUtils, sourceBitmap).also { skillPointsAnchor = it }

            // Record start time for elapsed time measurement.
            val startTime = System.currentTimeMillis()

            // Unified approach: always use result object and start threads the same way.
            // Use CountDownLatch to run the operations in parallel to cut down on processing time.
            // The 5th slot is for scenario-specific extra analysis via runExtraTrainingAnalysis().
            val latch = CountDownLatch(5)

            // Create result object to store analysis state.
            val result =
                TrainingAnalysisResult(
                    name = statName,
                    latch = latch,
                    startTime = startTime,
                )

            // Run scenario-specific extra analysis (e.g. Unity Cup spirit gauge analysis).
            // In parallel mode, this runs synchronously. In singleTraining mode, the scenario may start a thread.
            runExtraTrainingAnalysis(result, sourceBitmap, singleTraining)

            // A scenario may rule this training out from its extra analysis. Treat it like a restricted training so no fallback can pick it
            // and an empty training map is not mistaken for an energy problem.
            val exclusionReason = if (test) null else result.exclusionReason
            if (exclusionReason != null) {
                MessageLog.i(TAG, "[TRAINING] Skipping $statName training: $exclusionReason.")
                restrictedTrainingNames.add(statName)
                continue
            }

            // Check if bot is still running before starting parallel threads.
            if (!BotService.isRunning) {
                return
            }

            // Thread 1: Determine stat gains.
            Thread {
                val startTimeStatGains = System.currentTimeMillis()
                try {
                    if (skillPointsLocation != null) {
                        val statGainResult = game.imageUtils.determineStatGainFromTraining(statName, sourceBitmap, skillPointsLocation)
                        result.statGains = statGainResult.statGains
                        result.statGainRowValues = statGainResult.rowValuesMap
                        result.correctedStats = statGainResult.correctedStats
                        result.skillPointGain = statGainResult.skillPointGain
                    } else {
                        MessageLog.w(TAG, "[WARN] analyzeTrainings:: Skill points location was not found during OCR. Skipping stat gain detection for $statName.")
                        result.statGains = StatName.entries.associateWith { 0 }.toMap()
                        result.statGainRowValues = emptyMap()
                        result.correctedStats = emptyList()
                        result.skillPointGain = 0
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "[ERROR] analyzeTrainings:: Error in determineStatGainFromTraining: ${e.stackTraceToString()}")
                    result.statGains = StatName.entries.associateWith { 0 }.toMap()
                    result.statGainRowValues = emptyMap()
                    result.correctedStats = emptyList()
                } finally {
                    latch.countDown()
                    val elapsedTime = System.currentTimeMillis() - startTimeStatGains
                    Log.d(TAG, "[DEBUG] analyzeTrainings:: Total time to determine stat gains for $statName: ${elapsedTime}ms")
                }
            }.start()

            // Thread 2: Read the failure chance and training level with one OCR call. Speed reuses the read taken on entry.
            Thread {
                val startTimeFailureChance = System.currentTimeMillis()
                try {
                    if (failureChanceLocation == null) {
                        MessageLog.w(TAG, "[WARN] analyzeTrainings:: Failure chance location was not found during OCR. Skipping failure chance detection for $statName.")
                    }
                    val panelRead = speedRead?.takeIf { statName == StatName.SPEED } ?: game.imageUtils.readTrainingFailureAndLevel(sourceBitmap, failureChanceLocation, levelAnchor)
                    result.failureChance = panelRead.failureChance
                    if (levelAnchor != null) {
                        result.trainingLevel = panelRead.level
                        if (panelRead.level == null) {
                            MessageLog.w(TAG, "[WARN] analyzeTrainings:: Training level OCR failed for $statName. Falling back to no level boost.")
                        } else {
                            MessageLog.i(TAG, "[TRAINING] $statName training level detected as Lvl ${panelRead.level}.")
                        }
                    }
                } catch (e: Exception) {
                    MessageLog.e(TAG, "[ERROR] analyzeTrainings:: Error in readTrainingFailureAndLevel: ${e.stackTraceToString()}")
                    result.failureChance = -1
                } finally {
                    latch.countDown()
                    val elapsedTime = System.currentTimeMillis() - startTimeFailureChance
                    Log.d(TAG, "[DEBUG] analyzeTrainings:: Total time to read failure chance and level for $statName: ${elapsedTime}ms")
                }
            }.start()

            // Thread 3: Analyze relationship bars.
            Thread {
                val startTimeRelationshipBars = System.currentTimeMillis()
                try {
                    result.relationshipBars = game.imageUtils.analyzeRelationshipBars(sourceBitmap, statName, game.scenario)
                    // Count rainbow trainings directly from the glowing support face circles rather than inferring from an orange relationship bar, which also fired on maxed
                    // supports that were not actually glowing.
                    result.numRainbow = game.imageUtils.countRainbowTrainings(sourceBitmap)
                } catch (e: Exception) {
                    Log.e(TAG, "[ERROR] analyzeTrainings:: Error in analyzeRelationshipBars: ${e.stackTraceToString()}")
                    result.relationshipBars = arrayListOf()
                } finally {
                    latch.countDown()
                    val elapsedTime = System.currentTimeMillis() - startTimeRelationshipBars
                    Log.d(TAG, "[DEBUG] analyzeTrainings:: Total time to analyze relationship bars for $statName: ${elapsedTime}ms")
                }
            }.start()

            // Thread 4: Detect skill hints.
            Thread {
                val startTimeSkillHints = System.currentTimeMillis()
                try {
                    val skillHintLocations: ArrayList<Point> =
                        IconStatSkillHint.findAll(
                            game.imageUtils,
                            sourceBitmap = sourceBitmap,
                            region = game.imageUtils.regionTopHalf,
                        )
                    result.numSkillHints = skillHintLocations.size
                } catch (e: Exception) {
                    Log.e(TAG, "[ERROR] analyzeTrainings:: Error in skill hint detection: ${e.stackTraceToString()}")
                    result.numSkillHints = 0
                } finally {
                    latch.countDown()
                    val elapsedTime = System.currentTimeMillis() - startTimeSkillHints
                    Log.d(TAG, "[DEBUG] analyzeTrainings:: Total time to detect skill hints for $statName: ${elapsedTime}ms")
                }
            }.start()

            // Branch on singleTraining vs parallel processing.
            if (singleTraining) {
                // For singleTraining, wait here and process immediately.
                try {
                    latch.await(3, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    Log.e(TAG, "[ERROR] analyzeTrainings:: Parallel training analysis timed out.")
                } finally {
                    val elapsedTime = System.currentTimeMillis() - startTime
                    Log.d(TAG, "[DEBUG] analyzeTrainings:: Total time for $statName training analysis: ${elapsedTime}ms")
                    MessageLog.i(TAG, "[TRAINING] All 5 stat regions processed for $statName training. Results: ${result.statGains.toSortedMap(compareBy { it.ordinal })}")
                }

                applyContextualStatGainBoost(result)
                MessageLog.i(TAG, "[TRAINING] Contextually boosted results: ${result.statGains.toSortedMap(compareBy { it.ordinal })}")

                // Determine which failure chance threshold to use.
                val effectiveFailureChance =
                    if (enableRiskyTraining) {
                        riskyTrainingMaxFailureChance
                    } else {
                        maximumFailureChance
                    }

                // Another facility's value says nothing about this one, so an unread failure chance leaves the training out.
                if (result.failureChance == -1) {
                    MessageLog.w(TAG, "[WARN] analyzeTrainings:: Failed to analyze failure chance for $statName.")
                    skippedTrainingMap[statName] = result.toSkippedOption(SKIP_UNREADABLE_FAILURE_CHANCE)
                    continue
                }

                // For Risky Training, filter out trainings that exceed the effective failure chance threshold or do not meet the minimum main stat gain threshold.
                val mainStatGain = result.statGains[result.name] ?: 0
                if (!test && !ignoreFailureChance && result.failureChance > effectiveFailureChance) {
                    MessageLog.i(
                        TAG,
                        "[TRAINING] Skipping $statName training due to failure chance (${result.failureChance}%) exceeding the effective failure chance threshold ($effectiveFailureChance%).",
                    )
                    continue
                }

                if (!test && ignoreFailureChance && result.failureChance > effectiveFailureChance && mainStatGain < 30) {
                    MessageLog.i(
                        TAG,
                        "[TRAINING] Skipping $statName training with Good-Luck Charm because main stat gain ($mainStatGain) is less than 30 and failure chance (${result.failureChance}%) is risky.",
                    )
                    continue
                }
                if (!test && enableRiskyTraining && mainStatGain < riskyTrainingMinStatGain) {
                    MessageLog.i(TAG, "[TRAINING] Skipping $statName training due to main stat gain ($mainStatGain) not meeting minimum threshold ($riskyTrainingMinStatGain).")
                    continue
                }

                val newTraining =
                    TrainingOption(
                        name = result.name,
                        statGains = result.statGains,
                        correctedStats = result.correctedStats,
                        failureChance = result.failureChance,
                        relationshipBars = result.relationshipBars,
                        numRainbow = result.numRainbow,
                        extras = result.extras,
                        numSkillHints = result.numSkillHints,
                        trainingLevel = result.trainingLevel,
                    )
                trainingMap[result.name] = newTraining
                break
            } else {
                // For parallel processing, store result for later processing.
                analysisResults.add(result)
            }
        }

        // For parallel processing, wait for all analyses and process results.
        if (!singleTraining && analysisResults.isNotEmpty()) {
            // Wait for all analysis threads to complete in parallel with 10s timeout.
            val waitThreads =
                analysisResults.map { result ->
                    Thread {
                        try {
                            // Check if bot is still running before waiting.
                            if (!BotService.isRunning) {
                                return@Thread
                            }
                            result.latch.await(10, TimeUnit.SECONDS)
                        } catch (e: InterruptedException) {
                            Log.e(TAG, "[ERROR] analyzeTrainings:: Parallel training analysis timed out for ${result.name}")
                            Thread.currentThread().interrupt()
                        } finally {
                            val elapsedTime = System.currentTimeMillis() - result.startTime
                            Log.d(TAG, "[DEBUG] analyzeTrainings:: Total time for ${result.name} training analysis: ${elapsedTime}ms")
                        }
                    }
                }

            // Start all wait threads concurrently.
            waitThreads.forEach { it.start() }
            // Join all wait threads to ensure completion.
            if (BotService.isRunning) {
                waitThreads.forEach { it.join() }
            } else {
                return
            }

            // Apply secondary stat gain boosts based on context for all results before caching.
            for (result in analysisResults) {
                applyContextualStatGainBoost(result)
            }

            // Cross-validate failure chances across trainings to correct OCR misreads. Skipped for debug reads (test): the trainee's
            // energy is not the live value there, so the energy-based estimate would wrongly clamp genuinely-high reads down to 0%.
            if (!test) normalizeFailureChances(analysisResults)

            // Process results and populate training maps.
            processAnalysisResults(analysisResults, ignoreFailureChance, test, args)

            // Store analysis results in cache for reuse during the same turn.
            if (!test && !singleTraining) {
                cachedAnalysisResults = analysisResults.toList()
                cachedAnalysisTurn = campaign.date.day
            }
        }

        if (singleTraining) {
            MessageLog.v(TAG, "[TRAINING] Process to analyze the singular Training complete.")
        } else {
            MessageLog.v(TAG, "[TRAINING] Process to analyze all 5 Trainings complete.")
        }
    }

    /**
     * Processes a list of training analysis results and populates the training maps based on thresholds and settings.
     *
     * @param results The list of [TrainingAnalysisResult] to process.
     * @param ignoreFailureChance Whether to ignore the failure chance check.
     * @param test Whether the analysis is being performed for testing.
     * @param args Scenario-specific parameters from [analyzeTrainings].
     */
    private fun processAnalysisResults(results: List<TrainingAnalysisResult>, ignoreFailureChance: Boolean, test: Boolean, args: Map<String, Any?> = emptyMap()) {
        val isIrregularEvaluation = args["isIrregularEvaluation"] as? Boolean ?: false
        val minStatGainForCharm = args["minStatGainForCharm"] as? Int ?: 30
        val irregularTrainingMinStatGain = args["irregularTrainingMinStatGain"] as? Int ?: 30
        // Clear maps to ensure fresh results if reusing cached analysis.
        trainingMap.clear()
        skippedTrainingMap.clear()

        // A Stamina training is kept even when its gain is low for its risk while the trainee is short on Stamina before a Long goal race.
        val staminaFloorActive = isStaminaFloorActiveNow(upcomingLongGoalTurn())

        // Process results and output logs in training order.
        for (result in results) {
            // Whether risky training opted into this training. This one rule decides the raised failure ceiling, the burst exemption below, and the expected-value exemption further
            // down, so it is named once here rather than respelled at each use.
            val mainStatGain: Int = result.mainStatGain
            val riskyExempt = riskyExemptFromFailureChance(mainStatGain, enableRiskyTraining, riskyTrainingMinStatGain)
            // Wit exemption: Wit's failure chance decays far more slowly with energy than the other four stats, so the shared ceiling rejects Wit turns that are still better than a rest.
            // Giving Wit its own ceiling is what lets a low-energy Wit turn survive instead of emptying the map and forcing a recovery.
            val witExempt = witExemptFromFailureChance(result.name, mainStatGain, enableWitOverRest, witOverRestMinStatGain)
            val witRainbowExempt = witRainbowExemptFromFailureChance(result.name, result.numRainbow, mainStatGain)
            val baseFailureChance =
                baseFailureChanceFor(maximumFailureChance, riskyExempt, riskyTrainingMaxFailureChance, witExempt, witOverRestMaxFailureChance).let { ceiling ->
                    if (witRainbowExempt) maxOf(ceiling, WIT_RAINBOW_MAX_FAILURE_CHANCE) else ceiling
                }

            // Unity Cup burst exemption: a normal Spirit Explosion gauge ready to burst may be worth a higher failure chance than usual (tunable ceiling, no-op at the default 0). An
            // Extreme Spirit Burst is a guaranteed-success (0% fail) turn and the single best action, so it is never skipped for failure chance regardless of the setting.
            // A blocked burst is treated as absent by zeroing its count, so it cannot force the exemption. None of these touch result.isBurstReady, so a genuine 0% reading stays
            // protected from the cross-validation correction regardless of the settings.
            val burstAllowed = burstAllowedForStat(unityCupBurstTopStatsOnlyAfterJunior, campaign.date.year, statPrioritization, result.name)
            val rawReadyToExtremeBurst = result.extras["spiritGaugesReadyToExtremeBurst"] as? Int ?: 0
            val rawReadyToBurst = result.extras["spiritGaugesReadyToBurst"] as? Int ?: 0
            val readyToExtremeBurst = if (extremeBurstAllowed(burstAllowed, mainStatGain, unityCupExtremeBurstMinStatGain)) rawReadyToExtremeBurst else 0
            val readyToBurst = if (burstFailureExemptionAllowed(burstAllowed, enableRiskyTraining, mainStatGain, riskyTrainingMinStatGain)) rawReadyToBurst else 0
            val effectiveFailureChance = burstExemptFailureChance(baseFailureChance, readyToBurst, unityCupBurstMaxFailureChance, readyToExtremeBurst)

            // A training whose failure chance could not be read is left out. Copying another facility's value once trained a 32% facility read as 1%.
            // This holds on Good-Luck Charm turns too, since the charm is only used at 20% or more and an unread -1 never gets it.
            if (!test && result.failureChance < 0) {
                MessageLog.w(TAG, "[WARN] Skipping ${result.name} training because its failure chance could not be read.")
                skippedTrainingMap[result.name] = result.toSkippedOption(SKIP_UNREADABLE_FAILURE_CHANCE)
                continue
            }

            // Filter out trainings that exceed the effective failure chance threshold. The ceiling reported here is the one actually applied, which a ready burst may have raised.
            if (!test && !ignoreFailureChance && result.failureChance > effectiveFailureChance) {
                val skipReason =
                    if (riskyExempt) {
                        MessageLog.i(
                            TAG,
                            "[TRAINING] Skipping ${result.name} training due to failure chance (${result.failureChance}%) exceeding threshold ($effectiveFailureChance%) despite high main stat gain of $mainStatGain.",
                        )
                        "$SKIP_HIGH_FAILURE_CHANCE (risky)"
                    } else if (witExempt || witRainbowExempt) {
                        MessageLog.i(
                            TAG,
                            "[TRAINING] Skipping ${result.name} training due to failure chance (${result.failureChance}%) exceeding even the raised Wit threshold ($effectiveFailureChance%).",
                        )
                        "$SKIP_HIGH_FAILURE_CHANCE (wit)"
                    } else {
                        MessageLog.i(TAG, "[TRAINING] Skipping ${result.name} training due to failure chance (${result.failureChance}%) exceeding threshold ($effectiveFailureChance%).")
                        SKIP_HIGH_FAILURE_CHANCE
                    }

                // Store the skipped training for logging purposes.
                val skippedTraining = result.toSkippedOption(skipReason)
                skippedTrainingMap[result.name] = skippedTraining
                continue
            }

            if (!test && ignoreFailureChance && result.failureChance > effectiveFailureChance && mainStatGain < minStatGainForCharm) {
                MessageLog.i(
                    TAG,
                    "[TRAINING] Skipping ${result.name} training with Good-Luck Charm because main stat gain ($mainStatGain) is less than $minStatGainForCharm and failure chance (${result.failureChance}%) is risky.",
                )

                // Store the skipped training for logging purposes.
                val skippedTraining = result.toSkippedOption("low gain with charm")
                skippedTrainingMap[result.name] = skippedTraining
                continue
            }

            // Expected-value gate: skip trainings whose total stat gain is poor value for their failure chance. Exempt when risky training opted into this training, when the Wit
            // exemption opted into it, when a Unity Cup burst is ready (burst value is not captured by statGains), or for Good-Luck Charm flows (ignoreFailureChance). Unlike the
            // failure-chance exemption above, the burst one reads isBurstReady directly and is deliberately not gated on the minimum main stat gain: it waives a value heuristic rather
            // than a user-set risk ceiling. Wit is exempt here for the same reason it gets its own ceiling - this gate scales the required gain by the failure chance, which double-counts
            // the very risk the Wit ceiling already accepted, and would otherwise re-reject every Wit turn the ceiling just let through.
            val burstExempt = result.isBurstReady
            val staminaFloorExempt = staminaFloorActive && result.name == StatName.STAMINA
            if (!test && !ignoreFailureChance && enableExpectedValueGate && !riskyExempt && !witExempt && !witRainbowExempt && !burstExempt && !staminaFloorExempt) {
                val totalStatGain = result.statGains.values.sum()
                if (failsExpectedValueGate(totalStatGain, result.failureChance, expectedValueGainPerFailPercent, expectedValueMinFailureChance)) {
                    MessageLog.i(
                        TAG,
                        "[TRAINING] Skipping ${result.name} training: poor value for risk (total gain $totalStatGain < ${expectedValueGainPerFailPercent}x fail ${result.failureChance}%).",
                    )
                    val skippedTraining = result.toSkippedOption(SKIP_POOR_VALUE_FOR_RISK)
                    skippedTrainingMap[result.name] = skippedTraining
                    continue
                }
            }

            if (!test && isIrregularEvaluation) {
                if (mainStatGain < irregularTrainingMinStatGain) {
                    MessageLog.i(TAG, "[TRAINING] Skipping ${result.name} training due to irregular training threshold ($mainStatGain < $irregularTrainingMinStatGain).")

                    // Store the skipped training for logging purposes.
                    val skippedTraining = result.toSkippedOption("low irregular gain")
                    skippedTrainingMap[result.name] = skippedTraining
                    continue
                }
            }

            val newTraining =
                TrainingOption(
                    name = result.name,
                    statGains = result.statGains,
                    correctedStats = result.correctedStats,
                    failureChance = result.failureChance,
                    relationshipBars = result.relationshipBars,
                    numRainbow = result.numRainbow,
                    extras = result.extras,
                    numSkillHints = result.numSkillHints,
                    trainingLevel = result.trainingLevel,
                    skillPointGain = result.skillPointGain,
                )
            trainingMap[result.name] = newTraining
        }

        // When all four physical trainings (or 3/4 with 1 physical survivor alongside Wit) were gated out by risk and Wit survived,
        // drop non-exempt non-qualifying Wit so the bot either recovers energy (if the lone physical is weak too) or takes a strong 0% physical
        // instead of clicking homeless Wit (unless the user explicitly opted into Wit-over-rest for this gain, trainWitDuringFinale is on during
        // the URA Finale, or it is the last training turn).
        if (!test && !ignoreFailureChance) {
            val isUraFinale = campaign.checkFinals()
            val isLastTrainingTurn = campaign.date.day == campaign.lastTrainingTurn
            val skippedReasonsByStat = skippedTrainingMap.mapValues { it.value.skipReason }
            val witSurvivor = trainingMap[StatName.WIT]
            val survivingPhysicals = trainingMap.values.filter { it.name != StatName.WIT }
            val witExemptForSurvivor =
                witSurvivor != null && witExemptFromFailureChance(witSurvivor.name, witSurvivor.mainStatGain, enableWitOverRest, witOverRestMinStatGain)
            if (witSurvivor != null &&
                restsOverWitByElimination(
                    witSurvivor,
                    skippedReasonsByStat,
                    witExemptForSurvivor,
                    trainWitDuringFinale,
                    isUraFinale,
                    isLastTrainingTurn,
                    maxFailureChance = maxOf(maximumFailureChance, WIT_RAINBOW_MAX_FAILURE_CHANCE),
                    survivingPhysicals = survivingPhysicals,
                )
            ) {
                val gatedPhysicalCount =
                    PHYSICAL_STATS.count { stat ->
                        val reason = skippedReasonsByStat[stat]
                        reason != null && (reason.startsWith(SKIP_HIGH_FAILURE_CHANCE) || reason == SKIP_POOR_VALUE_FOR_RISK)
                    }
                MessageLog.i(
                    TAG,
                    "[TRAINING] Skipping ${witSurvivor.name} training: $SKIP_WIT_BY_ELIMINATION ($gatedPhysicalCount/4 physical trainings gated out by failure chance/risk at ${campaign.trainee.energy}% energy).",
                )
                trainingMap.remove(witSurvivor.name)
                skippedTrainingMap[witSurvivor.name] = witSurvivor.copy(skipReason = SKIP_WIT_BY_ELIMINATION)
            }
        }

        // A tired trainee with one bare, low-gain training left gets more from the pal date or a rest. Dropping it empties the map, which backs out to energy recovery.
        // Use checkFinals() (URA Finale only) plus lastTrainingTurn so Grandmasters Final turns before the last turn still benefit instead of being suppressed by bIsFinaleSeason.
        if (!test && !ignoreFailureChance) {
            val otherSkipReasons = skippedTrainingMap.values.map { it.skipReason }
            val skipForFinale = campaign.checkFinals() || campaign.date.day == campaign.lastTrainingTurn
            trainingMap.values
                .singleOrNull()
                ?.takeIf { restsOverLoneTraining(it, otherSkipReasons, campaign.trainee.energy, skipForFinale, enableRestOverLowValueTraining, restOverLowValueMinStatGain) }
                ?.let { survivor ->
                    MessageLog.i(
                        TAG,
                        "[TRAINING] Skipping ${survivor.name} training: $SKIP_LOW_VALUE_WHILE_TIRED (main gain ${survivor.mainStatGain} < $restOverLowValueMinStatGain, no bonds to build, every other training too risky).",
                    )
                    trainingMap.remove(survivor.name)
                    skippedTrainingMap[survivor.name] = survivor.copy(skipReason = SKIP_LOW_VALUE_WHILE_TIRED)
                }
        }

        // Scenario hook: let a scenario opt to rest/date instead of training to protect an upcoming turn (e.g. Grandmasters 7/8 shards before a Blue Wisdom).
        if (!test && !ignoreFailureChance && trainingMap.isNotEmpty() && shouldRestToPrepareNextTurn()) {
            trainingMap.clear()
        }

        // Every facility was rejected by the per-training filters. Mirror handleTraining's own reasoning: treat it as an energy problem (recover energy)
        // unless the emptiness is purely restriction/blacklist, which resting cannot fix. Both the fresh and the cached pass land here.
        val singleTraining = args["singleTraining"] as? Boolean ?: false
        if (!test && !singleTraining && trainingMap.isEmpty()) {
            needsEnergyRecovery = !allTrainingsRestrictedOrBlacklisted
        }
    }

    /**
     * Clears the current training analysis results from the cache.
     */
    fun clearAnalysisCache() {
        Log.d(TAG, "[DEBUG] clearAnalysisCache:: Clearing the training analysis cache.")
        cachedAnalysisResults = null
        cachedAnalysisTurn = null
        trainingMap.clear()
        skippedTrainingMap.clear()
        restrictedTrainingNames.clear()
    }

    /**
     * Cross-validate and normalize failure chances across all training results.
     *
     * Failure chances are monotonically non-decreasing in training order
     * (Speed <= Stamina <= Power <= Guts <= Wit). If an earlier training's
     * failure chance is significantly lower than the next, it is likely an
     * OCR misread and should be corrected upward.
     *
     * @param results The list of [TrainingAnalysisResult] to normalize.
     */
    private fun normalizeFailureChances(results: List<TrainingAnalysisResult>) {
        val validResults = results.filter { it.failureChance >= 0 }
        if (validResults.size < 2) return

        val input = validResults.map { it.name to it.failureChance }
        val inferredEnergy = inferEnergyFromFailureChances(input, campaign.trainee.energy)
        if (inferredEnergy != null) {
            MessageLog.w(
                TAG,
                "[WARN] normalizeFailureChances:: Energy ${campaign.trainee.energy}% strongly disagrees with physical failure chances; inferring $inferredEnergy%.",
            )
            campaign.trainee.energy = inferredEnergy
        }
        val corrected = crossValidateFailureChances(input, campaign.trainee.energy)

        for (result in validResults) {
            // A facility with a Spirit Explosion gauge ready to burst (normal or extreme) is a guaranteed-success (0% fail) turn, and a facility with support cards may have a
            // real 0% failure chance from a unique effect such as Nakayama Festa SSR Wit ("[Trusting the Dice]"). Preserve those 0% reads instead of overwriting them upward;
            // weak lone 0% turns are still dropped by restsOverLoneTraining.
            if (shouldPreserveZeroFailureChance(result.failureChance, result.relationshipBars.isNotEmpty(), result.isBurstReady)) {
                val newValue = corrected[result.name]
                if (!result.isBurstReady && newValue != null && newValue != result.failureChance) {
                    MessageLog.i(
                        TAG,
                        "[INFO] normalizeFailureChances:: Keeping ${result.name} failure chance at 0% (possible support card effect, e.g. Nakayama Festa; cross-val suggested $newValue%).",
                    )
                }
                continue
            }
            val newValue = corrected[result.name] ?: continue
            if (newValue != result.failureChance) {
                MessageLog.w(
                    TAG,
                    "[WARN] normalizeFailureChances:: ${result.name} failure chance corrected from ${result.failureChance}% to $newValue% based on cross-validation with neighboring trainings.",
                )
                result.failureChance = newValue
            }
        }
    }

    /**
     * Apply secondary stat gain boosts based on the current scenario and context.
     *
     * This method adjusts detected stat gains for specific scenarios like Trackblazer, where certain events or conditions provide predictable bonuses.
     *
     * @param result The [TrainingAnalysisResult] to update.
     */
    private fun applyContextualStatGainBoost(result: TrainingAnalysisResult) {
        val allStats = campaign.trainee.stats.asMap()
        val currentStat = allStats[result.name] ?: 0
        val statCap = getCurrentStatCap(result.name)
        val effectiveStatCap = statCap - 20

        // Helper: a stat gain is "at cap" if currentValue + gain >= the stat's cap,
        // meaning the low OCR value is expected (not an OCR error).
        fun isAtCap(statName: StatName, gain: Int): Boolean {
            val current = allStats[statName] ?: 0
            val cap = getCurrentStatCap(statName)
            return current + gain >= cap
        }

        val mainStatGainRaw = result.statGains[result.name] ?: 0
        val mainStatAtCap = isAtCap(result.name, mainStatGainRaw)

        val newStatGains = result.statGains.toMutableMap()
        val sideEffectStats = newStatGains.keys.filter { it != result.name }
        val maxSideEffectGain = sideEffectStats.maxOfOrNull { newStatGains[it] ?: 0 } ?: 0
        val mainStatGain = newStatGains[result.name] ?: 0

        var boosted = false

        // Edge case: Specific manual correction for GUTS training where POWER gain should be greater than SPEED gain.
        if (result.name == StatName.GUTS) {
            val speedGain = newStatGains[StatName.SPEED] ?: 0
            var powerGain = newStatGains[StatName.POWER] ?: 0

            if (powerGain < speedGain && !isAtCap(StatName.POWER, powerGain)) {
                val originalPowerGain = powerGain
                while (powerGain <= speedGain) {
                    powerGain += 10
                }
                newStatGains[StatName.POWER] = powerGain

                val newCorrectedStats = result.correctedStats.toMutableList()
                if (!newCorrectedStats.contains(StatName.POWER)) {
                    newCorrectedStats.add(StatName.POWER)
                    result.correctedStats = newCorrectedStats
                }

                if (game.imageUtils.debugMode) {
                    MessageLog.d(
                        TAG,
                        "[DEBUG] applyContextualStatGainBoost:: Artificially increased POWER stat gain for GUTS training from $originalPowerGain to $powerGain to be greater than SPEED gain ($speedGain).",
                    )
                } else {
                    Log.d(
                        TAG,
                        "[DEBUG] applyContextualStatGainBoost:: Artificially increased POWER stat gain for GUTS training from $originalPowerGain to $powerGain to be greater than SPEED gain ($speedGain).",
                    )
                }
                boosted = true
            }
        }

        // Expected side effects mapping.
        val affectedStatsMap =
            mapOf(
                StatName.SPEED to listOf(StatName.POWER),
                StatName.STAMINA to listOf(StatName.GUTS),
                StatName.POWER to listOf(StatName.STAMINA),
                StatName.GUTS to listOf(StatName.SPEED, StatName.POWER),
                StatName.WIT to listOf(StatName.SPEED),
            )
        val expectedSideEffects = affectedStatsMap[result.name] ?: emptyList()

        // Check if any expected side effect stat has a higher or equal gain than the main stat.
        // This check only runs if the main stat gain is greater than zero to avoid overlapping with other edge cases.
        // Skip if the main stat is at cap since the low gain is expected.
        if (mainStatGain > 0 && mainStatGain in 1..maxSideEffectGain && !mainStatAtCap) {
            newStatGains[result.name] = maxSideEffectGain + 10

            val newCorrectedStats = result.correctedStats.toMutableList()
            if (!newCorrectedStats.contains(result.name)) {
                newCorrectedStats.add(result.name)
                result.correctedStats = newCorrectedStats
            }

            MessageLog.d(
                TAG,
                "[DEBUG] applyContextualStatGainBoost:: Artificially increased ${result.name} stat gain from $mainStatGain to ${newStatGains[result.name]} due to possible OCR failure. Side-effect stats had higher or equal gains: $sideEffectStats",
            )
            boosted = true
        }

        // If the expected side effect stat gains were zeroes, boost them to half of the main stat gain.
        // Skip if the side effect stat is at cap since a zero gain is expected.
        val boostedMainStatGain = newStatGains[result.name] ?: 0
        for (statName in expectedSideEffects) {
            if ((newStatGains[statName] ?: 0) == 0 && boostedMainStatGain > 0 && !isAtCap(statName, 0)) {
                newStatGains[statName] = boostedMainStatGain / 2

                val newCorrectedStats = result.correctedStats.toMutableList()
                if (!newCorrectedStats.contains(statName)) {
                    newCorrectedStats.add(statName)
                    result.correctedStats = newCorrectedStats
                }

                MessageLog.d(
                    TAG,
                    "[DEBUG] applyContextualStatGainBoost:: Artificially increased $statName side-effect stat gain to ${newStatGains[statName]} because it was 0 due to possible OCR failure. Based on half of boosted ${result.name} = $boostedMainStatGain.",
                )
                boosted = true
            }
        }

        // Edge case: Main stat is 0 but side effect is > 0, and not near stat cap.
        if (mainStatGain == 0 && maxSideEffectGain > 0 && currentStat < effectiveStatCap) {
            var newMainGain = mainStatGain
            while (newMainGain <= maxSideEffectGain) {
                newMainGain += 10
            }
            newStatGains[result.name] = newMainGain

            val newCorrectedStats = result.correctedStats.toMutableList()
            if (!newCorrectedStats.contains(result.name)) {
                newCorrectedStats.add(result.name)
                result.correctedStats = newCorrectedStats
            }

            if (game.imageUtils.debugMode) {
                MessageLog.d(
                    TAG,
                    "[DEBUG] applyContextualStatGainBoost:: Artificially increased ${result.name} stat gain from $mainStatGain to $newMainGain because it was 0, max side effect was $maxSideEffectGain, and current stat $currentStat is not near cap.",
                )
            } else {
                Log.d(
                    TAG,
                    "[DEBUG] applyContextualStatGainBoost:: Artificially increased ${result.name} stat gain from $mainStatGain to $newMainGain because it was 0, max side effect was $maxSideEffectGain, and current stat $currentStat is not near cap.",
                )
            }
            boosted = true
        }

        // Edge case: Low stat gains with relationship bars in Senior Year.
        // Skip if the main stat is at cap since the low gain is expected.
        val currentMainStatGain = newStatGains[result.name] ?: 0
        if (campaign.date.year == DateYear.SENIOR && currentMainStatGain <= 9 && result.relationshipBars.isNotEmpty() && !mainStatAtCap) {
            val boostAmount = result.relationshipBars.size * 5
            newStatGains[result.name] = currentMainStatGain + boostAmount

            val newCorrectedStats = result.correctedStats.toMutableList()
            if (!newCorrectedStats.contains(result.name)) {
                newCorrectedStats.add(result.name)
                result.correctedStats = newCorrectedStats
            }

            if (game.imageUtils.debugMode) {
                MessageLog.d(
                    TAG,
                    "[DEBUG] applyContextualStatGainBoost:: Artificially increased ${result.name} stat gain from $currentMainStatGain to ${newStatGains[result.name]} due to having ${result.relationshipBars.size} relationship bars in Senior Year.",
                )
            } else {
                Log.d(
                    TAG,
                    "[DEBUG] applyContextualStatGainBoost:: Artificially increased ${result.name} stat gain from $currentMainStatGain to ${newStatGains[result.name]} due to having ${result.relationshipBars.size} relationship bars in Senior Year.",
                )
            }
            boosted = true
        }

        // Edge case: Side effect is less than 9 and the difference with the main effect is greater than 20.
        // Skip if the side effect stat is at cap since the low gain is expected.
        for (sideEffect in expectedSideEffects) {
            val sideGain = newStatGains[sideEffect] ?: 0
            if (sideGain < 9 && (mainStatGain - sideGain) > 20 && !isAtCap(sideEffect, sideGain)) {
                newStatGains[sideEffect] = sideGain + 10

                val newCorrectedStats = result.correctedStats.toMutableList()
                if (!newCorrectedStats.contains(sideEffect)) {
                    newCorrectedStats.add(sideEffect)
                    result.correctedStats = newCorrectedStats
                }

                if (game.imageUtils.debugMode) {
                    MessageLog.d(
                        TAG,
                        "[DEBUG] applyContextualStatGainBoost:: Artificially increased $sideEffect side-effect stat gain from $sideGain to ${newStatGains[sideEffect]} due to being less than 9 and having >20 difference with main stat gain of $mainStatGain.",
                    )
                } else {
                    Log.d(
                        TAG,
                        "[DEBUG] applyContextualStatGainBoost:: Artificially increased $sideEffect side-effect stat gain from $sideGain to ${newStatGains[sideEffect]} due to being less than 9 and having >20 difference with main stat gain of $mainStatGain.",
                    )
                }
                boosted = true
            }
        }

        if (boosted) {
            result.statGains = newStatGains
        }
    }

    /**
     * Returns a human-readable label for the current training scoring mode. Used for logging.
     * Override in Training subclasses to provide scenario-specific scoring mode labels.
     *
     * @return The scoring mode label.
     */
    open fun getTrainingScoringMode(): TrainingScoringMode = defaultScoringModeFor(campaign.date.bIsPreDebut, campaign.date.year)

    /**
     * Scores a training option for recommendation. Override in Training subclasses to use custom scoring algorithms.
     *
     * @param config The current training configuration.
     * @param option The training option to score.
     * @return The computed score.
     */
    open fun scoreTraining(config: TrainingConfig, option: TrainingOption): Double {
        return if (campaign.date.bIsPreDebut || campaign.date.year == DateYear.JUNIOR) {
            scoreJuniorTraining(option)
        } else {
            calculateRawTrainingScore(config, option)
        }
    }

    /**
     * Optional scenario hook called after per-training filters pass. Returning true clears [trainingMap] so the bot backs out to rest/date
     * and preserves energy for the following turn.
     */
    open fun shouldRestToPrepareNextTurn(): Boolean = false

    /**
     * Runs any scenario-specific extra analysis during training analysis.
     * Called once per training stat during [analyzeTrainings]. The implementation must call
     * `result.latch.countDown()` when finished, either synchronously or from a spawned thread.
     *
     * @param result The analysis result object to populate with extra data.
     * @param sourceBitmap The current screenshot bitmap.
     * @param singleTraining Whether only a single training is being analyzed.
     */
    open fun runExtraTrainingAnalysis(result: TrainingAnalysisResult, sourceBitmap: Bitmap, singleTraining: Boolean) {
        result.latch.countDown()
    }

    /** Called when the bot enters a scenario duel, which may change state the scenario tracks across turns. Default no-op. */
    open fun onDuelEntered() {}

    /**
     * Returns scenario-specific extra log lines for a training option. Override to add custom log output.
     *
     * @param training The training option to generate extra log fields for.
     * @return A list of log line strings, or empty if none.
     */
    open fun getExtraLogFields(training: TrainingOption): List<String> = emptyList()

    /**
     * Lets a scenario turn off the skill hint shortcut for this turn, so every facility is scored instead.
     *
     * @return True to skip the shortcut this turn.
     */
    open fun skipSkillHintPriority(): Boolean = false

    /**
     * Lets a scenario make the skill hint shortcut pass over hints on blacklisted trainings.
     *
     * @return True to pass over them. By default every hint counts, blacklisted or not.
     */
    open fun skillHintsObeyBlacklist(): Boolean = false

    /**
     * Runs a scenario side-action once the facilities are read, before the pick.
     *
     * @return True when the action changed the Training screen, so the facilities must be read again.
     */
    open fun onTrainingsAnalyzed(): Boolean = false

    /**
     * Returns the per-mode key factors for the selection explanation. The dispatch is exhaustive so every scoring mode has explanation logic that matches
     * the scorer that produced the score. Override only to add scenario-specific factors on top of the base per-mode set.
     *
     * @param mode The scoring mode that produced the recommendation.
     * @param config The current training configuration.
     * @param selected The selected training option.
     * @param args Scenario-specific parameters.
     * @return A list of key factor strings, or empty if none.
     */
    open fun getKeyFactors(mode: TrainingScoringMode, config: TrainingConfig, selected: TrainingOption, args: Map<String, Any?> = emptyMap()): List<String> =
        when (mode) {
            TrainingScoringMode.FRIENDSHIP -> friendshipKeyFactors(selected)
            TrainingScoringMode.STAT_EFFICIENCY -> statEfficiencyKeyFactors(config, selected)
            TrainingScoringMode.UNITY_CUP -> unityCupKeyFactors(selected)
            TrainingScoringMode.TRACKBLAZER_IRREGULAR -> trackblazerIrregularKeyFactors(selected, args["irregularTrainingMinStatGain"] as? Int ?: 30)
        }

    /**
     * Recommend the best training option based on the current scoring mode and game state.
     *
     * @param forceSelection If true, the best training option will be selected even if it exceeds the failure chance threshold.
     * @param args Scenario-specific parameters.
     * @return The name of the recommended training option, or null if no suitable option is found.
     */
    fun recommendTraining(forceSelection: Boolean = false, args: Map<String, Any?> = emptyMap()): StatName? {
        val isIrregularEvaluation = args["isIrregularEvaluation"] as? Boolean ?: false
        // Build skillHintsPerLocation from the training map.
        val skillHintsPerLocation: Map<StatName, Int> = StatName.entries.associateWith { trainingMap[it]?.numSkillHints ?: 0 }

        // Ahead of a Long goal race, aim Stamina at the Long target, and put Stamina first while it is still short of the floor.
        val longGoalTurn = upcomingLongGoalTurn()
        val longStaminaTarget = longGoalTurn?.let { campaign.trainee.getPhaseStatTargets(campaign.date.year, TrackDistance.LONG)[StatName.STAMINA] }
        val staminaFloorActive = isStaminaFloorActiveNow(longGoalTurn)
        if (staminaFloorActive) {
            MessageLog.i(
                TAG,
                "[TRAINING] Stamina ${campaign.trainee.getStat(StatName.STAMINA)} is below $LONG_GOAL_STAMINA_FLOOR with a Long goal race on Turn $longGoalTurn, so Stamina training goes first.",
            )
        }
        val trainingStatPriority = if (staminaFloorActive) staminaFirst(statPrioritization) else statPrioritization
        val trainingSummerPriority = if (staminaFloorActive) staminaFirst(summerTrainingStatPriority) else summerTrainingStatPriority

        // Build a TrainingConfig using the current game state for use with companion object scoring functions.
        val trainingConfig =
            TrainingConfig(
                currentStats = campaign.trainee.stats.asMap(),
                // Keep only OCR'd caps at or above the scenario base; sparks / inheritance / duels only raise caps, so a below-base read is a misread and falls back to the table.
                statCaps =
                    if (useDynamicStatCaps) {
                        campaign.trainee.statCaps.mapValues { (stat, cap) -> plausibleStatCap(getScenarioStatCap(game.scenario, stat), cap) }
                    } else {
                        emptyMap()
                    },
                statPrioritization = trainingStatPriority,
                eventChoiceStatPriority = eventChoiceStatPriority,
                summerTrainingStatPriority = trainingSummerPriority,
                statTargets =
                    if (disableStatTargets) {
                        // Train toward each stat's real cap (OCR'd dynamic cap when available, else the per-scenario base), not a flat scenario value.
                        StatName.entries.associateWith { getCurrentStatCap(it) }
                    } else {
                        val baseTargets = applyLongGoalStaminaTarget(campaign.trainee.getPhaseStatTargets(campaign.date.year), longStaminaTarget)
                        if (enableRunningStyleStaminaAdjustment && campaign.trainee.bHasSetRunningStyle) {
                            applyRunningStyleStaminaFactor(baseTargets, campaign.trainee.runningStyle)
                        } else {
                            baseTargets
                        }
                    },
                currentDate = campaign.date,
                scenario = game.scenario,
                enableRainbowTrainingBonus = enableRainbowTrainingBonus,
                blacklist = effectiveBlacklist(),
                disableTrainingOnMaxedStat = disableTrainingOnMaxedStat,
                trainingOptions = trainingMap.values.toList(),
                skillHintsPerLocation = skillHintsPerLocation,
                enablePrioritizeSkillHints = enablePrioritizeSkillHints,
                enableTrainingLevelWeighting = enableTrainingLevelWeighting,
                disableStatTargets = disableStatTargets,
                enablePrioritizeNearMaxFriendship = enablePrioritizeNearMaxFriendship,
                statsTrainedOverBuffer = statsTrainedOverBuffer,
                scoring = scoringConstantsFromSettings(),
                unityCupExtremeBurstMinStatGain = unityCupExtremeBurstMinStatGain,
                unityCupBurstTopStatsOnlyAfterJunior = unityCupBurstTopStatsOnlyAfterJunior,
            )

        // Compute scores and determine the best training option.
        val scoringMode: TrainingScoringMode
        val trainingScores: Map<TrainingOption, Double>
        val skippedScores: Map<TrainingOption, Double>
        val best: TrainingOption?

        scoringMode = getTrainingScoringMode()
        trainingScores = trainingMap.values.associateWith { scoreTraining(trainingConfig, it) }
        skippedScores = skippedTrainingMap.values.associateWith { scoreTraining(trainingConfig, it) }
        val scoredBest = trainingScores.maxByOrNull { it.value }
        val witEntry = trainingScores.entries.firstOrNull { it.key.name == StatName.WIT }
        best =
            if (scoredBest != null && witEntry != null &&
                shouldPreferWitAtRiskThreshold(scoredBest.key, scoredBest.value, witEntry.key, witEntry.value, maximumFailureChance)
            ) {
                MessageLog.i(
                    TAG,
                    "[TRAINING] Preferring rainbow WIT (fail=${witEntry.key.failureChance}%, rainbows=${witEntry.key.numRainbow}, score=${String.format("%.2f", witEntry.value)}) over " +
                        "${scoredBest.key.name} (fail=${scoredBest.key.failureChance}%, score=${String.format("%.2f", scoredBest.value)}) to recover energy at ~10%+ risk.",
                )
                witEntry.key
            } else {
                scoredBest?.key
            }

        // Build and log training analysis results and selection reasoning.
        val finalScoringMode = if (isIrregularEvaluation) TrainingScoringMode.TRACKBLAZER_IRREGULAR else scoringMode
        logSelectionReasoning(trainingConfig, finalScoringMode, trainingScores, skippedScores, best, args)

        if (best != null) {
            lastSelectionSource = SelectionSource.ANALYSIS
            return best.name
        }

        // Analysis produced no winning training. Pick a fallback and log which branch fired so that
        // a downstream `Selected Training: X` is never preceded by an unexplained "no training selected".
        if (forceSelection) {
            val topSkipped = highestScoredReadableSkip(skippedScores)
            if (topSkipped != null) {
                val pick = topSkipped.key
                val mainGain = pick.statGains[pick.name] ?: 0
                MessageLog.i(
                    TAG,
                    "[TRAINING] Analysis rejected all trainings. forceSelection=true → picking highest-scored REJECTED training: " +
                        "${pick.name} (score=${String.format("%.2f", topSkipped.value)}, fail=${pick.failureChance}%, mainGain=$mainGain). " +
                        "This selection will execute despite analysis rejection.",
                )
                lastSelectionSource = SelectionSource.FORCED_FROM_SKIPPED
                return pick.name
            }
            val defaulted = trainingMap.keys.firstOrNull { it !in effectiveBlacklist() }
            MessageLog.i(
                TAG,
                "[TRAINING] Analysis produced no scored entries. forceSelection=true → defaulting to first non-blacklisted training: ${defaulted ?: "none available"}.",
            )
            lastSelectionSource = SelectionSource.FORCED_DEFAULT
            return defaulted
        }

        val unforced = trainingMap.keys.firstOrNull { it !in effectiveBlacklist() }
        MessageLog.i(
            TAG,
            "[TRAINING] Analysis returned no winning training. forceSelection=false → returning first non-blacklisted training: ${unforced ?: "none available"}. Caller decides whether to execute.",
        )
        lastSelectionSource = SelectionSource.UNFORCED_DEFAULT
        return unforced
    }

    /**
     * Log detailed selection reasoning and training analysis results for debugging.
     *
     * This method combines scoring context, training details, and selection explanation into a single output.
     *
     * @param config The current [TrainingConfig] used for scoring.
     * @param scoringMode The name of the scoring algorithm that was used.
     * @param scores Map of training options to their calculated scores.
     * @param skippedScores Map of skipped training options to their calculated scores.
     * @param selected The training option that was selected, or null if none.
     */
    private fun logSelectionReasoning(
        config: TrainingConfig,
        scoringMode: TrainingScoringMode,
        scores: Map<TrainingOption, Double>,
        skippedScores: Map<TrainingOption, Double>,
        selected: TrainingOption?,
        args: Map<String, Any?> = emptyMap(),
    ) {
        val sb = StringBuilder()
        sb.appendLine("\n========== Training Analysis Results ==========")

        // Show scoring context.
        val scoringSuffix = if (scoringMode == TrainingScoringMode.STAT_EFFICIENCY && config.scoring.useMarginalRatingScoring) " [marginal rating]" else ""
        sb.appendLine("Scoring Mode: ${scoringMode.label}$scoringSuffix")
        sb.appendLine("Current Date: ${campaign.date}")

        // Show current stats.
        val currentStats = config.currentStats
        val statNames = StatName.entries
        val currentStatsFormatted =
            statNames.joinToString(", ") {
                "${it.name.lowercase().replaceFirstChar { char -> char.titlecase() }}=${currentStats[it]}"
            }
        sb.appendLine("Current Stats: $currentStatsFormatted")

        // Show stat targets for context.
        val targets = config.statTargets
        val preferredDistance = campaign.trainee.trackDistance
        val phaseLabel =
            when (config.currentDate.year) {
                DateYear.JUNIOR -> "Junior → Classic milestone ~$classicMilestonePct%"
                DateYear.CLASSIC -> "Classic → Senior milestone ~$seniorMilestonePct%"
                DateYear.SENIOR -> "Senior → Stat targets (100%)"
            }

        val targetsFormatted =
            statNames.joinToString(", ") {
                "${it.name.lowercase().replaceFirstChar { char -> char.titlecase() }}=${targets[it]}"
            }
        if (config.disableStatTargets) {
            sb.appendLine("Stat Targets: Disabled (training toward the per-stat caps): $targetsFormatted")
        } else {
            sb.appendLine("Stat Targets ($preferredDistance) [$phaseLabel]: $targetsFormatted")
        }

        // Compute completion percentages for each stat.
        val completionPercentages =
            StatName.entries.associateWith { statName ->
                val current = currentStats[statName] ?: 0
                val target = targets[statName] ?: 600
                val pct = if (target > 0) (current.toDouble() / target * 100.0) else 100.0
                String.format("%.0f%%", pct)
            }
        sb.appendLine("Completion: ${completionPercentages.entries.joinToString(", ") { "${it.key}=${it.value}" }}")
        sb.appendLine("")

        // Print individual training details.
        appendTrainingDetails(sb, config.blacklist, selected)

        // Combine regular and skipped scores for the selection explanation.
        val allScores = scores.map { Triple(it.key, it.value, false) } + skippedScores.map { Triple(it.key, it.value, true) }
        val sortedScores = allScores.sortedBy { it.first.name.ordinal }

        // Add selection explanation if a training was selected.
        if (selected != null) {
            sb.appendLine("")
            sb.appendLine("--- Selection Explanation ---")

            // Sort scores to find the selected training and its relative performance.
            val scoreRanked = allScores.filter { !it.third }.sortedByDescending { it.second }
            val selectedScore = scoreRanked.firstOrNull { it.first == selected }?.second ?: 0.0
            val secondBest = scoreRanked.getOrNull(1)

            // Provide specific reasoning based on mode and training properties.
            val keyFactors = mutableListOf<String>()

            // Per-mode key factors. The dispatch is keyed on the same mode enum the scorer used, so the explanation always matches the scorer that ran.
            keyFactors.addAll(getKeyFactors(scoringMode, config, selected, args))

            // Global key factors.
            witOnlyKeyFactor(selected.name, scores.keys.map { it.name }.toSet(), anySkipped = skippedScores.isNotEmpty(), energy = campaign.trainee.energy)?.let { keyFactors.add(it) }

            if (selected.numSkillHints > 0) {
                keyFactors.add("Provides ${selected.numSkillHints} skill hint(s).")
            }

            selected.relationshipBars.forEach { bar ->
                if (bar.isTrainerSupport && bar.trainerName != null) {
                    keyFactors.add("${bar.trainerName} is present (special trainer bonus).")
                }
            }

            if (selected.relationshipBars.size >= 3) {
                keyFactors.add("Multiple relationship bars present (${selected.relationshipBars.size}).")
            }

            if (selected.failureChance > maximumFailureChance) {
                // Name the exemption that actually raised the ceiling for this training. Order follows how the gate resolves it: a ready burst raises it most, then Riskier Training, then
                // the Wit exemption (which the gate checks after risky), then a Finals force-pick. The generic tail covers any remaining bypass such as an active Good-Luck Charm.
                val riskyApplied = riskyExemptFromFailureChance(selected.mainStatGain, enableRiskyTraining, riskyTrainingMinStatGain)
                val witApplied = witExemptFromFailureChance(selected.name, selected.mainStatGain, enableWitOverRest, witOverRestMinStatGain) && witOverRestMaxFailureChance > maximumFailureChance
                val witRainbowApplied = witRainbowExemptFromFailureChance(selected.name, selected.numRainbow, selected.mainStatGain)
                val reason =
                    when {
                        selected.isBurstReady -> "a ready Spirit Explosion gauge raised its failure-chance limit"
                        riskyApplied -> "Riskier Training raised its limit to $riskyTrainingMaxFailureChance% for its main stat gain of ${selected.mainStatGain}"
                        witApplied -> "the Wit exemption raised its limit to ${maxOf(maximumFailureChance, witOverRestMaxFailureChance)}%"
                        witRainbowApplied -> "rainbow Wit (${selected.numRainbow} rainbows, +${selected.mainStatGain} main) raised its limit to ${maxOf(maximumFailureChance, WIT_RAINBOW_MAX_FAILURE_CHANCE)}%"
                        campaign.checkFinals() -> "the Finals bypasses the failure-chance limit"
                        else -> "an exemption raised the failure-chance limit"
                    }
                keyFactors.add("Selected despite ${selected.failureChance}% failure chance ($reason).")
            }

            // Output ranking reasoning if a runner-up exists.
            if (secondBest != null) {
                sb.appendLine(formatSelectionRankingLine(selected.name, selectedScore, secondBest.first.name, secondBest.second, scoringMode.label, skippedScores.size))
            } else {
                // Only one training available - clarify reasons.
                val numSkipped = skippedScores.size
                val numBlacklisted = config.blacklist.filterNotNull().size
                val reasons = mutableListOf<String>()
                if (numSkipped > 0) reasons.add("$numSkipped skipped due to high failure chance")
                if (numBlacklisted > 0) reasons.add("$numBlacklisted blacklisted")
                if (reasons.isNotEmpty()) {
                    sb.appendLine("${selected.name} was the only available training (${reasons.joinToString(", ")}).")
                } else {
                    sb.appendLine("${selected.name} was the only available training.")
                }
            }

            // Output all collected key factors.
            keyFactors.forEach { factor ->
                sb.appendLine("Key factor: $factor")
            }

            // Structured decision trace (verbose channel, additive - not consumed by the frontend log parsers) plus a per-factor breakdown for stat-efficiency picks.
            sb.appendLine(formatDecisionTrace(scoringMode.label, selected.name, scores.mapKeys { it.key.name }))
            if (scoringMode == TrainingScoringMode.STAT_EFFICIENCY) {
                sb.appendLine(formatScoreBreakdown(selected.name, rawTrainingScoreComponents(config, selected)))
                secondBest?.let { sb.appendLine(formatScoreBreakdown(it.first.name, rawTrainingScoreComponents(config, it.first))) }
            }
        } else if (scores.isNotEmpty() || skippedScores.isNotEmpty()) {
            sb.appendLine("")
            sb.appendLine("--- Selection Explanation ---")
            val numSkipped = skippedScores.size
            val numBlacklisted = config.blacklist.filterNotNull().size
            val reasons = mutableListOf<String>()
            if (numSkipped > 0) {
                val skipReasons = skippedTrainingMap.values.mapNotNull { it.skipReason }.distinct()
                if (skipReasons.isNotEmpty()) {
                    reasons.add("$numSkipped skipped due to: ${skipReasons.joinToString(", ")}")
                } else {
                    reasons.add("$numSkipped skipped due to high failure chance")
                }
            }
            if (numBlacklisted > 0) reasons.add("$numBlacklisted blacklisted")
            if (restrictedTrainingNames.isNotEmpty()) reasons.add("${restrictedTrainingNames.size} restricted")

            if (reasons.isNotEmpty()) {
                sb.appendLine("No training was selected (${reasons.joinToString(", ")}).")
            } else {
                sb.appendLine("No training was selected.")
            }
        }

        // Only show the manual stat correction notice if there were actually any corrections.
        val anyCorrections = scores.keys.any { it.correctedStats.isNotEmpty() } || skippedScores.keys.any { it.correctedStats.isNotEmpty() }
        if (anyCorrections) {
            sb.appendLine("* means manual stat correction")
        }

        sb.appendLine("================================================")
        MessageLog.v(TAG, sb.toString())
    }

    /**
     * Append training details for all analyzed trainings to the provided [StringBuilder].
     *
     * @param sb The [StringBuilder] to append details to.
     * @param blacklist List of stat trainings that were ignored.
     * @param selected The training option that was selected, or null if none.
     */
    private fun appendTrainingDetails(sb: StringBuilder, blacklist: List<StatName?> = emptyList(), selected: TrainingOption? = null) {
        if (trainingMap.isEmpty() && skippedTrainingMap.isEmpty()) {
            if (!needsEnergyRecovery) {
                sb.appendLine("Could not confirm bot is on the Training screen. No analysis performed.")
            } else if (trainWitDuringFinale && campaign.checkFinals()) {
                sb.appendLine("Energy recovery needed. No analysis performed. Bot will force Wit training during Finale.")
            } else {
                sb.appendLine("Energy recovery needed. No analysis performed.")
            }
            return
        }

        sb.appendLine("--- Training Details ---")

        val allStats = StatName.entries
        for (statName in allStats) {
            val training = trainingMap[statName]
            val skipped = skippedTrainingMap[statName]
            val isBlacklisted = statName in blacklist

            when {
                training != null -> {
                    val isSelected = training == selected
                    appendSingleTrainingDetails(sb, training, isSelected, false)
                }

                skipped != null -> {
                    appendSingleTrainingDetails(sb, skipped, isSelected = false, isSkipped = true)
                }

                isBlacklisted -> {
                    sb.appendLine("[$statName] BLACKLISTED")
                }

                else -> {
                    sb.appendLine("[$statName] NOT ANALYZED (Insufficient energy or other skip)")
                }
            }
        }
    }

    /**
     * Append details for a single training option to the provided [StringBuilder].
     *
     * @param sb The [StringBuilder] to append details to.
     * @param training The [TrainingOption] to detail.
     * @param isSelected Whether this training was the selected one.
     * @param isSkipped Whether this training was skipped due to thresholds.
     */
    private fun appendSingleTrainingDetails(sb: StringBuilder, training: TrainingOption, isSelected: Boolean, isSkipped: Boolean) {
        // Build the basic training info line with optional selected indicator.
        val selectedIndicator = if (isSelected) " <---- SELECTED" else ""
        val skippedIndicator = if (isSkipped) " (SKIPPED)" else ""

        // Create a formatted string for stat gains, appending an asterisk to any corrected stats.
        val formattedStatGains =
            training.statGains.toSortedMap(compareBy { it.ordinal }).map { (stat, gain) ->
                if (stat in training.correctedStats) {
                    "$stat=$gain*"
                } else {
                    "$stat=$gain"
                }
            }.joinToString(", ", "{", "}")

        val levelInfo = training.trainingLevel?.let { ", level=Lvl $it" } ?: ""
        val spInfo = if (training.skillPointGain > 0) ", sp=${training.skillPointGain}" else ""
        val basicInfo = "${training.name} Training: stats=$formattedStatGains$spInfo, fail=${training.failureChance}%, rainbows=${training.numRainbow}$levelInfo$skippedIndicator$selectedIndicator"
        sb.appendLine(basicInfo)

        // Print relationship bars if any.
        if (training.relationshipBars.isNotEmpty()) {
            val barsSummary =
                training.relationshipBars.mapIndexed { index, bar ->
                    val trainerLabel = if (bar.isTrainerSupport && bar.trainerName != null) "[${bar.trainerName}]" else ""
                    "#${index + 1}:${bar.dominantColor}(${String.format("%.0f", bar.fillPercent)}%)$trainerLabel"
                }.joinToString(", ")
            sb.appendLine("  -> Relationship bars: $barsSummary")
        }

        // Print scenario-specific extra data.
        for (line in getExtraLogFields(training)) {
            sb.appendLine("  -> $line")
        }

        // Print skill hints if any.
        if (training.numSkillHints > 0) {
            sb.appendLine("  -> Skill hints: ${training.numSkillHints}")
        }
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////

    /**
     * Handle the training process for the current turn.
     *
     * This method orchestrates the identifying, analyzing, recommending, and executing of training.
     *
     * @param forceStat Optional stat name to force the bot to perform regardless of analysis.
     * @return The name of the training that was executed, or null if none.
     */
    fun handleTraining(forceStat: StatName? = null): StatName? {
        MessageLog.v(TAG, "\n********************")
        MessageLog.v(TAG, "[TRAINING] Starting Training process on ${campaign.date}.")
        val startTime = System.currentTimeMillis()
        var trainingSelected: StatName? = null

        // Enter the Training screen.
        if (ButtonTraining.click(game.imageUtils)) {
            // Upon going to the training screen, there is a short animation
            // on the training header icon. We need to make sure this is finished
            // before we can properly begin analyzing the screen.
            game.wait(0.5)
            // Acquire the percentages and stat gains for each training.
            analyzeTrainings()
            // A scenario side-action can change the screen (Grandmasters absorbing a Divine Wisdom), so the facilities are read again.
            // The cache holds this turn's pre-absorb reads, so it is cleared first or the re-read would just return it.
            if (hintTrainingExecuted == null && onTrainingsAnalyzed()) {
                clearAnalysisCache()
                analyzeTrainings()
            }
            val hintStat = hintTrainingExecuted
            trainingSelected =
                when {
                    hintStat != null -> hintStat
                    forceStat != null -> {
                        MessageLog.i(TAG, "[TRAINING] forceStat override active - selecting $forceStat without running recommendTraining.")
                        forceStat
                    }
                    else -> confirmPickedFailureChance(recommendTraining())
                }

            // The hint taps already started their training, so backing out or tapping again would land on its animation.
            if (hintStat == null && trainingMap.isEmpty()) {
                // Check if we should force Wit training during the Finale instead of recovering energy.
                // Always force Wit on the last training turn since recovering energy then is completely useless.
                val bIsLastTrainingTurn = campaign.date.day == campaign.lastTrainingTurn
                if ((trainWitDuringFinale && campaign.checkFinals()) || bIsLastTrainingTurn) {
                    val finaleReason =
                        if (bIsLastTrainingTurn) {
                            MessageLog.v(TAG, "[TRAINING] It is the last training turn. Forcing Wit training instead of recovering energy since resting provides zero benefit now.")
                            "Last training turn ${campaign.lastTrainingTurn}: forcing WIT via direct button click (resting on the last training turn is wasteful)"
                        } else {
                            MessageLog.v(TAG, "[TRAINING] There is not enough energy for training to be done but the setting to train Wit during the Finale is enabled. Forcing Wit training...")
                            "Finale forced WIT (trainWitDuringFinale enabled and day>72, no other training viable)"
                        }
                    // Directly attempt to tap Wit training.
                    if (trainingButtons.getValue(StatName.WIT).click(game.imageUtils, taps = 3)) {
                        game.waitForLoading()
                        MessageLog.v(TAG, "[TRAINING] Successfully forced Wit training during the Finale instead of recovering energy.")
                        val (finalePickFail, finalePickGains) = pickedStatDetails(StatName.WIT)
                        campaign.decisionTracer.recordTrainingSelection(
                            selected = StatName.WIT,
                            source = SelectionSource.FORCED_DEFAULT,
                            reason = finaleReason,
                            runnerUps = buildRunnerUps(StatName.WIT),
                            pickedFailureChance = finalePickFail,
                            pickedStatGains = finalePickGains,
                        )
                        firstTrainingCheck = false
                    } else {
                        MessageLog.w(TAG, "[WARN] handleTraining:: Could not find Wit training button. Falling back to recovering energy...")
                        campaign.decisionTracer.recordTrainingSelection(
                            selected = null,
                            source = lastSelectionSource,
                            reason = "$finaleReason - but WIT button click failed; falling back to energy recovery",
                            runnerUps = buildRunnerUps(null),
                        )
                        ButtonBack.click(game.imageUtils)
                        game.wait(1.0)
                        if (campaign.checkMainScreen()) {
                            campaign.decisionTracer.recordRecoveryExecuted(
                                action = "RECOVER_ENERGY",
                                reason = "Finale forced WIT button click failed; calling recoverEnergy() as fallback",
                            )
                            campaign.recoverEnergy()
                        } else {
                            MessageLog.w(TAG, "[WARN] handleTraining:: Could not head back to the Main screen in order to recover energy.")
                        }
                    }
                } else {
                    MessageLog.v(TAG, "[TRAINING] Backing out of Training and returning on the Main screen.")
                    ButtonBack.click(game.imageUtils)
                    game.wait(1.0)

                    if (campaign.checkMainScreen()) {
                        val recoverReason =
                            if (allTrainingsRestrictedOrBlacklisted) {
                                MessageLog.v(TAG, "[TRAINING] Will recover energy due to all available trainings being restricted or blacklisted.")
                                "All trainings restricted or blacklisted"
                            } else {
                                MessageLog.v(TAG, "[TRAINING] Will recover energy due to either failure chance was high enough to do so or no failure chances were detected via OCR.")
                                "Failure chance too high, or OCR detected no failure chances"
                            }
                        campaign.decisionTracer.recordTrainingSelection(
                            selected = null,
                            source = lastSelectionSource,
                            reason = "Empty training map ($recoverReason); recovering energy instead",
                            runnerUps = buildRunnerUps(null),
                        )
                        campaign.decisionTracer.recordRecoveryExecuted(
                            action = "RECOVER_ENERGY",
                            reason = recoverReason,
                        )
                        campaign.recoverEnergy()
                    } else {
                        MessageLog.w(TAG, "[WARN] handleTraining:: Could not head back to the Main screen in order to recover energy.")
                    }
                }
            } else {
                // Now select the training option with the highest weight. A hint turn skips the analysis, so the cache still holds the previous turn and only the hint's own read is current.
                val (pickFail, pickGains) = if (hintStat != null) hintTrainingFailureChance to null else pickedStatDetails(trainingSelected)
                campaign.decisionTracer.recordTrainingSelection(
                    selected = trainingSelected,
                    source =
                        when {
                            hintStat != null -> SelectionSource.SKILL_HINT
                            forceStat != null -> SelectionSource.FORCED_DEFAULT
                            else -> lastSelectionSource
                        },
                    reason =
                        when {
                            hintStat != null -> "Skill hint tapped during analysis, which trained $hintStat"
                            forceStat != null -> "Caller-supplied forceStat override - executing $forceStat without analyzer re-evaluation"
                            else -> "Selected by Training.handleTraining base flow (analyzer pick)"
                        },
                    runnerUps = if (hintStat != null) emptyList() else buildRunnerUps(trainingSelected),
                    pickedFailureChance = pickFail,
                    pickedStatGains = pickGains,
                )
                if (hintStat == null) executeTraining(trainingSelected)
                firstTrainingCheck = false
            }

            MessageLog.v(TAG, "[TRAINING] Training process completed. Total time: ${System.currentTimeMillis() - startTime}ms")
        } else {
            MessageLog.e(TAG, "[ERROR] handleTraining:: Cannot start the Training process. Moving on...")
        }
        MessageLog.v(TAG, "********************")
        return trainingSelected
    }

    /**
     * Reads the picked facility's failure chance again on a fresh frame before it is trained. A read taken while the bubble was still fading in once
     * gave 1% for a 32% facility, and the training failed. A higher re-read replaces the analyzed value and the pick is made again.
     *
     * @param picked The training the analysis picked, or null when none was picked.
     * @return The training to execute, or null when none is left.
     */
    private fun confirmPickedFailureChance(picked: StatName?): StatName? {
        var pick = picked
        // Each pass either confirms the pick or raises one facility's value, so the passes are bounded by the facility count.
        repeat(StatName.entries.size) {
            val stat = pick ?: return null
            val analyzed = cachedAnalysisResults?.find { it.name == stat } ?: return stat
            if (!iconTrainingHeaders[stat]!!.check(game.imageUtils) && !switchToFacility(stat)) return stat
            // The longer settle lets the bubble finish fading in, so this read cannot land mid-fade like the one it checks.
            // A re-read with no "%" sign is only a guess, so it cannot replace the analyzed value and drop a good pick.
            val reread = readFailureChance(stat, tries = 2, settleS = FAILURE_BUBBLE_SETTLE_S + 0.3, requirePercent = true)
            if (reread <= analyzed.failureChance) return stat
            MessageLog.w(TAG, "[WARN] confirmPickedFailureChance:: $stat failure chance re-read as $reread%, above the ${analyzed.failureChance}% analyzed. Picking again.")
            analyzed.failureChance = reread
            processAnalysisResults(cachedAnalysisResults!!, ignoreFailureChance = false, test = false)
            pick = recommendTraining()
        }
        return pick
    }

    /**
     * Looks up the failure chance and stat gains for the training that was picked this turn.
     * Feeds both the Decision Report `Pick:` line and the Run Analytics charts.
     *
     * @param picked The stat selected this turn. Null when no training was picked.
     * @param analysis Analyzed trainings to search. Defaults to the live cache. Trackblazer passes a snapshot since its cache is cleared mid-turn.
     * @param skipped Skipped trainings to fall back on. Defaults to the live map, with the same Trackblazer caveat as `analysis`.
     * @return A pair of (failure chance, stat gains) for the picked training, each null when neither source has an entry for it.
     */
    internal fun pickedStatDetails(
        picked: StatName?,
        analysis: List<TrainingAnalysisResult> = cachedAnalysisResults.orEmpty(),
        skipped: Map<StatName, TrainingOption> = skippedTrainingMap,
    ): Pair<Int?, Map<StatName, Int>?> {
        if (picked == null) return null to null
        analysis.firstOrNull { it.name == picked }?.let { return it.failureChance.takeIf { fc -> fc >= 0 } to it.statGains }
        skipped[picked]?.let { return it.failureChance.takeIf { fc -> fc >= 0 } to it.statGains }
        return null to null
    }

    /**
     * Builds the runner-up training list for the Decision Report from live analyzer state.
     * Mirrors the Trackblazer-private snapshot-based version, but reads `cachedAnalysisResults` / `skippedTrainingMap` directly
     * since the base flow (URA Finale, Unity Cup) does not re-analyze mid-turn the way Trackblazer does (no Reset Whistle path).
     *
     * @param picked The stat selected this turn (excluded from the runner-up list). Null when no training was picked.
     * @return One entry per non-picked, non-blacklisted training that the analyzer evaluated this turn.
     */
    fun buildRunnerUps(picked: StatName?): List<DecisionTracer.TrainingRunnerUp> {
        val analyzed = cachedAnalysisResults.orEmpty()
        val runnerUps = mutableListOf<DecisionTracer.TrainingRunnerUp>()
        StatName.entries.forEach { stat ->
            if (stat == picked) return@forEach
            // Blacklisted trainings are intentional user config, not a per-turn decision - omit so the report stays focused. In the Friendship window the effective blacklist is empty, so bonded blacklisted facilities still appear.
            if (stat in effectiveBlacklist()) return@forEach
            val skipEntry = skippedTrainingMap[stat]
            val analyzedEntry = analyzed.firstOrNull { it.name == stat }
            when {
                skipEntry != null ->
                    runnerUps.add(
                        DecisionTracer.TrainingRunnerUp(
                            stat = stat,
                            rejected = true,
                            reason = skipEntry.skipReason ?: "skipped (no reason recorded)",
                            failureChance = skipEntry.failureChance,
                            statGains = skipEntry.statGains,
                        ),
                    )
                analyzedEntry != null ->
                    runnerUps.add(
                        DecisionTracer.TrainingRunnerUp(
                            stat = stat,
                            rejected = false,
                            reason = "considered by analyzer but lost to selection",
                            failureChance = analyzedEntry.failureChance.takeIf { it >= 0 },
                            statGains = analyzedEntry.statGains,
                        ),
                    )
            }
        }
        return runnerUps
    }

    /**
     * Execute the selected training by clicking the corresponding button and handling popups.
     *
     * @param trainingSelected The name of the training to execute.
     */
    fun executeTraining(trainingSelected: StatName?) {
        MessageLog.v(TAG, "[TRAINING] Now starting process to execute $trainingSelected training...")

        if (trainingSelected != null) {
            MessageLog.v(TAG, "[TRAINING] Executing the $trainingSelected Training.\n")

            // Check if this training is a rainbow training that exceeds the stat cap buffer.
            val training = trainingMap[trainingSelected]
            if (training != null && training.numRainbow > 0) {
                val currentStat = campaign.trainee.stats.asMap()[trainingSelected] ?: 0
                val potentialStat = currentStat + (training.statGains[trainingSelected] ?: 0)
                val statCap = getCurrentStatCap(trainingSelected)
                val finaleBonus = getFinaleStatBonus(campaign.date.day)
                val effectiveStatCap = statCap - 100 - finaleBonus

                if ((currentStat >= effectiveStatCap || potentialStat >= effectiveStatCap) && trainingSelected !in statsTrainedOverBuffer) {
                    MessageLog.v(TAG, "[TRAINING] [$trainingSelected] One-time stat cap buffer allowance used for this stat.")
                    statsTrainedOverBuffer.add(trainingSelected)
                }
            }

            // These values are hardcoded and exhaustive. A KeyError would be a programmer error.
            val trainingButton: ComponentInterface = trainingButtons[trainingSelected]!!
            // The triple tap and the scheduled-race OK must land together, so a pause waits until both are done.
            BotHold.deferPause {
                trainingButton.click(game.imageUtils, taps = 3)
                game.wait(game.dialogWaitDelay)

                // Dismiss any popup warning about a scheduled race.
                ButtonOk.click(game.imageUtils, region = game.imageUtils.regionMiddle)
            }
            game.waitForLoading()

            MessageLog.v(TAG, "[TRAINING] Process to execute training completed.")
        } else {
            MessageLog.v(TAG, "[TRAINING] Conditions have not been met so training will not be done.")
        }

        // Now reset the Training maps and analysis cache.
        clearAnalysisCache()
    }
}
