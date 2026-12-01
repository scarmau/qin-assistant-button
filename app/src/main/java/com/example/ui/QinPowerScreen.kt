package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.AppLanguageManager
import com.example.data.ButtonAction
import com.example.ui.components.ActionMappingHeroCard
import com.example.ui.components.ActionPickerDialog
import com.example.ui.components.CalibrationCard
import com.example.ui.components.HardwareStatusHeader
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.QuickTestSection
import com.example.ui.components.SectionHeaderLabel
import com.example.ui.components.SetupStepCard
import com.example.ui.components.TelemetryFooterCard

private enum class PressMode {
    SINGLE,
    DOUBLE,
}

@Composable
fun QinPowerScreen(
    viewModel: QinPowerViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var editingPressMode by remember { mutableStateOf<PressMode?>(null) }
    var pendingTestAfterCameraPermission by remember { mutableStateOf<PressMode?>(null) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onCameraPermissionResult(granted)
        val pending = pendingTestAfterCameraPermission
        pendingTestAfterCameraPermission = null
        if (granted && pending != null) {
            when (pending) {
                PressMode.SINGLE -> viewModel.testSinglePressAction()
                PressMode.DOUBLE -> viewModel.testDoublePressAction()
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemStatus()
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissSnackbar()
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            selectedTag = uiState.selectedLanguageTag,
            onSelectLanguage = { option ->
                showLanguageDialog = false
                context.findActivity()?.let { activity ->
                    AppLanguageManager.setSelectedLanguageTag(activity, option.tag)
                }
            },
            onDismiss = { showLanguageDialog = false },
        )
    }

    editingPressMode?.let { mode ->
        val dialogTitle = stringResource(
            if (mode == PressMode.SINGLE) {
                R.string.action_picker_single_title
            } else {
                R.string.action_picker_double_title
            }
        )
        val currentSelection = if (mode == PressMode.SINGLE) {
            uiState.settings.singlePressAction
        } else {
            uiState.settings.doublePressAction
        }

        ActionPickerDialog(
            title = dialogTitle,
            selectedAction = currentSelection,
            isAccessibilityEnabled = uiState.isAccessibilityEnabled,
            hasCameraPermission = uiState.hasCameraPermission,
            onSelectAction = { action ->
                editingPressMode = null
                if (mode == PressMode.SINGLE) {
                    viewModel.setSinglePressAction(action)
                } else {
                    viewModel.setDoublePressAction(action)
                }
                if (action.requiresCameraPermission && !uiState.hasCameraPermission) {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            onDismiss = { editingPressMode = null },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "header") {
                    HardwareStatusHeader(
                        isReady = uiState.isFullyReady,
                        onLanguageClick = { showLanguageDialog = true },
                        onRefreshClick = viewModel::refreshSystemStatus,
                    )
                }

                item(key = "hero_mapping") {
                    ActionMappingHeroCard(
                        settings = uiState.settings,
                        onConfigureSinglePress = { editingPressMode = PressMode.SINGLE },
                        onConfigureDoublePress = { editingPressMode = PressMode.DOUBLE },
                    )
                }

                item(key = "setup_header") {
                    SectionHeaderLabel(text = stringResource(R.string.setup_section_title))
                }

                item(key = "step_assistant") {
                    SetupStepCard(
                        title = stringResource(R.string.step_assistant_title),
                        description = stringResource(R.string.step_assistant_desc),
                        isCompleted = uiState.isDefaultAssistant,
                        statusLabel = stringResource(
                            if (uiState.isDefaultAssistant) {
                                R.string.step_assistant_active
                            } else {
                                R.string.step_assistant_inactive
                            }
                        ),
                        actionLabel = stringResource(
                            if (uiState.isDefaultAssistant) {
                                R.string.step_assistant_button_change
                            } else {
                                R.string.step_assistant_button
                            }
                        ),
                        buttonTestTag = "open_assistant_settings_button",
                        onActionClick = {
                            SystemSettingsIntents.openDefaultAssistantSettings(context)
                        },
                    )
                }

                item(key = "step_accessibility") {
                    SetupStepCard(
                        title = stringResource(R.string.step_accessibility_title),
                        description = stringResource(R.string.step_accessibility_desc),
                        isCompleted = uiState.isAccessibilityEnabled,
                        statusLabel = stringResource(
                            if (uiState.isAccessibilityEnabled) {
                                R.string.step_accessibility_active
                            } else {
                                R.string.step_accessibility_inactive
                            }
                        ),
                        actionLabel = stringResource(
                            if (uiState.isAccessibilityEnabled) {
                                R.string.step_accessibility_button_manage
                            } else {
                                R.string.step_accessibility_button
                            }
                        ),
                        buttonTestTag = "open_accessibility_settings_button",
                        onActionClick = {
                            SystemSettingsIntents.openAccessibilitySettings(context)
                        },
                    )
                }

                if (uiState.requiresDeviceAdminFallback) {
                    item(key = "step_device_admin") {
                        SetupStepCard(
                            title = stringResource(R.string.step_admin_title),
                            description = stringResource(R.string.step_admin_desc),
                            isCompleted = uiState.isDeviceAdminEnabled,
                            statusLabel = stringResource(
                                if (uiState.isDeviceAdminEnabled) {
                                    R.string.step_admin_active
                                } else {
                                    R.string.step_admin_inactive
                                }
                            ),
                            actionLabel = stringResource(R.string.step_admin_button),
                            buttonTestTag = "open_device_admin_button",
                            onActionClick = {
                                SystemSettingsIntents.openDeviceAdminActivation(context)
                            },
                        )
                    }
                }

                item(key = "quick_test") {
                    QuickTestSection(
                        singleAction = uiState.settings.singlePressAction,
                        doubleAction = uiState.settings.doublePressAction,
                        onTestSingle = {
                            if (
                                uiState.settings.singlePressAction.requiresCameraPermission &&
                                !uiState.hasCameraPermission
                            ) {
                                pendingTestAfterCameraPermission = PressMode.SINGLE
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            } else {
                                viewModel.testSinglePressAction()
                            }
                        },
                        onTestDouble = {
                            if (
                                uiState.settings.doublePressAction.requiresCameraPermission &&
                                !uiState.hasCameraPermission
                            ) {
                                pendingTestAfterCameraPermission = PressMode.DOUBLE
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            } else {
                                viewModel.testDoublePressAction()
                            }
                        },
                    )
                }

                item(key = "calibration") {
                    CalibrationCard(
                        settings = uiState.settings,
                        onDoubleTapWindowMsChanged = viewModel::setDoubleTapWindowMs,
                        onHapticChanged = viewModel::setHapticFeedbackEnabled,
                    )
                }

                item(key = "telemetry") {
                    TelemetryFooterCard(
                        lastActionSummary = uiState.settings.lastActionSummary,
                        lastActionTimestampMs = uiState.settings.lastActionTimestampMs,
                        lastAssistEventInfo = uiState.diagnostics.lastAssistEventInfo,
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
