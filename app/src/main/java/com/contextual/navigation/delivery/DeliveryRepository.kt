package com.contextual.navigation.delivery

import com.contextual.navigation.motopark.data.DeliveryDao
import com.contextual.navigation.motopark.data.ParkingRepository
import com.contextual.navigation.motopark.data.toDomain
import com.contextual.navigation.motopark.data.toEntity
import com.contextual.navigation.motopark.domain.CoordinateValidator
import com.contextual.navigation.motopark.domain.GeoDistanceCalculator
import com.contextual.navigation.motopark.domain.MotorcycleParkingPoint
import com.contextual.navigation.motopark.domain.ParkingPointWithDistance
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Room-backed delivery queue manager supporting structured delivery stops,
 * completion tracking, and automatic advancement to the next pending stop.
 */
class DeliveryRepository(private val dao: DeliveryDao) {

    fun observeDeliveries(): Flow<List<DeliveryStop>> =
        dao.observeDeliveries().map { list -> list.map { it.toDomain() } }

    suspend fun getAllDeliveries(): List<DeliveryStop> = withContext(Dispatchers.IO) {
        dao.getAllDeliveries().map { it.toDomain() }
    }

    suspend fun addDelivery(
        recipientName: String,
        streetAddress: String,
        complement: String?,
        neighborhood: String,
        city: String,
        stateCode: String,
        postalCode: String?,
        latitude: Double?,
        longitude: Double?,
        notes: String?
    ): Result<DeliveryStop> = withContext(Dispatchers.IO) {
        if (recipientName.isBlank() || streetAddress.isBlank() || city.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Destinatário, endereço e cidade são obrigatórios.")
            )
        }
        val current = dao.getAllDeliveries()
        val nextOrder = (current.maxOfOrNull { it.sequenceOrder } ?: 0) + 1
        val hasActive = current.any { it.status == DeliveryStatus.ACTIVE.name }

        val validLat = latitude?.takeIf { CoordinateValidator.isValidWgs84(it, longitude) }
        val validLon = longitude?.takeIf { CoordinateValidator.isValidWgs84(latitude, it) }

        val stop = DeliveryStop(
            id = "del_${UUID.randomUUID()}",
            recipientName = recipientName.trim(),
            streetAddress = streetAddress.trim(),
            complement = complement?.trim()?.takeIf { it.isNotEmpty() },
            neighborhood = neighborhood.trim(),
            city = city.trim(),
            stateCode = stateCode.trim().ifBlank { "MG" },
            postalCode = postalCode?.trim()?.takeIf { it.isNotEmpty() },
            latitude = validLat,
            longitude = validLon,
            sequenceOrder = nextOrder,
            status = if (hasActive) DeliveryStatus.PENDING else DeliveryStatus.ACTIVE,
            notes = notes?.trim()?.takeIf { it.isNotEmpty() }
        )
        dao.upsertDelivery(stop.toEntity())
        Result.success(stop)
    }

    /**
     * Marks the given delivery completed and activates the next pending delivery automatically.
     */
    suspend fun completeAndAdvance(deliveryId: String): DeliveryStop? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        dao.updateDeliveryStatus(deliveryId, DeliveryStatus.COMPLETED.name, now)

        val remaining = dao.getAllDeliveries().map { it.toDomain() }
        val existingActive = remaining.firstOrNull { it.status == DeliveryStatus.ACTIVE }
        if (existingActive != null) {
            return@withContext existingActive
        }
        val nextPending = remaining.firstOrNull { it.status == DeliveryStatus.PENDING }
        if (nextPending != null) {
            dao.updateDeliveryStatus(nextPending.id, DeliveryStatus.ACTIVE.name, null)
            return@withContext nextPending.copy(status = DeliveryStatus.ACTIVE)
        }
        null
    }

    suspend fun activateDelivery(deliveryId: String) = withContext(Dispatchers.IO) {
        val all = dao.getAllDeliveries()
        all.filter { it.status == DeliveryStatus.ACTIVE.name && it.id != deliveryId }.forEach {
            dao.updateDeliveryStatus(it.id, DeliveryStatus.PENDING.name, null)
        }
        dao.updateDeliveryStatus(deliveryId, DeliveryStatus.ACTIVE.name, null)
    }

    suspend fun removeDelivery(deliveryId: String) = withContext(Dispatchers.IO) {
        dao.deleteDeliveryById(deliveryId)
        val remaining = dao.getAllDeliveries()
        if (remaining.none { it.status == DeliveryStatus.ACTIVE.name }) {
            remaining.firstOrNull { it.status == DeliveryStatus.PENDING.name }?.let { next ->
                dao.updateDeliveryStatus(next.id, DeliveryStatus.ACTIVE.name, null)
            }
        }
    }
}

/**
 * Modular bridge preparing Moto Park integration with RoutePro's delivery workflow
 * without altering existing delivery ordering or routing algorithms automatically.
 */
class DeliveryParkingBridge(
    private val parkingRepository: ParkingRepository
) {

    suspend fun findParkingNearDelivery(
        delivery: DeliveryStop,
        radiusMeters: Double = 800.0,
        limit: Int = 5
    ): List<ParkingPointWithDistance> {
        val lat = delivery.latitude
        val lon = delivery.longitude
        if (CoordinateValidator.isValidWgs84(lat, lon)) {
            return parkingRepository.findNearestActiveParkingPoints(
                latitude = lat!!,
                longitude = lon!!,
                radiusMeters = radiusMeters,
                limit = limit
            )
        }
        return findParkingMatchingAddressText(
            neighborhood = delivery.neighborhood,
            city = delivery.city,
            street = delivery.streetAddress,
            limit = limit
        )
    }

    suspend fun findParkingNearAddress(
        latitude: Double?,
        longitude: Double?,
        addressQuery: String?,
        city: String?,
        radiusMeters: Double = 800.0,
        limit: Int = 5
    ): List<ParkingPointWithDistance> {
        if (CoordinateValidator.isValidWgs84(latitude, longitude)) {
            return parkingRepository.findNearestActiveParkingPoints(
                latitude = latitude!!,
                longitude = longitude!!,
                radiusMeters = radiusMeters,
                limit = limit
            )
        }
        return findParkingMatchingAddressText(
            neighborhood = null,
            city = city,
            street = addressQuery,
            limit = limit
        )
    }

    suspend fun findParkingNearDeliveryGroup(
        deliveries: List<DeliveryStop>,
        radiusMeters: Double = 600.0,
        limitPerStop: Int = 3
    ): Map<String, List<ParkingPointWithDistance>> {
        val results = mutableMapOf<String, List<ParkingPointWithDistance>>()
        deliveries.forEach { stop ->
            results[stop.id] = findParkingNearDelivery(stop, radiusMeters, limitPerStop)
        }
        return results
    }

    suspend fun findParkingAlongWaypoints(
        waypoints: List<Pair<Double, Double>>,
        corridorMeters: Double = 350.0,
        limit: Int = 15
    ): List<ParkingPointWithDistance> {
        val validWaypoints = waypoints.filter { (lat, lon) -> CoordinateValidator.isValidWgs84(lat, lon) }
        if (validWaypoints.isEmpty()) return emptyList()

        val allActive = parkingRepository.getAllParkingPoints()
            .filter { it.isActive && it.verificationStatus != ParkingVerificationStatus.DISABLED }

        return allActive.mapNotNull { point ->
            val minDistance = validWaypoints.minOfOrNull { (wLat, wLon) ->
                GeoDistanceCalculator.distanceMeters(wLat, wLon, point.latitude, point.longitude)
                    ?: Double.MAX_VALUE
            } ?: Double.MAX_VALUE
            if (minDistance <= corridorMeters) {
                ParkingPointWithDistance(point = point, distanceMeters = minDistance)
            } else {
                null
            }
        }.sortedBy { it.distanceMeters ?: Double.MAX_VALUE }
            .take(limit)
    }

    private suspend fun findParkingMatchingAddressText(
        neighborhood: String?,
        city: String?,
        street: String?,
        limit: Int
    ): List<ParkingPointWithDistance> {
        val allActive = parkingRepository.getAllParkingPoints()
            .filter { it.isActive && it.verificationStatus != ParkingVerificationStatus.DISABLED }

        val scored: List<Pair<MotorcycleParkingPoint, Int>> = allActive.mapNotNull { point ->
            var score = 0
            if (!city.isNullOrBlank() && point.city.equals(city.trim(), ignoreCase = true)) {
                score += 1
            }
            if (!neighborhood.isNullOrBlank() &&
                point.neighborhood?.contains(neighborhood.trim(), ignoreCase = true) == true
            ) {
                score += 3
            }
            if (!street.isNullOrBlank()) {
                val streetTokens = street.split(" ").filter { it.length >= 4 }
                if (streetTokens.any { tok -> point.address.contains(tok, ignoreCase = true) }) {
                    score += 4
                }
            }
            if (score >= 3) point to score else null
        }.sortedByDescending { it.second }

        return scored.take(limit).map { ParkingPointWithDistance(point = it.first, distanceMeters = null) }
    }
}
