package com.contextual.navigation

import com.contextual.navigation.data.*
import com.contextual.navigation.logic.RiskEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskEngineTest {

    private val dummyDao = object : NavigationDao {
        override fun getAllRoutes(): List<RouteEntity> = emptyList()
        override fun getRouteByName(name: String): RouteEntity? = null
        override fun saveRoute(route: RouteEntity) {}
        override fun incrementFrequency(id: Int, now: Long) {}
        override fun findHotspotsNearby(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double): List<SafetyIncidentEntity> = emptyList()
        override fun clearExpiredHotspots(now: Long) {}
        override fun saveHotspot(hotspot: SafetyIncidentEntity) {}
        override fun getUrbanEventsNearby(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double): List<UrbanEventEntity> = emptyList()
        override fun insertUrbanEvent(event: UrbanEventEntity) {}
        override fun getActiveExternalEvents(now: Long): List<ExternalRiskEntity> = emptyList()
        override fun saveExternalEvents(events: List<ExternalRiskEntity>) {}
        override fun clearExpiredExternalEvents(now: Long) {}
        override fun getTrustedContacts(): List<TrustedContactEntity> = emptyList()
        override fun saveTrustedContact(contact: TrustedContactEntity) {}
        override fun getUserProfile(): UserProfileEntity? = null
        override fun saveUserProfile(profile: UserProfileEntity) {}
    }

    @Test
    fun `calculateRisk should return higher risk for close high severity events`() {
        val riskEngine = RiskEngine(dummyDao)
        val events = listOf(
            ExternalRiskEntity(
                id = "1",
                latitude = -23.5505,
                longitude = -46.6333,
                severity = "critical",
                description = "Roubo",
                type = "Crime",
                source = "SSP",
                expiresAt = System.currentTimeMillis() + 3600000
            )
        )

        // Point very close to the event
        val highRiskResult = riskEngine.calculateRisk(-23.5506, -46.6334, externalEvents = events)
        
        // Point far from the event
        val lowRiskResult = riskEngine.calculateRisk(-23.6000, -46.7000, externalEvents = events)

        assertTrue("Risk should be significant near event", highRiskResult.score > 0.3f)
        assertEquals("Risk should be low far from event", RiskEngine.RiskLevel.LOW, lowRiskResult.level)
    }

    @Test
    fun `RiskLevel should be CRITICAL for high scores`() {
        val riskEngine = RiskEngine(dummyDao)
        
        val events = listOf(
            ExternalRiskEntity(
                id = "1",
                latitude = -23.5505,
                longitude = -46.6333,
                severity = "critical",
                description = "Danger",
                type = "Crime",
                source = "SSP",
                expiresAt = System.currentTimeMillis() + 3600000
            )
        )
        
        val localEvents = listOf(
            UrbanEventEntity(
                latitude = -23.5505,
                longitude = -46.6333,
                eventType = "danger",
                attentionLevel = 3,
                confidence = 1.0f,
                timestamp = System.currentTimeMillis()
            )
        )
        
        // Final score calculation: (baseRisk * 0.4) + (eventDensityRisk * 0.3) + (anomalyRisk * 0.2)
        // With critical external (1.0) and high attention local (1.0) and high anomaly (1.0)
        // Score = 0.4 + 0.3 + 0.2 = 0.9 (> 0.75 for CRITICAL)
        val result = riskEngine.calculateRisk(
            -23.5505, -46.6333, 
            externalEvents = events, 
            localEvents = localEvents,
            telemetryAnomaly = 1.0f
        )
        
        assertEquals(RiskEngine.RiskLevel.CRITICAL, result.level)
    }
}
