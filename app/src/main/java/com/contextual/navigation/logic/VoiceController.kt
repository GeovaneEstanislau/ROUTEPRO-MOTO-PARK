package com.contextual.navigation.logic

import android.content.Context
import android.util.Log
import androidx.lifecycle.LifecycleCoroutineScope
import com.contextual.navigation.voice.VoiceEngine
import com.contextual.navigation.voice.VoiceCommand
import com.contextual.navigation.voice.VoiceIntent

class VoiceController(
    private val context: Context,
    private val scope: LifecycleCoroutineScope,
    private val riskEngine: RiskEngine,
    private val customDangerWord: String? = null,
    private val onPanicTriggered: () -> Unit,
    private val onNavigateIntent: (String) -> Unit,
    private val onCriticalFeedback: ((String, () -> Unit) -> Unit)? = null,
    private val onCancelRoute: () -> Unit = {},
    private val onParkingMarkRequested: () -> Unit = {}
) {

    private var isForDestination = false
    private val tag = "VoiceController"

    val voiceEngine = VoiceEngine(
        context = context,
        riskEngine = riskEngine,
        onCommandProcessed = ::handleVoiceCommand
    )

    private fun handleVoiceCommand(command: VoiceCommand) {
        when (command.intent) {
            VoiceIntent.NAVIGATION -> {
                if (isForDestination && !command.argument.isNullOrBlank()) {
                    onNavigateIntent(command.argument)
                } else {
                    Log.d(tag, "Comando de navegação ignorado fora do modo de destino")
                }
            }
            VoiceIntent.EMERGENCY -> {
                val message = if (command.normalizedText.contains("assalto")) {
                    "Alerta de assalto reconhecido. Acionando o alerta de emergência."
                } else {
                    "Pedido de socorro reconhecido. Acionando o alerta de emergência."
                }
                giveCriticalFeedback(message, onPanicTriggered)
            }
            VoiceIntent.PARKING_MARK -> {
                giveCriticalFeedback(
                    "Comando para marcar uma vaga reconhecido. Confirme o local no Moto Park.",
                    onParkingMarkRequested
                )
            }
            VoiceIntent.CONTROL -> onCancelRoute()
            VoiceIntent.ROAD_ALERT -> Unit
        }
    }

    private fun giveCriticalFeedback(message: String, action: () -> Unit) {
        val feedback = onCriticalFeedback
        if (feedback != null) {
            feedback(message, action)
        } else {
            voiceEngine.speakThen(message, action)
        }
    }

    fun start(forDestination: Boolean = false) {
        isForDestination = forDestination
        voiceEngine.startListening()
    }

    fun stop() {
        voiceEngine.stopListening()
    }

    fun shutdown() {
        voiceEngine.shutdown()
    }
}
