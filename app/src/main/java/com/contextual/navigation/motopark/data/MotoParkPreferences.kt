package com.contextual.navigation.motopark.data

import android.content.Context
import android.content.SharedPreferences
import com.contextual.navigation.motopark.domain.CityViewportConfig
import com.contextual.navigation.motopark.geo.MotoParkMapProviders
import com.contextual.navigation.navigation.ExternalNavigationApp
import java.util.UUID

/**
 * Local-only settings and lightweight sync state for Moto Park & RoutePro external navigation.
 * Stores no personal user identifiers beyond a random local pseudonym UUID for contribution rows.
 */
class MotoParkPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getInitialCityViewport(): CityViewportConfig {
        val cityId = prefs.getString(KEY_CITY_ID, CityViewportConfig.BELO_HORIZONTE.cityId)
            ?: CityViewportConfig.BELO_HORIZONTE.cityId
        val cityName = prefs.getString(KEY_CITY_NAME, CityViewportConfig.BELO_HORIZONTE.cityName)
            ?: CityViewportConfig.BELO_HORIZONTE.cityName
        val stateCode = prefs.getString(KEY_STATE_CODE, CityViewportConfig.BELO_HORIZONTE.stateCode)
            ?: CityViewportConfig.BELO_HORIZONTE.stateCode
        val lat = prefs.getFloat(KEY_CITY_LAT, CityViewportConfig.BELO_HORIZONTE.centerLatitude.toFloat()).toDouble()
        val lon = prefs.getFloat(KEY_CITY_LON, CityViewportConfig.BELO_HORIZONTE.centerLongitude.toFloat()).toDouble()
        val zoom = prefs.getFloat(KEY_CITY_ZOOM, CityViewportConfig.BELO_HORIZONTE.defaultZoom.toFloat()).toDouble()
        return CityViewportConfig(
            cityId = cityId,
            cityName = cityName,
            stateCode = stateCode,
            centerLatitude = lat,
            centerLongitude = lon,
            defaultZoom = zoom
        )
    }

    fun setInitialCityViewport(config: CityViewportConfig) {
        prefs.edit()
            .putString(KEY_CITY_ID, config.cityId)
            .putString(KEY_CITY_NAME, config.cityName)
            .putString(KEY_STATE_CODE, config.stateCode)
            .putFloat(KEY_CITY_LAT, config.centerLatitude.toFloat())
            .putFloat(KEY_CITY_LON, config.centerLongitude.toFloat())
            .putFloat(KEY_CITY_ZOOM, config.defaultZoom.toFloat())
            .apply()
    }

    fun getPreferredNavigationApp(): ExternalNavigationApp {
        val raw = prefs.getString(KEY_NAV_APP, ExternalNavigationApp.ASK.name)
        return runCatching { ExternalNavigationApp.valueOf(raw ?: ExternalNavigationApp.ASK.name) }
            .getOrDefault(ExternalNavigationApp.ASK)
    }

    fun setPreferredNavigationApp(app: ExternalNavigationApp) {
        prefs.edit().putString(KEY_NAV_APP, app.name).apply()
    }

    fun getLastPbhSyncCheckMillis(): Long = prefs.getLong(KEY_LAST_PBH_CHECK_MS, 0L)

    fun setLastPbhSyncCheckMillis(timestampMs: Long) {
        prefs.edit().putLong(KEY_LAST_PBH_CHECK_MS, timestampMs).apply()
    }

    fun getLastPbhResourceHash(): String? = prefs.getString(KEY_LAST_PBH_HASH, null)

    fun setLastPbhResourceHash(hash: String?) {
        prefs.edit().putString(KEY_LAST_PBH_HASH, hash).apply()
    }

    fun getMapProviderId(): String {
        return prefs.getString(KEY_MAP_PROVIDER_ID, MotoParkMapProviders.OSM_STANDARD.id)
            ?: MotoParkMapProviders.OSM_STANDARD.id
    }

    fun setMapProviderId(id: String) {
        prefs.edit().putString(KEY_MAP_PROVIDER_ID, id).apply()
    }

    fun getCustomTileUrl(): String {
        return prefs.getString(KEY_CUSTOM_TILE_URL, "") ?: ""
    }

    fun setCustomTileUrl(url: String) {
        prefs.edit().putString(KEY_CUSTOM_TILE_URL, url.trim()).apply()
    }

    fun getOrCreateLocalPseudonymId(): String {
        val existing = prefs.getString(KEY_PSEUDONYM_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = "local_${UUID.randomUUID().toString().take(12)}"
        prefs.edit().putString(KEY_PSEUDONYM_ID, generated).apply()
        return generated
    }

    fun getOrCreateCommunityDevicePseudonym(): String {
        val existing = prefs.getString(KEY_COMMUNITY_DEVICE_PSEUDONYM, null)
        val validExisting = existing?.let {
            runCatching { UUID.fromString(it).toString() }.getOrNull()
        }
        if (validExisting != null) return validExisting

        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_COMMUNITY_DEVICE_PSEUDONYM, generated).apply()
        return generated
    }

    companion object {
        private const val PREFS_NAME = "routepro_motopark_prefs"
        private const val KEY_CITY_ID = "city_id"
        private const val KEY_CITY_NAME = "city_name"
        private const val KEY_STATE_CODE = "state_code"
        private const val KEY_CITY_LAT = "city_lat"
        private const val KEY_CITY_LON = "city_lon"
        private const val KEY_CITY_ZOOM = "city_zoom"
        private const val KEY_NAV_APP = "preferred_external_nav_app"
        private const val KEY_LAST_PBH_CHECK_MS = "last_pbh_sync_check_ms"
        private const val KEY_LAST_PBH_HASH = "last_pbh_resource_hash"
        private const val KEY_MAP_PROVIDER_ID = "map_provider_id"
        private const val KEY_CUSTOM_TILE_URL = "custom_tile_url"
        private const val KEY_PSEUDONYM_ID = "local_device_pseudonym_id"
        private const val KEY_COMMUNITY_DEVICE_PSEUDONYM = "community_device_pseudonym_uuid"
    }
}
