package com.contextual.navigation.motopark

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.contextual.navigation.data.AppDatabase
import com.contextual.navigation.motopark.data.MotoParkDao
import com.contextual.navigation.motopark.data.RoomParkingRepository
import com.contextual.navigation.motopark.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies that the import operation is NOT wrapped in a single transaction.
 * The test forces a failure when inserting import metadata and checks the DB state.
 */
@RunWith(AndroidJUnit4::class)
class AtomicityVerificationTest {

    private lateinit var db: AppDatabase
    private lateinit var realDao: MotoParkDao
    private lateinit var repo: RoomParkingRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = androidx.room.Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        realDao = db.motoParkDao()

        // Wrap the real DAO to throw only on insertImportMetadata()
        val faultyDao = object : MotoParkDao by realDao {
            override suspend fun insertImportMetadata(entity: com.contextual.navigation.motopark.data.ParkingImportMetadataEntity) {
                throw RuntimeException("Simulated failure while inserting import metadata")
            }(entity: com.contextual.navigation.motopark.data.ParkingImportMetadataEntity) {
                throw RuntimeException("Simulated failure while inserting import metadata")
            }
        }
        repo = RoomParkingRepository(faultyDao)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `upsert persists points but not metadata when metadata insert fails`() = runBlocking {
        // ------------------------------------------------------------------
        // 1️⃣ Prepare a minimal official point
        // ------------------------------------------------------------------
        val point = MotorcycleParkingPoint(
            id = "off_1",
            name = "Teste",
            description = null,
            latitude = -19.9,
            longitude = -43.9,
            address = "Rua X",
            neighborhood = null,
            city = "Belo Horizonte",
            stateCode = "MG",
            parkingType = ParkingType.FREE_PERMANENT,
            sourceType = ParkingSourceType.OFFICIAL,
            sourceName = "Dataset A",
            verificationStatus = ParkingVerificationStatus.OFFICIAL_ACTIVE,
            fieldVerificationState = FieldVerificationState.NOT_RECENTLY_VERIFIED,
            capacity = 2,
            operatingHours = "08:00–18:00",
            operatingDays = "Seg–Sex",
            createdAt = 1_000L,
            updatedAt = 1_000L,
            isActive = true,
            notes = null
        )

        val meta = ParkingImportMetadata(
            originType = ParkingSourceType.OFFICIAL,
            datasetId = "ds_1",
            datasetTitle = "Dataset A",
            resourceId = null,
            resourceName = "resource",
            sourceName = "Dataset A",
            licenseName = null,
            sourcePublishedAt = null,
            importedAt = 2_000L,
            recordCount = 1,
            uniqueLocationCount = 1,
            statusMessage = "ok"
        )
            originType = ParkingSourceType.OFFICIAL,
            datasetId = "ds_1",
            datasetTitle = "Dataset A",
            resourceId = null,
            resourceName = "resource",
            sourceName = "Dataset A",
            licenseName = null,
            sourcePublishedAt = null,
            importTimestamp = 2_000L,
            recordCount = 1,
            uniqueLocationCount = 1,
            statusMessage = "ok"
        )

        // ------------------------------------------------------------------
        // 2️⃣ Execute upsert – expect RuntimeException from the DAO wrapper
        // ------------------------------------------------------------------
        var caught = false
        try {
            repo.upsertImportedDatasetPoints(
                points = listOf(point),
                metadata = meta,
                replaceDatasetId = null
            )
            fail("Expected RuntimeException when inserting import metadata")
        } catch (e: RuntimeException) {
            caught = true
            assertEquals("Simulated failure while inserting import metadata", e.message)
        }
        assertTrue("Exception must have been caught", caught)

        // ------------------------------------------------------------------
        // 3️⃣ Verify DB state after failure
        // ------------------------------------------------------------------
        val persisted = repo.getParkingPointById(point.id)
        assertNotNull("Official point should be persisted despite metadata failure", persisted)

        val metaRecord = repo.getLatestImportMetadata()
        assertNull("Import metadata must NOT be present after failure", metaRecord)
    }
}
