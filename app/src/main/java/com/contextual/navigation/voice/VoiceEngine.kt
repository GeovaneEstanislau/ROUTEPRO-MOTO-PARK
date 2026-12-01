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
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.contextual.navigation.R
import com.contextual.navigation.logic.RiskEngine
import com.contextual.navigation.logic.RouteSegment
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ORVIO VOICE ENGINE - V2
 * Gerenciamento inteligente de voz para evitar loops e conflitos com TTS.
 */
class VoiceEngine(
    private val context: Context,
    private val riskEngine: RiskEngine,
    private val onCommandProcessed: (VoiceCommand) -> Unit,
    private val minimumConfidence: Float = VoiceCommandFilter.DEFAULT_MIN_CONFIDENCE
) : TextToSpeech.OnInitListener {

    private val tag = "ORVIO_VOICE"
    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isTtsReady = false
    private var isListening = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingSpeechActions = ConcurrentHashMap<String, () -> Unit>()
    private val _recognitionState = MutableStateFlow<VoiceRecognitionState>(VoiceRecognitionState.Idle)
    val recognitionState: StateFlow<VoiceRecognitionState> = _recognitionState.asStateFlow()
    private var nextUtteranceId = 0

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
            _recognitionState.value = VoiceRecognitionState.Listening
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val confidence = results
                ?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                ?.firstOrNull()
            when (val evaluation = VoiceCommandFilter.evaluate(
                text = matches?.firstOrNull(),
                confidence = confidence,
                minimumConfidence = minimumConfidence
            )) {
                is VoiceCommandEvaluation.Accepted -> {
                    _recognitionState.value = VoiceRecognitionState.Accepted(evaluation.command)
                    processInternalCommand(evaluation.command)
                    onCommandProcessed(evaluation.command)
                }
                is VoiceCommandEvaluation.IgnoredNoise -> {
                    _recognitionState.value = VoiceRecognitionState.IgnoredNoise(evaluation.reason)
                    Log.d(tag, "Transcrição ignorada: ${evaluation.reason}")
                }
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
            _recognitionState.value = VoiceRecognitionState.IgnoredNoise("recognition_error_$error")
            Log.d(tag, "Ruído/erro de reconhecimento ignorado: $message")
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

    private fun processInternalCommand(command: VoiceCommand) {
        if (command.intent != VoiceIntent.ROAD_ALERT) return

        when {
            command.normalizedText.containsPhrase("buraco") -> {
                currentActiveSegment?.let { riskEngine.addManualEvent(it, "buraco") }
                speak(context.getString(R.string.voice_hole_reported))
            }
            command.normalizedText.containsPhrase("blitz") ||
                command.normalizedText.containsPhrase("policia") -> {
                currentActiveSegment?.let { riskEngine.addManualEvent(it, "blitz") }
                speak(context.getString(R.string.voice_police_reported))
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("pt", "BR")
            isTtsReady = true
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    utteranceId?.let(::completeSpeechAction)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    utteranceId?.let(::completeSpeechAction)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    utteranceId?.let(::completeSpeechAction)
                }
            })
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

    fun speakThen(message: String, action: () -> Unit) {
        mainHandler.post {
            if (!isTtsReady) {
                Log.w(tag, "TTS indisponível; prosseguindo com a ação crítica")
                action()
                return@post
            }

            val utteranceId = "orvio_voice_${nextUtteranceId++}"
            pendingSpeechActions[utteranceId] = action
            val result = tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result == TextToSpeech.ERROR || result == null) {
                completeSpeechAction(utteranceId)
            }
        }
    }

    private fun completeSpeechAction(utteranceId: String) {
        pendingSpeechActions.remove(utteranceId)?.let { action ->
            mainHandler.post(action)
        }
    }

    fun shutdown() {
        speechRecognizer?.destroy()
        tts?.shutdown()
        pendingSpeechActions.clear()
    }

    private fun String.containsPhrase(phrase: String): Boolean =
        " $this ".contains(" $phrase ")
}
