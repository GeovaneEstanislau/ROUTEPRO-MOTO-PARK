package com.contextual.navigation.motopark.data

import com.contextual.navigation.BuildConfig
import com.contextual.navigation.motopark.domain.CoordinateValidator
import com.contextual.navigation.motopark.domain.ContributionType
import com.contextual.navigation.motopark.domain.ParkingContribution
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

interface RemoteParkingRepository {
    suspend fun submitCommunityParkingPoint(payload: CommunityParkingPointPayload)
}

@Serializable
data class CommunityParkingPointPayload(
    @SerialName("client_point_id") val clientPointId: String,
    @SerialName("device_pseudonym") val devicePseudonym: String,
    val title: String,
    @SerialName("parking_type") val parkingType: String,
    val notes: String?,
    val latitude: Double,
    val longitude: Double,
    val status: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("source_type") val sourceType: String
) {
    companion object {
        const val COMMUNITY_SOURCE = "COMMUNITY"
        const val STATUS_UNDER_REVIEW = "UNDER_REVIEW"
    }
}

object CommunityParkingPayloadMapper {
    fun fromContribution(contribution: ParkingContribution): CommunityParkingPointPayload {
        require(contribution.type == ContributionType.NEW_SUGGESTION) {
            "Somente novas sugestões de estacionamento podem ser sincronizadas por este fluxo."
        }

        val pointId = contribution.parkingPointId
            ?.takeIf(String::isNotBlank)
            ?: throw IllegalArgumentException("A sugestão não possui identificador local.")
        val title = contribution.title
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: throw IllegalArgumentException("A sugestão não possui título.")
        val latitude = contribution.suggestedLatitude
            ?: throw IllegalArgumentException("A sugestão não possui latitude.")
        val longitude = contribution.suggestedLongitude
            ?: throw IllegalArgumentException("A sugestão não possui longitude.")
        require(CoordinateValidator.isWithinBrazilBounds(latitude, longitude)) {
            "As coordenadas da sugestão estão fora dos limites do Brasil."
        }

        val pseudonym = try {
            UUID.fromString(contribution.devicePseudonymId).toString()
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("O pseudônimo local precisa ser um UUID válido.", e)
        }
        val parkingType = contribution.suggestedParkingType
            ?: throw IllegalArgumentException("A sugestão não possui tipo de estacionamento.")
        val notes = buildList {
            contribution.suggestedAddress
                ?.takeIf { it.isNotBlank() && !it.startsWith("Coordenadas (") }
                ?.let { add("Referência: $it") }
            contribution.suggestedOperatingHours
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.let { add("Horário: $it") }
            contribution.suggestedOperatingDays
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.let { add("Dias: $it") }
            contribution.note?.trim()?.takeIf(String::isNotEmpty)?.let(::add)
            contribution.sourceNote?.trim()?.takeIf(String::isNotEmpty)?.let { add("Origem: $it") }
        }.joinToString("\n").ifBlank { null }

        return CommunityParkingPointPayload(
            clientPointId = pointId,
            devicePseudonym = pseudonym,
            title = title,
            parkingType = parkingType.name,
            notes = notes,
            latitude = latitude,
            longitude = longitude,
            status = CommunityParkingPointPayload.STATUS_UNDER_REVIEW,
            createdAt = formatUtcTimestamp(contribution.createdAt),
            sourceType = CommunityParkingPointPayload.COMMUNITY_SOURCE
        )
    }

    private fun formatUtcTimestamp(timestampMillis: Long): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(timestampMillis))
}

class SupabaseParkingRepository(
    private val supabaseUrl: String = BuildConfig.SUPABASE_URL,
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
    private val client: HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json()
        }
    }
) : RemoteParkingRepository, AutoCloseable {

    override suspend fun submitCommunityParkingPoint(payload: CommunityParkingPointPayload) {
        val credentials = SupabaseConfig.requireCredentials(supabaseUrl, anonKey)
        val defaultHeaders = SupabaseConfig.defaultHeaders(credentials)

        val response = client.post(
            "${credentials.url}/rest/v1/community_parking_points?on_conflict=client_point_id"
        ) {
            defaultHeaders.forEach { (name, value) -> header(name, value) }
            header("x-device-pseudonym", payload.devicePseudonym)
            header(
                HttpHeaders.Prefer,
                "resolution=ignore-duplicates,return=representation"
            )
            setBody(payload)
        }

        if (response.status.value !in 200..299) {
            throw IOException("Supabase rejeitou a contribuição (HTTP ${response.status.value}).")
        }
    }

    override fun close() {
        client.close()
    }
}
