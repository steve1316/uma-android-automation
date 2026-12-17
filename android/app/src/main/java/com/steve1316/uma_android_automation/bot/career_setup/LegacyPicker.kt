package com.steve1316.uma_android_automation.bot.career_setup

import android.graphics.Bitmap
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.CampaignBreakpointException
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.components.ButtonConfirm
import com.steve1316.uma_android_automation.components.ButtonOk
import com.steve1316.uma_android_automation.components.IconCareerStartAffinityCircle
import com.steve1316.uma_android_automation.components.IconCareerStartAffinityDoubleCircle
import com.steve1316.uma_android_automation.components.IconCareerStartAffinityNone
import com.steve1316.uma_android_automation.components.IconCareerStartAffinityTriangle
import com.steve1316.uma_android_automation.components.LabelCareerStartLegacy1Tag
import com.steve1316.uma_android_automation.components.LabelCareerStartLegacyDuplicate
import com.steve1316.uma_android_automation.components.LabelCareerStartLegacyFreeBorrow
import com.steve1316.uma_android_automation.types.BoundingBox
import com.steve1316.uma_android_automation.utils.ScrollList
import org.opencv.core.Point

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Picker geometry, measured at 1080x1920. The grid and tabs are offsets from the picker's Confirm button.

/** The picker's grid frame, including the Filters / Sparks pill bar pinned over its bottom. */
private val GRID = intArrayOf(-521, -580, 1052, 502)

/** The bottom of the part of the grid above the pill bar, where cards can be read. */
private const val READ_BOTTOM_DY = -156

/** Centers of the Veteran Umamusume and Guests tabs. */
private const val TAB_DY = -629
private const val VETERAN_TAB_DX = -253
private const val GUESTS_TAB_DX = 260

/** Center of the sort button on the pill bar, which opens Display Settings. */
private const val SORT_PILL_DX = 200
private const val SORT_PILL_DY = -126

/** Offsets from a card's blue badge to the middle of its portrait. */
private const val PORTRAIT_DX = 95
private const val PORTRAIT_DY = -70

/** A card's "Duplicate" or "Legacy 1" tag starts 172px above its badge row. The window starts a little higher and covers the tag. */
private const val CARD_TOP_DY = -180
private const val TAG_REGION_H = 50

/** How many cards to tap for their affinity. */
private const val SHORTLIST_SIZE = 3

/** How much of the readable grid one scroll moves. A badge row still lands fully inside it on one of the two pages. */
private const val PAGE_SHARE = 0.7

/** Scroll pages allowed per tab, as a guard against a list that never reports its bottom. */
private const val MAX_PAGES = 40

/**
 * Picks the legacy parents on the Legacy Select picker by scoring each card's sparks, then reading the affinity of the best few.
 *
 * The game's own filter cuts the grid down to the wanted pink sparks first, since scrolling through every card is the slowest part of a setup.
 * One picker serves both slots of a setup, so it remembers how each tab is filtered.
 *
 * @property game Reference to the bot's [Game] instance.
 * @property settings The Career Setup settings.
 * @property wishList The sparks to score parents against, most wanted first.
 */
class LegacyPicker(private val game: Game, private val settings: CareerSetupSettings, private val wishList: List<String>) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]LegacyPicker"
    }

    /** A card found during the scan and where to find it again. */
    private class Seen(
        /** True if the card is on the Guests tab. */
        val isGuest: Boolean,
        /** Where its badge row sits in the grid's content. */
        val contentY: Int,
        /** Left edge of its blue badge. */
        val badgeX: Int,
        /** The sparks read off it. */
        val sparks: List<Spark>,
        /** True once its "Duplicate" or "Legacy 1" tag was seen. The tag can be cut off while the sparks are read, so it may only show up later. */
        var isTaken: Boolean = false,
    )

    /** The wanted sparks the game can filter the grid by. */
    private val wantedPinks: Set<String> = wishList.map { SparkScoring.normalize(it) }.filter { it in APTITUDE_SPARK_BOXES }.toSet()

    /** Each tab's own pink spark filter, keyed by true for Guests. */
    private val filters: Map<Boolean, DisplayFilter> = listOf(false, true).associateWith { DisplayFilter(game, APTITUDE_SPARK_BOXES) }

    /** True while a tab is filtered differently than the picker found it. */
    val bFiltersChanged: Boolean get() = filters.values.any { it.bChanged }

    private val reader = SparkReader(game.imageUtils)

    /** The picker's Confirm button, which the grid and tabs are measured from. Found once the picker is open. */
    private val confirmAt: Point by lazy {
        ButtonConfirm.findImageWithBitmap(game.imageUtils, game.imageUtils.getSourceBitmap()) ?: throw CampaignBreakpointException("Could not find Confirm on the Legacy picker.")
    }

    /** The sort button on the pill bar. */
    private val sortPill: Point by lazy { Point(game.imageUtils.relX(confirmAt.x, SORT_PILL_DX).toDouble(), game.imageUtils.relY(confirmAt.y, SORT_PILL_DY).toDouble()) }

    /** The open tab, true for Guests, or null before the first tap. */
    private var guestTabOpen: Boolean? = null

    /** The open tab's grid, tracking how far it has scrolled. */
    private var scroll: ScrollList? = null

    /** The card tapped last, which the picker still has selected. */
    private var lastTapped: Seen? = null

    /** True once a guest was borrowed or the Guests tab had no free borrow, so the other slot skips it. */
    private var bGuestsDone = false

    /**
     * Picks and confirms the best parent for the open picker. A free guest borrow is tried first, then the user's own veterans.
     *
     * @param skipGuests True to go straight to the veterans, when the other slot may already hold the guest borrow.
     * @returns True once a parent was confirmed.
     */
    fun pick(skipGuests: Boolean): Boolean {
        onOpened()
        if (!skipGuests && !bGuestsDone) {
            // One guest is the limit, and a tab without a free borrow stays that way.
            bGuestsDone = true
            if (hasFreeGuest()) bestOf(isGuest = true)?.let { (card, scored) -> return confirm(card, scored) }
            MessageLog.i(TAG, "[CAREER SETUP] No free guest legacy to borrow. Using your own veterans.")
        }
        val (card, scored) =
            bestOf(isGuest = false) ?: run {
                MessageLog.w(TAG, "[CAREER SETUP] No legacy cards could be read.")
                return false
            }
        return confirm(card, scored)
    }

    /** Puts each tab's filter back the way it was before this picker touched it. The picker has to be open again. */
    fun restoreFilters() {
        onOpened()
        for ((isGuest, filter) in filters) {
            if (!filter.bChanged) continue
            openTab(isGuest)
            filter.restore(sortPill)
        }
    }

    /** Forgets what was on screen, since the picker opens anew each time and only the filters carry over. */
    private fun onOpened() {
        guestTabOpen = null
        scroll = null
        lastTapped = null
    }

    /**
     * Taps one guest to see if the borrow is free. The free borrow is once per day for the whole tab, so one card answers for all of them.
     *
     * @returns True if guests are free to borrow right now.
     */
    private fun hasFreeGuest(): Boolean {
        val guest =
            firstSelectable() ?: run {
                // The filter left over from another trainee can hide every guest.
                filterTab(isGuest = true, pinks = emptySet())
                firstSelectable()
            }
        return guest?.let { inspect(it) }?.second == true
    }

    /**
     * Reads the first guest at the top of the Guests tab that can be chosen.
     *
     * @returns The guest, or null if none could be read.
     */
    private fun firstSelectable(): Seen? = readPage(grid(isGuest = true), isGuest = true).firstOrNull { !it.isTaken }

    /**
     * Finds the best parent on a tab. Only the cards with a wanted pink spark are looked at first. The whole tab is scanned when none of them is sure to
     * beat every card the filter hid, or when no pink spark is wanted.
     *
     * @param isGuest True for the Guests tab.
     * @returns The best usable card with its score, or null if none can be used.
     */
    private fun bestOf(isGuest: Boolean): Pair<Seen, LegacyCandidate>? {
        if (wantedPinks.isNotEmpty() && filterTab(isGuest, wantedPinks)) {
            val best = choose(scanTab(isGuest))
            val score = best?.let { SparkScoring.totalScore(it.second, wishList) }
            val hiddenBest = SparkScoring.bestWithout(wantedPinks, wishList)
            if (score != null && score >= hiddenBest) return best
            MessageLog.i(TAG, "[CAREER SETUP] The best filtered legacy scores ${score ?: "nothing"} and a hidden one could score $hiddenBest. Scanning every card.")
        }
        filterTab(isGuest, emptySet())
        return choose(scanTab(isGuest))
    }

    /**
     * Shortlists the cards by spark score, taps each to read its affinity and cost, and picks the best one that can be used.
     *
     * @param seen The cards from one tab.
     * @returns The best usable card with its score, or null if none can be used.
     */
    private fun choose(seen: List<Seen>): Pair<Seen, LegacyCandidate>? {
        val inspected = HashMap<Seen, Pair<Affinity?, Boolean>>()
        while (true) {
            val open = seen.filterNot { it.isTaken }
            if (open.isEmpty()) return null
            val shortlist = SparkScoring.shortlist(open.mapIndexed { i, card -> LegacyCandidate(i, card.isGuest, card.sparks) }, wishList, SHORTLIST_SIZE)
            // A card that trails the top spark score by more than the best affinity bonus cannot win, so it is not worth a tap.
            val topScore = SparkScoring.sparkScore(shortlist.first().sparks, wishList)
            val contenders = shortlist.filter { SparkScoring.sparkScore(it.sparks, wishList) + Affinity.DOUBLE_CIRCLE.bonus >= topScore }
            // The scan ends at the bottom of the tab, so the cards are tapped from the bottom up to walk the tab upward once.
            for (card in contenders.map { open[it.index] }.sortedByDescending { it.contentY }) {
                if (card !in inspected) inspect(card)?.let { inspected[card] = it }
            }
            // A tag that was cut off during the scan shows up once the card is scrolled to, and the next best card takes its place.
            if (contenders.any { open[it.index].isTaken }) continue
            val checked =
                contenders.map { candidate ->
                    inspected[open[candidate.index]]?.let { (affinity, free) -> candidate.copy(affinity = affinity, isFree = free) }
                        ?: candidate.copy(isFree = !candidate.isGuest)
                }
            return SparkScoring.pick(checked, wishList)?.let { open[it.index] to it }
        }
    }

    /**
     * Selects a card and confirms it, accepting the borrow prompt for a guest.
     *
     * @param card The card to select.
     * @param scored The card's scored candidate, for the log.
     * @returns True once it was confirmed.
     */
    private fun confirm(card: Seen, scored: LegacyCandidate): Boolean {
        MessageLog.i(
            TAG,
            "[CAREER SETUP] Picking ${if (card.isGuest) "guest" else "veteran"} parent ${describe(card.sparks)} with affinity ${scored.affinity ?: "unknown"} " +
                "(score ${SparkScoring.totalScore(scored, wishList)}).",
        )
        // The last card inspected is still selected, so only a different card needs tapping again.
        if (card !== lastTapped && select(card) == null) return false
        if (!ButtonConfirm.click(game.imageUtils, tries = 10)) return false
        if (card.isGuest) {
            // "Borrow this Legacy?" asks once more for a guest.
            game.waitForAny(ButtonOk, timeoutSec = 5.0, bHandleDialogs = false)?.let { (_, point) -> game.tap(point.x, point.y) }
        }
        return true
    }

    /** Logs every readable card on the open picker with its spark score, for calibrating the reader on a device. */
    fun logVisibleCards() {
        val bitmap = game.imageUtils.getSourceBitmap()
        val cards = reader.readCards(bitmap, trackedScroll().readRegion)
        MessageLog.i(TAG, "[TEST] Read ${cards.size} cards.")
        for (card in cards) {
            val score = SparkScoring.sparkScore(card.sparks, wishList)
            MessageLog.i(TAG, "[TEST] Card at (${card.badgeX}, ${card.badgeY}): ${describe(card.sparks)} score=$score taken=${isTaken(bitmap, card.badgeX, card.badgeY)}")
        }
    }

    /**
     * Scans one tab from the top and reads every card's sparks.
     *
     * @param isGuest True for the Guests tab.
     * @returns The selectable cards with their content positions.
     */
    private fun scanTab(isGuest: Boolean): List<Seen> {
        val scroll = grid(isGuest)
        if (scroll.contentOffset != 0) scroll.scrollToTopTracked()
        val travel = (scroll.readRegion[3] * PAGE_SHARE).toInt()
        val seen = mutableListOf<Seen>()
        for (page in 1..MAX_PAGES) {
            for (card in readPage(scroll, isGuest)) {
                val known = seen.firstOrNull { it.badgeX == card.badgeX && kotlin.math.abs(it.contentY - card.contentY) < game.imageUtils.relHeight(40) }
                if (known == null) seen.add(card) else known.isTaken = known.isTaken || card.isTaken
            }
            if (scroll.bHitEnd || !scroll.scrollDownTracked(travel)) break
        }
        val open = seen.filterNot { it.isTaken }
        MessageLog.i(TAG, "[CAREER SETUP] Read ${open.size} ${if (isGuest) "guest" else "veteran"} legacies.")
        return open
    }

    /**
     * Reads the cards on screen.
     *
     * @param scroll The open tab's grid.
     * @param isGuest True for the Guests tab.
     * @returns The cards in reading order. A card whose top is cut off counts as free to choose, since its tag cannot be seen.
     */
    private fun readPage(scroll: ScrollList, isGuest: Boolean): List<Seen> {
        val bitmap = game.imageUtils.getSourceBitmap()
        return reader.readCards(bitmap, scroll.readRegion).map { card ->
            val bTopVisible = card.badgeY + game.imageUtils.relHeight(CARD_TOP_DY) >= scroll.readRegion[1]
            Seen(isGuest, scroll.contentY(card.badgeY), card.badgeX, card.sparks, isTaken = bTopVisible && isTaken(bitmap, card.badgeX, card.badgeY))
        }
    }

    /**
     * Taps a card and reads its affinity, and for a guest whether borrowing it is free.
     *
     * @param card The card to tap.
     * @returns The affinity and whether the card is free, or null if the card could not be brought into view.
     */
    private fun inspect(card: Seen): Pair<Affinity?, Boolean>? {
        val bitmap = select(card) ?: return null
        val affinity = readAffinity(bitmap)
        if (!card.isGuest) return affinity to true
        // OCR reads the "-" cost of a free borrow as "0" on some card art, so the "Free once per day!" banner decides instead. No banner counts as paid.
        val free = LabelCareerStartLegacyFreeBorrow.check(game.imageUtils, sourceBitmap = bitmap)
        MessageLog.i(TAG, "[CAREER SETUP] Guest ${describe(card.sparks)}: ${if (free) "free" else "paid"} borrow, affinity ${affinity ?: "unknown"}.")
        return affinity to free
    }

    /**
     * Scrolls a card into view and taps it to select it.
     *
     * @param card The card to select.
     * @returns The screenshot after the tap, or null if the card could not be brought into view or turned out to be taken.
     */
    private fun select(card: Seen): Bitmap? {
        val screenY = grid(card.isGuest).bringIntoView(card.contentY, margin = game.imageUtils.relHeight(-CARD_TOP_DY))
        if (screenY == null) {
            MessageLog.w(TAG, "[CAREER SETUP] Could not scroll back to ${if (card.isGuest) "guest" else "veteran"} ${describe(card.sparks)}, so it is skipped.")
            return null
        }
        if (isTaken(game.imageUtils.getSourceBitmap(), card.badgeX, screenY)) {
            card.isTaken = true
            return null
        }
        game.tap(card.badgeX + game.imageUtils.relWidth(PORTRAIT_DX).toDouble(), screenY + game.imageUtils.relHeight(PORTRAIT_DY).toDouble())
        game.wait(1.0)
        lastTapped = card
        return game.imageUtils.getSourceBitmap()
    }

    /**
     * Whether a card is already used, shown by a "Duplicate" or "Legacy 1" tag on its top edge.
     *
     * @param bitmap The screenshot.
     * @param badgeX Left edge of the card's blue badge.
     * @param badgeY Top edge of the card's badge row on screen.
     * @returns True if the card cannot be chosen for this slot.
     */
    private fun isTaken(bitmap: Bitmap, badgeX: Int, badgeY: Int): Boolean {
        val region =
            intArrayOf(badgeX - game.imageUtils.relWidth(10), badgeY + game.imageUtils.relHeight(CARD_TOP_DY), game.imageUtils.relWidth(220), game.imageUtils.relHeight(TAG_REGION_H))
        return LabelCareerStartLegacyDuplicate.check(game.imageUtils, region = region, sourceBitmap = bitmap) ||
            LabelCareerStartLegacy1Tag.check(game.imageUtils, region = region, sourceBitmap = bitmap)
    }

    /**
     * Reads the affinity symbol at the top of the screen.
     *
     * @param bitmap The screenshot.
     * @returns The affinity, or null if no symbol matched.
     */
    private fun readAffinity(bitmap: Bitmap): Affinity? =
        listOf(
            IconCareerStartAffinityDoubleCircle to Affinity.DOUBLE_CIRCLE,
            IconCareerStartAffinityCircle to Affinity.CIRCLE,
            IconCareerStartAffinityTriangle to Affinity.TRIANGLE,
            IconCareerStartAffinityNone to Affinity.NONE,
        ).firstOrNull { (icon, _) -> icon.check(game.imageUtils, sourceBitmap = bitmap) }?.second

    /**
     * Opens the Veteran or Guests tab unless it is open already.
     *
     * @param isGuest True for the Guests tab.
     */
    private fun openTab(isGuest: Boolean) {
        if (guestTabOpen == isGuest) return
        tapAnchored(game, confirmAt, if (isGuest) GUESTS_TAB_DX else VETERAN_TAB_DX, TAB_DY)
        game.wait(0.8)
        guestTabOpen = isGuest
        scroll = null
    }

    /**
     * Opens a tab and gives its grid, which starts at the top when the tab or its filter just changed.
     *
     * @param isGuest True for the Guests tab.
     * @returns The grid for that tab.
     */
    private fun grid(isGuest: Boolean): ScrollList {
        openTab(isGuest)
        return scroll ?: trackedScroll().also {
            it.scrollToTopTracked()
            scroll = it
        }
    }

    /**
     * Opens a tab and filters it to the cards with one of the given pink sparks.
     *
     * @param isGuest True for the Guests tab.
     * @param pinks The pink spark labels to keep, or an empty set for every card.
     * @returns True when the tab is filtered as asked. False also when no card has one of the sparks.
     */
    private fun filterTab(isGuest: Boolean, pinks: Set<String>): Boolean {
        openTab(isGuest)
        val result = filters.getValue(isGuest).set(sortPill, pinks)
        if (result == FilterResult.UNCHANGED) return true
        // The filter changes what the grid holds, so positions from before it no longer hold.
        scroll = null
        lastTapped = null
        return result == FilterResult.SET
    }

    /**
     * Builds the scroll list for the picker grid.
     *
     * @returns The grid, read down to the pill bar.
     */
    private fun trackedScroll(): ScrollList {
        val imageUtils = game.imageUtils
        val (x, y, w, h) = anchoredRegion(imageUtils, confirmAt, GRID).toList()
        // The grid's scrollbar is painted over the cards, so dragging it scrolls the cards the wrong way. Swipe the cards instead.
        return ScrollList.fromBoundingBox(game, BoundingBox(x, y, w, h), bThumbIsHandle = false).also { it.readBottom = imageUtils.relY(confirmAt.y, READ_BOTTOM_DY) }
    }

    /**
     * Formats sparks for the log, such as "SPD3 MILE2 UNIQ1".
     *
     * @param sparks The sparks to describe.
     * @returns The short description.
     */
    private fun describe(sparks: List<Spark>): String = sparks.joinToString(" ") { "${it.label}${it.stars}" }
}
