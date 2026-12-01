package com.example.ui

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.AppLanguageManager
import com.example.data.ButtonAction
import com.example.data.PowerSettings
import com.example.data.PowerSettingsRepository
import com.example.service.DiagnosticState
import com.example.service.PowerActionController
import com.example.service.PowerActionResult
import com.example.service.PowerDeviceAdminReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QinPowerUiState(
    val isDefaultAssistant: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isDeviceAdminEnabled: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val requiresDeviceAdminFallback: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.P,
    val selectedLanguageTag: String = AppLanguageManager.TAG_SYSTEM_DEFAULT,
    val settings: PowerSettings = PowerSettings(),
    val diagnostics: DiagnosticState = DiagnosticState(),
    val snackbarMessage: String? = null,
) {
    val needsAccessibilityForSelectedActions: Boolean
        get() = settings.singlePressAction.requiresAccessibility ||
            settings.doublePressAction.requiresAccessibility

    val needsDeviceAdminForSelectedActions: Boolean
        get() = requiresDeviceAdminFallback && (
            settings.singlePressAction == ButtonAction.TOGGLE_SCREEN ||
                settings.doublePressAction == ButtonAction.TOGGLE_SCREEN
            )

    val isFullyReady: Boolean
        get() = isDefaultAssistant &&
            (!needsAccessibilityForSelectedActions || isAccessibilityEnabled) &&
            (!needsDeviceAdminForSelectedActions || isDeviceAdminEnabled)
}

class QinPowerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PowerSettingsRepository.getInstance(application)

    private val _uiState = MutableStateFlow(QinPowerUiState())
    val uiState: StateFlow<QinPowerUiState> = _uiState.asStateFlow()

    init {
        refreshSystemStatus()

        viewModelScope.launch {
            repository.settings.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }

        viewModelScope.launch {
            PowerActionController.diagnostics.collect { diag ->
                _uiState.update { it.copy(diagnostics = diag) }
            }
        }
    }

    fun refreshSystemStatus() {
        val context = getApplication<Application>()
        PowerActionController.ensureTorchCallbackRegistered(context)
        _uiState.update {
            it.copy(
                isDefaultAssistant = PowerActionController.isDefaultAssistant(context),
                isAccessibilityEnabled = PowerActionController.isAccessibilityEnabled(context),
                isDeviceAdminEnabled = PowerActionController.isDeviceAdminEnabled(context),
                hasCameraPermission = PowerActionController.hasCameraPermission(context),
                selectedLanguageTag = AppLanguageManager.getSelectedLanguageTag(context),
            )
        }
    }

    fun setSinglePressAction(action: ButtonAction) {
        repository.setSinglePressAction(action)
    }

    fun setDoublePressAction(action: ButtonAction) {
        repository.setDoublePressAction(action)
    }

    fun setDoubleTapWindowMs(durationMs: Long) {
        repository.setDoubleTapWindowMs(durationMs)
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        repository.setHapticFeedbackEnabled(enabled)
    }

    fun onCameraPermissionResult(granted: Boolean) {
        val context = getApplication<Application>()
        val localized = AppLanguageManager.localizedContext(context)
        _uiState.update {
            it.copy(
                hasCameraPermission = granted,
                snackbarMessage = localized.getString(
                    if (granted) R.string.camera_permission_granted else R.string.camera_permission_denied
                ),
            )
        }
    }

    fun testSinglePressAction() {
        testAction(_uiState.value.settings.singlePressAction, heavyHaptic = false)
    }

    fun testDoublePressAction() {
        testAction(_uiState.value.settings.doublePressAction, heavyHaptic = true)
    }

    private fun testAction(action: ButtonAction, heavyHaptic: Boolean) {
        val context = getApplication<Application>()
        val localized = AppLanguageManager.localizedContext(context)
        if (action == ButtonAction.NONE) {
            _uiState.update {
                it.copy(snackbarMessage = localized.getString(R.string.test_action_none_msg))
            }
            return
        }

        when (
            PowerActionController.executeAction(
                context = context,
                action = action,
                source = localized.getString(R.string.source_manual_test),
                heavyHaptic = heavyHaptic,
            )
        ) {
            PowerActionResult.Success -> Unit
            PowerActionResult.AccessibilityRequired -> {
                _uiState.update {
                    it.copy(
                        snackbarMessage = localized.getString(R.string.test_accessibility_required_msg)
                    )
                }
            }

            PowerActionResult.CameraPermissionRequired -> {
                _uiState.update {
                    it.copy(
                        snackbarMessage = localized.getString(R.string.camera_permission_required)
                    )
                }
            }

            PowerActionResult.Unsupported -> {
                _uiState.update {
                    it.copy(
                        snackbarMessage = localized.getString(R.string.test_action_unsupported_msg)
                    )
                }
            }

            PowerActionResult.Failed -> {
                _uiState.update {
                    it.copy(
                        snackbarMessage = localized.getString(R.string.test_action_failed_msg)
                    )
                }
            }
        }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}

object SystemSettingsIntents {

    fun openDefaultAssistantSettings(context: Context) {
        val candidates = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = intent.resolveActivity(context.packageManager)
            if (resolved != null) {
                runCatching {
                    context.startActivity(intent)
                    return
                }
            }
        }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openDeviceAdminActivation(context: Context) {
        val localized = AppLanguageManager.localizedContext(context)
        val component = ComponentName(context, PowerDeviceAdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                localized.getString(R.string.device_admin_description),
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
