package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.utils.FragmentGem
import com.steve1316.uma_android_automation.utils.Goddess
import net.ricecode.similarity.LevenshteinDistanceStrategy
import net.ricecode.similarity.StringSimilarityServiceImpl
import kotlin.math.ceil

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Constants

/** Slots in an Insight Tree. */
internal const val TREE_SLOTS = 8

/** Average fragments gained per turn: 88 fragments over about 58 gathering turns in the manual run. */
private const val FRAGMENTS_PER_TURN = 1.5

/** Turns a fresh tree needs before it can be absorbed: one absorb turn plus ceil(8 / 1.5) = 6 gathering turns. */
private val NEXT_TREE_TURNS = 1 + ceil(TREE_SLOTS / FRAGMENTS_PER_TURN).toInt()

/** Year-end gates: the Late December turn and the Insight Level every goddess needs by then for its year-end reward. */
private val GATES = listOf(24 to 1, 48 to 2, 72 to 3)

/**
 * Late December race days of Classic and Senior, where a red Wisdom's race bonus lifts the year-end race rewards, each with the most turns a red may
 * wait for it. A full tree blocks new fragments, and a new tree fills in about 6 turns, so a longer wait costs a whole Wisdom.
 */
private val RED_GATES = mapOf(48 to 2, 72 to 3)

/** First turn of Senior Year (Late Dec of Classic is turn 48). */
private const val SENIOR_YEAR_START = 49

/** First turn of the final phase. */
private const val FINAL_PHASE_START = 73

/** The final race day, where a red Wisdom's race bonus lifts the final's rewards. */
private const val FINAL_DAY = 78

/** From this turn every Wisdom except a red saved for the final is absorbed, since turn 77's level counts for Those Who Ran Before. */
private const val ALWAYS_ABSORB_DAY = 77

/** Most fragments one turn can give, a double. */
private const val MAX_FRAGMENTS_PER_TURN = 2

/** The Insight Level that turns the Those Who Ran Before skill hint gold. */
private const val GOLD_HINT_LEVEL = 4

/** Turns a full tree may wait. A blue or yellow is then absorbed on the next training turn or race day, and an unreserved red right away. */
private const val MAX_HOLD = 1

/** Turns a full blue or yellow tree may wait before it is absorbed even on a turn that may not train. */
private const val MAX_HOLD_WITHOUT_TRAINING = 2

/** An unreserved red Wisdom waits until energy is at most this, so its +50 energy is not wasted. */
private const val RED_ENERGY_MAX = 60

/** Energy band at 7/8 shards where a physical training would push the trainee into rest range right before a Blue/Yellow Wisdom turn. */
private const val PREPARE_WISDOM_MIN_ENERGY = 35
private const val PREPARE_WISDOM_MAX_ENERGY = 58

/** Supports on the best facility that make a blue or yellow Wisdom worth absorbing on the Training screen. */
private const val GOOD_SUPPORTS = 2

/** Highest Insight Level. */
private const val MAX_LEVEL = 5

/** Steering bonus for a target-coloured fragment landing in slot 1 or 5, as a fraction of the training score. */
private const val KEY_SLOT_BONUS = 0.10

/** Steering penalty for another colour landing in slot 1 or 5. */
private const val KEY_SLOT_PENALTY = 0.05

/** `KEY_SLOT_BONUS` while red is reserved for a Late December race day. Missing that red costs the year-end race's +35%, so it outweighs most picks. */
private const val RESERVED_KEY_SLOT_BONUS = 0.25

/** `KEY_SLOT_PENALTY` while red is reserved for a Late December race day or the final. */
private const val RESERVED_KEY_SLOT_PENALTY = 0.10

/** Steering bonus for a target-coloured fragment once slots 1 and 5 can no longer both hold the target. */
private const val MAJORITY_BONUS = 0.04

/** Steering bonus for an "x2" gem, which fills the tree faster. */
private const val DOUBLE_BONUS = 0.03

/** Slot indices 0 and 4 (slots 1 and 5) lock the Wisdom's colour when they match. */
private val KEY_SLOTS = setOf(0, 4)

/** Tie order for the final phase and Those Who Ran Before. */
private val STRENGTH_ORDER = listOf(Goddess.BLUE, Goddess.RED, Goddess.YELLOW)

/** Priority among goddesses short of a year-end gate, and the default target. */
private val GATE_ORDER = listOf(Goddess.BLUE, Goddess.YELLOW, Goddess.RED)

/** Row order of "Those Who Ran Before", seen on device 2026-12-02: Godolphin Barb, Darley Arabian, Byerley Turk. Used when OCR reads no row. */
private val THOSE_WHO_RAN_BEFORE_ORDER = listOf(Goddess.BLUE, Goddess.RED, Goddess.YELLOW)

/** The words of each goddess's name in event option labels. */
private val GODDESS_NAME_WORDS =
    mapOf(
        "GODOLPHIN" to Goddess.BLUE,
        "BARB" to Goddess.BLUE,
        "DARLEY" to Goddess.RED,
        "ARABIAN" to Goddess.RED,
        "BYERLEY" to Goddess.YELLOW,
        "TURK" to Goddess.YELLOW,
    )

/** OCR words this long may be one letter off a name word. Shorter ones like "BARB" must match exactly, or "TURN" would read as "TURK". */
private const val FUZZY_WORD_LENGTH = 6

/** Edit-distance similarity for OCR'd name words. */
private val WORD_SIMILARITY = StringSimilarityServiceImpl(LevenshteinDistanceStrategy())

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Types

/** The three goddesses' Insight Levels, 0 to 5. */
data class InsightLevels(
    /** Godolphin Barb's level. */
    val blue: Int,
    /** Darley Arabian's level. */
    val red: Int,
    /** Byerley Turk's level. */
    val yellow: Int,
) {
    /**
     * Gets one goddess's level.
     *
     * @param goddess The goddess.
     * @return Her level.
     */
    fun of(goddess: Goddess): Int =
        when (goddess) {
            Goddess.BLUE -> blue
            Goddess.RED -> red
            Goddess.YELLOW -> yellow
        }

    /**
     * Raises one goddess's level by one, as absorbing her Wisdom does.
     *
     * @param goddess The goddess whose Wisdom was absorbed.
     * @return The new levels, capped at 5.
     */
    fun bumped(goddess: Goddess): InsightLevels =
        when (goddess) {
            Goddess.BLUE -> copy(blue = (blue + 1).coerceAtMost(MAX_LEVEL))
            Goddess.RED -> copy(red = (red + 1).coerceAtMost(MAX_LEVEL))
            Goddess.YELLOW -> copy(yellow = (yellow + 1).coerceAtMost(MAX_LEVEL))
        }
}

/** Everything the tree policy needs about the current turn. */
data class TreeState(
    /** The current turn, 1 to 78. */
    val day: Int,
    /** Slots 1 to 8, each a goddess or null when empty. */
    val slots: List<Goddess?>,
    /** The three Insight Levels. */
    val levels: InsightLevels,
    /** The trainee's energy. */
    val energy: Int,
    /** Whether this is a race day, when no fragments drop either way. */
    val isRaceDay: Boolean,
    /** Turns the full tree has waited, counted from the first turn the bot saw it full. */
    val turnsHeld: Int,
    /** Whether the next Late December has a career race. Without one, a reserved red is absorbed the turn before. */
    val lateDecHasCareerRace: Boolean = true,
)

/** Where an absorb decision is made. */
enum class AbsorbPoint {
    /** The home screen, before choosing the turn's action. */
    HOME,

    /** The Training screen, after the facilities are read. */
    TRAINING,

    /** The home screen, right before a career race or an extra race. */
    RACE,
}

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Policy

/**
 * The Grandmasters Insight Tree decisions, kept free of screen access so they can be unit tested: which goddess's colour to steer slots 1 and 5
 * toward, what a gem is worth for that, when to absorb a full tree, and the scenario event picks. See HOW_IT_WORKS.md section 13.2.
 */
object GrandmastersTreePolicy {
    /**
     * Picks the goddess whose colour slots 1 and 5 should get.
     *
     * @param state The current tree state.
     * @return The target goddess.
     */
    fun targetGoddess(state: TreeState): Goddess {
        if (isRedReserved(state)) return Goddess.RED
        if (state.day >= FINAL_PHASE_START || isGoldHintTree(state)) return strongestBelowMax(state.levels)

        // Otherwise fill the next year-end gate. Red counts one level ahead before a red gate, since its reserved Wisdom will cover it.
        val (gate, need) = GATES.firstOrNull { state.day <= it.first } ?: return GATE_ORDER.first()
        return GATE_ORDER.firstOrNull { goddess -> state.levels.of(goddess) + (if (goddess == Goddess.RED && gate in RED_GATES) 1 else 0) < need } ?: GATE_ORDER.first()
    }

    /**
     * Whether this tree is reserved for red: it should fill close enough to a Late December race day to wait for it, or in time for the final race.
     *
     * @param state The current tree state.
     * @return True when the tree should become a red Wisdom.
     */
    fun isRedReserved(state: TreeState): Boolean {
        val absorbDay = estimatedAbsorbDay(state)
        if (RED_GATES.any { (gate, maxHold) -> state.day <= gate && absorbDay in (gate - maxHold)..gate }) return true
        return canFillForFinal(state) && !isGoldHintTree(state)
    }

    /**
     * Whether the skill hint shortcut should step aside this turn, so the trainings are scored with the tree steering. That is the case while a
     * Divine Wisdom waits, since the Training-screen absorb check only runs after the scoring. It is also the case while the tree is reserved for
     * red and the next fragment, or a double from slot 4, lands in slot 1 or 5. The last case is the turn a Wisdom was absorbed, when the best
     * training pays the most.
     *
     * @param state The current tree state.
     * @param wisdomPending Whether a Divine Wisdom is ready and waiting to be absorbed.
     * @param absorbedToday Whether a Divine Wisdom was absorbed this turn.
     * @return True to skip the skill hint shortcut.
     */
    fun shouldSkipSkillHint(state: TreeState, wisdomPending: Boolean = false, absorbedToday: Boolean = false): Boolean {
        if (wisdomPending || absorbedToday) return true
        val next = state.slots.indexOfFirst { it == null }
        return next >= 0 && isRedReserved(state) && (next in KEY_SLOTS || next + 1 in KEY_SLOTS)
    }

    /**
     * Names the colour a full tree's Divine Wisdom will have. Only the colours of slots 1 and 5 can win, and the one with more fragments in the tree
     * does. Slots 1 and 5 of one colour lock it.
     *
     * @param slots Slots 1 to 8, from `InsightFragmentReader.readSlots`.
     * @return The colour, or null on a tie or when a key slot is empty.
     */
    fun wisdomColour(slots: List<Goddess?>): Goddess? {
        val first = slots.getOrNull(0) ?: return null
        val fifth = slots.getOrNull(4) ?: return null
        if (first == fifth) return first
        val firstCount = slots.count { it == first }
        val fifthCount = slots.count { it == fifth }
        return when {
            firstCount > fifthCount -> first
            fifthCount > firstCount -> fifth
            else -> null
        }
    }

    /**
     * Returns the set of Wisdom colours still reachable when exactly one slot (slot 8) remains empty.
     * Returns empty if fewer/more than one slot is empty or either key slot (1 or 5) was not read.
     */
    fun possibleNextWisdoms(slots: List<Goddess?>): Set<Goddess> {
        if (slots.size != TREE_SLOTS || slots.count { it == null } != 1) return emptySet()
        val first = slots[0] ?: return emptySet()
        val fifth = slots[4] ?: return emptySet()
        if (first == fifth) return setOf(first)
        val firstCount = slots.count { it == first }
        val fifthCount = slots.count { it == fifth }
        return when {
            firstCount > fifthCount + 1 -> setOf(first)
            fifthCount > firstCount + 1 -> setOf(fifth)
            else -> setOf(first, fifth)
        }
    }

    /**
     * True when the tree is at 7/8 shards, energy is in the danger band (35..58) where a physical training would force a rest on the Wisdom turn,
     * and Blue or Yellow Wisdom is still possible next turn. Guaranteed Red Wisdom returns false since Red restores +50 energy itself.
     */
    fun shouldRestForNextWisdom(state: TreeState): Boolean {
        if (state.isRaceDay || state.day >= RED_GATES.keys.max()) return false
        if (state.energy !in PREPARE_WISDOM_MIN_ENERGY..PREPARE_WISDOM_MAX_ENERGY) return false
        val possible = possibleNextWisdoms(state.slots)
        return Goddess.BLUE in possible || Goddess.YELLOW in possible
    }

    /**
     * Human-readable label explaining why a ready Divine Wisdom has a given colour (or null). Distinguishes a true 50/50 tie between
     * slots 1 and 5 from an incomplete hidden panel or an unread key slot.
     *
     * @param slots Slots 1 to 8, from `InsightFragmentReader.readSlots`.
     * @param wisdom The resolved colour from [wisdomColour], or null when unresolved.
     * @param panelHidden Whether the Fragments panel was hidden on this screen (final race day).
     * @return A concise log label describing the colour or reason it is unresolved.
     */
    fun describeWisdomColour(slots: List<Goddess?>, wisdom: Goddess?, panelHidden: Boolean = false): String {
        if (wisdom != null) return wisdom.name
        if (panelHidden && null in slots) return "hidden panel (incomplete slots)"
        val first = slots.getOrNull(0)
        val fifth = slots.getOrNull(4)
        if (first != null && fifth != null && first != fifth && slots.count { it == first } == slots.count { it == fifth }) {
            return "tie (${first.name}/${fifth.name})"
        }
        return "unknown colour"
    }

    /**
     * Whether a tree of unknown colour could still give a red Wisdom: slot 1 or 5 holds red, or was not read.
     *
     * @param slots Slots 1 to 8, from `InsightFragmentReader.readSlots`.
     * @return True when red is possible.
     */
    private fun mayBeRed(slots: List<Goddess?>): Boolean = KEY_SLOTS.any { slots[it] == null || slots[it] == Goddess.RED }

    /**
     * Values an action's fragment for steering the tree, as a fraction of the training score. The fragment lands in the next free slot, or the next
     * two for a double.
     *
     * @param slots Slots 1 to 8, from `InsightFragmentReader.readSlots`.
     * @param target The target goddess, from `targetGoddess`.
     * @param gem The action's gem, or null when it shows none.
     * @param redReserved Whether the tree is reserved for red, from `isRedReserved`. A red target then weighs the key slots more.
     * @return The bonus, negative when the fragment would spoil a key slot.
     */
    fun steeringBonus(slots: List<Goddess?>, target: Goddess, gem: FragmentGem?, redReserved: Boolean = false): Double {
        val next = slots.indexOfFirst { it == null }
        if (gem == null || next == -1) return 0.0
        val highStakes = redReserved && target == Goddess.RED
        val keyBonus = if (highStakes) RESERVED_KEY_SLOT_BONUS else KEY_SLOT_BONUS
        val keyPenalty = if (highStakes) RESERVED_KEY_SLOT_PENALTY else KEY_SLOT_PENALTY

        val doubleBonus = if (gem.isDouble) DOUBLE_BONUS else 0.0
        // Once slots 1 and 5 match, the colour is locked and only the fill speed matters.
        if (slots[0] != null && slots[0] == slots[4]) return doubleBonus

        val keyReachable = KEY_SLOTS.all { slots[it] == null || slots[it] == target }
        // With the key slots split, only their two colours can win, so more fragments only help a target that holds one of them.
        val targetHoldsKey = KEY_SLOTS.any { slots[it] == target }
        val landings = if (gem.isDouble) listOf(next, next + 1) else listOf(next)
        return doubleBonus +
            landings
                .filter { it < TREE_SLOTS }
                .sumOf { index ->
                    when {
                        index in KEY_SLOTS -> if (gem.goddess == target) keyBonus else -keyPenalty
                        !keyReachable && targetHoldsKey && gem.goddess == target -> MAJORITY_BONUS
                        else -> 0.0
                    }
                }
    }

    /**
     * Decides whether to absorb the ready Divine Wisdom now. Call it only while a Wisdom is ready.
     *
     * @param state The current tree state.
     * @param wisdom The Wisdom's colour, from `wisdomColour`, or null when unknown. An unknown colour that may be red goes when a red would not be wasted or in a red
     *   run-up. Any other follows the blue and yellow rule.
     * @param point Where the decision is made.
     * @param bestSupports Supports on the best facility, for a decision on the Training screen. It is 0 when no facility can be trained.
     * @param maxWaitTurns Maximum turns a full tree may wait before forcing absorption: 0 = never wait, 1 = 1 turn max, 2 = 2 turns max.
     * @return True to absorb now.
     */
    fun shouldAbsorb(
        state: TreeState,
        wisdom: Goddess?,
        point: AbsorbPoint,
        bestSupports: Int = 0,
        maxWaitTurns: Int = MAX_HOLD_WITHOUT_TRAINING,
    ): Boolean {
        val maxWait = maxWaitTurns.coerceIn(0, MAX_HOLD_WITHOUT_TRAINING)
        if (maxWait == 0 || state.turnsHeld >= maxWait) return true

        val heldTooLong = state.turnsHeld >= minOf(MAX_HOLD, maxWait)
        val redNotWasted = state.energy <= RED_ENERGY_MAX || state.isRaceDay || heldTooLong

        // A red in the final phase waits for the final race, unless it brings the first goddess to the gold hint level.
        if (wisdom == Goddess.RED && state.day >= FINAL_PHASE_START) {
            val reachesGoldHint = state.levels.red == GOLD_HINT_LEVEL - 1 && maxOf(state.levels.blue, state.levels.yellow) < GOLD_HINT_LEVEL
            return state.day >= FINAL_DAY || (reachesGoldHint && (redNotWasted || state.day >= ALWAYS_ABSORB_DAY))
        }
        if (state.day >= ALWAYS_ABSORB_DAY) return true

        // In the two trees before a red race day, holding a Wisdom eats the turns the red tree after it needs. On the day itself the level still counts.
        val redRunUp = RED_GATES.keys.any { state.day <= it && it - state.day < 2 * NEXT_TREE_TURNS }

        // The red-gate wait is skipped, since the colour may as well be blue. The run-up still wins, since a late red tree costs more than energy.
        if (wisdom == null && mayBeRed(state.slots)) return redNotWasted || redRunUp

        if (wisdom == Goddess.RED) {
            // A red waits for its Late December race day, or the turn before when that day has no career race. The wait counts from the turn the
            // tree was seen full, so a red that filled too early never drifts into the window.
            val readyDay = state.day - state.turnsHeld
            val gate = RED_GATES.entries.firstOrNull { (gate, maxHold) -> state.day <= gate && gate - readyDay <= minOf(maxHold, maxWait) }?.key ?: return redNotWasted
            return state.day >= (if (state.lateDecHasCareerRace) gate else gate - 1)
        }

        // A blue or yellow only pays on a turn that trains, so the home screen leaves it to the Training screen and holds it through one race.
        // In Senior Year's red run-up, hold for 1 turn when nothing is trainable so resting does not waste the Wisdom; Classic Year discards it to protect the turn-48 red tree.
        val runUpAbsorb = redRunUp && (state.day < SENIOR_YEAR_START || bestSupports > 0 || heldTooLong)
        return when {
            point == AbsorbPoint.TRAINING -> bestSupports >= GOOD_SUPPORTS || (heldTooLong && bestSupports > 0) || state.turnsHeld >= maxWait || runUpAbsorb
            point == AbsorbPoint.RACE || state.isRaceDay -> state.day in RED_GATES.keys || heldTooLong
            else -> state.turnsHeld >= maxWait
        }
    }

    /**
     * Picks the option of "A Change of Pace with the Goddesses": 1 red, 2 blue, 3 yellow fragment, or option 1 (SP) with a full tree.
     *
     * @param state The current tree state.
     * @return The 0-based option index.
     */
    fun changeOfPaceOption(state: TreeState): Int {
        if (state.slots.none { it == null }) return 0
        return optionOf(targetGoddess(state))
    }

    /**
     * Names the goddess an event option label refers to, allowing one wrong letter in the longer name words.
     *
     * @param text The OCR'd option label.
     * @return The goddess, or null when the label names none.
     */
    fun goddessFromOptionLabel(text: String): Goddess? {
        val words = text.uppercase().split(Regex("\\s+")).map { word -> word.filter { it.isLetterOrDigit() } }.filter { it.isNotEmpty() }
        for (word in words) {
            for ((name, goddess) in GODDESS_NAME_WORDS) {
                if (word == name) return goddess
                if (word.length >= FUZZY_WORD_LENGTH && WORD_SIMILARITY.score(word, name) >= 1.0 - 1.0 / maxOf(word.length, name.length)) return goddess
            }
        }
        return null
    }

    /**
     * Picks the row for "Those Who Ran Before": the goddess with the highest Insight Level, ties blue > red > yellow. When exactly one row is
     * unreadable, it holds the goddess no other row names. When the target is still not found, the row order seen on device is assumed.
     *
     * @param rows Each option row's goddess from top to bottom, from `goddessFromOptionLabel`, null where OCR read no name.
     * @param levels The three Insight Levels.
     * @return The 0-based option index.
     */
    fun thoseWhoRanBeforeOption(rows: List<Goddess?>, levels: InsightLevels): Int {
        val target = STRENGTH_ORDER.maxBy { levels.of(it) }
        val named = rows.indexOf(target)
        if (named >= 0) return named
        val unread = rows.indices.filter { rows[it] == null }
        if (unread.size == 1 && rows.size == THOSE_WHO_RAN_BEFORE_ORDER.size) return unread.single()
        val assumed = THOSE_WHO_RAN_BEFORE_ORDER.indexOf(target)
        return if (rows.isEmpty()) assumed else minOf(assumed, rows.size - 1)
    }

    /**
     * Gives a goddess's place in "A Change of Pace with the Goddesses", whose options run Darley Arabian, Godolphin Barb, Byerley Turk.
     *
     * @param goddess The goddess to pick.
     * @return The 0-based option index.
     */
    private fun optionOf(goddess: Goddess): Int =
        when (goddess) {
            Goddess.RED -> 0
            Goddess.BLUE -> 1
            Goddess.YELLOW -> 2
        }

    /**
     * Picks the strongest goddess still below level 5, ties blue > red > yellow.
     *
     * @param levels The three Insight Levels.
     * @return The goddess, or blue when all three are maxed.
     */
    private fun strongestBelowMax(levels: InsightLevels): Goddess = STRENGTH_ORDER.filter { levels.of(it) < MAX_LEVEL }.maxByOrNull { levels.of(it) } ?: Goddess.BLUE

    /**
     * Whether the current tree can still be full for the final race. From turn 73 the average fill rate is too strict, since trees started then have
     * filled in time with a few doubles, so the fastest rate is used.
     *
     * @param state The current tree state.
     * @return True when the tree can serve the final race.
     */
    private fun canFillForFinal(state: TreeState): Boolean =
        if (state.day < FINAL_PHASE_START) {
            estimatedAbsorbDay(state) in FINAL_PHASE_START..FINAL_DAY
        } else {
            state.slots.count { it == null } <= MAX_FRAGMENTS_PER_TURN * (FINAL_DAY - state.day)
        }

    /**
     * Whether the current tree should bring the first goddess to the gold hint level before Those Who Ran Before, rather than be red for the final.
     * Red one level short is left out, since a red tree then serves both.
     *
     * @param state The current tree state.
     * @return True when the tree should go to the strongest goddess.
     */
    private fun isGoldHintTree(state: TreeState): Boolean =
        estimatedAbsorbDay(state) in FINAL_PHASE_START..ALWAYS_ABSORB_DAY &&
            maxOf(state.levels.blue, state.levels.yellow) == GOLD_HINT_LEVEL - 1 &&
            state.levels.red < GOLD_HINT_LEVEL - 1

    /**
     * Estimates the turn the current tree can be absorbed: it fills at 1.5 fragments a turn and is absorbable the turn after.
     *
     * @param state The current tree state.
     * @return The estimated absorb turn.
     */
    private fun estimatedAbsorbDay(state: TreeState): Int {
        val free = state.slots.count { it == null }
        return if (free == 0) state.day else state.day + ceil(free / FRAGMENTS_PER_TURN).toInt()
    }
}
