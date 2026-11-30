package com.contextual.navigation.motopark

import com.contextual.navigation.motopark.domain.CoordinateValidator
import com.contextual.navigation.motopark.domain.ParkingSourceType
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus
import com.contextual.navigation.motopark.importer.PbhMotofreteCsvParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PbhMotofreteCsvParserTest {

    private fun openBundledAsset(): java.io.InputStream {
        val candidates = listOf(
            File("src/main/assets/motopark/pbh_motofrete_20261103.csv"),
            File("app/src/main/assets/motopark/pbh_motofrete_20261103.csv")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Arquivo CSV não encontrado em ${candidates.map { it.absolutePath }}")
        return file.inputStream()
    }

    @Test
    fun parseBundledPbhCsv_parsesValidCoordinatesAndProducesDeterministicIds() {
        val parser = PbhMotofreteCsvParser()

        val first = openBundledAsset().use { parser.parse(it, importedAtMillis = 1_000L) }
        val second = openBundledAsset().use { parser.parse(it, importedAtMillis = 9_999L) }

        assertEquals(89, first.totalDataRows)
        assertEquals(89, first.validRowsParsed)
        assertEquals(0, first.skippedInvalidRows)
        assertTrue(first.points.isNotEmpty())
        assertEquals(first.validRowsParsed - first.duplicateRulesMerged, first.points.size)

        first.points.forEach { point ->
            assertTrue(point.id.startsWith("pbh_motofrete_"))
            assertEquals(ParkingSourceType.OFFICIAL, point.sourceType)
            assertEquals(ParkingVerificationStatus.OFFICIAL_ACTIVE, point.verificationStatus)
            assertTrue(CoordinateValidator.isWithinBrazilBounds(point.latitude, point.longitude))
        }

        // Different timestamps must preserve exact same deterministic point IDs
        assertEquals(first.points.map { it.id }, second.points.map { it.id })
    }

    @Test
    fun parseCsv_groupsScheduleRulesForSameSpot_and_skipsInvalidRowsWithWarnings() {
        val csv = """
            ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
            389;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;9;90;1 HORA(S);RUA;ESPIRITO SANTO;ENTRE RUA DOS GOITACAZES E RUA DOS TUPIS;CENTRO;POINT (611149.57 7796793.31)
            390;ROTATIVO;MOTOFRETE;SÁBADO;08:00 ÀS 13:00 H ;9;45;1 HORA(S);RUA;ESPIRITO SANTO;ENTRE RUA DOS GOITACAZES E RUA DOS TUPIS;CENTRO;POINT (611149.57 7796793.31)
            999;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;4;20;1 HORA(S);RUA;SEM COORDENADA;REFERENCIA;CENTRO;POINT (INVALID)
            998;ROTATIVO
        """.trimIndent()

        val result = PbhMotofreteCsvParser().parseText(csv, importedAtMillis = 5_000L)

        assertEquals(4, result.totalDataRows)
        assertEquals(2, result.validRowsParsed)
        assertEquals(2, result.skippedInvalidRows)
        assertEquals(1, result.duplicateRulesMerged)
        assertEquals(1, result.points.size)
        assertEquals(2, result.warnings.size)
    }
}
