package com.steve1316.uma_android_automation.bot.career_setup

import android.graphics.Bitmap
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.components.ButtonOk
import com.steve1316.uma_android_automation.components.Checkbox
import com.steve1316.uma_android_automation.components.DialogDisplaySettings
import com.steve1316.uma_android_automation.components.DialogUtils
import org.opencv.core.Point

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Display Settings geometry, measured at 1080x1920 from the dialog's OK button

/** The Filter tab. */
private const val FILTER_TAB_DX = 4
private const val FILTER_TAB_DY = -1569

/** The three checkbox columns on the Filter tab. */
private const val LEFT_DX = -670
private const val MIDDLE_DX = -332
private const val RIGHT_DX = 7

/** The area around a checkbox's center to look for it in. The rows are 114px apart, so it never takes in a neighbor. */
private val CHECKBOX_AREA = intArrayOf(-45, -45, 90, 90)

/** A spot on the "Filters: ON / OFF" pill beside its text, measured from the sort button, and the color it has in each state. */
private const val STATE_PILL_DX = -160
private const val STATE_PILL_DY = -2
private val STATE_ON_COLOR = intArrayOf(126, 201, 58)
private val STATE_OFF_COLOR = intArrayOf(113, 109, 126)
private const val STATE_COLOR_TOLERANCE = 20

/** How many times the checkboxes are tapped into place before giving up. */
private const val MAX_TICK_PASSES = 2

/** A checkbox on the Filter tab of the Display Settings dialog. */
data class FilterBox(
    /** The x offset of its center from the OK button. */
    val dx: Int,
    /** The y offset of its center from the OK button. */
    val dy: Int,
)

/** What happened when a list filter was set. */
enum class FilterResult {
    /** The list was filtered that way already, so nothing on screen changed. */
    UNCHANGED,

    /** The list is now filtered as asked. */
    SET,

    /** No card in the list matches. The game does not accept such a filter, so the list keeps the one it had. */
    NO_MATCH,

    /** The filter could not be set, so the list stays as it was. */
    FAILED,
}

/** The Aptitude Sparks checkboxes on the Legacy picker's filter, keyed by spark label. */
val APTITUDE_SPARK_BOXES: Map<String, FilterBox> =
    mapOf(
        "TURF" to FilterBox(LEFT_DX, -738),
        "DIRT" to FilterBox(MIDDLE_DX, -738),
        "SPRNT" to FilterBox(RIGHT_DX, -738),
        "MILE" to FilterBox(LEFT_DX, -623),
        "MED" to FilterBox(MIDDLE_DX, -623),
        "LONG" to FilterBox(RIGHT_DX, -623),
        "FRONT" to FilterBox(LEFT_DX, -509),
        "PACE" to FilterBox(MIDDLE_DX, -509),
        "LATE" to FilterBox(RIGHT_DX, -509),
        "END" to FilterBox(LEFT_DX, -396),
    )

/** The Rarity and Specialty checkboxes on the Borrow Card list's filter, keyed by card rarity and card type. The game calls the Friend type "Pal". */
val SUPPORT_CARD_BOXES: Map<String, FilterBox> =
    mapOf(
        "R" to FilterBox(LEFT_DX, -1358),
        "SR" to FilterBox(MIDDLE_DX, -1358),
        "SSR" to FilterBox(RIGHT_DX, -1358),
        "Speed" to FilterBox(LEFT_DX, -1147),
        "Stamina" to FilterBox(MIDDLE_DX, -1147),
        "Power" to FilterBox(RIGHT_DX, -1147),
        "Guts" to FilterBox(LEFT_DX, -1033),
        "Wit" to FilterBox(MIDDLE_DX, -1033),
        "Friend" to FilterBox(RIGHT_DX, -1033),
        "Group" to FilterBox(LEFT_DX, -919),
    )

/**
 * Sets the game's own filter for one list on its Display Settings dialog, so a long list only holds the cards worth reading. It remembers how the list
 * was filtered before, so that can be put back.
 *
 * @property game Reference to the bot's [Game] instance.
 * @property boxes The group of checkboxes to filter by, keyed by name. Checkboxes outside the group keep the user's choice.
 */
class DisplayFilter(private val game: Game, private val boxes: Map<String, FilterBox>) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]DisplayFilter"
    }

    /** The names the list is filtered to, or null while that is unknown. */
    private var current: Set<String>? = null

    /** The names the list was filtered to before the bot touched it, or null until they were read. */
    private var original: Set<String>? = null

    /** True while the list is filtered differently than the bot found it. */
    val bChanged: Boolean get() = original != null && original != current

    /**
     * Ticks exactly the wanted checkboxes of the group and unticks the rest of it, so a filter left over from another trainee never hides the right cards.
     * The dialog stays closed when the list is filtered that way already. Nothing is applied when a checkbox cannot be read or does not take its tap.
     *
     * @param sortPill The center of the list's sort button, which opens Display Settings.
     * @param wanted The names to tick. An empty set turns the group's filter off.
     * @returns How it went.
     */
    fun set(sortPill: Point, wanted: Set<String>): FilterResult {
        if (isSetAlready(sortPill, wanted)) return FilterResult.UNCHANGED
        current = null
        game.tap(sortPill.x, sortPill.y)
        val ok = waitForDialog()
        if (ok == null) {
            MessageLog.w(TAG, "[CAREER SETUP] Display Settings did not open, so the list stays as it is.")
            return FilterResult.FAILED
        }
        tapAnchored(game, ok, FILTER_TAB_DX, FILTER_TAB_DY)
        game.wait(0.4)

        repeat(MAX_TICK_PASSES + 1) { pass ->
            val bitmap = game.imageUtils.getSourceBitmap()
            val ticked = readTicked(bitmap, ok) ?: return cancel("a filter checkbox could not be read")
            // Only OK applies the taps below, so the list counts as filtered the way it was found until then.
            if (current == null) current = ticked
            if (original == null) original = ticked
            val wrong = boxes.filterKeys { (it in ticked) != (it in wanted) }
            if (wrong.isEmpty()) {
                val kinds = if (wanted.isEmpty()) "every card" else wanted.joinToString(", ")
                if (ButtonOk.checkDisabled(game.imageUtils, bitmap) == true) {
                    MessageLog.i(TAG, "[CAREER SETUP] No card in the list matches the filter $kinds.")
                    close()
                    return FilterResult.NO_MATCH
                }
                MessageLog.i(TAG, "[CAREER SETUP] Filtering the list to $kinds.")
                if (!DialogDisplaySettings.ok(game.imageUtils, tries = 5)) return cancel("OK could not be tapped")
                game.wait(0.8)
                current = wanted
                return FilterResult.SET
            }
            if (pass < MAX_TICK_PASSES) {
                wrong.values.forEach { tapAnchored(game, ok, it.dx, it.dy) }
                game.wait(0.3)
            }
        }
        return cancel("a filter checkbox did not change")
    }

    /**
     * Puts the filter back the way it was before the bot touched it. Nothing happens when it was never changed.
     *
     * @param sortPill The center of the list's sort button.
     */
    fun restore(sortPill: Point) {
        if (bChanged) original?.let { set(sortPill, it) }
    }

    /**
     * Checks if the list is filtered as wanted without opening the dialog. The game turns a filter off by itself when a refreshed list has no match, so the
     * "Filters: ON / OFF" pill has to agree with what was set last.
     *
     * @param sortPill The center of the list's sort button, which the pill is measured from.
     * @param wanted The names that should be ticked.
     * @returns True when there is nothing to change.
     */
    private fun isSetAlready(sortPill: Point, wanted: Set<String>): Boolean {
        if (wanted.isNotEmpty()) return current == wanted && isPillColor(sortPill, STATE_ON_COLOR)
        // The pill is also on for checkboxes outside the group, so only an off pill proves that nothing is ticked.
        if (current?.isEmpty() == true) return true
        if (!isPillColor(sortPill, STATE_OFF_COLOR)) return false
        current = wanted
        if (original == null) original = wanted
        return true
    }

    /**
     * Compares the color of the "Filters: ON / OFF" pill.
     *
     * @param sortPill The center of the list's sort button, which the pill is measured from.
     * @param color The color to look for.
     * @returns True when the pill has that color.
     */
    private fun isPillColor(sortPill: Point, color: IntArray): Boolean =
        game.imageUtils.checkColorAtCoordinates(
            game.imageUtils.relX(sortPill.x, STATE_PILL_DX),
            game.imageUtils.relY(sortPill.y, STATE_PILL_DY),
            color,
            tolerance = STATE_COLOR_TOLERANCE,
        )

    /**
     * Waits for Display Settings to finish opening.
     *
     * @returns The OK button's center once it holds still, or null if the dialog did not open.
     */
    private fun waitForDialog(): Point? {
        game.waitForAny(ButtonOk, timeoutSec = 5.0, bHandleDialogs = false) ?: return null
        // The dialog grows as it opens, so OK is found again after it has settled.
        game.wait(0.3)
        val bitmap = game.imageUtils.getSourceBitmap()
        if (DialogUtils.getDialogOrNull(game.imageUtils, bitmap)?.name != DialogDisplaySettings.name) return null
        return ButtonOk.findImageWithBitmap(game.imageUtils, bitmap)
    }

    /**
     * Reads which checkboxes of the group are ticked.
     *
     * @param bitmap The screenshot of the Filter tab.
     * @param ok The OK button's center.
     * @returns The ticked names, or null if any checkbox is not where it should be.
     */
    private fun readTicked(bitmap: Bitmap, ok: Point): Set<String>? {
        val ticked = mutableSetOf<String>()
        for ((name, box) in boxes) {
            val center = Point(game.imageUtils.relX(ok.x, box.dx).toDouble(), game.imageUtils.relY(ok.y, box.dy).toDouble())
            val found = Checkbox.findImageWithBitmap(game.imageUtils, bitmap, region = anchoredRegion(game.imageUtils, center, CHECKBOX_AREA))
            if (found == null) {
                MessageLog.w(TAG, "[CAREER SETUP] No checkbox for $name at (${center.x.toInt()}, ${center.y.toInt()}).")
                return null
            }
            if (Checkbox.isTicked(game.imageUtils, bitmap, found)) ticked.add(name)
        }
        return ticked
    }

    /**
     * Closes Display Settings without applying anything.
     *
     * @param reason Why the filter was given up on, for the log.
     * @returns Always [FilterResult.FAILED], so a caller can return it directly.
     */
    private fun cancel(reason: String): FilterResult {
        MessageLog.w(TAG, "[CAREER SETUP] The list filter was not set because $reason.")
        close()
        return FilterResult.FAILED
    }

    /** Closes Display Settings with Cancel. */
    private fun close() {
        DialogDisplaySettings.close(game.imageUtils)
        game.wait(0.8)
    }
}
