package com.contextual.navigation.logic

import android.content.Context
import androidx.lifecycle.LifecycleCoroutineScope
import com.contextual.navigation.voice.VoiceEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class VoiceController(
    private val context: Context,
    private val scope: LifecycleCoroutineScope,
    private val riskEngine: RiskEngine,
    private val customDangerWord: String? = null,
    private val onPanicTriggered: () -> Unit,
    private val onNavigateIntent: (String) -> Unit
) {

    private var isForDestination = false

    private val defaultDangerKeywords = listOf("assalto", "roubo", "sequestro", "socorro", "perigo")

    val voiceEngine = VoiceEngine(context, riskEngine) { command ->
        handleVoiceCommand(command)
    }

    private fun handleVoiceCommand(command: String) {
        val cmd = command.lowercase().trim()
        if (cmd.isEmpty()) return
        
        if (isForDestination) {
            onNavigateIntent(cmd)
            return
        }

        val allDangerKeywords = defaultDangerKeywords.toMutableList()
        customDangerWord?.let { allDangerKeywords.add(it.lowercase()) }

        // Se encontrou palavra de perigo
        if (allDangerKeywords.any { cmd.contains(it) }) {
            onPanicTriggered()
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
