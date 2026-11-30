package com.contextual.navigation.motopark.geo

import com.contextual.navigation.motopark.domain.CoordinateValidator
import org.locationtech.proj4j.CRSFactory
import org.locationtech.proj4j.CoordinateTransformFactory
import org.locationtech.proj4j.ProjCoordinate

/**
 * Validated geographic WGS84 coordinate pair.
 */
data class Wgs84Coordinate(
    val latitude: Double,
    val longitude: Double
)

/**
 * Parsed WKT POINT geometry values before or after reprojection.
 */
data class RawPointCoordinates(
    val x: Double,
    val y: Double
)

/**
 * Contract for converting projected coordinates (e.g. EPSG:31983) to WGS84 (EPSG:4326).
 */
interface CoordinateConverter {
    fun toWgs84(x: Double, y: Double, sourceEpsg: String = EPSG_SIRGAS_2000_UTM_23S): Wgs84Coordinate?

    companion object {
        const val EPSG_SIRGAS_2000_UTM_23S = "EPSG:31983"
        const val EPSG_WGS84 = "EPSG:4326"
    }
}

/**
 * Precision geodetic coordinate converter backed by LocationTech Proj4J + EPSG registry.
 * Uses official EPSG:31983 (SIRGAS 2000 / UTM zone 23S) transformation to WGS84 (EPSG:4326).
 */
class Proj4jCoordinateConverter : CoordinateConverter {

    private val crsFactory = CRSFactory()
    private val ctFactory = CoordinateTransformFactory()

    private val wgs84Crs by lazy { crsFactory.createFromName(CoordinateConverter.EPSG_WGS84) }
    private val sirgasUtm23SCrs by lazy { crsFactory.createFromName(CoordinateConverter.EPSG_SIRGAS_2000_UTM_23S) }
    private val utm23sToWgs84 by lazy { ctFactory.createTransform(sirgasUtm23SCrs, wgs84Crs) }

    override fun toWgs84(x: Double, y: Double, sourceEpsg: String): Wgs84Coordinate? {
        if (!x.isFinite() || !y.isFinite()) return null

        if (sourceEpsg.equals(CoordinateConverter.EPSG_WGS84, ignoreCase = true)) {
            return if (CoordinateValidator.isValidWgs84(y, x)) {
                Wgs84Coordinate(latitude = y, longitude = x)
            } else {
                null
            }
        }

        // Guard against passing geographic lat/lon values as projected UTM meters
        if (sourceEpsg.equals(CoordinateConverter.EPSG_SIRGAS_2000_UTM_23S, ignoreCase = true)) {
            if (!isPlausibleUtm23SouthMeters(x, y)) {
                return null
            }
        }

        return try {
            val transform = if (sourceEpsg.equals(CoordinateConverter.EPSG_SIRGAS_2000_UTM_23S, ignoreCase = true)) {
                utm23sToWgs84
            } else {
                val src = crsFactory.createFromName(sourceEpsg)
                ctFactory.createTransform(src, wgs84Crs)
            }

            val input = ProjCoordinate(x, y)
            val output = ProjCoordinate()
            transform.transform(input, output)

            val lat = output.y
            val lon = output.x
            if (CoordinateValidator.isValidWgs84(lat, lon)) {
                Wgs84Coordinate(latitude = lat, longitude = lon)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val WKT_POINT_REGEX = Regex(
            """^\s*POINT(?:\s+Z|\s+M|\s+ZM)?\s*\(\s*([+-]?\d+(?:\.\d+)?)\s+([+-]?\d+(?:\.\d+)?)(?:\s+[+-]?\d+(?:\.\d+)?)?\s*\)\s*$""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Parses WKT geometry string like `POINT (611149.57 7796793.31)`.
         */
        fun parseWktPoint(wkt: String?): RawPointCoordinates? {
            if (wkt.isNullOrBlank()) return null
            val match = WKT_POINT_REGEX.matchEntire(wkt.trim()) ?: return null
            val x = match.groupValues[1].toDoubleOrNull() ?: return null
            val y = match.groupValues[2].toDoubleOrNull() ?: return null
            if (!x.isFinite() || !y.isFinite()) return null
            return RawPointCoordinates(x = x, y = y)
        }

        /**
         * Sanity check for UTM Zone 23S projected coordinates in meters:
         * Easting normally in [160_000..840_000], Southern Hemisphere Northing in [6_000_000..10_000_000].
         */
        fun isPlausibleUtm23SouthMeters(easting: Double, northing: Double): Boolean {
            return easting in 100_000.0..900_000.0 && northing in 5_000_000.0..10_000_000.0
        }
    }
}
