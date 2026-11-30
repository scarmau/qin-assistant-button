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
        // Headless mode: prevents allocating a 640x960 Surface/BufferQueue or stealing focus
        // on every assistant button press, making single-click and double-click snappy and flicker-free.
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)

        val isLongPress = detectLongPressFromSession(args, showFlags)
        val detail = formatSessionDiagnostic(args, showFlags)

        PowerActionController.handleAssistInvocation(
            context = context,
            source = if (isLongPress) {
                "Assistente (pressione prolungata)"
            } else {
                "Tasto assistente"
            },
            isLongPressHint = isLongPress,
            diagnosticDetail = detail,
        )
        finish()
    }

    private fun detectLongPressFromSession(args: Bundle?, showFlags: Int): Boolean {
        if ((showFlags and SHOW_SOURCE_PUSH_TO_TALK) != 0) {
            return true
        }
        if (args == null) return false

        val invocationType = args.getInt("invocation_type", -1)
        if (
            invocationType == INVOCATION_TYPE_HOME_BUTTON_LONG_PRESS ||
            invocationType == INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS
        ) {
            return true
        }

        for (key in args.keySet()) {
            val lower = key.lowercase()
            if (lower.contains("long") || lower.contains("hold") || lower.contains("ptt")) {
                @Suppress("DEPRECATION")
                val value = args.get(key)
                when (value) {
                    is Boolean -> if (value) return true
                    is Int -> if (value > 0) return true
                    is String -> if (
                        value.equals("true", ignoreCase = true) ||
                        value.contains("long", ignoreCase = true) ||
                        value.contains("hold", ignoreCase = true)
                    ) return true
                }
            }
        }
        return false
    }

    private fun formatSessionDiagnostic(args: Bundle?, showFlags: Int): String {
        val flagHex = "0x${showFlags.toString(16)}"
        if (args == null || args.isEmpty) {
            return "VoiceSession flags=$flagHex"
        }
        val entries = args.keySet().take(4).joinToString(", ") { key ->
            @Suppress("DEPRECATION")
            val value = args.get(key)
            "$key=$value"
        }
        return "VoiceSession flags=$flagHex [$entries]"
    }

    companion object {
        private const val SHOW_SOURCE_PUSH_TO_TALK = 0x20
        private const val INVOCATION_TYPE_HOME_BUTTON_LONG_PRESS = 5
        private const val INVOCATION_TYPE_POWER_BUTTON_LONG_PRESS = 6
    }
}
