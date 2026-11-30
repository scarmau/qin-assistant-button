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
import com.example.data.PowerSettings
import com.example.data.PowerSettingsRepository
import com.example.service.KeyDiagnosticState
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
    val requiresDeviceAdminFallback: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.P,
    val settings: PowerSettings = PowerSettings(),
    val diagnostics: KeyDiagnosticState = KeyDiagnosticState(),
    val isListeningForKey: Boolean = false,
    val snackbarMessage: String? = null,
) {
    val isFullyReady: Boolean
        get() = isDefaultAssistant &&
            isAccessibilityEnabled &&
            (!requiresDeviceAdminFallback || isDeviceAdminEnabled)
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
            PowerActionController.isListeningForKey.collect { listening ->
                _uiState.update { it.copy(isListeningForKey = listening) }
            }
        }

        viewModelScope.launch {
            PowerActionController.diagnostics.collect { diag ->
                _uiState.update { it.copy(diagnostics = diag) }
            }
        }

        viewModelScope.launch {
            PowerActionController.systemInterceptNotice.collect { notice ->
                if (notice != null) {
                    _uiState.update { it.copy(snackbarMessage = notice) }
                    PowerActionController.clearSystemInterceptNotice()
                }
            }
        }

        viewModelScope.launch {
            PowerActionController.lastCapturedKey.collect { captured ->
                if (captured != null) {
                    val message = getApplication<Application>().getString(
                        R.string.key_detect_success,
                        captured.label,
                    )
                    _uiState.update { it.copy(snackbarMessage = message) }
                    PowerActionController.clearLastCapturedKeyNotice()
                }
            }
        }
    }

    fun refreshSystemStatus() {
        val context = getApplication<Application>()
        _uiState.update {
            it.copy(
                isDefaultAssistant = PowerActionController.isDefaultAssistant(context),
                isAccessibilityEnabled = PowerActionController.isAccessibilityEnabled(context),
                isDeviceAdminEnabled = PowerActionController.isDeviceAdminEnabled(context),
            )
        }
    }

    fun setLongPressMs(durationMs: Long) {
        repository.setLongPressMs(durationMs)
    }

    fun setDoubleTapWindowMs(durationMs: Long) {
        repository.setDoubleTapWindowMs(durationMs)
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        repository.setHapticFeedbackEnabled(enabled)
    }

    fun setDoubleTapFallbackEnabled(enabled: Boolean) {
        repository.setDoubleTapPowerMenuFallback(enabled)
    }

    fun toggleKeyCapture() {
        if (_uiState.value.isListeningForKey) {
            PowerActionController.cancelKeyCapture()
            return
        }
        val context = getApplication<Application>()
        if (!PowerActionController.isAccessibilityEnabled(context)) {
            _uiState.update {
                it.copy(snackbarMessage = context.getString(R.string.key_detect_need_accessibility))
            }
            return
        }
        PowerActionController.startKeyCapture()
    }

    fun resetCustomKey() {
        PowerActionController.cancelKeyCapture()
        repository.clearCustomKey()
    }

    fun testLockScreen() {
        val context = getApplication<Application>()
        when (PowerActionController.lockScreen(context, source = "Test manuale")) {
            PowerActionResult.Success -> Unit
            PowerActionResult.AccessibilityRequired -> {
                _uiState.update {
                    it.copy(
                        snackbarMessage = context.getString(R.string.test_accessibility_required_msg)
                    )
                }
            }

            PowerActionResult.Failed -> {
                _uiState.update {
                    it.copy(snackbarMessage = context.getString(R.string.test_lock_failed_msg))
                }
            }
        }
    }

    fun testPowerMenu() {
        val context = getApplication<Application>()
        when (PowerActionController.openPowerMenu(context, source = "Test manuale")) {
            PowerActionResult.Success -> Unit
            PowerActionResult.AccessibilityRequired -> {
                _uiState.update {
                    it.copy(
                        snackbarMessage = context.getString(R.string.test_accessibility_required_msg)
                    )
                }
            }

            PowerActionResult.Failed -> {
                _uiState.update {
                    it.copy(
                        snackbarMessage = context.getString(R.string.test_power_menu_failed_msg)
                    )
                }
            }
        }
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        PowerActionController.cancelKeyCapture()
        super.onCleared()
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
        val component = ComponentName(context, PowerDeviceAdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                context.getString(R.string.device_admin_description),
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
