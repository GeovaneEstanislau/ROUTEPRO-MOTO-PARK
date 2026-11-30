package com.contextual.navigation.navigation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.contextual.navigation.motopark.domain.CoordinateValidator

/**
 * Supported external turn-by-turn navigation targets.
 */
enum class ExternalNavigationApp(val labelPt: String) {
    ASK("Perguntar ao navegar"),
    GOOGLE_MAPS("Google Maps"),
    WAZE("Waze")
}

/**
 * Target destination payload shared across RoutePro Deliveries and Moto Park.
 */
data class NavigationTarget(
    val label: String,
    val latitude: Double?,
    val longitude: Double?,
    val structuredAddress: String?
)

/**
 * Result describing how navigation or share was dispatched.
 */
sealed class NavigationDispatchResult {
    data class Launched(val appUsed: String) : NavigationDispatchResult()
    data class Failed(val reason: String) : NavigationDispatchResult()
}

/**
 * Unified external navigation & sharing launcher shared between Deliveries and Moto Park.
 * Uses Android intents / deep links with safe browser fallbacks when native apps are absent.
 */
object ExternalNavigationLauncher {

    private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
    private const val WAZE_PACKAGE = "com.waze"

    fun isGoogleMapsInstalled(context: Context): Boolean = isPackageInstalled(context, GOOGLE_MAPS_PACKAGE)

    fun isWazeInstalled(context: Context): Boolean = isPackageInstalled(context, WAZE_PACKAGE)

    fun launchGoogleMaps(context: Context, target: NavigationTarget): NavigationDispatchResult {
        val hasCoords = CoordinateValidator.isValidWgs84(target.latitude, target.longitude)
        val query = when {
            hasCoords -> "${target.latitude},${target.longitude}"
            !target.structuredAddress.isNullOrBlank() -> Uri.encode(target.structuredAddress)
            else -> return NavigationDispatchResult.Failed("Destino sem coordenadas ou endereço válido.")
        }

        val nativeUri = if (hasCoords) {
            Uri.parse("google.navigation:q=$query&mode=d")
        } else {
            Uri.parse("google.navigation:q=$query&mode=d")
        }

        val nativeIntent = Intent(Intent.ACTION_VIEW, nativeUri).apply {
            setPackage(GOOGLE_MAPS_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (isGoogleMapsInstalled(context) && canResolve(context, nativeIntent)) {
            return runCatching {
                context.startActivity(nativeIntent)
                NavigationDispatchResult.Launched("Google Maps")
            }.getOrElse {
                launchGoogleMapsWebFallback(context, target, hasCoords)
            }
        }

        return launchGoogleMapsWebFallback(context, target, hasCoords)
    }

    fun launchWaze(context: Context, target: NavigationTarget): NavigationDispatchResult {
        val hasCoords = CoordinateValidator.isValidWgs84(target.latitude, target.longitude)
        val wazeUrl = when {
            hasCoords -> "https://waze.com/ul?ll=${target.latitude},${target.longitude}&navigate=yes"
            !target.structuredAddress.isNullOrBlank() ->
                "https://waze.com/ul?q=${Uri.encode(target.structuredAddress)}&navigate=yes"
            else -> return NavigationDispatchResult.Failed("Destino sem coordenadas ou endereço válido.")
        }

        val uri = Uri.parse(wazeUrl)
        val wazeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage(WAZE_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (isWazeInstalled(context) && canResolve(context, wazeIntent)) {
            return runCatching {
                context.startActivity(wazeIntent)
                NavigationDispatchResult.Launched("Waze")
            }.getOrElse {
                launchBrowserFallback(context, uri, "Waze (navegador)")
            }
        }

        return launchBrowserFallback(context, uri, "Waze (navegador)")
    }

    fun launchWithGeoChooser(context: Context, target: NavigationTarget): NavigationDispatchResult {
        val hasCoords = CoordinateValidator.isValidWgs84(target.latitude, target.longitude)
        val geoUri = when {
            hasCoords -> {
                val encodedLabel = Uri.encode(target.label)
                Uri.parse("geo:${target.latitude},${target.longitude}?q=${target.latitude},${target.longitude}($encodedLabel)")
            }
            !target.structuredAddress.isNullOrBlank() -> {
                Uri.parse("geo:0,0?q=${Uri.encode(target.structuredAddress)}")
            }
            else -> return NavigationDispatchResult.Failed("Destino sem coordenadas ou endereço válido.")
        }

        val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return if (canResolve(context, geoIntent)) {
            val chooser = Intent.createChooser(geoIntent, "Navegar com").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(chooser)
                NavigationDispatchResult.Launched("Seletor de mapas")
            }.getOrElse {
                launchGoogleMapsWebFallback(context, target, hasCoords)
            }
        } else {
            launchGoogleMapsWebFallback(context, target, hasCoords)
        }
    }

    fun shareLocation(
        context: Context,
        title: String,
        address: String,
        latitude: Double?,
        longitude: Double?,
        extraNote: String? = null
    ): Boolean {
        val hasCoords = CoordinateValidator.isValidWgs84(latitude, longitude)
        val text = buildString {
            append(title)
            if (address.isNotBlank()) {
                append("\nEndereço: ").append(address)
            }
            if (!extraNote.isNullOrBlank()) {
                append("\n").append(extraNote)
            }
            if (hasCoords) {
                append("\nMapa: https://www.openstreetmap.org/?mlat=")
                    .append(latitude)
                    .append("&mlon=")
                    .append(longitude)
                    .append("#map=18/")
                    .append(latitude)
                    .append("/")
                    .append(longitude)
            }
        }

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(sendIntent, "Compartilhar estacionamento").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun launchGoogleMapsWebFallback(
        context: Context,
        target: NavigationTarget,
        hasCoords: Boolean
    ): NavigationDispatchResult {
        val destParam = if (hasCoords) {
            "${target.latitude},${target.longitude}"
        } else {
            Uri.encode(target.structuredAddress.orEmpty())
        }
        val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$destParam&travelmode=driving")
        return launchBrowserFallback(context, uri, "Google Maps (navegador)")
    }

    private fun launchBrowserFallback(
        context: Context,
        uri: Uri,
        label: String
    ): NavigationDispatchResult {
        val webIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (canResolve(context, webIntent)) {
            runCatching {
                context.startActivity(webIntent)
                NavigationDispatchResult.Launched(label)
            }.getOrElse { e ->
                NavigationDispatchResult.Failed("Não foi possível abrir o navegador: ${e.message}")
            }
        } else {
            NavigationDispatchResult.Failed("Nenhum aplicativo de mapas ou navegador disponível neste dispositivo.")
        }
    }

    private fun canResolve(context: Context, intent: Intent): Boolean {
        return intent.resolveActivity(context.packageManager) != null
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
