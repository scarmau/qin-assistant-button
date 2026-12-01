package com.example.service

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.AppLanguageManager
import com.example.data.ButtonAction
import com.example.data.PowerSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

sealed class PowerActionResult {
    data object Success : PowerActionResult()
    data object AccessibilityRequired : PowerActionResult()
    data object CameraPermissionRequired : PowerActionResult()
    data object Unsupported : PowerActionResult()
    data object Failed : PowerActionResult()
}

data class DiagnosticState(
    val lastAssistEventInfo: String = "",
)

object PowerActionController {

    private const val POST_LOCK_BOUNCE_MS = 900L
    private const val RECENT_SCREEN_ON_WINDOW_MS = 950L
    private const val WAKE_LOCK_TIMEOUT_MS = 2500L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val torchCallbackRegistered = AtomicBoolean(false)

    @Volatile
    private var lastLockActionElapsedMs: Long = 0L

    @Volatile
    private var lastScreenOnElapsedMs: Long = 0L

    @Volatile
    private var lastScreenOffElapsedMs: Long = 0L

    @Volatile
    private var isTorchEnabled: Boolean = false

    @Volatile
    private var torchCameraId: String? = null

    @Volatile
    private var pendingSinglePressRunnable: Runnable? = null

    private val _diagnostics = MutableStateFlow(DiagnosticState())
    val diagnostics: StateFlow<DiagnosticState> = _diagnostics.asStateFlow()

    fun onScreenTurnedOn() {
        lastScreenOnElapsedMs = SystemClock.elapsedRealtime()
    }

    fun onScreenTurnedOff() {
        lastScreenOffElapsedMs = SystemClock.elapsedRealtime()
    }

    fun ensureTorchCallbackRegistered(context: Context) {
        if (!torchCallbackRegistered.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return
        runCatching {
            val id = findFlashCameraId(cameraManager)
            torchCameraId = id
            cameraManager.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (torchCameraId == null || cameraId == torchCameraId) {
                            torchCameraId = cameraId
                            isTorchEnabled = enabled
                        }
                    }

                    override fun onTorchModeUnavailable(cameraId: String) {
                        if (cameraId == torchCameraId) {
                            isTorchEnabled = false
                        }
                    }
                },
                mainHandler,
            )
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

    fun hasCameraPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun shouldWakeInsteadOfLock(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        if (!pm.isInteractive) return true
        val now = SystemClock.elapsedRealtime()
        return lastScreenOnElapsedMs > 0L &&
            (now - lastScreenOnElapsedMs) < RECENT_SCREEN_ON_WINDOW_MS &&
            lastScreenOnElapsedMs >= lastScreenOffElapsedMs
    }

    /**
     * Entry point called by VoiceInteractionSession or AssistTriggerActivity whenever
     * the Qin F25 assistant key is pressed. Returns true if the Activity should wake the screen.
     */
    fun handleAssistInvocation(
        context: Context,
        diagnosticDetail: String,
    ): Boolean {
        _diagnostics.update { it.copy(lastAssistEventInfo = diagnosticDetail) }
        ensureTorchCallbackRegistered(context)

        val now = SystemClock.elapsedRealtime()
        if (now - lastLockActionElapsedMs < POST_LOCK_BOUNCE_MS) {
            return false
        }

        val settings = PowerSettingsRepository.getInstance(context).currentSettings
        val localized = AppLanguageManager.localizedContext(context)
        val screenSleepingOrJustWoke = shouldWakeInsteadOfLock(context)

        // If Single Press is Toggle Screen and the display is off, wake immediately without waiting
        if (screenSleepingOrJustWoke && settings.singlePressAction == ButtonAction.TOGGLE_SCREEN) {
            cancelPendingSinglePress()
            wakeScreen(context, localized.getString(R.string.source_single_press))
            return true
        }

        if (settings.isDoublePressEnabled) {
            val existing = pendingSinglePressRunnable
            if (existing != null) {
                cancelPendingSinglePress()
                val source = localized.getString(R.string.source_double_press)
                executeAction(context, settings.doublePressAction, source, heavyHaptic = true)
                return settings.doublePressAction.requiresScreenWake && screenSleepingOrJustWoke
            }

            val appCtx = context.applicationContext
            val actionToRun = settings.singlePressAction
            val source = localized.getString(R.string.source_single_press)
            val runnable = Runnable {
                pendingSinglePressRunnable = null
                executeAction(appCtx, actionToRun, source, heavyHaptic = false)
            }
            pendingSinglePressRunnable = runnable
            mainHandler.postDelayed(runnable, settings.doubleTapWindowMs)
            return false
        }

        val source = localized.getString(R.string.source_single_press)
        executeAction(context, settings.singlePressAction, source, heavyHaptic = false)
        return settings.singlePressAction.requiresScreenWake && screenSleepingOrJustWoke
    }

    fun executeAction(
        context: Context,
        action: ButtonAction,
        source: String,
        heavyHaptic: Boolean = false,
    ): PowerActionResult {
        ensureTorchCallbackRegistered(context)
        if (action == ButtonAction.NONE) {
            return PowerActionResult.Success
        }

        if (action.requiresScreenWake) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && !pm.isInteractive) {
                wakeScreen(context, source, recordLog = false)
            }
        }

        return when (action) {
            ButtonAction.NONE -> PowerActionResult.Success
            ButtonAction.TOGGLE_SCREEN -> toggleScreen(context, source)
            ButtonAction.POWER_MENU -> openPowerMenu(context, source)
            ButtonAction.TOGGLE_FLASHLIGHT -> toggleFlashlight(context, source)
            ButtonAction.TAKE_SCREENSHOT -> takeScreenshot(context, source)
            ButtonAction.OPEN_CAMERA -> openCamera(context, source)
            ButtonAction.QUICK_PHOTO -> takeQuickPhoto(context, source)
            ButtonAction.CYCLE_RINGER_MODE -> cycleRingerMode(context, source)
            ButtonAction.MEDIA_PLAY_PAUSE -> dispatchMediaKey(
                context = context,
                keyCode = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                actionTitleRes = action.titleRes,
                source = source,
                heavyHaptic = heavyHaptic,
            )
            ButtonAction.MEDIA_NEXT -> dispatchMediaKey(
                context = context,
                keyCode = KeyEvent.KEYCODE_MEDIA_NEXT,
                actionTitleRes = action.titleRes,
                source = source,
                heavyHaptic = heavyHaptic,
            )
            ButtonAction.OPEN_NOTIFICATIONS -> performAccessibilityAction(
                context = context,
                actionTitleRes = action.titleRes,
                source = source,
                heavyHaptic = heavyHaptic,
            ) { it.performOpenNotifications() }
            ButtonAction.OPEN_QUICK_SETTINGS -> performAccessibilityAction(
                context = context,
                actionTitleRes = action.titleRes,
                source = source,
                heavyHaptic = heavyHaptic,
            ) { it.performOpenQuickSettings() }
            ButtonAction.GO_HOME -> performAccessibilityAction(
                context = context,
                actionTitleRes = action.titleRes,
                source = source,
                heavyHaptic = heavyHaptic,
            ) { it.performGoHome() }
            ButtonAction.OPEN_RECENTS -> performAccessibilityAction(
                context = context,
                actionTitleRes = action.titleRes,
                source = source,
                heavyHaptic = heavyHaptic,
            ) { it.performOpenRecents() }
        }
    }

    @Suppress("DEPRECATION")
    fun wakeScreen(
        context: Context,
        source: String,
        recordLog: Boolean = true,
    ): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        val localized = AppLanguageManager.localizedContext(context)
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
            if (recordLog) {
                PowerSettingsRepository.getInstance(context)
                    .recordAction(localized.getString(R.string.log_screen_on, source))
                vibrateConfirmation(context, heavy = false)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun toggleScreen(context: Context, source: String): PowerActionResult {
        if (shouldWakeInsteadOfLock(context)) {
            return if (wakeScreen(context, source)) {
                PowerActionResult.Success
            } else {
                PowerActionResult.Failed
            }
        }
        return lockScreen(context, source)
    }

    private fun lockScreen(context: Context, source: String): PowerActionResult {
        val localized = AppLanguageManager.localizedContext(context)
        val service = PowerKeyAccessibilityService.instance
        if (service != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (service.performLockScreen()) {
                lastLockActionElapsedMs = SystemClock.elapsedRealtime()
                PowerSettingsRepository.getInstance(context)
                    .recordAction(localized.getString(R.string.log_screen_off, source))
                vibrateConfirmation(context, heavy = false)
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
                    .recordAction(localized.getString(R.string.log_screen_off, source))
                vibrateConfirmation(context, heavy = false)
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

    private fun openPowerMenu(context: Context, source: String): PowerActionResult {
        val localized = AppLanguageManager.localizedContext(context)
        val service = PowerKeyAccessibilityService.instance
            ?: return PowerActionResult.AccessibilityRequired
        return if (service.performPowerDialog()) {
            PowerSettingsRepository.getInstance(context)
                .recordAction(localized.getString(R.string.log_power_menu, source))
            vibrateConfirmation(context, heavy = true)
            PowerActionResult.Success
        } else {
            PowerActionResult.Failed
        }
    }

    private fun toggleFlashlight(context: Context, source: String): PowerActionResult {
        val localized = AppLanguageManager.localizedContext(context)
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return PowerActionResult.Unsupported
        val cameraId = torchCameraId ?: findFlashCameraId(cameraManager)
            ?: return PowerActionResult.Unsupported
        torchCameraId = cameraId

        val targetState = !isTorchEnabled
        return try {
            cameraManager.setTorchMode(cameraId, targetState)
            isTorchEnabled = targetState
            val logRes = if (targetState) R.string.log_flashlight_on else R.string.log_flashlight_off
            PowerSettingsRepository.getInstance(context)
                .recordAction(localized.getString(logRes, source))
            vibrateConfirmation(context, heavy = false)
            PowerActionResult.Success
        } catch (_: Exception) {
            PowerActionResult.Failed
        }
    }

    private fun takeScreenshot(context: Context, source: String): PowerActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return PowerActionResult.Unsupported
        }
        val localized = AppLanguageManager.localizedContext(context)
        val service = PowerKeyAccessibilityService.instance
            ?: return PowerActionResult.AccessibilityRequired
        return if (service.performScreenshot()) {
            PowerSettingsRepository.getInstance(context)
                .recordAction(
                    localized.getString(
                        R.string.log_generic_action,
                        localized.getString(R.string.action_screenshot_title),
                        source,
                    )
                )
            vibrateConfirmation(context, heavy = false)
            PowerActionResult.Success
        } else {
            PowerActionResult.Failed
        }
    }

    private fun openCamera(context: Context, source: String): PowerActionResult {
        val localized = AppLanguageManager.localizedContext(context)
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = km?.isKeyguardLocked == true
        val primaryAction = if (isLocked) {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }
        val intents = listOf(
            Intent(primaryAction),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE),
        )
        for (candidate in intents) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (candidate.resolveActivity(context.packageManager) != null) {
                val launched = runCatching { context.startActivity(candidate) }.isSuccess
                if (launched) {
                    PowerSettingsRepository.getInstance(context)
                        .recordAction(
                            localized.getString(
                                R.string.log_generic_action,
                                localized.getString(R.string.action_open_camera_title),
                                source,
                            )
                        )
                    vibrateConfirmation(context, heavy = false)
                    return PowerActionResult.Success
                }
            }
        }
        return PowerActionResult.Failed
    }

    private fun takeQuickPhoto(context: Context, source: String): PowerActionResult {
        if (!hasCameraPermission(context)) {
            return PowerActionResult.CameraPermissionRequired
        }
        val localized = AppLanguageManager.localizedContext(context)
        val intent = Intent(context, QuickPhotoActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        return runCatching {
            context.startActivity(intent)
            PowerSettingsRepository.getInstance(context)
                .recordAction(
                    localized.getString(
                        R.string.log_generic_action,
                        localized.getString(R.string.action_quick_photo_title),
                        source,
                    )
                )
            PowerActionResult.Success
        }.getOrDefault(PowerActionResult.Failed)
    }

    private fun cycleRingerMode(context: Context, source: String): PowerActionResult {
        val localized = AppLanguageManager.localizedContext(context)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return PowerActionResult.Failed
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val canUseSilent = nm?.isNotificationPolicyAccessGranted == true

        val nextMode = when (audioManager.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> if (canUseSilent) {
                AudioManager.RINGER_MODE_SILENT
            } else {
                AudioManager.RINGER_MODE_NORMAL
            }
            else -> AudioManager.RINGER_MODE_NORMAL
        }

        return try {
            audioManager.ringerMode = nextMode
            val modeLabelRes = when (nextMode) {
                AudioManager.RINGER_MODE_NORMAL -> R.string.ringer_mode_normal
                AudioManager.RINGER_MODE_VIBRATE -> R.string.ringer_mode_vibrate
                else -> R.string.ringer_mode_silent
            }
            PowerSettingsRepository.getInstance(context)
                .recordAction(
                    localized.getString(
                        R.string.log_generic_action,
                        localized.getString(modeLabelRes),
                        source,
                    )
                )
            vibrateConfirmation(context, heavy = false)
            PowerActionResult.Success
        } catch (_: SecurityException) {
            // Fallback cleanly between Normal and Vibrate if DND blocks Silent
            runCatching {
                audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                PowerActionResult.Success
            }.getOrDefault(PowerActionResult.Failed)
        }
    }

    private fun dispatchMediaKey(
        context: Context,
        keyCode: Int,
        actionTitleRes: Int,
        source: String,
        heavyHaptic: Boolean,
    ): PowerActionResult {
        val localized = AppLanguageManager.localizedContext(context)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return PowerActionResult.Failed
        val now = SystemClock.uptimeMillis()
        return runCatching {
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            PowerSettingsRepository.getInstance(context)
                .recordAction(
                    localized.getString(
                        R.string.log_generic_action,
                        localized.getString(actionTitleRes),
                        source,
                    )
                )
            vibrateConfirmation(context, heavy = heavyHaptic)
            PowerActionResult.Success
        }.getOrDefault(PowerActionResult.Failed)
    }

    private fun performAccessibilityAction(
        context: Context,
        actionTitleRes: Int,
        source: String,
        heavyHaptic: Boolean,
        perform: (PowerKeyAccessibilityService) -> Boolean,
    ): PowerActionResult {
        val localized = AppLanguageManager.localizedContext(context)
        val service = PowerKeyAccessibilityService.instance
            ?: return PowerActionResult.AccessibilityRequired
        return if (perform(service)) {
            PowerSettingsRepository.getInstance(context)
                .recordAction(
                    localized.getString(
                        R.string.log_generic_action,
                        localized.getString(actionTitleRes),
                        source,
                    )
                )
            vibrateConfirmation(context, heavy = heavyHaptic)
            PowerActionResult.Success
        } else {
            PowerActionResult.Failed
        }
    }

    private fun findFlashCameraId(cameraManager: CameraManager): String? {
        return runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    private fun cancelPendingSinglePress() {
        pendingSinglePressRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSinglePressRunnable = null
    }

    fun vibrateConfirmation(context: Context, heavy: Boolean) {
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
