package com.steve1316.uma_android_automation.bot

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import com.steve1316.automation_library.data.SharedData
import com.steve1316.automation_library.utils.BotHold
import com.steve1316.automation_library.utils.BotService
import com.steve1316.automation_library.utils.FocusWatch
import com.steve1316.automation_library.utils.GameTarget
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.MyAccessibilityService
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.career_setup.CareerSetup
import com.steve1316.uma_android_automation.components.ButtonBack
import com.steve1316.uma_android_automation.components.ButtonCancel
import com.steve1316.uma_android_automation.components.ButtonCareerStartHomeCareer
import com.steve1316.uma_android_automation.components.ButtonClose
import com.steve1316.uma_android_automation.components.ButtonCloseWide
import com.steve1316.uma_android_automation.components.ButtonCompleteCareer
import com.steve1316.uma_android_automation.components.ButtonHomeFullStats
import com.steve1316.uma_android_automation.components.ButtonMenuBarHome
import com.steve1316.uma_android_automation.components.ButtonNext
import com.steve1316.uma_android_automation.components.ButtonRace
import com.steve1316.uma_android_automation.components.ButtonSkip
import com.steve1316.uma_android_automation.components.ButtonViewResults
import com.steve1316.uma_android_automation.components.DialogUtils
import com.steve1316.uma_android_automation.components.IconTrainingEventHorseshoe
import com.steve1316.uma_android_automation.components.LabelGrandmastersWisdomAcquired
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Coordinates ALAS-style automatic game restarts after crashes, ANRs, hangs, or recoverable errors.
 *
 * Uses [GameRestartPolicy] to bound consecutive and session restarts with escalating waits.
 * Wraps every intentional restart sequence in [BotHold.disableMidStepPause] / [BotHold.enableMidStepPause]
 * because `FocusWatch` triggers focus-loss pause on any non-game foreground window.
 */
class GameRestartManager(private val game: Game) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]GameRestartManager"
        private const val GAME_PACKAGE = "com.cygames.umamusume"
        private const val FOCUS_LOSS_CONFIRM_DELAY_SEC = 3L
        private const val COLD_START_TIMEOUT_MS = 120_000L
        private const val COLD_START_POLL_MS = 2_000L
        private const val FORCE_STOP_WAIT_MS = 4_000L
        private const val FORCE_STOP_CONFIRM_WAIT_MS = 2_500L
    }

    val policy: GameRestartPolicy = GameRestartPolicy()

    private val pendingCrashReason = AtomicReference<String?>(null)
    private val scheduler =
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "UAA-FocusLossWatcher").apply { isDaemon = true }
        }

    @Volatile
    private var scheduledCheck: ScheduledFuture<*>? = null

    @Volatile
    private var holdListener: (() -> Unit)? = null

    /** Resets the consecutive restart counter once the bot reaches a known screen and makes progress. */
    fun onProgress() {
        policy.onProgress()
    }

    /** Returns and clears any pending crash/ANR focus-loss reason queued by the watcher. */
    fun consumePendingCrashRecovery(): String? = pendingCrashReason.getAndSet(null)

    /** Subscribes to [BotHold] pauses so crashes to Android launcher / ANR trigger auto-recovery. */
    fun startFocusLossWatcher() {
        if (holdListener != null) return
        val listener: () -> Unit = {
            if (BotHold.pauseState != BotHold.PauseState.NONE &&
                BotHold.pauseReason == BotHold.FOCUS_LOSS_REASON &&
                !OwnUiForeground.isForeground &&
                BotService.isRunning
            ) {
                scheduledCheck?.cancel(false)
                scheduledCheck =
                    scheduler.schedule(
                        { checkFocusLossForCrash() },
                        FOCUS_LOSS_CONFIRM_DELAY_SEC,
                        TimeUnit.SECONDS,
                    )
            }
        }
        holdListener = listener
        BotHold.addListener(listener)
    }

    /** Unsubscribes from [BotHold] and cancels any pending focus-loss inspection. */
    fun stopFocusLossWatcher() {
        scheduledCheck?.cancel(false)
        scheduledCheck = null
        holdListener?.let { BotHold.removeListener(it) }
        holdListener = null
    }

    private fun checkFocusLossForCrash() {
        try {
            if (BotHold.pauseState == BotHold.PauseState.NONE) return
            val fg = safeCurrentForeground()
            val launcher = resolveLauncherPackage()
            val shouldRecover =
                shouldAutoRecoverFocusLoss(
                    pauseReason = BotHold.pauseReason,
                    focusLossReason = BotHold.FOCUS_LOSS_REASON,
                    foregroundPackage = fg,
                    launcherPackage = launcher,
                    gamePackages = UMA_GAME_PACKAGES,
                    ownUiForeground = OwnUiForeground.isForeground,
                    botRunning = BotService.isRunning,
                )
            if (!shouldRecover) return
            if (policy.consecutiveRestarts >= MAX_CONSECUTIVE_RESTARTS || policy.sessionRestarts >= MAX_SESSION_RESTARTS) {
                MessageLog.w(TAG, "[RESTART] Focus lost to ${fg ?: "unknown"}, but restart budget is exhausted (${policy.consecutiveRestarts}/$MAX_CONSECUTIVE_RESTARTS consecutive, ${policy.sessionRestarts}/$MAX_SESSION_RESTARTS session).")
                return
            }
            val reason = "Game lost focus to ${fg ?: "unknown"} (likely crash or ANR)"
            MessageLog.w(TAG, "[RESTART] Auto-recovering from focus loss: $reason")
            pendingCrashReason.set(reason)
            BotHold.resume()
        } catch (e: Exception) {
            MessageLog.w(TAG, "[RESTART] Focus-loss check failed: ${e.message}")
        }
    }

    /**
     * Attempts ALAS-style restart recovery with escalating backoff until the game reaches a
     * recognizable screen or the policy budget is exhausted.
     *
     * @return True when recovery reached Home / Career Setup / an in-progress career screen; false when the bot must stop.
     */
    fun recover(reason: String, dialogName: String? = null): Boolean {
        var currentReason = reason
        var currentDialogName = dialogName
        while (true) {
            when (
                val decision =
                    policy.requestRestart(
                        reason = currentReason,
                        dialogName = currentDialogName,
                        ownUiForeground = OwnUiForeground.isForeground,
                        botRunning = BotService.isRunning,
                    )
            ) {
                is RestartDecision.Stop -> {
                    MessageLog.e(TAG, "[RESTART] Giving up on auto-restart: ${decision.reason}")
                    return false
                }

                is RestartDecision.Restart -> {
                    MessageLog.w(
                        TAG,
                        "[RESTART] Attempt ${decision.consecutiveAttempt}/$MAX_CONSECUTIVE_RESTARTS (session ${decision.sessionAttempt}/$MAX_SESSION_RESTARTS): " +
                            "restarting game after ${decision.waitSeconds}s wait. Reason: $currentReason",
                    )
                    val recovered =
                        try {
                            BotHold.disableMidStepPause()
                            performRestartCycle(decision.waitSeconds)
                        } finally {
                            if (BotService.isRunning) {
                                BotHold.enableMidStepPause(UMA_GAME_PACKAGES)
                            }
                        }
                    if (recovered) {
                        MessageLog.i(TAG, "[RESTART] Cold-start recovery succeeded. Resuming task loop.")
                        return true
                    }
                    if (!BotService.isRunning) throw InterruptedException("Bot stopped during restart recovery.")
                    if (OwnUiForeground.isForeground) {
                        MessageLog.i(TAG, "[RESTART] UAA UI entered foreground during recovery; stopping auto-restart.")
                        return false
                    }
                    currentReason = "Cold-start recovery timed out after ${COLD_START_TIMEOUT_MS / 1000}s"
                    currentDialogName = null
                }
            }
        }
    }

    private fun performRestartCycle(waitSeconds: Int): Boolean {
        closeAnrDialog()
        forceStopGame()
        if (!sleepInterruptible(waitSeconds * 1000L)) return false
        relaunchGame()
        return waitForColdStartRecovery(COLD_START_TIMEOUT_MS)
    }

    private fun closeAnrDialog() {
        if (safeCurrentForeground() != "android") return
        val service = safeAccessibilityService() ?: return
        MessageLog.i(TAG, "[RESTART] Attempting to dismiss ANR dialog.")
        val clicked = clickMatchingNode(service, viewId = "android:id/aerr_close", textMatches = listOf("Close app"))
        if (clicked) {
            sleepInterruptible(800L)
        }
    }

    private fun forceStopGame() {
        val service = safeAccessibilityService()
        var forceStopped = false
        if (service != null) {
            try {
                val settingsIntent =
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$GAME_PACKAGE")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                game.myContext.startActivity(settingsIntent)
                val forceStopClicked = pollAndClickNode(service, FORCE_STOP_WAIT_MS, textMatches = listOf("Force stop"), requireEnabled = true)
                if (forceStopClicked) {
                    val confirmed = pollAndClickNode(service, FORCE_STOP_CONFIRM_WAIT_MS, textMatches = listOf("OK", "Force stop"), requireEnabled = true)
                    forceStopped = confirmed
                    if (confirmed) {
                        MessageLog.i(TAG, "[RESTART] Force-stopped $GAME_PACKAGE via App Info.")
                    }
                }
            } catch (e: Exception) {
                MessageLog.w(TAG, "[RESTART] App Info force-stop failed: ${e.message}")
            } finally {
                try {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                } catch (_: Exception) {
                }
                sleepInterruptible(500L)
            }
        }

        if (!forceStopped) {
            try {
                val am = game.myContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                am?.killBackgroundProcesses(GAME_PACKAGE)
                MessageLog.i(TAG, "[RESTART] Used killBackgroundProcesses fallback for $GAME_PACKAGE.")
            } catch (e: Exception) {
                MessageLog.w(TAG, "[RESTART] killBackgroundProcesses fallback failed: ${e.message}")
            }
        }
    }

    private fun relaunchGame() {
        try {
            val intent =
                game.myContext.packageManager.getLaunchIntentForPackage(GAME_PACKAGE)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
            if (intent != null) {
                game.myContext.startActivity(intent)
                MessageLog.i(TAG, "[RESTART] Relaunched $GAME_PACKAGE with NEW_TASK | CLEAR_TASK.")
                return
            }
        } catch (e: Exception) {
            MessageLog.w(TAG, "[RESTART] Clear-task relaunch failed: ${e.message}")
        }
        val launched = GameTarget.launch(game.myContext)
        MessageLog.i(TAG, "[RESTART] Fallback GameTarget.launch() returned $launched.")
    }

    private fun waitForColdStartRecovery(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!BotService.isRunning) throw InterruptedException("Bot stopped during cold-start recovery.")
            if (OwnUiForeground.isForeground) return false

            val bitmap =
                try {
                    game.imageUtils.getSourceBitmap()
                } catch (e: Exception) {
                    MessageLog.w(TAG, "[RESTART] Screenshot unavailable during cold start: ${e.message}")
                    if (!sleepInterruptible(COLD_START_POLL_MS)) return false
                    continue
                }

            if (game.loadingReason() != null) {
                if (!sleepInterruptible(COLD_START_POLL_MS)) return false
                continue
            }

            // Arrival check: Home, Career Setup, or inside an active career.
            val arrived =
                ButtonMenuBarHome.check(game.imageUtils, sourceBitmap = bitmap) ||
                    ButtonCareerStartHomeCareer.check(game.imageUtils, sourceBitmap = bitmap) ||
                    ButtonHomeFullStats.check(game.imageUtils, sourceBitmap = bitmap) ||
                    IconTrainingEventHorseshoe.check(game.imageUtils, sourceBitmap = bitmap) ||
                    ButtonRace.check(game.imageUtils, sourceBitmap = bitmap) ||
                    ButtonViewResults.check(game.imageUtils, sourceBitmap = bitmap) ||
                    ButtonCompleteCareer.check(game.imageUtils, sourceBitmap = bitmap) ||
                    LabelGrandmastersWisdomAcquired.check(game.imageUtils, sourceBitmap = bitmap) ||
                    CareerSetup.isOutsideCareer(game, bitmap)
            if (arrived) {
                return true
            }

            // Dialog check via getDialog() so dangerous non-restartable BotStopExceptions propagate cleanly.
            val dialog = DialogUtils.getDialog(game.imageUtils, bitmap)
            if (dialog != null) {
                MessageLog.i(TAG, "[RESTART] Handling post-launch dialog \"${dialog.name}\".")
                when (dialog.name) {
                    "continue_career",
                    "download_error",
                    "connection_error",
                    "date_changed",
                    "session_error",
                    -> dialog.ok(game.imageUtils)

                    "account_link",
                    "event_home",
                    -> dialog.close(game.imageUtils)

                    "notices" -> dialog.close(game.imageUtils) || ButtonCloseWide.click(game.imageUtils)

                    else -> dialog.close(game.imageUtils)
                }
                if (!sleepInterruptible(COLD_START_POLL_MS)) return false
                continue
            }

            // Plain post-launch popups (only when neither Back nor Cancel is present).
            val hasBackOrCancel =
                ButtonBack.check(game.imageUtils, sourceBitmap = bitmap) ||
                    ButtonCancel.check(game.imageUtils, sourceBitmap = bitmap)
            if (!hasBackOrCancel) {
                val dismissed =
                    ButtonSkip.click(game.imageUtils, sourceBitmap = bitmap) ||
                        ButtonClose.click(game.imageUtils, sourceBitmap = bitmap) ||
                        ButtonCloseWide.click(game.imageUtils, sourceBitmap = bitmap) ||
                        ButtonNext.click(game.imageUtils, sourceBitmap = bitmap)
                if (dismissed) {
                    if (!sleepInterruptible(COLD_START_POLL_MS)) return false
                    continue
                }
            }

            // Splash / "TAP TO START" screen: tap center without waiting on loading checks.
            val cx = SharedData.displayWidth * 0.5
            val cy = SharedData.displayHeight * 0.5
            if (cx > 0.0 && cy > 0.0) {
                game.tap(cx, cy, ignoreWaiting = true)
            }
            if (!sleepInterruptible(COLD_START_POLL_MS)) return false
        }
        return false
    }

    private fun sleepInterruptible(durationMs: Long): Boolean {
        var remaining = durationMs
        while (remaining > 0L) {
            if (!BotService.isRunning) throw InterruptedException("Bot stopped during restart wait.")
            if (OwnUiForeground.isForeground) return false
            val chunk = minOf(250L, remaining)
            try {
                Thread.sleep(chunk)
            } catch (e: InterruptedException) {
                throw e
            }
            remaining -= chunk
        }
        return true
    }

    private fun pollAndClickNode(
        service: AccessibilityService,
        timeoutMs: Long,
        textMatches: List<String>,
        requireEnabled: Boolean = false,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!BotService.isRunning) throw InterruptedException("Bot stopped during App Info force-stop.")
            if (clickMatchingNode(service, viewId = null, textMatches = textMatches, requireEnabled = requireEnabled)) {
                return true
            }
            try {
                Thread.sleep(250L)
            } catch (e: InterruptedException) {
                throw e
            }
        }
        return false
    }

    private fun clickMatchingNode(
        service: AccessibilityService,
        viewId: String?,
        textMatches: List<String>,
        requireEnabled: Boolean = false,
    ): Boolean {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        try {
            service.rootInActiveWindow?.let { roots.add(it) }
            service.windows?.forEach { window ->
                window.root?.let { root -> roots.add(root) }
            }
            val lowerTexts = textMatches.map { it.lowercase() }
            for (root in roots) {
                val found = findNode(root, viewId, lowerTexts, requireEnabled)
                if (found != null) {
                    val target = firstClickableAncestor(found) ?: continue
                    val clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    if (clicked) return true
                }
            }
        } catch (_: Exception) {
        }
        return false
    }

    private fun findNode(
        node: AccessibilityNodeInfo?,
        viewId: String?,
        lowerTexts: List<String>,
        requireEnabled: Boolean,
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        if (!requireEnabled || node.isEnabled) {
            val idMatch = viewId != null && node.viewIdResourceName == viewId
            val textVal = node.text?.toString()?.trim()?.lowercase()
            val descVal = node.contentDescription?.toString()?.trim()?.lowercase()
            val textMatch = lowerTexts.any { target -> textVal == target || descVal == target }
            if (idMatch || textMatch) return node
        }
        for (i in 0 until node.childCount) {
            val childMatch = findNode(node.getChild(i), viewId, lowerTexts, requireEnabled)
            if (childMatch != null) return childMatch
        }
        return null
    }

    private fun firstClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable && current.isEnabled) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun resolveLauncherPackage(): String? =
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            game.myContext.packageManager
                .resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?.packageName
        } catch (_: Exception) {
            null
        }

    private fun safeCurrentForeground(): String? =
        try {
            MyAccessibilityService.currentForeground() ?: FocusWatch.foregroundPackage
        } catch (_: Exception) {
            FocusWatch.foregroundPackage
        }

    private fun safeAccessibilityService(): MyAccessibilityService? =
        try {
            MyAccessibilityService.getInstance()
        } catch (_: Exception) {
            null
        }
}
