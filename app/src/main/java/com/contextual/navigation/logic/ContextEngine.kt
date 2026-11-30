package com.contextual.navigation.logic

import android.speech.tts.TextToSpeech
import android.util.Log
import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.WeatherResponse
import kotlin.math.*

data class ContextAlert(
    val type: String, // CLIMATE, SAFETY, TRAFFIC
    val message: String,
    val recommendedSpeed: Double?,
    val action: String? = null
)

class ContextEngine(
    private val dao: NavigationDao,
    private val tts: TextToSpeech? = null
) {
    private val tag = "ContextEngine"
    
    // 3. Telemetria: detectar comportamentos (ex: frenagem brusca já na MainActivity)
    // Aqui processamos o impacto desses comportamentos no risco.

    fun analyzeContext(
        lat: Double, 
        lon: Double, 
        speed: Double, 
        weather: WeatherResponse?,
        riskScore: Double
    ): ContextAlert? {
        
        // 1. Clima adverso (Requisito #1 e #4)
        weather?.let {
            val condition = it.weather.firstOrNull()?.main ?: ""
            val rainVolume = it.rain?.oneHour ?: 0.0
            
            if (condition == "Rain" || rainVolume > 0.5) {
                return ContextAlert(
                    type = "CLIMATE",
                    message = "Chuva forte detectada. Pista escorregadia.",
                    recommendedSpeed = min(speed, 60.0),
                    action = "Sugestão: Abrigo em posto de gasolina próximo."
                )
            }
            
            if (condition == "Fog" || condition == "Mist") {
                return ContextAlert(
                    type = "CLIMATE",
                    message = "Neblina densa. Reduza a velocidade.",
                    recommendedSpeed = 40.0,
                    action = "Mantenha faróis baixos acesos."
                )
            }
        }

        // 2. Segurança Pública (Requisito #3)
        if (riskScore > 0.7) {
            return ContextAlert(
                type = "SAFETY",
                message = "Área com alta incidência de disparos reportados (Fogo Cruzado).",
                recommendedSpeed = speed,
                action = "Mantenha-se em movimento. Não pare neste trecho."
            )
        }

        return null
    }

    fun triggerTTS(message: String) {
        Log.d(tag, "TTS: $message")
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "context_alert")
    }
}
