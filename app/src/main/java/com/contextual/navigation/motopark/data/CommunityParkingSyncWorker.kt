package com.contextual.navigation.motopark.data

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.contextual.navigation.data.AppDatabase
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class CommunityParkingSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val dao = AppDatabase.getInstance(applicationContext).motoParkDao()
        val pending = dao.getPendingCommunitySuggestions()
        if (pending.isEmpty()) return Result.success()

        var failed = false
        val remote = SupabaseParkingRepository()
        try {
            for (entity in pending) {
                try {
                    remote.submitCommunityParkingPoint(
                        CommunityParkingPayloadMapper.fromContribution(entity.toDomain())
                    )
                    dao.markCommunitySuggestionSynced(entity.id)
                    Log.i(TAG, "Contribuição ${entity.id} sincronizada.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = true
                    dao.markCommunitySuggestionSyncFailed(entity.id)
                    Log.e(
                        TAG,
                        "Falha ao sincronizar contribuição ${entity.id} (${e.javaClass.simpleName}); detalhes e credenciais omitidos."
                    )
                }
            }
        } finally {
            remote.close()
        }

        return if (failed) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "CommunityParkingSync"
        private const val UNIQUE_WORK_NAME = "ROUTEPRO_COMMUNITY_PARKING_SYNC"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<CommunityParkingSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}
