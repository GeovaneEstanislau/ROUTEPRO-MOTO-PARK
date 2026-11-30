package com.contextual.navigation.logic

import kotlin.math.abs

class DriverSafetyModule {

    enum class DrivingEvent {
        SUDDEN_BRAKE,
        AGGRESSIVE_ACCEL,
        SHARP_TURN,
        NONE
    }

    private val STABLE_SPEED_THRESHOLD_KMH = 5.0
    private val LATERAL_ACCEL_THRESHOLD = 0.5
    private val LONGITUDINAL_ACCEL_THRESHOLD = 2.0
    private val HEADING_STABILITY_THRESHOLD = 15.0
    
    // G-Force Thresholds (approximate)
    private val G_BRAKE_CRITICAL = 0.45 // Decel > 4.5 m/s^2
    private val G_ACCEL_CRITICAL = 0.35 // Accel > 3.5 m/s^2

    data class TelemetryState(
        val speedKmh: Double,
        val accelX: Double,
        val accelY: Double,
        val accelZ: Double,
        val headingDelta: Double
    )

    fun analyzeMovement(state: TelemetryState): DrivingEvent {
        // Analisa aceleração longitudinal (Y no Android se o celular estiver em pé, ou X se deitado)
        // Por simplicidade, usamos a magnitude horizontal
        val horizAccel = abs(state.accelY)
        
        return when {
            state.accelY < -G_BRAKE_CRITICAL -> DrivingEvent.SUDDEN_BRAKE
            state.accelY > G_ACCEL_CRITICAL -> DrivingEvent.AGGRESSIVE_ACCEL
            abs(state.accelX) > LATERAL_ACCEL_THRESHOLD -> DrivingEvent.SHARP_TURN
            else -> DrivingEvent.NONE
        }
    }

    fun isSafeMoment(speedKmh: Double, event: DrivingEvent): Boolean {
        if (speedKmh < STABLE_SPEED_THRESHOLD_KMH) return true
        return event == DrivingEvent.NONE
    }
}

