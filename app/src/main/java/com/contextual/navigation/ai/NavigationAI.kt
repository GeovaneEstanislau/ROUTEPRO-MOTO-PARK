package com.contextual.navigation.ai

import android.content.Context
import android.util.Log
import com.google.ai.client.generativeai.GenerativeModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Interface de Inteligência Artificial para Navegação.
 * Otimizada: Removeu SmolLM local (MediaPipe) para poupar memória e bateria.
 * Utiliza heurística para intenções simples e Gemini para alertas complexos.
 */
class NavigationAI(private val context: Context, apiKey: String? = null) {

    private val tag = "NavigationAI"

    private val generativeModel = apiKey?.let {
        GenerativeModel(modelName = "gemini-1.5-flash", apiKey = it)
    }

    /**
     * Inicialização rápida sem carregamento de modelos pesados.
     */
    suspend fun initialize(): Boolean = withContext(Dispatchers.IO) {
        Log.d(tag, "NavigationAI inicializada em modo Light (Sem LLM Local).")
        return@withContext true
    }

    /**
     * Interpreta a intenção de navegação do usuário usando heurística simples.
     */
    suspend fun interpretNavigationIntent(command: String): String? = withContext(Dispatchers.IO) {
        val cmd = command.lowercase().trim()
        val triggers = listOf("ir para", "navegar para", "levar para", "onde fica", "quero ir", "va para")
        
        for (trigger in triggers) {
            if (cmd.contains(trigger)) {
                val destination = cmd.substringAfter(trigger).trim()
                if (destination.isNotEmpty()) return@withContext destination
            }
        }
        
        // Se não encontrar gatilho mas a frase for curta e parecer um local
        if (cmd.split(" ").size <= 4 && !cmd.contains("ajuda") && !cmd.contains("ola")) {
            return@withContext command.trim()
        }
        
        return@withContext null
    }

    /**
     * Sugestões de locais baseadas em input (Simplificado sem LLM).
     */
    suspend fun generateSuggestions(input: String, lat: Double? = null, lng: Double? = null): List<String> = withContext(Dispatchers.IO) {
        // Agora as sugestões virão preferencialmente do Geocoder (AddressResolver)
        // Esta função pode retornar sugestões contextuais fixas ou de histórico no futuro.
        return@withContext emptyList()
    }

    /**
     * Gera sugestão de anúncio contextual.
     */
    suspend fun generateContextualAd(isSafe: Boolean, category: String): String? = withContext(Dispatchers.IO) {
        if (!isSafe) return@withContext null
        
        return@withContext when(category.lowercase()) {
            "café", "cafe" -> "Que tal uma pausa? Há um Café logo à frente."
            "posto", "gasolina" -> "Combustível baixo? Posto de serviços a 500m."
            "comida", "restaurante" -> "Hora do almoço? Restaurantes bem avaliados por perto."
            else -> "Confira parceiros locais na sua rota."
        }
    }

    /**
     * Alerta de segurança usando Gemini Cloud ou frase fixa de fallback.
     */
    suspend fun generateSafetyAlert(level: Int, contextInfo: String): String = withContext(Dispatchers.IO) {
        val fallback = when(level) {
            in 8..10 -> "Atenção Crítica: $contextInfo. Reduza a velocidade imediatamente."
            in 5..7 -> "Alerta de Segurança: $contextInfo detectado à frente."
            else -> "Observe a via: $contextInfo na região."
        }

        generativeModel?.let {
            try {
                val prompt = "Responda em PORTUGUÊS de forma curta (máx 10 palavras): Como assistente de GPS, gere um alerta para risco nível $level em $contextInfo."
                return@withContext it.generateContent(prompt).text?.trim() ?: fallback
            } catch (e: Exception) {
                Log.e(tag, "Erro Gemini: ${e.message}")
            }
        }

        return@withContext fallback
    }

    /**
     * Avaliação de risco simplificada.
     */
    suspend fun evaluateSafetyPath(segmentInfo: String, riskHistory: String): Double = withContext(Dispatchers.IO) {
        // Lógica heurística baseada em palavras-chave no histórico e info
        var score = 0.0
        val dangers = listOf("assalto", "roubo", "tiroteio", "alarme", "perigo", "incidente", "animal")
        
        val combined = (segmentInfo + " " + riskHistory).lowercase()
        dangers.forEach { danger ->
            if (combined.contains(danger)) score += 0.25
        }
        
        return@withContext score.coerceIn(0.0, 1.0)
    }

    fun shutdown() {
        Log.d(tag, "NavigationAI finalizada.")
    }
}
