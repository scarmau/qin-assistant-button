package com.example.service

import android.app.admin.DeviceAdminReceiver

/**
 * Minimal DeviceAdminReceiver providing an optional screen-lock fallback
 * for Android versions earlier than Android 9 (API 28).
 */
class PowerDeviceAdminReceiver : DeviceAdminReceiver()
