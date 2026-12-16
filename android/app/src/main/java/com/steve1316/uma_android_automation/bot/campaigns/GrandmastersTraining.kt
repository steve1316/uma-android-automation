package com.steve1316.uma_android_automation.bot.campaigns

import android.graphics.Bitmap
import android.util.Log
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.bot.Training
import com.steve1316.uma_android_automation.types.StatName
import com.steve1316.uma_android_automation.utils.FragmentGem
import com.steve1316.uma_android_automation.utils.InsightFragmentReader
import java.util.Collections

/**
 * Grandmasters-specific Training subclass. The standard facility buttons match this scenario's Training screen, so only the
 * Insight Fragment reading and steering is added on top of the base scoring.
 *
 * @property game The [Game] instance for interacting with the game state.
 * @property campaign The [Campaign] instance for accessing campaign state.
 */
class GrandmastersTraining(game: Game, campaign: Campaign) : Training(game, campaign) {
    /** The campaign as Grandmasters. A getter, since the campaign is still initializing when this class is built. */
    private val grandmasters: Grandmasters
        get() = campaign as Grandmasters

    /** Each facility's gem this turn. A facility's gem is only readable while another facility is raised, so it fills in across the analyses. */
    private val gems: MutableMap<StatName, FragmentGem?> = Collections.synchronizedMap(mutableMapOf())

    /** The turn `gems` belongs to. */
    @Volatile private var readDay: Int = -1

    override fun runExtraTrainingAnalysis(result: TrainingAnalysisResult, sourceBitmap: Bitmap, singleTraining: Boolean) {
        Thread {
            try {
                readGems(result.name, sourceBitmap)
            } catch (e: Exception) {
                Log.e(TAG, "[ERROR] Error reading Grandmasters fragment gems: ${e.stackTraceToString()}")
            } finally {
                result.latch.countDown()
            }
        }.start()
    }

    override fun scoreTraining(config: TrainingConfig, option: TrainingOption): Double = super.scoreTraining(config, option) * (1.0 + steeringBonus(option.name))

    override fun getExtraLogFields(training: TrainingOption): List<String> {
        val gem = gems[training.name] ?: return emptyList()
        val type = gem.type?.name ?: "unknown type"
        return listOf("Fragment: ${gem.goddess} $type${if (gem.isDouble) " x2" else ""}, steering ${"%+.0f".format(steeringBonus(training.name) * 100)}%")
    }

    override fun skipSkillHintPriority(): Boolean {
        // The home screen only reads the tree on some turns, so this reads it off the Training screen when the turn has no read yet.
        val slots = grandmasters.slotCache.slotsFor(campaign.date.day) { InsightFragmentReader.readSlots(game.imageUtils.getSourceBitmap()) }
        val wisdomPending = grandmasters.treeFullSinceDay != null
        val skip = GrandmastersTreePolicy.shouldSkipSkillHint(grandmasters.treeStateFor(slots, isRaceDay = false), wisdomPending)
        if (skip && wisdomPending) {
            MessageLog.i(TAG, "[GRANDMASTERS] A Divine Wisdom is waiting. Scoring the trainings so the absorb check runs.")
        } else if (skip) {
            MessageLog.i(TAG, "[GRANDMASTERS] A red-reserved tree needs its next key slot. Scoring the trainings instead of taking the skill hint.")
        }
        return skip
    }

    override fun onTrainingsAnalyzed(): Boolean {
        val bestSupports = trainingMap.values.maxOfOrNull { it.relationshipBars.size } ?: 0
        val absorbed = grandmasters.considerAbsorbing(game.imageUtils.getSourceBitmap(), isRaceDay = false, point = AbsorbPoint.TRAINING, bestSupports = bestSupports)
        if (absorbed) {
            // The absorb turn drops no fragments, so the gems read before it no longer apply.
            gems.clear()
            MessageLog.i(TAG, "[GRANDMASTERS] Re-analyzing the trainings after absorbing on the Training screen.")
        }
        return absorbed
    }

    /**
     * Reads every facility's gem except the raised one, whose colour ring catches the blue Failure bubble, plus the tree slots once per turn.
     *
     * @param raised The facility being analyzed, which is raised on this screenshot.
     * @param sourceBitmap The Training screen with `raised` selected.
     */
    private fun readGems(raised: StatName, sourceBitmap: Bitmap) {
        synchronized(gems) {
            val day = campaign.date.day
            if (day != readDay) {
                gems.clear()
                readDay = day
            }
            grandmasters.slotCache.slotsFor(day) { InsightFragmentReader.readSlots(sourceBitmap) }
            for ((stat, window) in InsightFragmentReader.TRAINING_GEM_WINDOWS) {
                if (stat == raised || gems.containsKey(stat)) continue
                gems[stat] = InsightFragmentReader.readGem(game.myContext, sourceBitmap, window)
            }
        }
    }

    /**
     * Values a facility's gem for steering the tree toward the target goddess.
     *
     * @param stat The facility.
     * @return The bonus as a fraction of the training score, 0 when the gem is unknown.
     */
    private fun steeringBonus(stat: StatName): Double {
        val gem = gems[stat] ?: return 0.0
        val currentSlots = grandmasters.slotCache.last
        val state = grandmasters.treeStateFor(currentSlots, isRaceDay = false)
        return GrandmastersTreePolicy.steeringBonus(currentSlots, GrandmastersTreePolicy.targetGoddess(state), gem, GrandmastersTreePolicy.isRedReserved(state))
    }
}
