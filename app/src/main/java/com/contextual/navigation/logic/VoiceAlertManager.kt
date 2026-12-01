package com.contextual.navigation.logic

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/**
 * ORVIO VOICE ALERT SYSTEM
 * Intelligent notification system for safety alerts.
 */
class VoiceAlertManager(context: Context) : TextToSpeech.OnInitListener {

    private val tag = "VoiceAlertManager"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingActions = ConcurrentHashMap<String, () -> Unit>()
    private var nextUtteranceId = 0
    private var tts: TextToSpeech = TextToSpeech(context.applicationContext, this)
    private var isReady = false
    private var isSilentMode = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale("pt", "BR"))
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                isReady = true
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let(::completeAction)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let(::completeAction)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        utteranceId?.let(::completeAction)
                    }
                })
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

    fun speakThen(text: String, action: () -> Unit) {
        mainHandler.post {
            if (isSilentMode || !isReady) {
                Log.w(tag, "TTS indisponível ou silencioso; executando ação crítica sem feedback de voz")
                action()
                return@post
            }

            val utteranceId = "orvio_alert_${nextUtteranceId++}"
            pendingActions[utteranceId] = action
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) == TextToSpeech.ERROR) {
                completeAction(utteranceId)
            }
        }
    }

    private fun completeAction(utteranceId: String) {
        pendingActions.remove(utteranceId)?.let { action ->
            mainHandler.post(action)
        }
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
        pendingActions.clear()
    }
}
