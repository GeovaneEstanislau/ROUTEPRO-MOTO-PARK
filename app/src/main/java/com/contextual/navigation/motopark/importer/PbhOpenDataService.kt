package com.contextual.navigation.motopark.importer

import android.content.Context
import android.net.Uri
import android.util.Log
import com.contextual.navigation.BuildConfig
import com.contextual.navigation.motopark.data.MotoParkPreferences
import com.contextual.navigation.motopark.data.ParkingRepository
import com.contextual.navigation.motopark.domain.ParkingImportMetadata
import com.contextual.navigation.motopark.domain.ParkingSourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Outcome of an official seed, remote PBH CKAN sync, or manual CSV import.
 */
sealed class ParkingImportOutcome {
    data class Success(
        val importedPointsCount: Int,
        val metadata: ParkingImportMetadata,
        val fromCacheOrSnapshot: Boolean,
        val skippedUnchanged: Boolean = false
    ) : ParkingImportOutcome()

    data class Failure(
        val message: String,
        val cause: Throwable? = null
    ) : ParkingImportOutcome()
}

/**
 * Coordinates official PBH Open Data Portal (CKAN) queries, bundled snapshot seeding,
 * and manual CSV imports with strict rate limiting and zero excessive requests.
 */
class PbhOpenDataService(
    private val context: Context,
    private val repository: ParkingRepository,
    private val preferences: MotoParkPreferences,
    private val parser: PbhMotofreteCsvParser = PbhMotofreteCsvParser()
) {

    /**
     * Ensures the local database has at least the verified bundled PBH snapshot
     * so Moto Park operates immediately even offline or on first launch.
     */
    suspend fun ensureBundledSeedImported(): ParkingImportOutcome = withContext(Dispatchers.IO) {
        val existingOfficialCount = repository.countOfficialPoints()
        if (existingOfficialCount > 0) {
            val latest = repository.getLatestImportMetadata()
            if (latest != null) {
                return@withContext ParkingImportOutcome.Success(
                    importedPointsCount = existingOfficialCount,
                    metadata = latest,
                    fromCacheOrSnapshot = true,
                    skippedUnchanged = true
                )
            }
        }

        return@withContext try {
            context.assets.open(BUNDLED_ASSET_PATH).use { stream ->
                val result = parser.parse(
                    inputStream = stream,
                    sourceContext = PbhMotofreteCsvParser.ImportSourceContext(
                        datasetId = PbhMotofreteCsvParser.DATASET_ID_PBH_MOTOFRETE,
                        datasetTitle = "Estacionamento Público Motofrete",
                        resourceId = BUNDLED_RESOURCE_ID,
                        resourceName = BUNDLED_RESOURCE_NAME,
                        sourceName = "PBH / BHTrans / Prodabel (Snapshot embarcado)",
                        licenseName = "Creative Commons Attribution (CC BY)",
                        sourcePublishedAt = BUNDLED_PUBLISHED_AT,
                        originType = ParkingSourceType.OFFICIAL
                    )
                )
                if (result.points.isEmpty()) {
                    ParkingImportOutcome.Failure("Falha ao ler base inicial embarcada da PBH.")
                } else {
                    repository.upsertImportedDatasetPoints(
                        points = result.points,
                        metadata = result.metadata,
                        replaceDatasetId = PbhMotofreteCsvParser.DATASET_ID_PBH_MOTOFRETE
                    )
                    ParkingImportOutcome.Success(
                        importedPointsCount = result.points.size,
                        metadata = result.metadata,
                        fromCacheOrSnapshot = true
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao carregar snapshot PBH embarcado", e)
            ParkingImportOutcome.Failure("Erro ao inicializar dados locais: ${e.message}", e)
        }
    }

    /**
     * Checks dados.pbh.gov.br CKAN API for the latest CSV resource.
     * Respects a minimum 24h cooldown unless [forceRefresh] is explicitly requested by the user.
     */
    suspend fun syncFromPbhPortal(forceRefresh: Boolean = false): ParkingImportOutcome =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val lastCheck = preferences.getLastPbhSyncCheckMillis()
            if (!forceRefresh && (now - lastCheck) < MIN_SYNC_INTERVAL_MS) {
                val latest = repository.getLatestImportMetadata()
                if (latest != null) {
                    return@withContext ParkingImportOutcome.Success(
                        importedPointsCount = latest.uniqueLocationCount,
                        metadata = latest,
                        fromCacheOrSnapshot = true,
                        skippedUnchanged = true
                    )
                }
            }

            try {
                val packageJson = fetchJson(CKAN_PACKAGE_SHOW_URL)
                if (!packageJson.optBoolean("success", false)) {
                    return@withContext ParkingImportOutcome.Failure(
                        "Portal PBH retornou resposta inválida ao consultar dataset."
                    )
                }

                val resultObj = packageJson.getJSONObject("result")
                val datasetTitle = resultObj.optString("title", "Estacionamento Público Motofrete")
                val licenseTitle = resultObj.optString("license_title", "Creative Commons Attribution")
                val resources = resultObj.getJSONArray("resources")

                var bestCsv: JSONObject? = null
                var bestModified = ""
                for (i in 0 until resources.length()) {
                    val res = resources.getJSONObject(i)
                    if (res.optString("format").equals("CSV", ignoreCase = true) &&
                        res.optString("state", "active").equals("active", ignoreCase = true)
                    ) {
                        val modified = res.optString("last_modified", res.optString("created", ""))
                        if (bestCsv == null || modified > bestModified) {
                            bestCsv = res
                            bestModified = modified
                        }
                    }
                }

                val csvRes = bestCsv
                    ?: return@withContext ParkingImportOutcome.Failure("Nenhum recurso CSV encontrado no portal da PBH.")

                val resourceId = csvRes.optString("id")
                val resourceName = csvRes.optString("name", "pbh_motofrete.csv")
                val resourceUrl = csvRes.optString("url")
                val resourceHash = csvRes.optString("hash").takeIf { it.isNotBlank() }
                val publishedAt = bestModified.ifBlank { resultObj.optString("metadata_modified") }

                preferences.setLastPbhSyncCheckMillis(now)

                // Avoid re-downloading / overwriting if exact same resource hash is already imported
                val previousHash = preferences.getLastPbhResourceHash()
                val existingOfficialCount = repository.countOfficialPoints()
                if (!forceRefresh && resourceHash != null && resourceHash == previousHash && existingOfficialCount > 0) {
                    val latest = repository.getLatestImportMetadata()
                    if (latest != null) {
                        return@withContext ParkingImportOutcome.Success(
                            importedPointsCount = latest.uniqueLocationCount,
                            metadata = latest,
                            fromCacheOrSnapshot = true,
                            skippedUnchanged = true
                        )
                    }
                }

                if (resourceUrl.isBlank() || !resourceUrl.startsWith("https://")) {
                    return@withContext ParkingImportOutcome.Failure("URL de download do CSV da PBH inválida.")
                }

                val csvText = downloadText(resourceUrl)
                val parseResult = parser.parseText(
                    rawCsv = csvText,
                    sourceContext = PbhMotofreteCsvParser.ImportSourceContext(
                        datasetId = PbhMotofreteCsvParser.DATASET_ID_PBH_MOTOFRETE,
                        datasetTitle = datasetTitle,
                        resourceId = resourceId,
                        resourceName = resourceName,
                        sourceName = "PBH / BHTrans / Prodabel",
                        licenseName = licenseTitle,
                        sourcePublishedAt = publishedAt,
                        originType = ParkingSourceType.OFFICIAL
                    ),
                    importedAtMillis = now
                )

                if (parseResult.points.isEmpty()) {
                    return@withContext ParkingImportOutcome.Failure(
                        "CSV baixado da PBH não continha coordenadas válidas."
                    )
                }

                repository.upsertImportedDatasetPoints(
                    points = parseResult.points,
                    metadata = parseResult.metadata,
                    replaceDatasetId = PbhMotofreteCsvParser.DATASET_ID_PBH_MOTOFRETE
                )
                preferences.setLastPbhResourceHash(resourceHash)

                ParkingImportOutcome.Success(
                    importedPointsCount = parseResult.points.size,
                    metadata = parseResult.metadata,
                    fromCacheOrSnapshot = false
                )
            } catch (e: Exception) {
                Log.w(TAG, "Falha ao sincronizar com Portal PBH: ${e.message}")
                ParkingImportOutcome.Failure(
                    "Sem conexão ou falha ao consultar Portal PBH. Exibindo dados salvos localmente.",
                    e
                )
            }
        }

    /**
     * Imports a user-selected local CSV file via Storage Access Framework URI.
     */
    suspend fun importManualCsvUri(uri: Uri, displayName: String? = null): ParkingImportOutcome =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    importManualCsvStream(
                        inputStream = stream,
                        resourceName = displayName ?: uri.lastPathSegment ?: "importacao_manual.csv"
                    )
                } ?: ParkingImportOutcome.Failure("Não foi possível abrir o arquivo selecionado.")
            } catch (e: Exception) {
                Log.e(TAG, "Erro na importação manual de CSV", e)
                ParkingImportOutcome.Failure("Falha ao importar CSV manual: ${e.message}", e)
            }
        }

    suspend fun importManualCsvStream(
        inputStream: InputStream,
        resourceName: String
    ): ParkingImportOutcome = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val result = parser.parse(
            inputStream = inputStream,
            sourceContext = PbhMotofreteCsvParser.ImportSourceContext(
                datasetId = "manual_${now}",
                datasetTitle = "Importação manual CSV",
                resourceId = null,
                resourceName = resourceName,
                sourceName = "Importação manual ($resourceName)",
                licenseName = null,
                sourcePublishedAt = null,
                originType = ParkingSourceType.MANUAL_IMPORT
            ),
            importedAtMillis = now
        )

        if (result.points.isEmpty()) {
            return@withContext ParkingImportOutcome.Failure(result.metadata.statusMessage)
        }

        repository.upsertImportedDatasetPoints(
            points = result.points,
            metadata = result.metadata,
            replaceDatasetId = null
        )

        ParkingImportOutcome.Success(
            importedPointsCount = result.points.size,
            metadata = result.metadata,
            fromCacheOrSnapshot = false
        )
    }

    private fun fetchJson(urlStr: String): JSONObject {
        val body = downloadText(urlStr)
        return JSONObject(body)
    }

    private fun downloadText(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty(
                "User-Agent",
                "RoutePro-MotoPark/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})"
            )
            setRequestProperty("Accept", "application/json, text/csv;q=0.9, */*;q=0.8")
        }
        return try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode} ao acessar $urlStr")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val TAG = "PbhOpenDataService"
        const val CKAN_PACKAGE_SHOW_URL =
            "https://dados.pbh.gov.br/api/3/action/package_show?id=estacionamento-publico-motofrete"
        const val BUNDLED_ASSET_PATH = "motopark/pbh_motofrete_20261103.csv"
        const val BUNDLED_RESOURCE_ID = "eb4b1c92-3e72-4a41-a1d8-c15310127b18"
        const val BUNDLED_RESOURCE_NAME = "20261103_estacionamento_publico_motofrete.csv"
        const val BUNDLED_PUBLISHED_AT = "2026-11-15T03:10:31"
        const val MIN_SYNC_INTERVAL_MS = 24L * 60L * 60L * 1000L // 24 hours minimum rate limit
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
    }
}
