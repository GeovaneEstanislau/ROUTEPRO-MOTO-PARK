package com.contextual.navigation.logic

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.ListenableWorker.Result
import java.io.File

/**
 * Worker para upload assíncrono de evidências apenas em Wi-Fi.
 */
class EvidenceUploadWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val filePath = inputData.getString("FILE_PATH") ?: return Result.failure()
        val file = File(filePath)

        if (!file.exists()) return Result.failure()

        return try {
            // SIMULAÇÃO DE UPLOAD PARA O SERVIDOR
            Log.d("EvidenceWorker", "Iniciando upload da evidência: ${file.name}")
            
            // Aqui entraria a chamada de rede (Retrofit/Ktor) para enviar o arquivo e o hash.
            kotlinx.coroutines.delay(2000) 

            Log.d("EvidenceWorker", "Upload concluído com sucesso.")
            Result.success()
        } catch (e: Exception) {
            Log.e("EvidenceWorker", "Falha no upload", e)
            Result.retry()
        }
    }
}
