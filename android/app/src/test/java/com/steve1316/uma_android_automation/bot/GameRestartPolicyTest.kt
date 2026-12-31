package com.steve1316.uma_android_automation.bot

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class GameRestartPolicyTest {
    @Nested
    inner class EscalationAndCapsTest {
        @Test
        fun `follows escalating wait schedule and caps at max consecutive restarts`() {
            val policy = GameRestartPolicy()
            val waits = mutableListOf<Int>()
            for (i in 1..MAX_CONSECUTIVE_RESTARTS) {
                val decision = policy.requestRestart("frozen $i")
                assertTrue(decision is RestartDecision.Restart)
                decision as RestartDecision.Restart
                assertEquals(i, decision.consecutiveAttempt)
                assertEquals(i, decision.sessionAttempt)
                waits.add(decision.waitSeconds)
            }
            assertEquals(listOf(10, 15, 25, 40, 60), waits)

            val stopped = policy.requestRestart("frozen 6")
            assertTrue(stopped is RestartDecision.Stop)
        }

        @Test
        fun `clamps wait schedule when maxConsecutive exceeds schedule length`() {
            val policy = GameRestartPolicy(maxConsecutive = 7, maxSession = 10, waitScheduleSec = listOf(5, 10))
            val waits = (1..7).map { (policy.requestRestart("err") as RestartDecision.Restart).waitSeconds }
            assertEquals(listOf(5, 10, 10, 10, 10, 10, 10), waits)
        }

        @Test
        fun `onProgress resets consecutive count while preserving session count`() {
            val policy = GameRestartPolicy(maxConsecutive = 3, maxSession = 5)
            repeat(3) { assertTrue(policy.requestRestart("err") is RestartDecision.Restart) }
            assertTrue(policy.requestRestart("err") is RestartDecision.Stop)

            policy.onProgress()
            assertEquals(0, policy.consecutiveRestarts)
            assertEquals(3, policy.sessionRestarts)

            val fourth = policy.requestRestart("err") as RestartDecision.Restart
            assertEquals(1, fourth.consecutiveAttempt)
            assertEquals(4, fourth.sessionAttempt)
            assertTrue(policy.requestRestart("err") is RestartDecision.Restart)

            val sixth = policy.requestRestart("err")
            assertTrue(sixth is RestartDecision.Stop)
        }
    }

    @Nested
    inner class GuardsTest {
        @Test
        fun `non-restartable dialogs always stop`() {
            val policy = GameRestartPolicy()
            for (dialog in listOf("age_confirmation", "purchase_carats", "application_updated", "purchase_alarm_clock", "data_update")) {
                assertFalse(policy.canRestartDialog(dialog))
                assertTrue(policy.requestRestart("dialog", dialogName = dialog) is RestartDecision.Stop)
            }
        }

        @Test
        fun `restartable dialogs and null dialog allow restart`() {
            val policy = GameRestartPolicy()
            for (dialog in listOf(null, "connection_error", "date_changed", "session_error", "download_error")) {
                assertTrue(policy.canRestartDialog(dialog))
                assertTrue(policy.requestRestart("dialog", dialogName = dialog) is RestartDecision.Restart)
            }
        }

        @Test
        fun `stops when own UI is foreground or bot is stopped`() {
            val policy = GameRestartPolicy()
            assertTrue(policy.requestRestart("lost focus", ownUiForeground = true) is RestartDecision.Stop)
            assertTrue(policy.requestRestart("lost focus", botRunning = false) is RestartDecision.Stop)
            assertEquals(0, policy.sessionRestarts)
        }
    }

    @Nested
    inner class FocusLossClassificationTest {
        private val games = setOf("com.cygames.umamusume")
        private val focusReason = "focus_lost"

        @Test
        fun `recovers on ANR, null, and launcher packages`() {
            assertTrue(shouldAutoRecoverFocusLoss(focusReason, focusReason, "android", "com.android.launcher3", games, false, true))
            assertTrue(shouldAutoRecoverFocusLoss(focusReason, focusReason, null, "com.android.launcher3", games, false, true))
            assertTrue(shouldAutoRecoverFocusLoss(focusReason, focusReason, "com.android.launcher3", "com.android.launcher3", games, false, true))
            assertTrue(shouldAutoRecoverFocusLoss(focusReason, focusReason, "com.bluestacks.home.launcher", null, games, false, true))
            assertTrue(shouldAutoRecoverFocusLoss(focusReason, focusReason, "com.google.android.apps.nexuslauncher", null, games, false, true))
            assertTrue(shouldAutoRecoverFocusLoss(focusReason, focusReason, "com.android.systemui.quickstep", null, games, false, true))
        }

        @Test
        fun `does not recover on user apps, manual pause, game foreground, own UI, or stopped bot`() {
            assertFalse(shouldAutoRecoverFocusLoss(focusReason, focusReason, "com.android.chrome", "com.android.launcher3", games, false, true))
            assertFalse(shouldAutoRecoverFocusLoss("manual pause", focusReason, "android", "com.android.launcher3", games, false, true))
            assertFalse(shouldAutoRecoverFocusLoss(focusReason, focusReason, "com.cygames.umamusume", "com.android.launcher3", games, false, true))
            assertFalse(shouldAutoRecoverFocusLoss(focusReason, focusReason, "android", "com.android.launcher3", games, true, true))
            assertFalse(shouldAutoRecoverFocusLoss(focusReason, focusReason, "android", "com.android.launcher3", games, false, false))
        }
    }
}
