package com.example.service

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.WindowManager

/**
 * Translucent headless Activity that handles ACTION_ASSIST / VOICE_COMMAND /
 * VOICE_ASSIST / SEARCH_LONG_PRESS intents sent by firmware when the dedicated
 * assistant button is pressed or held.
 */
class AssistTriggerActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val action = intent?.action.orEmpty()
        val isLongPressHint = detectLongPressFromIntent(intent)
        val shortAction = action.substringAfterLast('.')
        val detail = "Intent $shortAction" + if (isLongPressHint) " (long)" else ""

        val wokeScreen = PowerActionController.handleAssistInvocation(
            context = this,
            source = if (isLongPressHint) {
                "Assistente (pressione prolungata)"
            } else {
                "Assistente (tasto dedicato)"
            },
            isLongPressHint = isLongPressHint,
            diagnosticDetail = detail,
        )

        if (wokeScreen) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                )
            }
        }

        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun detectLongPressFromIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        if (
            action == Intent.ACTION_SEARCH_LONG_PRESS ||
            action == Intent.ACTION_VOICE_COMMAND ||
            action == "android.intent.action.VOICE_ASSIST" ||
            action == RecognizerIntent.ACTION_VOICE_SEARCH_HANDS_FREE
        ) {
            return true
        }
        val extras = intent.extras ?: return false
        for (key in extras.keySet()) {
            val lower = key.lowercase()
            if (lower.contains("long") || lower.contains("hold") || lower.contains("ptt")) {
                @Suppress("DEPRECATION")
                val value = extras.get(key)
                if (value == true || (value is Int && value > 0)) {
                    return true
                }
            }
        }
        return false
    }
}
