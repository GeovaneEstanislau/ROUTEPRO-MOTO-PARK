package com.contextual.navigation.logic

import android.util.Log
import com.contextual.navigation.data.NavigationDao
import com.contextual.navigation.data.ExternalRiskEntity
import com.contextual.navigation.data.UrbanEventEntity
import com.contextual.navigation.ai.NavigationAI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * ORVIO INTELLIGENT ROUTING SYSTEM
 * Fetches multiple routes and selects the safest/fastest path.
 */
class AdaptiveRoutingEngine(
    private val dao: NavigationDao,
    private val riskEngine: RiskEngine,
    private val navigationAI: NavigationAI
) {

    companion object {
        private const val CONNECT_TIMEOUT = 5000  // 5 segundos
        private const val READ_TIMEOUT = 15000    // 15 segundos
    }

    data class SmartRoute(
        val segments: List<RouteSegment>,
        val riskScore: Float,
        val riskLevel: RiskEngine.RiskLevel,
        val explanation: String,
        val durationSeconds: Double,
        val distanceMeters: Double,
        val aiSafetyScore: Double = 0.0
    )

    /**
     * Computes the best route among alternatives based on Risk (50%), Traffic (30%), and Distance (20%).
     */
    suspend fun computeBestSmartRoute(
        start: GeoPoint,
        end: GeoPoint,
        externalEvents: List<ExternalRiskEntity>,
        localEvents: List<UrbanEventEntity>
    ): SmartRoute? = withContext(Dispatchers.IO) {
        val urlString = "https://router.project-osrm.org/route/v1/driving/${start.longitude},${start.latitude};${end.longitude},${end.latitude}?overview=full&geometries=geojson&alternatives=true"
        
        try {
            val connection = URL(urlString).openConnection() as HttpURLConnection
            connection.setRequestProperty("User-Agent", "OrvioMapsApp")
            connection.connectTimeout = CONNECT_TIMEOUT
            connection.readTimeout = READ_TIMEOUT
            
            if (connection.responseCode == 200) {
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()
                
                val routesJson = JSONObject(response).getJSONArray("routes")
                val candidateRoutes = mutableListOf<SmartRoute>()

                for (i in 0 until routesJson.length()) {
                    try {
                        val routeJson = routesJson.getJSONObject(i)
                        val coords = routeJson.getJSONObject("geometry").getJSONArray("coordinates")
                        val duration = routeJson.getDouble("duration")
                        val distance = routeJson.getDouble("distance")
                        
                        val segments = mutableListOf<RouteSegment>()
                        var totalRisk = 0.0
                        
                        // Limitar processamento de coordenadas para evitar UI freeze
                        val step = if (coords.length() > 500) (coords.length() / 100) else 1
                        
                        for (j in 0 until coords.length() - 1 step step) {
                            val p1 = coords.getJSONArray(j)
                            val p2 = coords.getJSONArray(j + 1)
                            val segment = RouteSegment(
                                startLat = p1.getDouble(1), startLng = p1.getDouble(0),
                                endLat = p2.getDouble(1), endLng = p2.getDouble(0)
                            )
                            
                            val riskRes = riskEngine.calculateRisk(segment.startLat, segment.startLng, externalEvents, localEvents)
                            segment.riskScore = riskRes.score.toDouble()
                            segment.alert = if (riskRes.level != RiskEngine.RiskLevel.LOW) riskRes.explanation else null
                            
                            totalRisk += segment.riskScore
                            segments.add(segment)
                        }

                        val avgRisk = (totalRisk / segments.size).toFloat()
                        val riskLevel = when {
                            avgRisk < 0.25f -> RiskEngine.RiskLevel.LOW
                            avgRisk < 0.50f -> RiskEngine.RiskLevel.MODERATE
                            avgRisk < 0.75f -> RiskEngine.RiskLevel.HIGH
                            else -> RiskEngine.RiskLevel.CRITICAL
                        }

                        // Nova Avaliação AI baseada no contexto do trajeto
                        val aiScore = navigationAI.evaluateSafetyPath("Rota $i", "Média de risco: $avgRisk")

                        candidateRoutes.add(SmartRoute(
                            segments = segments,
                            riskScore = avgRisk,
                            riskLevel = riskLevel,
                            explanation = getExplanation(riskLevel, i == 0),
                            durationSeconds = duration,
                            distanceMeters = distance,
                            aiSafetyScore = aiScore
                        ))
                    } catch (e: Exception) {
                        Log.e("ORVIO_ROUTING", "Error processing route $i", e)
                        continue
                    }
                }

                if (candidateRoutes.isEmpty()) return@withContext null

                // Balanceamento: 50% Segurança (40% Histórico + 10% AI), 30% Tempo, 20% Distância
                val baseDuration = candidateRoutes[0].durationSeconds
                val baseDistance = candidateRoutes[0].distanceMeters

                return@withContext candidateRoutes.minByOrNull { route ->
                    val riskFactor = (route.riskScore * 0.4) + (route.aiSafetyScore * 0.1)
                    val timeFactor = (route.durationSeconds / baseDuration) * 0.3
                    val distFactor = (route.distanceMeters / baseDistance) * 0.2
                    riskFactor + timeFactor + distFactor
                }
            }
        } catch (e: Exception) {
            Log.e("ORVIO_ROUTING", "Error computing smart route", e)
        }
        return@withContext null
    }

    private fun getExplanation(level: RiskEngine.RiskLevel, isFastest: Boolean): String {
        return when (level) {
            RiskEngine.RiskLevel.LOW -> if (isFastest) "Rota mais rápida e segura confirmada." else "Rota segura selecionada."
            RiskEngine.RiskLevel.MODERATE -> "Desvio leve aplicado devido a atividade moderada."
            RiskEngine.RiskLevel.HIGH -> "Desvio aplicado por segurança (área de alto risco evitada)."
            RiskEngine.RiskLevel.CRITICAL -> "Rota de emergência: evitando zonas críticas."
        }
    }

    suspend fun searchLocationSuggestions(query: String, proximity: GeoPoint? = null): List<LocationSuggestion> = withContext(Dispatchers.IO) {
        emptyList()
    }
}
