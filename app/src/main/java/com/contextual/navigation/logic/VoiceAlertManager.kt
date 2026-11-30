package com.contextual.navigation.logic

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.*

/**
 * ORVIO VOICE ALERT SYSTEM
 * Intelligent notification system for safety alerts.
 */
class VoiceAlertManager(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech = TextToSpeech(context, this)
    private var isReady = false
    private var isSilentMode = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale("pt", "BR"))
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                isReady = true
            }
        }
    }

    fun setSilentMode(enabled: Boolean) {
        isSilentMode = enabled
    }

    /**
     * Issues an alert based on risk level and UX rules.
     */
    fun issueAlert(level: RiskEngine.RiskLevel, message: String) {
        if (isSilentMode) return

        when (level) {
            RiskEngine.RiskLevel.LOW -> {
                // No voice alert for low risk
            }
            RiskEngine.RiskLevel.MODERATE -> {
                // Soft UI indication usually, but can be a subtle sound if needed
            }
            RiskEngine.RiskLevel.HIGH, RiskEngine.RiskLevel.CRITICAL -> {
                speak(message)
            }
        }
    }

    fun speak(text: String) {
        if (isReady && !isSilentMode) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
        }
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
