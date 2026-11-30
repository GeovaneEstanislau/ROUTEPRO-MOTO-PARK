package com.contextual.navigation.logic

import android.content.Context
import androidx.camera.video.*
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Módulo de Registro de Evidências Legais com suporte a CameraX e Integridade SHA-256.
 */
class EvidenceRecorder(private val context: Context) {

    private var recording: Recording? = null
    var isRecording = false
        private set

    val videoCapture: VideoCapture<Recorder> by lazy {
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(Quality.LOWEST))
            .build()
        VideoCapture.withOutput(recorder)
    }

    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    data class Evidence(
        val sessionId: String,
        val filePath: String,
        val location: String,
        val timestamp: Date,
        var hash: String? = null
    )

    fun startRecording(sessionId: String, locationStr: String, onVideoSaved: (Evidence) -> Unit) {
        if (isRecording) return
        
        val name = "EVIDENCE_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())}.mp4"
        val videoFile = File(context.getExternalFilesDir(null), name)
        
        val outputOptions = FileOutputOptions.Builder(videoFile).build()

        isRecording = true
        recording = videoCapture.output
            .prepareRecording(context, outputOptions)
            .start(ContextCompat.getMainExecutor(context)) { recordEvent ->
                if (recordEvent is VideoRecordEvent.Finalize) {
                    isRecording = false
                    if (!recordEvent.hasError()) {
                        // Processa hash em background para não travar a UI
                        cameraExecutor.execute {
                            val evidence = generateEvidence(sessionId, videoFile, locationStr)
                            onVideoSaved(evidence)
                        }
                    }
                }
            }
    }

    fun stopRecording() {
        recording?.stop()
        recording = null
        isRecording = false
    }

    /**
     * Gera evidência com Hash SHA-256 via Streaming (Otimizado para arquivos grandes)
     */
    private fun generateEvidence(sessionId: String, file: File, loc: String): Evidence {
        val evidence = Evidence(sessionId, file.absolutePath, loc, Date())
        
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8192)
            FileInputStream(file).use { input ->
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            val hashBytes = digest.digest()
            evidence.hash = hashBytes.joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            evidence.hash = "ERROR_HASHING"
        }
        
        return evidence
    }

    /**
     * Remove vídeos com mais de X dias para liberar espaço.
     */
    fun cleanOldEvidences(days: Int = 3) {
        val dir = context.getExternalFilesDir(null)
        val cutoff = System.currentTimeMillis() - (days * 24 * 60 * 60 * 1000L)
        dir?.listFiles { file -> file.lastModified() < cutoff }?.forEach { it.delete() }
    }
}
