package com.contextual.navigation.motopark.importer

import android.content.Context
import com.contextual.navigation.data.AppDatabase
import com.contextual.navigation.motopark.data.RoomParkingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Result of the CSV import operation.
 * Contains detailed counters to allow the UI or callers to present a
 * comprehensive summary to the user.
 */
data class ImportResult(
    val totalRows: Int,
    val validRows: Int,
    val skippedInvalidRows: Int,
    val duplicateRulesMerged: Int,
    val insertedOrUpdatedPoints: Int,
    val warnings: List<String>,
    val error: String? = null,
    val importedAt: Long = System.currentTimeMillis()
)

/**
 * Importador CSV para o dataset PBH Motofrete.
 *
 * - Utiliza o parser já existente [PbhMotofreteCsvParser].
 * - Delega a conversão e persistência ao [RoomParkingRepository.upsertImportedDatasetPoints].
 * - Preserva os dados comunitários existentes (confirmações, reportes,
 *   estado de verificação) conforme a lógica já implementada no repositório.
 * - Não remove registros que deixaram de aparecer no CSV; a estratégia de
 *   reconciliação será adicionada futuramente.
 */
object ParkingCsvImporter {

    /**
     * Executa a importação a partir do asset CSV.
     *
     * @param context Contexto Android para acesso a assets e ao banco.
     * @return [ImportResult] contendo métricas da operação.
     */
    suspend fun importCsv(context: Context): ImportResult = withContext(Dispatchers.IO) {
        try {
            // 1. Abrir e parsear o asset CSV usando o parser existente.
            val assetPath = "motopark/pbh_motofrete_20261103.csv"
            val parseResult = context.assets.open(assetPath).use { inputStream ->
                PbhMotofreteCsvParser().parse(inputStream)
            }

            // 2. Obter a instância do repository.
            val db = AppDatabase.getInstance(context)
            val repository = RoomParkingRepository(db.motoParkDao())

            // 3. Persistir os pontos e o metadata, obtendo contadores reais.
            val upsertResult = repository.upsertImportedDatasetPoints(
                points = parseResult.points,
                metadata = parseResult.metadata,
                replaceDatasetId = null
            )

            // 4. Construir o resultado de importação com base na persistência real.
            ImportResult(
                totalRows = parseResult.totalDataRows,
                validRows = parseResult.validRowsParsed,
                skippedInvalidRows = parseResult.skippedInvalidRows,
                duplicateRulesMerged = parseResult.duplicateRulesMerged,
                insertedOrUpdatedPoints = upsertResult.inserted + upsertResult.updated,
                warnings = parseResult.warnings,
                error = null,
                importedAt = parseResult.metadata.importedAt
            )
        } catch (e: Exception) {
            // Qualquer erro inesperado é capturado e retornado no result.
            ImportResult(
                totalRows = 0,
                validRows = 0,
                skippedInvalidRows = 0,
                duplicateRulesMerged = 0,
                insertedOrUpdatedPoints = 0,
                warnings = emptyList(),
                error = e.message,
                importedAt = System.currentTimeMillis()
            )
        }
    }
}
