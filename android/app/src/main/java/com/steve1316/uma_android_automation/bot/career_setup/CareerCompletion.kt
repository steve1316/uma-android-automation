package com.steve1316.uma_android_automation.bot.career_setup

import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.CampaignBreakpointException
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.components.ButtonCancel
import com.steve1316.uma_android_automation.components.ButtonClose
import com.steve1316.uma_android_automation.components.ButtonCompleteCareer
import com.steve1316.uma_android_automation.components.ButtonConfirm
import com.steve1316.uma_android_automation.components.ButtonMenuBarHome
import com.steve1316.uma_android_automation.components.ButtonNext
import com.steve1316.uma_android_automation.components.ButtonOk
import com.steve1316.uma_android_automation.components.ButtonToHome
import com.steve1316.uma_android_automation.components.DialogSkillEvolution
import com.steve1316.uma_android_automation.components.DialogUtils
import com.steve1316.uma_android_automation.components.LabelSkillDontEvolve
import org.opencv.core.Point

/** How long finishing a career may take before the bot gives up, in seconds. The screens take about a minute with every animation. */
private const val COMPLETION_TIMEOUT_SECONDS = 180

/**
 * Dialogs that are confirmed to move the finish forward. Every other dialog on the way, such as Career Complete or Event Home, is closed or cancelled.
 * The Skill Evolution "Confirmation" ("Evolving a skill will overwrite it") has the same title and buttons as the Sparks one, so it reads as
 * `sparks_confirmation` and is confirmed too.
 */
private val CONFIRMED_DIALOGS = setOf("complete_career", "sparks_confirmation")

/** The x of every radio button in the Skill Evolution dialog. */
private const val EVOLUTION_RADIO_X = 95.0

/** How far above a "Don't evolve" label its row's evolved-skill radio sits, in pixels. */
private const val EVOLVED_RADIO_OFFSET_Y = 200.0

/** How far above the dialog's Cancel button its scrolling list starts, in pixels, so no tap lands above the list. */
private const val EVOLUTION_LIST_HEIGHT = 1550.0

/** How many screens of the Skill Evolution list are picked before giving up. The dialog holds at most four skills. */
private const val EVOLUTION_SCROLL_PASSES = 4

/** How far one swipe scrolls the Skill Evolution list, in pixels. It stays under one screen less a row, so no row is skipped. */
private const val EVOLUTION_SWIPE_DISTANCE = 500f

/**
 * Buttons that end the tapping between screens: Home, or a button on the next screen or dialog to act on.
 * To Home is there for the Career Complete dialog that has no Close button.
 */
private val WAYPOINTS = arrayOf(ButtonMenuBarHome, ButtonCompleteCareer, ButtonNext, ButtonConfirm, ButtonOk, ButtonClose, ButtonCancel, ButtonToHome)

/** The one tap to make on a screen while finishing a career. */
internal enum class CompletionStep { DONE, COMPLETE_CAREER, NEXT, CONFIRM, OK, CLOSE, WAIT }

/**
 * The buttons showing on a screen while finishing a career, with no dialog open.
 *
 * @property home Whether the Home menu bar is showing.
 * @property completeCareer Whether the end-of-career screen's Complete Career button is showing.
 * @property next Whether a Next button is showing.
 * @property confirm Whether a Confirm button is showing, as on the Sparks screen.
 * @property ok Whether an OK button is showing.
 * @property close Whether a Close button is showing.
 */
internal data class CompletionScreen(val home: Boolean, val completeCareer: Boolean, val next: Boolean, val confirm: Boolean, val ok: Boolean, val close: Boolean)

/**
 * Picks the tap that moves the finish forward. Only forward buttons are ever tapped, so Reroll Sparks, which costs TP, never is.
 *
 * @param screen The buttons showing.
 * @returns The step to take.
 */
internal fun completionStep(screen: CompletionScreen): CompletionStep =
    when {
        screen.home -> CompletionStep.DONE
        screen.completeCareer -> CompletionStep.COMPLETE_CAREER
        screen.next -> CompletionStep.NEXT
        screen.confirm -> CompletionStep.CONFIRM
        screen.ok -> CompletionStep.OK
        screen.close -> CompletionStep.CLOSE
        else -> CompletionStep.WAIT
    }

/**
 * Picks the radio buttons to tap in the Skill Evolution dialog, one per "Don't evolve" label found on screen.
 *
 * @param dontEvolveLabels The centers of the "Don't evolve" labels on screen.
 * @param evolve Whether to evolve each skill, which taps the evolved card's radio above the label, or keep it, which taps the label's own radio.
 * @param minY The top of the dialog's list. A radio scrolled above it is left alone.
 * @returns The points to tap, top to bottom.
 */
internal fun evolutionPickPoints(dontEvolveLabels: List<Point>, evolve: Boolean, minY: Double = 0.0): List<Point> =
    dontEvolveLabels
        .map { Point(EVOLUTION_RADIO_X, if (evolve) it.y - EVOLVED_RADIO_OFFSET_Y else it.y) }
        .filter { it.y >= minY }
        .sortedBy { it.y }

/**
 * Whether a dialog met while finishing a career is confirmed rather than closed.
 *
 * @param dialogName The dialog's name.
 * @returns True for Complete Career's Finish and the "Keep this set of Sparks?" confirmation.
 */
internal fun confirmsCompletionDialog(dialogName: String): Boolean = dialogName in CONFIRMED_DIALOGS

/**
 * Finishes a career from the end-of-career screen back to Home: Complete Career, Finish, the rank and Rating Record screens, the Sparks
 * confirmation, the trainee's details, the rewards, and the closing dialogs.
 *
 * @property game Reference to the bot's [Game] instance.
 */
class CareerCompletion(private val game: Game) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]CareerCompletion"
    }

    /** Whether to evolve every Evolvable skill at the end, or keep them all as they are. */
    private val bEvolveSkills: Boolean = SettingsHelper.getBooleanSetting("careerSetup", "evolveSkillsOnCompletion", true)

    /**
     * Taps through the finish until Home shows.
     *
     * @throws CampaignBreakpointException When Home does not show in time, so the run stops with the reason.
     */
    fun run() {
        MessageLog.i(TAG, "[CAREER COMPLETION] Completing the career.")
        val deadline = System.currentTimeMillis() + COMPLETION_TIMEOUT_SECONDS * 1000L
        while (true) {
            // Taps through the animations between screens until there is a button to act on.
            val secondsLeft = (deadline - System.currentTimeMillis()) / 1000.0
            if (secondsLeft <= 0 || game.tapUntil(*WAYPOINTS, timeoutSec = secondsLeft, bHandleDialogs = false) == null) break
            val bitmap = game.imageUtils.getSourceBitmap()
            val dialog = DialogUtils.getDialogOrNull(game.imageUtils, bitmap)
            if (dialog != null) {
                when {
                    dialog == DialogSkillEvolution -> pickEvolutions()
                    confirmsCompletionDialog(dialog.name) -> dialog.ok(game.imageUtils, tries = 3)
                    else -> dialog.close(game.imageUtils, tries = 3)
                }
                game.wait(1.0)
                continue
            }
            val screen =
                CompletionScreen(
                    home = ButtonMenuBarHome.check(game.imageUtils, sourceBitmap = bitmap),
                    completeCareer = ButtonCompleteCareer.check(game.imageUtils, sourceBitmap = bitmap),
                    next = ButtonNext.check(game.imageUtils, sourceBitmap = bitmap),
                    confirm = ButtonConfirm.check(game.imageUtils, sourceBitmap = bitmap),
                    ok = ButtonOk.check(game.imageUtils, sourceBitmap = bitmap),
                    close = ButtonClose.check(game.imageUtils, sourceBitmap = bitmap),
                )
            when (completionStep(screen)) {
                CompletionStep.DONE -> {
                    MessageLog.i(TAG, "[CAREER COMPLETION] The career is complete and the game is back on Home.")
                    return
                }

                CompletionStep.COMPLETE_CAREER -> ButtonCompleteCareer.click(game.imageUtils, sourceBitmap = bitmap)
                CompletionStep.NEXT -> ButtonNext.click(game.imageUtils, sourceBitmap = bitmap)
                CompletionStep.CONFIRM -> ButtonConfirm.click(game.imageUtils, sourceBitmap = bitmap)
                CompletionStep.OK -> ButtonOk.click(game.imageUtils, sourceBitmap = bitmap)
                CompletionStep.CLOSE -> ButtonClose.click(game.imageUtils, sourceBitmap = bitmap)
                CompletionStep.WAIT -> {}
            }
            // Gives the tapped button time to go away so the same one is not found and tapped again.
            game.wait(1.0)
        }
        throw CampaignBreakpointException("Could not get back to Home within ${COMPLETION_TIMEOUT_SECONDS}s of completing the career. Stopping bot...")
    }

    /**
     * Picks a row for every skill in the Skill Evolution dialog and confirms it. Evolving falls back to "Don't evolve" when Confirm stays grey.
     * When neither works, the dialog is left open and the finish times out with its reason.
     */
    private fun pickEvolutions() {
        MessageLog.i(TAG, "[CAREER COMPLETION] Skill Evolution: picking ${if (bEvolveSkills) "the evolved skill" else "Don't evolve"} for every skill.")
        if (pickEvolutionRows(bEvolveSkills)) return
        if (bEvolveSkills) {
            MessageLog.w(TAG, "[CAREER COMPLETION] Confirm stayed grey after evolving every row found. Picking Don't evolve instead.")
            repeat(EVOLUTION_SCROLL_PASSES) { scrollEvolutionList(towardTop = true) }
            if (pickEvolutionRows(evolve = false)) return
        }
        MessageLog.w(TAG, "[CAREER COMPLETION] Could not pick every Skill Evolution row, so Confirm stays grey.")
    }

    /**
     * Picks the rows on each screen of the Skill Evolution list, scrolling down until Confirm turns on.
     *
     * @param evolve Whether to pick the evolved skill or "Don't evolve".
     * @returns True once Confirm was tapped.
     */
    private fun pickEvolutionRows(evolve: Boolean): Boolean {
        repeat(EVOLUTION_SCROLL_PASSES) {
            val bitmap = game.imageUtils.getSourceBitmap()
            val cancel = ButtonCancel.findImageWithBitmap(game.imageUtils, sourceBitmap = bitmap) ?: return false
            val labels = LabelSkillDontEvolve.findAll(game.imageUtils, sourceBitmap = bitmap)
            for (point in evolutionPickPoints(labels, evolve, minY = cancel.y - EVOLUTION_LIST_HEIGHT)) {
                game.tap(point.x, point.y)
            }
            val picked = game.imageUtils.getSourceBitmap()
            if (ButtonConfirm.checkDisabled(game.imageUtils, sourceBitmap = picked) == false) {
                MessageLog.i(TAG, "[CAREER COMPLETION] Every Skill Evolution row is picked. Confirming.")
                ButtonConfirm.click(game.imageUtils, sourceBitmap = picked)
                return true
            }
            scrollEvolutionList(towardTop = false)
        }
        return false
    }

    /**
     * Scrolls the Skill Evolution list by one swipe through the middle of the screen.
     *
     * @param towardTop Whether to scroll back toward the first row instead of on to the next ones.
     */
    private fun scrollEvolutionList(towardTop: Boolean) {
        val x = game.imageUtils.displayWidth / 2f
        val middle = game.imageUtils.displayHeight / 2f
        val half = EVOLUTION_SWIPE_DISTANCE / 2
        if (towardTop) game.gestureUtils.swipe(x, middle - half, x, middle + half) else game.gestureUtils.swipe(x, middle + half, x, middle - half)
        game.wait(1.0)
    }
}
