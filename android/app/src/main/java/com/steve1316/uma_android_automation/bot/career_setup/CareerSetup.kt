package com.steve1316.uma_android_automation.bot.career_setup

import android.graphics.Bitmap
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.CampaignBreakpointException
import com.steve1316.uma_android_automation.bot.DialogHandlerResult
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.bot.solver.MandatoryRaces
import com.steve1316.uma_android_automation.components.ButtonAutoSelect
import com.steve1316.uma_android_automation.components.ButtonBack
import com.steve1316.uma_android_automation.components.ButtonBorrowSupportCard
import com.steve1316.uma_android_automation.components.ButtonCancel
import com.steve1316.uma_android_automation.components.ButtonCareerStartArrowRight
import com.steve1316.uma_android_automation.components.ButtonCareerStartDeckArrowLeft
import com.steve1316.uma_android_automation.components.ButtonCareerStartDeckArrowRight
import com.steve1316.uma_android_automation.components.ButtonCareerStartFriendRefresh
import com.steve1316.uma_android_automation.components.ButtonCareerStartHomeCareer
import com.steve1316.uma_android_automation.components.ButtonCareerStartIndependentStart
import com.steve1316.uma_android_automation.components.ButtonCareerStartLegacyReset
import com.steve1316.uma_android_automation.components.ButtonCareerStartStorySkipOff
import com.steve1316.uma_android_automation.components.ButtonCareerStartStorySkipOne
import com.steve1316.uma_android_automation.components.ButtonCareerStartStorySkipTwo
import com.steve1316.uma_android_automation.components.ButtonClose
import com.steve1316.uma_android_automation.components.ButtonCloseWide
import com.steve1316.uma_android_automation.components.ButtonCompleteCareer
import com.steve1316.uma_android_automation.components.ButtonConfirm
import com.steve1316.uma_android_automation.components.ButtonHomeFullStats
import com.steve1316.uma_android_automation.components.ButtonMax
import com.steve1316.uma_android_automation.components.ButtonMenuBarHome
import com.steve1316.uma_android_automation.components.ButtonNext
import com.steve1316.uma_android_automation.components.ButtonNo
import com.steve1316.uma_android_automation.components.ButtonOk
import com.steve1316.uma_android_automation.components.ButtonRace
import com.steve1316.uma_android_automation.components.ButtonRestore
import com.steve1316.uma_android_automation.components.ButtonSelectLegacy
import com.steve1316.uma_android_automation.components.ButtonSkip
import com.steve1316.uma_android_automation.components.ButtonStartCareer
import com.steve1316.uma_android_automation.components.ButtonViewResults
import com.steve1316.uma_android_automation.components.Checkbox
import com.steve1316.uma_android_automation.components.ComponentInterface
import com.steve1316.uma_android_automation.components.DialogBorrowCard
import com.steve1316.uma_android_automation.components.DialogConfirmAutoSelect
import com.steve1316.uma_android_automation.components.DialogConfirmRestoreRP
import com.steve1316.uma_android_automation.components.DialogDisplaySettings
import com.steve1316.uma_android_automation.components.DialogFinalConfirmation
import com.steve1316.uma_android_automation.components.DialogIndependentTraining
import com.steve1316.uma_android_automation.components.DialogInterface
import com.steve1316.uma_android_automation.components.DialogPurchaseCarats
import com.steve1316.uma_android_automation.components.DialogUtils
import com.steve1316.uma_android_automation.components.IconCareerStartTpCostHalved
import com.steve1316.uma_android_automation.components.IconTpCarats
import com.steve1316.uma_android_automation.components.IconTpDrink
import com.steve1316.uma_android_automation.components.IconTpStarFruit
import com.steve1316.uma_android_automation.components.IconTrainingEventHorseshoe
import com.steve1316.uma_android_automation.components.LabelCareerStartIndependentTrainingComplete
import com.steve1316.uma_android_automation.components.LabelCareerStartLegacySelectHeader
import com.steve1316.uma_android_automation.components.LabelCareerStartPotentialLvl
import com.steve1316.uma_android_automation.components.LabelCareerStartScenarioSelectHeader
import com.steve1316.uma_android_automation.components.LabelCareerStartSupportFormationHeader
import com.steve1316.uma_android_automation.components.LabelCareerStartTraineeSelectHeader
import com.steve1316.uma_android_automation.components.LabelGrandmastersWisdomAcquired
import com.steve1316.uma_android_automation.components.LabelRecoverTp
import com.steve1316.uma_android_automation.types.TrackDistance
import com.steve1316.uma_android_automation.utils.Anchor
import com.steve1316.uma_android_automation.utils.CustomImageUtils
import com.steve1316.uma_android_automation.utils.ScreenLayout
import com.steve1316.uma_android_automation.utils.ScrollList
import org.json.JSONArray
import org.json.JSONObject
import org.opencv.core.Point
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Screen geometry, measured at 1080x1920 as offsets from a template on the same screen so it holds wherever the screen puts that template

/**
 * The orange keyword in each scenario's description on Scenario Select, keyed by the `general.scenario` value.
 * The Grandmasters keyword ends at a line end, where ML Kit drops the last letters on some crops, so only its stem is matched.
 */
private val SCENARIO_KEYWORDS: Map<String, String> =
    mapOf(
        "URA Finale" to "urafinale",
        "Unity Cup" to "unitycup",
        "Trackblazer" to "twinklestar",
        "Grand Live" to "grandconcert",
        "Grandmasters" to "grandmast",
    )

/** The scenario description box on Scenario Select, from the Next button. It has spare room above and below, since the box lands lower at 1080x2340. */
private val SCENARIO_DESCRIPTION = intArrayOf(-455, -336, 900, 240)

/**
 * A one-pixel row across the middle of the TP bar in the top bar on Scenario Select, from the screen's header. The bar is read instead of the
 * "88/100" counter above it because ML Kit reads that counter upside down from many crops, such as "89/100" as "00L/68".
 */
private val SCENARIO_TP_BAR_ROW = intArrayOf(99, -164, 340, 1)

/** How many rows above and below the middle of the TP bar are also read at 1080x1920, so one off row cannot decide the TP. */
private const val TP_BAR_ROW_SPREAD = 4

/** Width of the TP bar at 1080x1920, its dark border included. */
private const val TP_BAR_WIDTH = 294

/** Width of the TP bar's dark border at 1080x1920: 2 px on each side. Each TP then fills 2.9 px of the 290 px inside. */
private const val TP_BAR_BORDER = 4

/** The outfit and name lines of the selected trainee on Trainee Select, from the screen's header. */
private val TRAINEE_OUTFIT_LINE = intArrayOf(-53, 321, 420, 32)
private val TRAINEE_NAME_LINE = intArrayOf(-53, 353, 420, 36)

/** A trainee card is tapped this far above its "Potential Lvl" label, on the bottom of its portrait. */
private const val TRAINEE_TAP_DY = -40

/** How far below the grid's top a card's label must sit for its tap to land inside the grid. */
private const val TRAINEE_LABEL_MIN_DY = 60

/** How much shorter than the readable window a page scroll is, so a swipe that flings a little further skips no row. */
private const val TRAINEE_PAGE_SLACK = 30

/** The right slot's Change button on Legacy Select, from the Auto-Select button. */
private const val LEGACY_CHANGE_DX = 16
private const val LEGACY_CHANGE_DY = -123

/** The "Deck N" title on Support Formation, from the screen's header. */
private val DECK_TITLE = intArrayOf(-74, 71, 300, 60)

/** The card type count columns under the deck on Support Formation, as their center dx from the Borrow button, in game order. */
private val DECK_TYPE_COLUMNS: List<Pair<String, Int>> =
    listOf("Speed" to -606, "Stamina" to -510, "Power" to -414, "Guts" to -318, "Wit" to -222, "Friend" to -126, "Group" to -30)

/** The "xN" count under each type icon, from the Borrow button. */
private const val DECK_COUNT_DY = 270
private const val DECK_COUNT_W = 90
private const val DECK_COUNT_H = 42

/** The Normal Career tab on Final Confirmation, from the Cancel button. */
private const val NORMAL_CAREER_TAB_DX = -20
private const val NORMAL_CAREER_TAB_DY = -1450

/** The "Spend N TP to begin training?" line on Final Confirmation, from the Cancel button. */
private val FINAL_CONFIRMATION_SPEND_LINE = intArrayOf(-40, -205, 560, 50)

/** The current TP left of the arrow on Final Confirmation, from the Cancel button. */
private val FINAL_CONFIRMATION_CURRENT_TP = intArrayOf(198, -137, 100, 55)

/** The first number in a line of OCR text, such as the 15 in "Spend 15 TP to begin training?". */
private val FIRST_NUMBER = Regex("""\d+""")

/** Screens the loop may pass through before giving up. */
private const val MAX_TICKS = 120

/** Arrow taps allowed on the scenario and deck carousels. */
private const val MAX_CAROUSEL_TAPS = 10

/** The trainee grid's sort pill ("Stars", "Name", ...) and its ascending / descending toggle, from the Next button. */
private val TRAINEE_SORT_PILL = intArrayOf(60, -150, 230, 44)
private val TRAINEE_ORDER_TOGGLE = intArrayOf(360, -150, 110, 44)

/** The Sort tab and the Name option on the Display Settings dialog, from its OK button. */
private const val DISPLAY_SORT_TAB_DX = -494
private const val DISPLAY_SORT_TAB_DY = -1570
private const val DISPLAY_SORT_NAME_DX = -238
private const val DISPLAY_SORT_NAME_DY = -912

/** Cards below this line sit behind the grid's Filters / sort pill bar. Measured from the Next button. */
private const val TRAINEE_GRID_READ_BOTTOM_DY = -161

/** Scroll pages allowed on the trainee grid. */
private const val MAX_TRAINEE_PAGES = 30

/** How long a screen gets to finish sliding in once its landmark shows. */
private const val SCREEN_SETTLE_S = 0.4

/** The TP a new career costs. The TP Cost Halved event halves it. */
private const val CAREER_TP_COST = 30

/** Recover TP flow offsets measured at 1080x1920 (ported from uma-auto-plus). */
private const val TP_RESTORE_FROM_NO_DX = 475
private const val TP_USE_FROM_ROW_DX = 719
private const val TP_USE_FROM_ROW_DY = -4
private const val TP_PLUS_FROM_OK_DX = 7
private const val TP_PLUS_FROM_OK_DY = -372
internal const val DEFAULT_MAX_TP_RESTORES = 5

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Helpers

/**
 * Converts offsets measured at 1080x1920 from a template into a screen region.
 *
 * @param imageUtils The bot's image utilities, for scaling to the device.
 * @param anchor The template's center on screen.
 * @param offsets The region as dx, dy, width and height from the anchor.
 * @returns The region as x, y, width and height.
 */
internal fun anchoredRegion(imageUtils: CustomImageUtils, anchor: Point, offsets: IntArray): IntArray =
    intArrayOf(imageUtils.relX(anchor.x, offsets[0]), imageUtils.relY(anchor.y, offsets[1]), imageUtils.relWidth(offsets[2]), imageUtils.relHeight(offsets[3]))

/**
 * OCRs a region measured at 1080x1920 from a template.
 *
 * @param imageUtils The bot's image utilities.
 * @param bitmap The screenshot.
 * @param anchor The template's center on screen.
 * @param offsets The region as dx, dy, width and height from the anchor.
 * @param debugName Name for debug images.
 * @returns The text read.
 */
internal fun ocrAnchored(imageUtils: CustomImageUtils, bitmap: Bitmap, anchor: Point, offsets: IntArray, debugName: String): String {
    val (x, y, w, h) = anchoredRegion(imageUtils, anchor, offsets).toList()
    return imageUtils.performOCROnRegion(bitmap, x, y, w, h, useThreshold = false, ocrEngine = "mlkit", debugName = debugName)
}

/**
 * Taps a point measured at 1080x1920 from a template.
 *
 * @param game Reference to the bot's [Game] instance.
 * @param anchor The template's center on screen.
 * @param dx The x offset from the anchor.
 * @param dy The y offset from the anchor.
 */
internal fun tapAnchored(game: Game, anchor: Point, dx: Int, dy: Int) = game.tap(game.imageUtils.relX(anchor.x, dx).toDouble(), game.imageUtils.relY(anchor.y, dy).toDouble())

/**
 * Finds the empty legacy slots from the plus buttons on Legacy Select. Slot 1 is on the left half of the screen and slot 2 on the right.
 *
 * @param plusXs The x of each plus button found.
 * @param screenWidth The screen width.
 * @returns The empty slots, in order.
 */
internal fun emptyLegacySlots(plusXs: List<Double>, screenWidth: Int): List<Int> = plusXs.map { legacySlotOf(it, screenWidth) }.distinct().sorted()

/**
 * Tells which legacy slot a point on Legacy Select belongs to.
 *
 * @param x The point's x.
 * @param screenWidth The screen width.
 * @returns 1 for the left slot, 2 for the right one.
 */
internal fun legacySlotOf(x: Double, screenWidth: Int): Int = if (x < screenWidth / 2) 1 else 2

/**
 * Tells whether a pixel is the fill of the TP bar. The fill is orange and glows yellow in turn, so any warm colour counts, its blended ends too.
 *
 * @param pixel The ARGB colour.
 * @returns True for the fill.
 */
private fun isTpBarFill(pixel: Int): Boolean {
    val red = pixel shr 16 and 0xFF
    return red >= 150 && red - (pixel and 0xFF) >= 80
}

/**
 * Tells whether a pixel is the dark empty track of the TP bar, 0x514C59 on screen.
 *
 * @param pixel The ARGB colour.
 * @returns True for the empty track.
 */
private fun isTpBarTrack(pixel: Int): Boolean = abs((pixel shr 16 and 0xFF) - 0x51) <= 20 && abs((pixel shr 8 and 0xFF) - 0x4C) <= 20 && abs((pixel and 0xFF) - 0x59) <= 20

/**
 * Reads the current TP from how much of one row of the TP bar is filled. The bar is the longest run of dark pixels in the row, since the fill and
 * the empty track are both much darker than the white around them.
 *
 * @param row The ARGB pixels of one row across the bar, from left to right.
 * @param barWidth The bar's width on this screen, its border included.
 * @returns The current TP, or null when no bar of that width is in the row or it is dimmed under a dialog.
 */
internal fun tpFromBarRow(row: IntArray, barWidth: Int): Int? {
    // Find the longest run of dark pixels. A pixel is dark when any of its channels is under 150.
    var bestStart = 0
    var bestEnd = 0
    var start = -1
    for (i in 0..row.size) {
        val p = if (i < row.size) row[i] else -1
        val bDark = minOf(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF) < 150
        if (bDark && start < 0) {
            start = i
        } else if (!bDark && start >= 0) {
            if (i - start > bestEnd - bestStart) {
                bestStart = start
                bestEnd = i
            }
            start = -1
        }
    }
    val length = bestEnd - bestStart
    if (length < barWidth * 0.8 || length > barWidth * 1.1) return null

    // A bar dimmed or blurred under a dialog is neither colour, so nearly all of it must be the fill or the empty track.
    val bar = row.sliceArray(bestStart until bestEnd)
    val fill = bar.count { isTpBarFill(it) }
    if (fill + bar.count { isTpBarTrack(it) } < length * 0.95) return null
    val inner = length - (TP_BAR_BORDER * barWidth / TP_BAR_WIDTH.toDouble())
    return (100 * fill / inner).roundToInt().coerceAtMost(100)
}

/**
 * Reads the current TP from several rows across the middle of the TP bar. The bar's top and bottom borders are solid track colour and read as an
 * empty bar, so the rows must agree before their middle value is trusted. A bar over 100 TP is simply full, so it reads as 100.
 *
 * @param rows The ARGB pixels of each row, from left to right.
 * @param barWidth The bar's width on this screen, its border included.
 * @returns The current TP, or null when most rows hold no bar or they disagree by more than 2 TP.
 */
internal fun tpFromBar(rows: List<IntArray>, barWidth: Int): Int? {
    val reads = rows.mapNotNull { tpFromBarRow(it, barWidth) }.sorted()
    if (reads.size <= rows.size / 2 || reads.last() - reads.first() > 2) return null
    return reads[reads.size / 2]
}

/**
 * Decides whether to tick Event Boost on Final Confirmation, which doubles the TP a career costs.
 *
 * @param tp The current TP, or null when unreadable.
 * @param spend The TP the dialog says it will spend, or null when unreadable.
 * @param bTicked Whether Event Boost is ticked, in which case [spend] is already doubled.
 * @param bEnabled Whether Event Boost is enabled in settings.
 * @returns True when Event Boost is enabled and the TP covers double the normal cost.
 */
internal fun wantsEventBoost(tp: Int?, spend: Int?, bTicked: Boolean, bEnabled: Boolean = true): Boolean {
    if (!bEnabled || tp == null || spend == null) return false
    return tp >= if (bTicked) spend else spend * 2
}

/** Rungs of the Recover TP picker ladder, in spend order. */
internal enum class TpRestoreItem(val label: String) {
    TOUGHNESS_30("Toughness 30"),
    STAR_FRUIT("Star Fruit"),
    CARATS("Carats"),
}

/** Outcome of choosing a row in the Recover TP picker. */
internal sealed class TpRestoreRowChoice {
    data class Use(val item: TpRestoreItem) : TpRestoreRowChoice()

    data object NoneAllowedOrAvailable : TpRestoreRowChoice()
}

/**
 * Picks the first allowed and visible Recover TP row in priority order: Toughness 30, then Star Fruit, then Carats.
 */
internal fun chooseTpRestoreRow(
    hasToughness30: Boolean,
    allowToughness30: Boolean,
    hasStarFruit: Boolean,
    allowStarFruit: Boolean,
    hasCarats: Boolean,
    allowCarats: Boolean,
): TpRestoreRowChoice =
    when {
        allowToughness30 && hasToughness30 -> TpRestoreRowChoice.Use(TpRestoreItem.TOUGHNESS_30)
        allowStarFruit && hasStarFruit -> TpRestoreRowChoice.Use(TpRestoreItem.STAR_FRUIT)
        allowCarats && hasCarats -> TpRestoreRowChoice.Use(TpRestoreItem.CARATS)
        else -> TpRestoreRowChoice.NoneAllowedOrAvailable
    }

/** True once the session's TP restore count has reached the configured cap. */
internal fun tpRestoreLimitReached(restoresUsed: Int, maxRestores: Int): Boolean = restoresUsed >= maxRestores.coerceAtLeast(0)

/** Whether Scenario Select's low-TP check should continue to Final Confirmation so the Recover TP prompt can handle refilling. */
internal fun shouldProceedPastLowTpCheck(autoRestoreTp: Boolean, restoresUsed: Int, maxRestores: Int): Boolean =
    autoRestoreTp && !tpRestoreLimitReached(restoresUsed, maxRestores)

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Settings

/** The Career Setup settings and catalogs, read once when the setup starts. */
data class CareerSetupSettings(
    /** The scenario to pick on Scenario Select, as stored in `general.scenario`. */
    val scenario: String,
    /** True to keep whichever trainee the game has selected. */
    val usePreselectedTrainee: Boolean,
    /** The trainee outfit's card id, or empty when none is chosen. */
    val trainee: String,
    /** "keep" to keep the last parents (Smart for an empty slot), "smart" to pick by the outfit's derived sparks, or "custom" to pick by [sparkWishList]. */
    val legacyMode: String,
    /** Spark labels in priority order for the custom legacy mode, such as "SPD" or "MILE". */
    val sparkWishList: List<String>,
    /** The support deck to use, 1-10, or 0 to keep the current one. */
    val deckNumber: Int,
    /** The friend support card's support id, or empty for the smart pick. */
    val friendCard: String,
    /** How many times to refresh the Borrow Card list before falling back. */
    val friendMaxRefreshes: Int,
    /** True to put the game's own list filters back the way they were once the bot is done with a list. */
    val restoreListFilters: Boolean,
    /** True to tick Event Boost (2x TP cost) on Final Confirmation when TP covers it. */
    val useEventBoost: Boolean,
    /** True to auto-restore TP via the Recover TP picker instead of stopping when TP is short. */
    val autoRestoreTp: Boolean,
    /** True to allow Toughness 30 bottles in the Recover TP picker. */
    val allowToughness30ForTpRestore: Boolean,
    /** True to allow Star Fruit in the Recover TP picker when Toughness 30 is unavailable/disabled. */
    val allowStarFruitForTpRestore: Boolean,
    /** True to allow spending Carats in the Recover TP picker when allowed items are unavailable/disabled. */
    val allowCaratsForTpRestore: Boolean,
    /** Maximum number of TP restore actions allowed per Start click (session). */
    val tpRestoreMaxPerSession: Int,
    /** "single" buys 1 use (+30 TP) per prompt; "max" clicks Max to fill TP to cap. */
    val tpRestoreFillMode: String,
    /** The Smart Race Solver's character preset while the solver is on, else null. */
    val solverCharacter: String?,
    /** Character names with a goal race that is always a Long race, which Smart Auto-Select ranks Stamina first for. */
    val longGoalCharacters: Set<String>,
    /** Trainee outfits keyed by card id. */
    val traineeCards: Map<String, TraineeCard>,
    /** Support cards keyed by support id. */
    val supportCards: Map<String, SupportCard>,
    /** Friend card favorites keyed by scenario. */
    val friendFavorites: Map<String, FriendFavorites>,
) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]CareerSetupSettings"

        /** The wish list used when Smart Auto-Select cannot tell which outfit was picked. */
        val FALLBACK_WISH_LIST: List<String> = listOf("SPD", "STA", "PWR")

        /**
         * Reads the settings and catalogs from SQLite.
         *
         * @returns The current Career Setup settings.
         */
        fun load(): CareerSetupSettings =
            CareerSetupSettings(
                scenario = SettingsHelper.getStringSetting("general", "scenario"),
                usePreselectedTrainee = SettingsHelper.getBooleanSetting("careerSetup", "usePreselectedTrainee", true),
                trainee = SettingsHelper.getStringSetting("careerSetup", "trainee"),
                legacyMode = SettingsHelper.getStringSetting("careerSetup", "legacyMode").ifEmpty { "keep" },
                sparkWishList = SettingsHelper.getStringArraySetting("careerSetup", "sparkWishList", FALLBACK_WISH_LIST),
                deckNumber = SettingsHelper.getIntSetting("careerSetup", "deckNumber", 0),
                friendCard = SettingsHelper.getStringSetting("careerSetup", "friendCard"),
                friendMaxRefreshes = SettingsHelper.getIntSetting("careerSetup", "friendMaxRefreshes", 3),
                restoreListFilters = SettingsHelper.getBooleanSetting("careerSetup", "restoreListFilters", false),
                useEventBoost = SettingsHelper.getBooleanSetting("careerSetup", "useEventBoost", false),
                autoRestoreTp = SettingsHelper.getBooleanSetting("careerSetup", "autoRestoreTp", false),
                allowToughness30ForTpRestore = SettingsHelper.getBooleanSetting("careerSetup", "allowToughness30ForTpRestore", true),
                allowStarFruitForTpRestore = SettingsHelper.getBooleanSetting("careerSetup", "allowStarFruitForTpRestore", true),
                allowCaratsForTpRestore = SettingsHelper.getBooleanSetting("careerSetup", "allowCaratsForTpRestore", false),
                tpRestoreMaxPerSession = SettingsHelper.getIntSetting("careerSetup", "tpRestoreMaxPerSession", DEFAULT_MAX_TP_RESTORES).coerceAtLeast(0),
                tpRestoreFillMode = SettingsHelper.getStringSetting("careerSetup", "tpRestoreFillMode").ifEmpty { "single" },
                solverCharacter =
                    SettingsHelper.getStringSetting("racing", "smartRaceSolverCharacterPreset").takeIf {
                        it.isNotEmpty() &&
                            SettingsHelper.getBooleanSetting("racing", "enableSmartRaceSolver")
                    },
                longGoalCharacters = parseLongGoalCharacters(),
                traineeCards =
                    parseCatalog("traineeCardData") { id, o ->
                        TraineeCard(id, o.getString("name"), o.getString("title"), o.getJSONObject("aptitudes").toStringMap(), o.getJSONObject("growth").toIntMap())
                    },
                supportCards = parseCatalog("supportCardData") { id, o -> SupportCard(id, o.getString("name"), o.getString("title"), o.getString("type"), o.getString("rarity")) },
                friendFavorites = parseCatalog("friendFavoritesData") { _, o -> FriendFavorites(o.getJSONArray("favorites").toStringList(), o.getJSONArray("types").toStringList()) },
            )

        /**
         * Finds the characters with a goal race that is always a Long race. A choice between races only counts when every option is Long.
         *
         * @returns The character names, or an empty set if the objectives are missing or unreadable.
         */
        private fun parseLongGoalCharacters(): Set<String> =
            runCatching {
                MandatoryRaces.parse(SettingsHelper.getStringSetting("racing", "characterObjectivesData").ifEmpty { "{}" })
                    .filterValues { races -> races.any { race -> race.options.isNotEmpty() && race.options.all { it.distanceType == TrackDistance.LONG } } }
                    .keys
            }.getOrElse {
                MessageLog.e(TAG, "[ERROR] Could not read the character objectives for Career Setup: ${it.message}")
                emptySet()
            }

        /**
         * Parses one catalog that the frontend saved at startup.
         *
         * @param key The `careerSetup` setting key holding the catalog JSON.
         * @param build Builds one entry from its key and JSON object.
         * @returns The catalog, or an empty map if it is missing or unreadable.
         */
        private fun <T> parseCatalog(key: String, build: (String, JSONObject) -> T): Map<String, T> =
            runCatching {
                val json = JSONObject(SettingsHelper.getStringSetting("careerSetup", key).ifEmpty { "{}" })
                json.keys().asSequence().associateWith { build(it, json.getJSONObject(it)) }
            }.getOrElse {
                MessageLog.e(TAG, "[ERROR] Could not read the Career Setup catalog $key: ${it.message}")
                emptyMap()
            }

        /**
         * Reads a JSON object of strings.
         *
         * @returns The object as a map.
         */
        private fun JSONObject.toStringMap(): Map<String, String> = keys().asSequence().associateWith { getString(it) }

        /**
         * Reads a JSON object of numbers.
         *
         * @returns The object as a map.
         */
        private fun JSONObject.toIntMap(): Map<String, Int> = keys().asSequence().associateWith { getInt(it) }

        /**
         * Reads a JSON array of strings.
         *
         * @returns The array as a list.
         */
        private fun JSONArray.toStringList(): List<String> = (0 until length()).map { getString(it) }
    }
}

/**
 * Starts a new career from the Home screen: scenario, trainee, legacy parents, support deck, friend card, Final Confirmation, the opening
 * narration, Quick Mode, and the story skip speed. It then hands back to the normal career loop.
 *
 * Each tick reads which setup screen is showing and runs that step, so it picks up from wherever the game is.
 *
 * @property game Reference to the bot's [Game] instance.
 * @property bDryRun True to stop on Final Confirmation instead of starting the career, as the Career Setup Test does to test the setup without spending TP.
 */
class CareerSetup(private val game: Game, private val bDryRun: Boolean = false) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]CareerSetup"

        /** TP restores completed per [Game] instance (one Start click = one session, reset automatically for the next Start). */
        private val tpRestoresByGame: MutableMap<Game, Int> = Collections.synchronizedMap(WeakHashMap())

        internal fun tpRestoresUsed(game: Game): Int = tpRestoresByGame[game] ?: 0

        internal fun recordTpRestore(game: Game): Int {
            val next = tpRestoresUsed(game) + 1
            tpRestoresByGame[game] = next
            return next
        }

        internal fun isOutsideCareerState(hasMenuBarHome: Boolean, hasCareerSetupHeader: Boolean, dialogName: String?): Boolean =
            hasMenuBarHome || hasCareerSetupHeader || dialogName == "final_confirmation" || dialogName == "borrow_card"

        /**
         * Whether the game is outside a career, on Home or one of the career setup screens.
         *
         * @param game Reference to the bot's [Game] instance.
         * @param bitmap The screenshot to check.
         * @returns True when the bottom menu bar, a career setup header, Final Confirmation, or Borrow Card is showing.
         */
        fun isOutsideCareer(game: Game, bitmap: Bitmap): Boolean {
            if (ButtonMenuBarHome.check(game.imageUtils, sourceBitmap = bitmap)) return true
            val hasCareerSetupHeader =
                LabelCareerStartScenarioSelectHeader.check(game.imageUtils, sourceBitmap = bitmap) ||
                    LabelCareerStartTraineeSelectHeader.check(game.imageUtils, sourceBitmap = bitmap) ||
                    LabelCareerStartLegacySelectHeader.check(game.imageUtils, sourceBitmap = bitmap) ||
                    LabelCareerStartSupportFormationHeader.check(game.imageUtils, sourceBitmap = bitmap)
            if (hasCareerSetupHeader) return true
            val dialogName = DialogUtils.getDialogOrNull(game.imageUtils, bitmap)?.name
            return isOutsideCareerState(hasMenuBarHome = false, hasCareerSetupHeader = false, dialogName = dialogName)
        }
    }

    private val settings = CareerSetupSettings.load()

    /** Whether the legacy parents were picked during this setup. */
    private var bLegacyDone = false

    /** Whether the support deck was set during this setup. */
    private var bDeckDone = false

    /** Whether Start Career! was tapped on Final Confirmation. */
    private var bStartTapped = false

    /** How many cards of each type the deck holds, read before the friend slot is opened. */
    private var deckCounts: Map<String, Int> = emptyMap()

    /** The friend slot on Support Formation, which opens the Borrow Card list whether it is filled or not. Null until it was tapped once. */
    private var borrowAt: Point? = null

    /** The outfit chosen in settings, or null when the preselected trainee is kept. */
    private val wantedOutfit: TraineeCard? = settings.trainee.takeIf { !settings.usePreselectedTrainee }?.let { settings.traineeCards[it] }

    /** Every trainee name in the catalog, which names read off Trainee Select are matched to. */
    private val traineeNames: List<String> by lazy { settings.traineeCards.values.map { it.name }.distinct() }

    /** The outfit the career starts with, read on Trainee Select. Smart Auto-Select derives its sparks from it. */
    private var selectedOutfit: TraineeCard? = wantedOutfit

    /** The Trainee Select header's center, which the selected outfit's name lines are measured from. It never moves, so it is found once. */
    private var traineeHeader: Point? = null

    /** Whether a finished Independent Training is being claimed, which ends on its end-of-career screen instead of starting a career. */
    private var bClaimingIndependentTraining = false

    /** The Smart sparks for the outfit picked on Trainee Select, worked out once when the first parent is picked. */
    private val smartWishList: List<String> by lazy {
        val outfit = selectedOutfit
        if (outfit == null) {
            MessageLog.w(TAG, "[CAREER SETUP] Could not tell which outfit was picked, so Smart Auto-Select uses ${CareerSetupSettings.FALLBACK_WISH_LIST.joinToString(", ")}.")
            CareerSetupSettings.FALLBACK_WISH_LIST
        } else {
            SmartSparks.wishList(outfit.aptitudes, outfit.growth, outfit.name in settings.longGoalCharacters).also {
                MessageLog.i(TAG, "[CAREER SETUP] Smart sparks for ${outfit.label}: ${it.joinToString(", ")}.")
            }
        }
    }

    /**
     * Runs the setup until the career has started and the story skip is at full speed. A finished Independent Training found on the way is
     * claimed instead, and the setup ends on its end-of-career screen so the career loop can complete it.
     *
     * @returns True if a finished Independent Training was claimed instead of starting a career.
     * @throws CampaignBreakpointException When a step cannot be completed, so the run stops with the reason.
     */
    fun run(): Boolean {
        MessageLog.i(TAG, "[CAREER SETUP] Starting a new ${settings.scenario} career.")
        MessageLog.i(TAG, "[CAREER SETUP] Plan: ${describePlan()}.")
        repeat(MAX_TICKS) {
            val bitmap = game.imageUtils.getSourceBitmap()
            val dialog = DialogUtils.getDialogOrNull(game.imageUtils, bitmap)
            if (dialog != null) {
                handleDialog(dialog)
            } else if (ButtonMax.check(game.imageUtils, sourceBitmap = bitmap)) {
                handleRecoverTpQuantity()
            } else if (bClaimingIndependentTraining && ButtonCompleteCareer.check(game.imageUtils, sourceBitmap = bitmap)) {
                MessageLog.i(TAG, "[CAREER SETUP] Claimed the Independent Training. Handing its end-of-career screen to the career loop.")
                return true
            } else if (bClaimingIndependentTraining && ButtonOk.click(game.imageUtils, sourceBitmap = bitmap)) {
                // The Training Log shows the results first.
                game.wait(2.0)
            } else if (ButtonCareerStartStorySkipTwo.check(game.imageUtils, sourceBitmap = bitmap)) {
                MessageLog.i(TAG, "[CAREER SETUP] Career started with the story skip at full speed. Handing over to the career loop.")
                return false
            } else if (ButtonCareerStartStorySkipOff.check(game.imageUtils, sourceBitmap = bitmap) || ButtonCareerStartStorySkipOne.check(game.imageUtils, sourceBitmap = bitmap)) {
                stepUpStorySkip()
            } else if (bStartTapped && ButtonSkip.click(game.imageUtils, sourceBitmap = bitmap)) {
                MessageLog.i(TAG, "[CAREER SETUP] Skipping the opening narration.")
                game.wait(2.0)
            } else if (ButtonHomeFullStats.check(game.imageUtils, sourceBitmap = bitmap)) {
                MessageLog.i(TAG, "[CAREER SETUP] Already inside a career. Handing over to the career loop.")
                return false
            } else if (LabelGrandmastersWisdomAcquired.check(game.imageUtils, sourceBitmap = bitmap)) {
                // A resumed Grandmasters career can open on this popup. Its artwork title defeats the dialog OCR, and the career loop closes it.
                MessageLog.i(TAG, "[CAREER SETUP] Already inside a career behind the Wisdom Acquired popup. Handing over to the career loop.")
                return false
            } else if (IconTrainingEventHorseshoe.check(game.imageUtils, sourceBitmap = bitmap) ||
                ButtonRace.check(game.imageUtils, sourceBitmap = bitmap) ||
                ButtonViewResults.check(game.imageUtils, sourceBitmap = bitmap) ||
                (!bClaimingIndependentTraining && ButtonCompleteCareer.check(game.imageUtils, sourceBitmap = bitmap))
            ) {
                MessageLog.i(TAG, "[CAREER SETUP] Already inside a career (mid-career screen detected). Handing over to the career loop.")
                return false
            } else if (LabelCareerStartSupportFormationHeader.check(game.imageUtils, sourceBitmap = bitmap)) {
                handleSupportFormation(bitmap)
            } else if (LabelCareerStartLegacySelectHeader.check(game.imageUtils, sourceBitmap = bitmap)) {
                handleLegacySelect(bitmap)
            } else if (LabelCareerStartTraineeSelectHeader.check(game.imageUtils, sourceBitmap = bitmap)) {
                handleTraineeSelect()
            } else if (LabelCareerStartScenarioSelectHeader.check(game.imageUtils, sourceBitmap = bitmap)) {
                handleScenarioSelect(bitmap)
            } else if (ButtonCareerStartHomeCareer.click(game.imageUtils, sourceBitmap = bitmap)) {
                MessageLog.i(TAG, "[CAREER SETUP] Opening Career from the Home screen.")
                game.wait(2.0)
            } else if (!bStartTapped && ButtonMenuBarHome.click(game.imageUtils, sourceBitmap = bitmap)) {
                game.wait(2.0)
            } else if (!ButtonBack.check(game.imageUtils, sourceBitmap = bitmap) &&
                !ButtonCancel.check(game.imageUtils, sourceBitmap = bitmap) &&
                (
                    ButtonClose.click(game.imageUtils, sourceBitmap = bitmap) ||
                        ButtonCloseWide.click(game.imageUtils, sourceBitmap = bitmap) ||
                        ButtonNext.click(game.imageUtils, sourceBitmap = bitmap) ||
                        ButtonSkip.click(game.imageUtils, sourceBitmap = bitmap)
                    )
            ) {
                MessageLog.i(TAG, "[CAREER SETUP] Dismissed a plain popup while waiting on Home/Setup.")
                game.wait(1.0)
            } else {
                game.wait(1.0)
            }
        }
        throw CampaignBreakpointException("Career Setup did not finish. Stopping bot...")
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Steps

    /**
     * Checks the TP, then taps the right arrow on Scenario Select until the description names the chosen scenario and taps Next.
     *
     * @param bitmap The screenshot of Scenario Select.
     */
    private fun handleScenarioSelect(bitmap: Bitmap) {
        checkTp(bitmap)
        val keyword = SCENARIO_KEYWORDS[settings.scenario] ?: throw CampaignBreakpointException("Career Setup does not know the scenario \"${settings.scenario}\".")
        val next = anchorOf(ButtonNext, game.imageUtils.getSourceBitmap())
        // The description box is centered on screen while Next is pinned to the bottom, so on a tall screen the box sits farther above Next.
        val description = ScreenLayout.region(SCENARIO_DESCRIPTION, Anchor.CENTER, relativeTo = Anchor.BOTTOM)
        repeat(MAX_CAROUSEL_TAPS) {
            // ML Kit can split the description into several blocks, and the keyword may be in any of them.
            val (x, y, w, h) = anchoredRegion(game.imageUtils, next, description).toList()
            val text =
                game.imageUtils.performOCROnRegion(game.imageUtils.getSourceBitmap(), x, y, w, h, useThreshold = false, ocrEngine = "mlkit", debugName = "scenarioDescription", joinAllBlocks = true)
                    .lowercase()
                    .filter { it.isLetter() }
            if (text.contains(keyword)) {
                MessageLog.i(TAG, "[CAREER SETUP] Selected the ${settings.scenario} scenario.")
                ButtonNext.click(game.imageUtils, tries = 5)
                waitForScreen(LabelCareerStartTraineeSelectHeader)
                return
            }
            ButtonCareerStartArrowRight.click(game.imageUtils, tries = 3)
            game.wait(1.5)
        }
        throw CampaignBreakpointException("Could not find the ${settings.scenario} scenario on Scenario Select.")
    }

    /**
     * Reads the TP and looks for the TP Cost Halved event on Scenario Select. Stops the bot before the rest of the setup when TP cannot pay for the career.
     * A failed read carries on and leaves it to the game's restore prompt. The Career Setup Test spends no TP, so it only logs.
     *
     * @param bitmap The screenshot of Scenario Select.
     */
    private fun checkTp(bitmap: Bitmap) {
        val header = anchorOf(LabelCareerStartScenarioSelectHeader, bitmap)
        val (x, y, w) = anchoredRegion(game.imageUtils, header, SCENARIO_TP_BAR_ROW)
        val spread = game.imageUtils.relHeight(TP_BAR_ROW_SPREAD)
        val tp =
            if (x >= 0 && y - spread >= 0 && y + spread < bitmap.height && x + w <= bitmap.width) {
                val rows = (y - spread..y + spread).map { rowY -> IntArray(w).also { bitmap.getPixels(it, 0, w, x, rowY, w, 1) } }
                tpFromBar(rows, game.imageUtils.relWidth(TP_BAR_WIDTH))
            } else {
                null
            }
        // The event icon only decides whether to stop when TP is under the full cost, so look again there in case it was still fading in.
        val bShortOfFullCost = tp != null && tp < CAREER_TP_COST
        val bHalved = IconCareerStartTpCostHalved.check(game.imageUtils, sourceBitmap = bitmap) || (bShortOfFullCost && IconCareerStartTpCostHalved.check(game.imageUtils, tries = 3))
        val cost = if (bHalved) CAREER_TP_COST / 2 else CAREER_TP_COST
        val event = if (bHalved) " (TP Cost Halved event is on)" else ""
        MessageLog.i(TAG, "[CAREER SETUP] TP is ${tp ?: "unreadable"}. A career costs $cost TP$event.")
        if (tp != null && tp < cost && !bDryRun) {
            val used = tpRestoresUsed(game)
            if (!settings.autoRestoreTp) {
                throw CampaignBreakpointException("Out of TP to start the next career ($tp of $cost). Stopping bot...")
            }
            if (!shouldProceedPastLowTpCheck(settings.autoRestoreTp, used, settings.tpRestoreMaxPerSession)) {
                throw CampaignBreakpointException("Out of TP ($tp of $cost) and reached TP restore limit ($used/${settings.tpRestoreMaxPerSession} this session). Stopping bot...")
            }
            MessageLog.i(TAG, "[CAREER SETUP] TP is low ($tp of $cost). Continuing to restore TP when prompted ($used/${settings.tpRestoreMaxPerSession} used this session).")
        }
    }

    /** Picks the trainee on Trainee Select, or keeps the preselected one, then taps Next. */
    private fun handleTraineeSelect() {
        val current = readSelectedOutfit()
        selectedOutfit =
            if (settings.usePreselectedTrainee) {
                current ?: selectedOutfit
            } else {
                val wanted = wantedOutfit ?: throw CampaignBreakpointException("No trainee is set in Career Setup. Pick one or turn on \"Use Preselected Trainee\".")
                current?.takeIf { it.id == wanted.id } ?: findTrainee(wanted) ?: throw CampaignBreakpointException("Could not find ${wanted.label} on Trainee Select.")
            }
        MessageLog.i(TAG, "[CAREER SETUP] Trainee chosen: ${selectedOutfit?.label ?: "an outfit not in the catalog"}.")
        // The solver plans races from its own character preset, so a different trainee would race to the wrong objectives and aptitudes.
        CareerCatalog.solverMismatch(selectedOutfit, settings.solverCharacter)?.let {
            throw CampaignBreakpointException(
                "${selectedOutfit?.label} does not match the Smart Race Solver's character ($it). Set the solver's character on the Schedule page or turn the solver off.",
            )
        }
        ButtonNext.click(game.imageUtils, tries = 5)
        waitForScreen(LabelCareerStartLegacySelectHeader)
    }

    /**
     * Picks both legacy parents on the overview, or backs out of a picker the bot did not open.
     *
     * @param bitmap The current screenshot.
     */
    private fun handleLegacySelect(bitmap: Bitmap) {
        if (ButtonConfirm.check(game.imageUtils, sourceBitmap = bitmap)) {
            // A picker left open from before this setup started. Back out so the slots are filled in order.
            ButtonBack.click(game.imageUtils, sourceBitmap = bitmap)
            game.wait(1.5)
            return
        }
        if (!ButtonAutoSelect.check(game.imageUtils, sourceBitmap = bitmap)) {
            game.wait(1.0)
            return
        }
        if (!bLegacyDone) {
            bLegacyDone = true
            if (settings.legacyMode == "keep") {
                if (!keepLastParents(bitmap)) return
            } else {
                // Clear both slots first so neither picker shows the other slot's parent as taken. Reset is greyed out while both slots are empty.
                if (ButtonCareerStartLegacyReset.checkDisabled(game.imageUtils, bitmap) == false) {
                    ButtonCareerStartLegacyReset.click(game.imageUtils, sourceBitmap = bitmap)
                    game.wait(1.5)
                }
                val wanted = if (settings.legacyMode == "custom") settings.sparkWishList else smartWishList
                val picker = LegacyPicker(game, settings, wanted)
                for (slot in 1..2) pickParent(slot, picker)
                restoreLegacyFilters(picker)
            }
        }
        ButtonNext.click(game.imageUtils, tries = 5)
        waitForScreen(LabelCareerStartSupportFormationHeader)
    }

    /**
     * Sets the deck, opens the friend slot when it is empty, and taps Start Career! once a friend is borrowed.
     *
     * @param bitmap The current screenshot.
     */
    private fun handleSupportFormation(bitmap: Bitmap) {
        if (!bDeckDone) {
            selectDeck()
            bDeckDone = true
            return
        }
        val borrow = ButtonBorrowSupportCard.findImageWithBitmap(game.imageUtils, bitmap)
        if (borrow != null) {
            deckCounts = readDeckCounts(bitmap, borrow)
            borrowAt = borrow
            ButtonBorrowSupportCard.click(game.imageUtils, sourceBitmap = bitmap)
            game.wait(1.5)
            return
        }
        if (ButtonStartCareer.click(game.imageUtils, sourceBitmap = bitmap)) game.wait(1.5)
    }

    /** Claims a finished Independent Training from its dialog, or stops while it is still running. */
    private fun handleIndependentTraining() {
        if (!LabelCareerStartIndependentTrainingComplete.check(game.imageUtils)) {
            DialogIndependentTraining.close(game.imageUtils, tries = 3)
            throw CampaignBreakpointException("An Independent Training is still running. Start the bot again once it finishes.")
        }
        // Claiming completes that career, which cannot be undone, so a dry run stops here.
        if (bDryRun) throw CampaignBreakpointException("Career Setup Test: an Independent Training is finished and ready to claim. Stopping before claiming it.")
        MessageLog.i(TAG, "[CAREER SETUP] The Independent Training is complete. Claiming its results.")
        bClaimingIndependentTraining = true
        DialogIndependentTraining.ok(game.imageUtils, tries = 3)
        game.wait(3.0)
    }

    /**
     * Handles the dialogs owned by the setup and passes every other dialog to the task.
     *
     * @param dialog The dialog on screen.
     */
    private fun handleDialog(dialog: DialogInterface) {
        when (dialog.name) {
            DialogFinalConfirmation.name -> handleFinalConfirmation()

            DialogBorrowCard.name -> {
                if (borrowAt == null) bDeckDone = true
                val picker = FriendPicker(game, settings)
                if (!picker.pick(deckCounts)) throw CampaignBreakpointException("Could not borrow a friend support card.")
                restoreFriendFilter(picker)
            }

            DialogConfirmAutoSelect.name -> confirmAutoSelect()

            DialogIndependentTraining.name -> handleIndependentTraining()

            // Starting a career with too little TP asks to restore it, which shares its title and buttons with the RP prompt.
            DialogConfirmRestoreRP.name -> handleRestoreTpDialog()

            else -> {
                val result = game.task.handleDialogs(dialog)
                if (result is DialogHandlerResult.Unhandled) {
                    MessageLog.i(TAG, "[CAREER SETUP] Closing the \"${dialog.name}\" dialog.")
                    dialog.close(game.imageUtils)
                }
            }
        }
        game.wait(1.0)
    }

    /** Makes sure the Normal Career tab is active, then taps Start Career! and checks the career actually starts. */
    private fun handleFinalConfirmation() {
        if (ButtonCareerStartIndependentStart.check(game.imageUtils) && !ButtonStartCareer.check(game.imageUtils)) {
            MessageLog.i(TAG, "[CAREER SETUP] Switching Final Confirmation to the Normal Career tab.")
            tapAnchored(game, anchorOf(ButtonCancel, game.imageUtils.getSourceBitmap()), NORMAL_CAREER_TAB_DX, NORMAL_CAREER_TAB_DY)
            game.wait(1.0)
        }
        setEventBoost()
        if (bDryRun) {
            if (!ButtonStartCareer.check(game.imageUtils, tries = 5)) throw CampaignBreakpointException("Could not find Start Career! on Final Confirmation.")
            throw CampaignBreakpointException("Career Setup Test reached Final Confirmation on the Normal Career tab. Stopping before Start Career!.")
        }
        if (!ButtonStartCareer.click(game.imageUtils, tries = 5)) throw CampaignBreakpointException("Could not find Start Career! on Final Confirmation.")
        MessageLog.i(TAG, "[CAREER SETUP] Tapped Start Career!.")
        bStartTapped = true
        game.wait(3.0)
    }

    /**
     * Ticks Event Boost on Final Confirmation when enabled and the TP covers its doubled cost, and unticks it otherwise so the career can still start.
     * Nothing happens when no boost event runs, since the dialog then has no checkbox.
     */
    private fun setEventBoost() {
        val bitmap = game.imageUtils.getSourceBitmap()
        val checkbox = Checkbox.findImageWithBitmap(game.imageUtils, bitmap) ?: return
        val bTicked = Checkbox.isTicked(game.imageUtils, bitmap, checkbox)
        val bWanted: Boolean
        val reason: String
        if (!settings.useEventBoost) {
            bWanted = false
            reason = "disabled in settings"
        } else {
            val cancel = anchorOf(ButtonCancel, bitmap)
            val spend = ocrInt(bitmap, cancel, FINAL_CONFIRMATION_SPEND_LINE, "finalConfirmationSpend")
            val tp = ocrInt(bitmap, cancel, FINAL_CONFIRMATION_CURRENT_TP, "finalConfirmationTp")
            bWanted = wantsEventBoost(tp, spend, bTicked, bEnabled = true)
            reason = "TP ${tp ?: "unreadable"}, spend ${spend ?: "unreadable"}${if (bTicked) " while ticked" else ""}"
        }
        MessageLog.i(TAG, "[CAREER SETUP] Event Boost ${if (bWanted) "on" else "off"} ($reason).")
        if (bWanted != bTicked) {
            game.tap(checkbox.x, checkbox.y)
            game.wait(0.5)
        }
    }

    /** Accepts the Confirm Auto-Select dialog with "Include guests" unticked, since a guest the game picks may cost monies. */
    private fun confirmAutoSelect() {
        val bitmap = game.imageUtils.getSourceBitmap()
        val checkbox = Checkbox.findImageWithBitmap(game.imageUtils, bitmap)
        if (checkbox != null && Checkbox.isTicked(game.imageUtils, bitmap, checkbox)) {
            MessageLog.i(TAG, "[CAREER SETUP] Unticking \"Include guests\" so Auto-Select never pays for a borrow.")
            game.tap(checkbox.x, checkbox.y)
            game.wait(0.5)
        }
        DialogConfirmAutoSelect.ok(game.imageUtils)
    }

    /**
     * Summarizes what the setup will do, so a pick the user did not expect can be traced to its setting.
     *
     * @returns The plan, such as "keep the selected trainee, keep the last parents, ...".
     */
    private fun describePlan(): String {
        val trainee = if (settings.usePreselectedTrainee) "keep the selected trainee" else "pick ${wantedOutfit?.label ?: "no trainee set"}"
        val parents =
            when (settings.legacyMode) {
                "smart" -> "pick parents by the trainee's smart sparks"
                "custom" -> "pick parents by sparks (${settings.sparkWishList.joinToString(", ")})"
                else -> "keep the last parents (Smart pick for an empty slot)"
            }
        val deck = if (settings.deckNumber in 1..10) "use Deck ${settings.deckNumber}" else "keep the current deck"
        val friend = settings.supportCards[settings.friendCard]?.let { "borrow ${it.label}" } ?: "borrow a smart friend card"
        val tpRestore =
            if (!settings.autoRestoreTp) {
                "stop when out of TP"
            } else {
                val sources =
                    buildList {
                        if (settings.allowToughness30ForTpRestore) add("Toughness 30")
                        if (settings.allowStarFruitForTpRestore) add("Star Fruit")
                        if (settings.allowCaratsForTpRestore) add("Carats")
                    }.ifEmpty { listOf("none") }.joinToString(" -> ")
                "auto-restore TP ($sources, fill: ${settings.tpRestoreFillMode}, cap: ${settings.tpRestoreMaxPerSession}/session)"
            }
        return "$trainee, $parents, $deck, $friend, $tpRestore"
    }

    /**
     * Handles the "Restore TP?" prompt on career start using the Recover TP picker ladder
     * (Toughness 30 -> Star Fruit -> Carats, each gated by its setting and bounded by [CareerSetupSettings.tpRestoreMaxPerSession]).
     */
    private fun handleRestoreTpDialog() {
        bStartTapped = false
        val used = tpRestoresUsed(game)
        if (!settings.autoRestoreTp || bDryRun) {
            ButtonNo.click(game.imageUtils, tries = 3)
            throw CampaignBreakpointException("Out of TP to start the next career. Stopping bot...")
        }
        if (tpRestoreLimitReached(used, settings.tpRestoreMaxPerSession)) {
            MessageLog.w(TAG, "[CAREER SETUP] TP restore session cap reached ($used/${settings.tpRestoreMaxPerSession}). Declining.")
            ButtonNo.click(game.imageUtils, tries = 3)
            throw CampaignBreakpointException("Out of TP and reached TP restore limit ($used/${settings.tpRestoreMaxPerSession} this session). Stopping bot...")
        }
        val noLocation = ButtonNo.find(game.imageUtils).first
        if (!ButtonRestore.click(game.imageUtils, tries = 2)) {
            if (noLocation == null) {
                MessageLog.w(TAG, "[CAREER SETUP] Restore TP dialog buttons shifted before tapping Restore. Re-detecting...")
                return
            }
            tapAnchored(game, noLocation, TP_RESTORE_FROM_NO_DX, 0)
        }
        game.wait(1.5)

        val (item, rowLocation) = findAllowedTpRestoreRow()
        if (item == null || rowLocation == null) {
            closeRecoverTpPicker()
            val detail =
                if (!settings.allowCaratsForTpRestore) {
                    "No enabled TP restore item found (Carats are disabled)."
                } else {
                    "No usable TP restore row found in the Recover TP picker."
                }
            throw CampaignBreakpointException("$detail Stopping bot...")
        }

        if (item == TpRestoreItem.CARATS) {
            MessageLog.w(TAG, "[CAREER SETUP] Restoring TP with Carats (fill: ${settings.tpRestoreFillMode}; ${used + 1}/${settings.tpRestoreMaxPerSession} this session).")
        } else {
            MessageLog.i(TAG, "[CAREER SETUP] Restoring TP with ${item.label} (fill: ${settings.tpRestoreFillMode}; ${used + 1}/${settings.tpRestoreMaxPerSession} this session).")
        }

        tapAnchored(game, rowLocation, TP_USE_FROM_ROW_DX, TP_USE_FROM_ROW_DY)
        game.wait(1.2)

        if (!confirmTpQuantityPopup(item)) {
            MessageLog.w(TAG, "[CAREER SETUP] Recover TP quantity popup did not complete for ${item.label}. Will re-detect.")
            return
        }

        closeRecoverTpPicker()
        val count = recordTpRestore(game)
        MessageLog.i(TAG, "[CAREER SETUP] Restored TP with ${item.label} ($count/${settings.tpRestoreMaxPerSession} this session). Resuming career start.")
    }

    /**
     * Scans the Recover TP picker for allowed rungs by icon template (the game hides depleted rows, so row position is never assumed).
     * Waits briefly for the picker list to finish fading in.
     */
    private fun findAllowedTpRestoreRow(): Pair<TpRestoreItem?, Point?> {
        repeat(3) { attempt ->
            val bitmap = game.imageUtils.getSourceBitmap()
            val drinkLoc = if (settings.allowToughness30ForTpRestore) IconTpDrink.findImageWithBitmap(game.imageUtils, bitmap) else null
            val starFruitLoc = if (drinkLoc == null && settings.allowStarFruitForTpRestore) IconTpStarFruit.findImageWithBitmap(game.imageUtils, bitmap) else null
            val caratsLoc = if (drinkLoc == null && starFruitLoc == null && settings.allowCaratsForTpRestore) IconTpCarats.findImageWithBitmap(game.imageUtils, bitmap) else null
            when (
                val choice =
                    chooseTpRestoreRow(
                        hasToughness30 = drinkLoc != null,
                        allowToughness30 = settings.allowToughness30ForTpRestore,
                        hasStarFruit = starFruitLoc != null,
                        allowStarFruit = settings.allowStarFruitForTpRestore,
                        hasCarats = caratsLoc != null,
                        allowCarats = settings.allowCaratsForTpRestore,
                    )
            ) {
                is TpRestoreRowChoice.Use -> {
                    val loc =
                        when (choice.item) {
                            TpRestoreItem.TOUGHNESS_30 -> drinkLoc
                            TpRestoreItem.STAR_FRUIT -> starFruitLoc
                            TpRestoreItem.CARATS -> caratsLoc
                        }
                    return choice.item to loc
                }
                TpRestoreRowChoice.NoneAllowedOrAvailable -> {
                    // Only stop waiting early once the picker header itself is clearly visible and still has no allowed row.
                    if (attempt < 2 && !LabelRecoverTp.check(game.imageUtils, sourceBitmap = bitmap)) {
                        game.wait(0.8)
                    } else if (attempt == 0) {
                        game.wait(0.8)
                    } else {
                        return null to null
                    }
                }
            }
        }
        return null to null
    }

    /**
     * Drives the Recover TP quantity popup (either 1 use via `+`, or Max via [ButtonMax]), confirms with OK,
     * and retries once if [ButtonMax] remains visible (Carats popup renders slower and can drop the first tap).
     */
    private fun confirmTpQuantityPopup(item: TpRestoreItem): Boolean {
        val currentDialog = DialogUtils.getDialogOrNull(game.imageUtils, game.imageUtils.getSourceBitmap())
        if (currentDialog?.name == DialogPurchaseCarats.name) {
            throw CampaignBreakpointException("Out of Carats (${DialogPurchaseCarats.title} dialog shown). Stopping bot...")
        }
        val okLoc = ButtonOk.find(game.imageUtils, tries = 3).first
        if (okLoc == null) {
            MessageLog.w(TAG, "[CAREER SETUP] Quantity popup OK button not found after tapping Use on ${item.label}.")
            return false
        }
        val useMax = settings.tpRestoreFillMode == "max"
        if (useMax) {
            if (!ButtonMax.click(game.imageUtils)) {
                MessageLog.w(TAG, "[CAREER SETUP] Max button not found on Recover TP quantity popup; falling back to a single +30 use.")
                tapAnchored(game, okLoc, TP_PLUS_FROM_OK_DX, TP_PLUS_FROM_OK_DY)
            }
        } else {
            // The Recover TP quantity dialog opens at 0 selected, so one '+' tap selects exactly 1 use (+30 TP).
            tapAnchored(game, okLoc, TP_PLUS_FROM_OK_DX, TP_PLUS_FROM_OK_DY)
        }
        game.wait(0.6)
        ButtonOk.click(game.imageUtils, tries = 2)
        game.wait(1.2)
        if (ButtonMax.check(game.imageUtils)) {
            MessageLog.w(TAG, "[CAREER SETUP] Recover TP quantity popup still open after OK (${item.label}); retrying once.")
            game.wait(1.5)
            // For single mode, do not tap '+' again in case the first '+' landed and only OK was dropped.
            if (useMax) {
                ButtonMax.click(game.imageUtils)
                game.wait(0.6)
            }
            ButtonOk.click(game.imageUtils, tries = 2)
            game.wait(1.2)
            if (ButtonMax.check(game.imageUtils)) {
                MessageLog.w(TAG, "[CAREER SETUP] Recover TP quantity popup still open after retry (${item.label}); cancelling without counting.")
                ButtonCancel.click(game.imageUtils, tries = 2)
                game.wait(0.8)
                closeRecoverTpPicker()
                return false
            }
        }
        return true
    }

    /**
     * Handles a Recover TP quantity popup discovered on its own (e.g., resuming mid-flow).
     * Cancels when auto-restore is off, the cap is reached, or Carats are disabled (cannot tell which row opened it).
     */
    private fun handleRecoverTpQuantity() {
        val used = tpRestoresUsed(game)
        val cannotProceed =
            !settings.autoRestoreTp ||
                bDryRun ||
                !settings.allowCaratsForTpRestore ||
                tpRestoreLimitReached(used, settings.tpRestoreMaxPerSession)
        if (cannotProceed) {
            MessageLog.w(TAG, "[CAREER SETUP] Cancelling unexpected Recover TP quantity popup (autoRestore=${settings.autoRestoreTp}, allowCarats=${settings.allowCaratsForTpRestore}, used=$used/${settings.tpRestoreMaxPerSession}).")
            ButtonCancel.click(game.imageUtils, tries = 2)
            game.wait(0.8)
            closeRecoverTpPicker()
            return
        }
        if (confirmTpQuantityPopup(TpRestoreItem.CARATS)) {
            closeRecoverTpPicker()
            val count = recordTpRestore(game)
            MessageLog.i(TAG, "[CAREER SETUP] Finished Recover TP quantity popup ($count/${settings.tpRestoreMaxPerSession} this session).")
        }
    }

    /** Closes the Recover TP picker list using the wide list-dialog Close button (falling back to standard Close). */
    private fun closeRecoverTpPicker() {
        if (!ButtonCloseWide.click(game.imageUtils, tries = 2)) {
            ButtonClose.click(game.imageUtils, tries = 2)
        }
        game.wait(1.0)
    }

    /** Taps the story skip button once and lets its animation finish, moving it one step toward full speed. */
    private fun stepUpStorySkip() {
        MessageLog.i(TAG, "[CAREER SETUP] Raising the story skip speed.")
        ButtonCareerStartStorySkipOff.click(game.imageUtils) || ButtonCareerStartStorySkipOne.click(game.imageUtils)
        game.wait(1.0, skipWaitingForLoading = true)
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Helpers

    /**
     * Keeps the last legacy parents. An empty slot shows the plus button, for example once the guest borrows run out, and only that slot gets a
     * Smart pick while the other parent stays.
     *
     * @param bitmap The current screenshot.
     * @returns False if the game's Auto-Select was used instead, so Next waits for the next tick.
     */
    private fun keepLastParents(bitmap: Bitmap): Boolean {
        val emptySlots = emptyLegacySlots(ButtonSelectLegacy.findAll(game.imageUtils, sourceBitmap = bitmap).map { it.x }, game.imageUtils.displayWidth)
        if (emptySlots.isNotEmpty()) {
            MessageLog.i(TAG, "[CAREER SETUP] Legacy slot ${emptySlots.joinToString(" and ")} is empty, so it gets a Smart pick and the last parents otherwise stay.")
            // The kept parent may already be the guest borrow, so a single empty slot skips the Guests tab.
            val picker = LegacyPicker(game, settings, smartWishList)
            for (slot in emptySlots) pickParent(slot, picker, skipGuests = emptySlots.size == 1)
            restoreLegacyFilters(picker)
        } else if (ButtonNext.checkDisabled(game.imageUtils, bitmap) == true) {
            MessageLog.i(TAG, "[CAREER SETUP] Next is disabled but no legacy slot looks empty. Using the game's Auto-Select.")
            ButtonAutoSelect.click(game.imageUtils, sourceBitmap = bitmap)
            game.wait(1.5)
            return false
        } else {
            MessageLog.i(TAG, "[CAREER SETUP] Keeping the last legacy parents.")
        }
        return true
    }

    /**
     * Waits for the next screen by something only it shows, then lets it settle. A screen that never shows up is left to the next tick.
     *
     * @param landmark The component that shows the screen is there.
     * @param timeoutSec How long to wait before giving up.
     * @returns True if the screen showed up.
     */
    private fun waitForScreen(landmark: ComponentInterface, timeoutSec: Double = 5.0): Boolean {
        val bShown = game.waitForAny(landmark, timeoutSec = timeoutSec, bHandleDialogs = false) != null
        game.wait(SCREEN_SETTLE_S)
        return bShown
    }

    /**
     * Opens a Legacy slot and picks its parent.
     *
     * @param slot 1 for the left slot, 2 for the right one.
     * @param picker The picker that serves both slots of this setup.
     * @param skipGuests True to skip the Guests tab, since the parent kept in the other slot may be the guest borrow.
     * @throws CampaignBreakpointException When no parent could be picked.
     */
    private fun pickParent(slot: Int, picker: LegacyPicker, skipGuests: Boolean = false) {
        MessageLog.i(TAG, "[CAREER SETUP] Picking legacy parent $slot.")
        // An empty slot shows a large plus button. Tapping the "Select a Legacy" text beside it does nothing.
        val plus =
            ButtonSelectLegacy.findAll(game.imageUtils).firstOrNull { legacySlotOf(it.x, game.imageUtils.displayWidth) == slot }
                ?: throw CampaignBreakpointException("Legacy $slot has no plus button to open its picker.")
        game.tap(plus.x, plus.y)
        if (!waitForScreen(ButtonConfirm, timeoutSec = 10.0)) throw CampaignBreakpointException("The Legacy $slot picker did not open.")
        if (!picker.pick(skipGuests)) throw CampaignBreakpointException("Could not pick legacy parent $slot.")
        if (!waitForScreen(ButtonAutoSelect, timeoutSec = 10.0)) throw CampaignBreakpointException("Legacy Select did not return after picking parent $slot.")
    }

    /**
     * Puts the Legacy picker's own filters back when the user asked for that. A filled slot opens the picker again, and leaving it with Back keeps the parent.
     *
     * @param picker The picker that chose this setup's parents.
     */
    private fun restoreLegacyFilters(picker: LegacyPicker) {
        if (!settings.restoreListFilters || !picker.bFiltersChanged) return
        MessageLog.i(TAG, "[CAREER SETUP] Restoring your Legacy filters.")
        val autoSelect = ButtonAutoSelect.findImageWithBitmap(game.imageUtils, game.imageUtils.getSourceBitmap())
        autoSelect?.let { tapAnchored(game, it, LEGACY_CHANGE_DX, LEGACY_CHANGE_DY) }
        if (autoSelect == null || !waitForScreen(ButtonConfirm)) {
            MessageLog.w(TAG, "[CAREER SETUP] The Legacy picker did not open again, so its filters stay as the bot set them.")
            return
        }
        picker.restoreFilters()
        ButtonBack.click(game.imageUtils, tries = 5)
        waitForScreen(ButtonAutoSelect)
    }

    /**
     * Puts the Borrow Card list's own filter back when the user asked for that. The filled friend slot opens the list again, and Close keeps the card.
     *
     * @param picker The picker that borrowed the card.
     */
    private fun restoreFriendFilter(picker: FriendPicker) {
        if (!settings.restoreListFilters || !picker.bFilterChanged) return
        MessageLog.i(TAG, "[CAREER SETUP] Restoring your Borrow Card filter.")
        val slot = borrowAt
        slot?.let { game.tap(it.x, it.y) }
        if (slot == null || !waitForScreen(ButtonCareerStartFriendRefresh)) {
            MessageLog.w(TAG, "[CAREER SETUP] The Borrow Card list did not open again, so its filter stays as the bot set it.")
            return
        }
        picker.restoreFilter()
        DialogBorrowCard.close(game.imageUtils, tries = 5)
        game.wait(1.0)
    }

    /**
     * Reads which outfit is selected at the top of Trainee Select.
     *
     * @param knownName The trainee's name when it was already read, so only the outfit line is read.
     * @returns The outfit, or null if the text matched no outfit in the catalog.
     */
    private fun readSelectedOutfit(knownName: String? = null): TraineeCard? {
        val bitmap = game.imageUtils.getSourceBitmap()
        val name = knownName ?: readTraineeLine(bitmap, TRAINEE_NAME_LINE, "traineeName")
        val title = readTraineeLine(bitmap, TRAINEE_OUTFIT_LINE, "traineeOutfit")
        return CareerCatalog.match(title, name, settings.traineeCards.values).also { MessageLog.d(TAG, "[DEBUG] readSelectedOutfit:: \"$title $name\" -> ${it?.id}") }
    }

    /**
     * Reads one line of the selected trainee's panel at the top of Trainee Select.
     *
     * @param bitmap The current screenshot.
     * @param line The line as dx, dy, width and height from the header, measured at 1080x1920.
     * @param debugName Name for debug images.
     * @returns The text read.
     */
    private fun readTraineeLine(bitmap: Bitmap, line: IntArray, debugName: String): String {
        val header = traineeHeader ?: anchorOf(LabelCareerStartTraineeSelectHeader, bitmap).also { traineeHeader = it }
        // The trainee panel is centered on screen while the header is pinned to the top, so on a tall screen the lines sit farther below it.
        return ocr(bitmap, header, ScreenLayout.region(line, Anchor.CENTER, relativeTo = Anchor.TOP), debugName)
    }

    /**
     * Finds the wanted outfit on Trainee Select. The grid is sorted by Name from whichever end is nearer the trainee and starts at its top, so the
     * search only walks down. A page is passed after reading its last card alone, until that card reaches the wanted name and the page is searched.
     *
     * @param wanted The outfit to select.
     * @returns The wanted outfit once it is selected, or null if it is not owned.
     */
    private fun findTrainee(wanted: TraineeCard): TraineeCard? {
        val descending = CareerCatalog.searchDescending(wanted.name, traineeNames)
        val next = sortTraineesByName(descending)
        // Like the Legacy grid, the scrollbar is painted over the cards and is not a handle.
        val list = ScrollList.create(game, bThumbIsHandle = false) ?: return null
        list.readBottom = game.imageUtils.relY(next.y, TRAINEE_GRID_READ_BOTTOM_DY)
        MessageLog.i(TAG, "[CAREER SETUP] Searching the Name-sorted trainee list ${if (descending) "descending" else "ascending"} for ${wanted.label}.")
        val order = { name: String -> CareerCatalog.listOrder(name, wanted.name, descending) }
        // Each page scrolls by nearly the whole window that cards are read from, so each page shows mostly new rows.
        val labelTop = list.listBoundingBox.y + game.imageUtils.relHeight(TRAINEE_LABEL_MIN_DY)
        val slack = game.imageUtils.relHeight(TRAINEE_PAGE_SLACK)
        val pageTravel = list.readRegion[1] + list.readRegion[3] - labelTop - slack

        // Kept apart from the list's flag, since a walk-back swipe is short on purpose and would set it.
        var bAtEnd = false
        repeat(MAX_TRAINEE_PAGES) {
            val cards = visibleTraineeCards(list, labelTop)
            if (cards.isNotEmpty()) {
                val lastName = selectTraineeName(cards.last())
                MessageLog.i(TAG, "[CAREER SETUP] Trainee page ends at ${lastName ?: "an unreadable trainee"}.")
                // The last card is still selected, so its outfit is read straight away when it carries the wanted name.
                if (lastName == wanted.name && readSelectedOutfit(lastName)?.id == wanted.id) return wanted
                // An unreadable last card cannot rule the page out, so the page is searched.
                if (lastName == null || order(lastName) >= 0) {
                    searchTraineePage(cards.dropLast(1), wanted, order)?.let { return if (it) wanted else null }
                    // Past the wanted name without finding the outfit, so it is not owned. Other outfits of the trainee can carry on to the next page.
                    if (lastName != null && order(lastName) > 0) return null
                }
            }
            val offset = list.contentY(0)
            if (bAtEnd || !list.scrollDownTracked(pageTravel)) return null
            bAtEnd = list.bHitEnd
            // A swipe that flings past the whole window could carry a row over it unread, so the extra is walked back.
            val overshoot = list.contentY(0) - offset - pageTravel
            MessageLog.d(TAG, "[DEBUG] findTrainee:: Scrolled ${pageTravel + overshoot}px of $pageTravel.")
            if (overshoot > slack) list.scrollUpTracked(overshoot)
        }
        return null
    }

    /**
     * Sorts the trainee grid by Name in the given direction and leaves it at its top, opening Display Settings only when the sort is not already Name.
     *
     * @param descending True for Z to A.
     * @returns The Next button's center, which the grid's sort bar is measured from.
     * @throws CampaignBreakpointException When Display Settings does not open.
     */
    private fun sortTraineesByName(descending: Boolean): Point {
        val bitmap = game.imageUtils.getSourceBitmap()
        val next = anchorOf(ButtonNext, bitmap)
        if (!ocr(bitmap, next, TRAINEE_SORT_PILL, "traineeSort").contains("Name", ignoreCase = true)) {
            MessageLog.i(TAG, "[CAREER SETUP] Sorting the trainee list by Name.")
            tapCenter(next, TRAINEE_SORT_PILL)
            game.wait(1.5)
            val dialogBitmap = game.imageUtils.getSourceBitmap()
            if (DialogUtils.getDialogOrNull(game.imageUtils, dialogBitmap)?.name != DialogDisplaySettings.name) throw CampaignBreakpointException("Display Settings did not open on Trainee Select.")
            val ok = anchorOf(ButtonOk, dialogBitmap)
            tapAnchored(game, ok, DISPLAY_SORT_TAB_DX, DISPLAY_SORT_TAB_DY)
            game.wait(0.5)
            tapAnchored(game, ok, DISPLAY_SORT_NAME_DX, DISPLAY_SORT_NAME_DY)
            game.wait(0.5)
            DialogDisplaySettings.ok(game.imageUtils, tries = 5)
            game.wait(1.5)
        }
        val isDescending = ocr(game.imageUtils.getSourceBitmap(), next, TRAINEE_ORDER_TOGGLE, "traineeOrder").contains("Desc", ignoreCase = true)
        // The game reopens the grid at the last selected trainee, and flipping the order is what takes it back to the top. A right order is flipped twice.
        repeat(if (isDescending != descending) 1 else 2) {
            tapCenter(next, TRAINEE_ORDER_TOGGLE)
            game.wait(1.5)
        }
        return next
    }

    /**
     * Searches the cards of a page for the wanted outfit. The cards are in list order, so the first card at the wanted name is found by halving the
     * page, and the outfits from there on are checked one by one.
     *
     * @param cards The page's cards in reading order, without the last card that was already read.
     * @param wanted The outfit to select.
     * @param order Compares a name with the wanted one in the list's order.
     * @returns True once the wanted outfit is selected, false when a card past the wanted name shows it is not owned, or null if neither is known yet.
     */
    private fun searchTraineePage(cards: List<Point>, wanted: TraineeCard, order: (String) -> Int): Boolean? {
        val names = HashMap<Int, String?>()
        // Taps a card the first time it is asked about and reports whether it is the wanted outfit. Later asks reuse the name read.
        val isWanted = { i: Int ->
            if (i in names) {
                false
            } else {
                selectTraineeName(cards[i]).also { names[i] = it } == wanted.name && readSelectedOutfit(wanted.name)?.id == wanted.id
            }
        }

        var lo = 0
        var hi = cards.size
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (isWanted(mid)) return true
            // An unreadable card cannot tell which half to keep, so the walk below takes over from the lower bound.
            val name = names[mid] ?: break
            if (order(name) < 0) lo = mid + 1 else hi = mid
        }
        for (i in lo until cards.size) {
            if (isWanted(i)) return true
            val name = names[i] ?: continue
            if (order(name) > 0) return false
        }
        return null
    }

    /**
     * Finds the trainee cards that can be tapped inside the readable part of the grid.
     *
     * @param list The trainee grid.
     * @param labelTop The highest a card's label may sit for its tap to land inside the grid.
     * @returns Each card's "Potential Lvl" label center, in reading order.
     */
    private fun visibleTraineeCards(list: ScrollList, labelTop: Int): List<Point> {
        return LabelCareerStartPotentialLvl.findAll(game.imageUtils, region = list.readRegion, sourceBitmap = game.imageUtils.getSourceBitmap())
            .filter { it.y.toInt() >= labelTop }
            .sortedWith(compareBy({ it.y.toInt() / game.imageUtils.relHeight(40) }, { it.x }))
    }

    /**
     * Taps a trainee card and reads the name of the trainee now selected. The outfit line is left unread, since only a matching name needs it.
     *
     * @param label The card's "Potential Lvl" label center.
     * @returns The catalog name read, or null if it matched none.
     */
    private fun selectTraineeName(label: Point): String? {
        game.tap(label.x, label.y + game.imageUtils.relHeight(TRAINEE_TAP_DY))
        game.wait(0.8)
        val ocrName = readTraineeLine(game.imageUtils.getSourceBitmap(), TRAINEE_NAME_LINE, "traineeName")
        return CareerCatalog.matchName(ocrName, traineeNames).also { MessageLog.d(TAG, "[DEBUG] selectTraineeName:: \"$ocrName\" -> $it") }
    }

    /**
     * Taps the middle of a region measured at 1080x1920 from a template.
     *
     * @param anchor The template's center on screen.
     * @param offsets The region as dx, dy, width and height from the anchor.
     */
    private fun tapCenter(anchor: Point, offsets: IntArray) = tapAnchored(game, anchor, offsets[0] + offsets[2] / 2, offsets[1] + offsets[3] / 2)

    /**
     * Finds the template that a screen's positions are measured from.
     *
     * @param component The template.
     * @param bitmap The screenshot to search.
     * @returns The template's center.
     * @throws CampaignBreakpointException When the template is not on screen, since nothing on that screen can then be located.
     */
    private fun anchorOf(component: ComponentInterface, bitmap: Bitmap): Point =
        component.findImageWithBitmap(game.imageUtils, bitmap) ?: throw CampaignBreakpointException("Could not find the ${component.template.path} template to locate the rest of the screen from.")

    /**
     * Reads the "xN" count under each card type icon on Support Formation.
     *
     * @param bitmap The current screenshot.
     * @param borrow The Borrow button's center, which the counts are measured from.
     * @returns The count of each type the deck holds. Types with no count shown are left out.
     */
    private fun readDeckCounts(bitmap: Bitmap, borrow: Point): Map<String, Int> =
        DECK_TYPE_COLUMNS.mapNotNull { (type, dx) ->
            val text = ocr(bitmap, borrow, intArrayOf(dx - DECK_COUNT_W / 2, DECK_COUNT_DY, DECK_COUNT_W, DECK_COUNT_H), "deckCount$type")
            // Read the digit next to the "x" rather than every digit, in case the icon edge reads as a number.
            Regex("""[xX]\s*(\d)""").find(text)?.groupValues?.get(1)?.toInt()?.let { type to it }
        }.toMap()

    /** Taps the deck arrows until the "Deck N" title shows the chosen deck. */
    private fun selectDeck() {
        val target = settings.deckNumber
        if (target !in 1..10) return
        val header = anchorOf(LabelCareerStartSupportFormationHeader, game.imageUtils.getSourceBitmap())
        repeat(MAX_CAROUSEL_TAPS) {
            val current = ocrInt(game.imageUtils.getSourceBitmap(), header, ScreenLayout.region(DECK_TITLE, Anchor.CENTER, relativeTo = Anchor.TOP), "deckTitle")
            if (current == target) {
                MessageLog.i(TAG, "[CAREER SETUP] Using Deck $target.")
                return
            }
            // The carousel wraps from Deck 10 back to Deck 1, so go the short way around.
            val forward = current == null || (target - current + 10) % 10 <= 5
            (if (forward) ButtonCareerStartDeckArrowRight else ButtonCareerStartDeckArrowLeft).click(game.imageUtils, tries = 3)
            game.wait(1.0)
        }
        throw CampaignBreakpointException("Could not switch to Deck $target on Support Formation.")
    }

    /**
     * OCRs a region measured at 1080x1920 from a template.
     *
     * @param bitmap The screenshot.
     * @param anchor The template's center on screen.
     * @param offsets The region as dx, dy, width and height from the anchor.
     * @param debugName Name for debug images.
     * @returns The text read.
     */
    private fun ocr(bitmap: Bitmap, anchor: Point, offsets: IntArray, debugName: String): String = ocrAnchored(game.imageUtils, bitmap, anchor, offsets, debugName)

    /**
     * OCRs a region measured at 1080x1920 from a template and reads the first number in it.
     *
     * @param bitmap The screenshot.
     * @param anchor The template's center on screen.
     * @param offsets The region as dx, dy, width and height from the anchor.
     * @param debugName Name for debug images.
     * @returns The first number read, or null when there is none. A number with a leading zero, such as "00", is a misread and also gives null.
     */
    private fun ocrInt(bitmap: Bitmap, anchor: Point, offsets: IntArray, debugName: String): Int? {
        val digits = FIRST_NUMBER.find(ocr(bitmap, anchor, offsets, debugName))?.value ?: return null
        // No count on these screens is shown with a leading zero. ML Kit can read a crop upside down, which turns "100" into "00L".
        if (digits.length > 1 && digits.startsWith('0')) return null
        return digits.toIntOrNull()
    }
}
