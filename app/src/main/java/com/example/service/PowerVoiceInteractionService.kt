package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.voice.VoiceInteractionService
import androidx.core.content.ContextCompat

class PowerVoiceInteractionService : VoiceInteractionService() {

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON -> PowerActionController.onScreenTurnedOn()
                Intent.ACTION_SCREEN_OFF -> PowerActionController.onScreenTurnedOff()
            }
        }
    }

    private var receiverRegistered = false

    override fun onReady() {
        super.onReady()
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            ContextCompat.registerReceiver(
                this,
                screenReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    override fun onShutdown() {
        if (receiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        super.onShutdown()
    }
}
