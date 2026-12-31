package com.steve1316.uma_android_automation.bot.campaigns

import android.graphics.Bitmap
import com.steve1316.automation_library.utils.BotHold
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.DialogHandlerResult
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.bot.Racing
import com.steve1316.uma_android_automation.components.ButtonClose
import com.steve1316.uma_android_automation.components.ButtonGrandmastersAbsorb
import com.steve1316.uma_android_automation.components.ButtonGrandmastersFinalRace
import com.steve1316.uma_android_automation.components.ButtonGrandmastersRecreation
import com.steve1316.uma_android_automation.components.ButtonGrandmastersTree
import com.steve1316.uma_android_automation.components.ButtonGrandmastersTreeTraining
import com.steve1316.uma_android_automation.components.ButtonGrandmastersYearEndRace
import com.steve1316.uma_android_automation.components.ButtonRace
import com.steve1316.uma_android_automation.components.ButtonRaceDayMini
import com.steve1316.uma_android_automation.components.ButtonRaces
import com.steve1316.uma_android_automation.components.ButtonRacesMini
import com.steve1316.uma_android_automation.components.ComponentInterface
import com.steve1316.uma_android_automation.components.DialogGrandmastersAbsorbConfirmation
import com.steve1316.uma_android_automation.components.DialogGrandmastersInsightTree
import com.steve1316.uma_android_automation.components.DialogGrandmastersWisdomAcquired
import com.steve1316.uma_android_automation.components.DialogInterface
import com.steve1316.uma_android_automation.components.DialogUtils
import com.steve1316.uma_android_automation.components.IconOneFreePerDayTooltip
import com.steve1316.uma_android_automation.components.IconRaceDayRibbon
import com.steve1316.uma_android_automation.components.IconTrainingEventHorseshoe
import com.steve1316.uma_android_automation.components.LabelGrandmastersWisdomAcquired
import com.steve1316.uma_android_automation.components.LabelGrandmastersWisdomReady
import com.steve1316.uma_android_automation.utils.Anchor
import com.steve1316.uma_android_automation.utils.Goddess
import com.steve1316.uma_android_automation.utils.InsightFragmentReader
import com.steve1316.uma_android_automation.utils.ScreenLayout

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Constants

/** Taps that advance the "Divine Insight Lvl +1" banner and its text box before the Insight Tree dialog returns. */
private const val MAX_ABSORB_ADVANCE_TAPS = 10

/** Tries to see a dialog after tapping the button that opens it. */
private const val DIALOG_WAIT_TRIES = 5

/** Baseline point tapped to advance the absorb banner: the text box under it. */
private const val ADVANCE_TAP_X = 540.0

/** Baseline y of the absorb banner's text box. */
private const val ADVANCE_TAP_Y = 1500

/** Gap from an event option's horseshoe icon to the start of its label, from the 2026-12-02 "Those Who Ran Before" frame. */
private const val OPTION_LABEL_OFFSET_X = 50

/** Width of an event option label's OCR box, enough for "Godolphin Barb". */
private const val OPTION_LABEL_WIDTH = 520

/** Height of an event option label's OCR box, one line of text. */
private const val OPTION_LABEL_HEIGHT = 70

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Helpers

/**
 * Decides whether a lost year-end race (GUR, WBC or SWBC) is retried. The loss never ends the career, but a win pays more stats and facility
 * points and is needed for the goddess bonuses.
 *
 * @param disableRetries The user's Disable Race Retries setting.
 * @param allowFreeRetry The user's Allow Daily Free Race Retry setting, which only matters while retries are disabled.
 * @param freeRetryOffered Whether the game offers the free daily retry.
 * @param budgetLeft Whether the career's shared retry pool has a retry left. A year-end race has no per-race limit and is retried until 1st.
 * @return True to retry the race.
 */
internal fun yearEndRetryAllowed(disableRetries: Boolean, allowFreeRetry: Boolean, freeRetryOffered: Boolean, budgetLeft: Boolean): Boolean =
    budgetLeft && (!disableRetries || (allowFreeRetry && freeRetryOffered))

/**
 * Returns the Insight Levels after an absorb. An unknown colour keeps the levels read before it, which are one level short at most, so an event
 * that fires before the next re-read still picks from real levels.
 *
 * @param before The levels read off the Insight Tree just before the absorb, or null when none were read.
 * @param wisdom The absorbed Wisdom's colour, or null when unknown.
 * @return The levels to keep.
 */
internal fun levelsAfterAbsorb(before: InsightLevels?, wisdom: Goddess?): InsightLevels? = if (wisdom != null) before?.bumped(wisdom) else before

/**
 * Updates the first turn a Divine Wisdom was seen ready. The home screen without the Wisdom Ready badge proves the tree is not full, so the count
 * clears there. A miss on the Training screen keeps it, since a popup can cover the badge.
 *
 * @param current The first ready turn so far, or null.
 * @param badgeShown Whether the screen shows the Wisdom Ready badge.
 * @param point Where the badge was checked.
 * @param day The current turn.
 * @return The first ready turn, or null when the tree is not full.
 */
internal fun treeFullSince(current: Int?, badgeShown: Boolean, point: AbsorbPoint, day: Int): Int? =
    when {
        badgeShown -> current ?: day
        point == AbsorbPoint.HOME -> null
        else -> current
    }

/**
 * Handles the Grandmasters (Legacies Immortal) scenario: Insight Fragments, the Insight Tree and its Divine Wisdom, the three
 * year-end races, and the five-turn final phase that ends in the Grandmasters race.
 *
 * @property game The [Game] instance for interacting with the game state.
 */
class Grandmasters(game: Game) : Campaign(game) {
    override val training: GrandmastersTraining = GrandmastersTraining(game, this)

    // The bottom row has four buttons (the Insight Tree is added), so Recreation and Races render smaller than the standard templates.
    override val recreationButton: ComponentInterface = ButtonGrandmastersRecreation

    // Summer camp merges Rest and Recreation into one button, which leaves room for the full-size Races button.
    override val racesButton: ComponentInterface
        get() = if (date.isSummer()) ButtonRaces else ButtonRacesMini

    // The race-day bottom row is Skills / Race / Tree, so the Race button is smaller than the standard race-day template. The final race day
    // has its own wide button. The year-end race days are entered by `enterYearEndRace` instead.
    override val raceDayButton: ComponentInterface
        get() = if (date.day >= preFinalsDay) ButtonGrandmastersFinalRace else ButtonRaceDayMini

    // There is no URA Finale. Turns 73-77 are ordinary training turns and turn 78 is the Grandmasters race.
    override val hasUraFinale: Boolean = false

    // The SWBC is the turn-72 career race, so Stop Before Finals waits until it is played.
    override val finalsStopDay: Int = 73

    override val preFinalsDay: Int = 78

    override val lastTrainingTurn: Int = 77

    override val finalPhaseTurns: Int = 6

    override val finalPhaseLabel: String = "Final"

    /** Maximum turns a ready Divine Wisdom may wait before forcing absorption (0 = never wait, 1 = 1 turn max, 2 = 2 turns max). */
    private val wisdomMaxWaitTurns: Int =
        SettingsHelper.getIntSetting("scenarioOverrides", "grandmastersWisdomMaxWaitTurns", 2).coerceIn(0, 2)

    /** The three Insight Levels, read from the Insight Tree once per run and bumped on each absorb. Null until read. */
    var levels: InsightLevels? = null

    /** The first turn the bot saw a Divine Wisdom ready, cleared on absorb. Counts how long a full tree has waited. */
    var treeFullSinceDay: Int? = null

    /** The last turn a Divine Wisdom was absorbed, or null. Its effect lasts for that turn only. */
    var lastAbsorbDay: Int? = null

    /** The tree's slots as last read on the home or Training screen. Event screens hide the Fragments panel, so event picks use these. */
    internal val slotCache = TreeSlotCache()

    /** Whether `ensureLevelsRead` already tried the tree, so a level OCR that keeps failing does not reopen it every turn. */
    private var bLevelsReadTried: Boolean = false

    /** Whether `levels` predates an absorb of unknown colour, so `ensureLevelsRead` reads them again while event picks still use them. */
    private var bLevelsStale: Boolean = false

    /** Whether the race being run is a year-end race. Set when its button is tapped and cleared on the next main screen. */
    var inYearEndRace: Boolean = false

    /** Whether a retry of the current year-end race was turned down, so the result screen moves on instead of opening the dialog again. */
    private var bYearEndRetryDeclined: Boolean = false

    /** Whether `absorbWisdom` is running, so a stray absorb confirmation outside it is closed instead of confirmed. */
    private var bAbsorbing: Boolean = false

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Insight Tree

    /**
     * Reads everything the tree policy needs off a screen that shows the Fragments panel.
     *
     * @param bitmap A home, race-day home or Training screenshot.
     * @param isRaceDay Whether this is a career race day, when no fragments drop either way.
     * @return The current tree state. Unread levels count as 0.
     */
    fun readTreeState(bitmap: Bitmap, isRaceDay: Boolean = false): TreeState {
        val slots = InsightFragmentReader.readSlots(bitmap)
        slotCache.store(date.day, slots)
        return treeStateFor(slots, isRaceDay)
    }

    /**
     * Builds the tree state from slots already read.
     *
     * @param slots Slots 1 to 8, from `InsightFragmentReader.readSlots`.
     * @param isRaceDay Whether this is a career race day, when no fragments drop either way.
     * @return The current tree state. Unread levels count as 0.
     */
    fun treeStateFor(slots: List<Goddess?>, isRaceDay: Boolean): TreeState {
        val day = date.day
        return TreeState(
            day = day,
            slots = slots,
            levels = levels ?: InsightLevels(0, 0, 0),
            energy = trainee.energy,
            isRaceDay = isRaceDay,
            turnsHeld = treeFullSinceDay?.let { day - it } ?: 0,
        )
    }

    /**
     * Opens the Insight Tree, absorbs its Divine Wisdom if the Absorb button is enabled, and closes the tree again. Levels are re-read from the
     * tree first, then bumped for the absorbed goddess.
     *
     * @param wisdom The Wisdom's colour, from `GrandmastersTreePolicy.wisdomColour`, or null when unknown. Unknown makes the next turn re-read the levels.
     * @param fromTraining Whether the tree is opened from the Training screen's Tree pill instead of the home Tree button.
     * @return True if the Wisdom was absorbed.
     */
    fun absorbWisdom(wisdom: Goddess?, fromTraining: Boolean = false): Boolean {
        val treeBitmap = openInsightTree(fromTraining) ?: return false
        readLevels(treeBitmap)?.let { levels = it }

        if (ButtonGrandmastersAbsorb.checkDisabled(game.imageUtils, treeBitmap) != false) {
            MessageLog.w(TAG, "[GRANDMASTERS] The Absorb button is not enabled, so there is no Divine Wisdom to absorb.")
            treeFullSinceDay = null
            DialogGrandmastersInsightTree.close(game.imageUtils)
            game.wait(1.0)
            return false
        }

        bAbsorbing = true
        try {
            ButtonGrandmastersAbsorb.click(game.imageUtils, sourceBitmap = treeBitmap)
            game.wait(1.0)
            if (awaitDialog(DialogGrandmastersAbsorbConfirmation) == null) {
                MessageLog.w(TAG, "[GRANDMASTERS] The absorb confirmation never appeared. Closing the Insight Tree.")
                closeInsightTreeAfterAbsorb()
                return false
            }
            DialogGrandmastersAbsorbConfirmation.ok(game.imageUtils)
            game.wait(2.0)
            closeInsightTreeAfterAbsorb()
        } finally {
            bAbsorbing = false
        }

        val before = levels
        levels = levelsAfterAbsorb(levels, wisdom)
        if (wisdom == null) {
            bLevelsStale = true
            bLevelsReadTried = false
        }
        treeFullSinceDay = null
        lastAbsorbDay = date.day
        slotCache.emptied()
        MessageLog.i(
            TAG,
            "[GRANDMASTERS] Absorbed the ${wisdom ?: "unknown-colour"} Divine Wisdom on turn ${date.day}. Insight Levels $before -> ${if (bLevelsStale) "re-read next turn" else levels}.",
        )
        if (!fromTraining) trainee.updateEnergy(game.imageUtils)
        return true
    }

    /**
     * Decides whether to absorb a ready Divine Wisdom now, and absorbs it if so. Does nothing unless the screen shows the Wisdom Ready badge.
     *
     * The final race day shows no Fragments panel, so its slots come from the last read. The colour is unknown when that read was not a full tree.
     *
     * @param bitmap The current home or race-day home screenshot.
     * @param isRaceDay Whether this is a career race day.
     * @param point Where the decision is made.
     * @param bestSupports Supports on the best facility, for a decision on the Training screen.
     * @return True if the Wisdom was absorbed.
     */
    fun considerAbsorbing(bitmap: Bitmap, isRaceDay: Boolean, point: AbsorbPoint = AbsorbPoint.HOME, bestSupports: Int = 0): Boolean {
        val badgeShown = LabelGrandmastersWisdomReady.check(game.imageUtils, sourceBitmap = bitmap)
        treeFullSinceDay = treeFullSince(treeFullSinceDay, badgeShown, point, date.day)
        if (!badgeShown) return false

        val panelHidden = date.day >= preFinalsDay
        val state = if (panelHidden) treeStateFor(slotCache.last, isRaceDay) else readTreeState(bitmap, isRaceDay)
        val wisdom = if (panelHidden && null in state.slots) null else GrandmastersTreePolicy.wisdomColour(state.slots)
        val wisdomLabel = GrandmastersTreePolicy.describeWisdomColour(state.slots, wisdom, panelHidden)
        val slotLetters = state.slots.joinToString("") { it?.name?.take(1) ?: "." }
        val absorb = GrandmastersTreePolicy.shouldAbsorb(state, wisdom, point, bestSupports, maxWaitTurns = wisdomMaxWaitTurns)
        MessageLog.i(
            TAG,
            "[GRANDMASTERS] Divine Wisdom ready ($wisdomLabel, held ${state.turnsHeld} turn(s), maxWait=$wisdomMaxWaitTurns, energy ${state.energy}, levels ${state.levels}, slots $slotLetters): " +
                if (absorb) "absorbing now." else "holding.",
        )
        return absorb && absorbWisdom(wisdom, fromTraining = point == AbsorbPoint.TRAINING)
    }

    /**
     * Opens the Insight Tree dialog from the home Tree button or the Training screen's Tree pill.
     *
     * @param fromTraining Whether to use the Training screen's Tree pill.
     * @return A screenshot of the open Insight Tree, or null if it did not open.
     */
    private fun openInsightTree(fromTraining: Boolean): Bitmap? {
        val treeButton = if (fromTraining) ButtonGrandmastersTreeTraining else ButtonGrandmastersTree
        if (!treeButton.click(game.imageUtils, tries = 3)) {
            MessageLog.w(TAG, "[GRANDMASTERS] Could not find the Insight Tree button.")
            return null
        }
        game.wait(1.0)
        val bitmap = awaitDialog(DialogGrandmastersInsightTree)
        if (bitmap == null) MessageLog.w(TAG, "[GRANDMASTERS] The Insight Tree dialog did not open.")
        return bitmap
    }

    /**
     * Waits for a dialog to show.
     *
     * @param dialog The dialog to wait for.
     * @return A screenshot showing the dialog, or null if it never showed.
     */
    private fun awaitDialog(dialog: DialogInterface): Bitmap? {
        for (attempt in 0 until DIALOG_WAIT_TRIES) {
            val bitmap = game.imageUtils.getSourceBitmap()
            if (DialogUtils.getDialogOrNull(game.imageUtils, bitmap)?.name == dialog.name) return bitmap
            game.wait(0.5)
        }
        return null
    }

    /** Taps through the absorb banner until the Insight Tree dialog is back, then closes it and checks that it is gone. */
    private fun closeInsightTreeAfterAbsorb() {
        var closeTapped = false
        for (attempt in 0 until MAX_ABSORB_ADVANCE_TAPS) {
            val dialog = DialogUtils.getDialogOrNull(game.imageUtils)
            when {
                // The tree's Active! animation can swallow a Close tap, so the next pass checks again.
                dialog?.name == DialogGrandmastersInsightTree.name -> {
                    dialog.close(game.imageUtils)
                    closeTapped = true
                }
                closeTapped -> return
                else -> game.tap(game.imageUtils.relX(0.0, ADVANCE_TAP_X.toInt()).toDouble(), game.imageUtils.relY(ADVANCE_TAP_Y, Anchor.CENTER).toDouble(), ignoreWaiting = true)
            }
            game.wait(1.0)
        }
        MessageLog.w(TAG, "[GRANDMASTERS] The Insight Tree did not close after the absorb.")
    }

    /**
     * Reads the three Insight Levels off an open Insight Tree.
     *
     * @param treeBitmap A screenshot of the open Insight Tree.
     * @return The levels, with an unreadable one counted as 0, or null when none could be read.
     */
    private fun readLevels(treeBitmap: Bitmap): InsightLevels? {
        val read =
            InsightFragmentReader.LEVEL_REGIONS.mapValues { (goddess, baseline) ->
                val region = ScreenLayout.region(baseline, Anchor.CENTER)
                val text =
                    game.imageUtils.performOCROnRegion(
                        treeBitmap,
                        game.imageUtils.relX(0.0, region[0]),
                        game.imageUtils.relHeight(region[1]),
                        game.imageUtils.relWidth(region[2]),
                        game.imageUtils.relHeight(region[3]),
                        useThreshold = false,
                        scale = 1.5,
                        ocrEngine = "mlkit",
                        debugName = "grandmasters_level_${goddess.name.lowercase()}",
                    )
                InsightFragmentReader.parseInsightLevel(text.trim()).also { if (it == null) MessageLog.w(TAG, "[GRANDMASTERS] Could not read the $goddess Insight Level from \"$text\".") }
            }
        if (read.values.all { it == null }) return null
        return InsightLevels(blue = read[Goddess.BLUE] ?: 0, red = read[Goddess.RED] ?: 0, yellow = read[Goddess.YELLOW] ?: 0).also {
            MessageLog.i(TAG, "[GRANDMASTERS] Insight Levels read from the tree: $it.")
        }
    }

    /** Opens the Insight Tree once to read the levels, for a run started mid-career or after an absorb of unknown colour. */
    private fun ensureLevelsRead() {
        if ((levels != null && !bLevelsStale) || bLevelsReadTried) return
        bLevelsReadTried = true
        val treeBitmap = openInsightTree(fromTraining = false) ?: return
        readLevels(treeBitmap)?.let {
            levels = it
            bLevelsStale = false
        }
        DialogGrandmastersInsightTree.close(game.imageUtils)
        game.wait(1.0)
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Year-end races

    /**
     * Enters the year-end race from its race-day home. Its button opens the race's details without the race list, so the standard race-day
     * flow does not fit. The main loop's racing-screen check runs the prep screen that follows.
     *
     * @return True if the race's details were confirmed.
     */
    private fun enterYearEndRace(): Boolean {
        MessageLog.i(TAG, "[GRANDMASTERS] Entering the year-end race. A loss does not end the career.")
        inYearEndRace = true
        bYearEndRetryDeclined = false
        // The race button and the details' Race button must land together, so a pause waits until both are done.
        val bConfirmed: Boolean =
            BotHold.deferPause {
                ButtonGrandmastersYearEndRace.click(game.imageUtils, tries = 3)
                game.wait(1.0)
                ButtonRace.click(game.imageUtils, tries = 10)
            }
        if (!bConfirmed) {
            MessageLog.w(TAG, "[WARN] enterYearEndRace:: Could not confirm the year-end race's details.")
            return false
        }
        game.wait(2.0)
        game.waitForLoading()
        return true
    }

    override fun checkMandatoryRacePrepScreen(sourceBitmap: Bitmap?): Boolean {
        val bitmap = sourceBitmap ?: game.imageUtils.getSourceBitmap()
        // The year-end race-day home has its own Race Day ribbon art, which the shared ribbon template misses, so its race button marks it instead.
        if (ButtonGrandmastersYearEndRace.check(game.imageUtils, sourceBitmap = bitmap)) {
            MessageLog.v(TAG, "[GRANDMASTERS] Bot is at the year-end race-day home.")
            return true
        }
        return super.checkMandatoryRacePrepScreen(bitmap)
    }

    override fun isRaceLossCareerEnding(): Boolean = !inYearEndRace

    // Only the dialog shows whether the free retry is left, so it counts as offered until the dialog is open.
    override fun retriesStandaloneLoss(): Boolean = inYearEndRace && !bYearEndRetryDeclined && canRetryYearEndRace(freeRetryOffered = true)

    override fun shouldRetryRace(dialog: DialogInterface, args: Map<String, Any>): Boolean {
        if (inYearEndRace && !canRetryYearEndRace(freeRetryOffered = IconOneFreePerDayTooltip.check(game.imageUtils))) {
            MessageLog.i(TAG, "[GRANDMASTERS] Lost the year-end race. The retry settings or the career's retry pool do not allow another try.")
            bYearEndRetryDeclined = true
            return false
        }
        // A year-end race is retried until 1st while the pool lasts, so the per-race limit does not apply to it.
        if (inYearEndRace) racing.bRetryUntilFirst = true
        return super.shouldRetryRace(dialog, args)
    }

    /**
     * Applies the user's retry settings and the career's retry pool to the current year-end race.
     *
     * @param freeRetryOffered Whether the game offers the free daily retry.
     * @return True if the race may be retried.
     */
    private fun canRetryYearEndRace(freeRetryOffered: Boolean): Boolean =
        yearEndRetryAllowed(
            disableRetries = racing.disableRaceRetries,
            allowFreeRetry = racing.enableFreeRaceRetry,
            freeRetryOffered = freeRetryOffered,
            budgetLeft = Racing.canRetryRace(racing.raceRetries, racing.retriesThisRace, racing.maxRetriesPerRace, retryUntilFirst = true),
        )

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Scenario routing

    override fun onMainScreenEntry() {
        inYearEndRace = false
        super.onMainScreenEntry()
        ensureLevelsRead()
        considerAbsorbing(game.imageUtils.getSourceBitmap(), isRaceDay = false)
    }

    override fun handleRaceEvents(isScheduledRace: Boolean): Boolean {
        // A career race-day home skips the main-screen hook, and that hook can not know an extra race is coming, so a ready Wisdom is weighed here.
        val bitmap = game.imageUtils.getSourceBitmap()
        // The year-end race-day home follows the day's career race, which already had its chance to absorb.
        if (ButtonGrandmastersYearEndRace.check(game.imageUtils, sourceBitmap = bitmap)) return enterYearEndRace()
        // The absorb goes first, while the bitmap still matches the screen. The skill list can stay up for a moment after the skill plan is done.
        considerAbsorbing(bitmap, isRaceDay = IconRaceDayRibbon.check(game.imageUtils, sourceBitmap = bitmap), point = AbsorbPoint.RACE)
        // The final race-day home has no Training button, so the main-screen checks that run the pre-finals skill plan never see it.
        if (date.day >= preFinalsDay && runPreFinalsPlanIfDue() == false) return false
        return super.handleRaceEvents(isScheduledRace)
    }

    override fun pickScenarioEventOption(rawTitle: String): Int? =
        when {
            // The tree read before the event can miss the fragment the turn's action just added. A wasted pick only loses a small stat gain.
            rawTitle.contains("Change of Pace", ignoreCase = true) -> GrandmastersTreePolicy.changeOfPaceOption(treeStateFor(slotCache.last, isRaceDay = false))
            rawTitle.contains("Those Who Ran Before", ignoreCase = true) -> pickThoseWhoRanBefore()
            else -> null
        }

    /**
     * Picks the "Those Who Ran Before" row of the strongest goddess by reading the name on each row. The rows do not follow the order of the
     * other scenario events.
     *
     * @return The 0-based option index.
     */
    private fun pickThoseWhoRanBefore(): Int {
        val bitmap = game.imageUtils.getSourceBitmap()
        val rows =
            IconTrainingEventHorseshoe.findAll(game.imageUtils, sourceBitmap = bitmap).sortedBy { it.y }.map { icon ->
                val text =
                    game.imageUtils.performOCROnRegion(
                        bitmap,
                        game.imageUtils.relX(icon.x, OPTION_LABEL_OFFSET_X),
                        game.imageUtils.relY(icon.y, -OPTION_LABEL_HEIGHT / 2),
                        OPTION_LABEL_WIDTH,
                        OPTION_LABEL_HEIGHT,
                        useThreshold = false,
                        scale = 1.5,
                        ocrEngine = "mlkit",
                        debugName = "GrandmastersThoseWhoRanBefore",
                    )
                GrandmastersTreePolicy.goddessFromOptionLabel(text)
            }
        val current = levels ?: InsightLevels(0, 0, 0)
        val option = GrandmastersTreePolicy.thoseWhoRanBeforeOption(rows, current)
        val goddess = rows.getOrNull(option)
        MessageLog.i(TAG, "[GRANDMASTERS] Those Who Ran Before rows: $rows. Picking row ${option + 1} (${goddess ?: "assumed"}, Insight Levels $current).")
        return option
    }

    override fun handleDialogs(dialog: DialogInterface?, args: Map<String, Any>): DialogHandlerResult {
        val result: DialogHandlerResult = super.handleDialogs(dialog, args)
        if (result !is DialogHandlerResult.Unhandled) return result

        when (result.dialog.name) {
            // The turn-start popup only offers to open the tree. Whether to absorb is the policy's call on the main screen.
            DialogGrandmastersWisdomAcquired.name, DialogGrandmastersInsightTree.name -> result.dialog.close(game.imageUtils)
            DialogGrandmastersAbsorbConfirmation.name -> if (bAbsorbing) result.dialog.ok(game.imageUtils) else result.dialog.close(game.imageUtils)
            else -> return result
        }
        game.wait(1.0)
        return DialogHandlerResult.Handled(result.dialog)
    }

    override fun checkCampaignSpecificConditions(): Boolean {
        // The "Wisdom Acquired!" title is artwork, so its OCR can miss. Close the popup off its label when the dialog handler could not.
        val bitmap = game.imageUtils.getSourceBitmap()
        if (LabelGrandmastersWisdomAcquired.check(game.imageUtils, sourceBitmap = bitmap) && ButtonClose.click(game.imageUtils, sourceBitmap = bitmap)) {
            MessageLog.i(TAG, "[GRANDMASTERS] Closed the Wisdom Acquired popup. The absorb is decided on the main screen.")
            game.wait(1.0)
            return true
        }
        return false
    }
}
