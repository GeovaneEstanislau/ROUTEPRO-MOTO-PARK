package com.contextual.navigation.motopark.data

import com.contextual.navigation.motopark.domain.ContributionStatus
import com.contextual.navigation.motopark.domain.ContributionType
import com.contextual.navigation.motopark.domain.CoordinateValidator
import com.contextual.navigation.motopark.domain.FieldVerificationState
import com.contextual.navigation.motopark.domain.GeoDistanceCalculator
import com.contextual.navigation.motopark.domain.IssueReportReason
import com.contextual.navigation.motopark.domain.MotorcycleParkingPoint
import com.contextual.navigation.motopark.domain.ParkingContribution
import com.contextual.navigation.motopark.domain.ParkingImportMetadata
import com.contextual.navigation.motopark.domain.ParkingPointWithDistance
import com.contextual.navigation.motopark.domain.ParkingSourceType
import com.contextual.navigation.motopark.domain.ParkingType
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus
import com.contextual.navigation.motopark.domain.VerificationPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Input payload when a user suggests a new motorcycle parking point locally.
 */
data class NewParkingSuggestionInput(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val address: String?,
    val neighborhood: String?,
    val city: String,
    val parkingType: ParkingType,
    val capacity: Int?,
    val operatingHours: String?,
    val operatingDays: String?,
    val sourceNote: String?,
    val notes: String?
)

/**
 * Input payload when a user suggests an update to an existing parking point.
 * Updates are recorded as contributions without silently overwriting official data.
 */
data class ParkingUpdateSuggestionInput(
    val parkingPointId: String,
    val suggestedAddress: String?,
    val suggestedLatitude: Double?,
    val suggestedLongitude: Double?,
    val suggestedCapacity: Int?,
    val suggestedOperatingHours: String?,
    val suggestedOperatingDays: String?,
    val note: String?
)

/**
 * Extension point for future remote moderation & community synchronization backend.
 * Currently, no shared remote Moto Park community server exists.
 */
interface ParkingCommunitySyncGateway {
    val isSharedSyncAvailable: Boolean
    suspend fun pushPendingContributions(contributions: List<ParkingContribution>): Result<Int>
}

class LocalOnlyParkingCommunitySyncGateway : ParkingCommunitySyncGateway {
    override val isSharedSyncAvailable: Boolean = false

    override suspend fun pushPendingContributions(contributions: List<ParkingContribution>): Result<Int> {
        return Result.failure(
            UnsupportedOperationException(
                "Nenhum backend comunitário compartilhado configurado; contribuições permanecem salvas apenas neste dispositivo."
            )
        )
    }
}

/**
 * Actual persistence counts returned by [ParkingRepository.upsertImportedDatasetPoints].
 */
data class ParkingUpsertResult(
    val processed: Int,
    val inserted: Int,
    val updated: Int,
    val unchanged: Int
)

/**
 * Repository contract for motorcycle parking records, official imports, and local contributions.
 */
interface ParkingRepository {
    fun observeAllParkingPoints(): Flow<List<MotorcycleParkingPoint>>
    fun observeAllContributions(): Flow<List<ParkingContribution>>
    fun observeImportMetadata(): Flow<List<ParkingImportMetadata>>

    suspend fun getAllParkingPoints(): List<MotorcycleParkingPoint>
    suspend fun getParkingPointById(id: String): MotorcycleParkingPoint?
    suspend fun getContributionsForPoint(pointId: String): List<ParkingContribution>
    suspend fun getLatestImportMetadata(): ParkingImportMetadata?
    suspend fun countOfficialPoints(): Int

    suspend fun upsertImportedDatasetPoints(
        points: List<MotorcycleParkingPoint>,
        metadata: ParkingImportMetadata,
        replaceDatasetId: String? = null
    ): ParkingUpsertResult

    suspend fun suggestNewParkingPoint(
        input: NewParkingSuggestionInput,
        devicePseudonymId: String
    ): Result<MotorcycleParkingPoint>

    suspend fun confirmParkingExistence(
        pointId: String,
        note: String?,
        devicePseudonymId: String
    ): Result<MotorcycleParkingPoint>

    suspend fun reportParkingIssue(
        pointId: String,
        reason: IssueReportReason,
        note: String?,
        devicePseudonymId: String
    ): Result<MotorcycleParkingPoint>

    suspend fun suggestParkingUpdate(
        input: ParkingUpdateSuggestionInput,
        devicePseudonymId: String
    ): Result<ParkingContribution>

    suspend fun findNearestActiveParkingPoints(
        latitude: Double,
        longitude: Double,
        radiusMeters: Double = 1500.0,
        limit: Int = 5
    ): List<ParkingPointWithDistance>

    suspend fun disableParkingPoint(pointId: String): Result<Unit>
}

/**
 * Room-backed implementation keeping official data integrity intact and persisting
 * community suggestions/confirmations/reports transparently on the local device.
 */
class RoomParkingRepository(
    private val dao: MotoParkDao,
    private val syncGateway: ParkingCommunitySyncGateway = LocalOnlyParkingCommunitySyncGateway()
) : ParkingRepository {

    override fun observeAllParkingPoints(): Flow<List<MotorcycleParkingPoint>> =
        dao.observeAllParkingPoints().map { list -> list.map { it.toDomain() } }

    override fun observeAllContributions(): Flow<List<ParkingContribution>> =
        dao.observeAllContributions().map { list -> list.map { it.toDomain() } }

    override fun observeImportMetadata(): Flow<List<ParkingImportMetadata>> =
        dao.observeImportMetadata().map { list -> list.map { it.toDomain() } }

    override suspend fun getAllParkingPoints(): List<MotorcycleParkingPoint> = withContext(Dispatchers.IO) {
        dao.getAllParkingPoints().map { it.toDomain() }
    }

    override suspend fun getParkingPointById(id: String): MotorcycleParkingPoint? = withContext(Dispatchers.IO) {
        dao.getParkingPointById(id)?.toDomain()
    }

    override suspend fun getContributionsForPoint(pointId: String): List<ParkingContribution> =
        withContext(Dispatchers.IO) {
            dao.getContributionsForPoint(pointId).map { it.toDomain() }
        }

    override suspend fun getLatestImportMetadata(): ParkingImportMetadata? = withContext(Dispatchers.IO) {
        dao.getLatestImportMetadata()?.toDomain()
    }

    override suspend fun countOfficialPoints(): Int = withContext(Dispatchers.IO) {
        dao.countBySourceType(ParkingSourceType.OFFICIAL.name)
    }

    override suspend fun upsertImportedDatasetPoints(
        points: List<MotorcycleParkingPoint>,
        metadata: ParkingImportMetadata,
        replaceDatasetId: String?
    ): ParkingUpsertResult = withContext(Dispatchers.IO) {
        val currentById = dao.getAllParkingPoints().associateBy { it.id }.toMutableMap()

        var inserted = 0
        var updated = 0
        var unchanged = 0
        val entitiesToPersist = mutableListOf<ParkingPointEntity>()

        for (incoming in points) {
            val existing = currentById[incoming.id]
            if (existing == null) {
                val newEntity = incoming.toEntity()
                entitiesToPersist.add(newEntity)
                currentById[newEntity.id] = newEntity
                inserted++
            } else {
                val merged = mergePreservingCommunityFields(existing, incoming)
                if (hasRelevantOfficialChanges(existing, merged)) {
                    entitiesToPersist.add(merged)
                    currentById[merged.id] = merged
                    updated++
                } else {
                    unchanged++
                }
            }
        }

        if (entitiesToPersist.isNotEmpty()) {
            dao.upsertParkingPoints(entitiesToPersist)
        }
        if (points.isNotEmpty() && !replaceDatasetId.isNullOrBlank()) {
            dao.deleteRemovedDatasetPoints(
                sourceType = metadata.originType.name,
                datasetId = replaceDatasetId,
                retainedIds = points.map { it.id }.distinct()
            )
        }

        dao.insertImportMetadata(metadata.toEntity())

        ParkingUpsertResult(
            processed = points.size,
            inserted = inserted,
            updated = updated,
            unchanged = unchanged
        )
    }

    override suspend fun suggestNewParkingPoint(
        input: NewParkingSuggestionInput,
        devicePseudonymId: String
    ): Result<MotorcycleParkingPoint> = withContext(Dispatchers.IO) {
        val trimmedName = input.name.trim()
        if (trimmedName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Informe um nome ou referência para o local."))
        }
        if (!CoordinateValidator.isValidWgs84(input.latitude, input.longitude)) {
            return@withContext Result.failure(IllegalArgumentException("Coordenadas inválidas para o ponto."))
        }
        if (input.capacity != null && input.capacity <= 0) {
            return@withContext Result.failure(IllegalArgumentException("Quantidade de vagas deve ser maior que zero."))
        }

        val now = System.currentTimeMillis()
        val pointId = "community_${UUID.randomUUID()}"
        val resolvedAddress = input.address?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Coordenadas (${String.format(java.util.Locale.US, "%.5f, %.5f", input.latitude, input.longitude)})"

        val point = MotorcycleParkingPoint(
            id = pointId,
            name = trimmedName,
            description = input.notes?.trim()?.takeIf { it.isNotEmpty() },
            latitude = input.latitude,
            longitude = input.longitude,
            address = resolvedAddress,
            neighborhood = input.neighborhood?.trim()?.takeIf { it.isNotEmpty() },
            city = input.city.trim().ifBlank { "Belo Horizonte" },
            stateCode = "MG",
            parkingType = input.parkingType,
            sourceType = ParkingSourceType.COMMUNITY,
            sourceName = "Sugestão local do usuário (sem validação compartilhada)",
            verificationStatus = ParkingVerificationStatus.UNVERIFIED,
            fieldVerificationState = FieldVerificationState.NOT_RECENTLY_VERIFIED,
            capacity = input.capacity,
            operatingHours = input.operatingHours?.trim()?.takeIf { it.isNotEmpty() },
            operatingDays = input.operatingDays?.trim()?.takeIf { it.isNotEmpty() },
            createdAt = now,
            updatedAt = now,
            isActive = true,
            notes = buildString {
                input.sourceNote?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    append("Origem informada: ").append(it)
                }
                input.notes?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    if (isNotEmpty()) append("\n")
                    append(it)
                }
            }.ifBlank { null }
        )

        val contribution = ParkingContribution(
            id = "contrib_${UUID.randomUUID()}",
            parkingPointId = pointId,
            type = ContributionType.NEW_SUGGESTION,
            status = ContributionStatus.SUBMITTED,
            title = trimmedName,
            note = input.notes?.trim()?.takeIf { it.isNotEmpty() },
            suggestedLatitude = input.latitude,
            suggestedLongitude = input.longitude,
            suggestedAddress = resolvedAddress,
            suggestedNeighborhood = input.neighborhood?.trim()?.takeIf { it.isNotEmpty() },
            suggestedCity = point.city,
            suggestedCapacity = input.capacity,
            suggestedOperatingHours = input.operatingHours?.trim()?.takeIf { it.isNotEmpty() },
            suggestedOperatingDays = input.operatingDays?.trim()?.takeIf { it.isNotEmpty() },
            suggestedParkingType = input.parkingType,
            sourceNote = input.sourceNote?.trim()?.takeIf { it.isNotEmpty() },
            devicePseudonymId = devicePseudonymId,
            createdAt = now,
            updatedAt = now,
            isSyncedToBackend = syncGateway.isSharedSyncAvailable
        )

        dao.upsertParkingPoint(point.toEntity())
        dao.insertContribution(contribution.toEntity())
        Result.success(point)
    }

    override suspend fun confirmParkingExistence(
        pointId: String,
        note: String?,
        devicePseudonymId: String
    ): Result<MotorcycleParkingPoint> = withContext(Dispatchers.IO) {
        val current = dao.getParkingPointById(pointId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Ponto de estacionamento não encontrado."))

        val now = System.currentTimeMillis()
        val (nextStatus, nextFieldState) = VerificationPolicy.evaluateConfirmationTransition(
            current = current,
            isSharedBackendValidated = syncGateway.isSharedSyncAvailable
        )

        val updated = current.copy(
            verificationStatus = nextStatus,
            fieldVerificationState = nextFieldState,
            lastCommunityVerificationAt = now,
            localConfirmationCount = current.localConfirmationCount + 1,
            updatedAt = now
        )

        val contribution = ParkingContribution(
            id = "contrib_${UUID.randomUUID()}",
            parkingPointId = pointId,
            type = ContributionType.EXISTENCE_CONFIRMATION,
            status = ContributionStatus.SUBMITTED,
            title = "Confirmação local: ${current.name}",
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            devicePseudonymId = devicePseudonymId,
            createdAt = now,
            updatedAt = now,
            isSyncedToBackend = false
        )

        dao.upsertParkingPoint(updated.toEntity())
        dao.insertContribution(contribution.toEntity())
        Result.success(updated)
    }

    override suspend fun reportParkingIssue(
        pointId: String,
        reason: IssueReportReason,
        note: String?,
        devicePseudonymId: String
    ): Result<MotorcycleParkingPoint> = withContext(Dispatchers.IO) {
        val current = dao.getParkingPointById(pointId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Ponto de estacionamento não encontrado."))

        val now = System.currentTimeMillis()
        val (nextStatus, nextFieldState) = VerificationPolicy.evaluateIssueReportTransition(current)

        // Official source attributes (address, sourceName, capacity, coordinates) remain untouched
        val updated = current.copy(
            verificationStatus = nextStatus,
            fieldVerificationState = nextFieldState,
            localReportCount = current.localReportCount + 1,
            updatedAt = now
        )

        val contribution = ParkingContribution(
            id = "contrib_${UUID.randomUUID()}",
            parkingPointId = pointId,
            type = ContributionType.ISSUE_REPORT,
            status = ContributionStatus.UNDER_REVIEW,
            issueReason = reason,
            title = "Reporte: ${reason.labelPt}",
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            devicePseudonymId = devicePseudonymId,
            createdAt = now,
            updatedAt = now,
            isSyncedToBackend = false
        )

        dao.upsertParkingPoint(updated.toEntity())
        dao.insertContribution(contribution.toEntity())
        Result.success(updated)
    }

    override suspend fun suggestParkingUpdate(
        input: ParkingUpdateSuggestionInput,
        devicePseudonymId: String
    ): Result<ParkingContribution> = withContext(Dispatchers.IO) {
        val current = dao.getParkingPointById(input.parkingPointId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Ponto de estacionamento não encontrado."))

        if (input.suggestedLatitude != null || input.suggestedLongitude != null) {
            if (!CoordinateValidator.isValidWgs84(input.suggestedLatitude, input.suggestedLongitude)) {
                return@withContext Result.failure(IllegalArgumentException("Coordenadas sugeridas inválidas."))
            }
        }
        if (input.suggestedCapacity != null && input.suggestedCapacity <= 0) {
            return@withContext Result.failure(IllegalArgumentException("Capacidade sugerida deve ser positiva."))
        }

        val hasAnyChange = listOf(
            input.suggestedAddress,
            input.suggestedOperatingHours,
            input.suggestedOperatingDays,
            input.note
        ).any { !it.isNullOrBlank() } ||
            input.suggestedCapacity != null ||
            input.suggestedLatitude != null

        if (!hasAnyChange) {
            return@withContext Result.failure(IllegalArgumentException("Preencha ao menos uma correção ou observação."))
        }

        val now = System.currentTimeMillis()
        val contribution = ParkingContribution(
            id = "contrib_${UUID.randomUUID()}",
            parkingPointId = current.id,
            type = ContributionType.UPDATE_SUGGESTION,
            status = ContributionStatus.SUBMITTED,
            title = "Sugestão de atualização: ${current.name}",
            note = input.note?.trim()?.takeIf { it.isNotEmpty() },
            suggestedLatitude = input.suggestedLatitude,
            suggestedLongitude = input.suggestedLongitude,
            suggestedAddress = input.suggestedAddress?.trim()?.takeIf { it.isNotEmpty() },
            suggestedCapacity = input.suggestedCapacity,
            suggestedOperatingHours = input.suggestedOperatingHours?.trim()?.takeIf { it.isNotEmpty() },
            suggestedOperatingDays = input.suggestedOperatingDays?.trim()?.takeIf { it.isNotEmpty() },
            devicePseudonymId = devicePseudonymId,
            createdAt = now,
            updatedAt = now,
            isSyncedToBackend = false
        )

        // Never overwrite official records automatically; persist proposal for review
        dao.insertContribution(contribution.toEntity())
        Result.success(contribution)
    }

    override suspend fun findNearestActiveParkingPoints(
        latitude: Double,
        longitude: Double,
        radiusMeters: Double,
        limit: Int
    ): List<ParkingPointWithDistance> = withContext(Dispatchers.IO) {
        if (!CoordinateValidator.isValidWgs84(latitude, longitude)) return@withContext emptyList()
        val degDelta = (radiusMeters / 111_000.0).coerceAtLeast(0.01)
        val candidates = dao.getParkingPointsInBoundingBox(
            minLat = latitude - degDelta,
            maxLat = latitude + degDelta,
            minLon = longitude - degDelta,
            maxLon = longitude + degDelta
        ).map { it.toDomain() }
            .filter { it.isActive && it.verificationStatus != ParkingVerificationStatus.DISABLED }

        candidates.mapNotNull { point ->
            val dist = GeoDistanceCalculator.distanceMeters(latitude, longitude, point.latitude, point.longitude)
            if (dist != null && dist <= radiusMeters) {
                ParkingPointWithDistance(point, dist)
            } else {
                null
            }
        }.sortedBy { it.distanceMeters ?: Double.MAX_VALUE }
            .take(limit)
    }

    override suspend fun disableParkingPoint(pointId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = dao.getParkingPointById(pointId)
            ?: return@withContext Result.failure(IllegalArgumentException("Ponto não encontrado."))
        dao.disableParkingPoint(existing.id)
        Result.success(Unit)
    }

    private fun mergePreservingCommunityFields(
        existing: ParkingPointEntity,
        incoming: MotorcycleParkingPoint
    ): ParkingPointEntity {
        // Preserve local community feedback (confirmations/reports) across official data refreshes
        val preservedFieldState = safeFieldState(existing.fieldVerificationState)
        val preservedStatus = if (existing.verificationStatus == ParkingVerificationStatus.UNDER_REVIEW.name) {
            ParkingVerificationStatus.UNDER_REVIEW.name
        } else {
            incoming.verificationStatus.name
        }
        return incoming.toEntity().copy(
            createdAt = existing.createdAt,
            verificationStatus = preservedStatus,
            fieldVerificationState = preservedFieldState.name,
            lastCommunityVerificationAt = existing.lastCommunityVerificationAt,
            localConfirmationCount = existing.localConfirmationCount,
            localReportCount = existing.localReportCount
        )
    }

    private fun hasRelevantOfficialChanges(
        existing: ParkingPointEntity,
        merged: ParkingPointEntity
    ): Boolean {
        return existing.name != merged.name ||
            existing.description != merged.description ||
            existing.latitude != merged.latitude ||
            existing.longitude != merged.longitude ||
            existing.address != merged.address ||
            existing.neighborhood != merged.neighborhood ||
            existing.city != merged.city ||
            existing.stateCode != merged.stateCode ||
            existing.postalCode != merged.postalCode ||
            existing.referenceLocation != merged.referenceLocation ||
            existing.parkingType != merged.parkingType ||
            existing.specificDestination != merged.specificDestination ||
            existing.sourceType != merged.sourceType ||
            existing.sourceName != merged.sourceName ||
            existing.sourceReference != merged.sourceReference ||
            existing.datasetId != merged.datasetId ||
            existing.resourceId != merged.resourceId ||
            existing.licenseName != merged.licenseName ||
            existing.sourcePublishedAt != merged.sourcePublishedAt ||
            existing.verificationStatus != merged.verificationStatus ||
            existing.capacity != merged.capacity ||
            existing.rotationalOfferNote != merged.rotationalOfferNote ||
            existing.parkingDuration != merged.parkingDuration ||
            existing.operatingHours != merged.operatingHours ||
            existing.operatingDays != merged.operatingDays ||
            existing.restrictions != merged.restrictions ||
            existing.isActive != merged.isActive ||
            existing.notes != merged.notes
    }

    private fun safeFieldState(raw: String): FieldVerificationState {
        return runCatching { FieldVerificationState.valueOf(raw) }
            .getOrDefault(FieldVerificationState.NOT_RECENTLY_VERIFIED)
    }
}
