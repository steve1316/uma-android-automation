package com.steve1316.uma_android_automation.utils

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.steve1316.automation_library.data.SharedData
import com.steve1316.automation_library.events.JSEvent
import com.steve1316.automation_library.utils.BotService
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.automation_library.utils.UserStorageManager
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.DEFAULT_RETENTION_DAYS
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.MAX_RETENTION_DAYS
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.MIN_RETENTION_DAYS
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.SCREENSHOT_LOG_TAG
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.TURN_JPEG_QUALITY
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.errorFileName
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.formatElapsedForFile
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.formatSessionName
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.isSessionExpired
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.parseErrorLogLine
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.pruneExpiredDebugSessions
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.slugify
import com.steve1316.uma_android_automation.utils.ScreenshotArchivePolicy.turnFileName
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Saves full-resolution screenshots into two separate buckets under the user's storage folder:
 * - `screenshots/debug/<yyyy-MM-dd_HH-mm-ss>/`: per-turn JPEGs (`STD DEBUG`), auto-pruned after `turnScreenshotRetentionDays`.
 * - `screenshots/error/`: lossless PNGs (`STD ERROR`), kept indefinitely until manually deleted.
 *
 * Independent of `enableDebugMode` and `enableDevMcpServer`. All disk I/O runs on a single bounded background writer thread.
 */
object ScreenshotArchive {
    private const val TAG: String = "${SharedData.loggerTag}ScreenshotArchive"
    private const val ROOT_DIR_NAME = "screenshots"
    private const val DEBUG_DIR_NAME = "debug"
    private const val ERROR_DIR_NAME = "error"
    private const val QUEUE_SIZE = 4

    /** Wraps a copied bitmap task so its bitmap is always recycled on completion or rejection. */
    private class BitmapWriteTask(
        val bitmap: Bitmap,
        private val work: (Bitmap) -> Unit,
    ) : Runnable {
        override fun run() {
            try {
                work(bitmap)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    /** Marker barrier used by [stopRun] to wait briefly for in-flight writes to drain. */
    private class FlushBarrier(val latch: CountDownLatch) : Runnable {
        override fun run() {
            latch.countDown()
        }
    }

    private val rejectedHandler =
        RejectedExecutionHandler { runnable, _ ->
            when (runnable) {
                is BitmapWriteTask -> {
                    if (!runnable.bitmap.isRecycled) runnable.bitmap.recycle()
                    Log.w(TAG, "$SCREENSHOT_LOG_TAG Writer queue full; dropped a screenshot frame.")
                }
                is FlushBarrier -> runnable.latch.countDown()
            }
        }

    /** Single background writer thread for all SAF/filesystem I/O and pruning. */
    private val writer =
        ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            ArrayBlockingQueue(QUEUE_SIZE),
            { runnable -> Thread(runnable, "UAA-ScreenshotWriter").apply { isDaemon = true } },
            rejectedHandler,
        )

    private val busLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var active: Boolean = false

    @Volatile
    private var turnEnabled: Boolean = true

    @Volatile
    private var errorEnabled: Boolean = true

    @Volatile
    private var retentionDays: Int = DEFAULT_RETENTION_DAYS

    @Volatile
    private var sessionName: String = ""

    @Volatile
    private var currentTurn: Int = 0

    @Volatile
    private var latest: Bitmap? = null

    private val errorThrottle = ScreenshotArchivePolicy.ErrorThrottle()
    private val turnDeduper = ScreenshotArchivePolicy.TurnDeduper()

    // Cached SAF handles — accessed exclusively on the writer thread.
    private var cachedTreeUri: Uri? = null
    private var cachedDebugSessionName: String? = null
    private var cachedDebugSessionDoc: DocumentFile? = null
    private var cachedErrorDirDoc: DocumentFile? = null

    /**
     * Initializes screenshot archiving for a new run (or a chained career).
     * Reads settings, resets per-run dedup/throttling state, registers for error log events,
     * and schedules asynchronous pruning of expired debug session folders.
     *
     * @param context Android context used for settings and storage resolution.
     * @param startTimeMs Run start timestamp in epoch milliseconds.
     */
    fun startRun(context: Context, startTimeMs: Long = System.currentTimeMillis()) {
        val ctx = context.applicationContext
        appContext = ctx

        val newTurnEnabled =
            try {
                SettingsHelper.getBooleanSetting("debug", "enableTurnScreenshots", true)
            } catch (_: Exception) {
                true
            }
        val newErrorEnabled =
            try {
                SettingsHelper.getBooleanSetting("debug", "enableErrorScreenshots", true)
            } catch (_: Exception) {
                true
            }
        val newRetentionDays =
            try {
                SettingsHelper.getIntSetting("debug", "turnScreenshotRetentionDays", DEFAULT_RETENTION_DAYS)
            } catch (_: Exception) {
                DEFAULT_RETENTION_DAYS
            }.coerceIn(MIN_RETENTION_DAYS, MAX_RETENTION_DAYS)

        val newSession = formatSessionName(startTimeMs)
        turnEnabled = newTurnEnabled
        errorEnabled = newErrorEnabled
        retentionDays = newRetentionDays
        sessionName = newSession
        currentTurn = 0
        latest = null
        errorThrottle.reset()
        turnDeduper.reset()
        active = newTurnEnabled || newErrorEnabled

        synchronized(busLock) {
            val bus = EventBus.getDefault()
            val registered = bus.isRegistered(this)
            if (newErrorEnabled && !registered) {
                bus.register(this)
            } else if (!newErrorEnabled && registered) {
                bus.unregister(this)
            }
        }

        writer.execute {
            resetSafCache()
            pruneExpiredSessions(ctx, startTimeMs, newRetentionDays, newSession)
        }

        if (active) {
            val turnSummary = if (newTurnEnabled) "on (session=$newSession, retention=${newRetentionDays}d)" else "off"
            val errorSummary = if (newErrorEnabled) "on (kept until deleted)" else "off"
            MessageLog.i(TAG, "$SCREENSHOT_LOG_TAG Archive active: turnDebug=$turnSummary, error=$errorSummary.")
        }
    }

    /**
     * Stops screenshot archiving at the end of a run and waits briefly for queued writes to finish.
     *
     * @param flushTimeoutMs Maximum milliseconds to wait for the writer queue to drain.
     */
    fun stopRun(flushTimeoutMs: Long = 2000L) {
        synchronized(busLock) {
            val bus = EventBus.getDefault()
            if (bus.isRegistered(this)) bus.unregister(this)
        }
        active = false
        latest = null

        if (Thread.currentThread().isInterrupted) return
        val latch = CountDownLatch(1)
        writer.execute(FlushBarrier(latch))
        try {
            latch.await(flushTimeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /**
     * Updates the latest frame grabbed by the bot so asynchronous error captures can save it.
     *
     * @param frame The bot's source frame.
     */
    fun offerFrame(frame: Bitmap) {
        if (!active || frame === latest) return
        latest = frame
    }

    /**
     * Records the current career turn number for naming error screenshots.
     *
     * @param turn Turn number (1-indexed).
     */
    fun setCurrentTurn(turn: Int) {
        if (turn > 0) currentTurn = turn
    }

    /**
     * Queues a full-resolution JPEG debug screenshot for the given turn and stage tag.
     * Deduplicated per `(turn, tag)` within a run.
     *
     * @param turn Turn number.
     * @param tag Short stage tag (e.g. `main`, `mandatory-race`).
     * @param bitmap Optional frame to capture; defaults to the most recently offered frame.
     */
    fun captureTurn(turn: Int, tag: String, bitmap: Bitmap? = null) {
        if (!active || !turnEnabled) return
        val source = bitmap ?: latest ?: return
        if (!turnDeduper.markIfNew(turn, tag)) return
        val copy = safeCopy(source) ?: return
        val ctx = appContext
        if (ctx == null) {
            copy.recycle()
            return
        }
        val elapsedDash = formatElapsedForFile(MessageLog.getElapsedTimeString())
        val fileName = turnFileName(turn, elapsedDash, tag)
        val session = sessionName
        writer.execute(
            BitmapWriteTask(copy) { bmp ->
                if (writeBitmap(ctx, isError = false, session = session, fileName = fileName, bitmap = bmp)) {
                    MessageLog.v(TAG, "$SCREENSHOT_LOG_TAG debug: $ROOT_DIR_NAME/$DEBUG_DIR_NAME/$session/$fileName")
                }
            },
        )
    }

    /**
     * Queues a full-resolution lossless PNG error screenshot.
     * Throttled by frame identity, slug cooldown, and per-run cap. Safe to call from `onJSEvent`.
     *
     * @param reason Human-readable error reason or slug.
     * @param bitmap Optional frame to capture; defaults to the most recently offered frame.
     * @param elapsedDash Optional pre-parsed elapsed stamp (`HH-MM-SS-mmm`).
     */
    fun captureError(reason: String, bitmap: Bitmap? = null, elapsedDash: String? = null) {
        if (!active || !errorEnabled) return
        val source = bitmap ?: latest ?: return
        val slug = slugify(reason, "error")
        val nowMs = System.currentTimeMillis()
        when (val decision = errorThrottle.checkAndRecord(System.identityHashCode(source), slug, nowMs)) {
            ScreenshotArchivePolicy.ErrorThrottle.Decision.SkipDuplicate -> return
            is ScreenshotArchivePolicy.ErrorThrottle.Decision.SkipCapReached -> {
                if (decision.justReached) {
                    val cap = errorThrottle.maxPerRun
                    writer.execute {
                        MessageLog.w(TAG, "$SCREENSHOT_LOG_TAG Error screenshot cap ($cap/run) reached; skipping further error captures this run.")
                    }
                }
                return
            }
            ScreenshotArchivePolicy.ErrorThrottle.Decision.Allow -> Unit
        }
        val copy = safeCopy(source) ?: return
        val ctx = appContext
        if (ctx == null) {
            copy.recycle()
            return
        }
        val wallStamp = formatSessionName(nowMs)
        val elapsed = elapsedDash ?: formatElapsedForFile(MessageLog.getElapsedTimeString())
        val fileName = errorFileName(wallStamp, currentTurn, elapsed, slug)
        writer.execute(
            BitmapWriteTask(copy) { bmp ->
                if (writeBitmap(ctx, isError = true, session = "", fileName = fileName, bitmap = bmp)) {
                    MessageLog.i(TAG, "$SCREENSHOT_LOG_TAG error: $ROOT_DIR_NAME/$ERROR_DIR_NAME/$fileName")
                }
            },
        )
    }

    /**
     * Captures error screenshots for `MessageLog` `ERROR` lines.
     * Runs inside `MessageLog`'s lock, so it performs zero disk I/O and zero `MessageLog` calls synchronously.
     *
     * @param event Event emitted by `MessageLog`.
     */
    @Subscribe
    fun onJSEvent(event: JSEvent) {
        if (!active || !errorEnabled || event.eventName != "MessageLog" || !BotService.isRunning) return
        val parsed = parseErrorLogLine(event.message, formatElapsedForFile(MessageLog.getElapsedTimeString())) ?: return
        captureError(reason = parsed.slug, bitmap = null, elapsedDash = parsed.elapsedDash)
    }

    /** Returns an independent `ARGB_8888` copy of [source], or null if recycled or copying fails. */
    private fun safeCopy(source: Bitmap): Bitmap? {
        if (source.isRecycled) return null
        return try {
            source.copy(Bitmap.Config.ARGB_8888, false)
        } catch (t: Throwable) {
            Log.w(TAG, "$SCREENSHOT_LOG_TAG Failed to copy bitmap: ${t.message}")
            null
        }
    }

    // //////////////////////////////////////////////////////////////////////////////////////////////////
    // Writer-thread-only storage & pruning helpers

    private fun resetSafCache() {
        cachedTreeUri = null
        cachedDebugSessionName = null
        cachedDebugSessionDoc = null
        cachedErrorDirDoc = null
    }

    private fun writeBitmap(
        ctx: Context,
        isError: Boolean,
        session: String,
        fileName: String,
        bitmap: Bitmap,
    ): Boolean {
        val format = if (isError) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (isError) 100 else TURN_JPEG_QUALITY
        val mimeType = if (isError) "image/png" else "image/jpeg"

        return try {
            val safOk = writeSaf(ctx, isError, session, fileName, mimeType, bitmap, format, quality)
            if (safOk) return true
            writeLegacy(ctx, isError, session, fileName, bitmap, format, quality)
        } catch (t: Throwable) {
            Log.w(TAG, "$SCREENSHOT_LOG_TAG Failed to write $fileName: ${t.message}")
            false
        }
    }

    private fun writeSaf(
        ctx: Context,
        isError: Boolean,
        session: String,
        fileName: String,
        mimeType: String,
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int,
    ): Boolean {
        val treeUri = UserStorageManager.getInstance(ctx).getTreeUri() ?: return false
        val dirDoc =
            if (isError) {
                resolveSafErrorDir(ctx, treeUri)
            } else {
                resolveSafDebugSessionDir(ctx, treeUri, session)
            } ?: return false

        val doc = dirDoc.createFile(mimeType, fileName) ?: return false
        val out = ctx.contentResolver.openOutputStream(doc.uri)
        if (out == null) {
            doc.delete()
            return false
        }
        return out.use { stream -> bitmap.compress(format, quality, stream) }.also { ok ->
            if (!ok) doc.delete()
        }
    }

    private fun writeLegacy(
        ctx: Context,
        isError: Boolean,
        session: String,
        fileName: String,
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int,
    ): Boolean {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir ?: return false
        val dir =
            if (isError) {
                File(base, "$ROOT_DIR_NAME/$ERROR_DIR_NAME")
            } else {
                File(base, "$ROOT_DIR_NAME/$DEBUG_DIR_NAME/$session")
            }
        if (!dir.exists() && !dir.mkdirs()) return false
        val file = File(dir, fileName)
        return FileOutputStream(file).use { stream -> bitmap.compress(format, quality, stream) }
    }

    private fun ensureChildDir(parent: DocumentFile, name: String): DocumentFile? =
        parent.findFile(name)?.takeIf { it.isDirectory } ?: parent.createDirectory(name)

    private fun resolveSafRoot(ctx: Context, treeUri: Uri): DocumentFile? {
        if (cachedTreeUri != treeUri) {
            resetSafCache()
            cachedTreeUri = treeUri
        }
        val tree = DocumentFile.fromTreeUri(ctx, treeUri) ?: return null
        if (!tree.canWrite()) return null
        return ensureChildDir(tree, ROOT_DIR_NAME)
    }

    private fun resolveSafErrorDir(ctx: Context, treeUri: Uri): DocumentFile? {
        if (cachedTreeUri == treeUri && cachedErrorDirDoc?.exists() == true) {
            return cachedErrorDirDoc
        }
        val root = resolveSafRoot(ctx, treeUri) ?: return null
        return ensureChildDir(root, ERROR_DIR_NAME)?.also { cachedErrorDirDoc = it }
    }

    private fun resolveSafDebugSessionDir(ctx: Context, treeUri: Uri, session: String): DocumentFile? {
        if (cachedTreeUri == treeUri && cachedDebugSessionName == session && cachedDebugSessionDoc?.exists() == true) {
            return cachedDebugSessionDoc
        }
        val root = resolveSafRoot(ctx, treeUri) ?: return null
        val debugDir = ensureChildDir(root, DEBUG_DIR_NAME) ?: return null
        return ensureChildDir(debugDir, session)?.also {
            cachedDebugSessionName = session
            cachedDebugSessionDoc = it
        }
    }

    private fun pruneExpiredSessions(ctx: Context, nowMs: Long, maxAgeDays: Int, currentSession: String) {
        var pruned = 0
        try {
            val treeUri = UserStorageManager.getInstance(ctx).getTreeUri()
            if (treeUri != null) {
                val tree = DocumentFile.fromTreeUri(ctx, treeUri)
                val rootDoc = tree?.findFile(ROOT_DIR_NAME)?.takeIf { it.isDirectory }
                val debugDoc = rootDoc?.findFile(DEBUG_DIR_NAME)?.takeIf { it.isDirectory }
                if (debugDoc != null) {
                    pruned += pruneExpiredSafDebugSessions(debugDoc, nowMs, maxAgeDays, currentSession)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "$SCREENSHOT_LOG_TAG Failed to prune SAF debug sessions: ${t.message}")
        }

        try {
            val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
            if (base != null) {
                pruned += pruneExpiredDebugSessions(File(base, "$ROOT_DIR_NAME/$DEBUG_DIR_NAME"), nowMs, maxAgeDays, currentSession)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "$SCREENSHOT_LOG_TAG Failed to prune legacy debug sessions: ${t.message}")
        }

        if (pruned > 0) {
            MessageLog.i(TAG, "$SCREENSHOT_LOG_TAG Pruned $pruned expired debug session(s) (>${maxAgeDays}d).")
        }
    }

    private fun pruneExpiredSafDebugSessions(
        debugDir: DocumentFile,
        nowMs: Long,
        maxAgeDays: Int,
        currentSession: String,
    ): Int {
        var pruned = 0
        for (child in debugDir.listFiles()) {
            if (!child.isDirectory) continue
            val name = child.name ?: continue
            if (isSessionExpired(name, child.lastModified(), nowMs, maxAgeDays, currentSession)) {
                if (deleteDocumentRecursively(child)) pruned++
            }
        }
        return pruned
    }

    private fun deleteDocumentRecursively(doc: DocumentFile): Boolean {
        if (doc.isDirectory) {
            for (child in doc.listFiles()) {
                deleteDocumentRecursively(child)
            }
        }
        return doc.delete()
    }
}
