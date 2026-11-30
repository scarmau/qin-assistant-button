package com.example.service

import android.content.Intent
import android.speech.RecognitionService

/**
 * Minimal RecognitionService companion required by AOSP VoiceInteractionServiceInfo
 * so Qin Power reliably appears in Android's Default Digital Assistant App settings
 * across all firmware builds including Qin F25.
 */
class NoOpRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        // Not used; Qin Power remaps the assistant button to screen power actions.
    }

    override fun onCancel(listener: Callback?) {
        // No-op
    }

    override fun onStopListening(listener: Callback?) {
        // No-op
    }
}
