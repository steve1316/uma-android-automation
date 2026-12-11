package com.steve1316.uma_android_automation.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.uma_android_automation.types.StatName
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Constants

private const val TAG = "[INSIGHT]"

/** Width of the 1080x1920 baseline the gem windows and slot centres were measured on. */
private const val BASELINE_WIDTH = 1080

/** Minimum HSV saturation for a pixel to count toward a goddess colour. */
private const val MIN_SATURATION = 120

/** Minimum HSV value for a pixel to count toward a goddess colour. */
private const val MIN_VALUE = 150

/** Maximum HSV saturation of a near-white glyph pixel. */
private const val WHITE_MAX_SATURATION = 60

/** Minimum HSV value of a near-white glyph pixel. */
private const val WHITE_MIN_VALUE = 215

/** Half the side of the square patch read around each slot centre. */
private const val SLOT_HALF = 15

/** Pixels one colour band needs for a slot to count as filled. Filled slots measure 100 or more of the 900, empty ones about 0. */
private const val SLOT_MIN_PIXELS = 80

/** Margin around the glyph whose saturated pixels give the gem's colour. */
private const val RING = 12

/** Saturated ring pixels needed to name the gem's colour. */
private const val RING_MIN_PIXELS = 20

/** Glyph score a gem without a badge needs. Resting gems score 0.79-1.00 and columns without a gem at most 0.65. */
private const val GLYPH_MIN_SCORE = 0.75

/** Masked glyph score a double needs for its type to be trusted. Doubles score 0.66-0.81 with the runner-up at most 0.59. */
private const val DOUBLE_GLYPH_MIN_SCORE = 0.62

/** "x2" badge score that marks a double. */
private const val X2_MIN_SCORE = 0.70

/** Margin around the "x2" badge left out of the masked glyph match. */
private const val X2_PAD = 3

/** Range of glyph top-left corners tried for a double, relative to the badge's top-left: left, top, right, bottom. */
private val X2_GLYPH_RANGE = intArrayOf(-32, -48, 6, -8)

/** Asset name of each fragment type's glyph mask. */
private val GLYPH_ASSETS =
    mapOf(
        FragmentType.SPEED to "spd",
        FragmentType.STAMINA to "sta",
        FragmentType.POWER to "pow",
        FragmentType.GUTS to "gut",
        FragmentType.WIT to "wit",
        FragmentType.SP to "sp",
    )

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Types

/** One of the three Grandmasters goddesses, whose colour every fragment and Divine Wisdom carries. */
enum class Goddess {
    /** Godolphin Barb. */
    BLUE,

    /** Darley Arabian. */
    RED,

    /** Byerley Turk. */
    YELLOW,
}

/** The stat, or SP, a fragment adds to. */
enum class FragmentType {
    SPEED,
    STAMINA,
    POWER,
    GUTS,
    WIT,
    SP,
}

/** The fragment an action grants, read from the gem on its button. */
data class FragmentGem(
    /** The gem's goddess colour. */
    val goddess: Goddess,
    /** The fragment type, or null when a double's glyph could not be told apart under its badge. */
    val type: FragmentType?,
    /** Whether the gem carries the "x2" badge, so the action grants two fragments. */
    val isDouble: Boolean,
)

/** A glyph mask loaded once from the assets. */
private class Glyph(
    /** The fragment type the glyph stands for. */
    val type: FragmentType,
    /** The 0/255 mask, for `matchTemplate`. */
    val mat: Mat,
    /** The same mask as booleans, for the masked match around a badge. */
    val pixels: BooleanArray,
)

/** Where a glyph matched inside a gem window. */
private data class GlyphMatch(
    /** The fragment type of the glyph. */
    val type: FragmentType,
    /** The match score. */
    val score: Double,
    /** The glyph's left edge inside the window. */
    val x: Int,
    /** The glyph's top edge inside the window. */
    val y: Int,
    /** The glyph's width. */
    val width: Int,
    /** The glyph's height. */
    val height: Int,
)

// //////////////////////////////////////////////////////////////////////////////////////////////////
// //////////////////////////////////////////////////////////////////////////////////////////////////
// Reader

/**
 * Reads Grandmasters' Insight Fragments from the screen by pixel colour: the gem each action grants, the eight slots of the Fragments panel, and the
 * Insight Level text. Windows and centres are on the 1080x1920 baseline and are shifted by `ScreenLayout` for the given anchor. A screen of another
 * width is scaled back to the baseline before reading, so the templates always match at scale 1.
 */
object InsightFragmentReader {
    /** Gem windows on the Training screen per facility, as (x, y, width, height). Pinned to the bottom edge. */
    val TRAINING_GEM_WINDOWS: Map<StatName, IntArray> = StatName.entries.zip(listOf(100, 288, 477, 672, 858)).associate { (stat, x) -> stat to intArrayOf(x - 60, 1390, 120, 210) }

    /** Gem window of the home Rest button, and of the merged Rest & Recreation button in summer camp. */
    val HOME_REST_GEM_WINDOW: IntArray = intArrayOf(0, 1340, 150, 140)

    /** Gem window of the home Recreation button. */
    val HOME_RECREATION_GEM_WINDOW: IntArray = intArrayOf(260, 1550, 150, 140)

    /** Gem window of the home Races button outside summer camp. */
    val HOME_RACES_GEM_WINDOW: IntArray = intArrayOf(760, 1550, 150, 140)

    /** Gem window of the full-size home Races button in summer camp. */
    val CAMP_RACES_GEM_WINDOW: IntArray = intArrayOf(630, 1550, 160, 140)

    /** Insight Level text in the Insight Tree dialog per goddess, as (x, y, width, height). The text is "Unobtained", "Lvl N" or "MAX". */
    val LEVEL_REGIONS: Map<Goddess, IntArray> =
        mapOf(
            Goddess.YELLOW to intArrayOf(130, 350, 190, 50),
            Goddess.RED to intArrayOf(440, 350, 200, 50),
            Goddess.BLUE to intArrayOf(760, 350, 190, 50),
        )

    /** Fragment slot centres on the home and Training screens, slot 1 to 8, filled row by row. Slots 1 and 5 decide the Wisdom's colour. */
    private val SLOT_CENTRES: List<Pair<Int, Int>> = listOf(645, 729, 813, 897).flatMap { y -> listOf(75 to y, 165 to y) }

    /** The glyph masks, loaded on the first gem read. */
    @Volatile
    private var glyphs: List<Glyph>? = null

    /** The grayscale "x2" badge, loaded with the glyphs. */
    @Volatile
    private var x2Badge: Mat? = null

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Pure helpers

    /**
     * Names the goddess whose colour band holds an OpenCV hue.
     *
     * @param hue The hue, 0 to 179.
     * @returns The goddess, or null for a hue between the bands.
     */
    fun goddessForHue(hue: Int): Goddess? =
        when (hue) {
            in 0..10, in 165..179 -> Goddess.RED
            in 15..35 -> Goddess.YELLOW
            in 95..125 -> Goddess.BLUE
            else -> null
        }

    /**
     * Picks the goddess with the most pixels.
     *
     * @param counts Saturated pixels per goddess, from a slot patch or a gem ring.
     * @param minPixels The fewest pixels the winner needs.
     * @returns The goddess, or null on a tie or when no goddess reaches `minPixels`.
     */
    fun majorityGoddess(counts: Map<Goddess, Int>, minPixels: Int): Goddess? {
        val best = counts.maxByOrNull { it.value } ?: return null
        if (best.value < minPixels || counts.count { it.value == best.value } > 1) return null
        return best.key
    }

    /**
     * Parses the Insight Level text under a goddess in the Insight Tree dialog.
     *
     * @param text The OCR text of one `LEVEL_REGIONS` box, such as "Lvl 3", "MAX" or "Unobtained".
     * @returns The level 0 to 5, or null when the text is not a level.
     */
    fun parseInsightLevel(text: String): Int? {
        val upper = text.trim().uppercase()
        return when {
            upper.isEmpty() -> null
            "MAX" in upper -> 5
            upper.startsWith("UNOB") -> 0
            else -> Regex("""\d""").find(upper)?.value?.toInt()?.takeIf { it in 1..5 }
        }
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Screen readers

    /**
     * Reads the colour of each of the eight fragment slots. A pale "ghost" of the next fragment is unsaturated, so it reads as empty.
     *
     * @param bitmap The home or Training screenshot.
     * @param anchor The edge the Fragments panel is pinned to on a tall screen.
     * @returns Slots 1 to 8, each a goddess or null when empty.
     */
    fun readSlots(bitmap: Bitmap, anchor: Anchor = Anchor.TOP): List<Goddess?> {
        val left = SLOT_CENTRES.minOf { it.first } - SLOT_HALF
        val top = SLOT_CENTRES.minOf { it.second } - SLOT_HALF
        val panel = intArrayOf(left, top, SLOT_CENTRES.maxOf { it.first } + SLOT_HALF - left, SLOT_CENTRES.maxOf { it.second } + SLOT_HALF - top)
        val hsv = cropHsv(bitmap, ScreenLayout.region(panel, anchor)) ?: return List(SLOT_CENTRES.size) { null }
        val pixels = hsvBytes(hsv)
        val width = hsv.cols()
        val height = hsv.rows()
        hsv.release()
        return SLOT_CENTRES.map { (x, y) ->
            val cx = x - left
            val cy = y - top
            majorityGoddess(countGoddessPixels(pixels, width, height, cx - SLOT_HALF, cy - SLOT_HALF, cx + SLOT_HALF, cy + SLOT_HALF), SLOT_MIN_PIXELS)
        }
    }

    /**
     * Reads the gem inside one action's window. Read a facility's gem while it is not raised, since the raised gem's colour ring catches the blue Failure
     * bubble.
     *
     * @param context The context whose assets hold the glyph templates, from `Game.myContext`.
     * @param bitmap The screenshot.
     * @param window The search window, one of this object's `*_GEM_WINDOW(S)`.
     * @param anchor The edge the button is pinned to on a tall screen.
     * @returns The gem, or null when the window holds none (turns 1-2, a full tree, the absorb turn) or its colour cannot be read.
     */
    fun readGem(context: Context, bitmap: Bitmap, window: IntArray, anchor: Anchor = Anchor.BOTTOM): FragmentGem? {
        val glyphs = loadTemplates(context) ?: return null
        val badge = x2Badge ?: return null
        val rgb = cropRgb(bitmap, ScreenLayout.region(window, anchor)) ?: return null
        val hsv = Mat()
        val mask = Mat()
        val gray = Mat()
        try {
            Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
            Core.inRange(hsv, Scalar(0.0, 0.0, WHITE_MIN_VALUE.toDouble()), Scalar(180.0, WHITE_MAX_SATURATION.toDouble(), 255.0), mask)
            Imgproc.cvtColor(rgb, gray, Imgproc.COLOR_RGB2GRAY)

            val (badgeScore, badgeX, badgeY) = bestMatch(gray, badge)
            val isDouble = badgeScore >= X2_MIN_SCORE
            val match =
                if (isDouble) {
                    matchAroundBadge(mask, badgeX, badgeY, badge.cols(), badge.rows(), glyphs)
                } else {
                    glyphs.map { glyph -> bestMatch(mask, glyph.mat).let { (score, x, y) -> GlyphMatch(glyph.type, score, x, y, glyph.mat.cols(), glyph.mat.rows()) } }.maxBy { it.score }
                }
            if (!isDouble && match.score < GLYPH_MIN_SCORE) return null

            val ring = countGoddessPixels(hsvBytes(hsv), hsv.cols(), hsv.rows(), match.x - RING, match.y - RING, match.x + match.width + RING, match.y + match.height + RING)
            val goddess = majorityGoddess(ring, RING_MIN_PIXELS) ?: return null
            val type = if (isDouble && match.score < DOUBLE_GLYPH_MIN_SCORE) null else match.type
            return FragmentGem(goddess, type, isDouble)
        } finally {
            rgb.release()
            hsv.release()
            mask.release()
            gray.release()
        }
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Internals

    /**
     * Loads the glyph masks and the "x2" badge once.
     *
     * @param context The context whose assets hold the templates.
     * @returns The glyphs, or null when an asset could not be loaded.
     */
    private fun loadTemplates(context: Context): List<Glyph>? {
        glyphs?.let { return it }
        synchronized(this) {
            glyphs?.let { return it }
            return try {
                val loaded =
                    GLYPH_ASSETS.map { (type, name) ->
                        val gray = loadGray(context, "components/icon/grandmasters_glyph_$name")
                        Imgproc.threshold(gray, gray, 127.0, 255.0, Imgproc.THRESH_BINARY)
                        val bytes = ByteArray(gray.cols() * gray.rows())
                        gray.get(0, 0, bytes)
                        Glyph(type, gray, BooleanArray(bytes.size) { bytes[it].toInt() != 0 })
                    }
                x2Badge = loadGray(context, "components/icon/grandmasters_x2")
                glyphs = loaded
                loaded
            } catch (e: Exception) {
                MessageLog.e(TAG, "[ERROR] loadTemplates:: Could not load the fragment gem templates: ${e.message}")
                null
            }
        }
    }

    /**
     * Loads an asset image as a grayscale mat.
     *
     * @param context The context whose assets hold the image.
     * @param name The image path under `images/`, without the extension.
     * @returns The grayscale mat.
     */
    private fun loadGray(context: Context, name: String): Mat {
        val bitmap = context.assets.open("images/$name.png").use { BitmapFactory.decodeStream(it) }
        val rgba = Mat()
        Utils.bitmapToMat(bitmap, rgba)
        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        return gray
    }

    /**
     * Crops a baseline region out of a screenshot as an RGB mat at baseline scale.
     *
     * @param bitmap The screenshot.
     * @param region The (x, y, width, height) region on the baseline, already shifted for the layout.
     * @returns The RGB crop, or null when the region lies off the screen.
     */
    private fun cropRgb(bitmap: Bitmap, region: IntArray): Mat? {
        val scale = bitmap.width / BASELINE_WIDTH.toDouble()
        val x = (region[0] * scale).roundToInt().coerceIn(0, bitmap.width - 1)
        val y = (region[1] * scale).roundToInt().coerceIn(0, bitmap.height - 1)
        val width = min((region[2] * scale).roundToInt(), bitmap.width - x)
        val height = min((region[3] * scale).roundToInt(), bitmap.height - y)
        if (width <= 0 || height <= 0) return null

        val crop = Bitmap.createBitmap(bitmap, x, y, width, height)
        val rgba = Mat()
        Utils.bitmapToMat(crop, rgba)
        if (crop !== bitmap) crop.recycle()
        // `bitmapToMat` yields RGBA, so drop the alpha with RGBA2RGB. BGR2RGB would swap red and blue.
        val rgb = Mat()
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        rgba.release()
        if (scale != 1.0) Imgproc.resize(rgb, rgb, Size(region[2].toDouble(), region[3].toDouble()))
        return rgb
    }

    /**
     * Crops a baseline region out of a screenshot as an HSV mat at baseline scale.
     *
     * @param bitmap The screenshot.
     * @param region The (x, y, width, height) region on the baseline, already shifted for the layout.
     * @returns The HSV crop, or null when the region lies off the screen.
     */
    private fun cropHsv(bitmap: Bitmap, region: IntArray): Mat? {
        val rgb = cropRgb(bitmap, region) ?: return null
        val hsv = Mat()
        Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
        rgb.release()
        return hsv
    }

    /**
     * Copies an HSV mat into a byte array of interleaved H, S, V values.
     *
     * @param hsv The HSV mat.
     * @returns The pixel bytes, three per pixel, row by row.
     */
    private fun hsvBytes(hsv: Mat): ByteArray = ByteArray(hsv.cols() * hsv.rows() * 3).also { hsv.get(0, 0, it) }

    /**
     * Counts the saturated pixels of each goddess colour inside a box.
     *
     * @param hsv The HSV bytes, from `hsvBytes`.
     * @param width The image width.
     * @param height The image height.
     * @param left The box's left edge, clamped to the image.
     * @param top The box's top edge, clamped to the image.
     * @param right The box's right edge, exclusive and clamped.
     * @param bottom The box's bottom edge, exclusive and clamped.
     * @returns The pixel count per goddess.
     */
    private fun countGoddessPixels(hsv: ByteArray, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): Map<Goddess, Int> {
        val counts = mutableMapOf<Goddess, Int>()
        for (y in max(0, top) until min(height, bottom)) {
            for (x in max(0, left) until min(width, right)) {
                val i = (y * width + x) * 3
                if ((hsv[i + 1].toInt() and 0xFF) < MIN_SATURATION || (hsv[i + 2].toInt() and 0xFF) < MIN_VALUE) continue
                val goddess = goddessForHue(hsv[i].toInt() and 0xFF) ?: continue
                counts[goddess] = (counts[goddess] ?: 0) + 1
            }
        }
        return counts
    }

    /**
     * Finds the best `TM_CCOEFF_NORMED` match of a template.
     *
     * @param image The image to search.
     * @param template The template, smaller than the image.
     * @returns The score and the match's top-left x and y.
     */
    private fun bestMatch(image: Mat, template: Mat): Triple<Double, Int, Int> {
        val result = Mat()
        Imgproc.matchTemplate(image, template, result, Imgproc.TM_CCOEFF_NORMED)
        val best = Core.minMaxLoc(result)
        result.release()
        return Triple(best.maxVal, best.maxLoc.x.toInt(), best.maxLoc.y.toInt())
    }

    /**
     * Matches each glyph up and to the left of an "x2" badge, scoring only the pixels the badge does not cover. The badge's white outline merges with
     * the glyph's lower-right in the white mask, so a plain match would mix the two.
     *
     * @param mask The window's white mask.
     * @param badgeX The badge's left edge in the window.
     * @param badgeY The badge's top edge in the window.
     * @param badgeWidth The badge template's width.
     * @param badgeHeight The badge template's height.
     * @param glyphs The glyph masks.
     * @returns The best glyph and where it matched.
     */
    private fun matchAroundBadge(mask: Mat, badgeX: Int, badgeY: Int, badgeWidth: Int, badgeHeight: Int, glyphs: List<Glyph>): GlyphMatch {
        val width = mask.cols()
        val height = mask.rows()
        val bytes = ByteArray(width * height).also { mask.get(0, 0, it) }
        val image = BooleanArray(bytes.size) { bytes[it].toInt() != 0 }
        val covered = BooleanArray(bytes.size)
        for (y in max(0, badgeY - X2_PAD) until min(height, badgeY + badgeHeight + X2_PAD)) {
            for (x in max(0, badgeX - X2_PAD) until min(width, badgeX + badgeWidth + X2_PAD)) covered[y * width + x] = true
        }

        return glyphs.map { glyph ->
            val glyphWidth = glyph.mat.cols()
            val glyphHeight = glyph.mat.rows()
            var best = GlyphMatch(glyph.type, -1.0, 0, 0, glyphWidth, glyphHeight)
            for (v in max(0, badgeY + X2_GLYPH_RANGE[1])..min(height - glyphHeight, badgeY + X2_GLYPH_RANGE[3])) {
                for (u in max(0, badgeX + X2_GLYPH_RANGE[0])..min(width - glyphWidth, badgeX + X2_GLYPH_RANGE[2])) {
                    val score = maskedCorrelation(image, covered, width, u, v, glyph.pixels, glyphWidth, glyphHeight)
                    if (score > best.score) best = best.copy(score = score, x = u, y = v)
                }
            }
            best
        }.maxBy { it.score }
    }

    /**
     * Pearson correlation of a glyph with the mask at one spot, over the pixels outside the badge.
     *
     * @param image The window's white mask as booleans.
     * @param covered Which window pixels the badge covers.
     * @param width The window width.
     * @param u The glyph's left edge in the window.
     * @param v The glyph's top edge in the window.
     * @param glyph The glyph mask as booleans.
     * @param glyphWidth The glyph width.
     * @param glyphHeight The glyph height.
     * @returns The correlation, -1 to 1, or 0 when either side is flat.
     */
    private fun maskedCorrelation(image: BooleanArray, covered: BooleanArray, width: Int, u: Int, v: Int, glyph: BooleanArray, glyphWidth: Int, glyphHeight: Int): Double {
        var n = 0
        var sumA = 0
        var sumB = 0
        var sumAB = 0
        for (y in 0 until glyphHeight) {
            val row = (v + y) * width + u
            for (x in 0 until glyphWidth) {
                if (covered[row + x]) continue
                val a = if (image[row + x]) 1 else 0
                val b = if (glyph[y * glyphWidth + x]) 1 else 0
                n++
                sumA += a
                sumB += b
                sumAB += a * b
            }
        }
        if (n == 0) return 0.0
        // For 0/1 values the sum of squares equals the sum, so the variances need no second pass.
        val covariance = sumAB - sumA.toDouble() * sumB / n
        val varianceA = sumA - sumA.toDouble() * sumA / n
        val varianceB = sumB - sumB.toDouble() * sumB / n
        val norm = sqrt(varianceA * varianceB)
        return if (norm > 0) covariance / norm else 0.0
    }
}
