package com.example.data

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

enum class ActionCategory(@StringRes val labelRes: Int) {
    POWER(R.string.category_power),
    UTILITY(R.string.category_utility),
    MEDIA(R.string.category_media),
    SYSTEM(R.string.category_system),
}

enum class ButtonAction(
    val id: String,
    val category: ActionCategory,
    @StringRes val titleRes: Int,
    @StringRes val descRes: Int,
    val icon: ImageVector,
    val requiresAccessibility: Boolean = false,
    val requiresCameraPermission: Boolean = false,
    val requiresScreenWake: Boolean = false,
) {
    TOGGLE_SCREEN(
        id = "toggle_screen",
        category = ActionCategory.POWER,
        titleRes = R.string.action_toggle_screen_title,
        descRes = R.string.action_toggle_screen_desc,
        icon = Icons.Rounded.PowerSettingsNew,
        requiresAccessibility = true,
        requiresScreenWake = false,
    ),
    POWER_MENU(
        id = "power_menu",
        category = ActionCategory.POWER,
        titleRes = R.string.action_power_menu_title,
        descRes = R.string.action_power_menu_desc,
        icon = Icons.Rounded.RestartAlt,
        requiresAccessibility = true,
        requiresScreenWake = true,
    ),
    NONE(
        id = "none",
        category = ActionCategory.POWER,
        titleRes = R.string.action_none_title,
        descRes = R.string.action_none_desc,
        icon = Icons.Rounded.Block,
        requiresAccessibility = false,
        requiresScreenWake = false,
    ),
    TOGGLE_FLASHLIGHT(
        id = "toggle_flashlight",
        category = ActionCategory.UTILITY,
        titleRes = R.string.action_flashlight_title,
        descRes = R.string.action_flashlight_desc,
        icon = Icons.Rounded.FlashlightOn,
        requiresAccessibility = false,
        requiresScreenWake = false,
    ),
    TAKE_SCREENSHOT(
        id = "take_screenshot",
        category = ActionCategory.UTILITY,
        titleRes = R.string.action_screenshot_title,
        descRes = R.string.action_screenshot_desc,
        icon = Icons.Rounded.Screenshot,
        requiresAccessibility = true,
        requiresScreenWake = true,
    ),
    OPEN_CAMERA(
        id = "open_camera",
        category = ActionCategory.UTILITY,
        titleRes = R.string.action_open_camera_title,
        descRes = R.string.action_open_camera_desc,
        icon = Icons.Rounded.CameraAlt,
        requiresAccessibility = false,
        requiresScreenWake = true,
    ),
    QUICK_PHOTO(
        id = "quick_photo",
        category = ActionCategory.UTILITY,
        titleRes = R.string.action_quick_photo_title,
        descRes = R.string.action_quick_photo_desc,
        icon = Icons.Rounded.PhotoCamera,
        requiresAccessibility = false,
        requiresCameraPermission = true,
        requiresScreenWake = true,
    ),
    CYCLE_RINGER_MODE(
        id = "cycle_ringer_mode",
        category = ActionCategory.MEDIA,
        titleRes = R.string.action_ringer_title,
        descRes = R.string.action_ringer_desc,
        icon = Icons.Rounded.VolumeUp,
        requiresAccessibility = false,
        requiresScreenWake = false,
    ),
    MEDIA_PLAY_PAUSE(
        id = "media_play_pause",
        category = ActionCategory.MEDIA,
        titleRes = R.string.action_media_play_pause_title,
        descRes = R.string.action_media_play_pause_desc,
        icon = Icons.Rounded.PlayArrow,
        requiresAccessibility = false,
        requiresScreenWake = false,
    ),
    MEDIA_NEXT(
        id = "media_next",
        category = ActionCategory.MEDIA,
        titleRes = R.string.action_media_next_title,
        descRes = R.string.action_media_next_desc,
        icon = Icons.Rounded.SkipNext,
        requiresAccessibility = false,
        requiresScreenWake = false,
    ),
    OPEN_NOTIFICATIONS(
        id = "open_notifications",
        category = ActionCategory.SYSTEM,
        titleRes = R.string.action_notifications_title,
        descRes = R.string.action_notifications_desc,
        icon = Icons.Rounded.Notifications,
        requiresAccessibility = true,
        requiresScreenWake = true,
    ),
    OPEN_QUICK_SETTINGS(
        id = "open_quick_settings",
        category = ActionCategory.SYSTEM,
        titleRes = R.string.action_quick_settings_title,
        descRes = R.string.action_quick_settings_desc,
        icon = Icons.Rounded.Tune,
        requiresAccessibility = true,
        requiresScreenWake = true,
    ),
    GO_HOME(
        id = "go_home",
        category = ActionCategory.SYSTEM,
        titleRes = R.string.action_home_title,
        descRes = R.string.action_home_desc,
        icon = Icons.Rounded.Home,
        requiresAccessibility = true,
        requiresScreenWake = true,
    ),
    OPEN_RECENTS(
        id = "open_recents",
        category = ActionCategory.SYSTEM,
        titleRes = R.string.action_recents_title,
        descRes = R.string.action_recents_desc,
        icon = Icons.Rounded.Apps,
        requiresAccessibility = true,
        requiresScreenWake = true,
    );

    companion object {
        fun fromId(id: String?, fallback: ButtonAction): ButtonAction {
            if (id.isNullOrBlank()) return fallback
            return entries.firstOrNull { it.id == id } ?: fallback
        }
    }
}
