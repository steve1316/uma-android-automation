package com.steve1316.uma_android_automation.bot.career_setup

import android.graphics.Bitmap
import com.steve1316.automation_library.data.SharedData
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.components.ButtonCareerStartFriendRefresh
import com.steve1316.uma_android_automation.components.IconCareerStartSupportSsr
import com.steve1316.uma_android_automation.components.IconCareerStartSupportTypes
import com.steve1316.uma_android_automation.components.IconDialogScrollListTopLeft
import com.steve1316.uma_android_automation.components.LabelCareerStartDuplicateSupport
import com.steve1316.uma_android_automation.components.LabelCareerStartLastLogin
import com.steve1316.uma_android_automation.components.LabelCareerStartTraineeSupport
import com.steve1316.uma_android_automation.types.BoundingBox
import com.steve1316.uma_android_automation.utils.ScrollList
import com.steve1316.uma_android_automation.utils.createDialogScrollList
import org.opencv.core.Point

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Row geometry relative to the center of a row's "Last Login" pill, measured at 1080x1920

/** Each field as dx, dy, width and height. */
private val TITLE_LINE = intArrayOf(-107, -110, 620, 40)
private val NAME_LINE = intArrayOf(-107, -67, 620, 42)
private val BLOCKED_TAG = intArrayOf(-310, -225, 300, 55)
private val LEVEL_TEXT = intArrayOf(-215, -18, 85, 34)
private val SSR_BADGE = intArrayOf(-285, -182, 60, 45)
private val TYPE_ICON = intArrayOf(-185, -185, 50, 50)

/** The red tags on cards that cannot be used: a card the deck already holds, and a card of the selected trainee. */
private val BLOCKED_LABELS = listOf(LabelCareerStartDuplicateSupport, LabelCareerStartTraineeSupport)

/** Where to tap a row, on its title text. */
internal fun computeFallbackFriendListBox(
    refreshY: Int,
    topLeftY: Int?,
    screenWidth: Int,
    screenHeight: Int,
    relX55: Int,
    relW970: Int,
    relYMinTop: Int,
    relYFromRefreshTop: Int,
    relYBottom: Int,
): BoundingBox? {
    val x = relX55.coerceIn(0, (screenWidth - 1).coerceAtLeast(0))
    val clampedW = relW970.coerceAtMost(screenWidth - x)
    val y = (topLeftY ?: relYFromRefreshTop.coerceAtLeast(relYMinTop)).coerceIn(0, (screenHeight - 1).coerceAtLeast(0))
    val bottom = relYBottom.coerceIn(y, screenHeight)
    val h = bottom - y
    if (clampedW <= 10 || h <= 20) return null
    return BoundingBox(x = x, y = y, w = clampedW, h = h)
}

private const val TAP_DX = 150
private const val TAP_DY = -90

/** Rows lower than this are covered by the Filters / Rarity pill bar. Measured from the Refresh button. */
private const val READ_BOTTOM_DY = 73

/** Center of the list's sort button, which opens Display Settings. Measured from the Refresh button. */
private const val SORT_PILL_DX = -248
private const val SORT_PILL_DY = 114

/** The level of a fully uncapped SSR card, which no other fallback card can beat. */
private const val MAX_CARD_LEVEL = 50

/** Scroll pages allowed per pass, as a guard against a list that never reports its bottom. */
private const val MAX_PAGES = 30

/**
 * Picks the friend support card on the Borrow Card dialog. The game's own filter cuts the list down to the wanted kinds of card first, since scrolling
 * through every friend's card is slow and repeats after each refresh.
 *
 * @property game Reference to the bot's [Game] instance.
 * @property settings The Career Setup settings.
 */
class FriendPicker(private val game: Game, private val settings: CareerSetupSettings) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]FriendPicker"
    }

    /** One row of the Borrow Card list, with the catalog card it was matched to. */
    private data class Row(
        val contentY: Int,
        val anchorX: Int,
        val card: SupportCard?,
        val title: String,
        val name: String,
        val type: String?,
        val isSsr: Boolean,
        val level: Int,
        val isBlocked: Boolean,
    ) {
        /** The row as it reads in the log. The title is empty when it was not read. */
        val label: String get() = "$title $name".trim()
    }

    /** The cards to look for, most wanted first: the card chosen in settings, else the scenario's favorites. */
    private val targets: List<String> =
        settings.friendCard.takeIf { it.isNotEmpty() }?.let { listOf(it) } ?: settings.friendFavorites[settings.scenario]?.favorites.orEmpty()

    /** How many times the list may be refreshed while no target is in it. */
    private val maxRefreshes: Int = CareerCatalog.friendRefreshes(settings.scenario, settings.friendCard, settings.friendMaxRefreshes)

    /** The target cards in the catalog. */
    private val targetCards: List<SupportCard> = targets.mapNotNull { settings.supportCards[it] }

    /** The character names of the target cards. */
    private val targetNames: List<String> = targetCards.map { it.name }.distinct()

    /** The list's rarity and type filter. */
    private val filter = DisplayFilter(game, SUPPORT_CARD_BOXES)

    /** True while the list is filtered differently than the picker found it. */
    val bFilterChanged: Boolean get() = filter.bChanged

    /** The Refresh button, which the list's pill bar is measured from. Cached only once found. */
    private var cachedRefreshAt: Point? = null
    private val refreshAt: Point?
        get() = cachedRefreshAt ?: ButtonCareerStartFriendRefresh.findImageWithBitmap(game.imageUtils, game.imageUtils.getSourceBitmap())?.also { cachedRefreshAt = it }

    /** The list's sort button. */
    private val sortPill: Point?
        get() = refreshAt?.let { Point(game.imageUtils.relX(it.x, SORT_PILL_DX).toDouble(), game.imageUtils.relY(it.y, SORT_PILL_DY).toDouble()) }

    /** The list's place on screen. Cached only once detected cleanly, since a short filtered list can break corner detection. */
    private var cachedListBox: BoundingBox? = null

    private fun resolveListBox(): BoundingBox? {
        cachedListBox?.let { return it }
        createDialogScrollList(game)?.listBoundingBox?.let {
            cachedListBox = it
            return it
        }
        val refresh = refreshAt ?: return null
        val bitmap = game.imageUtils.getSourceBitmap()
        val topLeftY = IconDialogScrollListTopLeft.findImageWithBitmap(game.imageUtils, bitmap)?.y?.toInt()
        val fallback =
            computeFallbackFriendListBox(
                refreshY = refresh.y.toInt(),
                topLeftY = topLeftY,
                screenWidth = SharedData.displayWidth,
                screenHeight = SharedData.displayHeight,
                relX55 = game.imageUtils.relWidth(55),
                relW970 = game.imageUtils.relWidth(970),
                relYMinTop = game.imageUtils.relHeight(260),
                relYFromRefreshTop = game.imageUtils.relY(refresh.y, -1100),
                relYBottom = game.imageUtils.relY(refresh.y, READ_BOTTOM_DY + 40),
            )
        if (fallback != null) {
            MessageLog.w(TAG, "[CAREER SETUP] Using geometric fallback Borrow Card list box: $fallback (dialog corner detection returned null).")
        }
        // Intentionally do NOT cache fallback so a real corner detection can succeed on later refreshes.
        return fallback
    }

    /**
     * Borrows the most wanted target card, refreshing the list when none is there. Then falls back to the best card of the type the deck lacks, and last
     * to the best card of any type.
     *
     * @param deckCounts How many cards of each type the deck holds, read on Support Formation.
     * @returns True once a card was borrowed.
     */
    fun pick(deckCounts: Map<String, Int>): Boolean {
        // Capture both before filterTo(kinds) narrows the list frame below getListBoundingRegion's height minimum.
        refreshAt
        if (cachedListBox == null) {
            cachedListBox = createDialogScrollList(game)?.listBoundingBox
        }
        return borrowTarget() || borrowFallback(deckCounts)
    }

    /**
     * Borrows the most wanted target card in the list, refreshing it while it holds none.
     *
     * @returns True once a card was borrowed.
     */
    private fun borrowTarget(): Boolean {
        if (targetCards.isEmpty()) return false
        val kinds = targetCards.flatMap { listOf(it.rarity, it.type) }.toSet()
        for (attempt in 0..maxRefreshes) {
            if (attempt > 0) {
                MessageLog.i(TAG, "[CAREER SETUP] No wanted friend card in the list. Refreshing ($attempt/$maxRefreshes).")
                if (!ButtonCareerStartFriendRefresh.click(game.imageUtils, tries = 5)) return false
                game.wait(1.5)
            }
            if (!filterTo(kinds)) continue
            val list = trackedScroll() ?: return false
            // The most wanted target ends the scan early. A lesser one is only taken once the whole list has been read.
            val rows = scan(list, bForFallback = false) { !it.isBlocked && it.card?.id == targets.first() }
            // The list tracks where the card is, so it is scrolled to from wherever the scan stopped instead of from the top.
            targets.firstNotNullOfOrNull { id -> rows.firstOrNull { !it.isBlocked && it.card?.id == id } }?.let { return borrow(list, it) }
        }
        return false
    }

    /**
     * Borrows the best card of the type the deck lacks, or of any type when the list has none. An SSR comes first, then the higher level.
     *
     * @param deckCounts How many cards of each type the deck holds.
     * @returns True once a card was borrowed.
     */
    private fun borrowFallback(deckCounts: Map<String, Int>): Boolean {
        for (type in listOf(fallbackType(deckCounts), null).distinct()) {
            MessageLog.i(TAG, "[CAREER SETUP] Deck holds $deckCounts. Looking for a ${type ?: "card of any type"}.")
            if (!filterTo(setOfNotNull(type)) && type != null) continue
            val list = trackedScroll() ?: return false
            val fits = { row: Row -> !row.isBlocked && (type == null || row.type == type) }
            val rows = scan(list, bForFallback = true) { fits(it) && it.isSsr && it.level >= MAX_CARD_LEVEL }
            val fallback = rows.filter(fits).maxWithOrNull(compareBy({ it.isSsr }, { it.level }))
            if (fallback != null) {
                MessageLog.i(TAG, "[CAREER SETUP] Falling back to ${fallback.label} (${fallback.type ?: "unknown type"}, Lvl ${fallback.level}).")
                return borrow(list, fallback)
            }
            MessageLog.w(TAG, "[CAREER SETUP] No borrowable ${type?.let { "$it " } ?: ""}support card in the list.")
        }
        return false
    }

    /**
     * Filters the list to the given rarities and card types. When the filter cannot be set, the list stays whole and is only slower to read.
     *
     * @param kinds The rarities and types to keep. Leaving out every rarity or every type keeps all of them.
     * @returns False when no card in the list is of these kinds, so there is nothing to read.
     */
    private fun filterTo(kinds: Set<String>): Boolean = sortPill?.let { filter.set(it, kinds) } != FilterResult.NO_MATCH

    /** Puts the list's filter back the way it was before this picker touched it. The Borrow Card dialog has to be open again. */
    fun restoreFilter() {
        sortPill?.let { filter.restore(it) }
    }

    /**
     * Picks the card type for the fallback.
     *
     * @param deckCounts How many cards of each type the deck holds.
     * @returns The chosen card's type, else the scenario's wanted type the deck lacks most, or null to take any type.
     */
    private fun fallbackType(deckCounts: Map<String, Int>): String? {
        settings.supportCards[settings.friendCard]?.let { return it.type }
        val wanted = settings.friendFavorites[settings.scenario]?.types.orEmpty()
        return CareerCatalog.deckGapType(wanted, deckCounts)
    }

    /**
     * Reads the list from the top, stopping early at the first row [stopAt] accepts.
     *
     * @param scroll The Borrow Card list.
     * @param bForFallback True to read what ranks fallback cards, which a target card does not need.
     * @param stopAt Ends the scan when it returns true for a row. That row is the last one returned.
     * @returns The rows read, in list order.
     */
    private fun scan(scroll: ScrollList, bForFallback: Boolean, stopAt: (Row) -> Boolean): List<Row> {
        val startMs = System.currentTimeMillis()
        val rows = readRows(scroll, bForFallback, stopAt)
        MessageLog.i(TAG, "[CAREER SETUP] Read ${rows.size} friend cards in ${"%.1f".format((System.currentTimeMillis() - startMs) / 1000.0)}s.")
        return rows
    }

    /**
     * Walks the list for [scan].
     *
     * @param scroll The Borrow Card list.
     * @param bForFallback True to read what ranks fallback cards.
     * @param stopAt Ends the walk when it returns true for a row.
     * @returns The rows read, in list order.
     */
    private fun readRows(scroll: ScrollList, bForFallback: Boolean, stopAt: (Row) -> Boolean): List<Row> {
        scroll.scrollToTopTracked()
        val rows = mutableListOf<Row>()
        repeat(MAX_PAGES) {
            val bitmap = game.imageUtils.getSourceBitmap()
            for (anchor in anchors(bitmap, scroll)) {
                val contentY = scroll.contentY(anchor.y.toInt())
                if (rows.any { kotlin.math.abs(it.contentY - contentY) < game.imageUtils.relHeight(40) }) continue
                val row = readRow(bitmap, anchor, contentY, bForFallback)
                rows.add(row)
                if (stopAt(row)) return rows
            }
            if (scroll.bHitEnd || !scroll.scrollDownTracked()) return rows
        }
        return rows
    }

    /**
     * Finds the "Last Login" pills of the rows fully inside the readable area.
     *
     * @param bitmap The screenshot.
     * @param scroll The Borrow Card list.
     * @returns The pill centers from top to bottom.
     */
    private fun anchors(bitmap: Bitmap, scroll: ScrollList): List<Point> {
        val top = scroll.readRegion[1] + game.imageUtils.relHeight(-BLOCKED_TAG[1])
        val bottom = scroll.readBottom - game.imageUtils.relHeight(40)
        return LabelCareerStartLastLogin.findAll(game.imageUtils, region = scroll.readRegion, sourceBitmap = bitmap).filter { it.y.toInt() in top..bottom }.sortedBy { it.y }
    }

    /**
     * Reads one row's fields.
     *
     * @param bitmap The screenshot.
     * @param anchor The row's "Last Login" pill center.
     * @param contentY The row's content position.
     * @param bForFallback True to read the type, rarity and level too, which only rank fallback cards.
     * @returns The row. Its level is 0 when it was not read.
     */
    private fun readRow(bitmap: Bitmap, anchor: Point, contentY: Int, bForFallback: Boolean): Row {
        // A card the deck already holds or one of the trainee's own cards cannot start a career, so it is not read any further.
        val tagRegion = field(anchor, BLOCKED_TAG)
        if (BLOCKED_LABELS.any { it.check(game.imageUtils, region = tagRegion, sourceBitmap = bitmap) }) {
            return Row(contentY, anchor.x.toInt(), null, "", "", null, isSsr = false, level = 0, isBlocked = true)
        }
        val name = ocr(bitmap, anchor, NAME_LINE, "friendName")
        // The title only tells a target card apart from other cards of the same character, so it is read only when the name is a target's.
        val isTarget = targetNames.any { NameMatching.matches(name, it) }
        val title = if (isTarget) ocr(bitmap, anchor, TITLE_LINE, "friendTitle") else ""
        val card = if (isTarget) CareerCatalog.match(title, name, settings.supportCards.values) else null
        if (!bForFallback) {
            MessageLog.d(TAG, "[DEBUG] readRow:: $title $name card=${card?.id}")
            return Row(contentY, anchor.x.toInt(), card, title, name, card?.type, isSsr = card?.rarity == "SSR", level = 0, isBlocked = false)
        }
        val type = card?.type ?: IconCareerStartSupportTypes.entries.firstOrNull { (_, icon) -> icon.check(game.imageUtils, region = field(anchor, TYPE_ICON), sourceBitmap = bitmap) }?.key
        val isSsr = IconCareerStartSupportSsr.check(game.imageUtils, region = field(anchor, SSR_BADGE), sourceBitmap = bitmap)
        val level = NameMatching.parseLevel(ocr(bitmap, anchor, LEVEL_TEXT, "friendLevel")) ?: 0
        MessageLog.d(TAG, "[DEBUG] readRow:: $title $name card=${card?.id} type=$type ssr=$isSsr lvl=$level")
        return Row(contentY, anchor.x.toInt(), card, title, name, type, isSsr, level, isBlocked = false)
    }

    /**
     * Taps a row to borrow it. The game asks for no confirmation.
     *
     * @param scroll The Borrow Card list.
     * @param row The row to borrow.
     * @returns True if the row was tapped.
     */
    private fun borrow(scroll: ScrollList, row: Row): Boolean {
        val screenY =
            scroll.bringIntoView(
                row.contentY,
                margin = game.imageUtils.relHeight(-BLOCKED_TAG[1]),
                bottomMargin = game.imageUtils.relHeight(40),
            )
        if (screenY == null) {
            MessageLog.w(TAG, "[CAREER SETUP] Could not bring ${row.label} (contentY=${row.contentY}) into Borrow Card view.")
            return false
        }
        MessageLog.i(TAG, "[CAREER SETUP] Borrowing ${row.label}.")
        tapAnchored(game, Point(row.anchorX.toDouble(), screenY.toDouble()), TAP_DX, TAP_DY)
        game.wait(1.5)
        return true
    }

    /**
     * OCRs one field of a row.
     *
     * @param bitmap The screenshot.
     * @param anchor The row's "Last Login" pill center.
     * @param offsets The field as dx, dy, width and height.
     * @param debugName Name for debug images.
     * @returns The text read.
     */
    private fun ocr(bitmap: Bitmap, anchor: Point, offsets: IntArray, debugName: String): String = ocrAnchored(game.imageUtils, bitmap, anchor, offsets, debugName)

    /**
     * Converts a field's offsets into a screen region.
     *
     * @param anchor The row's "Last Login" pill center.
     * @param offsets The field as dx, dy, width and height.
     * @returns The region as x, y, width and height.
     */
    private fun field(anchor: Point, offsets: IntArray): IntArray = anchoredRegion(game.imageUtils, anchor, offsets)

    /**
     * Finds the Borrow Card list and sets where its readable part ends.
     *
     * @returns The list, or null if it was not found.
     */
    private fun trackedScroll(): ScrollList? {
        val box = resolveListBox()
        val refresh = refreshAt
        if (box == null || refresh == null) return null.also { MessageLog.w(TAG, "[CAREER SETUP] Borrow Card list not found.") }
        return ScrollList.fromBoundingBox(game, box).also { it.readBottom = game.imageUtils.relY(refresh.y, READ_BOTTOM_DY + 40) }
    }
}
