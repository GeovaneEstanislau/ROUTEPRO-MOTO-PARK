package com.contextual.navigation.motopark.domain

/**
 * Classification of motorcycle parking zone operational type.
 */
enum class ParkingType(val labelPt: String) {
    ROTARY("Rotativo (Faixa Azul/Motofrete)"),
    FREE_PERMANENT("Permanência livre"),
    DEDICATED_MOTOFRETE("Exclusivo motofrete"),
    MIXED("Misto (motos e carga rápida)"),
    OTHER("Outro / Não especificado")
}

/**
 * Origin of the parking point record.
 * Kept strictly independent from [ParkingVerificationStatus] and [FieldVerificationState].
 */
enum class ParkingSourceType(val labelPt: String) {
    OFFICIAL("Fonte oficial"),
    COMMUNITY("Sugestão local"),
    MANUAL_IMPORT("Importação manual"),
    EXTERNAL("Fonte externa")
}

/**
 * Operational classification and review status shown on markers and details.
 * Never represents real-time occupancy or free bay availability.
 */
enum class ParkingVerificationStatus(val labelPt: String) {
    OFFICIAL_ACTIVE("Fonte oficial"),
    COMMUNITY_CONFIRMED("Confirmado pela comunidade"),
    UNVERIFIED("Não verificado"),
    UNDER_REVIEW("Em análise"),
    DISABLED("Desativado")
}

/**
 * Independent local/field verification indicator separating source authority from recent field check.
 */
enum class FieldVerificationState(val labelPt: String) {
    NOT_RECENTLY_VERIFIED("Sem confirmação recente em campo"),
    LOCALLY_CONFIRMED("Confirmado localmente neste dispositivo"),
    ISSUE_REPORTED_LOCALLY("Inconsistência reportada localmente")
}

/**
 * Types of user collaboration supported locally by Moto Park.
 */
enum class ContributionType(val labelPt: String) {
    NEW_SUGGESTION("Sugestão de novo ponto"),
    EXISTENCE_CONFIRMATION("Confirmação de existência"),
    ISSUE_REPORT("Reporte de problema"),
    UPDATE_SUGGESTION("Sugestão de atualização")
}

/**
 * Full lifecycle state for community contributions, prepared for future backend moderation.
 */
enum class ContributionStatus(val labelPt: String) {
    SUBMITTED("Enviada"),
    UNDER_REVIEW("Em análise"),
    PENDING_SYNC("Aguardando sincronização"),
    SYNCED("Sincronizada"),
    SYNC_FAILED("Falha na sincronização"),
    ACCEPTED("Aceita"),
    REJECTED("Rejeitada"),
    INCORPORATED("Incorporada"),
    ARCHIVED("Arquivada")
}

/**
 * Standardized issue reasons when reporting an inconsistency on a parking point.
 */
enum class IssueReportReason(val labelPt: String) {
    NON_EXISTENT("Local inexistente"),
    INACCESSIBLE("Local inacessível"),
    SIGNAGE_CHANGED("Sinalização alterada"),
    AREA_OBSTRUCTED("Área obstruída"),
    INCORRECT_INFO("Informações incorretas"),
    INCORRECT_HOURS("Horário incorreto"),
    INCORRECT_CAPACITY("Quantidade de vagas incorreta"),
    OTHER("Outro")
}

/**
 * Domain entity representing a motorcycle parking point.
 * Capacity reflects officially registered physical bays (not real-time free spaces).
 */
data class MotorcycleParkingPoint(
    val id: String,
    val name: String,
    val description: String? = null,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val neighborhood: String? = null,
    val city: String,
    val stateCode: String? = null,
    val postalCode: String? = null,
    val referenceLocation: String? = null,
    val parkingType: ParkingType,
    val specificDestination: String? = null,
    val sourceType: ParkingSourceType,
    val sourceName: String,
    val sourceReference: String? = null,
    val datasetId: String? = null,
    val resourceId: String? = null,
    val licenseName: String? = null,
    val sourcePublishedAt: String? = null,
    val verificationStatus: ParkingVerificationStatus,
    val fieldVerificationState: FieldVerificationState = FieldVerificationState.NOT_RECENTLY_VERIFIED,
    val capacity: Int? = null,
    val rotationalOfferNote: String? = null,
    val parkingDuration: String? = null,
    val operatingHours: String? = null,
    val operatingDays: String? = null,
    val restrictions: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val importedAt: Long? = null,
    val lastCommunityVerificationAt: Long? = null,
    val localConfirmationCount: Int = 0,
    val localReportCount: Int = 0,
    val isActive: Boolean = true,
    val notes: String? = null
)

/**
 * Domain model for a user collaboration record stored locally on the device.
 */
data class ParkingContribution(
    val id: String,
    val parkingPointId: String?,
    val type: ContributionType,
    val status: ContributionStatus,
    val issueReason: IssueReportReason? = null,
    val title: String? = null,
    val note: String? = null,
    val suggestedLatitude: Double? = null,
    val suggestedLongitude: Double? = null,
    val suggestedAddress: String? = null,
    val suggestedNeighborhood: String? = null,
    val suggestedCity: String? = null,
    val suggestedCapacity: Int? = null,
    val suggestedOperatingHours: String? = null,
    val suggestedOperatingDays: String? = null,
    val suggestedParkingType: ParkingType? = null,
    val sourceNote: String? = null,
    val devicePseudonymId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isSyncedToBackend: Boolean = false
)

/**
 * Audit metadata for official or manual dataset imports.
 */
data class ParkingImportMetadata(
    val id: String,
    val datasetId: String,
    val datasetTitle: String,
    val resourceId: String?,
    val resourceName: String,
    val sourceName: String,
    val licenseName: String?,
    val sourcePublishedAt: String?,
    val importedAt: Long,
    val recordCount: Int,
    val uniqueLocationCount: Int,
    val originType: ParkingSourceType,
    val statusMessage: String
)

/**
 * Configurable city viewport to allow multi-city expansion without hardcoded map locks.
 */
data class CityViewportConfig(
    val cityId: String,
    val cityName: String,
    val stateCode: String,
    val centerLatitude: Double,
    val centerLongitude: Double,
    val defaultZoom: Double
) {
    companion object {
        val BELO_HORIZONTE = CityViewportConfig(
            cityId = "bh-mg",
            cityName = "Belo Horizonte",
            stateCode = "MG",
            centerLatitude = -19.9191,
            centerLongitude = -43.9386,
            defaultZoom = 14.0
        )

        val PRESET_CITIES = listOf(
            BELO_HORIZONTE,
            CityViewportConfig(
                cityId = "contagem-mg",
                cityName = "Contagem",
                stateCode = "MG",
                centerLatitude = -19.9321,
                centerLongitude = -44.0539,
                defaultZoom = 13.5
            ),
            CityViewportConfig(
                cityId = "betim-mg",
                cityName = "Betim",
                stateCode = "MG",
                centerLatitude = -19.9678,
                centerLongitude = -44.1984,
                defaultZoom = 13.5
            ),
            CityViewportConfig(
                cityId = "sp-sp",
                cityName = "São Paulo",
                stateCode = "SP",
                centerLatitude = -23.5505,
                centerLongitude = -46.6333,
                defaultZoom = 13.5
            )
        )
    }
}

/**
 * Quick mutually-compatible filter chips for Moto Park map and list views.
 */
enum class QuickParkingFilter(val labelPt: String) {
    ALL("Todos"),
    OFFICIAL("Oficiais"),
    COMMUNITY("Comunitários"),
    CONFIRMED("Confirmados"),
    UNVERIFIED("Não verificados"),
    UNDER_REVIEW("Em análise"),
    ACTIVE_ONLY("Ativos")
}

/**
 * Full reactive filter specification shared between map and list displays.
 */
data class ParkingFilterState(
    val quickFilter: QuickParkingFilter = QuickParkingFilter.ACTIVE_ONLY,
    val parkingType: ParkingType? = null,
    val onlyWithOperatingHours: Boolean = false,
    val onlyWithKnownCapacity: Boolean = false,
    val includeDisabled: Boolean = false,
    val sortByDistance: Boolean = true,
    val searchQuery: String = ""
)

/**
 * Wrapper pairing a parking point with optional Haversine distance from user or target reference.
 */
data class ParkingPointWithDistance(
    val point: MotorcycleParkingPoint,
    val distanceMeters: Double?
)
