package com.contextual.navigation.motopark.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure domain coordinate validation helpers.
 */
object CoordinateValidator {

    fun isValidWgs84(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null) return false
        if (!latitude.isFinite() || !longitude.isFinite()) return false
        if (latitude < -90.0 || latitude > 90.0) return false
        if (longitude < -180.0 || longitude > 180.0) return false
        // Null Island (0.0, 0.0) is an invalid motorcycle parking coordinate in Brazil/urban datasets
        if (latitude == 0.0 && longitude == 0.0) return false
        return true
    }

    fun isWithinBrazilBounds(latitude: Double, longitude: Double): Boolean {
        return isValidWgs84(latitude, longitude) &&
            latitude in -34.5..5.5 &&
            longitude in -74.5..-34.0
    }
}

/**
 * Haversine geodesic distance calculator in meters.
 */
object GeoDistanceCalculator {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun distanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double? {
        if (!CoordinateValidator.isValidWgs84(lat1, lon1) ||
            !CoordinateValidator.isValidWgs84(lat2, lon2)
        ) {
            return null
        }

        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2.0).pow(2.0) +
            cos(rLat1) * cos(rLat2) * sin(dLon / 2.0).pow(2.0)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return EARTH_RADIUS_METERS * c
    }

    fun formatDistance(distanceMeters: Double?): String? {
        if (distanceMeters == null || !distanceMeters.isFinite() || distanceMeters < 0.0) return null
        return if (distanceMeters < 1000.0) {
            "${distanceMeters.toInt()} m"
        } else {
            String.format(java.util.Locale("pt", "BR"), "%.1f km", distanceMeters / 1000.0)
        }
    }
}

/**
 * Domain rules governing filtering and distance sorting across map and list views.
 */
object ParkingFilterEngine {

    fun applyFilters(
        points: List<MotorcycleParkingPoint>,
        filter: ParkingFilterState,
        referenceLat: Double?,
        referenceLon: Double?
    ): List<ParkingPointWithDistance> {
        val hasValidRef = CoordinateValidator.isValidWgs84(referenceLat, referenceLon)
        val query = filter.searchQuery.trim()

        val filtered = points.filter { point ->
            if (!CoordinateValidator.isValidWgs84(point.latitude, point.longitude)) {
                return@filter false
            }

            // Disabled points are hidden by default unless explicitly requested or browsing ALL
            val isDisabled = !point.isActive || point.verificationStatus == ParkingVerificationStatus.DISABLED
            if (isDisabled && !filter.includeDisabled && filter.quickFilter != QuickParkingFilter.ALL) {
                return@filter false
            }

            val matchesQuickFilter = when (filter.quickFilter) {
                QuickParkingFilter.ALL -> true
                QuickParkingFilter.OFFICIAL -> point.sourceType == ParkingSourceType.OFFICIAL
                QuickParkingFilter.COMMUNITY -> point.sourceType == ParkingSourceType.COMMUNITY
                QuickParkingFilter.CONFIRMED ->
                    point.verificationStatus == ParkingVerificationStatus.COMMUNITY_CONFIRMED ||
                        point.fieldVerificationState == FieldVerificationState.LOCALLY_CONFIRMED
                QuickParkingFilter.UNVERIFIED ->
                    point.verificationStatus == ParkingVerificationStatus.UNVERIFIED
                QuickParkingFilter.UNDER_REVIEW ->
                    point.verificationStatus == ParkingVerificationStatus.UNDER_REVIEW
                QuickParkingFilter.ACTIVE_ONLY ->
                    point.isActive && point.verificationStatus != ParkingVerificationStatus.DISABLED
            }
            if (!matchesQuickFilter) return@filter false

            if (filter.parkingType != null && point.parkingType != filter.parkingType) {
                return@filter false
            }

            if (filter.onlyWithOperatingHours && point.operatingHours.isNullOrBlank()) {
                return@filter false
            }

            if (filter.onlyWithKnownCapacity && (point.capacity == null || point.capacity <= 0)) {
                return@filter false
            }

            if (query.isNotEmpty()) {
                val searchable = listOfNotNull(
                    point.name,
                    point.address,
                    point.neighborhood,
                    point.city,
                    point.referenceLocation,
                    point.sourceName
                ).joinToString(" ")
                if (!searchable.contains(query, ignoreCase = true)) {
                    return@filter false
                }
            }

            true
        }

        val withDistance = filtered.map { point ->
            val distance = if (hasValidRef) {
                GeoDistanceCalculator.distanceMeters(
                    referenceLat!!,
                    referenceLon!!,
                    point.latitude,
                    point.longitude
                )
            } else {
                null
            }
            ParkingPointWithDistance(point = point, distanceMeters = distance)
        }

        return if (hasValidRef && filter.sortByDistance) {
            withDistance.sortedWith(
                compareBy<ParkingPointWithDistance>(
                    { it.distanceMeters ?: Double.MAX_VALUE },
                    { it.point.name }
                )
            )
        } else {
            withDistance.sortedBy { it.point.name }
        }
    }
}

/**
 * Verification policy ensuring local-only actions never fabricate shared community consensus.
 */
object VerificationPolicy {

    /**
     * In a future multi-user backend, at least 2 independent confirmations are required
     * before elevating a community suggestion to COMMUNITY_CONFIRMED.
     * Locally on a single device without a shared backend, a single confirmation keeps
     * status transparent as local-only rather than simulating multi-user consensus.
     */
    const val SHARED_BACKEND_CONFIRMATION_THRESHOLD = 2

    fun evaluateConfirmationTransition(
        current: MotorcycleParkingPoint,
        isSharedBackendValidated: Boolean
    ): Pair<ParkingVerificationStatus, FieldVerificationState> {
        val nextFieldState = FieldVerificationState.LOCALLY_CONFIRMED
        val nextStatus = when {
            !current.isActive || current.verificationStatus == ParkingVerificationStatus.DISABLED ->
                ParkingVerificationStatus.DISABLED
            current.sourceType == ParkingSourceType.OFFICIAL ->
                ParkingVerificationStatus.OFFICIAL_ACTIVE
            isSharedBackendValidated && (current.localConfirmationCount + 1) >= SHARED_BACKEND_CONFIRMATION_THRESHOLD ->
                ParkingVerificationStatus.COMMUNITY_CONFIRMED
            else -> current.verificationStatus
        }
        return nextStatus to nextFieldState
    }

    fun evaluateIssueReportTransition(
        current: MotorcycleParkingPoint
    ): Pair<ParkingVerificationStatus, FieldVerificationState> {
        val nextStatus = if (!current.isActive || current.verificationStatus == ParkingVerificationStatus.DISABLED) {
            ParkingVerificationStatus.DISABLED
        } else {
            ParkingVerificationStatus.UNDER_REVIEW
        }
        return nextStatus to FieldVerificationState.ISSUE_REPORTED_LOCALLY
    }
}
