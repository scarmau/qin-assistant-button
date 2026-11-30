package com.example.service

import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.KeyEvent
import com.example.data.PowerSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed class PowerActionResult {
    data object Success : PowerActionResult()
    data object AccessibilityRequired : PowerActionResult()
    data object Failed : PowerActionResult()
}

data class CapturedKeyEvent(
    val keyCode: Int,
    val scanCode: Int,
    val label: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class KeyDiagnosticState(
    val lastPhysicalKeyInfo: String = "",
    val lastAssistEventInfo: String = "",
)

private data class ObservedHardwareKey(
    val keyCode: Int,
    val scanCode: Int,
    val elapsedMs: Long,
)

object PowerActionController {

    private const val KEY_EVENT_DEBOUNCE_MS = 750L
    private const val POST_LOCK_BOUNCE_MS = 900L
    private const val RECENT_SCREEN_ON_WINDOW_MS = 950L
    private const val WAKE_LOCK_TIMEOUT_MS = 2500L
    private const val AUTO_CORRELATE_WINDOW_MS = 700L

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastKeyEventHandledElapsedMs: Long = 0L

    @Volatile
    private var lastLockActionElapsedMs: Long = 0L

    @Volatile
    private var lastScreenOnElapsedMs: Long = 0L

    @Volatile
    private var lastScreenOffElapsedMs: Long = 0L

    @Volatile
    private var lastObservedHardwareKey: ObservedHardwareKey? = null

    @Volatile
    private var pendingSinglePressRunnable: Runnable? = null

    private val _isListeningForKey = MutableStateFlow(false)
    val isListeningForKey: StateFlow<Boolean> = _isListeningForKey.asStateFlow()

    private val _lastCapturedKey = MutableStateFlow<CapturedKeyEvent?>(null)
    val lastCapturedKey: StateFlow<CapturedKeyEvent?> = _lastCapturedKey.asStateFlow()

    private val _systemInterceptNotice = MutableStateFlow<String?>(null)
    val systemInterceptNotice: StateFlow<String?> = _systemInterceptNotice.asStateFlow()

    private val _diagnostics = MutableStateFlow(KeyDiagnosticState())
    val diagnostics: StateFlow<KeyDiagnosticState> = _diagnostics.asStateFlow()

    private var captureTimeoutRunnable: Runnable? = null

    fun onScreenTurnedOn() {
        lastScreenOnElapsedMs = SystemClock.elapsedRealtime()
    }

    fun onScreenTurnedOff() {
        lastScreenOffElapsedMs = SystemClock.elapsedRealtime()
    }

    fun markKeyEventHandled() {
        lastKeyEventHandledElapsedMs = SystemClock.elapsedRealtime()
    }

    fun recordPhysicalKeyDiagnostic(event: KeyEvent) {
        val actionLabel = when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.isLongPress) "DOWN·LONG" else "DOWN"
            KeyEvent.ACTION_UP -> if (event.isCanceled) "UP·CANC" else "UP"
            else -> "ACT_${event.action}"
        }
        val summary = "${formatKeyLabel(event.keyCode, event.scanCode)} · $actionLabel"
        _diagnostics.update { it.copy(lastPhysicalKeyInfo = summary) }
    }

    fun recordObservedCandidateKey(event: KeyEvent) {
        if (!isSafeAutoLearnKey(event.keyCode, event.scanCode)) return
        recordPhysicalKeyDiagnostic(event)
        if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
            lastObservedHardwareKey = ObservedHardwareKey(
                keyCode = event.keyCode,
                scanCode = event.scanCode,
                elapsedMs = SystemClock.elapsedRealtime(),
            )
        }
    }

    fun startKeyCapture(timeoutMs: Long = 10_000L) {
        cancelKeyCapture()
        _isListeningForKey.value = true
        val runnable = Runnable {
            _isListeningForKey.value = false
        }
        captureTimeoutRunnable = runnable
        mainHandler.postDelayed(runnable, timeoutMs)
    }

    fun cancelKeyCapture() {
        captureTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        captureTimeoutRunnable = null
        _isListeningForKey.value = false
    }

    fun completeKeyCapture(context: Context, keyCode: Int, scanCode: Int) {
        cancelKeyCapture()
        val label = formatKeyLabel(keyCode, scanCode)
        val repo = PowerSettingsRepository.getInstance(context)
        repo.setCustomKey(keyCode = keyCode, scanCode = scanCode, label = label)
        repo.recordAction("Tasto configurato: $label")
        _lastCapturedKey.value = CapturedKeyEvent(keyCode, scanCode, label)
        vibrateFeedback(context, heavy = false)
    }

    fun clearLastCapturedKeyNotice() {
        _lastCapturedKey.value = null
    }

    fun clearSystemInterceptNotice() {
        _systemInterceptNotice.value = null
    }

    fun formatKeyLabel(keyCode: Int, scanCode: Int): String {
        val codeName = if (keyCode > 0) {
            KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        } else {
            "SCAN_$scanCode"
        }
        return if (scanCode > 0) {
            "$codeName (code $keyCode · scan $scanCode)"
        } else {
            "$codeName (code $keyCode)"
        }
    }

    fun isSafeAutoLearnKey(keyCode: Int, scanCode: Int): Boolean {
        if (keyCode <= 0 && scanCode <= 0) return false
        return when (keyCode) {
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_FORWARD_DEL,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_TAB,
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_CALL,
            KeyEvent.KEYCODE_ENDCALL,
            KeyEvent.KEYCODE_STAR,
            KeyEvent.KEYCODE_POUND,
            KeyEvent.KEYCODE_SOFT_LEFT,
            KeyEvent.KEYCODE_SOFT_RIGHT,
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_ALT_RIGHT -> false
            else -> {
                val isDigit = keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9
                val isLetter = keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z
                !isDigit && !isLetter
            }
        }
    }

    fun isDefaultAssistant(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                return true
            }
        }
        val pkg = context.packageName
        val assistant = Settings.Secure.getString(context.contentResolver, "assistant")
        if (!assistant.isNullOrBlank() && assistant.startsWith("$pkg/")) {
            return true
        }
        val voiceService = Settings.Secure.getString(
            context.contentResolver,
            "voice_interaction_service",
        )
        return !voiceService.isNullOrBlank() && voiceService.startsWith("$pkg/")
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        if (PowerKeyAccessibilityService.isRunning) {
            return true
        }
        val expectedComponent = ComponentName(context, PowerKeyAccessibilityService::class.java)
            .flattenToString()
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabledServices.split(':').any { entry ->
            entry.equals(expectedComponent, ignoreCase = true) ||
                entry.contains(PowerKeyAccessibilityService::class.java.simpleName)
        }
    }

    fun isDeviceAdminEnabled(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        val adminComponent = ComponentName(context, PowerDeviceAdminReceiver::class.java)
        return dpm.isAdminActive(adminComponent)
    }

    fun shouldWakeInsteadOfLock(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        if (!pm.isInteractive) return true
        val now = SystemClock.elapsedRealtime()
        val justWoke = lastScreenOnElapsedMs > 0L &&
            (now - lastScreenOnElapsedMs) < RECENT_SCREEN_ON_WINDOW_MS &&
            lastScreenOnElapsedMs >= lastScreenOffElapsedMs
        return justWoke
    }

    @Suppress("DEPRECATION")
    fun wakeScreen(context: Context, source: String = "Tasto assistente"): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return try {
            val wakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                    PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE,
                "QinPower:AssistWakeLock",
            )
            wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
            mainHandler.postDelayed({
                if (wakeLock.isHeld) {
                    runCatching { wakeLock.release() }
                }
            }, 600L)
            onScreenTurnedOn()
            PowerSettingsRepository.getInstance(context).recordAction("Schermo acceso · $source")
            vibrateFeedback(context, heavy = false)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun lockScreen(context: Context, source: String = "Tasto assistente"): PowerActionResult {
        val service = PowerKeyAccessibilityService.instance
        if (service != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val locked = service.performLockScreen()
            if (locked) {
                lastLockActionElapsedMs = SystemClock.elapsedRealtime()
                PowerSettingsRepository.getInstance(context)
                    .recordAction("Schermo spento · $source")
                vibrateFeedback(context, heavy = false)
                return PowerActionResult.Success
            }
        }

        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminComponent = ComponentName(context, PowerDeviceAdminReceiver::class.java)
        if (dpm != null && dpm.isAdminActive(adminComponent)) {
            return try {
                dpm.lockNow()
                lastLockActionElapsedMs = SystemClock.elapsedRealtime()
                PowerSettingsRepository.getInstance(context)
                    .recordAction("Schermo spento · $source")
                vibrateFeedback(context, heavy = false)
                PowerActionResult.Success
            } catch (_: SecurityException) {
                PowerActionResult.Failed
            }
        }

        return if (service == null) {
            PowerActionResult.AccessibilityRequired
        } else {
            PowerActionResult.Failed
        }
    }

    fun openPowerMenu(context: Context, source: String = "Pressione prolungata"): PowerActionResult {
        cancelPendingSinglePress()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && !pm.isInteractive) {
            wakeScreen(context, source)
        }
        val service = PowerKeyAccessibilityService.instance
            ?: return PowerActionResult.AccessibilityRequired
        val opened = service.performPowerDialog()
        return if (opened) {
            PowerSettingsRepository.getInstance(context)
                .recordAction("Menu spegnimento / riavvio · $source")
            vibrateFeedback(context, heavy = true)
            PowerActionResult.Success
        } else {
            PowerActionResult.Failed
        }
    }

    fun handleShortPress(context: Context, source: String): PowerActionResult {
        if (shouldWakeInsteadOfLock(context)) {
            cancelPendingSinglePress()
            return if (wakeScreen(context, source)) {
                PowerActionResult.Success
            } else {
                PowerActionResult.Failed
            }
        }

        val settings = PowerSettingsRepository.getInstance(context).currentSettings
        if (settings.doubleTapPowerMenuFallback) {
            val existing = pendingSinglePressRunnable
            if (existing != null) {
                cancelPendingSinglePress()
                return openPowerMenu(context, "Doppio clic tasto fisico")
            }
            val appCtx = context.applicationContext
            val runnable = Runnable {
                pendingSinglePressRunnable = null
                lockScreen(appCtx, source)
            }
            pendingSinglePressRunnable = runnable
            mainHandler.postDelayed(runnable, settings.doubleTapWindowMs)
            return PowerActionResult.Success
        }

        return lockScreen(context, source)
    }

    fun handleLongPress(context: Context, source: String): PowerActionResult {
        cancelPendingSinglePress()
        return openPowerMenu(context, source)
    }

    fun handleAssistInvocation(
        context: Context,
        source: String,
        isLongPressHint: Boolean = false,
        diagnosticDetail: String = source,
    ): Boolean {
        _diagnostics.update { it.copy(lastAssistEventInfo = diagnosticDetail) }

        val now = SystemClock.elapsedRealtime()
        val recentObservedKey = lastObservedHardwareKey?.takeIf {
            now - it.elapsedMs < AUTO_CORRELATE_WINDOW_MS
        }

        // If user is currently calibrating the physical key, don't lock the screen!
        if (_isListeningForKey.value) {
            if (recentObservedKey != null) {
                completeKeyCapture(context, recentObservedKey.keyCode, recentObservedKey.scanCode)
            } else {
                cancelKeyCapture()
                _systemInterceptNotice.value =
                    "Il tasto assistente è gestito dal firmware: usa 1 clic (schermo) e 2 clic rapidi (menu spegnimento)."
            }
            return false
        }

        // Auto-learn an unmatched hardware key if it fired right before the assistant launched
        if (recentObservedKey != null) {
            val repo = PowerSettingsRepository.getInstance(context)
            if (!repo.currentSettings.hasCustomKey) {
                val label = formatKeyLabel(recentObservedKey.keyCode, recentObservedKey.scanCode)
                repo.setCustomKey(
                    keyCode = recentObservedKey.keyCode,
                    scanCode = recentObservedKey.scanCode,
                    label = label,
                )
            }
        }

        if (now - lastKeyEventHandledElapsedMs < KEY_EVENT_DEBOUNCE_MS) {
            return false
        }
        if (now - lastLockActionElapsedMs < POST_LOCK_BOUNCE_MS) {
            return false
        }

        if (shouldWakeInsteadOfLock(context)) {
            cancelPendingSinglePress()
            wakeScreen(context, source)
            return true
        }

        if (isLongPressHint) {
            cancelPendingSinglePress()
            openPowerMenu(context, source)
            return false
        }

        val settings = PowerSettingsRepository.getInstance(context).currentSettings
        if (settings.doubleTapPowerMenuFallback) {
            val existing = pendingSinglePressRunnable
            if (existing != null) {
                cancelPendingSinglePress()
                openPowerMenu(context, "Doppio clic assistente")
                return false
            }
            val appCtx = context.applicationContext
            val runnable = Runnable {
                pendingSinglePressRunnable = null
                lockScreen(appCtx, source)
            }
            pendingSinglePressRunnable = runnable
            mainHandler.postDelayed(runnable, settings.doubleTapWindowMs)
            return false
        }

        lockScreen(context, source)
        return false
    }

    private fun cancelPendingSinglePress() {
        pendingSinglePressRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSinglePressRunnable = null
    }

    private fun vibrateFeedback(context: Context, heavy: Boolean) {
        val repo = PowerSettingsRepository.getInstance(context)
        if (!repo.currentSettings.hapticFeedbackEnabled) return

        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (!vibrator.hasVibrator()) return

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effectId = if (heavy) {
                    VibrationEffect.EFFECT_HEAVY_CLICK
                } else {
                    VibrationEffect.EFFECT_CLICK
                }
                vibrator.vibrate(VibrationEffect.createPredefined(effectId))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val duration = if (heavy) 45L else 20L
                vibrator.vibrate(
                    VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (heavy) 45L else 20L)
            }
        }
    }
}
