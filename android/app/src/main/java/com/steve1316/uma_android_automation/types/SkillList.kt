package com.steve1316.uma_android_automation.types

import android.graphics.Bitmap
import android.util.Log
import com.steve1316.automation_library.data.SharedData
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.DialogHandlerResult
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.components.*
import com.steve1316.uma_android_automation.types.BoundingBox
import com.steve1316.uma_android_automation.types.RunningStyle
import com.steve1316.uma_android_automation.types.SkillData
import com.steve1316.uma_android_automation.types.SkillListEntry
import com.steve1316.uma_android_automation.types.TrackDistance
import com.steve1316.uma_android_automation.types.TrackSurface
import com.steve1316.uma_android_automation.utils.Anchor
import com.steve1316.uma_android_automation.utils.CropMemory
import com.steve1316.uma_android_automation.utils.OcrWord
import com.steve1316.uma_android_automation.utils.ScrollList
import com.steve1316.uma_android_automation.utils.ScrollListEntry
import com.steve1316.uma_android_automation.utils.createDialogScrollList
import com.steve1316.uma_android_automation.utils.toGrayMat
import com.steve1316.uma_android_automation.utils.wordsTextIn
import org.opencv.core.Mat
import org.opencv.core.Point
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Number of skill rows visible at once on the Umamusume Details "Skills" tab before it scrolls. */
private const val VISIBLE_SKILL_ROWS = 5

/** Columns in the Skills-tab grid (left and right). */
private const val SKILL_COLUMNS = 2

/** Maximum number of scroll passes when reading the Skills tab (bounds trainees with many skills). */
private const val MAX_SKILL_SCROLLS = 10

/** Left edge of each Skills-tab grid column, on the 1080-wide reference. */
private const val SKILL_CELL_X_LEFT = 118
private const val SKILL_CELL_X_RIGHT = 622

/** Y of the Conditions and Skills tab buttons on the Umamusume Details dialog, on the 1920-tall reference. */
internal const val DETAILS_TAB_Y = 952

/** Top of the first Skills-tab row and the pitch between rows, on the 1920-tall reference. */
private const val SKILL_GRID_TOP_Y = 1036
private const val SKILL_ROW_PITCH_Y = 112

/**
 * How far one scroll pass travels down the Skills grid, on the 1920-tall reference - roughly 1.7 rows. Short and heavily overlapping on purpose: the grid is read at fixed row offsets, and a
 * long swipe flings the list so it settles mid-row, leaving the crops straddling two rows. Overlapping passes give every skill several sub-row offsets to be read cleanly at.
 */
private const val SKILL_SCROLL_TRAVEL_Y = 190

/** Height of a Skills-tab cell crop, on the 1920-tall reference. Tall enough to capture a name that wraps to two lines (e.g. "Pace Chaser Straightaways"). */
private const val SKILL_CELL_REF_HEIGHT = 100

/**
 * The rank glyphs that can trail a skill name, mapped to their templates. A single-ring template also scores well against the outer ring of a double circle, so callers pick the best
 * score rather than the first match.
 */
private val SKILL_GLYPH_COMPONENTS: Map<String, ComponentInterface> =
    linkedMapOf(
        "◎" to IconSkillTitleDoubleCircle,
        "○" to IconSkillTitleCircle,
        "×" to IconSkillTitleX,
    )

/**
 * The two circle glyphs that separate a skill from its upgraded variant. The cross is deliberately absent: a negative skill is identified by its purple tile, and the cross template scores as
 * high as 0.69 against a cell holding no glyph at all, so offering it as a candidate only invites a false positive.
 */
private val SKILL_CIRCLE_GLYPH_COMPONENTS: Map<String, ComponentInterface> = SKILL_GLYPH_COMPONENTS.filterKeys { it != "×" }

/**
 * Upscale applied to a Skills-tab cell before its rank glyph is scored. The templates are 32x32 while the Details tab draws the glyph at ~25px, so the cell has to grow to bring the two into
 * register. Measured on a 1080x1920 capture: at this upscale the correct template scores 0.89-0.93 and the wrong one 0.59-0.70, while one step either side collapses the margin (at 1.2x a
 * double circle scored 0.37 against the single circle's 0.37, a coin flip). Normalizing the cell to a reference size before matching makes this independent of the device resolution.
 */
private const val SKILL_GLYPH_UPSCALE = 1.3

/** Correlation a circle template must reach to be believed, sitting between the ~0.45 a glyph-less cell scores and the ~0.89 a real glyph scores. */
private const val SKILL_GLYPH_MIN_CONFIDENCE = 0.60

/**
 * Upscale applied to a Skill List title crop before its rank glyph is scored. The list draws the glyph at ~0.95x the 32x32 templates, so at 1.0x no template clears 0.69 and the glyph was
 * only recovered from OCR, which reads a double circle as a single one. Measured on a 1080x1920 capture: at this upscale the correct template scores 0.94-0.96 and the wrong one at most 0.71.
 */
private const val SKILL_LIST_GLYPH_UPSCALE = 1 / 0.95

/** Correlation the Skill List glyph must reach, above the ~0.71 the wrong circle scores and the ~0.62 a title without a glyph scores. */
private const val SKILL_LIST_GLYPH_MIN_CONFIDENCE = 0.85

/** Matches any rank glyph. Hoisted so [skillBaseName] does not recompile it on every cell it strips. */
private val SKILL_GLYPH_REGEX = Regex("[○◎×]")

/** How far the evolve ribbon search band reaches above and below a row card's top edge. The ribbon starts ~12 px above the card (capture 350). */
private const val EVOLVE_RIBBON_REACH_Y = 40

/** How far the evolve ribbon search band reaches left of the card's left edge, and its right edge past it. The ribbon spans x 55-282 on a card at x 48. */
private const val EVOLVE_RIBBON_LEFT_X = 48
private const val EVOLVE_RIBBON_RIGHT_X = 340

/** Wait after each skill list swipe, on top of the 0.2s inside the swipe. Measured on device, the list stops dead after the edge tap, so the default 0.5s was slack. */
private const val SKILL_LIST_SETTLE_SECONDS = 0.2

/**
 * A skill list title read during a scan, kept with its crop so a later frame or the buy pass can recognize the same entry without OCR.
 *
 * @property title The OCR text, which doubles as the entry's [ScrollList] key.
 */
private class ScannedTitle(val title: String) {
    /** The canonical skill name once the entry was analyzed, or null when the analysis failed. */
    var name: String? = null
}

/** A callback that fires whenever we detect an entry in the skill list. */
fun interface OnEntryDetectedCallback {
    /**
     * Executes when an entry is detected in the skill list.
     *
     * @param skillList A reference to the [SkillList] instance which fired this callback.
     * @param entry The [SkillListEntry] instance which was detected.
     * @param skillUpButtonLocation The screen location of the [ButtonSkillUp] for this entry.
     *
     * @return Early exit flag. A value of True is used to exit from the entry detection
     * loop early.
     */
    fun onEntryDetected(skillList: SkillList, entry: SkillListEntry, skillUpButtonLocation: Point): Boolean
}

private val EVOLVE_RIBBON_ONLY_LINE =
    Regex("(?i)^(?:r[ea]{1,2}dy\\s+to\\s+|to\\s+)?(?:ev[o0][l1i]v\\w*|v[o0][l1i]ve)[!1|]*$")
private val EVOLVE_RIBBON_PARTIAL_PREFIX_LINE = Regex("(?i)^r[ea]{1,2}dy\\s+to$")
private val EVOLVE_RIBBON_INLINE_PREFIX =
    Regex("(?i)^(?:r[ea]{1,2}dy\\s+to\\s+|to\\s+)?(?:ev[o0][l1i]v(?:e[!1|]*|ab[l1i]e)|v[o0][l1i]ve[!1|]*)\\s+")
private val EVOLVE_RIBBON_INLINE_SUFFIX =
    Regex("(?i)\\s+(?:r[ea]{1,2}dy\\s+to\\s+|to\\s+)?(?:ev[o0][l1i]v(?:e[!1|]*|ab[l1i]e)|v[o0][l1i]ve[!1|]*)$")

/**
 * Strips `"Ready to evolve!"` / `"Evolvable"` ribbon text artifacts that leak into title OCR
 * (multi-line or same-line prefix/suffix) without touching any legitimate skill name.
 *
 * @param raw Raw OCR title text.
 * @return Cleaned title text, or the trimmed raw text when stripping would leave it blank.
 */
internal fun stripEvolveRibbonNoise(raw: String): String {
    val keptLines =
        raw.split('\n', '\r')
            .map { it.trim() }
            .filter { line ->
                line.isNotEmpty() &&
                    !EVOLVE_RIBBON_ONLY_LINE.matches(line) &&
                    !EVOLVE_RIBBON_PARTIAL_PREFIX_LINE.matches(line)
            }
    var cleaned = keptLines.joinToString(" ").trim()
    while (true) {
        val next = cleaned.replaceFirst(EVOLVE_RIBBON_INLINE_PREFIX, "").trim()
        if (next == cleaned) break
        cleaned = next
    }
    cleaned = cleaned.replaceFirst(EVOLVE_RIBBON_INLINE_SUFFIX, "").trim()
    return cleaned.ifEmpty { raw.trim() }
}

/**
 * Strips a trailing rank glyph that OCR misread as a letter ("O"/"x") or left as stray noise, returning the base name.
 * Glyphs are stored in the database as " <glyph>" with a leading space, so the base must have the misread char removed.
 *
 * @param name The raw skill name that may carry a trailing misread glyph.
 * @return The base skill name with the trailing glyph noise removed.
 */
fun stripTrailingGlyphNoise(name: String): String {
    var s: String = name.trimEnd()
    // Glued misread glyph, e.g. "SomethingO".
    if (s.length >= 2 && (s.endsWith("O") || s.endsWith("x")) && s[s.length - 2] != ' ') {
        s = s.dropLast(1)
    }
    // Standalone trailing letter/digit preceded by a space, e.g. "Something O".
    if (s.isNotEmpty() && s.last().isLetterOrDigit() && (s.length == 1 || s[s.length - 2] == ' ')) {
        s = s.dropLast(1).trimEnd()
    }
    return s
}

/**
 * Strips a skill name down to the base the database keys its variants off, removing both a real rank glyph and one that OCR misread as a letter.
 *
 * @param name A skill name that may carry a trailing rank glyph, either as the glyph itself or as OCR noise.
 * @return The base skill name with no trailing glyph.
 */
fun skillBaseName(name: String): String = stripTrailingGlyphNoise(name.replace(SKILL_GLYPH_REGEX, " ").trim())

/**
 * Returns the frame region to search for a Skills list row's evolve ribbon. The ribbon overlaps the card's top edge, so it falls outside the row's own crop.
 *
 * @param entryBbox The row card's bounding box in screen coordinates, from the scroll list.
 * @param frameWidth The width of the frame the row was found on.
 * @param frameHeight The height of the frame the row was found on.
 * @returns The band around the card's top-left corner, clamped to the frame.
 */
internal fun evolveRibbonBand(entryBbox: BoundingBox, frameWidth: Int, frameHeight: Int): BoundingBox {
    val left = (entryBbox.x - EVOLVE_RIBBON_LEFT_X).coerceAtLeast(0)
    val right = (entryBbox.x + EVOLVE_RIBBON_RIGHT_X).coerceAtMost(frameWidth)
    val top = (entryBbox.y - EVOLVE_RIBBON_REACH_Y).coerceAtLeast(0)
    val bottom = (entryBbox.y + EVOLVE_RIBBON_REACH_Y).coerceAtMost(frameHeight)
    return BoundingBox(x = left, y = top, w = right - left, h = bottom - top)
}

/**
 * The key a trainee's owned skills are deduped under: the base name, plus a marker for a negative skill.
 *
 * The two circles are variants of one skill - the double is an upgrade that replaces the single - so they must collapse to one entry, which is what lets a pass that reads the glyph cleanly
 * replace one that could not. The cross is a different skill entirely, and 29 base names carry all three variants, so it must not collapse with them.
 *
 * @param name A canonical database skill name.
 * @return The dedupe key.
 */
private fun ownedSkillKey(name: String): String = skillBaseName(name) + if (name.trimEnd().endsWith("×")) " ×" else ""

/**
 * One cell of the Details "Skills" tab, read.
 *
 * @property name The canonical database name the cell resolved to.
 * @property bResolved Whether the trailing rank glyph was actually legible. False means the name carries the fuzzy match's arbitrary guess at the glyph, so a later pass over the same cell
 *    should be allowed to replace it.
 */
private data class GlyphResolution(val name: String, val bResolved: Boolean)

/**
 * The result of reading the Umamusume Details "Skills" tab.
 *
 * @property skillNames The canonical database names of the trainee's currently-owned skills.
 * @property uniqueLevel The unique skill's level read from the first cell, or 0 when unread.
 */
data class DetailsSkillsResult(val skillNames: List<String>, val uniqueLevel: Int)

/**
 * Handles all interactions with the skill list screen and manages the [Trainee]'s skill data.
 *
 * This class provides functionality to detect available skills, parse their details (name, price),
 * purchase skills, and filter the skill list based on various criteria like running style or track aptitude.
 *
 * @param game Reference to the bot's core [Game] instance.
 * @param campaign Reference to the current training scenario [Campaign] instance.
 */
class SkillList(private val game: Game, private val campaign: Campaign) {
    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]SkillList"
    }

    /** A mapping of skill names to their corresponding [SkillListEntry] objects. */
    private var entries: Map<String, SkillListEntry> = generateSkillListEntries()

    /** The current amount of skill points available to spend. */
    var skillPoints: Int = 0
        private set

    /** Every distinct title crop the last scan read, with its title. */
    private val scannedTitles: CropMemory<ScannedTitle> = CropMemory()

    /** The title and price strips of the current scan frame by field name, read on first use with one OCR call. Null outside a scan. */
    private var frameFields: Lazy<Map<String, String>>? = null

    /** The current scan frame, kept so a row's evolve ribbon can be read above its card. Null outside a scan. */
    private var frameBitmap: Bitmap? = null

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Debug Tests

    /**
     * Populates the skill list with mock data for testing and debugging.
     *
     * This data mimics a real skill list state, including obtained status and prices.
     *
     * @return A mapping of skill names to [SkillListEntry] objects.
     */
    fun parseMockSkillListEntries(): Map<String, SkillListEntry> {
        val mockSkills: Map<String, Int> =
            mapOf(
                "Warning Shot!" to -1,
                "Triumphant Pulse" to 120,
                "Kyoto Racecourse ○" to 63,
                "Standard Distance ○" to 63,
                "Summer Runner ○" to 81,
                "Cloudy Days ○" to 81,
                "Professor of Curvature" to 279,
                "Corner Adept ○" to 117,
                "Swinging Maestro" to 323,
                "Corner Recovery ○" to 170,
                "Straightaway Acceleration" to 119,
                "Calm in a Crowd" to 153,
                "Nimble Navigator" to 135,
                "Homestretch Haste" to 153,
                "Up-Tempo" to 104,
                "Steadfast" to 144,
                "Extra Tank" to 96,
                "Frenzied Pace Chasers" to 104,
                "Medium Straightaways ○" to 60,
                "Keeping the Lead" to 128,
                "Pressure" to 128,
                "Pace Chaser Corners ○" to 91,
                "Straight Descent" to 78,
                "Hydrate" to 144,
                "Late Surger Straightaways ○" to 84,
                "Fighter" to 84,
                "I Can See Right Through You" to 110,
                "Highlander" to 128,
                "Uma Stan" to 160,
                "Ignited Spirit SPD" to 180,
            )

        // Validate mock names against the database.
        val fixedSkills: MutableMap<String, Int> = mutableMapOf()
        for ((name, price) in mockSkills) {
            val fixedName: String? = game.skillDatabase.checkSkillName(name, fuzzySearch = true)
            if (fixedName == null) {
                Log.e(TAG, "[ERROR] parseMockSkillListEntries:: Skill \"$name\" not found in database.")
                return emptyMap()
            }
            // Ensure the entry exists in our current map.
            val entry: SkillListEntry? = entries[fixedName]
            if (entry == null) {
                Log.e(TAG, "[ERROR] parseMockSkillListEntries:: Skill \"$name\" not found in initialized entries.")
                return emptyMap()
            }
            fixedSkills[fixedName] = price
        }

        // Build the result map with updated entry states.
        val result: MutableMap<String, SkillListEntry> = mutableMapOf()
        for ((name, price) in fixedSkills) {
            val entry = entries[name]!!
            // Update the entry's availability.
            entry.bIsObtained = price <= 0
            entry.bIsVirtual = false
            // Update price based on mock data.
            entry.updateScreenPrice(price)
            result[name] = entry
        }

        return result.toMap()
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////

    /**
     * Creates a mapping of all possible skill names to their corresponding [SkillListEntry] objects.
     *
     * This function populates the initial skill mapping using the skill database. It ensures that
     * skill upgrade chains (e.g., "Hanshin Racecourse ○" -> "Hanshin Racecourse ◎") are correctly linked using
     * [SkillListEntry.prev] and `next` pointers to facilitate automated upgrade logic.
     *
     * All entries created here are initially marked as "virtual" until they are detected on-screen.
     *
     * @return A mapping of skill names to [SkillListEntry] objects.
     */
    private fun generateSkillListEntries(): Map<String, SkillListEntry> {
        // Retrieve the set of unique skill upgrade chains from the database.
        val upgradeChains: List<List<String>> = game.skillDatabase.skillUpgradeChains.values.toList().toSet().toList()

        val result: MutableMap<String, SkillListEntry> = mutableMapOf()

        for (chain in upgradeChains) {
            var prevEntry: SkillListEntry? = null
            for (name in chain) {
                // Skip if this skill name has already been processed in another chain context.
                if (name in result) {
                    continue
                }

                val skillData: SkillData? = game.skillDatabase.getSkillData(name)
                if (skillData == null) {
                    MessageLog.e(TAG, "[ERROR] generateSkillListEntries:: Failed to get skill data for \"$name\".")
                    continue
                }

                // Instantiate the entry. Since we haven't scanned the UI yet, it is marked as virtual.
                // We pass prevEntry to establish the link in the upgrade chain.
                val entry = SkillListEntry(game, campaign, skillData, bIsVirtual = true, prev = prevEntry)

                // Add to our mapping for quick lookup by name.
                result[name] = entry

                // Set this as the previous entry for the next skill in the chain.
                prevEntry = entry
            }
        }
        return result
    }

    /**
     * Extracts text from a specific bitmap region using OCR.
     *
     * @param bitmap The bitmap to perform OCR on.
     * @return The extracted text string, or an empty string if detection fails.
     */
    private fun extractText(bitmap: Bitmap): String {
        try {
            // Perform OCR using the ML Kit engine.
            val detectedText =
                game.imageUtils.performOCROnRegion(
                    bitmap,
                    0,
                    0,
                    bitmap.width,
                    bitmap.height,
                    useThreshold = false,
                    useGrayscale = true,
                    scale = 2.0,
                    ocrEngine = "mlKit",
                    debugName = "analyzeSkillListEntry::extractText",
                )
            return detectedText
        } catch (e: Exception) {
            MessageLog.e(TAG, "[ERROR] extractText:: Exception during text extraction: ${e.message}")
            return ""
        }
    }

    /**
     * Detects the current skill points from the Skill List screen.
     *
     * @param bitmap Optional [Bitmap] used for detection. If null, a new screenshot is taken.
     * @return The detected skill points as an Integer, or null if detection fails.
     */
    fun detectSkillPoints(bitmap: Bitmap? = null): Int? {
        val srcBitmap: Bitmap = bitmap ?: game.imageUtils.getSourceBitmap()

        // Load the template for the Skill Points label.
        val templateBitmap: Bitmap? = LabelSkillListScreenSkillPoints.template.getBitmap(game.imageUtils)
        if (templateBitmap == null) {
            MessageLog.e(TAG, "[ERROR] detectSkillPoints:: Failed to load template bitmap for LabelSkillListScreenSkillPoints.")
            return null
        }

        // Find the label on the screen.
        val point: Point? = LabelSkillListScreenSkillPoints.findImageWithBitmap(game.imageUtils, srcBitmap)
        if (point == null) {
            MessageLog.e(TAG, "[ERROR] detectSkillPoints:: Failed to find LabelSkillListScreenSkillPoints.")
            return null
        }

        // Define the region containing the points number next to the label.
        val bbox =
            BoundingBox(
                x = (point.x + templateBitmap.width).toInt(),
                y = (point.y - templateBitmap.height).toInt(),
                w = (templateBitmap.width * 1.5).toInt(),
                h = (templateBitmap.height * 2),
            )

        // Crop the points region and perform OCR.
        val skillPointsBitmap: Bitmap? = game.imageUtils.createSafeBitmap(srcBitmap, bbox, "skillPointsBitmap")
        if (skillPointsBitmap == null) {
            MessageLog.e(TAG, "[ERROR] detectSkillPoints:: Failed to createSafeBitmap for skill points.")
            return null
        }

        val skillPointsString: String = extractText(skillPointsBitmap)
        // Clean up the string to keep only digits and parse to Int.
        val tmpSkillPoints: Int? = skillPointsString.replace("[^0-9]".toRegex(), "").toIntOrNull()

        if (tmpSkillPoints != null) {
            skillPoints = tmpSkillPoints
        }
        return skillPoints
    }

    /** Confirms all skill purchases and exits the [SkillList] screen back to the training screen. */
    fun confirmAndExit() {
        ButtonConfirm.click(game.imageUtils)
        game.wait(game.dialogWaitDelay, skipWaitingForLoading = true)

        // Two dialogs typically appear upon purchase:
        // 1. Purchase confirmation.
        campaign.handleDialogs()
        // 2. Skills Learned summary.
        campaign.handleDialogs()

        // Final click to return to the previous screen.
        ButtonBack.click(game.imageUtils)
    }

    /** Resets all unconfirmed skill purchases and exits the [SkillList] screen. */
    fun cancelAndExit() {
        // Reset selections to prevent a popup from appearing when exiting.
        ButtonReset.click(game.imageUtils)
        ButtonBack.click(game.imageUtils)
        game.wait(game.dialogWaitDelay, skipWaitingForLoading = true)

        // Handle any remaining dialogs as a failsafe.
        campaign.handleDialogs()
    }

    /**
     * Opens the full stats dialog and parses it to update [Trainee] aptitudes.
     *
     * This ensures the bot knows the current running style and track aptitudes, which are
     * crucial for correctly evaluating the utility of specific skills.
     */
    fun checkStats() {
        ButtonSkillListFullStats.click(game.imageUtils)
        game.wait(game.dialogWaitDelay, skipWaitingForLoading = true)
        campaign.handleDialogs()
    }

    /**
     * Extracts the skill name (title) from a cropped skill list entry [Bitmap].
     *
     * This function uses OCR to read the skill name and also checks for special icons
     * ([IconSkillTitleDoubleCircle], [IconSkillTitleCircle], [IconSkillTitleX]) that might be present at the end of the title.
     *
     * @param bitmap A [Bitmap] containing a single cropped skill list entry.
     * @param debugString Identifier string for debugging files.
     * @return The detected skill name, or null if detection fails.
     */
    fun getSkillListEntryTitle(bitmap: Bitmap? = null, debugString: String = ""): String? {
        val srcBitmap: Bitmap = bitmap ?: game.imageUtils.getSourceBitmap()
        val croppedTitle: Bitmap = cropSkillListEntryTitle(srcBitmap, debugString) ?: return null
        return readSkillListEntryTitle(croppedTitle)
    }

    /**
     * Where the title sits inside a skill list entry.
     *
     * @param w The entry's width.
     * @param h The entry's height.
     * @return The title region, relative to the entry.
     */
    private fun titleRegion(w: Int, h: Int): BoundingBox = BoundingBox(x = (w * 0.142).toInt(), y = 0, w = (w * 0.57).toInt(), h = (h * 0.338).toInt())

    /**
     * Where the price sits inside the refined skill box from [onScrollListEntry].
     *
     * @param w The skill box's width.
     * @param h The skill box's height.
     * @return The price region, relative to the skill box.
     */
    private fun priceRegion(w: Int, h: Int): BoundingBox = BoundingBox(x = (w * 0.7935).toInt(), y = (h * 0.372).toInt(), w = (w * 0.1068).toInt(), h = (h * 0.251).toInt())

    /**
     * Where the skill info box sits inside a skill list entry, from the known offsets to its "+" button or Obtained pill.
     *
     * @param localPoint The "+" button or Obtained pill location, relative to the entry.
     * @param bIsObtained True when [localPoint] is the Obtained pill.
     * @return The skill box, relative to the entry.
     */
    private fun skillBox(localPoint: Point, bIsObtained: Boolean): BoundingBox =
        BoundingBox(
            x = (localPoint.x - SharedData.displayWidth * (if (bIsObtained) 0.77 else 0.86)).toInt(),
            y = game.imageUtils.relY(localPoint.y, if (bIsObtained) -115 else -112),
            w = (SharedData.displayWidth * 0.91).toInt(),
            h = game.imageUtils.relHeight(230),
        )

    /**
     * Crops the title region out of a skill list entry.
     *
     * @param bitmap A [Bitmap] containing a single cropped skill list entry.
     * @param debugString Identifier string for debugging files.
     * @return The title crop, or null if the crop failed.
     */
    private fun cropSkillListEntryTitle(bitmap: Bitmap, debugString: String = ""): Bitmap? {
        val croppedTitle = game.imageUtils.createSafeBitmap(bitmap, titleRegion(bitmap.width, bitmap.height), "bboxTitle_$debugString")
        if (croppedTitle == null) {
            Log.e(TAG, "[ERROR] cropSkillListEntryTitle:: createSafeBitmap for croppedTitle returned null.")
            return null
        }
        if (game.debugMode) {
            game.imageUtils.saveBitmap(croppedTitle, filename = "bboxTitle_$debugString")
        }
        return croppedTitle
    }

    /**
     * Reads the skill name from a title crop with OCR, then resolves the trailing rank glyph.
     *
     * @param croppedTitle The title crop from [cropSkillListEntryTitle].
     * @param frameText The title already read from the whole frame. OCR runs on the crop only when this is null.
     * @return The detected skill name, or null if OCR found nothing.
     */
    private fun readSkillListEntryTitle(croppedTitle: Bitmap, frameText: String? = null): String? {
        var skillName: String = stripEvolveRibbonNoise(frameText ?: extractText(croppedTitle))
        if (skillName == "") {
            Log.e(TAG, "[ERROR] readSkillListEntryTitle:: Failed to extract skill name string via OCR.")
            return null
        }

        // Handle cases where the capital "I" is misread as a lowercase "l".
        skillName = skillName.replace(Regex("\\bl\\b"), "I")

        // Strip the "Remove" prefix used for negative skill titles before glyph handling so the base name is clean.
        // The database stores the base skill name without this prefix.
        if (skillName.startsWith("remove", ignoreCase = true)) {
            skillName = skillName.drop("remove".length).trim()
        }

        // Detect the special icon (double-circle, single-circle, cross) that indicates the skill's rank. The crop is normalized to the 1080p width so the upscale holds on any device.
        val glyphScale: Double = SKILL_LIST_GLYPH_UPSCALE * 1080.0 / SharedData.displayWidth
        var iconChar: String =
            game.imageUtils.findBestTemplateMatch(
                croppedTitle,
                SKILL_GLYPH_COMPONENTS,
                (croppedTitle.width * glyphScale).toInt(),
                (croppedTitle.height * glyphScale).toInt(),
                minConfidence = SKILL_LIST_GLYPH_MIN_CONFIDENCE,
            ) ?: ""

        // The base skill name with any trailing misread-glyph letter removed. The database stores glyphs as " <glyph>".
        val baseName: String = stripTrailingGlyphNoise(skillName)

        // Template match found no glyph, but OCR left a trailing letter that is really a misread rank glyph.
        // Single-circle reads as "O"/"0"; cross reads as "x"/"X". OCR has no stable misread for the double circle, so only the templates above can find it.
        // Only accept the recovery when "<base> <glyph>" is a real skill so a legit name ending in a letter is not mangled.
        if (iconChar.isEmpty()) {
            val candidateGlyph: String =
                when (skillName.trimEnd().lastOrNull()) {
                    'O', '0' -> "○"
                    'x', 'X' -> "×"
                    else -> ""
                }
            if (candidateGlyph.isNotEmpty() && baseName.isNotEmpty() && game.skillDatabase.checkSkillName("$baseName $candidateGlyph") != null) {
                iconChar = candidateGlyph
            }
        }

        // If a glyph was resolved, re-append it with a leading space to match the database formatting.
        if (iconChar.isNotEmpty()) {
            skillName = "$baseName $iconChar"
        }

        return skillName
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Umamusume Details "Skills" tab reader (owned skills for the estimated rank)

    /**
     * Reads the trainee's currently-owned skills from the Umamusume Details dialog's "Skills" tab. Assumes the dialog is already open (header stats and aptitudes were read on the
     * default Conditions tab). Switches to the Skills tab, OCRs each cell of the 2-column grid, fuzzy-matches names to the skill database, scrolls for trainees with 10+ skills,
     * and reads the unique skill's level from the first cell. Cell geometry is fractions of the display, measured from a 1080x1920 capture.
     *
     * @param bResetToTop Whether to return the panel to the top of its list first. The career flow opens the dialog fresh so it never needs this, but a debug test run twice over the same open
     *    dialog finds the list where the last run left it.
     * @return The owned skill names and the unique level.
     */
    fun parseDetailsSkillsTab(bResetToTop: Boolean = false): DetailsSkillsResult {
        switchToSkillsTab()

        // Null once the panel is known not to scroll, which is every gate this needs: a trainee whose skills fit on one page has no scrollbar, so the grid is read in one pass and never swiped.
        val scrollList: ScrollList? = createDialogScrollList(game)?.takeIf { it.canScroll() }
        MessageLog.d(TAG, "[DEBUG] parseDetailsSkillsTab:: Skills panel is scrollable: ${scrollList != null}.")
        if (bResetToTop) scrollList?.ensureAtTop()

        // Keyed by the glyph-stripped base name plus its polarity, not by the full name. Every pass re-reads the cells the previous pass overlapped, and a skill whose glyph is legible on one
        // pass but not the next would otherwise land twice under two variants ("Mile Straightaways ◎" and "Mile Straightaways ○") and count as two skills. Collapsing the two circles is the
        // point; the cross must NOT collapse with them, since 29 base names exist in all three variants and a trainee can hold the debuff and the buff as separate skills.
        val ownedNames = LinkedHashMap<String, GlyphResolution>()
        var uniqueLevel = 0
        var emptyPasses = 0
        for (pass in 0..MAX_SKILL_SCROLLS) {
            val bitmap = game.imageUtils.getSourceBitmap()
            // One text read covers the whole grid and each word goes to the cell under its center. A text read costs about the same at any size, so this beats a read per cell.
            val words: List<OcrWord> = game.imageUtils.findWords(bitmap, detailsSkillGridBbox(pass))
            var newFound = 0
            for (row in 0 until VISIBLE_SKILL_ROWS) {
                for (col in 0 until SKILL_COLUMNS) {
                    val read = readDetailsSkillCell(bitmap, words, row, col, pass) ?: continue
                    val key = ownedSkillKey(read.name)
                    val seen = ownedNames[key]
                    if (seen == null) {
                        ownedNames[key] = read
                        newFound++
                    } else if (!seen.bResolved && read.bResolved) {
                        // The first read of this skill could not make out its glyph and fell back to the fuzzy match's guess. This pass could, so it wins - the whole point of scrolling in
                        // overlapping passes is that every cell gets read at several sub-row offsets, and only one of them has to land cleanly.
                        ownedNames[key] = read
                    }
                }
            }
            if (pass == 0) {
                uniqueLevel = readUniqueSkillLevel(bitmap, words)
                if (scrollList == null) {
                    MessageLog.i(TAG, "[INFO] The Skills tab has no scrollbar, so every skill is already on screen. Reading it in one pass.")
                    break
                }
            }
            // Stop only after two consecutive passes reveal nothing new, so a single fling that settles mid-row (its cells straddle the grid and read as empty) does not end the scan
            // early and drop the rows still below it.
            emptyPasses = if (newFound == 0) emptyPasses + 1 else 0
            if (pass > 0 && emptyPasses >= 2) break
            if (pass < MAX_SKILL_SCROLLS) scrollList?.scrollContentDownBy(game.imageUtils.relHeight(SKILL_SCROLL_TRAVEL_Y))
        }

        val skillNames: List<String> = ownedNames.values.map { it.name }
        MessageLog.i(TAG, "[INFO] Read ${skillNames.size} owned skills (unique Lvl $uniqueLevel): ${skillNames.joinToString(", ")}")
        return DetailsSkillsResult(skillNames, uniqueLevel)
    }

    /** Switches the Umamusume Details dialog from its default Conditions tab to the Skills tab (a fixed position in the modal). Tapping it when already there is harmless. */
    private fun switchToSkillsTab() {
        game.tap(SharedData.displayWidth * 0.736, game.imageUtils.relY(DETAILS_TAB_Y, Anchor.CENTER).toDouble(), "details_skills_tab")
        game.wait(0.5, skipWaitingForLoading = true)
    }

    /**
     * The width of one Skills-tab cell crop on the 1080-wide reference. This is also the reference width the cell is normalized to before its rank glyph is template-matched.
     *
     * @param row The 0-indexed grid row.
     * @param col The grid column (0 = left, 1 = right).
     * @return The cell's reference width.
     */
    private fun detailsSkillCellRefWidth(row: Int, col: Int): Int {
        val x0 = if (col == 0) SKILL_CELL_X_LEFT else SKILL_CELL_X_RIGHT
        // The unique skill (row 0, col 0) shows "Lvl N" on the right, so its name region stops short to avoid reading the level.
        val x1 =
            when {
                col == 0 && row == 0 -> 410
                col == 0 -> 505
                else -> 1010
            }
        return x1 - x0
    }

    /**
     * The screen region of one Skills-tab cell holding the skill's name and its trailing rank glyph. The skill icon sits left of SKILL_CELL_X_LEFT, so it falls outside the crop.
     *
     * @param row The 0-indexed grid row.
     * @param col The grid column (0 = left, 1 = right).
     * @param pass The scroll pass this cell is being read on.
     * @return The cell's bounding box in screen coordinates.
     */
    private fun detailsSkillCellBbox(row: Int, col: Int, pass: Int): BoundingBox {
        val w = SharedData.displayWidth.toDouble()
        val x0 = if (col == 0) SKILL_CELL_X_LEFT else SKILL_CELL_X_RIGHT
        // Page 0 sits on the grid, but after a swipe the list settles ~40px low, so shift only the scrolled passes down to pull a wrapped name's second line into the crop without
        // clipping the tops of the aligned first-page rows.
        val yTop = SKILL_GRID_TOP_Y + row * SKILL_ROW_PITCH_Y + (if (pass == 0) 0 else 40)
        return BoundingBox(
            x = (w * x0 / 1080.0).toInt(),
            y = game.imageUtils.relY(yTop, Anchor.CENTER),
            w = (w * detailsSkillCellRefWidth(row, col) / 1080.0).toInt(),
            h = game.imageUtils.relHeight(SKILL_CELL_REF_HEIGHT),
        )
    }

    /**
     * The screen region of the whole visible Skills-tab grid, from the top-left cell to the bottom-right one.
     *
     * @param pass The scroll pass the grid is being read on.
     * @return The grid's bounding box in screen coordinates.
     */
    private fun detailsSkillGridBbox(pass: Int): BoundingBox {
        val first = detailsSkillCellBbox(0, 0, pass)
        val last = detailsSkillCellBbox(VISIBLE_SKILL_ROWS - 1, SKILL_COLUMNS - 1, pass)
        return BoundingBox(first.x, first.y, last.x + last.w - first.x, last.y + last.h - first.y)
    }

    /**
     * Database-matches one skill cell of the Details "Skills" tab from the words read off the grid.
     *
     * @param bitmap The current screen bitmap.
     * @param words The words read off the grid by one text read. When it is empty because that read failed, the cell is read on its own.
     * @param row The 0-indexed grid row.
     * @param col The grid column (0 = left, 1 = right).
     * @param pass The scroll pass this cell is being read on.
     * @return The canonical skill name and whether its rank glyph was legible, or null when the cell is empty or unmatched.
     */
    private fun readDetailsSkillCell(bitmap: Bitmap, words: List<OcrWord>, row: Int, col: Int, pass: Int): GlyphResolution? {
        val bbox = detailsSkillCellBbox(row, col, pass)
        val crop = game.imageUtils.createSafeBitmap(bitmap, bbox, "detailsSkill_${row}_$col") ?: return null
        if (game.debugMode) game.imageUtils.saveBitmap(crop, "detailsSkill_${row}_$col")

        // Collapse the newline between wrapped lines into a single space so a two-line name matches its one-line database key.
        val cellText: String = if (words.isEmpty()) extractText(crop) else wordsTextIn(words, bbox).orEmpty()
        val text = cellText.trim().replace(Regex("\\s+"), " ").replace(Regex("\\bl\\b"), "I")
        if (text.length < 2) return null
        val base = skillBaseName(text)
        if (base.length < 2) return null
        var name = game.skillDatabase.checkSkillName(base, fuzzySearch = true) ?: return null
        // The database stores +/-/upgraded variants as "<name> ○ / ◎ / ×". A skill on the Skills tab is positive unless it sits on a purple (negative) tile, so a non-purple
        // tile must never resolve to the "×" (negative) variant just because the base fuzzy-matched it. Default the positive correction to the base "○" (upgraded "◎" is rarer).
        if (name.trimEnd().endsWith("×") && !isNegativeSkillCell(bitmap, row, col, pass)) {
            name = game.skillDatabase.checkSkillName("$base ○", fuzzySearch = true)
                ?: game.skillDatabase.checkSkillName("$base ◎", fuzzySearch = true)
                ?: name
        }
        // Reject a truncated read: if the OCR base is a strict prefix of a longer matched skill (5+ chars shorter), the cell's wrapped second line was clipped and the fuzzy match
        // grabbed a shorter same-prefix skill (e.g. "Pace Chaser" -> "Pace Chaser Savvy"). Returning null lets a better-aligned scroll pass read the full name instead of locking in
        // the wrong one.
        val matchedBase = skillBaseName(name)
        if (base.length + 5 <= matchedBase.length && matchedBase.startsWith(base, ignoreCase = true)) return null
        val resolution = resolveCircleGlyph(crop, name, matchedBase, row, col)
        MessageLog.d(
            TAG,
            "[DEBUG] readDetailsSkillCell:: Cell ($row, $col) on pass $pass read \"$text\", stripped to \"$base\", resolved to \"${resolution.name}\" (glyph legible: ${resolution.bResolved}).",
        )
        return resolution
    }

    /**
     * Picks between a skill's single-circle and double-circle variants by scoring the cell's rank glyph against both templates.
     *
     * The database stores an upgraded skill as its own key, "<name> ◎" alongside "<name> ○", differing only by that character. The name OCR strips the glyph before matching, so the fuzzy
     * search sees the same base for both and which one it lands on is arbitrary - that is why an owned "Mile Straightaways ◎" was reported as "Mile Straightaways ○". Only a name the database
     * holds in both variants is ambiguous, so only that case pays for the template match, and such a cell is guaranteed to be showing one of the two glyphs. That makes this a straight argmax
     * between the two candidates rather than a hunt for whether a glyph is present at all.
     *
     * @param crop The cell crop holding the skill name and its trailing glyph.
     * @param name The canonical database name the OCR resolved to, whose glyph may be the wrong one.
     * @param matchedBase That name with its rank glyph stripped.
     * @param row The 0-indexed grid row.
     * @param col The grid column (0 = left, 1 = right).
     * @return The name, carrying the glyph the templates actually saw, and whether they were convincing enough to say.
     */
    private fun resolveCircleGlyph(crop: Bitmap, name: String, matchedBase: String, row: Int, col: Int): GlyphResolution {
        // A negative skill is already settled: the caller confirmed the cell's tile is purple, and only the cross belongs on a purple tile. 29 base names in the database carry all three
        // variants (Rainy Days, Muddy, Right-Handed, ...), so without this the cross would be argmaxed against the two circles it is not even a candidate for, and a debuff would silently
        // resolve into the matching buff.
        if (name.trimEnd().endsWith("×")) return GlyphResolution(name, bResolved = true)

        val singleCircle: String = game.skillDatabase.checkSkillName("$matchedBase ○") ?: return GlyphResolution(name, bResolved = true)
        val doubleCircle: String = game.skillDatabase.checkSkillName("$matchedBase ◎") ?: return GlyphResolution(name, bResolved = true)

        val glyph: String? =
            game.imageUtils.findBestTemplateMatch(
                crop,
                SKILL_CIRCLE_GLYPH_COMPONENTS,
                (detailsSkillCellRefWidth(row, col) * SKILL_GLYPH_UPSCALE).toInt(),
                (SKILL_CELL_REF_HEIGHT * SKILL_GLYPH_UPSCALE).toInt(),
                minConfidence = SKILL_GLYPH_MIN_CONFIDENCE,
            )
        // Neither template cleared the floor, so the glyph was not legible here - a crop clipped mid-scroll, most likely. Keep the fuzzy match's guess but report it as unresolved, so a
        // later, better-aligned pass over the same cell can replace it.
        return when (glyph) {
            "◎" -> GlyphResolution(doubleCircle, bResolved = true)
            "○" -> GlyphResolution(singleCircle, bResolved = true)
            else -> GlyphResolution(name, bResolved = false)
        }
    }

    /**
     * Detects whether a Skills-tab cell holds a negative skill, identified by its purple tile (positive skills use gold / silver / rainbow tiles).
     *
     * @param bitmap The current screen bitmap.
     * @param row The 0-indexed grid row.
     * @param col The grid column (0 = left, 1 = right).
     * @param pass The scroll pass this cell is being read on.
     * @return True when the cell background reads as purple.
     */
    private fun isNegativeSkillCell(bitmap: Bitmap, row: Int, col: Int, pass: Int): Boolean {
        val w = SharedData.displayWidth.toDouble()
        // The patch sits on the tile's right edge. Take its row origin from the same box the OCR crops, so it follows the scrolled-pass offset - sampling the un-scrolled grid on a scrolled
        // pass lands 40px into a 112px row pitch, i.e. on the neighbouring tile, and would read that tile's colour instead of this one's.
        val sx = (w * (if (col == 0) 470 else 990) / 1080.0).toInt()
        val sy = detailsSkillCellBbox(row, col, pass).y + game.imageUtils.relHeight(14)
        val patchW = (w * 40 / 1080.0).toInt()
        val patchH = game.imageUtils.relHeight(40)
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0
        for (y in 0 until patchH step 3) {
            for (x in 0 until patchW step 3) {
                if (sx + x < bitmap.width && sy + y < bitmap.height) {
                    val px = bitmap.getPixel(sx + x, sy + y)
                    r += (px shr 16) and 0xFF
                    g += (px shr 8) and 0xFF
                    b += px and 0xFF
                    n++
                }
            }
        }
        if (n == 0) return false
        val avgR = (r / n).toInt()
        val avgG = (g / n).toInt()
        val avgB = (b / n).toInt()
        // A negative tile is violet: blue and red both sit clearly above green. Gold, silver, and rainbow positive tiles do not.
        return avgB > avgR && avgR > avgG && (avgB - avgG) > 45
    }

    /**
     * Reads the unique skill's level from the "Lvl N" region of the first Skills-tab cell.
     *
     * @param bitmap The current screen bitmap.
     * @param words The words read off the grid. The level is read on its own only when none of them sit on it.
     * @return The unique skill level, or 0 when unread.
     */
    private fun readUniqueSkillLevel(bitmap: Bitmap, words: List<OcrWord>): Int {
        val w = SharedData.displayWidth.toDouble()
        val box = BoundingBox((w * 493 / 1080.0).toInt(), game.imageUtils.relY(1052, Anchor.CENTER), (w * 46 / 1080.0).toInt(), game.imageUtils.relHeight(48))
        // Levels are 1-6, so take the last digit to shrug off any stray "Lvl" characters that bled into the crop.
        val lastDigit = { text: String -> text.filter { it.isDigit() }.lastOrNull()?.digitToIntOrNull() }
        lastDigit(wordsTextIn(words, box).orEmpty())?.let { return it }
        // The fallback crops tightly on just the number and reads it at high scale so ML Kit does not drop it.
        val text =
            game.imageUtils.performOCROnRegion(
                bitmap,
                box.x,
                box.y,
                box.w,
                box.h,
                useThreshold = false,
                useGrayscale = true,
                scale = 3.0,
                ocrEngine = "mlKit",
                debugName = "detailsUniqueLevel",
            )
        return lastDigit(text) ?: 0
    }

    /**
     * Extracts the skill price from a cropped skill list entry [Bitmap].
     *
     * @param bitmap A [Bitmap] containing a single cropped skill list entry.
     * @param debugString Identifier string for debugging files.
     * @return The extracted price as an Integer, or null if detection fails.
     */
    fun getSkillListEntryPrice(bitmap: Bitmap? = null, debugString: String = ""): Int? {
        val srcBitmap: Bitmap = bitmap ?: game.imageUtils.getSourceBitmap()

        // Crop the price region and perform OCR.
        val croppedPrice = game.imageUtils.createSafeBitmap(srcBitmap, priceRegion(srcBitmap.width, srcBitmap.height), "bboxPrice_$debugString")
        if (croppedPrice == null) {
            Log.e(TAG, "[ERROR] getSkillListEntryPrice:: createSafeBitmap for croppedPrice returned null.")
            return null
        }

        if (game.debugMode) {
            game.imageUtils.saveBitmap(croppedPrice, filename = "bboxPrice_$debugString")
        }

        // Extract text and parse the integer value.
        val price: Int? = extractText(croppedPrice).replace("[^0-9]".toRegex(), "").toIntOrNull()

        if (price == null) {
            Log.e(TAG, "[ERROR] getSkillListEntryPrice:: Failed to extract skill price from string.")
            return null
        }

        return price
    }

    /**
     * Extracts and processes all information for a single skill list entry.
     *
     * This function uses parallel threads to perform OCR on the skill name and price
     * simultaneously, using a [CountDownLatch] to synchronize the results.
     *
     * @param bitmap A [Bitmap] containing a single cropped skill list entry.
     * @param bIsObtained Whether the skill has already been purchased.
     * @param debugString Identifier string for debugging files.
     * @param cachedTitle Optional pre-detected title to avoid redundant OCR.
     * @param cachedPrice Optional pre-detected price to avoid redundant OCR.
     * @return The updated [SkillListEntry] object, or null if analysis fails.
     */
    fun analyzeSkillListEntry(bitmap: Bitmap, bIsObtained: Boolean, debugString: String = "", cachedTitle: String? = null, cachedPrice: Int? = null): SkillListEntry? {
        // If the skill is already obtained, the price is effectively 0 for the purpose of purchase logic.
        var skillPrice: Int? = if (bIsObtained) 0 else cachedPrice
        val latch = CountDownLatch((if (cachedTitle == null) 1 else 0) + (if (skillPrice == null) 1 else 0))
        var skillName: String? = null
        var attemptedTitle: String? = cachedTitle

        // Start thread for title extraction if not cached.
        if (cachedTitle == null) {
            Thread {
                try {
                    val tmpSkillName: String? = getSkillListEntryTitle(bitmap, debugString)
                    attemptedTitle = tmpSkillName
                    if (tmpSkillName == null) {
                        Log.e(TAG, "[ERROR] analyzeSkillListEntry:: getSkillListEntryTitle() returned null.")
                        return@Thread
                    }
                    // Validate and potentially fix the name using the database (fuzzy matching).
                    skillName = game.skillDatabase.checkSkillName(tmpSkillName, fuzzySearch = true)
                } catch (e: Exception) {
                    Log.e(TAG, "[ERROR] analyzeSkillListEntry:: Error processing skill name: ${e.stackTraceToString()}")
                } finally {
                    latch.countDown()
                }
            }.apply { isDaemon = true }.start()
        } else {
            // Correct the cached title too, mirroring the non-cached path, so a cached OCR misread still resolves.
            val cleanedCached = stripEvolveRibbonNoise(cachedTitle)
            skillName = game.skillDatabase.checkSkillName(cleanedCached, fuzzySearch = true)
            // If whole-frame cached OCR missed or clipped the title, fall back to direct OCR on the refined skill box crop.
            if (skillName == null) {
                val fallbackTitle: String? = getSkillListEntryTitle(bitmap, debugString)
                if (fallbackTitle != null) {
                    val cleanedFallback = stripEvolveRibbonNoise(fallbackTitle)
                    attemptedTitle = "$cachedTitle -> fallback:$cleanedFallback"
                    skillName = game.skillDatabase.checkSkillName(cleanedFallback, fuzzySearch = true)
                }
            }
        }

        // Start thread for price extraction if not cached.
        if (skillPrice == null) {
            Thread {
                try {
                    val tmpSkillPrice: Int? = getSkillListEntryPrice(bitmap, debugString)
                    if (tmpSkillPrice == null) {
                        Log.e(TAG, "[ERROR] analyzeSkillListEntry:: getSkillListEntryPrice() returned null.")
                        return@Thread
                    }
                    skillPrice = tmpSkillPrice
                } catch (e: Exception) {
                    Log.e(TAG, "[ERROR] analyzeSkillListEntry:: Error processing skill price: ${e.stackTraceToString()}")
                } finally {
                    latch.countDown()
                }
            }.apply { isDaemon = true }.start()
        }

        // Wait for both extraction operations to complete or timeout.
        try {
            latch.await(3, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Log.e(TAG, "[ERROR] analyzeSkillListEntry:: Parallel analysis timed out.")
        }

        // Validate results.
        if (skillName == null) {
            MessageLog.e(TAG, "[ERROR] analyzeSkillListEntry:: Failed to parse skillName (raw=\"$attemptedTitle\").")
            return null
        }

        if (skillPrice == null) {
            MessageLog.e(TAG, "[ERROR] analyzeSkillListEntry:: Failed to detect skillPrice.")
            return null
        }

        // Lookup the resulting entry in our mapping.
        val entry: SkillListEntry? = entries[skillName]
        if (entry == null) {
            MessageLog.e(TAG, "[ERROR] analyzeSkillListEntry:: Failed to find \"$skillName\" in entries mapping.")
            return null
        }

        // Update the entry's status and detected price.
        entry.bIsObtained = bIsObtained
        entry.bIsVirtual = false
        entry.updateScreenPrice(skillPrice)

        return entry
    }

    /**
     * Reads a row's evolve ribbon from the current scan frame. Only gold skills with an evolution show one.
     *
     * @param entry The row from the scroll list.
     * @returns [SkillEvolveState.READY] for "Ready to evolve!", [SkillEvolveState.EVOLVABLE] for "Evolvable", else [SkillEvolveState.NONE].
     */
    private fun readEvolveState(entry: ScrollListEntry): SkillEvolveState {
        val frame: Bitmap = frameBitmap ?: return SkillEvolveState.NONE
        val band: Bitmap = game.imageUtils.createSafeBitmap(frame, evolveRibbonBand(entry.bbox, frame.width, frame.height), "evolveRibbon_${entry.index}") ?: return SkillEvolveState.NONE
        return when {
            LabelSkillReadyToEvolve.findImageWithBitmap(game.imageUtils, sourceBitmap = band) != null -> SkillEvolveState.READY
            LabelSkillEvolvable.findImageWithBitmap(game.imageUtils, sourceBitmap = band) != null -> SkillEvolveState.EVOLVABLE
            else -> SkillEvolveState.NONE
        }
    }

    /**
     * Processes a single entry detected by the [ScrollList].
     *
     * This function locates the [ButtonSkillUp] or [IconObtainedPill] within the entry's [Bitmap]
     * to refine the bounding box and extract the skill's details.
     *
     * @param entry The [ScrollListEntry] object containing the detected entry's [Bitmap] and bounding box.
     * @param cachedTitle Optional pre-detected title to avoid redundant OCR.
     * @return A Pair containing the processed [SkillListEntry] and its screen-space [Point] location.
     */
    private fun onScrollListEntry(entry: ScrollListEntry, cachedTitle: String? = null): Pair<SkillListEntry, Point>? {
        // Search for the Skill Up (+) button.
        val skillUpLoc: Point? = ButtonSkillUp.findImageWithBitmap(game.imageUtils, sourceBitmap = entry.bitmap)
        // Search for the "Obtained" pill icon.
        val obtainedPillLoc: Point? = IconObtainedPill.findImageWithBitmap(game.imageUtils, sourceBitmap = entry.bitmap)

        // If neither is found, the entry bitmap is likely invalid or misaligned.
        if (skillUpLoc == null && obtainedPillLoc == null) {
            MessageLog.e(TAG, "[ERROR] onScrollListEntry:: Could not find SkillUp or ObtainedPill in bitmap for entry #${entry.index}.")
            if (game.debugMode) {
                game.imageUtils.saveBitmap(entry.bitmap, "SkillList_${entry.index}")
            }
            return null
        }

        val bIsObtained: Boolean = obtainedPillLoc != null
        // Get the local coordinates relative to the entry's own bitmap.
        val localPoint: Point = skillUpLoc ?: obtainedPillLoc ?: throw IllegalStateException("onScrollListEntry:: SkillUp and ObtainedPill locations are both null.")

        val bboxSkillBox: BoundingBox = skillBox(localPoint, bIsObtained)

        // Crop the refined skill box for analysis.
        val croppedSkillBox = game.imageUtils.createSafeBitmap(entry.bitmap, bboxSkillBox, "bboxSkillBox_${entry.index}")
        if (croppedSkillBox == null) {
            MessageLog.e(TAG, "[ERROR] onScrollListEntry:: createSafeBitmap for skillBoxBitmap returned null.")
            return null
        }
        if (game.debugMode) {
            game.imageUtils.saveBitmap(croppedSkillBox, filename = "bboxSkillBox_${entry.index}")
        }

        val cachedPrice: Int? = if (bIsObtained) null else frameText("price${entry.index}")?.replace("[^0-9]".toRegex(), "")?.toIntOrNull()

        // Analyze the entry to extract name, price, and status.
        val skillListEntry: SkillListEntry? = analyzeSkillListEntry(croppedSkillBox, bIsObtained, "${entry.index}", cachedTitle, cachedPrice)
        if (skillListEntry == null) {
            MessageLog.e(TAG, "[ERROR] onScrollListEntry:: (${entry.index}) analysis returned null SkillListEntry.")
            return null
        }

        skillListEntry.evolveState = readEvolveState(entry)
        if (skillListEntry.evolveState == SkillEvolveState.READY) {
            MessageLog.i(TAG, "[SKILLS] Ready to evolve: ${skillListEntry.name} (${skillListEntry.screenPrice} SP)")
        }

        // Translate the local bitmap point back to global screen space coordinates.
        val point = Point(localPoint.x + entry.bbox.x, localPoint.y + entry.bbox.y)

        return Pair(skillListEntry, point)
    }

    /**
     * Parses the entire skill list on the screen to detect all available entries.
     *
     * This function uses a [ScrollList] to iterate through the UI, extracting titles
     * and prices for each visible skill.
     *
     * @param bUseMockData If True, returns predefined mock skill data instead of scanning the screen.
     * @param onEntry Optional callback fired for each detected entry during the scan.
     * @return A mapping of all detected skill names to their [SkillListEntry] objects.
     */
    fun parseSkillListEntries(bUseMockData: Boolean = false, onEntry: OnEntryDetectedCallback? = null): Map<String, SkillListEntry> {
        if (bUseMockData) {
            Log.d(TAG, "[DEBUG] parseSkillListEntries:: Using mock skill list entries.")
            return parseMockSkillListEntries()
        }

        // Initialize the ScrollList helper.
        val list: ScrollList? = ScrollList.create(game)
        if (list == null) {
            MessageLog.e(TAG, "[ERROR] parseSkillListEntries:: Failed to instantiate ScrollList.")
            return emptyMap()
        }

        // Each frame overlaps the last one, so an entry seen before is recognized by its title crop instead of being read again.
        scannedTitles.clear()
        val titlesByIndex: MutableMap<Int, ScannedTitle> = mutableMapOf()
        try {
            list.process(
                settleSeconds = SKILL_LIST_SETTLE_SECONDS,
                // ML Kit costs about the same per call whatever the size, so each frame is read once and every title and price is served from that.
                onFrame = ::startFrame,
                keyExtractor = { entry -> recallOrReadTitle(entry)?.also { titlesByIndex[entry.index] = it }?.title },
            ) { _, entry: ScrollListEntry ->
                // Process each entry bitmap found by the ScrollList.
                val scanned: ScannedTitle? = titlesByIndex[entry.index]
                val res: Pair<SkillListEntry, Point>? = onScrollListEntry(entry, scanned?.title)
                if (res != null) scanned?.name = res.first.name
                // Fire the callback if provided.
                if (onEntry != null && res != null) onEntry.onEntryDetected(this, res.first, res.second) else false
            }
        } finally {
            frameFields = null
            frameBitmap = null
        }

        return entries
    }

    /**
     * Walks the list back up from where the last scan left it and fires [onEntry] for each planned skill. Entries are recognized by the title crops that scan kept, so a frame is
     * read with OCR only when it shows an entry the scan saw clipped. Tapping "+" only redraws that one entry, so the list does not shift under the walk.
     *
     * @param names The skills to fire [onEntry] for. Other entries are passed over without looking for their "+" button.
     * @param onEntry Callback fired for each planned entry with its "+" button. Return true to stop the walk.
     */
    fun revisitSkillListEntries(names: Collection<String>, onEntry: OnEntryDetectedCallback) {
        val list: ScrollList =
            ScrollList.create(game) ?: run {
                MessageLog.e(TAG, "[ERROR] revisitSkillListEntries:: Failed to instantiate ScrollList.")
                return
            }

        val namesByIndex: MutableMap<Int, String> = mutableMapOf()
        try {
            list.process(
                bScrollBottomToTop = true,
                settleSeconds = SKILL_LIST_SETTLE_SECONDS,
                onFrame = ::startFrame,
                keyExtractor = { entry ->
                    // The scan saw some entries clipped at an edge of the list, so their crops will not match the whole entry. Those are read again.
                    recallOrReadTitle(entry)?.also { scanned ->
                        if (scanned.name == null) scanned.name = game.skillDatabase.checkSkillName(scanned.title, fuzzySearch = true)
                        scanned.name?.let { namesByIndex[entry.index] = it }
                    }?.title
                },
            ) { _, entry: ScrollListEntry ->
                val name: String = namesByIndex[entry.index]?.takeIf { it in names } ?: return@process false
                val skillEntry: SkillListEntry = entries[name] ?: return@process false
                val skillUpLoc: Point = ButtonSkillUp.findImageWithBitmap(game.imageUtils, sourceBitmap = entry.bitmap) ?: return@process false
                onEntry.onEntryDetected(this, skillEntry, Point(skillUpLoc.x + entry.bbox.x, skillUpLoc.y + entry.bbox.y))
            }
        } finally {
            frameFields = null
            frameBitmap = null
            // The walk is the last use of the scan's title crops.
            scannedTitles.clear()
        }
    }

    /**
     * Recognizes an entry from an earlier frame by its title crop, or reads its title with OCR and keeps the crop for later.
     *
     * @param entry The entry detected by the [ScrollList].
     * @return The entry's title record, or null when the crop or the OCR failed.
     */
    private fun recallOrReadTitle(entry: ScrollListEntry): ScannedTitle? {
        val cropBitmap: Bitmap = cropSkillListEntryTitle(entry.bitmap, "${entry.index}") ?: return null
        val crop: Mat = toGrayMat(cropBitmap)
        scannedTitles.find(crop)?.let { known ->
            crop.release()
            return known
        }
        val title: String =
            readSkillListEntryTitle(cropBitmap, frameText("title${entry.index}")) ?: run {
                crop.release()
                return null
            }
        return ScannedTitle(title).also { scannedTitles.add(crop, it) }
    }

    /**
     * Arms [frameFields] for a new frame. The fields are read only when an entry first asks for them, so a frame whose entries are all recognized costs no OCR.
     * Only each entry's title and price strips are read, which takes about half as long as reading every word on the frame.
     *
     * @param bitmap The frame.
     * @param frameEntries The entries detected on it.
     */
    private fun startFrame(bitmap: Bitmap, frameEntries: List<ScrollListEntry>) {
        frameBitmap = bitmap
        frameFields =
            lazy {
                val fields = mutableMapOf<String, BoundingBox>()
                for (entry in frameEntries) {
                    val title: BoundingBox = titleRegion(entry.bitmap.width, entry.bitmap.height)
                    fields["title${entry.index}"] = title.copy(x = title.x + entry.bbox.x, y = title.y + entry.bbox.y)
                    // An obtained skill has no "+" button and no price.
                    val skillUpLoc: Point = ButtonSkillUp.findImageWithBitmap(game.imageUtils, sourceBitmap = entry.bitmap) ?: continue
                    val box: BoundingBox = skillBox(skillUpLoc, bIsObtained = false)
                    val price: BoundingBox = priceRegion(box.w, box.h)
                    fields["price${entry.index}"] = price.copy(x = price.x + box.x + entry.bbox.x, y = price.y + box.y + entry.bbox.y)
                }
                game.imageUtils.readFields(bitmap, fields)
            }
    }

    /**
     * Looks up a field read from the current frame.
     *
     * @param name The field name, such as "title3" or "price3".
     * @return The text, or null outside a scan or when nothing was read there.
     */
    private fun frameText(name: String): String? = frameFields?.value?.get(name)?.takeIf { it.isNotEmpty() }

    /**
     * Checks whether the current screen is the [SkillList] screen.
     *
     * @param bitmap Optional [Bitmap] used for detection. If null, a screenshot is taken.
     * @return True if on the [SkillList] screen, False otherwise.
     */
    fun checkSkillListScreen(bitmap: Bitmap? = null): Boolean {
        val srcBitmap: Bitmap = bitmap ?: game.imageUtils.getSourceBitmap()

        // Verify the presence of key UI elements.
        if (ButtonSkillListFullStats.check(game.imageUtils, sourceBitmap = srcBitmap) && LabelSkillListScreenSkillPoints.check(game.imageUtils, sourceBitmap = srcBitmap)) {
            return true
        }

        // Try to handle any blocking dialogs that might be active on this screen.
        if (campaign.handleDialogs() !is DialogHandlerResult.Handled) {
            return false
        }

        // Re-check if we are at the SkillList screen after handling dialogs.
        return (
            ButtonSkillListFullStats.check(game.imageUtils) &&
                LabelSkillListScreenSkillPoints.check(game.imageUtils)
        )
    }

    /**
     * Checks whether the current screen is the [SkillList] screen at the end of career completion.
     *
     * This screen looks identical but might lack certain UI buttons like the message log.
     *
     * @param bitmap Optional [Bitmap] used for detection. If null, a screenshot is taken.
     * @return True if on the career completion [SkillList] screen, False otherwise.
     */
    fun checkCareerCompleteSkillListScreen(bitmap: Bitmap? = null): Boolean {
        val srcBitmap: Bitmap = bitmap ?: game.imageUtils.getSourceBitmap()
        return (!ButtonLog.check(game.imageUtils, sourceBitmap = srcBitmap) && checkSkillListScreen(srcBitmap))
    }

    /**
     * Executes the purchase of a skill.
     *
     * @param name The name of the skill to purchase.
     * @param skillUpButtonLocation The screen location where the [ButtonSkillUp] was detected.
     * @return The updated [SkillListEntry] if successful, or null if name not found or points insufficient.
     */
    fun buySkill(name: String, skillUpButtonLocation: Point): SkillListEntry? {
        val entry: SkillListEntry? = entries[name]
        if (entry == null) {
            MessageLog.w(TAG, "[WARN] buySkill:: Skill \"$name\" not found in initialized entries mapping.")
            return null
        }

        // Check if we have enough points to afford the purchase.
        if (entry.screenPrice > skillPoints) {
            MessageLog.w(TAG, "[WARN] buySkill:: Insufficient skill points (${skillPoints}pt) to buy \"$name\" (${entry.screenPrice}pt).")
            return null
        }

        // Perform the click operation.
        entry.buy(skillUpButtonLocation)
        // Deduct the price from our local tracking of skill points.
        skillPoints -= entry.screenPrice

        return entry
    }

    /** Resets all skill selections in the UI, effectively "selling" any unconfirmed purchases. */
    fun sellAllSkills() {
        for ((_, entry) in getObtainedSkills()) {
            entry.sell()
        }
    }

    /**
     * Retrieves all skills known to the bot.
     *
     * This includes skills that are currently available in the UI as well as virtual skills
     * (not yet detected but known to exist in the database).
     *
     * @return A mapping of skill names to [SkillListEntry] objects.
     */
    fun getAllSkills(): Map<String, SkillListEntry> {
        return entries
    }

    /**
     * Retrieves all skills that are currently available for purchase in the skill list.
     *
     * @return A mapping of available skill names to [SkillListEntry] objects.
     */
    fun getAvailableSkills(): Map<String, SkillListEntry> {
        return entries.filterValues { it.bIsAvailable }
    }

    /**
     * Retrieves all virtual skills (skills not currently present in the UI list).
     *
     * @return A mapping of virtual skill names to [SkillListEntry] objects.
     */
    fun getVirtualSkills(): Map<String, SkillListEntry> {
        return getUnobtainedSkills(includeVirtual = true).filterValues { it.bIsVirtual }
    }

    /**
     * Retrieves all skills that have been successfully purchased.
     *
     * @return A mapping of obtained skill names to [SkillListEntry] objects.
     */
    fun getObtainedSkills(): Map<String, SkillListEntry> {
        return getAllSkills().filterValues { it.bIsObtained }
    }

    /**
     * Retrieves all skills that have not yet been purchased.
     *
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of unobtained skill names to [SkillListEntry] objects.
     */
    fun getUnobtainedSkills(includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()
        return src.filterValues { !it.bIsObtained }
    }

    /**
     * Retrieves all negative (purple) skills.
     *
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of negative skill names to [SkillListEntry] objects.
     */
    fun getNegativeSkills(includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()
        return src.filterValues { it.bIsNegative }
    }

    /**
     * Retrieves all inherited unique skills.
     *
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of inherited unique skill names to [SkillListEntry] objects.
     */
    fun getInheritedUniqueSkills(includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()
        return src.filterValues { it.bIsInheritedUnique }
    }

    /**
     * Retrieves all skills that are not dependent on specific [Trainee] aptitudes.
     *
     * Aptitude-dependent skills are those that only activate for specific [RunningStyle] choices,
     * track distances, or track surfaces (e.g., "Front Runner Savvy ○").
     *
     * @param runningStyle The optional [RunningStyle] to use when filtering out inferred skills.
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of aptitude-independent skill names to [SkillListEntry] objects.
     */
    fun getAptitudeIndependentSkills(runningStyle: RunningStyle? = null, includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()
        val inferredRunningStyleSkills: Map<String, SkillListEntry> = getInferredRunningStyleSkills(runningStyle, includeVirtual)
        return src.filterValues {
            it.runningStyle == null &&
                it.trackDistance == null &&
                it.trackSurface == null &&
                it.name !in inferredRunningStyleSkills
        }
    }

    /**
     * Retrieves all skills restricted to a specific [RunningStyle].
     *
     * @param runningStyle The optional [RunningStyle] to filter by. If null, returns all skills with ANY running style restricted.
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of running style restricted skill names to [SkillListEntry] objects.
     */
    fun getRunningStyleSkills(runningStyle: RunningStyle? = null, includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()
        // If null, then we want to return all skills that have any running style.
        if (runningStyle == null) {
            return src.filterValues { it.runningStyle != null }
        }
        return src.filterValues { it.runningStyle == runningStyle }
    }

    /**
     * Retrieves all skills restricted to a specific [TrackDistance].
     *
     * @param trackDistance The optional [TrackDistance] to filter by. If null, returns all skills with ANY track distance restricted.
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of track distance restricted skill names to [SkillListEntry] objects.
     */
    fun getTrackDistanceSkills(trackDistance: TrackDistance? = null, includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()
        // If null, then we want to return all skills that have any track distance.
        if (trackDistance == null) {
            return src.filterValues { it.trackDistance != null }
        }
        return src.filterValues { it.trackDistance == trackDistance }
    }

    /**
     * Retrieves all skills restricted to a specific [TrackSurface].
     *
     * @param trackSurface The optional [TrackSurface] to filter by. If null, returns all skills with ANY track surface restricted.
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of track surface restricted skill names to [SkillListEntry] objects.
     */
    fun getTrackSurfaceSkills(trackSurface: TrackSurface? = null, includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()
        // If null, then we want to return all skills that have any track surface.
        if (trackSurface == null) {
            return src.filterValues { it.trackSurface != null }
        }
        return src.filterValues { it.trackSurface == trackSurface }
    }

    /**
     * Retrieves all skills that have an inferred [RunningStyle].
     *
     * Inferred running style skills are those that activate based on race positioning (e.g., being in the lead).
     * While technically available to any style, they are primarily useful for specific [RunningStyle] choices.
     *
     * @param runningStyle The optional [RunningStyle] to filter by. If null, returns all skills with ANY inferred style.
     * @param includeVirtual Whether to include virtual skills in the results.
     * @return A mapping of inferred running style skill names to [SkillListEntry] objects.
     */
    fun getInferredRunningStyleSkills(runningStyle: RunningStyle? = null, includeVirtual: Boolean = false): Map<String, SkillListEntry> {
        val src: Map<String, SkillListEntry> = if (includeVirtual) getAllSkills() else getAvailableSkills()

        // Filter out skills that already have an explicit running style restriction.
        val runningStyleSkills: Map<String, SkillListEntry> = getRunningStyleSkills(runningStyle, includeVirtual)

        // If null, then we want to return all skills that have any inferred running style.
        if (runningStyle == null) {
            return src
                .filterValues { it.inferredRunningStyles.isNotEmpty() }
                .filterKeys { it !in runningStyleSkills }
        }
        return src
            .filterValues { runningStyle in it.inferredRunningStyles }
            .filterKeys { it !in runningStyleSkills }
    }

    /**
     * Retrieves all available skills along with their potential virtual upgrades.
     *
     * This expands the available skill list to include virtual entries that represent legitimate
     * next-steps in the upgrade chain for available skills.
     *
     * @return A mapping of skill names to [SkillListEntry] objects.
     */
    fun getAvailableSkillsWithVirtualUpgrades(): Map<String, SkillListEntry> {
        val result: MutableMap<String, SkillListEntry> = getAvailableSkills().toMutableMap()
        val entriesToAdd: MutableMap<String, SkillListEntry> = mutableMapOf()

        for (entry in result.values) {
            val upgrades: List<SkillListEntry> = entry.getUpgrades()
            for (upgrade in upgrades) {
                entriesToAdd[upgrade.name] = upgrade
            }
        }
        return result + entriesToAdd
    }

    /**
     * Retrieves a single [SkillListEntry] by its name.
     *
     * @param name The name of the skill to look up.
     * @return The [SkillListEntry] if found, otherwise null.
     */
    fun getEntry(name: String): SkillListEntry? {
        val result: SkillListEntry? = entries[name]
        if (result == null) {
            MessageLog.w(TAG, "[WARN] getEntry:: No entry found for \"$name\".")
        }
        return result
    }

    /**
     * Prints the details of all skills currently in the list to the [MessageLog].
     *
     * @param skillListEntries Optional custom mapping to print. If null, defaults to available skills.
     * @param verbose If True, prints comprehensive entry details. Otherwise, only names and prices.
     */
    fun printSkillListEntries(skillListEntries: Map<String, SkillListEntry>? = null, verbose: Boolean = false) {
        val entriesToPrint: Map<String, SkillListEntry> = skillListEntries ?: getAvailableSkills()
        MessageLog.v(TAG, "============== Skill List Entries =============")
        for ((name, entry) in entriesToPrint) {
            val entryString: String =
                if (verbose) {
                    "$entry"
                } else {
                    val virtualFlag: String = if (entry.bIsVirtual) " (virtual)" else ""
                    "${entry.price}$virtualFlag"
                }
            MessageLog.v(TAG, "\t$name: $entryString")
        }
        MessageLog.v(TAG, "===============================================")
    }
}
