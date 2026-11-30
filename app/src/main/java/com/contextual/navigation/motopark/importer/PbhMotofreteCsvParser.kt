package com.contextual.navigation.motopark.importer

import com.contextual.navigation.motopark.domain.CoordinateValidator
import com.contextual.navigation.motopark.domain.FieldVerificationState
import com.contextual.navigation.motopark.domain.MotorcycleParkingPoint
import com.contextual.navigation.motopark.domain.ParkingImportMetadata
import com.contextual.navigation.motopark.domain.ParkingSourceType
import com.contextual.navigation.motopark.domain.ParkingType
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus
import com.contextual.navigation.motopark.geo.CoordinateConverter
import com.contextual.navigation.motopark.geo.Proj4jCoordinateConverter
import com.contextual.navigation.motopark.geo.Wgs84Coordinate
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Diagnostics and parsed records produced by [PbhMotofreteCsvParser].
 */
data class CsvImportParseResult(
    val points: List<MotorcycleParkingPoint>,
    val metadata: ParkingImportMetadata,
    val totalDataRows: Int,
    val validRowsParsed: Int,
    val skippedInvalidRows: Int,
    val duplicateRulesMerged: Int,
    val warnings: List<String>
)

/**
 * Parses official PBH "Estacionamento Público Motofrete" CSV datasets (or compatible manual CSVs).
 *
 * Verified schema from https://dados.pbh.gov.br/dataset/estacionamento-publico-motofrete:
 * - Delimiter: `;` (auto-detects `,` fallback for manual imports)
 * - Columns: ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;
 *   PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;
 *   TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
 * - Geometry: WKT `POINT (easting northing)` in EPSG:31983 (SIRGAS 2000 / UTM Zone 23S).
 * - Multiple rows often represent distinct day/hour rules (e.g. Mon-Fri and Saturday) for the same physical spot.
 */
class PbhMotofreteCsvParser(
    private val coordinateConverter: CoordinateConverter = Proj4jCoordinateConverter()
) {

    data class ImportSourceContext(
        val datasetId: String = DATASET_ID_PBH_MOTOFRETE,
        val datasetTitle: String = "Estacionamento Público Motofrete",
        val resourceId: String? = null,
        val resourceName: String = "CSV",
        val sourceName: String = "PBH / BHTrans / Prodabel",
        val licenseName: String? = "Creative Commons Attribution (CC BY)",
        val sourcePublishedAt: String? = null,
        val originType: ParkingSourceType = ParkingSourceType.OFFICIAL,
        val defaultCity: String = "Belo Horizonte",
        val defaultStateCode: String = "MG",
        val sourceEpsg: String = CoordinateConverter.EPSG_SIRGAS_2000_UTM_23S
    )

    private data class ParsedScheduleRow(
        val idEdesp: String?,
        val parkingTypeRaw: String,
        val specificDestination: String?,
        val operatingDaysRaw: String?,
        val operatingHoursRaw: String?,
        val physicalCapacity: Int?,
        val rotationalOffer: Int?,
        val parkingDuration: String?,
        val streetType: String?,
        val streetName: String,
        val referenceLocation: String?,
        val neighborhood: String?,
        val city: String,
        val stateCode: String,
        val coordinate: Wgs84Coordinate,
        val coordGroupingKey: String
    )

    fun parse(
        inputStream: InputStream,
        sourceContext: ImportSourceContext = ImportSourceContext(),
        importedAtMillis: Long = System.currentTimeMillis()
    ): CsvImportParseResult {
        val rawText = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseText(rawText, sourceContext, importedAtMillis)
    }

    fun parseText(
        rawCsv: String,
        sourceContext: ImportSourceContext = ImportSourceContext(),
        importedAtMillis: Long = System.currentTimeMillis()
    ): CsvImportParseResult {
        val cleaned = rawCsv.removePrefix("\uFEFF")
        val nonEmptyLines = cleaned.lineSequence()
            .map { it.trimEnd('\r') }
            .filter { it.isNotBlank() }
            .toList()

        if (nonEmptyLines.isEmpty()) {
            return emptyResult(sourceContext, importedAtMillis, "Arquivo CSV vazio.")
        }

        val headerLine = nonEmptyLines.first()
        val delimiter = detectDelimiter(headerLine)
        val headers = splitCsvLine(headerLine, delimiter).map { normalizeHeader(it) }
        val headerIndex = headers.withIndex().associate { (index, name) -> name to index }

        val hasGeometry = headerIndex.containsKey("GEOMETRIA")
        val hasLatLon = headerIndex.containsKey("LATITUDE") && headerIndex.containsKey("LONGITUDE")
        if (!hasGeometry && !hasLatLon) {
            return emptyResult(
                sourceContext,
                importedAtMillis,
                "Cabeçalho CSV incompatível: coluna GEOMETRIA ou LATITUDE/LONGITUDE ausente."
            )
        }

        val parsedRows = mutableListOf<ParsedScheduleRow>()
        val warnings = mutableListOf<String>()
        var skippedInvalid = 0

        val dataLines = nonEmptyLines.drop(1)
        dataLines.forEachIndexed { idx, line ->
            val rowNumber = idx + 2
            val fields = splitCsvLine(line, delimiter)
            if (fields.size < 3) {
                skippedInvalid++
                warnings.add("Linha $rowNumber ignorada: colunas insuficientes.")
                return@forEachIndexed
            }

            fun col(name: String): String {
                val colIdx = headerIndex[name] ?: return ""
                return fields.getOrNull(colIdx)?.trim().orEmpty()
            }

            val wgs84AndKey = resolveCoordinate(
                geometryRaw = col("GEOMETRIA"),
                latRaw = col("LATITUDE"),
                lonRaw = col("LONGITUDE"),
                sourceEpsg = sourceContext.sourceEpsg
            )

            if (wgs84AndKey == null) {
                skippedInvalid++
                warnings.add("Linha $rowNumber ignorada: coordenada ausente ou inválida.")
                return@forEachIndexed
            }

            val streetNameRaw = col("LOGRADOURO").ifBlank { col("ENDERECO") }.ifBlank { col("NOME") }
            if (streetNameRaw.isBlank()) {
                skippedInvalid++
                warnings.add("Linha $rowNumber ignorada: logradouro/endereço ausente.")
                return@forEachIndexed
            }

            val streetTypeRaw = col("TIPO_LOGRADOURO").takeIf { it.isNotBlank() }
            val physicalCapacity = col("NUMERO_VAGAS_FISICAS").ifBlank { col("VAGAS") }
                .toIntOrNull()?.takeIf { it > 0 }
            val rotationalOffer = col("NUMERO_VAGAS_ROTATIVAS").toIntOrNull()?.takeIf { it > 0 }

            parsedRows.add(
                ParsedScheduleRow(
                    idEdesp = col("ID_EDESP").takeIf { it.isNotBlank() },
                    parkingTypeRaw = col("TIPO_ESTACIONAMENTO"),
                    specificDestination = col("DESTINACAO_ESPECIFICA").takeIf { it.isNotBlank() },
                    operatingDaysRaw = col("DIA_REGRA_OPERACAO").takeIf { it.isNotBlank() },
                    operatingHoursRaw = col("PERIODO_VALIDO_REGRA_OPERACAO").takeIf { it.isNotBlank() },
                    physicalCapacity = physicalCapacity,
                    rotationalOffer = rotationalOffer,
                    parkingDuration = col("TEMPO_PERMANENCIA").takeIf { it.isNotBlank() },
                    streetType = streetTypeRaw,
                    streetName = streetNameRaw,
                    referenceLocation = col("REFERENCIA_LOGRADOURO").takeIf { it.isNotBlank() },
                    neighborhood = col("BAIRRO").takeIf { it.isNotBlank() },
                    city = col("MUNICIPIO").ifBlank { col("CIDADE") }.ifBlank { sourceContext.defaultCity },
                    stateCode = col("UF").ifBlank { sourceContext.defaultStateCode },
                    coordinate = wgs84AndKey.first,
                    coordGroupingKey = wgs84AndKey.second
                )
            )
        }

        if (parsedRows.isEmpty()) {
            return CsvImportParseResult(
                points = emptyList(),
                metadata = ParkingImportMetadata(
                    id = "import_${sourceContext.datasetId}_$importedAtMillis",
                    datasetId = sourceContext.datasetId,
                    datasetTitle = sourceContext.datasetTitle,
                    resourceId = sourceContext.resourceId,
                    resourceName = sourceContext.resourceName,
                    sourceName = sourceContext.sourceName,
                    licenseName = sourceContext.licenseName,
                    sourcePublishedAt = sourceContext.sourcePublishedAt,
                    importedAt = importedAtMillis,
                    recordCount = dataLines.size,
                    uniqueLocationCount = 0,
                    originType = sourceContext.originType,
                    statusMessage = "Nenhum registro válido encontrado no CSV ($skippedInvalid linhas descartadas)."
                ),
                totalDataRows = dataLines.size,
                validRowsParsed = 0,
                skippedInvalidRows = skippedInvalid,
                duplicateRulesMerged = 0,
                warnings = warnings
            )
        }

        // Group rows belonging to the exact same physical bay (e.g. SEGUNDA A SEXTA + SÁBADO rules)
        val grouped = parsedRows.groupBy { row ->
            "${row.coordGroupingKey}|${row.streetName.uppercase(Locale.ROOT)}|${row.neighborhood.orEmpty().uppercase(Locale.ROOT)}"
        }

        val duplicateRulesMerged = parsedRows.size - grouped.size
        val points = grouped.entries.map { (groupKey, groupRows) ->
            buildGroupedParkingPoint(
                groupKey = groupKey,
                rows = groupRows,
                sourceContext = sourceContext,
                importedAtMillis = importedAtMillis
            )
        }

        val statusSummary = buildString {
            append("${points.size} locais importados")
            if (duplicateRulesMerged > 0) {
                append(" ($duplicateRulesMerged regras de horário agrupadas)")
            }
            if (skippedInvalid > 0) {
                append(", $skippedInvalid linhas inválidas ignoradas")
            }
        }

        val metadata = ParkingImportMetadata(
            id = "import_${sourceContext.datasetId}_$importedAtMillis",
            datasetId = sourceContext.datasetId,
            datasetTitle = sourceContext.datasetTitle,
            resourceId = sourceContext.resourceId,
            resourceName = sourceContext.resourceName,
            sourceName = sourceContext.sourceName,
            licenseName = sourceContext.licenseName,
            sourcePublishedAt = sourceContext.sourcePublishedAt,
            importedAt = importedAtMillis,
            recordCount = parsedRows.size,
            uniqueLocationCount = points.size,
            originType = sourceContext.originType,
            statusMessage = statusSummary
        )

        return CsvImportParseResult(
            points = points,
            metadata = metadata,
            totalDataRows = dataLines.size,
            validRowsParsed = parsedRows.size,
            skippedInvalidRows = skippedInvalid,
            duplicateRulesMerged = duplicateRulesMerged,
            warnings = warnings
        )
    }

    private fun buildGroupedParkingPoint(
        groupKey: String,
        rows: List<ParsedScheduleRow>,
        sourceContext: ImportSourceContext,
        importedAtMillis: Long
    ): MotorcycleParkingPoint {
        val primary = rows.first()
        val fullAddress = formatFullStreetAddress(primary.streetType, primary.streetName)
        val neighborhoodFormatted = primary.neighborhood?.let { formatTitlePt(it) }
        val referenceFormatted = primary.referenceLocation?.let { formatTitlePt(it) }

        val ids = rows.mapNotNull { it.idEdesp }.distinct().sorted()
        val idRefString = if (ids.isNotEmpty()) "ID_EDESP ${ids.joinToString(", ")}" else null

        val daysList = rows.mapNotNull { it.operatingDaysRaw?.let(::formatTitlePt) }.distinct()
        val operatingDaysText = daysList.takeIf { it.isNotEmpty() }?.joinToString(" | ")

        val schedulePairs = rows.mapNotNull { row ->
            val day = row.operatingDaysRaw?.let(::abbreviateDayPt)
            val hrs = row.operatingHoursRaw?.trim()
            when {
                day != null && !hrs.isNullOrBlank() -> "$day: $hrs"
                !hrs.isNullOrBlank() -> hrs
                else -> null
            }
        }.distinct()
        val operatingHoursText = schedulePairs.takeIf { it.isNotEmpty() }?.joinToString(" • ")

        val capacity = rows.mapNotNull { it.physicalCapacity }.maxOrNull()
        val rotationalDetails = rows.mapNotNull { row ->
            val rot = row.rotationalOffer ?: return@mapNotNull null
            val day = row.operatingDaysRaw?.let(::abbreviateDayPt) ?: "Período"
            "$day: $rot vagas rotativas ofertadas"
        }.distinct()
        val rotationalNote = if (rotationalDetails.isNotEmpty()) {
            "Oferta rotativa estimada (não indica disponibilidade em tempo real): ${rotationalDetails.joinToString(" | ")}"
        } else {
            null
        }

        val parkingType = mapParkingType(primary.parkingTypeRaw, primary.specificDestination)
        val durationFormatted = primary.parkingDuration?.let { formatTitlePt(it) }
        val destinationFormatted = primary.specificDestination?.let { formatTitlePt(it) }

        val restrictions = buildString {
            if (parkingType == ParkingType.ROTARY) {
                append("Estacionamento rotativo municipal")
            }
            if (!destinationFormatted.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append("Destinação: ").append(destinationFormatted)
            }
            if (!durationFormatted.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append("Permanência máxima: ").append(durationFormatted)
            }
        }.ifBlank { null }

        val verificationStatus = when (sourceContext.originType) {
            ParkingSourceType.OFFICIAL -> ParkingVerificationStatus.OFFICIAL_ACTIVE
            ParkingSourceType.MANUAL_IMPORT -> ParkingVerificationStatus.UNVERIFIED
            ParkingSourceType.COMMUNITY -> ParkingVerificationStatus.UNVERIFIED
            ParkingSourceType.EXTERNAL -> ParkingVerificationStatus.UNVERIFIED
        }

        val stableSlug = sha256Short(groupKey)
        val prefix = if (sourceContext.originType == ParkingSourceType.OFFICIAL) "pbh_motofrete" else "import"

        val displayTitle = buildString {
            append(fullAddress)
            if (!neighborhoodFormatted.isNullOrBlank()) {
                append(" · ").append(neighborhoodFormatted)
            }
        }

        return MotorcycleParkingPoint(
            id = "${prefix}_$stableSlug",
            name = displayTitle,
            description = referenceFormatted,
            latitude = primary.coordinate.latitude,
            longitude = primary.coordinate.longitude,
            address = fullAddress,
            neighborhood = neighborhoodFormatted,
            city = formatTitlePt(primary.city),
            stateCode = primary.stateCode,
            referenceLocation = referenceFormatted,
            parkingType = parkingType,
            specificDestination = destinationFormatted,
            sourceType = sourceContext.originType,
            sourceName = sourceContext.sourceName,
            sourceReference = idRefString,
            datasetId = sourceContext.datasetId,
            resourceId = sourceContext.resourceId,
            licenseName = sourceContext.licenseName,
            sourcePublishedAt = sourceContext.sourcePublishedAt,
            verificationStatus = verificationStatus,
            fieldVerificationState = FieldVerificationState.NOT_RECENTLY_VERIFIED,
            capacity = capacity,
            rotationalOfferNote = rotationalNote,
            parkingDuration = durationFormatted,
            operatingHours = operatingHoursText,
            operatingDays = operatingDaysText,
            restrictions = restrictions,
            createdAt = importedAtMillis,
            updatedAt = importedAtMillis,
            importedAt = importedAtMillis,
            isActive = true,
            notes = null
        )
    }

    private fun resolveCoordinate(
        geometryRaw: String,
        latRaw: String,
        lonRaw: String,
        sourceEpsg: String
    ): Pair<Wgs84Coordinate, String>? {
        // 1. Prefer WKT GEOMETRIA if present
        if (geometryRaw.isNotBlank()) {
            val rawPoint = Proj4jCoordinateConverter.parseWktPoint(geometryRaw) ?: return null
            val candidateWgs84 = when {
                Proj4jCoordinateConverter.isPlausibleUtm23SouthMeters(rawPoint.x, rawPoint.y) ->
                    coordinateConverter.toWgs84(rawPoint.x, rawPoint.y, sourceEpsg)
                CoordinateValidator.isValidWgs84(rawPoint.y, rawPoint.x) ->
                    // Handle WKT POINT(lon lat) if already WGS84
                    Wgs84Coordinate(latitude = rawPoint.y, longitude = rawPoint.x)
                else -> null
            }
            val wgs84 = candidateWgs84 ?: return null

            val key = "${(rawPoint.x * 100.0).roundToLong()}_${(rawPoint.y * 100.0).roundToLong()}"
            return wgs84 to key
        }

        // 2. Fallback to explicit LATITUDE / LONGITUDE columns
        val lat = latRaw.replace(",", ".").toDoubleOrNull()
        val lon = lonRaw.replace(",", ".").toDoubleOrNull()
        if (!CoordinateValidator.isValidWgs84(lat, lon)) return null
        val coord = Wgs84Coordinate(latitude = lat!!, longitude = lon!!)
        val key = "${(lat * 1_000_000.0).roundToLong()}_${(lon * 1_000_000.0).roundToLong()}"
        return coord to key
    }

    private fun mapParkingType(rawType: String, rawDest: String?): ParkingType {
        val typeUpper = rawType.uppercase(Locale.ROOT)
        val destUpper = rawDest.orEmpty().uppercase(Locale.ROOT)
        return when {
            typeUpper.contains("ROTATIV") -> ParkingType.ROTARY
            typeUpper.contains("LIVRE") -> ParkingType.FREE_PERMANENT
            destUpper.contains("MOTOFRETE") -> ParkingType.DEDICATED_MOTOFRETE
            typeUpper.contains("MISTO") -> ParkingType.MIXED
            else -> ParkingType.OTHER
        }
    }

    private fun formatFullStreetAddress(streetType: String?, streetName: String): String {
        val cleanStreet = formatTitlePt(streetName)
        val cleanType = streetType?.trim()?.uppercase(Locale.ROOT)?.let {
            when (it) {
                "PRACA", "PRAÇA" -> "Praça"
                "AVENIDA", "AVE" -> "Avenida"
                "RUA" -> "Rua"
                "ALAMEDA" -> "Alameda"
                "TRAVESSA" -> "Travessa"
                else -> formatTitlePt(it)
            }
        }
        return if (cleanType.isNullOrBlank() || cleanStreet.startsWith(cleanType, ignoreCase = true)) {
            cleanStreet
        } else {
            "$cleanType $cleanStreet"
        }
    }

    private fun abbreviateDayPt(raw: String): String {
        val upper = raw.trim().uppercase(Locale.ROOT)
        return when {
            upper.contains("SEGUNDA") && upper.contains("SEXTA") -> "Seg–Sex"
            upper.contains("SÁBADO") || upper.contains("SABADO") -> "Sáb"
            upper.contains("DOMINGO") -> "Dom"
            else -> formatTitlePt(raw)
        }
    }

    private fun formatTitlePt(input: String): String {
        val lowerWords = setOf("de", "da", "do", "das", "dos", "e", "a", "à", "às", "o", "em")
        return input.trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale("pt", "BR"))
            .split(" ")
            .mapIndexed { idx, word ->
                if (idx > 0 && word in lowerWords) {
                    word
                } else {
                    word.replaceFirstChar { ch ->
                        if (ch.isLowerCase()) ch.titlecase(Locale("pt", "BR")) else ch.toString()
                    }
                }
            }
            .joinToString(" ")
    }

    private fun normalizeHeader(raw: String): String {
        return raw.trim()
            .removePrefix("\uFEFF")
            .removeSurrounding("\"")
            .uppercase(Locale.ROOT)
    }

    private fun detectDelimiter(headerLine: String): Char {
        val semicolons = headerLine.count { it == ';' }
        val commas = headerLine.count { it == ',' }
        return if (semicolons >= commas) ';' else ','
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        result.add(current.toString())
        return result
    }

    private fun emptyResult(
        sourceContext: ImportSourceContext,
        importedAtMillis: Long,
        message: String
    ): CsvImportParseResult {
        return CsvImportParseResult(
            points = emptyList(),
            metadata = ParkingImportMetadata(
                id = "import_${sourceContext.datasetId}_$importedAtMillis",
                datasetId = sourceContext.datasetId,
                datasetTitle = sourceContext.datasetTitle,
                resourceId = sourceContext.resourceId,
                resourceName = sourceContext.resourceName,
                sourceName = sourceContext.sourceName,
                licenseName = sourceContext.licenseName,
                sourcePublishedAt = sourceContext.sourcePublishedAt,
                importedAt = importedAtMillis,
                recordCount = 0,
                uniqueLocationCount = 0,
                originType = sourceContext.originType,
                statusMessage = message
            ),
            totalDataRows = 0,
            validRowsParsed = 0,
            skippedInvalidRows = 0,
            duplicateRulesMerged = 0,
            warnings = listOf(message)
        )
    }

    private fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DATASET_ID_PBH_MOTOFRETE = "estacionamento-publico-motofrete"
    }
}
