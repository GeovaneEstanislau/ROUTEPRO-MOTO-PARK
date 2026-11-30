package com.contextual.navigation.logic

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.tileprovider.cachemanager.CacheManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * WORKER DE CACHE OFFLINE - Orvio Evolution
 * Requisito: Baixa mapas em um raio de 50km quando carregando + WiFi.
 */
class MapCacheWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val tag = "MapCacheWorker"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            Log.d(tag, "Iniciando pré-carregamento de mapas (Raio 50km)...")

            val center = GeoPoint(-23.5505, -46.6333) 
            val offset = 0.45 
            val boundingBox = BoundingBox(
                center.latitude + offset, center.longitude + offset,
                center.latitude - offset, center.longitude - offset
            )

            val mapView = MapView(applicationContext)
            val cacheManager = CacheManager(mapView)

            for (zoom in 12..17) {
                Log.d(tag, "Baixando tiles para zoom $zoom...")
                cacheManager.downloadAreaAsyncNoUI(applicationContext, boundingBox, zoom, zoom, object : CacheManager.CacheManagerCallback {
                    override fun onTaskComplete() { Log.d(tag, "Zoom $zoom concluído.") }
                    override fun onTaskFailed(errors: Int) { Log.e(tag, "Falha no zoom $zoom: $errors erros.") }
                    override fun updateProgress(progress: Int, currentZoomLevel: Int, tileCount: Int, totalTiles: Int) {}
                    override fun downloadStarted() {}
                    override fun setPossibleTilesInArea(total: Int) {}
                })
            }

            Result.success()
        } catch (e: Exception) {
            Log.e(tag, "Erro no cache de mapa: ${e.message}")
            Result.retry()
        }
    }
}
