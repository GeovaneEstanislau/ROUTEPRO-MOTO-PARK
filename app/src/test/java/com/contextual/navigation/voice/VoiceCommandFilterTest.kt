package com.contextual.navigation.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandFilterTest {

    @Test
    fun truncatedAmbientPhraseIsIgnored() {
        val result = VoiceCommandFilter.evaluate("ento forçado do RoutePro.")

        assertTrue(result is VoiceCommandEvaluation.IgnoredNoise)
    }

    @Test
    fun lowConfidenceTranscriptionIsIgnored() {
        val result = VoiceCommandFilter.evaluate(
            text = "ir para Praça Sete",
            confidence = 0.64f
        )

        assertTrue(result is VoiceCommandEvaluation.IgnoredNoise)
        assertEquals(
            "confidence_below_threshold",
            (result as VoiceCommandEvaluation.IgnoredNoise).reason
        )
    }

    @Test
    fun destinationCommandReturnsOnlyTheDestination() {
        val result = VoiceCommandFilter.evaluate("Navegar para Praça Sete", confidence = 0.9f)

        assertTrue(result is VoiceCommandEvaluation.Accepted)
        val command = (result as VoiceCommandEvaluation.Accepted).command
        assertEquals(VoiceIntent.NAVIGATION, command.intent)
        assertEquals("praca sete", command.argument)
    }

    @Test
    fun emergencyCommandIsAcceptedWithPortugueseAccentsNormalized() {
        val result = VoiceCommandFilter.evaluate("Preciso de socorro", confidence = 0.9f)

        assertTrue(result is VoiceCommandEvaluation.Accepted)
        assertEquals(
            VoiceIntent.EMERGENCY,
            (result as VoiceCommandEvaluation.Accepted).command.intent
        )
    }
}
