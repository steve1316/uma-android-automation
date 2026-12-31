package com.steve1316.uma_android_automation.utils

import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.ErrorThrottle
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.MS_PER_DAY
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.TurnDeduper
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.errorFileName
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.formatElapsedForFile
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.formatSessionName
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.isSessionExpired
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.parseErrorLogLine
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.parseSessionTimestampMs
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.pruneExpiredDebugSessions
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.slugify
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.turnFileName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.time.ZoneOffset

class ScreenshotArchivePolicyTest {
    private val utc = ZoneOffset.UTC

    @Test
    fun `isSessionExpired handles boundaries, current session, fallback, and clamping`() {
        val baseMs = parseSessionTimestampMs("2026-12-20_12-00-00", utc)!!
        val name = formatSessionName(baseMs, utc)
        assertEquals("2026-12-20_12-00-00", name)

        // Exactly 7 days old -> kept (strictly greater than window required).
        assertFalse(isSessionExpired(name, 0L, baseMs + 7 * MS_PER_DAY, 7, null, utc))
        // 7 days + 1 ms -> expired.
        assertTrue(isSessionExpired(name, 0L, baseMs + 7 * MS_PER_DAY + 1, 7, null, utc))
        // Fresh -> kept.
        assertFalse(isSessionExpired(name, 0L, baseMs + 2 * MS_PER_DAY, 7, null, utc))
        // Active current session -> never expired even if older than retention.
        assertFalse(isSessionExpired(name, 0L, baseMs + 30 * MS_PER_DAY, 7, name, utc))
        // Non-timestamp folder falls back to lastModifiedMs.
        assertTrue(isSessionExpired("custom_session", baseMs, baseMs + 8 * MS_PER_DAY, 7, null, utc))
        assertFalse(isSessionExpired("custom_session", 0L, baseMs + 8 * MS_PER_DAY, 7, null, utc))
        // retentionDays <= 0 clamped to 1 day.
        assertFalse(isSessionExpired(name, 0L, baseMs + 12 * 3_600_000L, 0, null, utc))
        assertTrue(isSessionExpired(name, 0L, baseMs + MS_PER_DAY + 1, 0, null, utc))
    }

    @Test
    fun `parseErrorLogLine parses timestamped and timestampless ERROR lines only`() {
        val ts = parseErrorLogLine("00:12:34.567 [ERROR] [ERROR] updateDate:: Failed!", "99-99-99-999")
        assertNotNull(ts)
        assertEquals("00-12-34-567", ts!!.elapsedDash)
        assertEquals("updatedate-failed", ts.slug)

        val leadingNewline = parseErrorLogLine("\n01:02:03.004 [ERROR] [SKILLS] Boom", "99-99-99-999")
        assertNotNull(leadingNewline)
        assertEquals("01-02-03-004", leadingNewline!!.elapsedDash)
        assertEquals("boom", leadingNewline.slug)

        val multiline = parseErrorLogLine("00:05:00.000 [ERROR] Crash\njava.lang.IllegalStateException", "99-99-99-999")
        assertNotNull(multiline)
        assertEquals("00-05-00-000", multiline!!.elapsedDash)

        val noTs = parseErrorLogLine("[ERROR] [RESTART] Giving up", "00-07-08-009")
        assertNotNull(noTs)
        assertEquals("00-07-08-009", noTs!!.elapsedDash)
        assertEquals("giving-up", noTs.slug)

        assertNull(parseErrorLogLine("00:12:34.567 [INFO] [INFO] Normal line", "00-00-00-000"))
        assertNull(parseErrorLogLine("00:12:34.567 [WARN] [WARN] Something", "00-00-00-000"))
        assertNull(parseErrorLogLine("00:12:34.567 [DEBUG] [DEBUG] Trace", "00-00-00-000"))
        assertNull(parseErrorLogLine("00:12:34.567 [VERBOSE] [VERBOSE] Poll", "00-00-00-000"))
        assertNull(parseErrorLogLine("00:12:34.567 [ERROR] [SCREENSHOT] failed write", "00-00-00-000"))
    }

    @Test
    fun `naming helpers and slugify normalize turns, special chars, and length`() {
        assertEquals("T001_00-01-12-345_main.jpg", turnFileName(1, "00-01-12-345", "main"))
        assertEquals("T000_00-00-00-000_turn.jpg", turnFileName(-3, "00-00-00-000", "[TAG] !!!"))
        assertEquals("2026-12-31_13-07-40_T042_00-14-22-315_some-error.png", errorFileName("2026-12-31_13-07-40", 42, "00-14-22-315", "[ERROR] Some Error!"))
        assertEquals("2026-12-31_13-07-40_T000_00-00-05-001_error.png", errorFileName("2026-12-31_13-07-40", 0, "00-00-05-001", ""))
        assertEquals("01-23-45-678", formatElapsedForFile("01:23:45.678"))
        assertEquals("00-00-00-000", formatElapsedForFile("not-a-stamp"))

        val longSlug = slugify("a".repeat(80), "error")
        assertEquals(ScreenshotArchivePolicy.SLUG_MAX_LENGTH, longSlug.length)
        assertEquals("fallback", slugify("[ONLY_TAG]", "fallback"))
    }

    @Test
    fun `ErrorThrottle deduplicates frames and slugs, enforces cooldown, cap, and reset`() {
        val throttle = ErrorThrottle(sameSlugCooldownMs = 15_000L, maxPerRun = 3)

        assertEquals(ErrorThrottle.Decision.Allow, throttle.checkAndRecord(100, "err-a", 1_000L))
        // Same frame identity -> skipped even with different slug.
        assertEquals(ErrorThrottle.Decision.SkipDuplicate, throttle.checkAndRecord(100, "err-b", 2_000L))
        // Same slug within cooldown on new frame -> skipped.
        assertEquals(ErrorThrottle.Decision.SkipDuplicate, throttle.checkAndRecord(101, "err-a", 10_000L))
        // Different slug on new frame -> allowed immediately.
        assertEquals(ErrorThrottle.Decision.Allow, throttle.checkAndRecord(102, "err-b", 10_000L))
        // Same slug after cooldown on new frame -> allowed.
        assertEquals(ErrorThrottle.Decision.Allow, throttle.checkAndRecord(103, "err-a", 16_001L))

        // Cap reached: warns once.
        assertEquals(ErrorThrottle.Decision.SkipCapReached(justReached = true), throttle.checkAndRecord(104, "err-c", 20_000L))
        assertEquals(ErrorThrottle.Decision.SkipCapReached(justReached = false), throttle.checkAndRecord(105, "err-d", 21_000L))

        // Reset clears counters and dedup state.
        throttle.reset()
        assertEquals(ErrorThrottle.Decision.Allow, throttle.checkAndRecord(100, "err-a", 21_000L))
    }

    @Test
    fun `TurnDeduper allows each turn-tag pair once per run`() {
        val deduper = TurnDeduper()
        assertTrue(deduper.markIfNew(1, "main"))
        assertFalse(deduper.markIfNew(1, "main"))
        assertTrue(deduper.markIfNew(1, "mandatory-race"))
        assertTrue(deduper.markIfNew(2, "main"))
        deduper.reset()
        assertTrue(deduper.markIfNew(1, "main"))
    }

    @Test
    fun `pruneExpiredDebugSessions deletes only expired debug folders and never touches sibling error folder`(
        @TempDir tempDir: Path,
    ) {
        val screenshotsRoot = tempDir.resolve("screenshots").toFile()
        val debugRoot = File(screenshotsRoot, "debug").apply { mkdirs() }
        val errorRoot = File(screenshotsRoot, "error").apply { mkdirs() }

        val nowMs = parseSessionTimestampMs("2026-12-31_12-00-00", utc)!!
        val expiredDir = File(debugRoot, "2026-12-20_12-00-00").apply { mkdirs() }
        File(expiredDir, "T001_00-00-10-000_main.jpg").writeText("old")

        val activeOldDir = File(debugRoot, "2026-12-01_12-00-00").apply { mkdirs() }
        File(activeOldDir, "T001_00-00-10-000_main.jpg").writeText("active")

        val freshDir = File(debugRoot, "2026-12-29_12-00-00").apply { mkdirs() }
        File(freshDir, "T001_00-00-10-000_main.jpg").writeText("fresh")

        val oldErrorFile = File(errorRoot, "2026-10-31_12-00-00_T012_00-04-00-000_err.png")
        oldErrorFile.writeText("keep-forever")
        oldErrorFile.setLastModified(nowMs - 60 * MS_PER_DAY)

        val pruned =
            pruneExpiredDebugSessions(
                debugRoot = debugRoot,
                nowMs = nowMs,
                retentionDays = 7,
                currentSessionName = activeOldDir.name,
                zoneId = utc,
            )

        assertEquals(1, pruned)
        assertFalse(expiredDir.exists())
        assertTrue(activeOldDir.exists())
        assertTrue(freshDir.exists())
        assertTrue(oldErrorFile.exists())
    }
}
