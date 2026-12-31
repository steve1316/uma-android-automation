package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.Trainee
import com.steve1316.uma_scoring.statScore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Campaign scheduled race guard and CAREER_END summary Tests")
class CampaignGuardsAndSummaryTest {
    @Test
    fun `scheduled_race_available guard bails out at configured limit`() {
        assertFalse(shouldBailOutScheduledRaceDialog(0))
        assertFalse(shouldBailOutScheduledRaceDialog(1))
        assertFalse(shouldBailOutScheduledRaceDialog(MAX_SCHEDULED_RACE_CLOSE_ATTEMPTS - 1))
        assertTrue(shouldBailOutScheduledRaceDialog(MAX_SCHEDULED_RACE_CLOSE_ATTEMPTS))
        assertTrue(shouldBailOutScheduledRaceDialog(MAX_SCHEDULED_RACE_CLOSE_ATTEMPTS + 2))
    }

    @Test
    fun `formatCareerEndSummary emits single greppable CAREER_END line`() {
        val stats = Trainee.Companion.Stats(speed = 1179, stamina = 372, power = 928, guts = 517, wit = 689)
        val expectedStatScore = statScore(1179) + statScore(372) + statScore(928) + statScore(517) + statScore(689)
        val line =
            formatCareerEndSummary(
                result = TaskResult.Success(TaskResultCode.TASK_RESULT_COMPLETE, "done"),
                traineeName = "Oguri Cap",
                scenario = "Grandmasters",
                turn = 78,
                fans = 204500,
                stats = stats,
                skillPoints = 1149,
                estRankLabel = "S+",
                estScore = 17800,
            )
        assertEquals(
            "[CAREER_END] result=COMPLETE trainee=Oguri_Cap scenario=Grandmasters turn=78 fans=204500 spd=1179 sta=372 pwr=928 grt=517 wit=689 skillPts=1149 statScore=$expectedStatScore estRank=S+ estScore=17800",
            line,
        )
    }

    @Test
    fun `formatCareerEndSummary omits estRank and estScore when unavailable`() {
        val line =
            formatCareerEndSummary(
                result = TaskResult.Error(TaskResultCode.TASK_RESULT_BREAKPOINT_REACHED, "early"),
                traineeName = "",
                scenario = "",
                turn = null,
                fans = 0,
                stats = Trainee.Companion.Stats(speed = 100, stamina = 100, power = 100, guts = 100, wit = 100),
                skillPoints = 0,
            )
        assertTrue(line.startsWith("[CAREER_END] result=FAIL trainee=unknown scenario=unknown turn=unknown fans=0"))
        assertFalse(line.contains("estRank="))
        assertFalse(line.contains("estScore="))
    }
}
