package com.steve1316.uma_android_automation.bot.dailies

import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.components.ButtonBack
import com.steve1316.uma_android_automation.components.ButtonClose
import com.steve1316.uma_android_automation.components.ButtonConfirm
import com.steve1316.uma_android_automation.components.ButtonExchange
import com.steve1316.uma_android_automation.components.ButtonHomeShopDailyTag
import com.steve1316.uma_android_automation.components.ButtonSelectAll
import com.steve1316.uma_android_automation.components.ButtonShopDailySalesCard
import com.steve1316.uma_android_automation.utils.ScrollList
import org.opencv.core.Point

/** From the "Daily" tag's centre down to the cart on the Shop button. Measured on the 1080x1920 screenshots. */
private const val TAG_TO_CART_DY = 65

/** How far one scroll moves the Shop list, about two rows of cards so each page overlaps the last. */
private const val SHOP_SCROLL_TRAVEL = 400

/** Most pages of the Shop list to look through before giving up. */
private const val MAX_SHOP_PAGES = 6

/**
 * Buys everything in the Shop's Daily Sales with Monies. The last part of every run, with no setting to turn it off.
 *
 * @property game The bot's [Game] instance.
 */
class DailySales(private val game: Game) : DailyPart {
    override val name: String = "Daily Sales"
    override val enabled: Boolean = true

    override fun start(): PartOutcome {
        // The tag only shows while a sale is unbought. The button's own text changes with events, so it is never read.
        val tag = game.waitForAny(ButtonHomeShopDailyTag, timeoutSec = 3.0)?.second ?: return PartOutcome.Skipped("no sale to buy")
        openShop(tag)
        openDailySales()
        return if (buyAll()) PartOutcome.Done("bought everything") else PartOutcome.Skipped("nothing could be bought")
    }

    /**
     * Taps the cart under the "Daily" tag and waits for the Shop.
     *
     * @param tag The tag's centre.
     * @throws DailyStepFailed When the Shop never appears.
     */
    private fun openShop(tag: Point) {
        game.tap(tag.x, game.imageUtils.relY(tag.y, TAG_TO_CART_DY).toDouble())
        game.wait(2.0)
        game.waitForAny(ButtonShopDailySalesCard, ButtonBack, timeoutSec = 20.0) ?: throw DailyStepFailed("Shop did not appear")
        game.wait(0.5)
    }

    /**
     * Opens Daily Sales from the Shop list.
     *
     * @throws DailyStepFailed When the card or the Daily Sales screen never appears.
     */
    private fun openDailySales() {
        val card = findDailySalesCard() ?: throw DailyStepFailed("Daily Sales not found in the Shop")
        game.tap(card.x, card.y)
        game.wait(1.0)
        game.waitForAny(ButtonSelectAll) ?: throw DailyStepFailed("Daily Sales screen did not appear")
        game.wait(0.5)
    }

    /**
     * Looks for the Daily Sales card, scrolling page by page when it is off screen. Event shops can sit below it, so it is not always last.
     *
     * @return The card's centre, or null when it is not in the list.
     * @throws DailyStepFailed When the card is off screen and the list cannot be found to scroll it.
     */
    private fun findDailySalesCard(): Point? {
        ButtonShopDailySalesCard.findImageWithBitmap(game.imageUtils, game.imageUtils.getSourceBitmap())?.let { return it }
        // Every card is tappable, so the list is only swiped. A tap to stop its drift could open another shop.
        val list = ScrollList.create(game, bAllowInertiaTap = false, bThumbIsHandle = false) ?: throw DailyStepFailed("Shop list not found")
        list.ensureAtTop()
        repeat(MAX_SHOP_PAGES) {
            val sourceBitmap = game.imageUtils.getSourceBitmap()
            ButtonShopDailySalesCard.findImageWithBitmap(game.imageUtils, sourceBitmap)?.let { return it }
            if (list.isAtBottom(sourceBitmap)) return null
            list.scrollContentDownBy(game.imageUtils.relHeight(SHOP_SCROLL_TRAVEL))
            game.wait(1.0)
        }
        return null
    }

    /**
     * Selects every item and buys them.
     *
     * @return False when Select All or Confirm is greyed out, so nothing was bought.
     * @throws DailyStepFailed When a purchase popup never appears.
     */
    private fun buyAll(): Boolean {
        val sourceBitmap = game.imageUtils.getSourceBitmap()
        if (ButtonSelectAll.checkDisabled(game.imageUtils, sourceBitmap) != false) return false
        ButtonSelectAll.click(game.imageUtils, sourceBitmap = sourceBitmap)
        game.wait(1.0)

        val selectedBitmap = game.imageUtils.getSourceBitmap()
        if (ButtonConfirm.checkDisabled(game.imageUtils, selectedBitmap) != false) return false
        ButtonConfirm.click(game.imageUtils, sourceBitmap = selectedBitmap)
        game.wait(1.0)

        tapWhenShown(game, ButtonExchange, "Confirm Exchange did not appear")
        game.wait(1.0)
        // Only the Exchange Complete popup has a Close, so finding it means the purchase went through.
        tapWhenShown(game, ButtonClose, "Exchange Complete did not appear")
        game.wait(1.0)
        return true
    }
}
