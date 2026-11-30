package com.contextual.navigation.motopark

import androidx.room.Room
import com.contextual.navigation.data.AppDatabase
import com.contextual.navigation.motopark.data.NewParkingSuggestionInput
import com.contextual.navigation.motopark.data.RoomParkingRepository
import com.contextual.navigation.motopark.domain.FieldVerificationState
import com.contextual.navigation.motopark.domain.IssueReportReason
import com.contextual.navigation.motopark.domain.ParkingSourceType
import com.contextual.navigation.motopark.domain.ParkingType
import com.contextual.navigation.motopark.domain.ParkingVerificationStatus
import com.contextual.navigation.motopark.importer.PbhMotofreteCsvParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MotoParkImportIntegrityTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: RoomParkingRepository
    private val parser = PbhMotofreteCsvParser()

    @Before
    fun setup() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RoomParkingRepository(db.motoParkDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun consecutiveImportsOfBundledCsv_reportAccurateInsertedUpdatedUnchangedCounts_andPreserveDb() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val parseFirst = context.assets.open("motopark/pbh_motofrete_20261103.csv").use {
            parser.parse(it, importedAtMillis = 1_000_000L)
        }
        val parseSecond = context.assets.open("motopark/pbh_motofrete_20261103.csv").use {
            parser.parse(it, importedAtMillis = 2_000_000L)
        }

        val expectedCount = parseFirst.points.size
        assertTrue(expectedCount > 0)

        // 1ª importação
        val firstUpsert = repository.upsertImportedDatasetPoints(
            points = parseFirst.points,
            metadata = parseFirst.metadata,
            replaceDatasetId = null
        )
        assertEquals(expectedCount, firstUpsert.processed)
        assertEquals(expectedCount, firstUpsert.inserted)
        assertEquals(0, firstUpsert.updated)
        assertEquals(0, firstUpsert.unchanged)
        assertEquals(expectedCount, repository.getAllParkingPoints().size)
        assertEquals(1, repository.observeImportMetadata().first().size)

        // 2ª importação do mesmo dataset com timestamp distinto
        val secondUpsert = repository.upsertImportedDatasetPoints(
            points = parseSecond.points,
            metadata = parseSecond.metadata,
            replaceDatasetId = null
        )
        assertEquals(expectedCount, secondUpsert.processed)
        assertEquals(0, secondUpsert.inserted)
        assertEquals(0, secondUpsert.updated)
        assertEquals(expectedCount, secondUpsert.unchanged)
        assertEquals(expectedCount, repository.getAllParkingPoints().size)
        assertEquals(2, repository.observeImportMetadata().first().size)

        // Registros inalterados não devem ter updatedAt alterado desnecessariamente
        val storedPoints = repository.getAllParkingPoints()
        assertTrue(storedPoints.all { it.createdAt == 1_000_000L && it.updatedAt == 1_000_000L })
    }

    @Test
    fun partialDatasetUpdate_distinguishesInsertedUpdatedAndUnchanged() = runBlocking {
        val initialCsv = """
            ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
            101;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;6;60;1 HORA(S);RUA;ESPIRITO SANTO;TRECHO A;CENTRO;POINT (611149.57 7796793.31)
            102;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;4;40;1 HORA(S);AVENIDA;AFONSO PENA;TRECHO B;CENTRO;POINT (611500.00 7796500.00)
        """.trimIndent()

        val initialParsed = parser.parseText(initialCsv, importedAtMillis = 10_000L)
        val firstRes = repository.upsertImportedDatasetPoints(initialParsed.points, initialParsed.metadata)
        assertEquals(2, firstRes.inserted)
        assertEquals(0, firstRes.updated)
        assertEquals(0, firstRes.unchanged)

        // 2ª versão: Ponto 101 inalterado, Ponto 102 com vagas e horário alterados, Ponto 103 novo
        val updatedCsv = """
            ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
            101;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;6;60;1 HORA(S);RUA;ESPIRITO SANTO;TRECHO A;CENTRO;POINT (611149.57 7796793.31)
            102;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;07:00 ÀS 19:00 H ;10;100;2 HORA(S);AVENIDA;AFONSO PENA;TRECHO B;CENTRO;POINT (611500.00 7796500.00)
            103;LIVRE;MOTOFRETE;TODOS OS DIAS;24 HORAS;5;;LIVRE;RUA;CURITIBA;TRECHO C;CENTRO;POINT (610900.00 7796900.00)
        """.trimIndent()

        val updatedParsed = parser.parseText(updatedCsv, importedAtMillis = 20_000L)
        val secondRes = repository.upsertImportedDatasetPoints(updatedParsed.points, updatedParsed.metadata)

        assertEquals(3, secondRes.processed)
        assertEquals(1, secondRes.inserted)
        assertEquals(1, secondRes.updated)
        assertEquals(1, secondRes.unchanged)

        val allPoints = repository.getAllParkingPoints()
        assertEquals(3, allPoints.size)
        val point102 = allPoints.first { it.address.contains("Afonso Pena") }
        assertEquals(10, point102.capacity)
        assertEquals(10_000L, point102.createdAt)
        assertEquals(20_000L, point102.updatedAt)
    }

    @Test
    fun officialDatasetUpdate_preservesCommunityConfirmationsReportsVerificationAndCreatedAt() = runBlocking {
        val v1Csv = """
            ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
            201;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;6;60;1 HORA(S);RUA;ESPIRITO SANTO;ENTRE GOITACAZES E TUPIS;CENTRO;POINT (611149.57 7796793.31)
            202;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;4;40;1 HORA(S);RUA;RIO DE JANEIRO;ENTRE TAMOIOS E CARIJOS;CENTRO;POINT (611250.00 7796820.00)
        """.trimIndent()

        val initialCreatedAt = 100_000L
        val v1Parsed = parser.parseText(v1Csv, importedAtMillis = initialCreatedAt)
        repository.upsertImportedDatasetPoints(v1Parsed.points, v1Parsed.metadata)

        val confirmedPointId = v1Parsed.points.first { it.address.contains("Espírito Santo") || it.address.contains("Espirito Santo") }.id
        val underReviewPointId = v1Parsed.points.first { it.address.contains("Rio de Janeiro") }.id

        // Modifica campos comunitários no ponto 1 (2 confirmações locais)
        repository.confirmParkingExistence(confirmedPointId, "Vagas ativas", "device_a").getOrThrow()
        val afterSecondConfirm = repository.confirmParkingExistence(confirmedPointId, "Ainda ativo", "device_b").getOrThrow()
        val confirmedTimestamp = afterSecondConfirm.lastCommunityVerificationAt
        assertNotNull(confirmedTimestamp)

        // Modifica campos comunitários no ponto 2 (1 confirmação + 1 denúncia levando a UNDER_REVIEW)
        val afterReviewConfirm = repository.confirmParkingExistence(underReviewPointId, "Confirmado antes", "device_a").getOrThrow()
        val reviewLastConfirmAt = afterReviewConfirm.lastCommunityVerificationAt
        assertNotNull(reviewLastConfirmAt)
        repository.reportParkingIssue(underReviewPointId, IssueReportReason.SIGNAGE_CHANGED, "Placa trocada", "device_c").getOrThrow()

        // Nova versão oficial atualizando capacidade e horário de ambos os pontos
        val v2Csv = """
            ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
            201;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;07:00 ÀS 19:00 H ;12;120;2 HORA(S);RUA;ESPIRITO SANTO;ENTRE GOITACAZES E TUPIS;CENTRO;POINT (611149.57 7796793.31)
            202;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;07:00 ÀS 19:00 H ;8;80;2 HORA(S);RUA;RIO DE JANEIRO;ENTRE TAMOIOS E CARIJOS;CENTRO;POINT (611250.00 7796820.00)
        """.trimIndent()

        val v2Parsed = parser.parseText(v2Csv, importedAtMillis = 500_000L)
        val upsertResult = repository.upsertImportedDatasetPoints(v2Parsed.points, v2Parsed.metadata)

        assertEquals(2, upsertResult.processed)
        assertEquals(0, upsertResult.inserted)
        assertEquals(2, upsertResult.updated)
        assertEquals(0, upsertResult.unchanged)

        // Verifica ponto confirmado: dados oficiais atualizados + dados comunitários preservados
        val updatedConfirmed = repository.getParkingPointById(confirmedPointId)!!
        assertEquals(12, updatedConfirmed.capacity)
        assertEquals("Seg–Sex: 07:00 ÀS 19:00 H", updatedConfirmed.operatingHours)
        assertEquals(initialCreatedAt, updatedConfirmed.createdAt)
        assertEquals(500_000L, updatedConfirmed.updatedAt)
        assertEquals(ParkingVerificationStatus.OFFICIAL_ACTIVE, updatedConfirmed.verificationStatus)
        assertEquals(FieldVerificationState.LOCALLY_CONFIRMED, updatedConfirmed.fieldVerificationState)
        assertEquals(2, updatedConfirmed.localConfirmationCount)
        assertEquals(0, updatedConfirmed.localReportCount)
        assertEquals(confirmedTimestamp, updatedConfirmed.lastCommunityVerificationAt)
        assertEquals(2, repository.getContributionsForPoint(confirmedPointId).size)

        // Verifica ponto em análise: dados oficiais atualizados + UNDER_REVIEW e contagens preservados
        val updatedUnderReview = repository.getParkingPointById(underReviewPointId)!!
        assertEquals(8, updatedUnderReview.capacity)
        assertEquals("Seg–Sex: 07:00 ÀS 19:00 H", updatedUnderReview.operatingHours)
        assertEquals(initialCreatedAt, updatedUnderReview.createdAt)
        assertEquals(500_000L, updatedUnderReview.updatedAt)
        assertEquals(ParkingVerificationStatus.UNDER_REVIEW, updatedUnderReview.verificationStatus)
        assertEquals(FieldVerificationState.ISSUE_REPORTED_LOCALLY, updatedUnderReview.fieldVerificationState)
        assertEquals(1, updatedUnderReview.localConfirmationCount)
        assertEquals(1, updatedUnderReview.localReportCount)
        assertEquals(reviewLastConfirmAt, updatedUnderReview.lastCommunityVerificationAt)
        assertEquals(2, repository.getContributionsForPoint(underReviewPointId).size)
    }

    @Test
    fun importWithMissingPoints_withoutReplaceDatasetId_preservesAbsentOfficialAndCommunityPoints() = runBlocking {
        val v1Csv = """
            ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
            301;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;6;60;1 HORA(S);RUA;ESPIRITO SANTO;TRECHO 1;CENTRO;POINT (611149.57 7796793.31)
            302;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;5;50;1 HORA(S);RUA;BAHIA;TRECHO 2;CENTRO;POINT (611400.00 7796600.00)
        """.trimIndent()

        val v1Parsed = parser.parseText(v1Csv, importedAtMillis = 10_000L)
        repository.upsertImportedDatasetPoints(v1Parsed.points, v1Parsed.metadata, replaceDatasetId = null)

        val absentOfficialId = v1Parsed.points.first { it.address.contains("Bahia") }.id
        repository.confirmParkingExistence(absentOfficialId, "Existe no local", "device_1").getOrThrow()

        val communityPoint = repository.suggestNewParkingPoint(
            input = NewParkingSuggestionInput(
                name = "Ponto Comunitário Savassi",
                latitude = -19.9380,
                longitude = -43.9340,
                address = "Rua Pernambuco, 1000",
                neighborhood = "Savassi",
                city = "Belo Horizonte",
                parkingType = ParkingType.FREE_PERMANENT,
                capacity = 4,
                operatingHours = "24 horas",
                operatingDays = "Todos os dias",
                sourceNote = "Observação de entregador",
                notes = null
            ),
            devicePseudonymId = "device_1"
        ).getOrThrow()

        // Dataset posterior omite o ponto 302 (Bahia) e mantém apenas 301
        val v2Csv = """
            ID_EDESP;TIPO_ESTACIONAMENTO;DESTINACAO_ESPECIFICA;DIA_REGRA_OPERACAO;PERIODO_VALIDO_REGRA_OPERACAO;NUMERO_VAGAS_FISICAS;NUMERO_VAGAS_ROTATIVAS;TEMPO_PERMANENCIA;TIPO_LOGRADOURO;LOGRADOURO;REFERENCIA_LOGRADOURO;BAIRRO;GEOMETRIA
            301;ROTATIVO;MOTOFRETE;SEGUNDA A SEXTA;08:00 ÀS 18:00 H ;6;60;1 HORA(S);RUA;ESPIRITO SANTO;TRECHO 1;CENTRO;POINT (611149.57 7796793.31)
        """.trimIndent()

        val v2Parsed = parser.parseText(v2Csv, importedAtMillis = 20_000L)
        val result = repository.upsertImportedDatasetPoints(
            points = v2Parsed.points,
            metadata = v2Parsed.metadata,
            replaceDatasetId = null
        )

        assertEquals(1, result.processed)
        assertEquals(0, result.inserted)
        assertEquals(0, result.updated)
        assertEquals(1, result.unchanged)

        // Nenhum ponto (nem o oficial ausente, nem o comunitário) foi removido
        val allPoints = repository.getAllParkingPoints()
        assertEquals(3, allPoints.size)

        val preservedAbsent = repository.getParkingPointById(absentOfficialId)!!
        assertEquals(1, preservedAbsent.localConfirmationCount)
        assertEquals(FieldVerificationState.LOCALLY_CONFIRMED, preservedAbsent.fieldVerificationState)

        val preservedCommunity = repository.getParkingPointById(communityPoint.id)!!
        assertEquals(ParkingSourceType.COMMUNITY, preservedCommunity.sourceType)
    }
}
