package com.contextual.navigation.motopark.importer

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.contextual.navigation.data.AppDatabase
import com.contextual.navigation.motopark.data.MotoParkPreferences
import com.contextual.navigation.motopark.data.RoomParkingRepository
import java.util.concurrent.TimeUnit

/**
 * Low-frequency background worker (every 7 days, connected network only) to refresh
 * PBH official motorcycle parking data without hammering dados.pbh.gov.br.
 */
class MotoParkSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val db = AppDatabase.getInstance(applicationContext)
            val repository = RoomParkingRepository(db.motoParkDao())
            val preferences = MotoParkPreferences(applicationContext)
            val service = PbhOpenDataService(applicationContext, repository, preferences)

            when (val outcome = service.syncFromPbhPortal(forceRefresh = false)) {
                is ParkingImportOutcome.Success -> {
                    Log.d(TAG, "MotoPark sync ok: ${outcome.importedPointsCount} pontos")
                    Result.success()
                }
                is ParkingImportOutcome.Failure -> {
                    Log.w(TAG, "MotoPark sync fallback/retry: ${outcome.message}")
                    Result.retry()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erro inesperado no MotoParkSyncWorker", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "MotoParkSyncWorker"
        private const val UNIQUE_WORK_NAME = "ROUTEPRO_MOTOPARK_PBH_SYNC"

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<MotoParkSyncWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
