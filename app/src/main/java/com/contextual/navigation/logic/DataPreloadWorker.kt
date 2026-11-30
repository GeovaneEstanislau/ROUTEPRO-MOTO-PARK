package com.contextual.navigation.logic

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.contextual.navigation.data.AppDatabase
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Worker responsible for pre-loading safety data (Blackspots, Urban Events)
 * when the device is on WiFi and Charging.
 */
class DataPreloadWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Log.d("ORVIO_WORKER", "Starting background data preload...")
            
            val db = AppDatabase.getInstance(applicationContext)
            val dao = db.navigationDao()
            
            // 1. Sync Blackspots from global DB (Mocking API call)
            // In a real scenario, this would call Supabase or a specialized security API
            syncGlobalSafetyData(dao)
            
            // 2. Prune old local alerts (Mocking expiration window)
            val now = System.currentTimeMillis()
            dao.clearExpiredHotspots(now)
            dao.clearExpiredExternalEvents(now)

            
            Log.d("ORVIO_WORKER", "Data preload completed successfully.")
            Result.success()
        } catch (e: Exception) {
            Log.e("ORVIO_WORKER", "Error preloading data", e)
            Result.retry()
        }
    }

    private suspend fun syncGlobalSafetyData(dao: com.contextual.navigation.data.NavigationDao) {
        // Here we would fetch data from 'safety_events' on Supabase
        // and save it locally for offline routing.
        // For the Beta, we'll assume the ExternalDataIntegrator already does some of this,
        // but this worker ensures it happens even when the app is closed.
    }
}
