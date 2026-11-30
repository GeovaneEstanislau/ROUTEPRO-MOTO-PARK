package com.contextual.navigation.data

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.contextual.navigation.motopark.data.DeliveryDao
import com.contextual.navigation.motopark.data.DeliveryStopEntity
import com.contextual.navigation.motopark.data.MotoParkDao
import com.contextual.navigation.motopark.data.ParkingContributionEntity
import com.contextual.navigation.motopark.data.ParkingImportMetadataEntity
import com.contextual.navigation.motopark.data.ParkingPointEntity

/**
 * Entidade de Rotas Aprendidas (Histórico Local)
 */
@Entity(tableName = "learned_routes")
data class RouteEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val destLat: Double = 0.0,
    val destLng: Double = 0.0,
    val pointsJson: String = "", 
    val frequency: Int = 1,
    val lastUsed: Long = System.currentTimeMillis()
)

/**
 * Cache Local de Incidentes Externos (Supabase external_security_events)
 */
@Entity(tableName = "external_events")
data class ExternalRiskEntity(
    @PrimaryKey val id: String,
    val latitude: Double,
    val longitude: Double,
    val severity: String, // "critical", "high", "medium"
    val description: String,
    val type: String,
    val source: String,
    val expiresAt: Long
)

/**
 * Pontos de Interesse Contextuais
 */
@Entity(tableName = "establishments")
data class EstablishmentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val voiceScript: String,
    val impactRadiusMeters: Double = 500.0
)

/**
 * Cache Local de Incidentes (SSP + Supabase)
 */
@Entity(tableName = "crime_hotspots")
data class SafetyIncidentEntity(
    @PrimaryKey val id: String,
    val latitude: Double,
    val longitude: Double,
    val riskLevel: String,
    val description: String,
    val type: String = "general",
    val timestamp: Long = System.currentTimeMillis(),
    val expiresAt: Long? = null
)

/**
 * Eventos Urbanos em Tempo Real (Radar/Manual)
 */
@Entity(tableName = "urban_events")
data class UrbanEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val latitude: Double,
    val longitude: Double,
    val eventType: String,
    val attentionLevel: Int, 
    val confidence: Float,
    val timestamp: Long = System.currentTimeMillis(),
    val hash: String = "",
    val source: String = "user"
)

/**
 * Contatos de Segurança
 */
@Entity(tableName = "trusted_contacts")
data class TrustedContactEntity(
    @PrimaryKey val email: String,
    val name: String,
    val sharingLevel: String, // "emergency", "monitoring", "always"
    val isAccepted: Boolean = false,
    val lastAccess: Long = 0L
)

/**
 * Perfil do Usuário com Reputação (Evolução Orvio)
 */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val email: String,
    val deviceHash: String,
    val safetyModeEnabled: Boolean = false,
    val collaborativeSafetyEnabled: Boolean = false,
    
    // Reputation Fields
    val reportsSent: Int = 0,
    val reportsConfirmed: Int = 0,
    val reportsDenied: Int = 0,
    val reputationScore: Float = 1.0f
)

@Dao
interface NavigationDao {
    @Query("SELECT * FROM learned_routes ORDER BY lastUsed DESC")
    fun getAllRoutes(): List<RouteEntity>

    @Query("SELECT * FROM learned_routes WHERE name = :name LIMIT 1")
    fun getRouteByName(name: String): RouteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveRoute(route: RouteEntity)

    @Query("UPDATE learned_routes SET frequency = frequency + 1, lastUsed = :now WHERE id = :id")
    fun incrementFrequency(id: Int, now: Long)

    @Query("SELECT * FROM crime_hotspots WHERE latitude BETWEEN :minLat AND :maxLat AND longitude BETWEEN :minLon AND :maxLon")
    fun findHotspotsNearby(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double): List<SafetyIncidentEntity>

    @Query("DELETE FROM crime_hotspots WHERE expiresAt IS NOT NULL AND expiresAt < :now")
    fun clearExpiredHotspots(now: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveHotspot(hotspot: SafetyIncidentEntity)

    @Query("SELECT * FROM urban_events WHERE latitude BETWEEN :minLat AND :maxLat AND longitude BETWEEN :minLon AND :maxLon")
    fun getUrbanEventsNearby(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double): List<UrbanEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertUrbanEvent(event: UrbanEventEntity)

    // External Risk
    @Query("SELECT * FROM external_events WHERE expiresAt > :now")
    fun getActiveExternalEvents(now: Long): List<ExternalRiskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveExternalEvents(events: List<ExternalRiskEntity>)

    @Query("DELETE FROM external_events WHERE expiresAt <= :now")
    fun clearExpiredExternalEvents(now: Long)

    // Trusted Contacts
    @Query("SELECT * FROM trusted_contacts")
    fun getTrustedContacts(): List<TrustedContactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveTrustedContact(contact: TrustedContactEntity)

    // User Profile
    @Query("SELECT * FROM user_profile LIMIT 1")
    fun getUserProfile(): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveUserProfile(profile: UserProfileEntity)
}

@Database(
    entities = [
        RouteEntity::class,
        SafetyIncidentEntity::class,
        EstablishmentEntity::class,
        UrbanEventEntity::class,
        TrustedContactEntity::class,
        UserProfileEntity::class,
        ExternalRiskEntity::class,
        ParkingPointEntity::class,
        ParkingContributionEntity::class,
        ParkingImportMetadataEntity::class,
        DeliveryStopEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun navigationDao(): NavigationDao
    abstract fun motoParkDao(): MotoParkDao
    abstract fun deliveryDao(): DeliveryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `parking_points` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `address` TEXT NOT NULL,
                        `neighborhood` TEXT,
                        `city` TEXT NOT NULL,
                        `stateCode` TEXT,
                        `postalCode` TEXT,
                        `referenceLocation` TEXT,
                        `parkingType` TEXT NOT NULL,
                        `specificDestination` TEXT,
                        `sourceType` TEXT NOT NULL,
                        `sourceName` TEXT NOT NULL,
                        `sourceReference` TEXT,
                        `datasetId` TEXT,
                        `resourceId` TEXT,
                        `licenseName` TEXT,
                        `sourcePublishedAt` TEXT,
                        `verificationStatus` TEXT NOT NULL,
                        `fieldVerificationState` TEXT NOT NULL,
                        `capacity` INTEGER,
                        `rotationalOfferNote` TEXT,
                        `parkingDuration` TEXT,
                        `operatingHours` TEXT,
                        `operatingDays` TEXT,
                        `restrictions` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `importedAt` INTEGER,
                        `lastCommunityVerificationAt` INTEGER,
                        `localConfirmationCount` INTEGER NOT NULL,
                        `localReportCount` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `notes` TEXT,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parking_points_sourceType_verificationStatus` ON `parking_points` (`sourceType`, `verificationStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parking_points_city_isActive` ON `parking_points` (`city`, `isActive`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parking_points_latitude_longitude` ON `parking_points` (`latitude`, `longitude`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `parking_contributions` (
                        `id` TEXT NOT NULL,
                        `parkingPointId` TEXT,
                        `type` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `issueReason` TEXT,
                        `title` TEXT,
                        `note` TEXT,
                        `suggestedLatitude` REAL,
                        `suggestedLongitude` REAL,
                        `suggestedAddress` TEXT,
                        `suggestedNeighborhood` TEXT,
                        `suggestedCity` TEXT,
                        `suggestedCapacity` INTEGER,
                        `suggestedOperatingHours` TEXT,
                        `suggestedOperatingDays` TEXT,
                        `suggestedParkingType` TEXT,
                        `sourceNote` TEXT,
                        `devicePseudonymId` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isSyncedToBackend` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parking_contributions_parkingPointId` ON `parking_contributions` (`parkingPointId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_parking_contributions_status` ON `parking_contributions` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `parking_import_metadata` (
                        `id` TEXT NOT NULL,
                        `datasetId` TEXT NOT NULL,
                        `datasetTitle` TEXT NOT NULL,
                        `resourceId` TEXT,
                        `resourceName` TEXT NOT NULL,
                        `sourceName` TEXT NOT NULL,
                        `licenseName` TEXT,
                        `sourcePublishedAt` TEXT,
                        `importedAt` INTEGER NOT NULL,
                        `recordCount` INTEGER NOT NULL,
                        `uniqueLocationCount` INTEGER NOT NULL,
                        `originType` TEXT NOT NULL,
                        `statusMessage` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `deliveries` (
                        `id` TEXT NOT NULL,
                        `recipientName` TEXT NOT NULL,
                        `streetAddress` TEXT NOT NULL,
                        `complement` TEXT,
                        `neighborhood` TEXT NOT NULL,
                        `city` TEXT NOT NULL,
                        `stateCode` TEXT NOT NULL,
                        `postalCode` TEXT,
                        `latitude` REAL,
                        `longitude` REAL,
                        `sequenceOrder` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `completedAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_status_sequenceOrder` ON `deliveries` (`status`, `sequenceOrder`)")
            }
        }

        fun getInstance(context: android.content.Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "navigation_orvio.db"
                )
                    .addMigrations(MIGRATION_6_7)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
