package com.steve1316.uma_android_automation.utils

import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure JVM naming, parsing, throttling, deduplication, and retention policy helpers for [ScreenshotArchive].
 * Kept free of Android framework dependencies so every branch can be unit-tested directly with JUnit 5.
 */
object ScreenshotArchivePolicy {
    /** Default retention window in days for per-turn debug screenshots. */
    const val DEFAULT_RETENTION_DAYS = 7

    /** Minimum configurable retention window in days. */
    const val MIN_RETENTION_DAYS = 1

    /** Maximum configurable retention window in days. */
    const val MAX_RETENTION_DAYS = 30

    /** JPEG compression quality used for per-turn debug screenshots. */
    const val TURN_JPEG_QUALITY = 85

    /** Cooldown before another error screenshot with the same slug is captured. */
    const val SAME_SLUG_COOLDOWN_MS = 15_000L

    /** Maximum number of error screenshots saved per run to guard against error loops. */
    const val MAX_ERRORS_PER_RUN = 50

    /** Maximum slug length retained in screenshot file names. */
    const val SLUG_MAX_LENGTH = 48

    /** Prefix emitted by [ScreenshotArchive] log lines; excluded defensively from error triggers. */
    const val SCREENSHOT_LOG_TAG = "[SCREENSHOT]"

    /** Milliseconds in one 24-hour day. */
    const val MS_PER_DAY = 86_400_000L

    /** Folder timestamp format (`yyyy-MM-dd_HH-mm-ss`). */
    private val SESSION_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.US)

    /** Matches a full timestamped log line emitted by `MessageLog`. */
    private val TIMESTAMPED_LOG_REGEX = Regex("""^\n?(\d{2}):(\d{2}):(\d{2})\.(\d{3}) \[(\w+)] (.*)""", RegexOption.DOT_MATCHES_ALL)

    /** Matches a timestamp-less log line emitted by `MessageLog` when `skipPrintTime = true`. */
    private val TIMESTAMPLESS_LOG_REGEX = Regex("""^\n?\[(\w+)] (.*)""", RegexOption.DOT_MATCHES_ALL)

    /** Matches an elapsed stamp formatted as `HH:MM:SS.mmm`. */
    private val ELAPSED_REGEX = Regex("""^(\d{2}):(\d{2}):(\d{2})\.(\d{3})$""")

    /** Matches bracketed tags such as `[ERROR]` or `[TRAINING]` stripped when building slugs. */
    private val BRACKET_TAG_REGEX = Regex("""\[[^\]]*]""")

    /** Matches runs of characters unsafe for filenames. */
    private val UNSAFE_SLUG_REGEX = Regex("[^a-z0-9]+")

    /** Parsed `ERROR` log line fields needed for naming an error screenshot. */
    data class ParsedErrorLine(
        /** Elapsed stamp formatted with dashes (`HH-MM-SS-mmm`). */
        val elapsedDash: String,
        /** File-safe slug of the error text. */
        val slug: String,
    )

    /**
     * Formats an epoch timestamp as a session folder name (`yyyy-MM-dd_HH-mm-ss`).
     *
     * @param epochMs Timestamp in milliseconds since epoch.
     * @param zoneId Time zone used for formatting; defaults to the device/system zone.
     * @return Formatted timestamp string.
     */
    fun formatSessionName(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zoneId).format(SESSION_FORMATTER)

    /**
     * Parses a session folder name (`yyyy-MM-dd_HH-mm-ss`) into epoch milliseconds.
     *
     * @param name Folder name to parse.
     * @param zoneId Time zone used for interpretation; defaults to the device/system zone.
     * @return Epoch milliseconds, or null when [name] does not match the expected format.
     */
    fun parseSessionTimestampMs(name: String, zoneId: ZoneId = ZoneId.systemDefault()): Long? =
        try {
            LocalDateTime.parse(name, SESSION_FORMATTER).atZone(zoneId).toInstant().toEpochMilli()
        } catch (_: Exception) {
            null
        }

    /**
     * Determines whether a per-turn debug session directory has exceeded the retention window.
     *
     * @param sessionName Directory name of the candidate session.
     * @param fallbackLastModifiedMs Last-modified timestamp used when [sessionName] is not a parseable timestamp.
     * @param nowMs Current wall-clock time in milliseconds.
     * @param retentionDays Configured retention window in days (clamped to at least [MIN_RETENTION_DAYS]).
     * @param currentSessionName Active session directory name, which is never expired.
     * @param zoneId Time zone used for parsing [sessionName].
     * @return True when the session directory should be pruned.
     */
    fun isSessionExpired(
        sessionName: String,
        fallbackLastModifiedMs: Long,
        nowMs: Long,
        retentionDays: Int,
        currentSessionName: String?,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (sessionName == currentSessionName) return false
        val clampedDays = retentionDays.coerceAtLeast(MIN_RETENTION_DAYS)
        val sessionMs = parseSessionTimestampMs(sessionName, zoneId) ?: fallbackLastModifiedMs
        if (sessionMs <= 0L) return false
        return (nowMs - sessionMs) > clampedDays * MS_PER_DAY
    }

    /**
     * Converts arbitrary log text into a short, lowercase, file-safe slug.
     *
     * @param text Input text.
     * @param fallback Value returned when stripping leaves nothing.
     * @return File-safe slug.
     */
    fun slugify(text: String, fallback: String = "error"): String =
        text.replace(BRACKET_TAG_REGEX, " ")
            .lowercase(Locale.US)
            .replace(UNSAFE_SLUG_REGEX, "-")
            .trim('-')
            .take(SLUG_MAX_LENGTH)
            .trimEnd('-')
            .ifEmpty { fallback }

    /**
     * Converts an elapsed stamp like `00:12:34.567` into `00-12-34-567`.
     *
     * @param elapsedStr Elapsed time string from `MessageLog.getElapsedTimeString()`.
     * @return Dash-separated stamp, or `00-00-00-000` when blank or unmatched.
     */
    fun formatElapsedForFile(elapsedStr: String): String {
        val match = ELAPSED_REGEX.matchEntire(elapsedStr.trim()) ?: return "00-00-00-000"
        val (h, m, s, ms) = match.destructured
        return "$h-$m-$s-$ms"
    }

    /**
     * Parses a raw `MessageLog` event string and extracts error capture metadata if it represents an `ERROR` line.
     * Lines containing [SCREENSHOT_LOG_TAG] are ignored defensively to prevent recursive triggers.
     *
     * @param rawMessage Raw message string from `JSEvent("MessageLog", ...)`.
     * @param fallbackElapsedDash Elapsed stamp used for timestamp-less log lines.
     * @return Parsed fields when the line is an eligible `ERROR`, or null otherwise.
     */
    fun parseErrorLogLine(rawMessage: String, fallbackElapsedDash: String): ParsedErrorLine? {
        TIMESTAMPED_LOG_REGEX.matchEntire(rawMessage)?.let { match ->
            val (h, m, s, ms, level, text) = match.destructured
            if (level != "ERROR" || text.contains(SCREENSHOT_LOG_TAG)) return null
            return ParsedErrorLine(elapsedDash = "$h-$m-$s-$ms", slug = slugify(text, "error"))
        }
        TIMESTAMPLESS_LOG_REGEX.matchEntire(rawMessage)?.let { match ->
            val (level, text) = match.destructured
            if (level != "ERROR" || text.contains(SCREENSHOT_LOG_TAG)) return null
            return ParsedErrorLine(elapsedDash = fallbackElapsedDash, slug = slugify(text, "error"))
        }
        return null
    }

    /**
     * Builds the filename for a per-turn debug JPEG screenshot.
     *
     * @param turn Turn number (negative values are clamped to 0).
     * @param elapsedDash Elapsed run timestamp formatted with dashes (`HH-MM-SS-mmm`).
     * @param tag Short stage tag such as `main` or `mandatory-race`.
     * @return Filename like `T024_00-09-10-123_main.jpg`.
     */
    fun turnFileName(turn: Int, elapsedDash: String, tag: String): String =
        "T%03d_%s_%s.jpg".format(Locale.US, turn.coerceAtLeast(0), elapsedDash, slugify(tag, "turn"))

    /**
     * Builds the filename for a persistent lossless error PNG screenshot.
     *
     * @param wallStamp Wall-clock timestamp formatted as `yyyy-MM-dd_HH-mm-ss`.
     * @param turn Turn number (negative values are clamped to 0).
     * @param elapsedDash Elapsed run timestamp formatted with dashes (`HH-MM-SS-mmm`).
     * @param slug Error description or slug.
     * @return Filename like `2026-12-31_13-07-40_T042_00-14-22-315_some-error.png`.
     */
    fun errorFileName(wallStamp: String, turn: Int, elapsedDash: String, slug: String): String =
        "%s_T%03d_%s_%s.png".format(Locale.US, wallStamp, turn.coerceAtLeast(0), elapsedDash, slugify(slug, "error"))

    /**
     * Rate-limits and deduplicates error screenshot captures within a single run.
     *
     * @param sameSlugCooldownMs Minimum time between consecutive captures with the same slug.
     * @param maxPerRun Maximum number of error screenshots allowed in one run.
     */
    class ErrorThrottle(
        val sameSlugCooldownMs: Long = SAME_SLUG_COOLDOWN_MS,
        val maxPerRun: Int = MAX_ERRORS_PER_RUN,
    ) {
        private var count = 0
        private var capWarned = false
        private var lastFrameIdentity = 0
        private val lastSavedBySlug = mutableMapOf<String, Long>()

        /** Result of evaluating a candidate error screenshot capture. */
        sealed class Decision {
            /** Capture should proceed. */
            object Allow : Decision()

            /** Capture was suppressed as a duplicate frame or within the slug cooldown. */
            object SkipDuplicate : Decision()

            /** Capture was suppressed because the per-run cap has been reached. */
            data class SkipCapReached(
                /** True only on the first call that hits the cap, so a warning is logged once. */
                val justReached: Boolean,
            ) : Decision()
        }

        /**
         * Evaluates whether an error screenshot should be saved and records its state if allowed.
         *
         * @param frameIdentity Identity hash of the candidate frame (`0` disables frame deduplication).
         * @param slug Normalized slug identifying the error.
         * @param nowMs Current wall-clock time in milliseconds.
         * @return The throttling [Decision].
         */
        @Synchronized
        fun checkAndRecord(frameIdentity: Int, slug: String, nowMs: Long): Decision {
            if (count >= maxPerRun) {
                val justReached = !capWarned
                capWarned = true
                return Decision.SkipCapReached(justReached)
            }
            if (frameIdentity != 0 && frameIdentity == lastFrameIdentity) {
                return Decision.SkipDuplicate
            }
            val lastForSlug = lastSavedBySlug[slug]
            if (lastForSlug != null && (nowMs - lastForSlug) < sameSlugCooldownMs) {
                return Decision.SkipDuplicate
            }
            count++
            lastFrameIdentity = frameIdentity
            lastSavedBySlug[slug] = nowMs
            return Decision.Allow
        }

        /** Resets all counters and dedup state for a new run. */
        @Synchronized
        fun reset() {
            count = 0
            capWarned = false
            lastFrameIdentity = 0
            lastSavedBySlug.clear()
        }
    }

    /** Deduplicates per-turn debug captures so re-entering the Main screen on the same turn does not save twice. */
    class TurnDeduper {
        private val seen = mutableSetOf<Pair<Int, String>>()

        /**
         * Records `(turn, tag)` if it has not been seen in the current run.
         *
         * @param turn Current turn number.
         * @param tag Capture stage tag.
         * @return True if this `(turn, tag)` pair is new and should be captured.
         */
        @Synchronized
        fun markIfNew(turn: Int, tag: String): Boolean = seen.add(turn to tag)

        /** Clears all recorded turns for a new run. */
        @Synchronized
        fun reset() {
            seen.clear()
        }
    }

    /**
     * Deletes expired session subdirectories directly under [debugRoot].
     * Never touches sibling directories (such as `screenshots/error`).
     *
     * @param debugRoot The `screenshots/debug` directory.
     * @param nowMs Current wall-clock time in milliseconds.
     * @param retentionDays Retention window in days.
     * @param currentSessionName Active session directory name, never deleted.
     * @param zoneId Time zone used to parse session directory names.
     * @return Number of expired session directories deleted.
     */
    fun pruneExpiredDebugSessions(
        debugRoot: File,
        nowMs: Long,
        retentionDays: Int,
        currentSessionName: String?,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Int {
        if (!debugRoot.isDirectory) return 0
        val children = debugRoot.listFiles() ?: return 0
        var pruned = 0
        for (child in children) {
            if (!child.isDirectory) continue
            if (isSessionExpired(child.name, child.lastModified(), nowMs, retentionDays, currentSessionName, zoneId)) {
                if (child.deleteRecursively()) {
                    pruned++
                }
            }
        }
        return pruned
    }
}
