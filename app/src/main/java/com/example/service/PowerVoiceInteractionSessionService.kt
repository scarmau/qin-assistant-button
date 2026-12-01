package com.example.service

import android.content.Context
import android.os.Bundle
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService

class PowerVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return PowerVoiceInteractionSession(this)
    }
}

class PowerVoiceInteractionSession(
    context: Context,
) : VoiceInteractionSession(context) {

    override fun onCreate() {
        super.onCreate()
        // Headless mode avoids allocating a window surface or stealing focus on each button press.
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val detail = formatSessionDiagnostic(args, showFlags)
        PowerActionController.handleAssistInvocation(
            context = context,
            diagnosticDetail = detail,
        )
        finish()
    }

    private fun formatSessionDiagnostic(args: Bundle?, showFlags: Int): String {
        val flagHex = "0x${showFlags.toString(16)}"
        if (args == null || args.isEmpty) {
            return "VoiceSession flags=$flagHex"
        }
        val entries = args.keySet().take(3).joinToString(", ") { key ->
            @Suppress("DEPRECATION")
            val value = args.get(key)
            "$key=$value"
        }
        return "VoiceSession flags=$flagHex [$entries]"
    }
}
