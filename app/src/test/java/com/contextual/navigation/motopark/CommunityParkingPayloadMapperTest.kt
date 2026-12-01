package com.contextual.navigation.motopark

import com.contextual.navigation.motopark.data.CommunityParkingPayloadMapper
import com.contextual.navigation.motopark.domain.ContributionStatus
import com.contextual.navigation.motopark.domain.ContributionType
import com.contextual.navigation.motopark.domain.ParkingContribution
import com.contextual.navigation.motopark.domain.ParkingType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityParkingPayloadMapperTest {

    @Test
    fun mapsLocalContributionToIdempotentCommunityPayloadInUtc() {
        val payload = CommunityParkingPayloadMapper.fromContribution(
            contribution(
                title = "  Vaga Savassi ",
                address = "Rua Pernambuco, 1000",
                note = "Acesso pela lateral",
                sourceNote = "Contribuição comunitária"
            )
        )

        assertEquals("community-point-1", payload.clientPointId)
        assertEquals("d2719b2a-0c1a-4e50-8cb8-8de0c601a730", payload.devicePseudonym)
        assertEquals("Vaga Savassi", payload.title)
        assertEquals(ParkingType.DEDICATED_MOTOFRETE.name, payload.parkingType)
        assertEquals(-19.938, payload.latitude, 0.000001)
        assertEquals(-43.934, payload.longitude, 0.000001)
        assertEquals("1970-01-01T00:16:40.000Z", payload.createdAt)
        assertEquals("COMMUNITY", payload.sourceType)
        assertEquals("UNDER_REVIEW", payload.status)
        assertEquals(
            "Referência: Rua Pernambuco, 1000\nAcesso pela lateral\nOrigem: Contribuição comunitária",
            payload.notes
        )
    }

    @Test
    fun rejectsCoordinatesOutsideBrazil() {
        val invalid = contribution(latitude = 10.0)

        assertThrows(IllegalArgumentException::class.java) {
            CommunityParkingPayloadMapper.fromContribution(invalid)
        }
    }

    @Test
    fun rejectsNonUuidDevicePseudonym() {
        val invalid = contribution(devicePseudonymId = "local_device_1")

        assertThrows(IllegalArgumentException::class.java) {
            CommunityParkingPayloadMapper.fromContribution(invalid)
        }
    }

    @Test
    fun preservesOperatingScheduleInRemoteNotes() {
        val payload = CommunityParkingPayloadMapper.fromContribution(
            contribution().copy(
                suggestedOperatingHours = "08:00 às 18:00",
                suggestedOperatingDays = "Segunda a sexta"
            )
        )

        assertTrue(payload.notes.orEmpty().contains("Horário: 08:00 às 18:00"))
        assertTrue(payload.notes.orEmpty().contains("Dias: Segunda a sexta"))
    }

    @Test
    fun serializesRequiredSupabaseFields() {
        val json = Json.encodeToString(
            CommunityParkingPayloadMapper.fromContribution(contribution())
        )

        listOf(
            "\"client_point_id\"",
            "\"device_pseudonym\"",
            "\"title\"",
            "\"parking_type\"",
            "\"latitude\"",
            "\"longitude\"",
            "\"status\":\"UNDER_REVIEW\"",
            "\"source_type\":\"COMMUNITY\""
        ).forEach { expectedField ->
            assertTrue("Missing $expectedField in payload: $json", json.contains(expectedField))
        }
    }

    private fun contribution(
        title: String = "Vaga Savassi",
        address: String? = "Rua Pernambuco, 1000",
        note: String? = "Acesso pela lateral",
        sourceNote: String? = "Contribuição comunitária",
        latitude: Double = -19.938,
        longitude: Double = -43.934,
        devicePseudonymId: String = "d2719b2a-0c1a-4e50-8cb8-8de0c601a730"
    ) = ParkingContribution(
        id = "contribution-1",
        parkingPointId = "community-point-1",
        type = ContributionType.NEW_SUGGESTION,
        status = ContributionStatus.PENDING_SYNC,
        title = title,
        note = note,
        suggestedLatitude = latitude,
        suggestedLongitude = longitude,
        suggestedAddress = address,
        suggestedParkingType = ParkingType.DEDICATED_MOTOFRETE,
        sourceNote = sourceNote,
        devicePseudonymId = devicePseudonymId,
        createdAt = 1_000_000L,
        updatedAt = 1_000_000L
    )
}
