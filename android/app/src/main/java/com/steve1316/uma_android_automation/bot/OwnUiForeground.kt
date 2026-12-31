package com.steve1316.uma_android_automation.bot

/**
 * Tracks whether UAA's own [com.steve1316.uma_android_automation.MainActivity] is currently in the foreground.
 * Prevents automatic crash/focus-loss recovery from relaunching the game over UAA's own UI.
 */
object OwnUiForeground {
    @Volatile
    var isForeground: Boolean = false
        private set

    /** Call from `MainActivity.onResume()`. */
    fun onResume() {
        isForeground = true
    }

    /** Call from `MainActivity.onPause()`. */
    fun onPause() {
        isForeground = false
    }
}
