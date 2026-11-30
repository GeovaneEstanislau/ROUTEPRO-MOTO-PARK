package com.contextual.navigation.delivery

/**
 * Operational status of a delivery stop inside RoutePro.
 */
enum class DeliveryStatus(val labelPt: String) {
    PENDING("Pendente"),
    ACTIVE("Em entrega"),
    COMPLETED("Concluída"),
    SKIPPED("Pulada")
}

/**
 * Domain model representing a structured delivery stop organized by city, neighborhood, CEP, and address.
 */
data class DeliveryStop(
    val id: String,
    val recipientName: String,
    val streetAddress: String,
    val complement: String? = null,
    val neighborhood: String,
    val city: String,
    val stateCode: String = "MG",
    val postalCode: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val sequenceOrder: Int,
    val status: DeliveryStatus = DeliveryStatus.PENDING,
    val notes: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
) {
    val fullFormattedAddress: String
        get() = buildString {
            append(streetAddress)
            if (!complement.isNullOrBlank()) {
                append(", ").append(complement)
            }
            if (neighborhood.isNotBlank()) {
                append(" - ").append(neighborhood)
            }
            append(", ").append(city)
            if (stateCode.isNotBlank()) {
                append("/").append(stateCode)
            }
            if (!postalCode.isNullOrBlank()) {
                append(" (CEP ").append(postalCode).append(")")
            }
        }
}
