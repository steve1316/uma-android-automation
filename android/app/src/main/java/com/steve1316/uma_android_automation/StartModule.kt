package com.steve1316.uma_android_automation

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.core.net.toUri
import com.facebook.react.bridge.ActivityEventListener
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.modules.core.DeviceEventManagerModule
import com.steve1316.automation_library.events.ExceptionEvent
import com.steve1316.automation_library.events.JSEvent
import com.steve1316.automation_library.events.StartEvent
import com.steve1316.automation_library.utils.AppUpdater
import com.steve1316.automation_library.utils.BatteryOptimizationUtils
import com.steve1316.automation_library.utils.BotService
import com.steve1316.automation_library.utils.BotStatus
import com.steve1316.automation_library.utils.GameTarget
import com.steve1316.automation_library.utils.MediaProjectionService
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.MyAccessibilityService
import com.steve1316.automation_library.utils.RunReport
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.automation_library.utils.StopSource
import com.steve1316.uma_android_automation.bot.BotStopException
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.bot.RunAnalytics
import com.steve1316.uma_android_automation.utils.DevMcpServer
import com.steve1316.uma_android_automation.utils.LogStreamServer
import com.steve1316.uma_android_automation.utils.ScreenshotArchive
import dev.kord.common.entity.Snowflake
import dev.kord.core.Kord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.SubscriberExceptionEvent
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Takes care of setting up internal processes such as the Accessibility and MediaProjection services, receiving and sending messages over to the Javascript frontend, and handle tests involving
 * Discord and Twitter API integrations if needed.
 *
 * Loaded into the React PackageList via MainApplication's instantiation of the StartPackage.
 */
class StartModule(reactContext: ReactApplicationContext) : ReactContextBaseJavaModule(reactContext), ActivityEventListener {
    companion object {
        private val TAG = "[${MainActivity.loggerTag}]StartModule"
        private var reactContext: ReactApplicationContext? = null

        /** How long after the screen-capture prompt is accepted the overlay counts as on, while its service is still starting. */
        private const val OVERLAY_START_GRACE_MS = 5000L

        /** Most events waiting to be sent to the frontend. The oldest are dropped while it is full. */
        private const val JS_EVENT_QUEUE_SIZE = 512
    }

    private val context: Context = reactContext.applicationContext

    /** The id given to the next event sent to the frontend. Only the `jsEventSender` thread touches it. */
    private var messageId = 1

    /** The single thread that sends events to the frontend, with a bounded queue that drops the oldest events when full. */
    private val jsEventSender = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(JS_EVENT_QUEUE_SIZE), ThreadPoolExecutor.DiscardOldestPolicy())

    /** When the overlay service was last asked to start, or 0 after a stop. */
    @Volatile private var overlayStartSentAtMs = 0L

    init {
        StartModule.reactContext = reactContext
        StartModule.reactContext?.addActivityEventListener(this)

        // Listen for bot events for this module's whole life, so a React context recreated mid-run still gets them. `invalidate()` ends it.
        EventBus.getDefault().register(this)
        Log.d(TAG, "StartModule is now initialized.")
    }

    /**
     * Stops listening for bot events when React Native tears this module down, so a recreated context's module is the only listener.
     */
    override fun invalidate() {
        EventBus.getDefault().unregister(this)
        // The context is gone, so events still queued for it can only fail.
        jsEventSender.shutdownNow()
        super.invalidate()
    }

    override fun getName(): String {
        return "StartModule"
    }

    override fun onNewIntent(intent: Intent) {
        // Empty implementation
    }

    override fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 100 && resultCode == Activity.RESULT_OK) {
            // Start up the MediaProjection service after the user accepts the onscreen prompt.
            overlayStartSentAtMs = System.currentTimeMillis()
            reactContext?.startService(
                MediaProjectionService.getStartIntent(reactContext!!, resultCode, data!!),
            )
            sendEvent("MediaProjectionService", "Running")
            Log.d(TAG, "MediaProjectionService is now running.")
        }
    }

    // //////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////
    // Interaction with the Start / Stop button.

    /** This is called when the Start button is pressed back at the Javascript frontend and starts up the MediaProjection service along with the BotService attached to it. */
    @ReactMethod
    fun start() {
        if (readyCheck()) {
            // Initialize SQLite settings.
            Log.d(TAG, "Starting SQLite settings initialization...")

            // Check if the database file exists.
            val dbFile = File(context.filesDir, "SQLite/settings.db")
            Log.d(TAG, "Database file path: ${dbFile.absolutePath}")
            Log.d(TAG, "Database file exists: ${dbFile.exists()}")
            Log.d(TAG, "Database file can read: ${dbFile.canRead()}")
            Log.d(TAG, "Database file size: ${if (dbFile.exists()) dbFile.length() else "N/A"} bytes")

            // List the contents of the files directory to see what's actually there.
            val filesDir = context.filesDir
            Log.d(TAG, "Files directory: ${filesDir.absolutePath}")
            val files = filesDir.listFiles()
            if (files != null) {
                Log.d(TAG, "Files in files directory:")
                for (file in files) {
                    Log.d(TAG, "  - ${file.name} (${if (file.isDirectory) "dir" else "file"})")
                }
            }

            // Check if SQLite subdirectory exists.
            val sqliteDir = File(context.filesDir, "SQLite")
            Log.d(TAG, "SQLite directory exists: ${sqliteDir.exists()}")
            if (sqliteDir.exists()) {
                val sqliteFiles = sqliteDir.listFiles()
                if (sqliteFiles != null) {
                    Log.d(TAG, "Files in SQLite directory:")
                    for (file in sqliteFiles) {
                        Log.d(TAG, "  - ${file.name} (${file.length()} bytes)")
                    }
                }
            }

            // Initialize the SettingsHelper's connection to the SQLite database.
            // This is required to correctly fetch the flag for enabling the Remote Log Viewer.
            if (!SettingsHelper.isAvailable()) {
                SettingsHelper.initialize(context)
            }

            // Start the remote log stream server if enabled in settings.
            val enableRemoteLogViewer = SettingsHelper.getBooleanSetting("debug", "enableRemoteLogViewer", false)
            Log.d(TAG, "Able to start Remote Log Viewer in start(): $enableRemoteLogViewer")
            if (enableRemoteLogViewer) {
                val port = SettingsHelper.getIntSetting("debug", "remoteLogViewerPort", 9000)
                LogStreamServer.start(context, port)
            }

            startProjection()
        }
    }

    /** Shows the screen-capture prompt. Accepting it starts the MediaProjection service in `onActivityResult()`. */
    private fun startProjection() {
        // Use the library's helper which applies MediaProjectionConfig on Android 14+ to prefer full screen capture.
        val screenCaptureIntent = MediaProjectionService.getScreenCaptureIntent(reactContext!!)
        reactContext?.startActivityForResult(screenCaptureIntent, 100, null)
    }

    /**
     * Stops the MediaProjection service. This module stays registered with EventBus for its whole life, so the run-end report and the final log
     * lines sent while the service shuts down still reach the app.
     */
    private fun stopProjection() {
        overlayStartSentAtMs = 0L
        reactContext?.startService(MediaProjectionService.getStopIntent(reactContext!!))
        sendEvent("MediaProjectionService", "Not Running")
    }

    /** This is called when the Stop button is pressed and will begin stopping the MediaProjection service. */
    @ReactMethod
    fun stop() {
        BotService.stopSource = StopSource.APP
        stopProjection()
    }

    /** Opens the system Accessibility settings page to allow the user to toggle the service off and on. */
    @ReactMethod
    fun openAccessibilitySettings() {
        Log.d(TAG, "Opening Accessibility Settings...")
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        this.reactApplicationContext.currentActivity?.startActivity(intent)
    }

    /**
     * Checks the status of the Accessibility Service, checking both if it is enabled in settings and if it is actually initialized.
     *
     * @param promise The React Native promise that resolves the WritableMap of metrics.
     */
    @ReactMethod
    fun getAccessibilityStatus(promise: Promise) {
        try {
            val map = Arguments.createMap()
            val context = reactApplicationContext

            // Method 1: Check Settings.Secure
            val prefString = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            val serviceName = context.packageName + "/" + MyAccessibilityService::class.java.name
            val enabledInSettings = prefString?.contains(serviceName) == true
            Log.d(TAG, "Accessibility enabled in Settings: $enabledInSettings")

            // Method 2: Check AccessibilityManager
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
            val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            var enabledInManager = false
            for (info in enabledServices) {
                if (info.resolveInfo.serviceInfo.packageName == context.packageName &&
                    info.resolveInfo.serviceInfo.name == MyAccessibilityService::class.java.name
                ) {
                    enabledInManager = true
                    break
                }
            }
            Log.d(TAG, "Accessibility enabled in Manager: $enabledInManager")

            map.putBoolean("enabled", enabledInSettings || enabledInManager)

            // Check if active (initialized).
            var active = false
            try {
                MyAccessibilityService.getInstance()
                active = true
            } catch (e: IllegalStateException) {
                // If the message is "not running" but initialized, it means it is actually ready.
                if (e.message?.contains("not running") == true) {
                    active = true
                } else {
                    Log.d(TAG, "Accessibility Service is not initialized: ${e.message}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Accessibility Service instance check failed: ${e.message}")
            }
            map.putBoolean("active", active)

            promise.resolve(map)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to retrieve accessibility status: ${e.message}")
            promise.reject("ACCESSIBILITY_STATUS_ERROR", "Failed to retrieve accessibility status: ${e.message}")
        }
    }

    /**
     * Opens this app's "App Info" page in system settings. Needed on recent Android versions where the Accessibility Service toggle is greyed out
     * until the user taps the 3-dot menu in App Info and enables "Allow restricted settings".
     */
    @ReactMethod
    fun openAppInfoSettings() {
        Log.d(TAG, "Opening App Info Settings...")
        val uri = "package:${reactApplicationContext.packageName}".toUri()
        val intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        this.reactApplicationContext.currentActivity?.startActivity(intent)
    }

    /** Opens the system "Display over other apps" settings page for this app so the user can toggle the overlay permission. */
    @ReactMethod
    fun openOverlaySettings() {
        Log.d(TAG, "Opening Overlay Settings...")
        val uri = "package:${reactApplicationContext.packageName}".toUri()
        val intent =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        this.reactApplicationContext.currentActivity?.startActivity(intent)
    }

    /**
     * Checks whether the app currently has the overlay (SYSTEM_ALERT_WINDOW) permission.
     *
     * @param promise The React Native promise that resolves a WritableMap with an `enabled` boolean.
     */
    @ReactMethod
    fun getOverlayStatus(promise: Promise) {
        try {
            val enabled = Settings.canDrawOverlays(reactApplicationContext)
            Log.d(TAG, "Overlay permission enabled: $enabled")
            val map = Arguments.createMap()
            map.putBoolean("enabled", enabled)
            promise.resolve(map)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to retrieve overlay status: ${e.message}")
            promise.reject("OVERLAY_STATUS_ERROR", "Failed to retrieve overlay status: ${e.message}")
        }
    }

    /** Opens the system battery optimization settings page so the user can exempt this app. */
    @ReactMethod
    fun openBatteryOptimizationSettings() {
        Log.d(TAG, "Opening Battery Optimization Settings...")
        BatteryOptimizationUtils.requestIgnoreBatteryOptimizations(context)
    }

    /**
     * Checks whether the app is currently ignoring battery optimizations.
     *
     * @param promise The React Native promise that resolves a WritableMap with an `enabled` boolean (true means battery optimization is disabled for this app).
     */
    @ReactMethod
    fun getBatteryOptimizationStatus(promise: Promise) {
        try {
            val enabled = BatteryOptimizationUtils.isIgnoringBatteryOptimizations(context)
            Log.d(TAG, "Battery optimization disabled (ignoring): $enabled")
            val map = Arguments.createMap()
            map.putBoolean("enabled", enabled)
            promise.resolve(map)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to retrieve battery optimization status: ${e.message}")
            promise.reject("BATTERY_OPTIMIZATION_STATUS_ERROR", "Failed to retrieve battery optimization status: ${e.message}")
        }
    }

    // //////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////
    // Permissions

    /**
     * Checks the permissions for both overlay and accessibility for this app.
     *
     * @return True if both permissions were already granted and false otherwise.
     */
    private fun readyCheck(): Boolean {
        return checkForOverlayPermission() && checkForAccessibilityPermission() && checkForBatteryOptimization()
    }

    /**
     * Checks for overlay permission and guides the user to enable it if it has not been granted yet.
     *
     * @return True if the overlay permission has already been granted.
     */
    private fun checkForOverlayPermission(): Boolean {
        if (!Settings.canDrawOverlays(this.reactApplicationContext.currentActivity)) {
            Log.d(TAG, "Application is missing overlay permission.")

            val builder = AlertDialog.Builder(this.reactApplicationContext.currentActivity)
            builder.setTitle(R.string.overlay_disabled)
            builder.setMessage(R.string.overlay_disabled_message)

            builder.setPositiveButton(R.string.go_to_settings) { _, _ ->
                // Send the user to the Overlay Settings.
                val uri = "package:${reactContext?.packageName}"
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, uri.toUri())
                this.reactApplicationContext.currentActivity?.startActivity(intent)
            }

            builder.setNegativeButton(android.R.string.cancel, null)

            builder.show()
            return false
        }

        Log.d(TAG, "Application has permission to draw overlay.")
        return true
    }

    /**
     * Checks for accessibility permission and guides the user to enable it if it has not been granted yet.
     *
     * @return True if the accessibility permission has already been granted.
     */
    private fun checkForAccessibilityPermission(): Boolean {
        val prefString = Settings.Secure.getString(reactContext?.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)

        if (prefString != null && prefString.isNotEmpty()) {
            // Check the string of enabled accessibility services to see if this application's accessibility service is there.
            val enabled = prefString.contains(reactContext?.packageName.toString() + "/" + MyAccessibilityService::class.java.name)

            if (enabled) {
                Log.d(TAG, "This application's Accessibility Service is currently turned on.")
                return true
            }
        }

        // Shows a dialog explaining how to enable Accessibility Service when restricted settings are detected.
        // The dialog provides options to navigate to App Info or Accessibility Settings to complete the setup.
        AlertDialog.Builder(this.reactApplicationContext.currentActivity).apply {
            setTitle(R.string.accessibility_disabled)
            setMessage(
                """
                To enable Accessibility Service:
                
                1. Tap "Go to App Info".
                2. Tap the 3-dot menu in the top right. If not available, you can skip to step 4.
                3. Tap "Allow restricted settings".
                4. Return to Accessibility Settings and enable the service.
                """.trimIndent(),
            )
            setPositiveButton("Go to App Info") { _, _ ->
                val intent =
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = "package:${reactContext?.packageName}".toUri()
                    }
                this@StartModule.reactApplicationContext.currentActivity?.startActivity(intent)
            }
            setNeutralButton("Accessibility Settings") { _, _ ->
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                this@StartModule.reactApplicationContext.currentActivity?.startActivity(intent)
            }
            setNegativeButton(android.R.string.cancel, null)
        }.show()

        return false
    }

    /**
     * Checks if battery optimization is disabled for this app and guides the user to enable it if needed.
     *
     * This ensures the app can run reliably in the background without being killed by Android's battery optimization features during long-running automation tasks.
     *
     * @return True if battery optimization is already disabled for this app.
     */
    private fun checkForBatteryOptimization(): Boolean {
        if (BatteryOptimizationUtils.isIgnoringBatteryOptimizations(context)) {
            Log.d(TAG, "Application is already ignoring battery optimizations.")
            return true
        }

        Log.d(TAG, "Application is not ignoring battery optimizations.")

        AlertDialog.Builder(this.reactApplicationContext.currentActivity).apply {
            setTitle(R.string.battery_optimization_title)
            setMessage(R.string.battery_optimization_message)
            setPositiveButton(R.string.go_to_settings) { _, _ ->
                BatteryOptimizationUtils.requestIgnoreBatteryOptimizations(context)
            }
            setNegativeButton(android.R.string.cancel, null)
        }.show()

        return false
    }

    // //////////////////////////////////////////////////////////////////
    // //////////////////////////////////////////////////////////////////
    // Event interaction

    /**
     * Listener function to start this module's entry point.
     *
     * @param event The StartEvent object to parse its message.
     */
    @Subscribe
    fun onStartEvent(event: StartEvent) {
        if (event.message == "Entry Point ON") {
            // Reset the log stream mute to ensure logs for the new run are broadcasted.
            LogStreamServer.resetMute()

            // Drop the previous run's stats and summary hook now, so a stop or crash before this run's first turn does not report them.
            RunReport.setSummaryProvider(null)
            RunAnalytics.reset()

            val botThread =
                Thread {
                    try {
                        // Build the run on this thread, so a crash while setting it up reaches the run-end report like any other crash.
                        val game = Game(context)
                        if (DevMcpServer.isRunning) Game.current = game
                        game.start()
                    } catch (e: BotStopException) {
                        // A stop raised outside the task loop, like an unknown scenario while building the run, ends it the same way as one inside it.
                        val reason = e.message ?: "The bot could not continue."
                        ScreenshotArchive.captureError("bot_stop_$reason")
                        MessageLog.e(TAG, "[ERROR] $reason")
                        BotStatus.setOutcome(BotStatus.Outcome.STOPPED_BY_BOT, reason)
                    } catch (e: Exception) {
                        if (e !is InterruptedException) {
                            ScreenshotArchive.captureError("exception_${e.javaClass.simpleName}_${e.message.orEmpty()}")
                        }
                        EventBus.getDefault().postSticky(ExceptionEvent(e))
                    } finally {
                        ScreenshotArchive.stopRun()
                    }
                }

            botThread.start()

            try {
                botThread.join()
            } catch (e: InterruptedException) {
                Log.d(TAG, "EventBus StartEvent subscriber was interrupted. Propagating to Bot Thread...")
                botThread.interrupt()
                try {
                    botThread.join()
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    /**
     * Tests the Discord connection by creating a temporary Kord client, looking up the user, opening a DM channel, and sending a test message.
     *
     * @param token The Discord bot token.
     * @param userID The Discord user ID to send the test message to.
     * @param promise The React Native promise to resolve or reject.
     */
    @ReactMethod
    fun testDiscordConnection(token: String, userID: String, promise: Promise) {
        Log.d(TAG, "testDiscordConnection called - token length: ${token.length}, userID: '$userID'")
        Thread {
            runBlocking {
                try {
                    val client = Kord(token)

                    val user =
                        try {
                            client.getUser(Snowflake(userID.toLong()))
                        } catch (e: Exception) {
                            client.shutdown()
                            promise.reject("DISCORD_USER_ERROR", "Failed to find user with the provided user ID.")
                            return@runBlocking
                        }

                    if (user == null) {
                        client.shutdown()
                        promise.reject("DISCORD_USER_ERROR", "Failed to find user with the provided user ID.")
                        return@runBlocking
                    }

                    val dmChannel =
                        try {
                            user.getDmChannel()
                        } catch (e: Exception) {
                            client.shutdown()
                            promise.reject("DISCORD_DM_ERROR", "Failed to open DM channel with user.")
                            return@runBlocking
                        }

                    // Prepend a timestamp to the test message.
                    val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    dmChannel.createMessage("[$timestamp] \u2705 Test message from Uma Android Automation! Discord integration is working.")
                    client.shutdown()
                    promise.resolve("Test message sent successfully!")
                } catch (e: Exception) {
                    Log.e(TAG, "Discord connection test failed: ${e.message}")
                    promise.reject("DISCORD_ERROR", "Failed to connect to Discord: ${e.message}")
                }
            }
        }.start()
    }

    /**
     * Retrieves the device's exact width, height, and DPI metrics.
     *
     * @param promise The React Native promise that resolves the WritableMap of metrics.
     */
    @ReactMethod
    fun getDeviceDimensions(promise: Promise) {
        try {
            val metrics = android.util.DisplayMetrics()

            @Suppress("DEPRECATION")
            val display = reactApplicationContext.getSystemService(android.view.WindowManager::class.java).defaultDisplay
            @Suppress("DEPRECATION")
            display.getRealMetrics(metrics)
            val map = Arguments.createMap()
            map.putInt("width", metrics.widthPixels)
            map.putInt("height", metrics.heightPixels)
            map.putInt("dpi", metrics.densityDpi)
            promise.resolve(map)
        } catch (e: Exception) {
            promise.reject("DEVICE_INFO_ERROR", "Failed to retrieve device dimensions: ${e.message}")
        }
    }

    /**
     * Reports the device's preferred ABI and the split APK ABI actually installed, so Home can warn
     * emulator users who installed an arm64-v8a build on an x86_64 host.
     *
     * @param promise Resolves with `{ abi: string, installedAbi: string }`.
     */
    @ReactMethod
    fun getAbiInfo(promise: Promise) {
        try {
            val map = Arguments.createMap()
            map.putString("abi", android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown")
            val nativeLibDir = reactApplicationContext.applicationInfo.nativeLibraryDir ?: ""
            // Check 64-bit names before shorter 32-bit names so /lib/arm64 isn't misclassified as armeabi-v7a.
            val installedAbi =
                when {
                    nativeLibDir.contains("/arm64") -> "arm64-v8a"
                    nativeLibDir.contains("/x86_64") -> "x86_64"
                    nativeLibDir.contains("/arm") -> "armeabi-v7a"
                    nativeLibDir.contains("/x86") -> "x86"
                    else -> "unknown"
                }
            map.putString("installedAbi", installedAbi)
            promise.resolve(map)
        } catch (e: Exception) {
            promise.reject("ABI_INFO_ERROR", "Failed to retrieve ABI info: ${e.message}", e)
        }
    }

    /**
     * Retrieves the device's WiFi IP address for the Remote Log Viewer.
     *
     * @param promise The React Native promise that resolves with the IP address string.
     */
    @ReactMethod
    fun getDeviceIpAddress(promise: Promise) {
        try {
            val ipAddress = LogStreamServer.getDeviceIpAddress(context)
            promise.resolve(ipAddress)
        } catch (e: Exception) {
            promise.reject("IP_ADDRESS_ERROR", "Failed to retrieve device IP address: ${e.message}")
        }
    }

    /**
     * Shows the changelog dialog for the currently installed app version. Reuses the library's update dialog so it matches the updater UI.
     *
     * @param promise Resolves once the dialog has been dispatched on the UI thread. The dialog fetch may still happen asynchronously.
     */
    @ReactMethod
    fun showChangelog(promise: Promise) {
        try {
            val activity = this.reactApplicationContext.currentActivity
            if (activity == null) {
                promise.reject("NO_ACTIVITY", "Cannot show the changelog because there is no current Activity.")
                return
            }
            appUpdater(activity).showCurrentChangelog()
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("CHANGELOG_ERROR", "Failed to show changelog: ${e.message}")
        }
    }

    /**
     * Builds the library's app updater for this app's GitHub releases.
     *
     * @param activity The [Activity] the update dialog is shown on.
     * @return An [AppUpdater] for this repository and installed version.
     */
    private fun appUpdater(activity: Activity): AppUpdater = AppUpdater(activity, AppUpdater.Config("steve1316", "uma-android-automation", BuildConfig.VERSION_NAME))

    /**
     * Checks GitHub for a newer app release and shows the update dialog when one exists.
     *
     * @param promise Resolves `{ status, version }` where status is "available" (the update dialog was shown), "held" (the bot is running), or
     *   "upToDate". Rejects when GitHub cannot be reached.
     */
    @ReactMethod
    fun checkForAppUpdate(promise: Promise) {
        val activity = this.reactApplicationContext.currentActivity
        if (activity == null) {
            promise.reject("NO_ACTIVITY", "Cannot check for app updates because there is no current Activity.")
            return
        }
        CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            try {
                val result = appUpdater(activity).checkForUpdate()
                val status =
                    when (result.decision) {
                        AppUpdater.Decision.SHOW -> "available"
                        AppUpdater.Decision.HOLD -> "held"
                        AppUpdater.Decision.UP_TO_DATE -> "upToDate"
                    }
                promise.resolve(
                    Arguments.createMap().apply {
                        putString("status", status)
                        putString("version", result.version)
                    },
                )
            } catch (e: Exception) {
                promise.reject("APP_UPDATE_ERROR", e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * Reads the report of how the last run ended, for the Home result card.
     *
     * @param promise Resolves the report JSON text, or null when there is none.
     */
    @ReactMethod
    fun getLastRun(promise: Promise) {
        try {
            promise.resolve(RunReport.load(reactApplicationContext.filesDir))
        } catch (e: Exception) {
            promise.reject("LAST_RUN_ERROR", e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Reports whether a run is in progress, so Home can lock the run mode switch again after its screen is recreated mid-run.
     *
     * @param promise Resolves true while the bot is running a task.
     */
    @ReactMethod
    fun isRunActive(promise: Promise) {
        promise.resolve(BotService.isRunning)
    }

    /**
     * Reports whether the overlay service is on, so Home can catch up after its screen is recreated. A service that was just asked to start counts as on.
     *
     * @param promise Resolves true when the overlay service is running or starting.
     */
    @ReactMethod
    fun isOverlayOn(promise: Promise) {
        promise.resolve(MediaProjectionService.isRunning || System.currentTimeMillis() - overlayStartSentAtMs < OVERLAY_START_GRACE_MS)
    }

    /**
     * Reads where the current run stands, for the Home hero drawer while the bot is running or paused.
     *
     * @param promise Resolves `{ turn, totalTurns, runtimeMs, summary }` as JSON text, or null when no run is going or no turn was read yet.
     */
    @ReactMethod
    fun getLiveRun(promise: Promise) {
        try {
            val summary = if (BotService.isRunning) RunAnalytics.buildRunSummary() else null
            if (summary == null) {
                promise.resolve(null)
                return
            }
            val status = BotStatus.snapshot()
            promise.resolve(JSONObject().put("turn", status.current).put("totalTurns", status.total).put("runtimeMs", status.elapsedMs).put("summary", summary).toString())
        } catch (e: Exception) {
            promise.reject("LIVE_RUN_ERROR", e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Brings the game to the front so the user can start the next run from the overlay.
     *
     * @param promise Resolves true when the game was opened, or rejects with the library's not-installed message.
     */
    @ReactMethod
    fun openGame(promise: Promise) {
        if (GameTarget.launch(reactApplicationContext)) promise.resolve(true) else promise.reject("NOT_INSTALLED", GameTarget.notInstalledMessage())
    }

    /**
     * Deletes the last run's report after the user dismisses the result card.
     */
    @ReactMethod
    fun clearLastRun() {
        RunReport.clear(reactApplicationContext.filesDir)
    }

    /**
     * Queues the message to be sent back to the Javascript frontend along with its event name to be listened on. One thread sends every event
     * in order, so a slow bridge never holds up the caller.
     *
     * @param eventName The name of the event to be picked up on as defined in the developer's JS frontend.
     * @param message The message string to pass on.
     */
    fun sendEvent(eventName: String, message: String) {
        jsEventSender.execute { emitEvent(eventName, message) }
    }

    /**
     * Sends the message to the Javascript frontend on the `jsEventSender` thread.
     *
     * @param eventName The name of the event to be picked up on as defined in the developer's JS frontend.
     * @param message The message string to pass on.
     */
    private fun emitEvent(eventName: String, message: String) {
        val params = Arguments.createMap()
        params.putString("message", message)
        params.putInt("id", messageId++)
        // React Native caches the emitter per context, so fetching it each time always targets the live context.
        try {
            reactApplicationContext.getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java).emit(eventName, params)
        } catch (e: RuntimeException) {
            // Not through MessageLog: that would send another event that fails the same way.
            Log.w(TAG, "sendEvent:: Could not send $eventName to the frontend: ${e.message}")
        }
    }

    /**
     * Listener function to call the inner event sending function in order to send the message back to the Javascript frontend.
     *
     * @param event The JSEvent object to parse its event name and message.
     */
    @Subscribe
    fun onJSEvent(event: JSEvent) {
        // Only send the event to the React Native frontend if it's not internal.
        // This prevents flooding the bridge during parallel operations where disableOutput is true.
        // This runs on the logging thread inside the message log lock, so it must not wait on the bridge.
        if (!event.isInternal) {
            sendEvent(event.eventName, event.message)
        }
    }

    /**
     * Listener function to send Exception messages back to the Javascript frontend.
     *
     * @param event The SubscriberExceptionEvent object to parse its event name and message.
     */
    @Subscribe
    fun onSubscriberExceptionEvent(event: SubscriberExceptionEvent) {
        Log.e(TAG, "Received exception event to send: ${event.throwable}")
        MessageLog.e(MainActivity.loggerTag, event.throwable.toString())
        for (line in event.throwable.stackTrace) {
            MessageLog.e(MainActivity.loggerTag, "\t$line", skipPrintTime = true)
        }
        MessageLog.d(MainActivity.loggerTag, "", skipPrintTime = true)
    }
}
