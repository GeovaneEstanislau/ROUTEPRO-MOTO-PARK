package com.contextual.navigation.motopark

import androidx.test.core.app.ApplicationProvider
import com.contextual.navigation.data.AppDatabase
import com.contextual.navigation.motopark.importer.ParkingCsvImporter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParkingCsvImporterTest {

    @Test
    fun importCsv_firstRunInsertsPoints_and_secondRunIsIdempotentWithZeroChanges() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = AppDatabase.getInstance(context)
        val dao = db.motoParkDao()

        assertEquals(0, dao.countParkingPoints())

        // 1. Primeira importação do asset real
        val firstResult = ParkingCsvImporter.importCsv(context)

        assertNull(firstResult.error)
        assertEquals(89, firstResult.totalRows)
        assertEquals(89, firstResult.validRows)
        assertEquals(0, firstResult.skippedInvalidRows)
        assertTrue(firstResult.duplicateRulesMerged > 0)

        val expectedUniqueCount = firstResult.validRows - firstResult.duplicateRulesMerged
        assertEquals(expectedUniqueCount, firstResult.insertedOrUpdatedPoints)
        assertEquals(expectedUniqueCount, dao.countParkingPoints())

        val firstPoints = dao.getAllParkingPoints()
        assertEquals(expectedUniqueCount, firstPoints.size)
        assertEquals(expectedUniqueCount, firstPoints.map { it.id }.toSet().size)

        val metaAfterFirst = dao.getLatestImportMetadata()
        assertEquals(expectedUniqueCount, metaAfterFirst?.uniqueLocationCount)

        // Garante timestamp distinto para o ID de metadados na segunda importação
        Thread.sleep(5)

        // 2. Segunda importação consecutiva do mesmo asset
        val secondResult = ParkingCsvImporter.importCsv(context)

        assertNull(secondResult.error)
        assertEquals(89, secondResult.totalRows)
        assertEquals(89, secondResult.validRows)
        assertEquals(0, secondResult.insertedOrUpdatedPoints)
        assertEquals(expectedUniqueCount, dao.countParkingPoints())

        val secondPoints = dao.getAllParkingPoints()
        assertEquals(firstPoints, secondPoints)
    }
}
