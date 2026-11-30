package com.contextual.navigation.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import com.contextual.navigation.R
import com.contextual.navigation.logic.RiskEngine
import com.contextual.navigation.logic.RouteSegment
import java.util.*

/**
 * ORVIO VOICE ENGINE - V2
 * Gerenciamento inteligente de voz para evitar loops e conflitos com TTS.
 */
class VoiceEngine(
    private val context: Context,
    private val riskEngine: RiskEngine,
    private val onCommandProcessed: (String) -> Unit
) : TextToSpeech.OnInitListener {

    private val tag = "ORVIO_VOICE"
    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isTtsReady = false
    private var isListening = false
    private val mainHandler = Handler(Looper.getMainLooper())
    
    private var currentActiveSegment: RouteSegment? = null

    init {
        mainHandler.post {
            initSpeechComponents()
        }
    }

    private fun initSpeechComponents() {
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(createListener())
            }
            if (tts == null) tts = TextToSpeech(context, this)
        } catch (e: Exception) {
            Log.e(tag, "Falha ao inicializar componentes de voz")
        }
    }

    private fun createListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Log.d(tag, "Ouvindo...")
            isListening = true
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val command = matches?.firstOrNull()?.lowercase() ?: ""
            
            if (command.isNotEmpty()) {
                processInternalCommand(command)
                onCommandProcessed(command)
            }
        }

        override fun onError(error: Int) {
            isListening = false
            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> context.getString(R.string.voice_error_no_match)
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> context.getString(R.string.voice_error_timeout)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> context.getString(R.string.voice_error_busy)
                else -> context.getString(R.string.voice_error_generic, error)
            }
            Log.d(tag, "Status: $message")
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { isListening = false }
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    fun startListening(segment: RouteSegment? = null) {
        currentActiveSegment = segment
        if (isListening) return
        
        mainHandler.post {
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                Log.e(tag, "Erro ao iniciar reconhecimento")
            }
        }
    }

    fun stopListening() {
        isListening = false
        mainHandler.post {
            speechRecognizer?.cancel()
        }
    }

    private fun processInternalCommand(command: String) {
        when {
            command.contains("buraco") -> {
                currentActiveSegment?.let { riskEngine.addManualEvent(it, "buraco") }
                speak(context.getString(R.string.voice_hole_reported))
            }
            command.contains("blitz") || command.contains("polícia") -> {
                currentActiveSegment?.let { riskEngine.addManualEvent(it, "blitz") }
                speak(context.getString(R.string.voice_police_reported))
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("pt", "BR")
            isTtsReady = true
        }
    }

    fun speak(message: String) {
        if (isTtsReady) {
            val wasListening = isListening
            if (wasListening) stopListening()
            
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "orvio_tts")

            // Nós removemos a reativação automática aqui pois o app é Push-to-Talk
            // e ele só deve ouvir se usuário acionar.
        }
    }

    fun shutdown() {
        speechRecognizer?.destroy()
        tts?.shutdown()
    }
}
