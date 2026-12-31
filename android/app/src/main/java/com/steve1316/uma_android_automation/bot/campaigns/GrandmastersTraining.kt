package com.steve1316.uma_android_automation.bot.campaigns

import android.graphics.Bitmap
import android.util.Log
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.bot.Training
import com.steve1316.uma_android_automation.types.StatName
import com.steve1316.uma_android_automation.utils.FragmentGem
import com.steve1316.uma_android_automation.utils.Goddess
import com.steve1316.uma_android_automation.utils.InsightFragmentReader
import java.util.Collections

/** A tree with no fragments in it. */
private val EMPTY_SLOTS: List<Goddess?> = List(TREE_SLOTS) { null }

/**
 * The Insight Tree's slots as last read, shared by the home screen and the Training screen.
 *
 * A read holds for the rest of its turn. An absorb empties the tree, so `emptied` drops the read and the next caller reads the screen again.
 */
internal class TreeSlotCache {
    /** The latest slots 1 to 8. Empty before the first read and right after an absorb. */
    @Volatile
    var last: List<Goddess?> = EMPTY_SLOTS
        private set

    /** The turn `last` was read on, or null when it must be read again. */
    private var day: Int? = null

    /**
     * Returns this turn's slots, reading the screen only when the turn has none yet.
     *
     * @param day The current turn.
     * @param read Reads the slots from the screen.
     * @return The slots 1 to 8.
     */
    @Synchronized
    fun slotsFor(day: Int, read: () -> List<Goddess?>): List<Goddess?> {
        if (this.day != day) store(day, read())
        return last
    }

    /**
     * Keeps a fresh read of the slots for the rest of the turn.
     *
     * @param day The turn the slots were read on.
     * @param slots The slots 1 to 8.
     */
    @Synchronized
    fun store(day: Int, slots: List<Goddess?>) {
        last = slots
        this.day = day
    }

    /** Marks the tree as empty after an absorb, so the next caller reads it again. */
    @Synchronized
    fun emptied() {
        last = EMPTY_SLOTS
        day = null
    }
}

/**
 * Whether a facility's gem still needs reading on this frame. A failed read is tried again on the next frame, since another raised facility
 * can leave its gem readable.
 *
 * @param stat The facility whose gem may be read.
 * @param raised The facility raised on this frame, whose own gem is hidden behind its Failure bubble.
 * @param gems The gems read so far this turn, null for a failed read.
 * @return True to read the gem on this frame.
 */
internal fun gemNeedsRead(stat: StatName, raised: StatName, gems: Map<StatName, FragmentGem?>): Boolean = stat != raised && gems[stat] == null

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
        val slots = turnSlots { game.imageUtils.getSourceBitmap() }
        val wisdomPending = grandmasters.treeFullSinceDay != null
        val absorbedToday = grandmasters.lastAbsorbDay == campaign.date.day
        val skip = GrandmastersTreePolicy.shouldSkipSkillHint(grandmasters.treeStateFor(slots, isRaceDay = false), wisdomPending, absorbedToday)
        if (absorbedToday) {
            MessageLog.i(TAG, "[GRANDMASTERS] A Divine Wisdom is active this turn. Scoring the trainings instead of taking the skill hint.")
        } else if (skip && wisdomPending) {
            MessageLog.i(TAG, "[GRANDMASTERS] A Divine Wisdom is waiting. Scoring the trainings so the absorb check runs.")
        } else if (skip) {
            MessageLog.i(TAG, "[GRANDMASTERS] A red-reserved tree needs its next key slot. Scoring the trainings instead of taking the skill hint.")
        }
        return skip
    }

    override fun skillHintsObeyBlacklist(): Boolean = true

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

    override fun shouldRestToPrepareNextTurn(): Boolean {
        // Don't throw away a 2+ rainbow turn just to prep energy for a 7/8 tree.
        if (trainingMap.values.any { it.numRainbow >= 2 }) return false
        val slots = grandmasters.slotCache.last
        val state = grandmasters.treeStateFor(slots, isRaceDay = false)
        if (!GrandmastersTreePolicy.shouldRestForNextWisdom(state)) return false
        val possible = GrandmastersTreePolicy.possibleNextWisdoms(slots).joinToString("/") { it.name }
        MessageLog.i(
            TAG,
            "[GRANDMASTERS] Resting/dating to prepare energy (${state.energy}%) for upcoming $possible Wisdom (7/8 shards).",
        )
        return true
    }

    /**
     * Returns this turn's tree slots, reading them off the Training screen only when the turn has no read yet.
     *
     * @param screen Supplies the Training screen, only called when a read is needed.
     * @return The slots 1 to 8.
     */
    private fun turnSlots(screen: () -> Bitmap): List<Goddess?> = grandmasters.slotCache.slotsFor(campaign.date.day) { InsightFragmentReader.readSlots(screen()) }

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
            turnSlots { sourceBitmap }
            for ((stat, window) in InsightFragmentReader.TRAINING_GEM_WINDOWS) {
                if (!gemNeedsRead(stat, raised, gems)) continue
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
