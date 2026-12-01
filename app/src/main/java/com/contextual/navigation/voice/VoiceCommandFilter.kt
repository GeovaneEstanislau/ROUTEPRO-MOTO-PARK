package com.contextual.navigation.voice

import java.text.Normalizer
import java.util.Locale

enum class VoiceIntent {
    NAVIGATION,
    PARKING_MARK,
    ROAD_ALERT,
    EMERGENCY,
    CONTROL
}

data class VoiceCommand(
    val normalizedText: String,
    val intent: VoiceIntent,
    val argument: String? = null
)

sealed interface VoiceCommandEvaluation {
    data class Accepted(val command: VoiceCommand) : VoiceCommandEvaluation
    data class IgnoredNoise(val reason: String) : VoiceCommandEvaluation
}

sealed interface VoiceRecognitionState {
    data object Idle : VoiceRecognitionState
    data object Listening : VoiceRecognitionState
    data class Accepted(val command: VoiceCommand) : VoiceRecognitionState
    data class IgnoredNoise(val reason: String) : VoiceRecognitionState
}

object VoiceCommandFilter {
    const val DEFAULT_MIN_CONFIDENCE = 0.65f

    private val navigationIntents = listOf(
        "ir para",
        "navegar para",
        "rota para",
        "buscar",
        "procurar"
    )
    private val parkingIntents = listOf(
        "marcar vaga",
        "marcar ponto",
        "salvar local",
        "nova vaga"
    )
    private val emergencyIntents = setOf("assalto", "socorro")
    private val roadAlertIntents = setOf("buraco", "blitz", "policia", "acidente")
    private val controlIntents = setOf("cancelar", "parar rota")
    private val singleTokenIntents = emergencyIntents + roadAlertIntents + setOf("cancelar")

    fun evaluate(
        text: String?,
        confidence: Float? = null,
        minimumConfidence: Float = DEFAULT_MIN_CONFIDENCE
    ): VoiceCommandEvaluation {
        if (confidence != null && (!confidence.isFinite() || confidence < minimumConfidence)) {
            return VoiceCommandEvaluation.IgnoredNoise("confidence_below_threshold")
        }

        val normalized = normalize(text.orEmpty())
        val tokens = TOKEN_REGEX.findAll(normalized).map { it.value }.toList()
        if (tokens.isEmpty()) {
            return VoiceCommandEvaluation.IgnoredNoise("empty_transcription")
        }

        if (tokens.size < 2 && normalized !in singleTokenIntents) {
            return VoiceCommandEvaluation.IgnoredNoise("too_few_tokens")
        }

        val navigation = navigationIntents.firstOrNull { normalized.containsPhrase(it) }
        if (navigation != null) {
            val argument = normalized.substringAfter(navigation).trim()
            return if (argument.isNotEmpty()) {
                VoiceCommandEvaluation.Accepted(
                    VoiceCommand(normalized, VoiceIntent.NAVIGATION, argument)
                )
            } else {
                VoiceCommandEvaluation.IgnoredNoise("navigation_destination_missing")
            }
        }

        parkingIntents.firstOrNull { normalized.containsPhrase(it) }?.let {
            return VoiceCommandEvaluation.Accepted(
                VoiceCommand(normalized, VoiceIntent.PARKING_MARK, it)
            )
        }

        if (normalized.hasAnyIntent(emergencyIntents)) {
            return VoiceCommandEvaluation.Accepted(
                VoiceCommand(normalized, VoiceIntent.EMERGENCY)
            )
        }

        if (normalized.hasAnyIntent(roadAlertIntents)) {
            return VoiceCommandEvaluation.Accepted(
                VoiceCommand(normalized, VoiceIntent.ROAD_ALERT)
            )
        }

        if (normalized == "cancelar" || normalized.containsPhrase("parar rota")) {
            return VoiceCommandEvaluation.Accepted(
                VoiceCommand(normalized, VoiceIntent.CONTROL)
            )
        }

        return VoiceCommandEvaluation.IgnoredNoise("no_allowed_intent")
    }

    fun normalize(text: String): String {
        val withoutAccents = Normalizer.normalize(text.lowercase(Locale("pt", "BR")), Normalizer.Form.NFD)
            .replace(ACCENT_MARKS_REGEX, "")
        return withoutAccents
            .replace(NON_ALPHANUMERIC_REGEX, " ")
            .trim()
            .replace(MULTIPLE_SPACES_REGEX, " ")
    }

    private fun String.containsPhrase(phrase: String): Boolean =
        " $this ".contains(" $phrase ")

    private fun String.hasAnyIntent(intents: Set<String>): Boolean =
        intents.any { containsPhrase(it) }

    private val TOKEN_REGEX = Regex("[a-z0-9]+")
    private val ACCENT_MARKS_REGEX = Regex("\\p{Mn}+")
    private val NON_ALPHANUMERIC_REGEX = Regex("[^a-z0-9]+")
    private val MULTIPLE_SPACES_REGEX = Regex("\\s+")
}
