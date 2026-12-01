package com.contextual.navigation.motopark.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.contextual.navigation.delivery.DeliveryStatus
import com.contextual.navigation.delivery.DeliveryStop
import com.contextual.navigation.motopark.domain.ContributionStatus
import com.contextual.navigation.motopark.domain.ContributionType
import com.contextual.navigation.motopark.domain.FieldVerificationState
import com.contextual.navigation.motopark.domain.IssueReportReason
import com.contextual.navigation.motopark.domain.MotorcycleParkingPoint
import com.contextual.navigation.motopark.domain.ParkingContribution
import com.contextual.navigation.motopark.domain.ParkingImportMetadata
import com.contextual.navigation.motopark.domain.ParkingSourceType
import com.contextual.navigation.motopark.domain.ParkingType
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "parking_points",
    indices = [
        Index(value = ["sourceType", "verificationStatus"]),
        Index(value = ["city", "isActive"]),
        Index(value = ["latitude", "longitude"])
    ]
)
data class ParkingPointEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String?,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val neighborhood: String?,
    val city: String,
    val stateCode: String?,
    val postalCode: String?,
    val referenceLocation: String?,
    val parkingType: String,
    val specificDestination: String?,
    val sourceType: String,
    val sourceName: String,
    val sourceReference: String?,
    val datasetId: String?,
    val resourceId: String?,
    val licenseName: String?,
    val sourcePublishedAt: String?,
    val verificationStatus: String,
    val fieldVerificationState: String,
    val capacity: Int?,
    val rotationalOfferNote: String?,
    val parkingDuration: String?,
    val operatingHours: String?,
    val operatingDays: String?,
    val restrictions: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val importedAt: Long?,
    val lastCommunityVerificationAt: Long?,
    val localConfirmationCount: Int,
    val localReportCount: Int,
    val isActive: Boolean,
    val notes: String?
)

@Entity(
    tableName = "parking_contributions",
    indices = [
        Index(value = ["parkingPointId"]),
        Index(value = ["status"])
    ]
)
data class ParkingContributionEntity(
    @PrimaryKey val id: String,
    val parkingPointId: String?,
    val type: String,
    val status: String,
    val issueReason: String?,
    val title: String?,
    val note: String?,
    val suggestedLatitude: Double?,
    val suggestedLongitude: Double?,
    val suggestedAddress: String?,
    val suggestedNeighborhood: String?,
    val suggestedCity: String?,
    val suggestedCapacity: Int?,
    val suggestedOperatingHours: String?,
    val suggestedOperatingDays: String?,
    val suggestedParkingType: String?,
    val sourceNote: String?,
    val devicePseudonymId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isSyncedToBackend: Boolean
)

@Entity(tableName = "parking_import_metadata")
data class ParkingImportMetadataEntity(
    @PrimaryKey val id: String,
    val datasetId: String,
    val datasetTitle: String,
    val resourceId: String?,
    val resourceName: String,
    val sourceName: String,
    val licenseName: String?,
    val sourcePublishedAt: String?,
    val importedAt: Long,
    val recordCount: Int,
    val uniqueLocationCount: Int,
    val originType: String,
    val statusMessage: String
)

@Entity(
    tableName = "deliveries",
    indices = [Index(value = ["status", "sequenceOrder"])]
)
data class DeliveryStopEntity(
    @PrimaryKey val id: String,
    val recipientName: String,
    val streetAddress: String,
    val complement: String?,
    val neighborhood: String,
    val city: String,
    val stateCode: String,
    val postalCode: String?,
    val latitude: Double?,
    val longitude: Double?,
    val sequenceOrder: Int,
    val status: String,
    val notes: String?,
    val createdAt: Long,
    val completedAt: Long?
)

@Dao
interface MotoParkDao {

    @Query("SELECT * FROM parking_points ORDER BY name ASC")
    fun observeAllParkingPoints(): Flow<List<ParkingPointEntity>>

    @Query("SELECT * FROM parking_points ORDER BY name ASC")
    suspend fun getAllParkingPoints(): List<ParkingPointEntity>

    @Query("SELECT * FROM parking_points WHERE id = :id LIMIT 1")
    suspend fun getParkingPointById(id: String): ParkingPointEntity?

    @Query("SELECT * FROM parking_points WHERE verificationStatus = :status")
    suspend fun getParkingPointsByStatus(status: String): List<ParkingPointEntity>

    @Query("SELECT * FROM parking_points WHERE parkingType = :type AND isActive = 1")
    suspend fun getActiveParkingPointsByType(type: String): List<ParkingPointEntity>

    @Query(
        "SELECT * FROM parking_points " +
            "WHERE isActive = 1 AND latitude BETWEEN :minLat AND :maxLat " +
            "AND longitude BETWEEN :minLon AND :maxLon"
    )
    suspend fun getParkingPointsInBoundingBox(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double
    ): List<ParkingPointEntity>

    @Query("SELECT COUNT(*) FROM parking_points")
    suspend fun countParkingPoints(): Int

    @Query("SELECT COUNT(*) FROM parking_points WHERE sourceType = :sourceType")
    suspend fun countBySourceType(sourceType: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParkingPoint(point: ParkingPointEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParkingPoints(points: List<ParkingPointEntity>)

    @Query("UPDATE parking_points SET isActive = 0, verificationStatus = :disabledStatus, updatedAt = :updatedAt WHERE id = :id")
    suspend fun disableParkingPoint(
        id: String,
        disabledStatus: String = ParkingVerificationStatus.DISABLED.name,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM parking_points WHERE sourceType = :sourceType AND datasetId = :datasetId AND id NOT IN (:retainedIds)")
    suspend fun deleteRemovedDatasetPoints(sourceType: String, datasetId: String, retainedIds: List<String>)

    @Query("SELECT * FROM parking_contributions ORDER BY createdAt DESC")
    fun observeAllContributions(): Flow<List<ParkingContributionEntity>>

    @Query("SELECT * FROM parking_contributions WHERE parkingPointId = :pointId ORDER BY createdAt DESC")
    suspend fun getContributionsForPoint(pointId: String): List<ParkingContributionEntity>

    @Query(
        "SELECT * FROM parking_contributions " +
            "WHERE type = 'NEW_SUGGESTION' AND status IN ('PENDING_SYNC', 'SYNC_FAILED') " +
            "ORDER BY createdAt ASC"
    )
    suspend fun getPendingCommunitySuggestions(): List<ParkingContributionEntity>

    @Query(
        "UPDATE parking_contributions SET status = 'SYNCED', isSyncedToBackend = 1, updatedAt = :updatedAt " +
            "WHERE id = :contributionId"
    )
    suspend fun markCommunitySuggestionSynced(contributionId: String, updatedAt: Long = System.currentTimeMillis())

    @Query(
        "UPDATE parking_contributions SET status = 'SYNC_FAILED', isSyncedToBackend = 0, updatedAt = :updatedAt " +
            "WHERE id = :contributionId"
    )
    suspend fun markCommunitySuggestionSyncFailed(contributionId: String, updatedAt: Long = System.currentTimeMillis())

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContribution(contribution: ParkingContributionEntity)

    @Query("SELECT * FROM parking_import_metadata ORDER BY importedAt DESC")
    fun observeImportMetadata(): Flow<List<ParkingImportMetadataEntity>>

    @Query("SELECT * FROM parking_import_metadata ORDER BY importedAt DESC LIMIT 1")
    suspend fun getLatestImportMetadata(): ParkingImportMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertImportMetadata(metadata: ParkingImportMetadataEntity)
}

@Dao
interface DeliveryDao {

    @Query("SELECT * FROM deliveries ORDER BY sequenceOrder ASC, createdAt ASC")
    fun observeDeliveries(): Flow<List<DeliveryStopEntity>>

    @Query("SELECT * FROM deliveries ORDER BY sequenceOrder ASC, createdAt ASC")
    suspend fun getAllDeliveries(): List<DeliveryStopEntity>

    @Query("SELECT COUNT(*) FROM deliveries")
    suspend fun countDeliveries(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDelivery(delivery: DeliveryStopEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDeliveries(deliveries: List<DeliveryStopEntity>)

    @Query("UPDATE deliveries SET status = :status, completedAt = :completedAt WHERE id = :id")
    suspend fun updateDeliveryStatus(id: String, status: String, completedAt: Long?)

    @Query("DELETE FROM deliveries WHERE id = :id")
    suspend fun deleteDeliveryById(id: String)
}

fun ParkingPointEntity.toDomain(): MotorcycleParkingPoint = MotorcycleParkingPoint(
    id = id,
    name = name,
    description = description,
    latitude = latitude,
    longitude = longitude,
    address = address,
    neighborhood = neighborhood,
    city = city,
    stateCode = stateCode,
    postalCode = postalCode,
    referenceLocation = referenceLocation,
    parkingType = safeEnumValueOf(parkingType, ParkingType.OTHER),
    specificDestination = specificDestination,
    sourceType = safeEnumValueOf(sourceType, ParkingSourceType.EXTERNAL),
    sourceName = sourceName,
    sourceReference = sourceReference,
    datasetId = datasetId,
    resourceId = resourceId,
    licenseName = licenseName,
    sourcePublishedAt = sourcePublishedAt,
    verificationStatus = safeEnumValueOf(verificationStatus, ParkingVerificationStatus.UNVERIFIED),
    fieldVerificationState = safeEnumValueOf(
        fieldVerificationState,
        FieldVerificationState.NOT_RECENTLY_VERIFIED
    ),
    capacity = capacity,
    rotationalOfferNote = rotationalOfferNote,
    parkingDuration = parkingDuration,
    operatingHours = operatingHours,
    operatingDays = operatingDays,
    restrictions = restrictions,
    createdAt = createdAt,
    updatedAt = updatedAt,
    importedAt = importedAt,
    lastCommunityVerificationAt = lastCommunityVerificationAt,
    localConfirmationCount = localConfirmationCount,
    localReportCount = localReportCount,
    isActive = isActive,
    notes = notes
)

fun MotorcycleParkingPoint.toEntity(): ParkingPointEntity = ParkingPointEntity(
    id = id,
    name = name,
    description = description,
    latitude = latitude,
    longitude = longitude,
    address = address,
    neighborhood = neighborhood,
    city = city,
    stateCode = stateCode,
    postalCode = postalCode,
    referenceLocation = referenceLocation,
    parkingType = parkingType.name,
    specificDestination = specificDestination,
    sourceType = sourceType.name,
    sourceName = sourceName,
    sourceReference = sourceReference,
    datasetId = datasetId,
    resourceId = resourceId,
    licenseName = licenseName,
    sourcePublishedAt = sourcePublishedAt,
    verificationStatus = verificationStatus.name,
    fieldVerificationState = fieldVerificationState.name,
    capacity = capacity,
    rotationalOfferNote = rotationalOfferNote,
    parkingDuration = parkingDuration,
    operatingHours = operatingHours,
    operatingDays = operatingDays,
    restrictions = restrictions,
    createdAt = createdAt,
    updatedAt = updatedAt,
    importedAt = importedAt,
    lastCommunityVerificationAt = lastCommunityVerificationAt,
    localConfirmationCount = localConfirmationCount,
    localReportCount = localReportCount,
    isActive = isActive,
    notes = notes
)

fun ParkingContributionEntity.toDomain(): ParkingContribution = ParkingContribution(
    id = id,
    parkingPointId = parkingPointId,
    type = safeEnumValueOf(type, ContributionType.ISSUE_REPORT),
    status = safeEnumValueOf(status, ContributionStatus.SUBMITTED),
    issueReason = issueReason?.let { safeEnumValueOf(it, IssueReportReason.OTHER) },
    title = title,
    note = note,
    suggestedLatitude = suggestedLatitude,
    suggestedLongitude = suggestedLongitude,
    suggestedAddress = suggestedAddress,
    suggestedNeighborhood = suggestedNeighborhood,
    suggestedCity = suggestedCity,
    suggestedCapacity = suggestedCapacity,
    suggestedOperatingHours = suggestedOperatingHours,
    suggestedOperatingDays = suggestedOperatingDays,
    suggestedParkingType = suggestedParkingType?.let { safeEnumValueOf(it, ParkingType.OTHER) },
    sourceNote = sourceNote,
    devicePseudonymId = devicePseudonymId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isSyncedToBackend = isSyncedToBackend
)

fun ParkingContribution.toEntity(): ParkingContributionEntity = ParkingContributionEntity(
    id = id,
    parkingPointId = parkingPointId,
    type = type.name,
    status = status.name,
    issueReason = issueReason?.name,
    title = title,
    note = note,
    suggestedLatitude = suggestedLatitude,
    suggestedLongitude = suggestedLongitude,
    suggestedAddress = suggestedAddress,
    suggestedNeighborhood = suggestedNeighborhood,
    suggestedCity = suggestedCity,
    suggestedCapacity = suggestedCapacity,
    suggestedOperatingHours = suggestedOperatingHours,
    suggestedOperatingDays = suggestedOperatingDays,
    suggestedParkingType = suggestedParkingType?.name,
    sourceNote = sourceNote,
    devicePseudonymId = devicePseudonymId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isSyncedToBackend = isSyncedToBackend
)

fun ParkingImportMetadataEntity.toDomain(): ParkingImportMetadata = ParkingImportMetadata(
    id = id,
    datasetId = datasetId,
    datasetTitle = datasetTitle,
    resourceId = resourceId,
    resourceName = resourceName,
    sourceName = sourceName,
    licenseName = licenseName,
    sourcePublishedAt = sourcePublishedAt,
    importedAt = importedAt,
    recordCount = recordCount,
    uniqueLocationCount = uniqueLocationCount,
    originType = safeEnumValueOf(originType, ParkingSourceType.OFFICIAL),
    statusMessage = statusMessage
)

fun ParkingImportMetadata.toEntity(): ParkingImportMetadataEntity = ParkingImportMetadataEntity(
    id = id,
    datasetId = datasetId,
    datasetTitle = datasetTitle,
    resourceId = resourceId,
    resourceName = resourceName,
    sourceName = sourceName,
    licenseName = licenseName,
    sourcePublishedAt = sourcePublishedAt,
    importedAt = importedAt,
    recordCount = recordCount,
    uniqueLocationCount = uniqueLocationCount,
    originType = originType.name,
    statusMessage = statusMessage
)

fun DeliveryStopEntity.toDomain(): DeliveryStop = DeliveryStop(
    id = id,
    recipientName = recipientName,
    streetAddress = streetAddress,
    complement = complement,
    neighborhood = neighborhood,
    city = city,
    stateCode = stateCode,
    postalCode = postalCode,
    latitude = latitude,
    longitude = longitude,
    sequenceOrder = sequenceOrder,
    status = safeEnumValueOf(status, DeliveryStatus.PENDING),
    notes = notes,
    createdAt = createdAt,
    completedAt = completedAt
)

fun DeliveryStop.toEntity(): DeliveryStopEntity = DeliveryStopEntity(
    id = id,
    recipientName = recipientName,
    streetAddress = streetAddress,
    complement = complement,
    neighborhood = neighborhood,
    city = city,
    stateCode = stateCode,
    postalCode = postalCode,
    latitude = latitude,
    longitude = longitude,
    sequenceOrder = sequenceOrder,
    status = status.name,
    notes = notes,
    createdAt = createdAt,
    completedAt = completedAt
)

private inline fun <reified T : Enum<T>> safeEnumValueOf(raw: String, fallback: T): T {
    return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
}
