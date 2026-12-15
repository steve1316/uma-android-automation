package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.utils.Goddess

/** The number of slots in the Insight Tree. */
private const val SLOT_COUNT = 8

/** A tree with no fragments in it. */
private val EMPTY_SLOTS: List<Goddess?> = List(SLOT_COUNT) { null }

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
