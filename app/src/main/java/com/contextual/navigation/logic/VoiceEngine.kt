package com.contextual.navigation.logic

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.*

/**
 * Engine de voz offline para alertas de navegação e segurança.
 */
class VoiceEngine(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech = TextToSpeech(context, this)
    private var isReady = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts.setLanguage(Locale("pt", "BR"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("VoiceEngine", "Linguagem não suportada")
            } else {
                isReady = true
            }
        } else {
            Log.e("VoiceEngine", "Falha na inicialização do TTS")
        }
    }

    /**
     * Fala uma mensagem em voz alta.
     */
    fun speak(message: String) {
        if (isReady) {
            tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, null)
        } else {
            Log.w("VoiceEngine", "TTS ainda não está pronto")
        }
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
