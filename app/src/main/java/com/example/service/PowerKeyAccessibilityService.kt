package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.example.data.PowerSettings
import com.example.data.PowerSettingsRepository

class PowerKeyAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isAssistantKeyDown = false
    private var longPressTriggered = false

    private val longPressRunnable = Runnable {
        if (isAssistantKeyDown && !longPressTriggered) {
            longPressTriggered = true
            PowerActionController.markKeyEventHandled()
            PowerActionController.handleLongPress(
                context = this@PowerKeyAccessibilityService,
                source = "Tasto fisico (pressione prolungata)",
            )
        }
    }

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
        // Explicitly reinforce FLAG_REQUEST_FILTER_KEY_EVENTS for MediaTek/Qin ROMs
        serviceInfo?.let { info ->
            if (info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS == 0) {
                info.flags = info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                serviceInfo = info
            }
        }
        PowerSettingsRepository.getInstance(this)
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

    override fun onInterrupt() {
        cancelKeyPressTracking()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (PowerActionController.isListeningForKey.value) {
            return handleKeyCaptureMode(event)
        }

        val settings = PowerSettingsRepository.getInstance(this).currentSettings
        if (!matchesAssistantKey(event, settings)) {
            PowerActionController.recordObservedCandidateKey(event)
            return super.onKeyEvent(event)
        }

        PowerActionController.recordPhysicalKeyDiagnostic(event)

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                PowerActionController.markKeyEventHandled()
                val flaggedAsLongPress = event.isLongPress ||
                    (event.flags and KeyEvent.FLAG_LONG_PRESS) != 0

                if (flaggedAsLongPress && !longPressTriggered) {
                    mainHandler.removeCallbacks(longPressRunnable)
                    isAssistantKeyDown = true
                    longPressTriggered = true
                    PowerActionController.handleLongPress(
                        context = this,
                        source = "Tasto fisico (long-press hardware)",
                    )
                    return true
                }

                if (event.repeatCount == 0 && !isAssistantKeyDown) {
                    isAssistantKeyDown = true
                    longPressTriggered = false
                    mainHandler.removeCallbacks(longPressRunnable)
                    mainHandler.postDelayed(longPressRunnable, settings.longPressMs)
                } else if (
                    isAssistantKeyDown &&
                    !longPressTriggered &&
                    event.downTime > 0L &&
                    (event.eventTime - event.downTime) >= settings.longPressMs
                ) {
                    mainHandler.removeCallbacks(longPressRunnable)
                    longPressTriggered = true
                    PowerActionController.handleLongPress(
                        context = this,
                        source = "Tasto fisico (pressione prolungata)",
                    )
                }
                return true
            }

            KeyEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(longPressRunnable)
                PowerActionController.markKeyEventHandled()
                val wasCanceled = event.isCanceled
                val shouldRunShortPress = isAssistantKeyDown && !longPressTriggered && !wasCanceled
                isAssistantKeyDown = false
                longPressTriggered = false
                if (shouldRunShortPress) {
                    PowerActionController.handleShortPress(
                        context = this,
                        source = "Tasto fisico (pressione breve)",
                    )
                }
                return true
            }

            else -> return true
        }
    }

    fun performLockScreen(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }

    fun performPowerDialog(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
    }

    private fun handleKeyCaptureMode(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_HOME) {
            return super.onKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            PowerActionController.markKeyEventHandled()
            PowerActionController.recordPhysicalKeyDiagnostic(event)
            PowerActionController.completeKeyCapture(
                context = this,
                keyCode = event.keyCode,
                scanCode = event.scanCode,
            )
            return true
        }
        return event.action == KeyEvent.ACTION_UP
    }

    private fun matchesAssistantKey(event: KeyEvent, settings: PowerSettings): Boolean {
        val code = event.keyCode
        if (
            code == KeyEvent.KEYCODE_ASSIST ||
            code == KeyEvent.KEYCODE_VOICE_ASSIST ||
            code == KeyEvent.KEYCODE_STEM_PRIMARY
        ) {
            return true
        }
        if (settings.hasCustomKey) {
            val matchesCode = settings.customKeyCode > 0 && code == settings.customKeyCode
            val matchesScan = settings.customScanCode > 0 && event.scanCode == settings.customScanCode
            if (matchesCode || matchesScan) {
                return true
            }
        }
        return false
    }

    private fun cancelKeyPressTracking() {
        mainHandler.removeCallbacks(longPressRunnable)
        isAssistantKeyDown = false
        longPressTriggered = false
    }

    private fun cleanup() {
        cancelKeyPressTracking()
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
