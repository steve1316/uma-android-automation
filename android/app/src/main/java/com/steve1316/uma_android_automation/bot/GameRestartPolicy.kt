package com.steve1316.uma_android_automation.bot

/** Maximum consecutive restarts without reaching a known screen before stopping the bot. */
const val MAX_CONSECUTIVE_RESTARTS = 5

/** Maximum total automatic restarts allowed within one continuous bot session. */
const val MAX_SESSION_RESTARTS = 10

/** Escalating backoff waits (seconds) between consecutive restart attempts (clamped to the last entry). */
val RESTART_WAIT_SECONDS: List<Int> = listOf(10, 15, 25, 40, 60)

/** Dialogs that must never be bypassed by an automatic game restart (spending, updates, age gates). */
val NON_RESTARTABLE_DIALOGS: Set<String> =
    setOf(
        "age_confirmation",
        "purchase_carats",
        "application_updated",
        "purchase_alarm_clock",
        "data_update",
    )

/** Outcome of asking [GameRestartPolicy] whether an automatic game restart should run. */
sealed class RestartDecision {
    /** Restart the game after waiting [waitSeconds]. */
    data class Restart(
        val waitSeconds: Int,
        val consecutiveAttempt: Int,
        val sessionAttempt: Int,
    ) : RestartDecision()

    /** Do not restart; stop the bot with [reason]. */
    data class Stop(val reason: String) : RestartDecision()
}

/**
 * Pure JVM policy implementing ALAS-style bounded automatic restarts with escalating waits.
 *
 * Consecutive attempts reset once the bot makes real progress ([onProgress]), while the session total
 * stays capped across the whole run so a flapping game cannot loop forever.
 */
class GameRestartPolicy(
    private val maxConsecutive: Int = MAX_CONSECUTIVE_RESTARTS,
    private val maxSession: Int = MAX_SESSION_RESTARTS,
    private val waitScheduleSec: List<Int> = RESTART_WAIT_SECONDS,
) {
    /** Number of restarts attempted since the last known-screen progress. */
    var consecutiveRestarts: Int = 0
        private set

    /** Total number of restarts attempted in the current continuous bot session. */
    var sessionRestarts: Int = 0
        private set

    /** Returns true if [dialogName] is safe to recover via automatic restart. */
    fun canRestartDialog(dialogName: String?): Boolean = dialogName == null || dialogName !in NON_RESTARTABLE_DIALOGS

    /** Resets the consecutive restart counter after meaningful progress (preserving [sessionRestarts]). */
    fun onProgress() {
        consecutiveRestarts = 0
    }

    /** Evaluates whether to perform an automatic restart or stop the bot. */
    fun requestRestart(
        reason: String,
        dialogName: String? = null,
        ownUiForeground: Boolean = false,
        botRunning: Boolean = true,
    ): RestartDecision {
        if (!botRunning) {
            return RestartDecision.Stop("Bot is no longer running; skipping restart ($reason).")
        }
        if (ownUiForeground) {
            return RestartDecision.Stop("UAA UI is in the foreground; skipping restart ($reason).")
        }
        if (!canRestartDialog(dialogName)) {
            return RestartDecision.Stop("Dialog \"$dialogName\" is non-restartable; stopping bot ($reason).")
        }
        if (consecutiveRestarts >= maxConsecutive) {
            return RestartDecision.Stop("Reached consecutive restart limit ($maxConsecutive) without progress. Last reason: $reason")
        }
        if (sessionRestarts >= maxSession) {
            return RestartDecision.Stop("Reached session restart limit ($maxSession). Last reason: $reason")
        }

        val waitSec =
            if (waitScheduleSec.isEmpty()) {
                0
            } else {
                waitScheduleSec[consecutiveRestarts.coerceAtMost(waitScheduleSec.lastIndex)]
            }
        consecutiveRestarts++
        sessionRestarts++
        return RestartDecision.Restart(
            waitSeconds = waitSec,
            consecutiveAttempt = consecutiveRestarts,
            sessionAttempt = sessionRestarts,
        )
    }

    /** Clears both consecutive and session restart counters. */
    fun resetAll() {
        consecutiveRestarts = 0
        sessionRestarts = 0
    }
}

/**
 * Pure check for whether a focus-loss pause looks like a game crash, ANR, or drop to the home launcher
 * rather than the user intentionally switching to another app or UAA itself.
 */
internal fun shouldAutoRecoverFocusLoss(
    pauseReason: String?,
    focusLossReason: String,
    foregroundPackage: String?,
    launcherPackage: String?,
    gamePackages: Set<String>,
    ownUiForeground: Boolean,
    botRunning: Boolean,
): Boolean {
    if (!botRunning || ownUiForeground || pauseReason != focusLossReason) return false
    if (foregroundPackage != null && foregroundPackage in gamePackages) return false
    if (foregroundPackage == null || foregroundPackage == "android") return true
    if (launcherPackage != null && foregroundPackage == launcherPackage) return true
    val lower = foregroundPackage.lowercase()
    return lower.contains("launcher") || lower.contains("trebuchet") || lower.contains("quickstep")
}
