package com.contextual.navigation.motopark.geo

import android.content.Context
import android.content.SharedPreferences
import com.contextual.navigation.BuildConfig
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex

/**
 * Abstraction for map tile providers so Moto Park can swap tile servers or map SDKs
 * (e.g. MapLibre vector tiles or a dedicated commercial/self-hosted tile service)
 * without refactoring domain, repository, or screen state.
 */
data class MapTileProviderSpec(
    val id: String,
    val displayName: String,
    val attribution: String,
    val licenseNote: String,
    val supportsFullOffline: Boolean,
    val baseUrls: List<String>,
    val minZoom: Int,
    val maxZoom: Int,
    val tileSizePx: Int = 256,
    val fileExtension: String = ".png"
)

/**
 * Central provider registry and OSM Tile Usage Policy compliance guardrails.
 */
object MotoParkMapProviders {

    val OSM_STANDARD = MapTileProviderSpec(
        id = "osm_standard",
        displayName = "OpenStreetMap (OSMF)",
        attribution = "© OpenStreetMap contributors (ODbL)",
        licenseNote = "Uso limitado pela OSMF Tile Usage Policy. Cache local apenas de tiles visualizados; download em massa desativado.",
        supportsFullOffline = false,
        baseUrls = listOf("https://tile.openstreetmap.org/"),
        minZoom = 3,
        maxZoom = 19
    )

    /**
     * Placeholder template for future commercial or self-hosted raster/vector tile server.
     * When configured with a custom server URL, Moto Park can switch seamlessly.
     */
    fun buildCustomRasterSpec(
        id: String,
        displayName: String,
        urlTemplateBase: String,
        attribution: String
    ): MapTileProviderSpec = MapTileProviderSpec(
        id = id,
        displayName = displayName,
        attribution = attribution,
        licenseNote = "Servidor de tiles configurável.",
        supportsFullOffline = false,
        baseUrls = listOf(urlTemplateBase),
        minZoom = 3,
        maxZoom = 19
    )

    /**
     * Configures osmdroid responsibly with explicit app User-Agent and bounded disk cache,
     * adhering to OpenStreetMap Foundation Tile Usage Policy.
     */
    fun configureOsmdroid(context: Context, prefs: SharedPreferences) {
        val config = Configuration.getInstance()
        config.load(context.applicationContext, prefs)
        config.userAgentValue = "RoutePro-MotoPark/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})"
        // Reasonable cache limits for previously viewed tiles without bulk scraping
        config.tileFileSystemCacheMaxBytes = 64L * 1024L * 1024L
        config.tileFileSystemCacheTrimBytes = 48L * 1024L * 1024L
        // Polite concurrent download threads to avoid hammering public tile servers
        config.tileDownloadThreads = 2.toShort()
        config.tileDownloadMaxQueueSize = 16.toShort()
    }

    fun toOsmdroidTileSource(spec: MapTileProviderSpec): OnlineTileSourceBase {
        if (spec.id == OSM_STANDARD.id) {
            return TileSourceFactory.MAPNIK
        }
        return object : OnlineTileSourceBase(
            spec.id,
            spec.minZoom,
            spec.maxZoom,
            spec.tileSizePx,
            spec.fileExtension,
            spec.baseUrls.toTypedArray(),
            spec.attribution
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                val z = MapTileIndex.getZoom(pMapTileIndex)
                val x = MapTileIndex.getX(pMapTileIndex)
                val y = MapTileIndex.getY(pMapTileIndex)
                val base = baseUrl.trimEnd('/')
                return "$base/$z/$x/$y$mImageFilenameEnding"
            }
        }
    }
}
