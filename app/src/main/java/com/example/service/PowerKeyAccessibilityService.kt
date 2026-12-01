package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.example.data.PowerSettingsRepository

class PowerKeyAccessibilityService : AccessibilityService() {

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> PowerActionController.onScreenTurnedOn()
                Intent.ACTION_SCREEN_OFF -> PowerActionController.onScreenTurnedOff()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        PowerSettingsRepository.getInstance(this)
        PowerActionController.ensureTorchCallbackRegistered(this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not used; Qin Power never reads screen content.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    fun performLockScreen(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }

    fun performPowerDialog(): Boolean = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)

    fun performScreenshot(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }
    }

    fun performOpenNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    fun performOpenQuickSettings(): Boolean = performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)

    fun performGoHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun performOpenRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    private fun cleanup() {
        runCatching { unregisterReceiver(screenStateReceiver) }
        if (instance === this) {
            instance = null
        }
    }

    companion object {
        @Volatile
        var instance: PowerKeyAccessibilityService? = null
            private set

        val isRunning: Boolean
            get() = instance != null
    }
}
