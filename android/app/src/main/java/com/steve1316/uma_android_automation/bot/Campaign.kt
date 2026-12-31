package com.steve1316.uma_android_automation.bot

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.steve1316.automation_library.utils.BotHold
import com.steve1316.automation_library.utils.BotService
import com.steve1316.automation_library.utils.DiscordUtils
import com.steve1316.automation_library.utils.ImageUtils.ScaleConfidenceResult
import com.steve1316.automation_library.utils.MemoryLog
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.uma_android_automation.bot.career_setup.CareerCompletion
import com.steve1316.uma_android_automation.bot.career_setup.CareerSetup
import com.steve1316.uma_android_automation.bot.career_setup.CareerSetupSettings
import com.steve1316.uma_android_automation.bot.career_setup.LegacyPicker
import com.steve1316.uma_android_automation.bot.solver.Heuristic
import com.steve1316.uma_android_automation.bot.solver.SmartRaceSolverIntegration
import com.steve1316.uma_android_automation.components.ButtonBack
import com.steve1316.uma_android_automation.components.ButtonCancel
import com.steve1316.uma_android_automation.components.ButtonCareerEndSkills
import com.steve1316.uma_android_automation.components.ButtonChangeRunningStyle
import com.steve1316.uma_android_automation.components.ButtonClawMachine
import com.steve1316.uma_android_automation.components.ButtonClawMachineOk
import com.steve1316.uma_android_automation.components.ButtonClose
import com.steve1316.uma_android_automation.components.ButtonCompleteCareer
import com.steve1316.uma_android_automation.components.ButtonDetails
import com.steve1316.uma_android_automation.components.ButtonEventProgressChevron
import com.steve1316.uma_android_automation.components.ButtonHomeFansInfo
import com.steve1316.uma_android_automation.components.ButtonHomeFullStats
import com.steve1316.uma_android_automation.components.ButtonInfirmary
import com.steve1316.uma_android_automation.components.ButtonInheritance
import com.steve1316.uma_android_automation.components.ButtonNext
import com.steve1316.uma_android_automation.components.ButtonNextRaceEnd
import com.steve1316.uma_android_automation.components.ButtonOk
import com.steve1316.uma_android_automation.components.ButtonRace
import com.steve1316.uma_android_automation.components.ButtonRaceStrategyEnd
import com.steve1316.uma_android_automation.components.ButtonRaceStrategyFront
import com.steve1316.uma_android_automation.components.ButtonRaceStrategyLate
import com.steve1316.uma_android_automation.components.ButtonRaceStrategyPace
import com.steve1316.uma_android_automation.components.ButtonRaces
import com.steve1316.uma_android_automation.components.ButtonRecreation
import com.steve1316.uma_android_automation.components.ButtonRest
import com.steve1316.uma_android_automation.components.ButtonRestAndRecreation
import com.steve1316.uma_android_automation.components.ButtonSkills
import com.steve1316.uma_android_automation.components.ButtonSkip
import com.steve1316.uma_android_automation.components.ButtonTraining
import com.steve1316.uma_android_automation.components.ButtonTryAgain
import com.steve1316.uma_android_automation.components.ButtonUnityCupRace
import com.steve1316.uma_android_automation.components.ComponentInterface
import com.steve1316.uma_android_automation.components.DialogChooseRecreationPartner
import com.steve1316.uma_android_automation.components.DialogInterface
import com.steve1316.uma_android_automation.components.DialogUmamusumeDetails
import com.steve1316.uma_android_automation.components.DialogUtils
import com.steve1316.uma_android_automation.components.IconDialogScrollListBottomRight
import com.steve1316.uma_android_automation.components.IconDialogScrollListTopLeft
import com.steve1316.uma_android_automation.components.IconGoalRibbon
import com.steve1316.uma_android_automation.components.IconInfirmaryEventHeader
import com.steve1316.uma_android_automation.components.IconOneFreePerDayTooltip
import com.steve1316.uma_android_automation.components.IconRaceDayRibbon
import com.steve1316.uma_android_automation.components.IconRaceNotEnoughFans
import com.steve1316.uma_android_automation.components.IconRecreationDate
import com.steve1316.uma_android_automation.components.IconRecreationDateOpen
import com.steve1316.uma_android_automation.components.IconTazuna
import com.steve1316.uma_android_automation.components.IconTrainingEventHorseshoe
import com.steve1316.uma_android_automation.components.LabelEnergy
import com.steve1316.uma_android_automation.components.LabelEventProgress
import com.steve1316.uma_android_automation.components.LabelOrdinaryCuties
import com.steve1316.uma_android_automation.components.LabelRecreationDateComplete
import com.steve1316.uma_android_automation.components.LabelRecreationUmamusume
import com.steve1316.uma_android_automation.components.LabelScheduledRace
import com.steve1316.uma_android_automation.components.LabelStatTableHeaderSkillPoints
import com.steve1316.uma_android_automation.components.LabelUmamusumeClassFans
import com.steve1316.uma_android_automation.types.BoundingBox
import com.steve1316.uma_android_automation.types.ConditionList
import com.steve1316.uma_android_automation.types.DateMonth
import com.steve1316.uma_android_automation.types.DatePhase
import com.steve1316.uma_android_automation.types.DateYear
import com.steve1316.uma_android_automation.types.FanCountClass
import com.steve1316.uma_android_automation.types.GameDate
import com.steve1316.uma_android_automation.types.Mood
import com.steve1316.uma_android_automation.types.RaceGrade
import com.steve1316.uma_android_automation.types.RunningStyle
import com.steve1316.uma_android_automation.types.SkillList
import com.steve1316.uma_android_automation.types.StatName
import com.steve1316.uma_android_automation.types.TrackDistance
import com.steve1316.uma_android_automation.types.TrackSurface
import com.steve1316.uma_android_automation.types.Trainee
import com.steve1316.uma_android_automation.utils.LogStreamServer
import com.steve1316.uma_android_automation.utils.ScreenshotArchive
import com.steve1316.uma_android_automation.utils.ScrollList
import com.steve1316.uma_android_automation.utils.createDialogScrollList
import com.steve1316.uma_android_automation.utils.parseFanCount
import com.steve1316.uma_android_automation.utils.screenGray
import com.steve1316.uma_scoring.RankAptitudes
import com.steve1316.uma_scoring.SkillScoreInput
import com.steve1316.uma_scoring.estimateRank
import com.steve1316.uma_scoring.statScore
import org.opencv.core.Point
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Stop reason when the bot cannot find a known career screen while recovering after a pause. */
private const val STUCK_AFTER_RESUME_REASON = "Could not find a known career screen after resume"

/** Max consecutive times closing `scheduled_race_available` while not loading before bailing out to the career loop. */
internal const val MAX_SCHEDULED_RACE_CLOSE_ATTEMPTS = 3

/** Pure guard for repeated `scheduled_race_available` closes while not loading. */
internal fun shouldBailOutScheduledRaceDialog(consecutiveCloses: Int, maxCloses: Int = MAX_SCHEDULED_RACE_CLOSE_ATTEMPTS): Boolean = consecutiveCloses >= maxCloses

/** Formats a single greppable `[CAREER_END]` summary line for comparing scoring changes across runs. */
internal fun formatCareerEndSummary(
    result: TaskResult,
    traineeName: String,
    scenario: String,
    turn: Int?,
    fans: Int,
    stats: Trainee.Companion.Stats,
    skillPoints: Int,
    estRankLabel: String? = null,
    estScore: Int? = null,
): String =
    buildString {
        val outcome = if (result is TaskResult.Success) "COMPLETE" else "FAIL"
        val cleanName = traineeName.ifBlank { "unknown" }.replace(Regex("\\s+"), "_")
        val cleanScenario = scenario.ifBlank { "unknown" }.replace(Regex("\\s+"), "_")
        val statScoreSum = statScore(stats.speed) + statScore(stats.stamina) + statScore(stats.power) + statScore(stats.guts) + statScore(stats.wit)
        append("[CAREER_END] result=").append(outcome)
        append(" trainee=").append(cleanName)
        append(" scenario=").append(cleanScenario)
        append(" turn=").append(turn?.toString() ?: "unknown")
        append(" fans=").append(fans)
        append(" spd=").append(stats.speed)
        append(" sta=").append(stats.stamina)
        append(" pwr=").append(stats.power)
        append(" grt=").append(stats.guts)
        append(" wit=").append(stats.wit)
        append(" skillPts=").append(skillPoints)
        append(" statScore=").append(statScoreSum)
        if (estRankLabel != null && estScore != null) {
            append(" estRank=").append(estRankLabel)
            append(" estScore=").append(estScore)
        }
    }

/** How many Main screen passes in a row can read the same turn before the game is treated as frozen. Taps on a frozen game do nothing, so the turn never moves. */
private const val FROZEN_TURN_LIMIT = 30

/** Every career debug test's setting key, across Campaign and the scenarios, so a Dailies run can tell when one is armed for the wrong run mode. */
val CAREER_DEBUG_TEST_KEYS: Set<String> =
    setOf(
        "debugMode_startTemplateMatchingTest",
        "debugMode_startSingleTrainingOCRTest",
        "debugMode_startComprehensiveTrainingOCRTest",
        "debugMode_startRaceListDetectionTest",
        "debugMode_startMainScreenUpdateTest",
        "debugMode_startScrollBarDetectionTest",
        "debugMode_startUmamusumeDetailsReadTest",
        "debugMode_startSkillListBuyTest",
        "debugMode_startRainbowDetectionTest",
        "debugMode_startLegacySparkReaderTest",
        "debugMode_startCareerSetupTest",
        "debugMode_startSpiritGaugeDetectionTest",
        "debugMode_startTrackblazerRaceSelectionTest",
        "debugMode_startTrackblazerInventorySyncTest",
        "debugMode_startTrackblazerBuyItemsTest",
        "debugMode_startGrandLiveTokenGainTest",
    )

/** Defines an exception for breaking from the main loop when conditions are met.
 *
 * @param message A helpful message describing what breakpoint we hit.
 */
class CampaignBreakpointException(message: String) : Exception(message)

/** Defines an enum representing the various actions the bot can take when at the Main screen.
 */
enum class MainScreenAction {
    /** Indicates a racing action. */
    RACE,

    /** Indicates a training action. */
    TRAIN,

    /** Indicates a resting action. */
    REST,

    /** Indicates a mood recovery action. */
    RECOVER_MOOD,

    /** Indicates a recreation/dating outing action. */
    DATE,

    /** Indicates no action. */
    NONE,
}

// Position of the "Group Event Progress X/Y" text relative to the right edge of the matched "Group Event Progress" pill ([LabelEventProgress]), for OCR. Tune if the "GroupEventProgress" debug crop misses the digits.
private const val GROUP_PROGRESS_GAP_X = 15
private const val GROUP_PROGRESS_WIDTH = 120

// Number of half-second polls to wait for the Try Again dialog to leave the screen after clicking it.
// It normally goes within a poll or two, so this is just headroom for a slow tap or a laggy transition.
private const val TRY_AGAIN_DIALOG_CLOSE_ATTEMPTS = 20

/**
 * Whether mood recovery should be skipped because the career is about to end. Recovering mood with at most three training turns left wastes one of them, so the bot should train or
 * race instead. In the URA Finale that window is the whole finale (turns 73-75). In Grandmasters it is turns 75-77, since turns 73 and 74 still leave enough training to repay it.
 * Pure so it is unit-testable without a live Campaign.
 *
 * @param day The current turn.
 * @param lastTrainingTurn The scenario's last training turn: 75 for the URA Finale, 77 for Grandmasters.
 * @return True when three or fewer training turns remain and mood recovery should be skipped.
 */
internal fun shouldSkipMoodRecoveryForFinale(day: Int, lastTrainingTurn: Int = 75): Boolean = day >= lastTrainingTurn - 2

/**
 * Whether Stop Before Finals should stop on this turn. Pure so it is unit-testable without a live Campaign.
 *
 * @param day The current turn.
 * @param stopDay The scenario's stop turn: 72 before the URA Finale, 73 in Grandmasters so the SWBC on turn 72 is still played.
 * @return True when the current turn is the stop turn.
 */
internal fun shouldStopBeforeFinals(day: Int, stopDay: Int): Boolean = day == stopDay

/**
 * Whether the `preFinals` skill plan should run on this turn. Pure so it is unit-testable without a live Campaign.
 *
 * @param day The current turn.
 * @param preFinalsDay The scenario's pre-finals turn: 72 before the URA Finale, 78 on the Grandmasters final race day.
 * @param bHandled Whether the plan already ran this career.
 * @param bEnabled Whether the user enabled the plan.
 * @return True when the plan is enabled, has not run yet, and this is its turn.
 */
internal fun isPreFinalsPlanDue(day: Int, preFinalsDay: Int, bHandled: Boolean, bEnabled: Boolean): Boolean = bEnabled && !bHandled && day == preFinalsDay

/**
 * Parses a mood-recovery-floor setting name into a [Mood]. The floor is the mood the trainee must be below before recovery is attempted, so a higher floor recovers more eagerly.
 * Unknown values fall back to [Mood.GOOD], which matches the default recover-below-Good behavior. Pure so it is unit-testable without a live Campaign.
 *
 * @param name The setting string ("GOOD", "NORMAL", or "BAD").
 * @return The parsed floor, or [Mood.GOOD] when the name is not recognized.
 */
internal fun parseMoodRecoveryFloor(name: String): Mood =
    when (name.uppercase()) {
        "NORMAL" -> Mood.NORMAL
        "BAD" -> Mood.BAD
        else -> Mood.GOOD
    }

/**
 * Resolves the pre-summer preparation action. Before summer training the trainee wants full energy and a Great mood, so this rests when energy is low, recovers mood when it is not yet
 * Great, and otherwise trains (Wit). Pure so the priority is unit-testable without a live Campaign.
 *
 * @param energy The trainee's current energy percentage.
 * @param mood The trainee's current mood.
 * @param firstTrainingCheck Whether this is the first training check of the turn, which defers mood recovery in favor of training.
 * @return The chosen pre-summer action.
 */
internal fun resolvePreSummerAction(energy: Int, mood: Mood, firstTrainingCheck: Boolean): MainScreenAction =
    when {
        energy < 70 -> MainScreenAction.REST
        mood < Mood.GREAT && !firstTrainingCheck -> MainScreenAction.RECOVER_MOOD
        else -> MainScreenAction.TRAIN
    }

/**
 * Whether the trainee is below the user's minimum-energy-to-train floor and should rest. Without this, energy only ever forces a rest indirectly: a low-energy turn raises every failure
 * chance until the whole training map is filtered out. The floor makes that an explicit choice. Summer camp and the finale are exempt because those turns are worth more than the energy
 * they cost - the finale especially, where energy does not affect race performance and resting simply throws the turn away. Pure so the floor is unit-testable without a live Campaign.
 *
 * @param energy The trainee's current energy percentage.
 * @param minEnergyToTrain The floor below which the bot rests. 0 disables the floor entirely.
 * @param isSummer Whether it is currently a summer turn.
 * @param isFinals Whether the finale is underway.
 * @return True when the bot should rest purely because energy is too low.
 */
internal fun shouldRestForLowEnergy(energy: Int, minEnergyToTrain: Int, isSummer: Boolean, isFinals: Boolean): Boolean =
    minEnergyToTrain > 0 && !isSummer && !isFinals && energy < minEnergyToTrain

/**
 * Whether the G1-day preference should peek at the training screen this turn. On a G1 race day the bot would normally take the free race, so this runs only when the feature is enabled,
 * the trainee is past Junior year, it is not summer or the finale, energy clears the extra-racing floor, and a G1 race is actually available. Pure so the gate is unit-testable.
 *
 * @param enabled Whether the G1-day preference setting is turned on.
 * @param year The trainee's current career year.
 * @param isSummer Whether it is currently a summer turn (trainings differ and racing is skipped).
 * @param isFinals Whether the finale is underway.
 * @param energy The trainee's current energy percentage.
 * @param minEnergy The extra-racing energy floor the trainee must clear to bother evaluating trainings.
 * @param hasG1Race Lazily whether a G1 race is scheduled for the current turn. Evaluated last so the SQLite race lookup only runs once the cheap gates (enabled/year/summer/finale/energy) pass.
 * @return True when the pre-screen should enter the training screen to compare a rainbow training against the race.
 */
internal fun shouldRunG1DayPreScreen(enabled: Boolean, year: DateYear, isSummer: Boolean, isFinals: Boolean, energy: Int, minEnergy: Int, hasG1Race: () -> Boolean): Boolean =
    enabled && year > DateYear.JUNIOR && !isSummer && !isFinals && energy >= minEnergy && hasG1Race()

/**
 * Whether a rainbow training is strong enough to stay and train instead of taking the G1 race. The best training's rainbow count must meet the configured threshold. Pure and testable.
 *
 * @param bestNumRainbow The highest rainbow count across the analyzed trainings this turn.
 * @param minRainbowCount The minimum rainbow count that justifies training over racing.
 * @return True when the best training should be trained rather than skipping to the race.
 */
internal fun g1DayPrefersTraining(bestNumRainbow: Int, minRainbowCount: Int): Boolean = bestNumRainbow >= minRainbowCount

/**
 * Decides how a career that reached its end screen ended. A lost career-ending race, or an end screen before the last regular turn, means the career failed. It is then
 * reported as stopped by the bot with the cause, so the run-end card, the notification and Discord do not show a failed career as complete. Pure and testable.
 *
 * The finale is not the test, since Grand Live has no finale turns and ends with its final concert after Turn 72.
 *
 * @param lostRaceTurn The turn the bot gave up a career-ending race on, or null if it did not.
 * @param endTurn The turn the career ended on, or null if no date was read this run.
 * @return A completed result, or an error result naming why the career failed.
 */
internal fun careerEndResult(lostRaceTurn: Int?, endTurn: Int?): TaskResult {
    val cause =
        when {
            lostRaceTurn != null -> "lost a mandatory race on Turn $lostRaceTurn"
            endTurn != null && endTurn < Heuristic.LAST_TURN -> "it ended early on Turn $endTurn"
            else -> return TaskResult.Success(TaskResultCode.TASK_RESULT_COMPLETE, "Bot has reached end of run. Stopping bot...")
        }
    return TaskResult.Error(TaskResultCode.TASK_RESULT_BREAKPOINT_REACHED, "Career failed: $cause. The end-of-career cleanup is done.")
}

/**
 * Defines the base campaign class that contains all shared logic for campaign automation.
 *
 * Campaign-specific logic should be implemented in subclasses by overriding the appropriate methods.
 *
 * @property game The [Game] instance for interacting with the game state.
 */
abstract class Campaign(game: Game) : Task(game) {
    /** Required instance of the Racing class. */
    protected val racing: Racing = Racing(game, this)

    /** Required instance of the SkillPlan class. */
    protected val skillPlan: SkillPlan = SkillPlan(game, this)

    /** Required instance of the Trainee class. */
    val trainee: Trainee = Trainee()

    /** Required instance of the Training class. Override to provide a scenario-specific Training subclass. */
    open val training: Training = Training(game, this)

    /** The main-screen Infirmary button. Overridden per scenario when the button renders at a non-standard size (e.g. Grand Live's squished bottom row). */
    open val infirmaryButton: ComponentInterface = ButtonInfirmary

    /** The main-screen Recreation button. Overridden per scenario when the button renders at a non-standard size (e.g. Grand Live's squished bottom row). */
    open val recreationButton: ComponentInterface = ButtonRecreation

    /** The main-screen Races button. Overridden per scenario when the button renders at a non-standard size (e.g. Grand Live's squished bottom row). */
    open val racesButton: ComponentInterface = ButtonRaces

    /** The race-day main-screen Race button used to enter a mandatory race. Overridden per scenario when the button renders at a non-standard size (e.g. Grand Live's three-button race-day row). */
    open val raceDayButton: ComponentInterface = ButtonRace

    /** Consecutive `scheduled_race_available` closes observed while `game.loadingReason() == null`; prevents T67-style hang in standalone race loops. */
    @Volatile internal var scheduledRaceCloseCount: Int = 0

    /** True once closing `scheduled_race_available` failed to exit the dialog while not loading. */
    @Volatile internal var scheduledRaceDialogStuck: Boolean = false

    /** Resets the `scheduled_race_available` exit guard counter when entering/leaving race handling cleanly. */
    internal fun resetScheduledRaceDialogGuard() {
        scheduledRaceCloseCount = 0
        scheduledRaceDialogStuck = false
    }

    /** The career-end Skills button. Overridden per scenario when the button renders at a non-standard size (e.g. Grand Live's three-button end-screen row). */
    open val careerEndSkillsButton: ComponentInterface = ButtonCareerEndSkills

    /** Whether the career ends in the three-turn URA Finale. Gates the finale-only rules: no injury check, no failure-chance limit, Finale race grades and Train Wit During Finale. */
    open val hasUraFinale: Boolean = true

    /** The turn Stop Before Finals stops on. */
    open val finalsStopDay: Int = 72

    /** The turn the `preFinals` skill plan runs on. */
    open val preFinalsDay: Int = 72

    /** The career's last training turn. The bot always trains on it and skips mood recovery in the three turns up to it. */
    open val lastTrainingTurn: Int = 75

    /** How many turns follow turn 72, shown on the overlay as "Finale 2/3". */
    open val finalPhaseTurns: Int = 3

    /** The overlay's label for the turns after turn 72. */
    open val finalPhaseLabel: String = "Finale"

    /** Required instance of the TrainingEvent class. */
    protected val trainingEvent: TrainingEvent = TrainingEvent(game, this)

    /** Required instance of the GameDate class. */
    var date: GameDate = GameDate(day = 1)

    /** Per-turn structured decision logger. Subclasses populate snapshots and reasoning via the various record... methods; the consolidated block is emitted at the end of `executeAction`. */
    val decisionTracer: DecisionTracer = DecisionTracer()

    /** Flag to track whether the bot should force Wit training during the pre-summer turn. */
    var bForcedWitTraining: Boolean = false

    /** Flag to track if the bot should force a specific target mood during recovery. */
    var forcedTargetMood: Mood? = null

    /** Whether the bot should attempt the claw machine. */
    protected val enableClawMachineAttempt: Boolean = SettingsHelper.getBooleanSetting("general", "enableClawMachineAttempt")

    /** Whether the bot should check for a skill point threshold. */
    protected val enableSkillPointCheck: Boolean = SettingsHelper.getBooleanSetting("skills", "enableSkillPointCheck")

    /** Whether the bot should stop at a specified date. */
    protected val enableStopAtDate: Boolean = SettingsHelper.getBooleanSetting("general", "enableStopAtDate")

    /** Whether the bot should stop before the final race. */
    protected val enableStopBeforeFinals: Boolean = SettingsHelper.getBooleanSetting("general", "enableStopBeforeFinals")

    /** Whether the bot must rest before Summer. */
    protected val mustRestBeforeSummer: Boolean = SettingsHelper.getBooleanSetting("training", "mustRestBeforeSummer")

    /** The energy percentage below which the bot rests instead of training, even when the failure chances are low enough to train. 0 (default) disables the floor. */
    protected val minEnergyToTrain: Int = SettingsHelper.getIntSetting("training", "minEnergyToTrain", 0)

    /** The number of skill points required to trigger a check. */
    protected val skillPointsRequired: Int = SettingsHelper.getIntSetting("skills", "skillPointCheck")

    /** The list of date strings at which the bot should stop. */
    protected val stopAtDates: List<String> =
        run {
            val json = SettingsHelper.getStringSetting("general", "stopAtDates", "[]")
            try {
                org.json.JSONArray(json).let { arr ->
                    (0 until arr.length()).map { arr.getString(it) }
                }
            } catch (_: Exception) {
                listOf()
            }
        }

    /** Whether the support-card recreation ("dating") schedule is enabled. */
    protected val enableDatingSchedule: Boolean = SettingsHelper.getBooleanSetting("general", "enableDatingSchedule", false)

    /** Whether a scheduled recreation outing that got pre-empted (a race, or recreation not yet available) should be made up on the next available turn. */
    protected val enableRecreationCatchUp: Boolean = SettingsHelper.getBooleanSetting("general", "enableRecreationCatchUp", true)

    /** Whether to proactively finish remaining friend/group support-card recreation dates before the career ends so the final-date gold skill is not missed. */
    protected val enableFinishAllRecreationDates: Boolean = SettingsHelper.getBooleanSetting("general", "enableFinishAllRecreationDates", true)

    /** The set of 1-indexed career turns (1-72) pinned for regular recreation outings. */
    protected val recreationTurns: Set<Int> =
        run {
            val json = SettingsHelper.getStringSetting("general", "recreationTurns", "[]")
            try {
                org.json.JSONArray(json).let { arr -> (0 until arr.length()).map { arr.getInt(it) }.toSet() }
            } catch (_: Exception) {
                setOf()
            }
        }

    /** The single career turn pinned for the final outing / Pure Passion activation, or a non-positive value when unset. */
    protected val purePassionTurn: Int = SettingsHelper.getIntSetting("general", "purePassionTurn", 60)

    /** The total outings in the active support card's recreation chain (Team Sirius 7, Heirs to the Throne 5). */
    protected val recreationTotalOutings: Int = SettingsHelper.getIntSetting("general", "recreationTotalOutings", 7)

    /** Whether the recreation chain is complete for this run - no more dates are available. Latched true once done (from the in-game complete label) and never reset. */
    protected var recreationDateCompleted: Boolean = false

    /** The number of recreation outings actually started this run. Used to hold the final outing for the Pure Passion turn. */
    protected var recreationOutingsStarted: Int = 0

    /** The group-event chain length as last read from the game's "X/Y" progress, or the configured fallback until the partner dialog is first read. */
    protected var recreationTotalOutingsKnown: Int = recreationTotalOutings

    /** Whether the authoritative chain progress has been read this run - true once the partner dialog "X/Y" is OCR'd or the chain-complete label is seen. */
    protected var recreationProgressRead: Boolean = false

    /** The turn number when the stop-at-date check first started. */
    protected var stopAtDateInitialTurnNumber: Int = -1

    /** The turn number when the pre-finals stop check first started. */
    protected var stopBeforeFinalsInitialTurnNumber: Int = -1

    /** Flag indicating if the bot needs to check its fan count. */
    protected var bNeedToCheckFans: Boolean = true

    /** Flag indicating if the bot has already tried checking fans today. */
    protected var bHasTriedCheckingFansToday: Boolean = false

    /** Set when the Main screen handler stops to close a dialog it opened itself, so the next pass reuses this turn's date instead of reading it again. */
    private var bDateReadBeforeOwnDialog: Boolean = false

    /** Set when a racing popup such as Insufficient Fans was closed since the last date read. It shows at the start of a turn, so it belongs to the turn read next. */
    private var bRacingPopupBeforeDateRead: Boolean = false

    /** Flag indicating if the skill point threshold has been handled.
     * This is necessary since the user may have enabled the skill point check
     * skill spending plan. If their plan ends up not purchasing many skills,
     * then it is possible that we could get stuck in a loop of hitting the
     * skill point threshold and attempting to buy skills every single turn.
     * To resolve this, we only allow the skill point check to be handled
     * once per run.
     */
    protected var bHasHandledSkillPointCheck: Boolean = false

    /** Flag indicating if the pre-finals check has been handled. */
    protected var bHasHandledPreFinalsCheck: Boolean = false

    /** Flag indicating if the bot has checked for a maiden race today. */
    var bHasCheckedForMaidenRaceToday: Boolean = false

    /** Flag indicating if the date has been checked during the current turn.
     * This is necessary to prevent redundant date checks when no game-advancing action was taken.
     * Reset to false when training, resting, racing, or other game-advancing actions complete.
     */
    protected var bHasCheckedDateThisTurn: Boolean = false

    /** True after a resume, so the next main-screen pass re-reads stats and energy even though the date did not change. */
    protected var bForceTurnStartUpdates: Boolean = false

    /** Whether a date has been read this run, so the career-end screen can tell an early end from a run started on that screen. */
    private var bHasReadDate: Boolean = false

    /** The turn the bot gave up a career-ending race on, which fails the career, or null. */
    private var lostRaceTurn: Int? = null

    /** True until the first tick, and again after a resume, so a run started outside a career sets one up first. */
    private var bCheckCareerSetup: Boolean = true

    /** Whether Career Setup claimed a finished Independent Training, so its career is completed at the end screen and a new one started. */
    private var bClaimedIndependentTraining: Boolean = false

    /** Whether to complete each career at its end screen and start the next one until TP runs out (Career Setup). */
    private val bStartNextCareerWhenDone: Boolean = SettingsHelper.getBooleanSetting("careerSetup", "startNextCareerWhenDone", false)

    /** Set once this career was completed and the game is back on Home, so the bot starts the next career. */
    var bStartNextCareer: Boolean = false
        private set

    /**
     * Counts consecutive [performMiscChecks] iterations where [ButtonCancel] matched. The bot only
     * exits on a confirmed warning popup once this reaches [WARNING_POPUP_CONFIRM_THRESHOLD], so a
     * single-frame template miss against an unrelated UI element no longer trips a false-positive exit.
     * Reset to 0 on any iteration that does not match.
     */
    private var consecutiveButtonCancelMatches: Int = 0

    /** Number of consecutive [ButtonCancel] matches required to confirm a real warning popup. */
    private val WARNING_POPUP_CONFIRM_THRESHOLD: Int = 5

    /** The turn the last Main screen date read gave, or -1 before the first read. */
    private var lastMainScreenDay: Int = -1

    /** How many Main screen date reads in a row gave [lastMainScreenDay]. */
    private var sameTurnMainScreenReads: Int = 0

    /** Decides when the bot is lost and should back out to the main screen or stop. Reset when resuming after a pause. */
    private val recoveryPolicy: RecoveryPolicy = RecoveryPolicy()

    /** Stops the bot when the screen stops changing while no known screen is found, as on a frozen game. */
    private val frozenScreenWatch: FrozenScreenWatch = FrozenScreenWatch()

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Debug Tests

    // Begin (or resume) analytics after startup logging so its resume/persistence messages print after the bot version.
    override fun onRunStart(startTimeMs: Long, context: Context) {
        RunAnalytics.onRunStart(game.scenario, startTimeMs, context)
    }

    override fun completeReason(result: TaskResult): String = CAREER_COMPLETE_REASON

    override fun onRunEnd() {
        RunAnalytics.onRunEnd()
    }

    /**
     * Starts the automated tests for the campaign.
     *
     * @return True if any tests were run, false otherwise.
     */
    override fun startTests(): Boolean {
        val fnMap: Map<String, () -> Unit> =
            mapOf(
                "debugMode_startTemplateMatchingTest" to ::startTemplateMatchingTest,
                "debugMode_startSingleTrainingOCRTest" to training::startSingleTrainingOCRTest,
                "debugMode_startComprehensiveTrainingOCRTest" to training::startComprehensiveTrainingOCRTest,
                "debugMode_startRaceListDetectionTest" to racing::startRaceListDetectionTest,
                "debugMode_startMainScreenUpdateTest" to this::startMainScreenUpdateTest,
                "debugMode_startScrollBarDetectionTest" to ::startScrollBarDetectionTest,
                "debugMode_startUmamusumeDetailsReadTest" to ::startUmamusumeDetailsReadTest,
                "debugMode_startSkillListBuyTest" to skillPlan::startSkillListBuyTest,
                "debugMode_startRainbowDetectionTest" to ::startRainbowDetectionTest,
                "debugMode_startLegacySparkReaderTest" to ::startLegacySparkReaderTest,
                "debugMode_startCareerSetupTest" to ::startCareerSetupTest,
            )

        var bDidAnyTestsRun = false
        for ((settingName, fn) in fnMap) {
            if (SettingsHelper.getBooleanSetting("debug", settingName)) {
                fn()
                bDidAnyTestsRun = true
            }
        }

        return bDidAnyTestsRun
    }

    /**
     * Debug test for rainbow-training detection. Run this while on the Training screen: it repeatedly detects the rainbow glow ring on each support face circle for ~5 seconds (several
     * animation frames), logging the per-support metrics and the derived rainbow count, and saves an annotated crop each pass so the face-circle geometry and hue thresholds can be
     * calibrated. The main-screen "is any training rainbow?" gate is a separate multi-frame detector and is not covered here yet.
     */
    open fun startRainbowDetectionTest() {
        MessageLog.i(TAG, "\n[TEST] Now beginning the Rainbow Detection test. Point the game at the Training screen so the support face circles are visible.")
        val passes = 5
        for (pass in 1..passes) {
            MessageLog.i(TAG, "[TEST] Rainbow detection pass $pass/$passes:")
            game.imageUtils.debugRainbowDetection()
            if (pass < passes) game.wait(1.0)
        }
        MessageLog.i(TAG, "[TEST] Rainbow Detection test complete. Check the logged metrics and the saved debugRainbowDetection.png crop to calibrate geometry/thresholds.")
    }

    /** Debug test for the Career Setup spark reader. Run it with a Legacy Select picker open: it logs each visible card's sparks, score and whether it is taken. */
    open fun startLegacySparkReaderTest() {
        MessageLog.i(TAG, "\n[TEST] Now beginning the Legacy Spark Reader test. Open a Legacy Select picker so the cards are visible.")
        val settings = CareerSetupSettings.load()
        LegacyPicker(game, settings, settings.sparkWishList).logVisibleCards()
    }

    /** Debug test for Career Setup. Run it from Home: it goes through every setup step with the current settings and stops on Final Confirmation without spending TP. */
    open fun startCareerSetupTest() {
        MessageLog.i(TAG, "\n[TEST] Now beginning the Career Setup test. Start it from Home or any career setup screen.")
        try {
            CareerSetup(game, bDryRun = true).run()
        } catch (e: CampaignBreakpointException) {
            MessageLog.i(TAG, "[TEST] ${e.message}")
        }
    }

    /**
     * Performs a basic template matching test on the Home screen to determine the best scale for the device.
     */
    open fun startTemplateMatchingTest() {
        MessageLog.i(TAG, "\n[TEST] Now beginning basic template match test on the Home screen.")
        MessageLog.i(TAG, "[TEST] Template match confidence setting will be overridden for the test.\n")
        var results =
            mutableMapOf<String, MutableList<ScaleConfidenceResult>>(
                LabelEnergy.template.path to mutableListOf(),
                IconTazuna.template.path to mutableListOf(),
                LabelStatTableHeaderSkillPoints.template.path to mutableListOf(),
            )
        results = game.imageUtils.startTemplateMatchingTest(results)
        MessageLog.i(TAG, "\n[TEST] Basic template match test complete.")

        // Print all scale/confidence combinations that worked for each template.
        for ((templateName, scaleConfidenceResults) in results) {
            if (scaleConfidenceResults.isNotEmpty()) {
                MessageLog.i(TAG, "[TEST] All working scale/confidence combinations for $templateName:")
                for (result in scaleConfidenceResults) {
                    MessageLog.i(TAG, "[TEST]\tScale: ${result.scale}, Confidence: ${result.confidence}")
                }
            } else {
                MessageLog.w(TAG, "[WARN] startTemplateMatchingTest:: No working scale/confidence combinations found for $templateName")
            }
        }

        // Then print the median scales and confidences.
        val medianScales = mutableListOf<Double>()
        val medianConfidences = mutableListOf<Double>()
        for ((templateName, scaleConfidenceResults) in results) {
            if (scaleConfidenceResults.isNotEmpty()) {
                val sortedScales = scaleConfidenceResults.map { it.scale }.sorted()
                val sortedConfidences = scaleConfidenceResults.map { it.confidence }.sorted()
                val medianScale = sortedScales[sortedScales.size / 2]
                val medianConfidence = sortedConfidences[sortedConfidences.size / 2]
                medianScales.add(medianScale)
                medianConfidences.add(medianConfidence)
                MessageLog.i(TAG, "[TEST] Median scale for $templateName: $medianScale")
                MessageLog.i(TAG, "[TEST] Median confidence for $templateName: $medianConfidence")
            }
        }

        if (medianScales.isNotEmpty()) {
            MessageLog.i(TAG, "\n[TEST] The following are the recommended scales to set: $medianScales.")
            MessageLog.i(TAG, "[TEST] The following are the recommended confidences to set: $medianConfidences.")
        } else {
            MessageLog.e(TAG, "\n[ERROR] startTemplateMatchingTest:: No median scale/confidence can be found.")
        }
    }

    /**
     * Performs a comprehensive update test on the Main screen and perform all Main screen updates.
     */
    open fun startMainScreenUpdateTest() {
        MessageLog.i(TAG, "\n[TEST] Now beginning the Main Screen update test.")

        // Update the date.
        updateDate()

        // Perform parallel turn-start updates (stats, mood, energy, skill points, etc.).
        val sourceBitmap = game.imageUtils.getSourceBitmap()
        performTurnStartUpdates(sourceBitmap)

        // Update the aptitudes.
        openAptitudesDialog()
        handleDialogs()

        // Update the fan count.
        openFansDialog()
        handleDialogs()

        trainee.logInfo(game.scenario)
        MessageLog.i(TAG, "\n[TEST] Main Screen update test complete.")
    }

    /**
     * Performs a scrollbar detection and functionality test on the current screen.
     *
     * Detects the scrollbar and attempts to scroll it up and down.
     */
    fun startScrollBarDetectionTest() {
        MessageLog.i(TAG, "\n[TEST] Now beginning scrollbar detection test on the current screen.")

        // Pick the corner markers from what is actually on screen rather than trying one set and falling back on the other. Falling back does not work: the corner templates are 11x11 and 16x16
        // near-featureless arcs that match any rounded edge, so the wrong set does not fail, it succeeds on junk. Run against the Umamusume Details dialog, the full-screen markers matched two
        // unrelated edges at 0.918 and 0.912 and returned a 585x68 sliver of the stats panel as "the list", so the dialog markers were never even tried.
        val bIsDialogOpen: Boolean = DialogUtils.check(game.imageUtils)
        val listKind: String = if (bIsDialogOpen) "dialog" else "full-screen"
        val scrollList: ScrollList? = if (bIsDialogOpen) createDialogScrollList(game) else ScrollList.create(game)
        if (scrollList == null) {
            MessageLog.i(TAG, "[TEST] Could not detect a $listKind list on the current screen.")
            return
        }
        MessageLog.i(TAG, "[TEST] Detected a $listKind list bounded by ${scrollList.listBoundingBox}.")

        val (bboxBar, bboxThumb) = scrollList.getListScrollBarBoundingRegion()
        if (bboxBar == null || bboxThumb == null) {
            MessageLog.i(TAG, "[TEST] No scrollbar detected, so this list has nothing below the fold and cannot scroll.")
            return
        }
        MessageLog.i(TAG, "[TEST] Scrollbar detected at $bboxBar with its thumb at $bboxThumb.")

        // How a list is scrolled follows from its kind, and is not probed for: a full-screen list's thumb is a real handle that follows the finger, while a dialog draws a rail over its own
        // content, so dragging that scrolls the list the OPPOSITE way and it has to be swiped instead. Walking the list end to end is what checks that assumption - get it wrong and the list will
        // not reach the ends, which the thumb positions below make obvious.
        val mechanism: String = if (bIsDialogOpen) "swiping its content (a dialog's rail is painted over the content, so it cannot be dragged)" else "dragging the thumb (a real handle)"
        MessageLog.i(TAG, "[TEST] Walking the list from end to end by $mechanism.")

        val topY: Int = bboxBar.y
        val bottomY: Int = bboxBar.y + bboxBar.h
        scrollList.ensureAtTop()
        val atTop: Int? = scrollList.getListScrollBarBoundingRegion().second?.y
        MessageLog.i(TAG, "[TEST] Sent to the top: thumb at y=$atTop (the top of the track is y=$topY). Now sending it to the bottom...")
        scrollList.ensureAtBottom()
        val bboxThumbAtBottom: BoundingBox? = scrollList.getListScrollBarBoundingRegion().second
        val atBottom: Int? = bboxThumbAtBottom?.let { it.y + it.h }
        MessageLog.i(TAG, "[TEST] Sent to the bottom: thumb ends at y=$atBottom (the bottom of the track is y=$bottomY). Now sending it back to the top...")
        scrollList.ensureAtTop()
        val backAtTop: Int? = scrollList.getListScrollBarBoundingRegion().second?.y
        MessageLog.i(TAG, "[TEST] Sent back to the top: thumb at y=$backAtTop.")

        MessageLog.i(TAG, "[TEST] Scrollbar detection test complete. The list reached both ends if the thumb landed on the track's ends above, and the mechanism for this list is wrong if it did not.")
    }

    /**
     * Debug test for the Umamusume Details dialog readers. Open the dialog yourself, then start the bot: this reads the trainee's active conditions, switches to the Skills tab, and reads the
     * owned skills and the unique skill's level. The dialog is left open so the screen can be re-inspected afterwards, which means a second run would find both lists where the first one left
     * them - so each list is put back to the top of its tab before it is read.
     */
    open fun startUmamusumeDetailsReadTest() {
        MessageLog.i(TAG, "\n[TEST] Now beginning the Umamusume Details read test. The Umamusume Details dialog must already be open.")
        if (DialogUtils.getDialog(game.imageUtils)?.name != DialogUmamusumeDetails.name) {
            MessageLog.w(TAG, "[TEST] The Umamusume Details dialog is not open. Open it from the career Main Screen via the Full Stats button and run the test again.")
            return
        }

        val conditions = ConditionList(game).parseDetailsConditionsTab(bResetToTop = true)
        MessageLog.i(TAG, "[TEST] Positive conditions (${conditions.positive.size}): ${conditions.positive.joinToString(", ").ifEmpty { "none" }}")
        MessageLog.i(TAG, "[TEST] Negative conditions (${conditions.negative.size}): ${conditions.negative.joinToString(", ").ifEmpty { "none" }}")

        val skills = SkillList(game, this).parseDetailsSkillsTab(bResetToTop = true)
        MessageLog.i(TAG, "[TEST] Owned skills (${skills.skillNames.size}, unique Lvl ${skills.uniqueLevel}): ${skills.skillNames.joinToString(", ").ifEmpty { "none" }}")

        MessageLog.i(TAG, "[TEST] Umamusume Details read test complete.")
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////

    /**
     * Handles game dialogs by identifying them and performing the appropriate responses.
     *
     * @param dialog The optional dialog interface to handle.
     * @param args Additional arguments for dialog handling logic.
     * @return The result of the dialog handling operation.
     */
    override fun handleDialogs(dialog: DialogInterface?, args: Map<String, Any>): DialogHandlerResult {
        val result: DialogHandlerResult = super.handleDialogs(dialog, args)
        if (result !is DialogHandlerResult.Unhandled) {
            return result
        }

        when (result.dialog.name) {
            "consecutive_race_warning" -> {
                return handleConsecutiveRaceWarning(result.dialog, args)
            }

            "insufficient_goal_race_result_pts" -> {
                if (!bHasCheckedDateThisTurn) {
                    MessageLog.i(TAG, "[RACE] Insufficient Goal Race Result Pts dialog detected before turn-start updates. Closing it to perform checks first.")
                    result.dialog.close(game.imageUtils)
                } else {
                    MessageLog.i(TAG, "[RACE] Insufficient Goal Race Result Pts dialog! Forced to race...")
                    racing.hasInsufficientGoalRacePtsRequirement = true
                    result.dialog.ok(game.imageUtils)
                    game.wait(2.0)
                }
            }

            "goal_not_reached", "insufficient_fans" -> {
                // We are handling the logic for when to race on our own. Thus, we just close this warning.
                markRacingPopup()
                result.dialog.close(game.imageUtils)
            }

            "scheduled_race_available" -> {
                val stillNotLoading = game.loadingReason() == null
                if (stillNotLoading) {
                    scheduledRaceCloseCount++
                }
                if (shouldBailOutScheduledRaceDialog(scheduledRaceCloseCount)) {
                    MessageLog.w(
                        TAG,
                        "[WARN] scheduled_race_available remained open after $scheduledRaceCloseCount close attempt(s) with no loading indicator. Bailing out to the career loop.",
                    )
                    scheduledRaceDialogStuck = true
                    return DialogHandlerResult.Deferred(result.dialog)
                }
                MessageLog.i(TAG, "[INFO] There is a scheduled race today. Closing to perform turn-start updates... (attempt $scheduledRaceCloseCount/$MAX_SCHEDULED_RACE_CLOSE_ATTEMPTS)")
                result.dialog.close(game.imageUtils)
                game.waitForLoading()
            }

            "strategy" -> {
                if (!trainee.bHasUpdatedAptitudes) {
                    trainee.bTemporaryRunningStyleAptitudesUpdated = racing.updateRaceScreenRunningStyleAptitudes()
                }

                if (date.day == 1) {
                    MessageLog.i(TAG, "[DIALOG] Unknown date. Using Original race strategy.")
                }

                var runningStyle: RunningStyle?
                val runningStyleString: String =
                    when {
                        // Special case for when the bot has not been able to check the date i.e. when the bot starts at the race screen.
                        date.day == 1 -> racing.resolveStrategyForCurrentRace(isJuniorYear = false)

                        date.year == DateYear.JUNIOR -> racing.resolveStrategyForCurrentRace(isJuniorYear = true)

                        else -> racing.resolveStrategyForCurrentRace(isJuniorYear = false)
                    }
                when (runningStyleString.uppercase()) {
                    // Do not select a strategy. Use what is already selected.
                    "DEFAULT" -> {
                        MessageLog.i(TAG, "[DIALOG] Using the default running style.")
                        result.dialog.ok(game.imageUtils)
                        // Confirming this dialog triggers connection to server.
                        game.waitForLoading()
                        // If date is unknown we want to set style next time we're at race prep screen.
                        trainee.bHasSetRunningStyle = date.day != 1
                        racing.bHasSetTemporaryRunningStyle = true
                        return DialogHandlerResult.Handled(result.dialog)
                    }

                    // Auto-select the optimal running style based on trainee aptitudes.
                    "AUTO" -> {
                        MessageLog.i(TAG, "[DIALOG] Auto-selecting the trainee's optimal running style.")
                        runningStyle = trainee.runningStyle
                    }

                    else -> {
                        MessageLog.i(TAG, "[DIALOG] Using user-specified running style: $runningStyleString")
                        runningStyle = RunningStyle.fromShortName(runningStyleString)
                    }
                }

                when (runningStyle) {
                    RunningStyle.FRONT_RUNNER -> {
                        ButtonRaceStrategyFront.click(game.imageUtils)
                    }

                    RunningStyle.PACE_CHASER -> {
                        ButtonRaceStrategyPace.click(game.imageUtils)
                    }

                    RunningStyle.LATE_SURGER -> {
                        ButtonRaceStrategyLate.click(game.imageUtils)
                    }

                    RunningStyle.END_CLOSER -> {
                        ButtonRaceStrategyEnd.click(game.imageUtils)
                    }

                    null -> {
                        // This indicates programmer error.
                        MessageLog.e(TAG, "[ERROR] handleDialogs:: Invalid running style: $runningStyle")
                        result.dialog.close(game.imageUtils)
                        trainee.bHasSetRunningStyle = false
                        return DialogHandlerResult.Handled(result.dialog)
                    }
                }

                // We only want to set this flag if the date has been checked.
                // Otherwise, if the day is still 1, that means we probably started the bot at the racing screen.
                // In this case, we still want to set the running style the next time we get back to the race selection screen after verifying the date.
                if (date.day != 1) {
                    trainee.bHasSetRunningStyle = true
                }
                racing.bHasSetTemporaryRunningStyle = true
                result.dialog.ok(game.imageUtils)
            }

            "try_again" -> {
                return handleTryAgainDialog(result.dialog, args)
            }

            "umamusume_class" -> {
                val bitmap: Bitmap = game.imageUtils.getSourceBitmap()
                val templateBitmap: Bitmap? = game.imageUtils.getBitmaps(LabelUmamusumeClassFans.template.path).second
                if (templateBitmap == null) {
                    MessageLog.e(TAG, "[ERROR] handleDialogs:: Could not get template bitmap for LabelUmamusumeClassFans: ${LabelUmamusumeClassFans.template.path}.")
                    result.dialog.close(game.imageUtils)
                    return DialogHandlerResult.Handled(result.dialog)
                }
                val point: Point? = LabelUmamusumeClassFans.find(game.imageUtils).first
                if (point == null) {
                    MessageLog.w(TAG, "[WARN] handleDialogs:: Could not find LabelUmamusumeClassFans.")
                    result.dialog.close(game.imageUtils)
                    return DialogHandlerResult.Handled(result.dialog)
                }

                // Add a small 8px buffer to vertical component.
                val bbox =
                    BoundingBox(
                        x = game.imageUtils.relX(0.0, (point.x + (templateBitmap.width / 2)).toInt()),
                        y = game.imageUtils.relY(0.0, (point.y - (templateBitmap.height / 2) - 4).toInt()),
                        w = game.imageUtils.relWidth(300),
                        h = game.imageUtils.relHeight(templateBitmap.height + 4),
                    )

                val croppedBitmap =
                    game.imageUtils.createSafeBitmap(
                        bitmap,
                        bbox.x,
                        bbox.y,
                        bbox.w,
                        bbox.h,
                        "dialog::umamusume_class: Cropped bitmap.",
                    )
                if (croppedBitmap == null) {
                    MessageLog.e(TAG, "[ERROR] handleDialogs:: Failed to crop bitmap.")
                    result.dialog.close(game.imageUtils)
                    return DialogHandlerResult.Handled(result.dialog)
                }
                val fans = game.imageUtils.getUmamusumeClassDialogFanCount(croppedBitmap)
                if (fans != null) {
                    trainee.fans = fans
                    bNeedToCheckFans = false
                    MessageLog.i(TAG, "[INFO] Updated fan count: ${trainee.fans}")
                } else {
                    MessageLog.w(TAG, "[WARN] handleDialogs:: getUmamusumeClassDialogFanCount returned null.")
                }

                result.dialog.close(game.imageUtils)
            }

            "umamusume_details" -> {
                val prevRunningStyle = trainee.runningStyle
                trainee.updateAptitudes(game.imageUtils)
                // Also reads the trainee's name once per run while the dialog is open.
                trainee.updateFromDetailsDialog(game.imageUtils)
                trainee.bTemporaryRunningStyleAptitudesUpdated = false

                if (trainee.runningStyle != prevRunningStyle) {
                    // Reset this flag since our preferred running style has changed.
                    trainee.bHasSetRunningStyle = false
                }

                // Read the trainee's active conditions from the Conditions sublist (default tab) before switching to the Skills tab.
                val conditions = ConditionList(game).parseDetailsConditionsTab()
                trainee.setConditions(conditions.positive, conditions.negative)

                // Read the currently-owned skills from the Skills tab to feed the estimated rank.
                val ownedSkills = SkillList(game, this).parseDetailsSkillsTab()
                trainee.ownedSkillNames.clear()
                trainee.ownedSkillNames.addAll(ownedSkills.skillNames)
                trainee.uniqueSkillLevel = ownedSkills.uniqueLevel
                broadcastOwnedSkills()

                // Recompute the estimated rank from the final stats, aptitudes, and owned skills so the end-of-run log reflects the completed career.
                updateEstimatedRank()

                result.dialog.close(game.imageUtils)
            }

            "choose_recreation_partner" -> {
                // The recreation was opened but the outing is being held (reserved for the Pure Passion turn), leaving this dialog up. Close it.
                MessageLog.i(TAG, "[RECREATION_DATE] Choose Recreation Partner dialog left open. Closing it.")
                result.dialog.close(game.imageUtils)
            }

            else -> {
                Log.w(TAG, "[WARN] handleDialogs:: Unknown dialog \"${result.dialog.name}\" detected so it will not be handled.")
                return DialogHandlerResult.Unhandled(result.dialog)
            }
        }

        game.wait(0.5)
        return DialogHandlerResult.Handled(result.dialog)
    }

    /**
     * Performs campaign-specific checks for special screens or conditions.
     *
     * @return True if the conditions are met, false otherwise.
     */
    open fun checkCampaignSpecificConditions(): Boolean {
        return false
    }

    /**
     * Handles campaign-specific Training Events.
     */
    open fun handleTrainingEvent() {
        trainingEvent.handleTrainingEvent()
    }

    /**
     * Handles campaign-specific race events.
     *
     * @param isScheduledRace True if the race is scheduled, false otherwise.
     * @return True if the race was handled successfully, false otherwise.
     */
    open fun handleRaceEvents(isScheduledRace: Boolean = false): Boolean {
        val bDidRace: Boolean = racing.handleRaceEvents(isScheduledRace)
        bNeedToCheckFans = bDidRace
        return bDidRace
    }

    /**
     * Performs campaign-specific logic to handle a race win.
     */
    open fun onRaceWin() {
        return
    }

    /**
     * Whether to handle a close button as a post-race popup during race retries.
     * Override this to return true for scenarios that show popups (e.g. Rival popups) after races.
     *
     * @return True to handle close button as a post-race popup, false otherwise.
     */
    open fun hasPostRacePopups(): Boolean = false

    /**
     * Whether to bypass smart racing and interval checks for extra race eligibility.
     * Override this to return true for scenarios that race as often as possible.
     *
     * @return True to bypass smart racing checks, false to use default logic.
     */
    open fun shouldBypassSmartRacing(): Boolean = false

    /**
     * Returns the maximum number of retries allowed per individual race.
     *
     * @return The maximum retries per race.
     */
    open fun getMaxRetriesPerRace(): Int = 1

    /**
     * Returns the total pool of race retries for the entire run.
     *
     * @return The maximum total race retries.
     */
    open fun getMaxRaceRetries(): Int = 3

    /**
     * Returns the list of race grades that are eligible for retries.
     *
     * @return The list of eligible [RaceGrade] values, or empty if no retries are allowed.
     */
    open fun getRetryEligibleGrades(): List<RaceGrade> = emptyList()

    /**
     * Returns whether losing a race can end the career, which decides if the mandatory-race-failure path in the Try Again dialog applies.
     * Scenarios whose losses never end the career (e.g. Unity Cup, whose dialog states the career continues) should override this to false.
     *
     * @return True if a loss can end the career.
     */
    open fun isRaceLossCareerEnding(): Boolean = true

    /**
     * Returns whether a lost standalone race should open its Try Again dialog from the result screen. [shouldRetryRace] then makes the final call.
     *
     * @return True to open the dialog. By default a standalone loss moves on.
     */
    open fun retriesStandaloneLoss(): Boolean = false

    /**
     * Executes logic at the very beginning of [handleMainScreen].
     */
    open fun onBeforeMainScreenUpdate() {
        return
    }

    /**
     * Resets any scenario-specific daily flags when a new day is detected.
     */
    open fun resetDailyFlags() {
        return
    }

    /**
     * Called when a consecutive race warning dialog is first detected, before any decision is made.
     *
     * Subclasses can override this to perform pre-processing such as OCR reads.
     * This is called regardless of whether force-race flags are active.
     *
     * @param dialog The detected dialog.
     * @param args Additional arguments from dialog handling.
     */
    open fun onConsecutiveRaceWarningDetected(dialog: DialogInterface, args: Map<String, Any>) {
        return
    }

    /**
     * Determines whether to proceed with a consecutive race despite the warning.
     *
     * Called after [onConsecutiveRaceWarningDetected] and after force-race flags have been checked.
     * This is only called when force-race flags are NOT active - if they are, the race proceeds unconditionally.
     *
     * @param args Additional arguments from dialog handling.
     * @return True to proceed with the race, false to abort and clear racing requirement flags.
     */
    open fun shouldAllowConsecutiveRace(args: Map<String, Any>): Boolean {
        // Default behavior: if force-race flags are not active, abort.
        return false
    }

    /**
     * Determines whether to retry a race after failing.
     *
     * Called when [Racing.disableRaceRetries] is false (non-mandatory race retries).
     * The implementation should handle clicking the retry button if returning true.
     *
     * @param dialog The Try Again dialog.
     * @param args Additional arguments from dialog handling.
     * @return True if the retry was initiated (button clicked), false to close the dialog without retrying.
     */
    open fun shouldRetryRace(dialog: DialogInterface, args: Map<String, Any>): Boolean {
        if (Racing.canRetryRace(racing.raceRetries, racing.retriesThisRace, racing.maxRetriesPerRace, racing.bRetryUntilFirst)) {
            MessageLog.i(TAG, "[RACE] Retrying the race. Retries remaining: ${racing.raceRetries}")
            racing.raceRetries--
            racing.retriesThisRace++
            game.wait(0.5)
            ButtonTryAgain.click(game.imageUtils)
            waitForTryAgainDialogToClose()
            return true
        }
        return false
    }

    /**
     * Waits for the Try Again dialog to leave the screen after its button was clicked.
     *
     * The [Racing.runRaceWithRetries] loop handles dialogs at the start of every iteration, and the dialog does not vanish the instant it is tapped.
     * Returning while it is still up lets the same dialog get handled a second time, which closes it and cancels the retry that was just started.
     */
    private fun waitForTryAgainDialogToClose() {
        repeat(TRY_AGAIN_DIALOG_CLOSE_ATTEMPTS) {
            game.wait(0.5)
            if (!ButtonTryAgain.check(game.imageUtils)) return
        }
        MessageLog.w(TAG, "[WARN] waitForTryAgainDialogToClose:: The Try Again dialog is still on screen after clicking it.")
    }

    /**
     * Handles the consecutive race warning dialog using hook methods for extensibility.
     *
     * @param dialog The detected dialog.
     * @param args Additional arguments from dialog handling.
     * @return The result of the dialog handling operation.
     */
    private fun handleConsecutiveRaceWarning(dialog: DialogInterface, args: Map<String, Any>): DialogHandlerResult {
        val overrideIgnoreConsecutiveRaceWarning = args["overrideIgnoreConsecutiveRaceWarning"] as? Boolean ?: false
        racing.raceRepeatWarningCheck = true

        // Pre-processing hook (e.g. Trackblazer OCR).
        onConsecutiveRaceWarningDetected(dialog, args)

        val forceRace = overrideIgnoreConsecutiveRaceWarning || racing.enableForceRacing || racing.ignoreConsecutiveRaceWarning

        val shouldProceed = forceRace || shouldAllowConsecutiveRace(args)

        if (shouldProceed) {
            // If the bot hasn't checked the date yet, it usually means it started on the prep screen or it is the Finale season.
            // If we are explicitly overriding the warning (mandatory race), we should proceed even if the date check hasn't finished.
            if (!bHasCheckedDateThisTurn && !overrideIgnoreConsecutiveRaceWarning && !date.bIsFinaleSeason) {
                MessageLog.i(TAG, "[RACE] Consecutive race warning detected before turn-start updates. Closing it to perform checks first.")
                dialog.close(game.imageUtils)
            } else {
                val isScheduledRace = args["isScheduledRace"] as? Boolean ?: false
                val isMandatoryRace = args["isMandatoryRace"] as? Boolean ?: false

                when {
                    isScheduledRace -> MessageLog.i(TAG, "[RACE] Consecutive race warning! Racing anyway as this is a scheduled race...")
                    isMandatoryRace -> MessageLog.i(TAG, "[RACE] Consecutive race warning! Racing anyway as this is a required race...")
                    else -> MessageLog.i(TAG, "[RACE] Consecutive race warning! Racing anyway...")
                }

                dialog.ok(game.imageUtils)
                game.wait(2.0)
            }
        } else {
            MessageLog.i(TAG, "[RACE] Consecutive race warning! Aborting racing...")
            racing.clearRacingRequirementFlags()
            dialog.close(game.imageUtils)
        }

        game.wait(0.5)
        return DialogHandlerResult.Handled(dialog)
    }

    /**
     * Handles the Try Again dialog using a hook method for the retry decision.
     *
     * The mandatory-race-failure path (disableRaceRetries == true) is handled here as shared logic, but only for scenarios where a loss can end the career (see [isRaceLossCareerEnding]).
     * The non-mandatory retry decision is delegated to [shouldRetryRace].
     *
     * @param dialog The Try Again dialog.
     * @param args Additional arguments from dialog handling.
     * @return The result of the dialog handling operation.
     */
    private fun handleTryAgainDialog(dialog: DialogInterface, args: Map<String, Any>): DialogHandlerResult {
        // All branches need a slight delay to allow the dialog to close since the runRaceWithRetries() loop handles dialogs at the start of each iteration.
        // Can cause problem where we handle one branch then immediately handle dialogs again and handle a second branch for the same dialog instance.
        if (racing.disableRaceRetries && isRaceLossCareerEnding()) {
            if (racing.enableFreeRaceRetry && IconOneFreePerDayTooltip.check(game.imageUtils)) {
                MessageLog.i(TAG, "[RACE] Failed mandatory race. Using daily free race retry...")
                racing.raceRetries--
                dialog.ok(game.imageUtils)
                game.wait(0.5)
                return DialogHandlerResult.Handled(dialog)
            }
            if (racing.enableCompleteCareerOnFailure) {
                MessageLog.i(TAG, "[RACE] Failed a mandatory race and no retries remaining. Completing career...")
                lostRaceTurn = date.day
                // Manually set retries to -1 to break the race retry loop.
                racing.raceRetries = -1
                dialog.close(game.imageUtils)
                game.wait(0.5)
                return DialogHandlerResult.Handled(dialog)
            }
            MessageLog.v(TAG, "\n[END] Stopping the bot due to failing a mandatory race.")
            MessageLog.v(TAG, "********************")
            game.notificationMessage = "Stopping the bot due to failing a mandatory race."
            if (DiscordUtils.enableDiscordNotifications) {
                DiscordUtils.queue.add("```diff\n- ${MessageLog.getSystemTimeString()} Stopping the bot due to failing a mandatory race.\n```")
            }
            throw IllegalStateException()
        }

        if (shouldRetryRace(dialog, args)) {
            // Retry was initiated by the hook.
        } else {
            MessageLog.w(
                TAG,
                "[WARN] handleDialogs:: Out of retries for this race (pool: ${racing.raceRetries}, used on this race: ${racing.retriesThisRace}/${racing.maxRetriesPerRace}). Closing dialog...",
            )
            dialog.close(game.imageUtils)
        }

        game.wait(0.5)
        return DialogHandlerResult.Handled(dialog)
    }

    /**
     * Executes logic after the parallel turn-start updates (stat, mood, energy, etc.) have completed.
     */
    open fun onAfterTurnStartUpdates() {
        return
    }

    /**
     * Executes logic after all updates and global checks have completed, but before decision-making.
     */
    open fun onMainScreenEntry() {
        return
    }

    /**
     * Executes logic when the career-end screen is first reached, before the skill-plan / completion handling. Default no-op; scenarios
     * override to perform an end-of-career action (e.g. Grand Live spending its remaining Performance Points in Lessons).
     */
    open fun onEndScreenEntry() {
        return
    }

    /**
     * Clears per-turn state after a pause, since the step that was running may have been cut short or the user may have played on. The next
     * tick re-reads the date, the stats, and the screen from scratch, and commit dialogs left open are closed until a known screen is reached.
     */
    override fun onResumeAfterAbort() {
        // The turn-start reads may have been cut short while the log was muted.
        MessageLog.disableOutput = false
        MessageLog.i(TAG, "[RESYNC] Resumed after a pause. Re-reading the screen and the turn before acting.")
        bCheckCareerSetup = true
        bHasCheckedDateThisTurn = false
        // Force the turn-start stat reads without re-running resetDailyFlags(), which must only run when the date actually changes.
        bForceTurnStartUpdates = true
        bForcedWitTraining = false
        consecutiveButtonCancelMatches = 0
        racing.resetAfterAbort()
        bRacingPopupBeforeDateRead = false
        training.clearAnalysisCache()
        if (SmartRaceSolverIntegration.discardPendingRace()) {
            MessageLog.i(TAG, "[RESYNC] Dropped the race staged before the pause, since its result was not seen.")
        }
        recoveryPolicy.reset()
        frozenScreenWatch.reset()
        lastMainScreenDay = -1
        sameTurnMainScreenReads = 0
        bRecovering = true
    }

    /**
     * Decision-relevant inventory snapshot for the current turn, grouped by category label (e.g. `Megaphones`, `Race Items`) then mapped to item-name -> count. Subclasses with inventory tracking
     * (e.g. Trackblazer) should override to return the items that drive their decisions. Use `LinkedHashMap` so the category order is preserved when rendered. Empty map by default for campaigns
     * without inventory.
     */
    open fun gatherDecisionInventory(): Map<String, Map<String, Int>> = emptyMap()

    /**
     * Decision-relevant settings snapshot for the current turn. Subclasses should populate the snapshot with the user-configurable knobs
     * that most often drive "why" questions (failure-chance limits, energy thresholds, charm minimums, agenda gating, etc.).
     */
    open fun gatherDecisionSettings(): DecisionTracer.SettingsSnapshot = DecisionTracer.SettingsSnapshot()

    /**
     * The per-turn extra state appended to the State section of the Decision Report. The base contributes the schedule-only Next Recreation / Pure Passion
     * turns when the dating schedule is enabled (recreation-chain progress itself is logged by [logRecreationProgress], not shown here), then merges each
     * campaign's own state from [gatherCampaignDecisionExtraState]. This is intentionally not open, so a subclass can never silently drop the shared entries
     * by overriding the wrong method.
     */
    fun gatherDecisionExtraState(): Map<String, String> =
        buildMap {
            if (enableDatingSchedule) {
                put("Next Recreation Turn", DatingSchedule.nextScheduledTurn(date.day, recreationTurns, purePassionTurn)?.toString() ?: "-")
                if (purePassionTurn > 0) put("Pure Passion Turn", purePassionTurn.toString())
            }
            putAll(gatherCampaignDecisionExtraState())
        }

    /**
     * Campaign-specific extra state that does not live on `Trainee` itself (for example Trackblazer's `consecutiveRaceCount`). Merged into the Decision
     * Report by [gatherDecisionExtraState]. Subclasses override this alone - the shared recreation entries are added by the base regardless.
     */
    open fun gatherCampaignDecisionExtraState(): Map<String, String> = emptyMap()

    /**
     * Determines whether item-based mood recovery should override the default mood recovery logic.
     *
     * Called when mood is below Good and the firstTrainingCheck guard has passed.
     * Subclasses can override this to make item-aware mood recovery decisions.
     *
     * @param sourceBitmap Current screen bitmap.
     * @return True to proceed with rest/recreation recovery, false to skip recovery (items will handle it),
     *         or null to fall through to the default Campaign behavior.
     */
    open fun shouldRecoverMoodFromItems(sourceBitmap: Bitmap): Boolean? {
        return null
    }

    /**
     * The mood the trainee must be strictly below before mood recovery is attempted. The base campaigns recover whenever mood is below Good. Subclasses can lower the floor to spend
     * fewer turns on mood and more on training or racing.
     *
     * @return The recovery floor, defaulting to [Mood.GOOD].
     */
    open fun moodRecoveryFloor(): Mood = Mood.GOOD

    /**
     * Determines if mood recovery should be attempted.
     *
     * @param sourceBitmap Current screen bitmap.
     * @return True if mood recovery is needed and possible, false otherwise.
     */
    open fun shouldRecoverMood(sourceBitmap: Bitmap): Boolean {
        // Finale: recovering mood with at most three turns left wastes a turn, so skip it once the finale starts (mirrors the finale injury-check skip).
        if (shouldSkipMoodRecoveryForFinale(date.day, lastTrainingTurn)) {
            MessageLog.i(TAG, "[MOOD] Finale underway (day ${date.day}). Skipping mood recovery to preserve the remaining turns for training or racing.")
            return false
        }

        // Guard: During the first training check, skip mood recovery for Normal mood to allow training analysis first.
        if (training.firstTrainingCheck && trainee.mood == Mood.NORMAL && !ButtonRestAndRecreation.check(game.imageUtils, sourceBitmap = sourceBitmap)) {
            MessageLog.i(
                TAG,
                "[MOOD] Current mood is Normal. Not recovering mood due to firstTrainingCheck flag being active. Will need to complete a training first before being allowed to recover mood.",
            )
            return false
        }

        // Allow subclasses to make item-aware mood recovery decisions, but only when the mood is already below the recovery floor.
        val floor = moodRecoveryFloor()
        if (trainee.mood < floor) {
            val itemDecision = shouldRecoverMoodFromItems(sourceBitmap)
            if (itemDecision != null) {
                return itemDecision
            }
        }

        return (trainee.mood < floor)
    }

    /**
     * Performs mood recovery for the trainee.
     *
     * @param sourceBitmap Current screen bitmap.
     * @param targetMood The mood level to recover to. Defaults to GOOD.
     * @return True if mood was successfully recovered, false otherwise.
     */
    open fun performMoodRecovery(sourceBitmap: Bitmap, targetMood: Mood = Mood.GOOD): Boolean {
        return recoverMood(sourceBitmap, targetMood = targetMood)
    }

    /**
     * Checks if the bot is currently at the Main screen or the screen with available options.
     *
     * This also ensures that the Main screen does not contain the option to select a race.
     *
     * @param sourceBitmap Optional screenshot to check. If null, one screenshot is captured and shared by every check here.
     * @param bSkipDialogCheck Whether the caller already knows this screenshot has no dialog, so the dialog search can be skipped.
     * @return True if the bot is at the Main screen, false otherwise.
     */
    open fun checkMainScreen(sourceBitmap: Bitmap? = null, bSkipDialogCheck: Boolean = false): Boolean {
        val bitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()

        // If there is a dialog on the screen, then we are not directly on the Main screen.
        if (!bSkipDialogCheck && DialogUtils.check(game.imageUtils, sourceBitmap = bitmap)) {
            return false
        }

        return ButtonHomeFullStats.check(game.imageUtils, sourceBitmap = bitmap) &&
            IconTazuna.check(game.imageUtils, sourceBitmap = bitmap) &&
            ButtonTraining.check(game.imageUtils, sourceBitmap = bitmap)
    }

    /**
     * Backs out to the main screen. Each step checks for the main screen, handles any dialog, then taps Back, Cancel, or Close, whichever is on
     * screen. This covers Lessons, the Unity Cup opponent and result screens, the shop, the skill list, and Close-only dialogs.
     *
     * @param maxSteps How many steps to try before giving up.
     * @param bHandleDialogs Whether to run the dialog handler at each step. A caller backing out of a screen it knows can skip it.
     * @return The step on which the main screen was found (0 when it was already showing), or -1 when it never was.
     */
    fun returnToMain(maxSteps: Int = 6, bHandleDialogs: Boolean = true): Int {
        for (step in 0 until maxSteps) {
            val sourceBitmap = game.imageUtils.getSourceBitmap()
            if (checkMainScreen(sourceBitmap)) return step
            if (bHandleDialogs && tryHandleAllDialogs(sourceBitmap = sourceBitmap)) continue
            // At most one of the three is on screen, so share one screenshot across them.
            ButtonBack.click(game.imageUtils, sourceBitmap = sourceBitmap)
            ButtonCancel.click(game.imageUtils, sourceBitmap = sourceBitmap)
            ButtonClose.click(game.imageUtils, sourceBitmap = sourceBitmap)
            game.wait(game.waitDelay)
        }
        return -1
    }

    /**
     * Checks if the bot is currently at the Training Event screen with an active event.
     *
     * @param sourceBitmap Optional screenshot to check. If null, a new screenshot is captured.
     * @return True if the bot is at the Training Event screen, false otherwise.
     */
    open fun checkTrainingEventScreen(sourceBitmap: Bitmap? = null): Boolean {
        MessageLog.i(TAG, "\n[INFO] Checking if the bot is sitting on the Training Event screen.")
        return if (IconTrainingEventHorseshoe.check(game.imageUtils, sourceBitmap = sourceBitmap)) {
            MessageLog.v(TAG, "[INFO] Bot is at the Training Event screen.")
            true
        } else {
            MessageLog.i(TAG, "[INFO] Bot is not at the Training Event screen.")
            false
        }
    }

    /**
     * Checks if the bot is currently at the preparation screen for a mandatory race.
     *
     * @param sourceBitmap Optional screenshot to check. If null, a new screenshot is captured.
     * @return True if the bot is at the Race Preparation screen for a mandatory race, false otherwise.
     */
    open fun checkMandatoryRacePrepScreen(sourceBitmap: Bitmap? = null): Boolean {
        MessageLog.i(TAG, "\n[INFO] Checking if the bot is sitting on the Race Preparation screen for a mandatory race.")
        val bitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()
        return if (IconRaceDayRibbon.check(game.imageUtils, sourceBitmap = bitmap)) {
            MessageLog.v(TAG, "[INFO] Bot is at the preparation screen with a mandatory race ready to be completed.")
            if (game.scenario == "Unity Cup") game.wait(1.0)
            refreshDateForMandatoryRace()
            true
        } else if (IconGoalRibbon.check(game.imageUtils, sourceBitmap = bitmap)) {
            // Most likely the user started the bot here so a delay will need to be placed to allow the start banner of the Service to disappear.
            game.wait(2.0)
            MessageLog.v(TAG, "[INFO] Bot is at the Race Selection screen with a mandatory race needing to be selected.")
            // Walk back to the preparation screen.
            ButtonBack.click(game.imageUtils, sourceBitmap = bitmap)
            game.wait(1.0)
            refreshDateForMandatoryRace()
            true
        } else if (game.scenario == "Unity Cup" && ButtonUnityCupRace.check(game.imageUtils, sourceBitmap = bitmap)) {
            // The date is deliberately not refreshed here. The opponent-selection screen carries neither the Main screen nor the Race List anchor that the
            // date OCR needs, and the Unity Cup race handling does not look a race up by turn anyway.
            MessageLog.v(TAG, "[INFO] Bot is awaiting opponent selection for a Unity Cup race.")
            true
        } else {
            MessageLog.i(TAG, "[INFO] Bot is not at the Race Preparation screen for a mandatory race.")
            false
        }
    }

    /**
     * Checks if the bot is currently at the Racing screen.
     *
     * @param sourceBitmap Optional screenshot to check. If null, a new screenshot is captured.
     * @return True if the bot is at the Racing screen, false otherwise.
     */
    open fun checkRacingScreen(sourceBitmap: Bitmap? = null): Boolean {
        MessageLog.i(TAG, "\n[INFO] Checking if the bot is sitting on the Racing screen.")
        return if (ButtonChangeRunningStyle.check(game.imageUtils, sourceBitmap = sourceBitmap)) {
            MessageLog.v(TAG, "[INFO] Bot is at the Racing screen waiting to be skipped or done manually.")
            true
        } else {
            MessageLog.i(TAG, "[INFO] Bot is not at the Racing screen.")
            false
        }
    }

    /**
     * Checks if the bot is currently at the Ending screen detailing overall results.
     *
     * @param sourceBitmap Optional screenshot to check. If null, a new screenshot is captured.
     * @return True if the bot is at the Ending screen, false otherwise.
     */
    open fun checkEndScreen(sourceBitmap: Bitmap? = null): Boolean {
        MessageLog.i(TAG, "\n[INFO] Checking if the bot is sitting on the End screen.")
        return if (ButtonCompleteCareer.check(game.imageUtils, sourceBitmap = sourceBitmap)) {
            MessageLog.v(TAG, "[INFO] Bot is at the End screen.")
            true
        } else {
            MessageLog.i(TAG, "[INFO] Bot is not at the End screen and can keep going.")
            false
        }
    }

    /**
     * Checks if the bot should stop before the finals on `finalsStopDay`.
     *
     * @return True if the bot should stop, false otherwise.
     */
    open fun checkFinalsStop(): Boolean {
        if (!enableStopBeforeFinals) {
            Log.d(TAG, "\n[DEBUG] checkFinalsStop:: Flag is false so skipping Finals check.")
            return false
        } else if (date.day > finalsStopDay) {
            // If already past the stop turn, skip the check to prevent re-checking.
            Log.d(TAG, "\n[DEBUG] checkFinalsStop:: Turn is greater than $finalsStopDay so skipping Finals check.")
            return false
        }

        MessageLog.i(TAG, "\n[FINALS] Checking if bot should stop before the finals.")

        // Only stop if the bot progressed to the stop turn during this run.
        if (shouldStopBeforeFinals(date.day, finalsStopDay) && stopBeforeFinalsInitialTurnNumber != -1) {
            MessageLog.v(TAG, "\n[END] Detected turn $finalsStopDay. Stopping bot before the finals.")
            game.notificationMessage = "Stopping bot before the finals on turn $finalsStopDay."
            return true
        }

        // Track initial turn number on first check to avoid stopping if bot starts on the stop turn.
        if (stopBeforeFinalsInitialTurnNumber == -1) {
            stopBeforeFinalsInitialTurnNumber = date.day
        }

        return false
    }

    /**
     * Checks if the bot should stop at any of the user-specified dates.
     *
     * @return True if the bot should stop, false otherwise.
     */
    open fun checkStopAtDate(): Boolean {
        if (!enableStopAtDate) {
            Log.d(TAG, "\n[DEBUG] checkStopAtDate:: Flag is false so skipping Stop at Date check.")
            return false
        }

        MessageLog.i(TAG, "\n[DATE] Checking if bot should stop at any specified date. Current date: $date.")

        // Track initial turn number on first check to avoid stopping immediately if bot starts after the target date
        if (stopAtDateInitialTurnNumber == -1) {
            stopAtDateInitialTurnNumber = date.day
        }

        for (stopAtDate in stopAtDates) {
            val parts = stopAtDate.split(" ")
            if (parts.size != 3) {
                MessageLog.e(TAG, "[ERROR] checkStopAtDate:: Invalid Stop at Date format for '$stopAtDate'. Expected 'YEAR MONTH PHASE'")
                continue
            }

            val targetYear =
                try {
                    DateYear.valueOf(parts[0].uppercase())
                } catch (_: IllegalArgumentException) {
                    null
                }
            val targetMonth =
                try {
                    DateMonth.valueOf(parts[1].uppercase())
                } catch (_: IllegalArgumentException) {
                    null
                }
            val targetPhase =
                try {
                    DatePhase.valueOf(parts[2].uppercase())
                } catch (_: IllegalArgumentException) {
                    null
                }

            if (targetYear == null || targetMonth == null || targetPhase == null) {
                MessageLog.e(TAG, "[ERROR] checkStopAtDate:: Invalid Stop at Date components for '$stopAtDate'.")
                continue
            }

            val targetDay = GameDate.toDay(targetYear, targetMonth, targetPhase)

            if (date.day >= targetDay && stopAtDateInitialTurnNumber <= targetDay) {
                MessageLog.v(TAG, "\n[END] Reached target date: $stopAtDate (Turn $targetDay). Stopping bot.")
                game.notificationMessage = "Stopping bot at the specified date: $stopAtDate (Turn $targetDay)"
                return true
            }
        }

        return false
    }

    /**
     * Checks if the trainee has an injury and attempts to heal it.
     *
     * @param sourceBitmap Optional pre-captured bitmap to analyze.
     * @return True if an injury was detected and healing was attempted, false otherwise.
     */
    open fun checkInjury(sourceBitmap: Bitmap? = null): Boolean {
        MessageLog.i(TAG, "\n[INJURY] Checking if there is an injury that needs healing on $date.")
        val sourceBitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()

        return when (infirmaryButton.checkDisabled(game.imageUtils, sourceBitmap)) {
            true -> {
                MessageLog.i(TAG, "[INJURY] No injury detected.")
                false
            }

            false -> {
                MessageLog.v(TAG, "[INJURY] Injury detected. Attempting to heal...")
                if (infirmaryButton.click(game.imageUtils, sourceBitmap = sourceBitmap)) {
                    game.wait(game.dialogWaitDelay)
                    ButtonOk.click(game.imageUtils, region = game.imageUtils.regionMiddle)
                    game.wait(game.dialogWaitDelay)

                    if (IconInfirmaryEventHeader.check(game.imageUtils)) {
                        MessageLog.v(TAG, "[INJURY] Injury detected and attempted to heal.")
                    } else {
                        MessageLog.v(TAG, "[INJURY] Injury detected and no follow-up Infirmary event appeared.")
                    }
                    true
                } else {
                    MessageLog.w(TAG, "[WARN] checkInjury:: Injury detected but failed to click Infirmary button.")
                    false
                }
            }

            null -> {
                MessageLog.i(TAG, "[INJURY] Could not find the Infirmary button so it must be grayed out.")
                false
            }
        }
    }

    /**
     * Returns whether the trainee is currently in the URA Finale. A scenario without it (Grandmasters) plays its final turns as ordinary turns.
     *
     * @return True if in the URA Finale, false otherwise.
     */
    open fun checkFinals(): Boolean {
        return date.bIsFinaleSeason && hasUraFinale
    }

    /**
     * Updates the current date by detecting it on screen.
     *
     * @param isOnMainScreen If true, checks the Main screen for the date directly. Defaults to true.
     * @return True if the date changed, false otherwise.
     */
    open fun updateDate(isOnMainScreen: Boolean = true): Boolean {
        MessageLog.i(TAG, "[DATE] Attempting to update the current date.")
        val prevDay: Int = date.day
        if (!date.update(game.imageUtils, scenario = game.scenario, isOnMainScreen = isOnMainScreen)) {
            MessageLog.e(TAG, "[ERROR] updateDate:: date.update() failed to update date.")
            return false
        }
        bHasReadDate = true
        ScreenshotArchive.setCurrentTurn(date.day)

        if (date.day == prevDay) {
            Log.d(TAG, "[DEBUG] updateDate:: Date did not change.")
            return false
        } else {
            MessageLog.v(TAG, "[DATE] New date: $date")
            MemoryLog.log("day=${date.day}")
            return true
        }
    }

    /**
     * Refreshes the date before a mandatory race when the Main screen was skipped on the way in.
     *
     * A training or rest action advances the game into the mandatory race screens, bypassing the Main screen where [updateDate] normally runs.
     * Without this, the race name is looked up against the previous turn, which matches the wrong race and gets the wrong per-distance running style.
     *
     * Only call this from a screen the date OCR can actually read, which means one that carries the Main screen or the Race List anchor.
     * The Unity Cup opponent-selection screen carries neither, so [checkMandatoryRacePrepScreen] skips it.
     */
    private fun refreshDateForMandatoryRace() {
        if (bHasCheckedDateThisTurn) return

        // Only the date is refreshed, so bHasCheckedDateThisTurn is left alone and the remaining turn-start updates still run at the Main screen.
        // Passing isOnMainScreen = false makes the OCR try the Race List anchor before falling back to the Main screen one.
        if (updateDate(isOnMainScreen = false)) {
            ScreenshotArchive.captureTurn(date.day, "mandatory-race")
        }
    }

    /**
     * Handles the Inheritance event if detected on the screen.
     *
     * @param sourceBitmap Optional screenshot to check. If null, a new screenshot is captured.
     * @return True if the Inheritance event occurred and was accepted, false otherwise.
     */
    open fun handleInheritanceEvent(sourceBitmap: Bitmap? = null): Boolean {
        // Stop checking after Senior Year Early Apr.
        return if (date.day <= 56) {
            if (ButtonInheritance.click(game.imageUtils, sourceBitmap = sourceBitmap)) {
                MessageLog.v(TAG, "\n[INFO] Claimed an inheritance on $date.")
                trainee.bHasUpdatedAptitudes = false
                true
            } else {
                false
            }
        } else {
            false
        }
    }

    /**
     * Attempts to recover the trainee's energy.
     *
     * @param sourceBitmap Optional pre-captured bitmap to analyze.
     * @return True if energy was successfully recovered, false otherwise.
     */
    open fun recoverEnergy(sourceBitmap: Bitmap? = null): Boolean {
        MessageLog.v(TAG, "\n[ENERGY] Now starting attempt to recover energy on $date.")
        val sourceBitmap: Bitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()

        // First, try to handle recreation date which also recovers energy if a date is available.
        // Skip recreation date if it's already completed (will only be used for mood recovery).
        // While the schedule is active, a pending date is reserved for it and trainee recreation does not restore energy, so skip straight to resting.
        // Once the schedule is abandoned, resting here advances the date chain again.
        val bTriedRecreationDate = !isScheduleActive() && !recreationDateCompleted && IconRecreationDate.check(game.imageUtils, sourceBitmap = sourceBitmap)
        if (bTriedRecreationDate && handleRecreationDate(recoverMoodIfCompleted = false)) {
            MessageLog.v(TAG, "[ENERGY] Successfully recovered energy via recreation date.")
            return true
        }

        // A failed date attempt opened the Recreation popup after the capture above, so take a fresh one rather than tap where Rest used to be.
        val restBitmap: Bitmap = if (bTriedRecreationDate) game.imageUtils.getSourceBitmap() else sourceBitmap

        // Otherwise, fall back to the regular energy recovery logic.
        return when {
            ButtonRest.click(game.imageUtils, sourceBitmap = restBitmap) -> {
                confirmRestDialogs()
                game.waitForLoading()
                MessageLog.v(TAG, "[ENERGY] Successfully recovered energy via rest.")
                true
            }

            ButtonRestAndRecreation.click(game.imageUtils, sourceBitmap = restBitmap) -> {
                confirmRestDialogs()
                game.waitForLoading()
                MessageLog.v(TAG, "[ENERGY] Successfully recovered energy via Summer rest.")
                true
            }

            else -> {
                MessageLog.w(TAG, "[WARN] recoverEnergy:: Failed to recover energy. Moving on...")
                false
            }
        }
    }

    /**
     * Attempts to recover mood to maintain at least "Above Normal" status.
     *
     * @param sourceBitmap Optional pre-captured bitmap to analyze.
     * @param targetMood The mood level to recover to. Defaults to GREAT.
     * @return True if mood was successfully recovered, false otherwise.
     */
    open fun recoverMood(sourceBitmap: Bitmap? = null, targetMood: Mood = Mood.GOOD): Boolean {
        MessageLog.v(TAG, "\n[MOOD] Detecting current mood on $date.")

        val sourceBitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()

        // Make sure the trainee's mood is up to date.
        trainee.updateMood(game.imageUtils, sourceBitmap)

        MessageLog.v(TAG, "[MOOD] Detected mood to be ${trainee.mood}.")

        // Only recover mood if its below target mood and it's not Summer.
        return if (training.firstTrainingCheck && trainee.mood == Mood.NORMAL && !ButtonRestAndRecreation.check(game.imageUtils, sourceBitmap = sourceBitmap)) {
            MessageLog.v(
                TAG,
                "[MOOD] Current mood is Normal. Not recovering mood due to firstTrainingCheck flag being active. Will need to complete a training first before being allowed to recover mood.",
            )
            false
        } else if ((trainee.mood < targetMood) &&
            (
                recreationButton.check(game.imageUtils, sourceBitmap = sourceBitmap) ||
                    ButtonRestAndRecreation.check(
                        game.imageUtils,
                        sourceBitmap = sourceBitmap,
                    )
            )
        ) {
            MessageLog.v(TAG, "[MOOD] Current mood is not good (${trainee.mood}). Recovering mood now.")

            // Check if a date is available.
            if (!recreationDateCompleted && IconRecreationDate.check(game.imageUtils, sourceBitmap = sourceBitmap)) {
                if (handleRecreationDate(recoverMoodIfCompleted = true, doDateRecreation = !isScheduleActive())) {
                    MessageLog.v(TAG, "[MOOD] Successfully recovered mood via recreation date.")
                }
            } else {
                // Otherwise, recover mood as normal. Do NOT mark the date completed here: an absent date icon can simply mean the date has not unlocked yet
                // (it unlocks randomly), not that the chain is finished. Completion is set only by the authoritative LabelRecreationDateComplete check.
                // If a date really was already completed, the Recreation popup still shows, so recovering mood needs the extra step below.
                if (!recreationButton.click(game.imageUtils, sourceBitmap = sourceBitmap)) {
                    ButtonRestAndRecreation.click(game.imageUtils, sourceBitmap = sourceBitmap)
                }

                // Tap OK for the possibility of a scheduled race warning popup.
                game.wait(game.dialogWaitDelay)
                if (ButtonOk.click(game.imageUtils, region = game.imageUtils.regionMiddle)) {
                    game.waitForLoading()
                }

                // The Recreation popup is now open so an additional step is required to recover mood.
                if (LabelRecreationUmamusume.click(game.imageUtils)) {
                    MessageLog.v(TAG, "[MOOD] Recreation date is already completed. Recovering mood with the Umamusume now...")
                    game.waitForLoading()
                } else {
                    // Otherwise, dismiss the popup that says to confirm recreation if the user has not set it to skip the confirmation in their in-game settings.
                    ButtonOk.click(game.imageUtils, region = game.imageUtils.regionMiddle)
                    game.waitForLoading()
                }
                if (ButtonRestAndRecreation.check(game.imageUtils, sourceBitmap = sourceBitmap)) {
                    MessageLog.v(TAG, "[MOOD] Successfully recovered mood via Summer rest.")
                } else {
                    MessageLog.v(TAG, "[MOOD] Successfully recovered mood.")
                }
            }
            true
        } else {
            MessageLog.i(TAG, "[MOOD] Current mood is good enough or its the Summer event. Moving on...")
            false
        }
    }

    /**
     * Whether the bot should spend this turn on a recreation outing - either from the active dating schedule (pinned / catch-up turn) or from the
     * end-of-career "finish all card dates" policy once the schedule is off or abandoned. Mandatory career-goal races still outrank it.
     *
     * @param sourceBitmap An already-captured screen frame to reuse, or null to capture lazily only after the cheap turn checks pass.
     * @return True if the bot should perform a recreation outing this turn.
     */
    open fun shouldDoRecreationToday(sourceBitmap: Bitmap? = null): Boolean {
        if (recreationDateCompleted) return false
        val scheduleActive = isScheduleActive()
        val shouldRun =
            if (scheduleActive) {
                val pinnedOrBehind =
                    DatingSchedule.isPinnedRecreationTurn(date.day, recreationTurns, purePassionTurn) ||
                        (enableRecreationCatchUp && DatingSchedule.isBehindSchedule(date.day, recreationTurns, recreationOutingsStarted))
                pinnedOrBehind && !DatingSchedule.shouldHoldFinalOuting(recreationOutingsStarted, recreationTotalOutingsKnown, allowFinalOutingNow())
            } else {
                DatingSchedule.shouldForceFinishDate(
                    enabled = enableFinishAllRecreationDates,
                    chainComplete = recreationDateCompleted,
                    scheduleActive = false,
                    currentTurn = date.day,
                    lastTrainingTurn = lastTrainingTurn,
                    outingsStarted = recreationOutingsStarted,
                    totalOutingsKnown = recreationTotalOutingsKnown,
                    progressRead = recreationProgressRead,
                )
            }
        if (!shouldRun) return false
        val bitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()
        // Mandatory career-goal races cannot be skipped, so they still outrank a recreation. Scheduled (in-game agenda) and Smart Race Solver races do not - the recreation overrides them.
        if (IconRaceDayRibbon.check(game.imageUtils, sourceBitmap = bitmap) || IconGoalRibbon.check(game.imageUtils, sourceBitmap = bitmap)) {
            return false
        }
        if (!IconRecreationDate.check(game.imageUtils, sourceBitmap = bitmap)) return false
        return true
    }

    /**
     * Reads the in-game "Group Event Progress X/Y" (e.g. "3/4") from the Recreation popup or the Choose Recreation Partner dialog by OCR-ing just to the right of the
     * [LabelEventProgress] label.
     * This is the authoritative chain position - unlike the per-run counter it survives a bot restart and any dates done manually. The offset region is display-dependent,
     * so it may need on-device calibration. The debugName dumps the cropped region for tuning.
     *
     * @param sourceBitmap The current screen capture with the Recreation popup or the partner dialog open.
     * @return The (completed, total) outing counts, or null when the label or the numbers could not be read.
     */
    open fun getGroupEventProgress(sourceBitmap: Bitmap): Pair<Int, Int>? {
        val templateBitmap = LabelEventProgress.template.getBitmap(game.imageUtils) ?: return null
        val point = LabelEventProgress.findImageWithBitmap(game.imageUtils, sourceBitmap = sourceBitmap) ?: return null
        // The "X/Y" sits just right of the "Group Event Progress" pill, so anchor to the pill's right edge and match its height. This survives scrolling and resolution changes.
        val text =
            game.imageUtils.performOCROnRegion(
                sourceBitmap,
                game.imageUtils.relX(0.0, (point.x + (templateBitmap.width / 2)).toInt() + GROUP_PROGRESS_GAP_X),
                game.imageUtils.relY(0.0, (point.y - (templateBitmap.height / 2) - 4).toInt()),
                game.imageUtils.relWidth(GROUP_PROGRESS_WIDTH),
                game.imageUtils.relHeight(templateBitmap.height + 8),
                useThreshold = true,
                useGrayscale = true,
                scale = 2.0,
                ocrEngine = "tesseract",
                debugName = "GroupEventProgress",
            )
        val numbers = Regex("\\d+").findAll(text).mapNotNull { it.value.toIntOrNull() }.toList()
        if (numbers.size < 2) {
            MessageLog.w(TAG, "[WARN] getGroupEventProgress:: Could not read an X/Y progress from \"$text\".")
            return null
        }
        val completed = numbers[0]
        val total = numbers[1]
        if (total < 1 || completed < 0 || completed > total) {
            MessageLog.w(TAG, "[WARN] getGroupEventProgress:: Implausible progress $completed/$total from \"$text\".")
            return null
        }
        return Pair(completed, total)
    }

    /**
     * Backs out of the open Recreation popup or Choose Recreation Partner dialog and waits for the screen to settle.
     *
     * @return Always false, so a caller can return it directly as the "did not start an outing" result.
     */
    private fun cancelPartnerDialog(): Boolean {
        ButtonCancel.click(game.imageUtils)
        game.waitForLoading()
        return false
    }

    /**
     * Records an authoritative read of the recreation chain position, so the per-run counter is corrected to the real position and survives a bot restart or dates done manually. Both
     * readers (the chevron row and the in-game "X/Y" text) land here so the three fields never drift apart.
     *
     * @param source Human-readable name of the reader, used in the log line.
     * @param progress The (completed, total) outing counts, or null when that reader could not resolve them.
     */
    private fun applyChainProgress(source: String, progress: Pair<Int, Int>?) {
        val (completed, total) = progress ?: return
        recreationOutingsStarted = completed
        recreationTotalOutingsKnown = total
        recreationProgressRead = true
        MessageLog.i(TAG, "[RECREATION_DATE] Event progress read from $source as $completed/$total.")
    }

    /** Emits the consistent recreation-chain progress line shared by every outcome branch of [handleRecreationDate], honest about progress not yet read. */
    private fun logRecreationProgress() {
        val phrase = DatingSchedule.formatRecreationProgress(recreationOutingsStarted, recreationTotalOutingsKnown, recreationProgressRead, recreationDateCompleted)
        MessageLog.i(TAG, "[RECREATION_DATE] Progress: $phrase.")
    }

    /** Whether the final chain outing may be taken right now - only on the Pure Passion turn (or when the schedule or Pure Passion turn is off). */
    private fun allowFinalOutingNow(): Boolean = DatingSchedule.allowFinalOuting(enableDatingSchedule, purePassionTurn, date.day)

    /** Taps OK on the rest dialog and again for a possible scheduled-race warning. The taps land together, so a pause waits until both are done. */
    private fun confirmRestDialogs() {
        BotHold.deferPause {
            ButtonOk.click(game.imageUtils, region = game.imageUtils.regionMiddle)
            // Another OK tap for the possibility of a scheduled race warning popup.
            game.wait(game.dialogWaitDelay)
            ButtonOk.click(game.imageUtils, region = game.imageUtils.regionMiddle)
        }
    }

    /** Whether the recreation schedule is actively driving decisions: enabled and not abandoned (the Pure Passion window has not passed with the chain unfinished). */
    private fun isScheduleActive(): Boolean = enableDatingSchedule && !DatingSchedule.isScheduleAbandoned(purePassionTurn, date.day, recreationDateCompleted)

    /**
     * Handles the Recreation date event if detected on the screen.
     *
     * @param recoverMoodIfCompleted If true, recovers mood if the date was already completed.
     * @param allowFinalOuting If false, the final outing in the chain is held back (the bot backs out of the partner dialog) so it can be done on the Pure Passion turn.
     * @param doDateRecreation If true, advance the support-card date chain (tap the group event). If false, recreate with the trainee instead - used for opportunistic mood / energy recovery so the schedule alone drives the date chain.
     * @return True if the Recreation date event was successfully completed, false otherwise.
     */
    open fun handleRecreationDate(recoverMoodIfCompleted: Boolean = false, allowFinalOuting: Boolean = true, doDateRecreation: Boolean = true): Boolean {
        return if (recreationButton.click(game.imageUtils)) {
            // Tap OK for the possibility of a scheduled race warning popup.
            game.wait(game.dialogWaitDelay)
            ButtonOk.click(game.imageUtils, region = game.imageUtils.regionMiddle)

            MessageLog.v(TAG, "\n[RECREATION_DATE] Recreation has a possible date available.")
            game.wait(1.0)
            // One capture serves both the completion check and the chevron read below - nothing taps the screen between them.
            val popupBitmap = game.imageUtils.getSourceBitmap()
            // Check if all of the possible dates have been completed.
            if (LabelRecreationDateComplete.check(game.imageUtils, sourceBitmap = popupBitmap)) {
                MessageLog.v(TAG, "[RECREATION_DATE] Recreation date is already completed.")
                recreationDateCompleted = true
                recreationProgressRead = true
                logRecreationProgress()
                if (recoverMoodIfCompleted) {
                    MessageLog.v(TAG, "[RECREATION_DATE] Mood requires recovery. Recovering mood with the Umamusume now...")
                    LabelRecreationUmamusume.click(game.imageUtils)
                    game.waitForLoading()
                    true
                } else {
                    MessageLog.i(TAG, "[RECREATION_DATE] Mood does not require recovery. Moving on...")
                    ButtonCancel.click(game.imageUtils)
                    true
                }
            } else {
                // Read the chain position from the Event Progress chevron row on the base recreation popup (blue = done, gray = pending). This is the primary signal - it works for the
                // chevron-only dates that show no "X/Y" text and covers both the group-dialog and legacy paths below. The per-run counter is still incremented after the date is started.
                // Group cards such as Team Sirius show "Group Event Progress X/Y" text on this popup instead of chevrons, so that text is read next.
                val chevronProgress = game.imageUtils.countEventProgressChevrons(popupBitmap)
                if (chevronProgress != null) {
                    applyChainProgress("chevrons", chevronProgress)
                } else {
                    applyChainProgress("the popup's X/Y text", getGroupEventProgress(popupBitmap))
                }
                // If not complete, handle both regular support dates and Group Support Card dates.
                // Group Support Cards open a "Choose Recreation Partner" dialog.
                if (IconRecreationDateOpen.click(game.imageUtils)) {
                    game.wait(1.0)
                    MessageLog.v(TAG, "[RECREATION_DATE] Choose Recreation Partner dialog opened.")

                    if (!doDateRecreation) {
                        // The schedule drives the date chain, so an opportunistic recovery recreation goes to the trainee (normal recreation) and leaves the chain alone.
                        if (LabelRecreationUmamusume.click(game.imageUtils)) {
                            MessageLog.v(TAG, "[RECREATION_DATE] Recreating with the trainee (normal recreation), leaving the date chain for the schedule.")
                            game.waitForLoading()
                            true
                        } else {
                            // The trainee option was not found, so back out of the partner dialog rather than leave it open to desync the next turn.
                            MessageLog.w(TAG, "[WARN] handleRecreationDate:: Could not find the trainee recreation option. Backing out of the partner dialog.")
                            cancelPartnerDialog()
                        }
                    } else {
                        // Fall back to OCR-ing the in-game "X/Y" group-event progress only when the chevron read above did not resolve. This is the authoritative chain position when the
                        // text is present, so it holds correctly even after a bot restart or manual play.
                        if (!recreationProgressRead) {
                            applyChainProgress("the X/Y text", getGroupEventProgress(game.imageUtils.getSourceBitmap()))
                        }

                        if (DatingSchedule.shouldHoldFinalOuting(recreationOutingsStarted, recreationTotalOutingsKnown, allowFinalOuting)) {
                            // The next outing would complete the chain and trigger Pure Passion. This is not the Pure Passion turn, so back out and leave the final for that turn.
                            MessageLog.i(TAG, "[RECREATION_DATE] Next outing is the final one. Holding it for the Pure Passion turn. Backing out.")
                            cancelPartnerDialog()
                        } else {
                            // Search directly inside the Choose Recreation Partner dialog interior first so inner scroll corners
                            // cannot clip Row 4 (e.g. y=968). Fall back to ScrollList only if no chevron matched.
                            var dateTapped = false
                            val dialogRegion =
                                intArrayOf(
                                    game.imageUtils.relWidth(80),
                                    game.imageUtils.relHeight(350),
                                    game.imageUtils.relWidth(920),
                                    game.imageUtils.relHeight(1100),
                                )
                            val directChevron = ButtonEventProgressChevron.findAll(game.imageUtils, region = dialogRegion).minByOrNull { it.y }
                            if (directChevron != null) {
                                MessageLog.i(TAG, "[RECREATION_DATE] Tapping event progress chevron inside dialog at ${directChevron.x.toInt()}, ${directChevron.y.toInt()}.")
                                game.tap(directChevron.x, directChevron.y)
                                game.waitForLoading()
                                dateTapped = true
                            }
                            if (!dateTapped) {
                                ScrollList.processWithFallback(
                                    game,
                                    fallbackComponent = ButtonEventProgressChevron,
                                    bForceComponentDetection = true,
                                    // The Choose Recreation Partner popup is a dialog, so use the dialog scroll-list corners rather than full-screen ones
                                    // (which matched a lower box starting around y=641 and clipped the top two rows).
                                    listTopLeftComponent = IconDialogScrollListTopLeft,
                                    listBottomRightComponent = IconDialogScrollListBottomRight,
                                    onEntry = { _, entry ->
                                        MessageLog.i(TAG, "[INFO] Found entry: $entry at ${entry.bbox.cx}, ${entry.bbox.cy}")
                                        game.tap(entry.bbox.cx.toDouble(), entry.bbox.cy.toDouble())
                                        game.waitForLoading()
                                        dateTapped = true
                                        true
                                    },
                                )
                            }
                            if (!dateTapped) {
                                // Last-resort fallback across the full screen if both dialog region and ScrollList missed open rows.
                                val chevron = ButtonEventProgressChevron.findAll(game.imageUtils).minByOrNull { it.y }
                                if (chevron != null) {
                                    MessageLog.i(TAG, "[RECREATION_DATE] The partner list missed the open rows. Tapping the topmost chevron at ${chevron.x.toInt()}, ${chevron.y.toInt()}.")
                                    game.tap(chevron.x, chevron.y)
                                    game.waitForLoading()
                                    dateTapped = true
                                }
                            }
                            // A tap on a locked or finished row does nothing and leaves the partner dialog open.
                            val bResult = dateTapped && DialogUtils.getDialogOrNull(game.imageUtils)?.name != DialogChooseRecreationPartner.name

                            if (!bResult && dateTapped) {
                                MessageLog.w(TAG, "[WARN] handleRecreationDate:: The partner dialog stayed open after the tap, so no date started. Recreating with the trainee instead.")
                                cancelPartnerDialog()
                                if (LabelRecreationUmamusume.click(game.imageUtils)) {
                                    game.waitForLoading()
                                    true
                                } else {
                                    cancelPartnerDialog()
                                }
                            } else if (bResult) {
                                recreationOutingsStarted++
                                MessageLog.v(TAG, "[RECREATION_DATE] Started a date from the partner selection dialog.")
                                logRecreationProgress()
                                game.waitForLoading()
                                true
                            } else {
                                MessageLog.e(TAG, "[ERROR] handleRecreationDate:: Failed to find any date progress labels in the partner selection dialog. Backing out.")
                                cancelPartnerDialog()
                            }
                        }
                    }
                } else if (LabelEventProgress.click(game.imageUtils)) {
                    // Legacy support cards or situations where the dialog doesn't apply.
                    recreationOutingsStarted++
                    game.waitForLoading()
                    MessageLog.v(TAG, "[RECREATION_DATE] Recreation date can be done.")
                    logRecreationProgress()
                    true
                } else {
                    // Close the Recreation popup so the caller's next tap lands on the Main screen instead of the popup.
                    MessageLog.e(TAG, "[ERROR] handleRecreationDate:: Failed to find a way to start the recreation date. Closing the Recreation popup.")
                    cancelPartnerDialog()
                }
            }
        } else {
            false
        }
    }

    /**
     * Handles the Claw Machine event by attempting to complete it with three long-press attempts.
     *
     * @return True if the claw machine was successfully completed, false otherwise.
     */
    open fun handleClawMachine(): Boolean {
        MessageLog.v(TAG, "\n[CLAW_MACHINE] Starting Claw Machine attempt...")

        // Find the Claw Machine button location.
        val buttonLocation = ButtonClawMachine.find(game.imageUtils)
        val buttonPoint = buttonLocation.first
        if (buttonPoint == null) {
            MessageLog.w(TAG, "[WARN] handleClawMachine:: Could not find the Claw Machine button. Aborting.")
            return false
        }

        val imageName = ButtonClawMachine.template.path
        val pressDurations = listOf(1.90, 1.00, 0.65)

        // Perform three attempts with different press durations.
        for (attempt in 1..3) {
            val pressDuration = pressDurations[attempt - 1]
            MessageLog.i(TAG, "[CLAW_MACHINE] Attempt $attempt: Long pressing for ${pressDuration}s...")

            // Perform long press on the button.
            game.gestureUtils.tap(buttonPoint.x, buttonPoint.y, imageName, longPress = true, pressDuration = pressDuration)

            if (attempt < 3) {
                // After attempts 1 and 2, wait for the button to reappear.
                MessageLog.i(TAG, "[CLAW_MACHINE] Waiting for the Claw Machine button to reappear after attempt $attempt...")
                var buttonReappeared = false
                val maxWaitTime = 30.0
                val checkInterval = 1.0
                var elapsedTime = 0.0

                while (elapsedTime < maxWaitTime) {
                    if (ButtonClawMachine.check(game.imageUtils)) {
                        buttonReappeared = true
                        break
                    }
                    game.wait(checkInterval, skipWaitingForLoading = true)
                    elapsedTime += checkInterval
                }

                if (!buttonReappeared) {
                    MessageLog.w(TAG, "[WARN] handleClawMachine:: The Claw Machine button did not reappear within $maxWaitTime seconds after attempt $attempt.")
                }

                game.wait(1.0)
            } else {
                MessageLog.v(TAG, "[CLAW_MACHINE] Final attempt completed.")
                return true
            }
        }

        return false
    }

    /**
     * Handles the skill list screen to purchase skills.
     *
     * This function initiates the skill purchasing process using the specified
     * skill plan. If no plan name is provided, the default skill plan is used.
     *
     * @param skillPlanName The optional name of the skill plan to use.
     * @return True if the skill purchasing process was successful, false otherwise.
     */
    open fun handleSkillListScreen(skillPlanName: String? = null): Boolean {
        MessageLog.v(TAG, "[SKILLS] Beginning process to purchase skills...")
        return skillPlan.start(skillPlanName)
    }

    /**
     * Opens the Umamusume Details dialog to update trainee aptitudes.
     *
     * This function only opens the dialog - the actual aptitude update is performed
     * by [handleDialogs] when it processes the "umamusume_details" dialog.
     */
    open fun openAptitudesDialog() {
        MessageLog.d(TAG, "[DEBUG] openAptitudesDialog:: Opening aptitudes dialog...")
        ButtonHomeFullStats.click(game.imageUtils)
        game.wait(game.dialogWaitDelay, skipWaitingForLoading = true)
    }

    /**
     * Computes the trainee's estimated overall rank from the latest stats, aptitudes, and owned skills, and stores it on the trainee for logging and the dashboard. Skips
     * computation until stats have been read at least once. Each owned skill is scored via its `eval_pt` and an aptitude checkType derived from its condition. This mirrors the
     * UmaTools calculator, so the result is an estimate.
     */
    fun updateEstimatedRank() {
        if (!trainee.bHasUpdatedStats) return
        val aptitudes =
            RankAptitudes(
                turf = trainee.trackSurfaceAptitudes[TrackSurface.TURF]?.name ?: "G",
                dirt = trainee.trackSurfaceAptitudes[TrackSurface.DIRT]?.name ?: "G",
                sprint = trainee.trackDistanceAptitudes[TrackDistance.SPRINT]?.name ?: "G",
                mile = trainee.trackDistanceAptitudes[TrackDistance.MILE]?.name ?: "G",
                medium = trainee.trackDistanceAptitudes[TrackDistance.MEDIUM]?.name ?: "G",
                long = trainee.trackDistanceAptitudes[TrackDistance.LONG]?.name ?: "G",
                front = trainee.runningStyleAptitudes[RunningStyle.FRONT_RUNNER]?.name ?: "G",
                pace = trainee.runningStyleAptitudes[RunningStyle.PACE_CHASER]?.name ?: "G",
                late = trainee.runningStyleAptitudes[RunningStyle.LATE_SURGER]?.name ?: "G",
                end = trainee.runningStyleAptitudes[RunningStyle.END_CLOSER]?.name ?: "G",
            )
        val skillInputs =
            trainee.ownedSkillNames.toList().mapNotNull { skillName ->
                val data = game.skillDatabase.getSkillData(skillName) ?: return@mapNotNull null
                SkillScoreInput(data.evalPt, SkillDatabase.deriveCheckType(data.condition, data.precondition))
            }
        trainee.estimatedRank =
            estimateRank(
                trainee.stats.speed,
                trainee.stats.stamina,
                trainee.stats.power,
                trainee.stats.guts,
                trainee.stats.wit,
                skillInputs,
                aptitudes,
                trainee.uniqueSkillLevel,
            )
    }

    /**
     * Sends the trainee's owned skills to the Remote Log Viewer's Skills panel, each with its in-game category color (green/blue/yellow/red) plus gold / unique / negative flags
     * derived from the skill's icon id via SkillData, the unique skill's level, and its description and icon id for the panel's hover tooltip. Safe to call whenever the owned-skill set changes.
     */
    fun broadcastOwnedSkills() {
        val skills = org.json.JSONArray()
        var bAssignedUniqueLevel = false
        for (name in trainee.ownedSkillNames) {
            val data = game.skillDatabase.getSkillData(name)
            val obj = org.json.JSONObject()
            obj.put("name", name)
            // Category color (green/blue/yellow/red) drives the pill's bullet; the flags below layer the unique/negative/gold treatment on top on the frontend.
            obj.put("color", data?.type?.name?.lowercase() ?: "")
            obj.put("gold", data?.bIsGold ?: false)
            obj.put("unique", data?.bIsUnique ?: false)
            obj.put("negative", data?.bIsNegative ?: false)
            obj.put("evalPt", data?.evalPt ?: 0)
            // Description and icon id feed the frontend hover tooltip (name + desc_en + GameTora-hosted icon).
            obj.put("desc", data?.description ?: "")
            obj.put("iconId", data?.iconId ?: 0)
            // Only the first unique skill (the trainee's own, read from the first Skills-tab cell) carries a level.
            // Unique skills bought from other trainees never have one, so only the first unique gets it.
            if (data?.bIsUnique == true && !bAssignedUniqueLevel && trainee.uniqueSkillLevel > 0) {
                obj.put("level", trainee.uniqueSkillLevel)
                bAssignedUniqueLevel = true
            }
            skills.put(obj)
        }
        val json = org.json.JSONObject()
        json.put("skills", skills)
        LogStreamServer.broadcastSkillsSnapshot(json.toString())
    }

    /**
     * Opens the Umamusume Class dialog to update trainee fan count.
     *
     * This function only opens the dialog - the actual fan count update is performed
     * by [handleDialogs] when it processes the "umamusume_class" dialog.
     */
    open fun openFansDialog() {
        MessageLog.d(TAG, "[DEBUG] openFansDialog:: Opening fans dialog...")
        ButtonHomeFansInfo.click(game.imageUtils, region = game.imageUtils.regionBottomHalf, tries = 10)
        bHasTriedCheckingFansToday = true
        game.wait(game.dialogWaitDelay, skipWaitingForLoading = true)
    }

    /**
     * Detects the trainee's current fan count class from the main screen.
     *
     * This reads the fan count class label directly from the screen using OCR
     * without opening any dialogs.
     *
     * @param bitmap Optional pre-captured bitmap to analyze.
     * @return The detected [FanCountClass], or null if detection failed.
     */
    open fun getFanCountClass(bitmap: Bitmap? = null): FanCountClass? {
        val bitmap: Bitmap = bitmap ?: game.imageUtils.getSourceBitmap()
        val templateBitmap: Bitmap? = ButtonHomeFansInfo.template.getBitmap(game.imageUtils)
        if (templateBitmap == null) {
            MessageLog.e(TAG, "[ERROR] getFanCountClass:: Could not get template bitmap for ButtonHomeFansInfo: ${ButtonHomeFansInfo.template.path}.")
            return null
        }
        val point: Point? = ButtonHomeFansInfo.findImageWithBitmap(game.imageUtils, sourceBitmap = bitmap)
        if (point == null) {
            MessageLog.w(TAG, "[WARN] getFanCountClass:: Could not find ButtonHomeFansInfo.")
            return null
        }

        val bbox =
            BoundingBox(
                x = game.imageUtils.relX(0.0, (point.x - (templateBitmap.width / 2)).toInt() - 180),
                // Add a small buffer to vertical component.
                y = game.imageUtils.relY(0.0, (point.y - 16).toInt()),
                w = game.imageUtils.relWidth(180),
                // 32px minimum for Google ML Kit.
                h = game.imageUtils.relHeight(32),
            )

        val text: String =
            game.imageUtils.performOCROnRegion(
                bitmap,
                bbox.x,
                bbox.y,
                bbox.w,
                bbox.h,
                useThreshold = false,
                useGrayscale = true,
                scale = 1.0,
                ocrEngine = "tesseract",
                debugName = "getFanCountClass",
            )
        val fanCountClass: FanCountClass? = FanCountClass.fromName(text.replace(" ", "_"))
        if (fanCountClass == null) {
            MessageLog.w(TAG, "[WARN] getFanCountClass:: Failed to match text to a FanCountClass: $text")
        }
        return fanCountClass
    }

    /**
     * Called when the bot encounters a scheduled race and reaches the Race Prep screen
     * before starting the race.
     *
     * This provides a hook for scenarios to perform actions such as using race items.
     */
    open fun onScheduledRacePrepScreen() {}

    /**
     * Picks the option of a scenario event that the event database does not know, such as a Grandmasters goddess choice.
     *
     * @param rawTitle The event title as OCR read it.
     * @return The 0-based option to pick, or null to leave the event to the standard handling.
     */
    open fun pickScenarioEventOption(rawTitle: String): Int? = null

    /**
     * Handles the fallback logic when racing fails.
     *
     * This includes checking for mandatory race detection and falling back to training.
     *
     * @return True if the bot should break out of the main loop, false otherwise.
     */
    open fun handleRaceEventFallback(): Boolean {
        if (racing.detectedMandatoryRaceCheck) {
            MessageLog.v(TAG, "\n[END] Stopping bot due to detection of Mandatory Race.")
            game.notificationMessage = "Stopping bot due to detection of Mandatory Race."
            if (DiscordUtils.enableDiscordNotifications) {
                DiscordUtils.queue.add("```diff\n- ${MessageLog.getSystemTimeString()} Stopping bot due to detection of Mandatory Race.\n```")
            }
            return true
        }
        ButtonBack.click(game.imageUtils)
        ButtonCancel.click(game.imageUtils)
        ButtonClose.click(game.imageUtils)
        game.wait(1.0)
        training.handleTraining()
        return false
    }

    /**
     * Performs miscellaneous checks to resolve instances where the bot might be stuck.
     *
     * @param sourceBitmap Optional screenshot to check. If null, a new screenshot is captured.
     * @return True if a misc check handled the current screen, false otherwise.
     */
    open fun performMiscChecks(sourceBitmap: Bitmap? = null): Boolean {
        MessageLog.i(TAG, "\n[MISC] Beginning check for misc cases...")

        val bitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()

        if (ButtonNext.click(game.imageUtils, sourceBitmap = bitmap)) {
            // Now confirm the completion of a Training Goal popup.
            MessageLog.i(TAG, "[MISC] Popup detected that needs to be dismissed with the \"Next\" button.")
            game.wait(2.0)
            ButtonNext.click(game.imageUtils)
            game.wait(1.0)
            return true
        } else if (ButtonClawMachine.check(game.imageUtils, sourceBitmap = bitmap)) {
            if (enableClawMachineAttempt) {
                handleClawMachine()
                return true
            } else {
                // Stop when the bot has reached the Claw Machine Event.
                MessageLog.v(TAG, "\n[END] Bot will stop due to the detection of the Claw Machine Event.")
                game.notificationMessage = "Bot will stop due to the detection of the Claw Machine Event."
                if (DiscordUtils.enableDiscordNotifications) {
                    DiscordUtils.queue.add("```diff\n- ${MessageLog.getSystemTimeString()} Bot will stop due to the detection of the Claw Machine Event.\n```")
                }
                throw CampaignBreakpointException(game.notificationMessage)
            }
        } else if (
            LabelOrdinaryCuties.check(game.imageUtils, sourceBitmap = bitmap) &&
            ButtonClawMachineOk.check(game.imageUtils, sourceBitmap = bitmap)
        ) {
            ButtonClawMachineOk.click(game.imageUtils, sourceBitmap = bitmap)
            game.waitForLoading()
            MessageLog.v(TAG, "[CLAW_MACHINE] Event exited.")
            return true
        } else if (ButtonNextRaceEnd.click(game.imageUtils, sourceBitmap = bitmap)) {
            MessageLog.i(TAG, "[MISC] Ended a leftover race.")
            // Clicking this button triggers connection to server.
            game.waitForLoading()
            return true
        } else if (IconRaceNotEnoughFans.check(game.imageUtils, sourceBitmap = bitmap)) {
            MessageLog.i(TAG, "[MISC] There was a popup about insufficient fans.")
            markRacingPopup()
            ButtonCancel.click(game.imageUtils, sourceBitmap = bitmap)
            return true
        } else if (ButtonBack.click(game.imageUtils, sourceBitmap = bitmap)) {
            MessageLog.i(TAG, "[MISC] Navigating back a screen since all the other misc checks have been completed.")
            game.wait(1.0)
            return true
        } else if (ButtonSkip.click(game.imageUtils, sourceBitmap = bitmap)) {
            MessageLog.i(TAG, "[MISC] Clicked skip button.")
            return true
        } else if (!BotService.isRunning) {
            MessageLog.v(TAG, "\n[END] BotService is not running. Exiting now...")
            throw InterruptedException()
        } else if (ButtonCancel.check(game.imageUtils, sourceBitmap = bitmap)) {
            consecutiveButtonCancelMatches++
            if (consecutiveButtonCancelMatches >= WARNING_POPUP_CONFIRM_THRESHOLD) {
                MessageLog.v(TAG, "\n[END] Bot may have encountered a warning popup. Exiting now...")
                game.notificationMessage = "Bot may have encountered a warning popup"
                if (DiscordUtils.enableDiscordNotifications) {
                    DiscordUtils.queue.add("```diff\n- ${MessageLog.getSystemTimeString()} Bot may have encountered a warning popup. Exiting now...\n```")
                }
                throw CampaignBreakpointException(game.notificationMessage)
            }
            MessageLog.i(TAG, "[MISC] ButtonCancel matched ($consecutiveButtonCancelMatches/$WARNING_POPUP_CONFIRM_THRESHOLD). Will exit if it persists across consecutive iterations.")
            return false
        } else {
            consecutiveButtonCancelMatches = 0
            MessageLog.i(TAG, "[MISC] Did not detect any popups or the Claw Machine on the screen. Moving on...")
        }

        return false
    }

    /**
     * Handles all main screen logic including daily updates, racing decisions, and training.
     *
     * This is the primary decision-making function that determines what action the bot
     * should take when at the main screen. It handles date changes, aptitude/fan updates,
     * race detection, mood recovery, and training.
     *
     * The caller confirms the bot is at the Main screen with `checkMainScreen()` before calling this.
     *
     * @return True if the main screen was handled, false otherwise.
     */
    open fun handleMainScreen(): Boolean {
        // Scenario-specific pre-update hook.
        onBeforeMainScreenUpdate()

        // Perform first-time setup of loading the user's race agenda if needed.
        racing.loadUserRaceAgenda()

        val sourceBitmap = game.imageUtils.getSourceBitmap()

        // Operations to be done every time the date changes.
        // Skip if we've already checked the date this turn and no game-advancing action was taken.
        if (!bHasCheckedDateThisTurn) {
            // Returning from the aptitudes or fans dialog the bot opened itself is still the same turn, so the date read is skipped.
            val dateChanged = if (bDateReadBeforeOwnDialog) false else updateDate().also { checkFrozenTurn() }
            bDateReadBeforeOwnDialog = false
            val bRacingPopupThisTurn = bRacingPopupBeforeDateRead
            bRacingPopupBeforeDateRead = false
            // Show the new turn now, so a planned stop in performGlobalChecks() reports this turn and not the last one.
            DecisionTracer.pushProgress(date.day, finalPhaseTurns, finalPhaseLabel)
            ScreenshotArchive.captureTurn(date.day, "main", sourceBitmap)
            // Once-per-run: log the Smart Race Solver Preview schedule and seed mid-run history
            // recovery now that the date is known, so it appears in logs before shop/items.
            SmartRaceSolverIntegration.runStartupHooks(game = game, currentTurn = date.day, scenario = game.scenario)
            if (dateChanged || !trainee.bHasUpdatedStats) {
                // Reset common daily flags. A racing popup closed just before this read came up at the start of this new turn, so it still forces a race.
                racing.encounteredRacingPopup = bRacingPopupThisTurn
                racing.raceRepeatWarningCheck = false
                bHasTriedCheckingFansToday = false
                bHasCheckedForMaidenRaceToday = false

                // Reset scenario-specific daily flags.
                resetDailyFlags()
            }
            if (dateChanged || !trainee.bHasUpdatedStats || bForceTurnStartUpdates) {
                bForceTurnStartUpdates = false

                // Perform parallel turn-start updates (stats, mood, energy, fans, etc.).
                performTurnStartUpdates(sourceBitmap)

                // Scenario-specific post-update hook.
                onAfterTurnStartUpdates()
            }

            // Since we're at the main screen, we don't need to worry about this
            // flag anymore since we will update our aptitudes here if needed.
            trainee.bTemporaryRunningStyleAptitudesUpdated = false

            if (!trainee.bHasUpdatedAptitudes) {
                openAptitudesDialog()
                if (closeOwnDialog()) return true
            }

            val bIsScheduledRaceDayInitial = LabelScheduledRace.check(game.imageUtils, sourceBitmap = sourceBitmap)
            val bIsMandatoryRaceDayInitial = IconRaceDayRibbon.check(game.imageUtils, sourceBitmap = sourceBitmap)

            if (!date.bIsFinaleSeason && !bIsMandatoryRaceDayInitial && !bIsScheduledRaceDayInitial && bNeedToCheckFans && !bHasTriedCheckingFansToday) {
                openFansDialog()
                if (closeOwnDialog()) return true
            }

            // Mark that we've checked the date this turn.
            bHasCheckedDateThisTurn = true
        }

        // Perform global checks (skill point check, stop at date, finals stop).
        // These can throw CampaignBreakpointException or InterruptedException to stop the bot.
        if (performGlobalChecks()) {
            return true
        }

        // Compute the estimated overall rank, then print the trainee info after all turn-start updates and potential fan count updates.
        updateEstimatedRank()
        trainee.logInfo(game.scenario)

        // Surface analytics right after the trainee scan, before the scenario item/shop pass, so a restart shows the resumed run promptly.
        RunAnalytics.onTurnStart(trainee, date)

        // Scenario-specific main screen entry hook (e.g. for item usage).
        onMainScreenEntry()

        // Open the per-turn structured decision log. Snapshots state after onMainScreenEntry so item-consumption effects are visible.
        decisionTracer.startTurn(
            date = date,
            trainee = trainee,
            inventorySnapshot = gatherDecisionInventory(),
            settings = gatherDecisionSettings(),
            extraState = gatherDecisionExtraState(),
            finalTurns = finalPhaseTurns,
            finalLabel = finalPhaseLabel,
        )

        // Decision-making process.
        val action = decideNextAction()
        val bIsScheduledRaceDay = LabelScheduledRace.check(game.imageUtils)
        return executeAction(action, bIsScheduledRaceDay)
    }

    /**
     * Stops the bot when the Main screen keeps showing the same turn. Each date read here follows an action that should end the turn, so
     * [FROZEN_TURN_LIMIT] reads of one turn in a row mean the game stopped taking taps, like a frozen game that still shows its last frame.
     *
     * @throws BotStopException When the same turn was read [FROZEN_TURN_LIMIT] times in a row.
     */
    private fun checkFrozenTurn() {
        if (date.day != lastMainScreenDay) {
            lastMainScreenDay = date.day
            sameTurnMainScreenReads = 1
            return
        }
        sameTurnMainScreenReads++
        if (sameTurnMainScreenReads >= FROZEN_TURN_LIMIT) {
            throw GameRestartableException("The game looks frozen: the Main screen showed turn ${date.day} $FROZEN_TURN_LIMIT times in a row.")
        }
    }

    /**
     * Closes a dialog the Main screen handler opened itself, such as the fans or aptitudes dialog. The next pass is still the same turn, so it reuses this turn's date.
     *
     * @return True if a dialog was handled.
     */
    private fun closeOwnDialog(): Boolean = tryHandleAllDialogs().also { if (it) bDateReadBeforeOwnDialog = true }

    /** Records a racing popup such as Insufficient Fans, which forces a race this turn and also on the turn read next if the date was not read yet. */
    private fun markRacingPopup() {
        racing.encounteredRacingPopup = true
        bRacingPopupBeforeDateRead = true
    }

    /**
     * Performs parallel turn-start updates for stats, skill points, mood, energy, and racing requirements.
     *
     * @param sourceBitmap Current screen bitmap.
     */
    open fun performTurnStartUpdates(sourceBitmap: Bitmap) {
        // Update the fan count class every time we're at the main screen.
        val fanCountClass: FanCountClass? = getFanCountClass(sourceBitmap)
        if (fanCountClass != null) {
            trainee.fanCountClass = fanCountClass
        }

        val skillPointsLocation = LabelStatTableHeaderSkillPoints.findImageWithBitmap(game.imageUtils, sourceBitmap = sourceBitmap)

        if (!BotService.isRunning) {
            return
        }

        // Run the per-turn reads in parallel: the stat table, mood, and energy, plus racing requirements outside summer.
        // The stat table batches its numbers into one text read because text reads queue behind each other, so one thread per number gained nothing.
        val includeRacingThread = !date.isSummer() || (racing.skipSummerTrainingForAgenda && racing.enableUserInGameRaceAgenda)
        val latch = CountDownLatch(3 + (if (includeRacingThread) 1 else 0))

        MessageLog.disableOutput = true
        // Turn the log back on even when a pause aborts this step while it is starting the reads.
        try {
            // Thread 1: Update the stats, skill points, and the "/NNNN" caps. The caps are only read when dynamic caps are on, since they are unused otherwise.
            Thread {
                try {
                    if (skillPointsLocation != null) {
                        trainee.updateStatTable(game.imageUtils, sourceBitmap, skillPointsLocation, readCaps = training.useDynamicStatCaps)
                    } else {
                        MessageLog.e(TAG, "[ERROR] performTurnStartUpdates:: Could not find the skill points label to anchor the stat reads.")
                    }
                } catch (e: Exception) {
                    MessageLog.e(TAG, "[ERROR] performTurnStartUpdates:: Error in updateStatTable thread: ${e.stackTraceToString()}")
                } finally {
                    latch.countDown()
                }
            }.apply { isDaemon = true }.start()

            // Thread 2: Update mood.
            Thread {
                try {
                    trainee.updateMood(game.imageUtils, sourceBitmap)
                } catch (e: Exception) {
                    MessageLog.e(TAG, "[ERROR] performTurnStartUpdates:: Error in updateMood thread: ${e.stackTraceToString()}")
                } finally {
                    latch.countDown()
                }
            }.apply { isDaemon = true }.start()

            // Thread 3: Update racing requirements.
            if (includeRacingThread) {
                Thread {
                    try {
                        racing.checkRacingRequirements(sourceBitmap)
                    } catch (e: Exception) {
                        MessageLog.e(TAG, "[ERROR] performTurnStartUpdates:: Error in checkRacingRequirements thread: ${e.stackTraceToString()}")
                    } finally {
                        latch.countDown()
                    }
                }.apply { isDaemon = true }.start()
            }

            // Thread 4: Update energy.
            Thread {
                try {
                    trainee.updateEnergy(game.imageUtils)
                } catch (e: Exception) {
                    MessageLog.e(TAG, "[ERROR] performTurnStartUpdates:: Error in updateEnergy thread: ${e.stackTraceToString()}")
                } finally {
                    latch.countDown()
                }
            }.apply { isDaemon = true }.start()

            // Wait for all threads to complete.
            try {
                latch.await(10, TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                // A pause abort interrupts this wait on purpose, so let it unwind instead of logging a false timeout.
                if (BotHold.isAbortRaised) throw e
                MessageLog.e(TAG, "[ERROR] performTurnStartUpdates:: Date change operations threads timed out.")
            }
        } finally {
            MessageLog.disableOutput = false
        }
    }

    /**
     * Runs the `preFinals` skill plan once, on `preFinalsDay`.
     *
     * @return Null when the plan is not due, otherwise whether the skill list was handled.
     */
    protected fun runPreFinalsPlanIfDue(): Boolean? {
        if (!isPreFinalsPlanDue(date.day, preFinalsDay, bHasHandledPreFinalsCheck, skillPlan.skillPlans["preFinals"]?.bIsEnabled ?: false)) return null
        ButtonSkills.click(game.imageUtils)
        game.wait(1.0)
        if (!handleSkillListScreen()) {
            MessageLog.w(TAG, "[WARN] runPreFinalsPlanIfDue:: handleSkillList() for Pre-Finals failed.")
            return false
        }
        bHasHandledPreFinalsCheck = true
        return true
    }

    /**
     * Performs global bot checks such as skill point thresholds and target date stops.
     *
     * @return True if a check was handled, false otherwise.
     */
    open fun performGlobalChecks(): Boolean {
        // Now check if we need to handle skills before finals.
        runPreFinalsPlanIfDue()?.let { return it }

        // If we haven't already handled the skill point check this run and
        // if the required skill points has been reached,
        // stop the bot or run the skill plan if it is enabled.
        if (trainee.skillPoints < skillPointsRequired) {
            // Reset the flag if the skill points drop below the threshold.
            bHasHandledSkillPointCheck = false
        }

        if (!bHasHandledSkillPointCheck && enableSkillPointCheck && trainee.skillPoints >= skillPointsRequired) {
            if (skillPlan.skillPlans["skillPointCheck"]?.bIsEnabled ?: false) {
                // Ensure we are actually at the Main screen before attempting to navigate.
                // If not, we skip the skill purchase for now and retry on the next turn.
                if (checkMainScreen()) {
                    MessageLog.i(TAG, "[SKILLS] Beginning process to purchase skills...")
                    ButtonSkills.click(game.imageUtils)
                    game.wait(1.0)
                    if (!handleSkillListScreen("skillPointCheck")) {
                        MessageLog.e(TAG, "[ERROR] performGlobalChecks:: Failed to handle Skill Point Check. Aborting...")
                        return true
                    }
                    bHasHandledSkillPointCheck = true
                    return true
                } else {
                    MessageLog.i(TAG, "[SKILLS] Skipping skill purchase check for now since we are not confirmed to be sitting on the Main screen.")
                }
            } else {
                throw CampaignBreakpointException("Bot reached skill point check threshold. Stopping bot...")
            }
        }

        // Check if bot should stop before the finals.
        if (checkFinalsStop()) {
            throw CampaignBreakpointException(game.notificationMessage)
        }

        // Check if bot should stop at the user specified date.
        if (checkStopAtDate()) {
            throw CampaignBreakpointException(game.notificationMessage)
        }

        return false
    }

    /**
     * Decides the next action to take based on the current trainee and game state.
     *
     * @return The decided [MainScreenAction].
     */
    open fun decideNextAction(): MainScreenAction {
        val sourceBitmap = game.imageUtils.getSourceBitmap()
        val bIsScheduledRaceDay = LabelScheduledRace.check(game.imageUtils, sourceBitmap = sourceBitmap)
        val bIsMandatoryRaceDay = IconRaceDayRibbon.check(game.imageUtils, sourceBitmap = sourceBitmap)

        // Mandatory career-goal races cannot be skipped, so they outrank everything - including a pinned recreation.
        if (bIsMandatoryRaceDay) {
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Mandatory race day")
            return MainScreenAction.RACE
        }

        if (racing.encounteredRacingPopup) {
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Racing popup already on screen from prior turn")
            return MainScreenAction.RACE
        }

        // A pinned recreation outing (or an end-of-career finish-all-dates outing) takes priority over every remaining action, including scheduled (in-game racing agenda) races. Only mandatory races, handled above, outrank it.
        if (shouldDoRecreationToday(sourceBitmap)) {
            val reason =
                if (isScheduleActive()) {
                    "Dating schedule: pinned recreation turn ${date.day}"
                } else {
                    "Finish card dates before career end (turn ${date.day}, last training turn $lastTrainingTurn)"
                }
            decisionTracer.recordActionChoice(MainScreenAction.DATE, reason)
            return MainScreenAction.DATE
        }

        if (bIsScheduledRaceDay) {
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Scheduled race day")
            return MainScreenAction.RACE
        }

        if (racing.enableForceRacing) {
            MessageLog.i(TAG, "[INFO] Force racing enabled - skipping all other activities and going straight to racing.")
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Force racing setting enabled")
            return MainScreenAction.RACE
        }

        if (!bHasCheckedForMaidenRaceToday && !date.bIsPreDebut && !trainee.bHasCompletedMaidenRace) {
            MessageLog.i(TAG, "[INFO] Bot has not yet completed maiden race. Checking for valid maiden race...")
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Maiden race not yet completed")
            return MainScreenAction.RACE
        }

        // A mandatory career goal (fan / trophy / goal-pts) must race to be met, so it outranks the pre-summer prep optimization below - unless it is a G1-only trophy on a turn
        // the races DB holds no G1 for, where navigating would just cancel, so fall through to the normal decision and train instead.
        if (racing.requirementForcesRacingThisTurn()) {
            MessageLog.i(TAG, "[INFO] Racing requirement is active and the races DB has a qualifying race this turn. Bypassing health and mood checks.")
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Racing requirement (fans, trophy, or goal pts) active")
            return MainScreenAction.RACE
        } else if (racing.hasG1OnlyRequirement) {
            MessageLog.i(
                TAG,
                "[INFO] G1-only trophy requirement is active but the races database holds no G1 for this turn ($date). Skipping the race-screen round-trip; continuing with the normal decision.",
            )
        }

        // A race the user picked by hand for this turn skips the pre-summer prep, since Late June holds races like the Takarazuka Kinen.
        val pickedRace = racing.pickedRaceThisTurn()
        if (mustRestBeforeSummer &&
            pickedRace == null &&
            (date.year == DateYear.CLASSIC || date.year == DateYear.SENIOR) &&
            date.month == DateMonth.JUNE &&
            date.phase == DatePhase.LATE
        ) {
            when (resolvePreSummerAction(trainee.energy, trainee.mood, training.firstTrainingCheck)) {
                MainScreenAction.REST -> {
                    MessageLog.i(TAG, "[INFO] Energy is low (${trainee.energy}% < 70%). Forcing rest during $date in preparation for Summer Training.")
                    decisionTracer.recordActionChoice(MainScreenAction.REST, "Pre-summer prep (energy ${trainee.energy}% < 70%)")
                    return MainScreenAction.REST
                }
                MainScreenAction.RECOVER_MOOD -> {
                    MessageLog.i(TAG, "[INFO] Energy is sufficient (>= 70%) but Mood is not Great (${trainee.mood}). Forcing mood recovery during $date in preparation for Summer Training.")
                    forcedTargetMood = Mood.GREAT
                    decisionTracer.recordActionChoice(MainScreenAction.RECOVER_MOOD, "Pre-summer prep (energy >= 70%, mood ${trainee.mood} < GREAT)")
                    return MainScreenAction.RECOVER_MOOD
                }
                else -> {
                    MessageLog.i(TAG, "[INFO] Energy is sufficient (>= 70%) and mood is Great. Performing Wit training during $date in preparation for Summer Training.")
                    bForcedWitTraining = true
                    decisionTracer.recordActionChoice(MainScreenAction.TRAIN, "Pre-summer prep (energy and mood sufficient; forced Wit training)")
                    return MainScreenAction.TRAIN
                }
            }
        }

        val isFinals = checkFinals()
        val hasInjury =
            if (isFinals) {
                MessageLog.i(TAG, "[INFO] Skipping injury check due to it being the Finals.")
                false
            } else {
                checkInjury(sourceBitmap)
            }

        if (hasInjury) {
            // Injury handled internally in checkInjury, but returning NONE as turn is likely over or needs re-evaluation.
            // The infirmary uses up the turn, so the date is read again on the next main screen.
            bHasCheckedDateThisTurn = false
            decisionTracer.recordActionChoice(MainScreenAction.NONE, "Injury detected and handled internally; turn aborted for re-evaluation")
            return MainScreenAction.NONE
        }

        if (shouldRecoverMood(sourceBitmap)) {
            decisionTracer.recordActionChoice(MainScreenAction.RECOVER_MOOD, "shouldRecoverMood returned true (mood ${trainee.mood})")
            return MainScreenAction.RECOVER_MOOD
        }

        // A race the user picked by hand runs once injury and mood are handled, ahead of the G1-day pre-screen and the solver.
        if (pickedRace != null) {
            MessageLog.i(TAG, "[INFO] The user picked \"$pickedRace\" for this turn. Setting the action to RACE.")
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Picked race \"$pickedRace\" on turn ${date.day}")
            return MainScreenAction.RACE
        }

        if (shouldRunG1DayPreScreen(racing.enableG1DayPreference, date.year, date.isSummer(), isFinals, trainee.energy, racing.minEnergyForExtraRacing, hasG1Race = {
                racing.hasG1RacesAtTurn(date.day)
            })
        ) {
            g1DayPreScreenResult()?.let { return it }
        }

        if (racing.checkEligibilityToStartExtraRacingProcess()) {
            MessageLog.i(TAG, "[INFO] Bot has no injuries, mood is sufficient and extra races can be run today. Setting the action to RACE.")
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "Extra-race eligible (no injury, sufficient mood, eligible day)")
            return MainScreenAction.RACE
        }

        // Checked last so it only ever replaces a training turn. Every racing path above - mandatory, scheduled, requirement, force racing, and the solver's own schedule - already
        // returned before this, as did an injury or a bad mood, so resting here never costs a planned race.
        if (shouldRestForLowEnergy(trainee.energy, minEnergyToTrain, date.isSummer(), isFinals)) {
            MessageLog.i(TAG, "[INFO] Energy (${trainee.energy}%) is below the minimum of $minEnergyToTrain% required to train. Resting instead.")
            decisionTracer.recordActionChoice(MainScreenAction.REST, "Energy ${trainee.energy}% is below the $minEnergyToTrain% minimum-energy-to-train floor")
            return MainScreenAction.REST
        }

        decisionTracer.recordActionChoice(MainScreenAction.TRAIN, "Default fallback after racing/mood/injury checks did not trigger")
        return MainScreenAction.TRAIN
    }

    /**
     * Runs the G1-day preference pre-screen. Enters the training screen, analyzes the trainings, and compares the best rainbow count against the threshold to decide whether to stay and
     * train or back out and race the G1. The analysis is cached, so the follow-up `handleTraining()` reuses it for free when this returns TRAIN. When it returns RACE the cache is cleared
     * so a stale analysis cannot leak into a later turn. Returns null when the training screen could not be entered, letting the caller fall through to the normal extra-race logic.
     *
     * @return TRAIN to stay and train the rainbow, RACE to take the G1 instead, or null when the pre-screen could not run.
     */
    private fun g1DayPreScreenResult(): MainScreenAction? {
        if (!ButtonTraining.click(game.imageUtils)) return null
        game.wait(0.5)

        training.analyzeTrainings()
        val bestNumRainbow = training.cachedAnalysisResults?.maxOfOrNull { it.numRainbow } ?: 0
        val threshold = racing.g1DayMinRainbowCount

        // Back out to the main screen either way. On TRAIN, handleTraining re-enters and reuses the cached analysis; on RACE, the racing flow expects to start from the main screen.
        ButtonBack.click(game.imageUtils)
        game.wait(1.0)

        return if (g1DayPrefersTraining(bestNumRainbow, threshold)) {
            MessageLog.i(TAG, "[INFO] G1-day preference: best training has $bestNumRainbow rainbow(s) >= $threshold. Training instead of racing the G1.")
            decisionTracer.recordActionChoice(MainScreenAction.TRAIN, "G1-day preference: best training has $bestNumRainbow rainbow(s) >= $threshold threshold")
            MainScreenAction.TRAIN
        } else {
            MessageLog.i(TAG, "[INFO] G1-day preference: best training has only $bestNumRainbow rainbow(s) < $threshold. Racing the G1 instead.")
            decisionTracer.recordActionChoice(MainScreenAction.RACE, "G1-day preference: best training has only $bestNumRainbow rainbow(s) < $threshold threshold; racing the G1")
            training.clearAnalysisCache()
            MainScreenAction.RACE
        }
    }

    /**
     * Executes the specified action.
     *
     * @param action The action to execute.
     * @param bIsScheduledRaceDay Whether it is a scheduled race day.
     * @return True if the action was executed successfully, false otherwise.
     */
    open fun executeAction(action: MainScreenAction, bIsScheduledRaceDay: Boolean): Boolean {
        // Force Wit Training if requested by the pre-summer logic.
        if (action == MainScreenAction.TRAIN && bForcedWitTraining) {
            MessageLog.i(TAG, "[INFO] Executing forced Wit training as requested by pre-summer logic.")
            training.handleTraining(StatName.WIT)
            bForcedWitTraining = false
            bHasCheckedDateThisTurn = false
            RunAnalytics.recordTurn(trainee, decisionTracer, action)
            decisionTracer.emit()
            return true
        }

        val sourceBitmap = game.imageUtils.getSourceBitmap()

        when (action) {
            MainScreenAction.RACE -> {
                MessageLog.i(TAG, "[INFO] All checks are cleared for racing.")
                if (!handleRaceEvents(bIsScheduledRaceDay) && handleRaceEventFallback()) {
                    throw CampaignBreakpointException("Mandatory race detected. Stopping bot...")
                }
                bHasCheckedDateThisTurn = false
            }

            MainScreenAction.TRAIN -> {
                MessageLog.i(TAG, "[INFO] Decision made to train.")
                training.handleTraining()
                bHasCheckedDateThisTurn = false
            }

            MainScreenAction.REST -> {
                recoverEnergy(sourceBitmap)
                bHasCheckedDateThisTurn = false
            }

            MainScreenAction.RECOVER_MOOD -> {
                val target = forcedTargetMood ?: Mood.GOOD
                if (performMoodRecovery(sourceBitmap, targetMood = target)) {
                    bHasCheckedDateThisTurn = false
                    forcedTargetMood = null
                }
            }

            MainScreenAction.DATE -> {
                MessageLog.i(TAG, "[INFO] Decision made to perform a scheduled recreation outing.")
                handleRecreationDate(recoverMoodIfCompleted = false, allowFinalOuting = allowFinalOutingNow(), doDateRecreation = true)
                bHasCheckedDateThisTurn = false
            }

            MainScreenAction.NONE -> {
                return false
            }
        }
        RunAnalytics.recordTurn(trainee, decisionTracer, action)
        decisionTracer.emit()
        return true
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////

    /**
     * Feeds one tick's outcome to the recovery policy and acts on it. A known screen ends the recovery after a pause. The stuck limit applies only
     * while recovering after a resume, so a normal run with a long stretch of unknown screens just keeps going as before.
     *
     * @param outcome What this tick found.
     * @return True to carry on with the tick, false when the bot just backed out to the main screen instead.
     * @throws CampaignBreakpointException If the bot is still lost a full limit after backing out, which stops the run with a clear reason.
     */
    private fun recordTick(outcome: TickOutcome): Boolean {
        if (outcome == TickOutcome.KNOWN) {
            bRecovering = false
            game.restartManager.onProgress()
        }
        if (outcome == TickOutcome.KNOWN || outcome == TickOutcome.DIALOG) frozenScreenWatch.reset()
        return when (recoveryPolicy.onTick(outcome)) {
            RecoveryAction.CONTINUE -> true
            RecoveryAction.RETURN_TO_MAIN -> {
                MessageLog.i(TAG, "[RESYNC] No known screen for a while. Backing out to the main screen...")
                val step = returnToMain()
                if (step < 0) {
                    // A long cutscene has no Back button, so keep tapping through it. The policy stops the run after another full limit.
                    MessageLog.i(TAG, "[RESYNC] Could not back out to the main screen. Tapping on before giving up.")
                    return true
                }
                MessageLog.i(TAG, "[RESYNC] Back on the main screen after $step back-out step(s).")
                false
            }
            RecoveryAction.STOP -> throw GameRestartableException(STUCK_AFTER_RESUME_REASON)
        }
    }

    /**
     * Stops the bot when the screen has not changed for [FROZEN_SCREEN_LIMIT_MS] while no known screen was found. A frozen game keeps showing its
     * last frame, so the blind taps never move it on, and the same-turn check on the Main screen never runs.
     *
     * @param frame This tick's frame.
     * @throws BotStopException When the screen stayed the same for the whole limit.
     */
    private fun checkFrozenScreen(frame: Bitmap) {
        if (frozenScreenWatch.onFrame(screenGray(frame), System.currentTimeMillis())) {
            throw GameRestartableException("The game looks frozen: the screen has not changed for ${FROZEN_SCREEN_LIMIT_MS / 1000} seconds.")
        }
    }

    /**
     * Runs a check-and-handle call with the recovery switched off, since a screen handler that acts must confirm its own dialogs. When the
     * call handled nothing, the recovery is switched back on.
     *
     * @param handler The check-and-handle call.
     * @return True if the call handled a known screen.
     */
    private fun handledAsKnownScreen(handler: () -> Boolean): Boolean {
        val bWasRecovering = bRecovering
        bRecovering = false
        if (!handler()) {
            bRecovering = bWasRecovering
            return false
        }
        recordTick(TickOutcome.KNOWN)
        return true
    }

    /**
     * Executes the main processing loop for the campaign task.
     *
     * @return The result of the task execution, or null if the loop should continue.
     */
    override fun process(): TaskResult? {
        // Captured lazily on first use so a tick that ends earlier never pays for it.
        val miscBitmap: Bitmap by lazy { game.imageUtils.getSourceBitmap() }

        try {
            // Take one screenshot for the look-only checks below. Each check that returns false does nothing to the screen, so they can all share it.
            val tickBitmap = game.imageUtils.getSourceBitmap()

            // A run started on Home or a career setup screen starts a new career before the career loop takes over.
            if (bCheckCareerSetup) {
                if (CareerSetup.isOutsideCareer(game, tickBitmap)) {
                    bCheckCareerSetup = false
                    bClaimedIndependentTraining = CareerSetup(game).run()
                    return null
                }
            }

            // We always check for dialogs first. A tick with no title bar skips the dialog handler and the same search in checkMainScreen().
            val bDialogVisible = DialogUtils.check(game.imageUtils, sourceBitmap = tickBitmap)
            if (bDialogVisible && tryHandleAllDialogs(sourceBitmap = tickBitmap)) {
                recordTick(TickOutcome.DIALOG)
                return null
            }
            // Only clear the startup Home check once no dialog blocked it, so closing a leftover Home dialog (e.g. Presents after Dailies) still launches Career Setup next tick.
            if (bCheckCareerSetup) {
                bCheckCareerSetup = false
            }

            val bAtMainScreen = !bDialogVisible && checkMainScreen(tickBitmap, bSkipDialogCheck = true)
            // Any other screen after the bot's own dialog may mean the turn moved on, so the date is read again.
            if (!bAtMainScreen) bDateReadBeforeOwnDialog = false
            if (bAtMainScreen) {
                // The main screen is a known screen, so the recovery after a pause ends here and its own dialogs are confirmed as usual.
                recordTick(TickOutcome.KNOWN)
                if (handleMainScreen()) {
                    return null
                }
            }

            // handleMainScreen can act and still return false (e.g. it heals an injury, then reports the turn as needing re-evaluation), so the
            // screen may no longer match the tick's screenshot. Recapture in that case. Otherwise nothing has touched the screen since.
            val screenBitmap = if (bAtMainScreen) game.imageUtils.getSourceBitmap() else tickBitmap

            if (checkTrainingEventScreen(screenBitmap)) {
                recordTick(TickOutcome.KNOWN)
                // If the bot is at the Training Event screen, that means there are selectable options for rewards.
                handleTrainingEvent()
            } else if (checkMandatoryRacePrepScreen(screenBitmap)) {
                recordTick(TickOutcome.KNOWN)
                // If the bot is at the Main screen with the button to select a race visible, that means the bot needs to handle a mandatory race.
                if (!handleRaceEvents() && racing.detectedMandatoryRaceCheck) {
                    return TaskResult.Success(
                        TaskResultCode.TASK_RESULT_BREAKPOINT_REACHED,
                        "Mandatory race detected. Stopping bot...",
                    )
                }
            } else if (checkRacingScreen(screenBitmap)) {
                recordTick(TickOutcome.KNOWN)
                // If the bot is already at the Racing screen, then complete this standalone race.
                racing.handleStandaloneRace()
            } else if (checkEndScreen(screenBitmap)) {
                recordTick(TickOutcome.KNOWN)
                // Stop when the bot has reached the screen where it details the overall result of the run.
                // Scenario end-of-career hook (e.g. Grand Live spends its leftover Performance Points in Lessons before completing).
                onEndScreenEntry()

                if (skillPlan.skillPlans["careerComplete"]?.bIsEnabled ?: false) {
                    game.wait(0.5)
                    careerEndSkillsButton.click(game.imageUtils)
                    game.wait(1.0)
                    if (!handleSkillListScreen()) {
                        MessageLog.w(TAG, "[WARN] process:: handleSkillList() failed.")
                    }
                }

                // Perform a final update of the fan count.
                game.wait(1.0)
                val buttonLocation = ButtonDetails.find(game.imageUtils).first
                if (buttonLocation != null) {
                    val fansText =
                        game.imageUtils.performOCROnRegion(
                            game.imageUtils.getSourceBitmap(),
                            game.imageUtils.relX(buttonLocation.x, 280),
                            game.imageUtils.relY(buttonLocation.y, -735),
                            game.imageUtils.relWidth(220),
                            game.imageUtils.relHeight(50),
                            useThreshold = false,
                            useGrayscale = true,
                            scale = 2.0,
                            ocrEngine = "tesseract",
                            debugName = "final_fan_count",
                        )

                    val fans = parseFanCount(fansText)
                    if (fans != null) {
                        trainee.fans = fans
                    } else {
                        MessageLog.w(TAG, "[WARN] process:: Could not detect final fan count for the end of the Career from OCR: $fansText")
                    }

                    // Now click the button to open the details dialog for aptitude and stat updates.
                    game.gestureUtils.tap(buttonLocation.x, buttonLocation.y, ButtonDetails.template.path)
                    game.wait(1.0)
                    ButtonDetails.click(game.imageUtils)
                    game.wait(1.0)
                } else {
                    MessageLog.w(TAG, "[WARN] process:: Could not find ButtonDetails to perform final updates for the end of the Career.")
                }

                handleDialogs()

                // Print the final Trainee information.
                trainee.logInfo(game.scenario)

                val result = careerEndResult(lostRaceTurn, date.day.takeIf { bHasReadDate })
                MessageLog.i(
                    TAG,
                    formatCareerEndSummary(
                        result = result,
                        traineeName = trainee.name,
                        scenario = game.scenario,
                        turn = date.day.takeIf { bHasReadDate },
                        fans = trainee.fans,
                        stats = trainee.stats,
                        skillPoints = trainee.skillPoints,
                        estRankLabel = trainee.estimatedRank?.rankLabel,
                        estScore = trainee.estimatedRank?.totalScore,
                    ),
                )
                // A claimed Independent Training was started to make way for a new career, so it is completed whatever the setting. A failed career is
                // still reported through this run's result, and the chain carries on.
                if (bStartNextCareerWhenDone || bClaimedIndependentTraining) {
                    CareerCompletion(game).run()
                    bStartNextCareer = true
                }
                return result
            } else if (handledAsKnownScreen { checkCampaignSpecificConditions() }) {
                MessageLog.i(TAG, "[INFO] Campaign-specific checks complete.")
            } else if (handledAsKnownScreen { handleInheritanceEvent(miscBitmap) }) {
                // If the bot is at the Inheritance screen, then accept the inheritance.
            } else if (checkTrainingEventScreen(miscBitmap)) {
                recordTick(TickOutcome.KNOWN)
                // Re-check on the fresh miscBitmap in case a Training Event finished animating in after tickBitmap, before misc checks can click through it.
                handleTrainingEvent()
            } else if (performMiscChecks(miscBitmap)) {
                MessageLog.i(TAG, "[INFO] Misc checks complete.")
                checkFrozenScreen(miscBitmap)
                recordTick(TickOutcome.MISC)
            } else {
                MessageLog.i(TAG, "[INFO] Did not detect the bot being at the following screens: Main, Training Event, Inheritance, Mandatory Race Preparation, Racing and Career End.")
                checkFrozenScreen(miscBitmap)
                // Tap to progress any intermediate screens, unless the bot just backed out to the main screen because it was lost.
                if (recordTick(TickOutcome.BLIND)) {
                    game.tap(350.0, 450.0, taps = 1)
                }
            }
        } catch (e: CampaignBreakpointException) {
            return TaskResult.Success(
                TaskResultCode.TASK_RESULT_BREAKPOINT_REACHED,
                e.message ?: "Campaign breakpoint reached. Stopping bot...",
            )
        }

        return null
    }
}
