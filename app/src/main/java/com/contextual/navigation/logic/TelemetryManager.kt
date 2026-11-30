package com.contextual.navigation.logic

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlin.math.sqrt

class TelemetryManager(context: Context, private val onSuddenEvent: (type: String, force: Double) -> Unit) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    
    // Configurações de Threshold
    private val BRAKE_THRESHOLD = 3.5 // G-force
    private val ACCEL_THRESHOLD = 2.8 // G-force
    private val WINDOW_SIZE = 5 // Número de amostras para média móvel
    
    private val accelWindow = mutableListOf<Double>()
    
    var currentAcceleration = 0.0
        private set

    fun start() {
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
            val (x, y, z) = event.values
            val magnitude = sqrt((x * x + y * y + z * z).toDouble())
            
            // Normalizar subtraindo a gravidade aproximada (9.8 m/s^2)
            val gForce = magnitude / 9.81
            
            accelWindow.add(gForce)
            if (accelWindow.size > WINDOW_SIZE) accelWindow.removeAt(0)
            
            val avgG = accelWindow.average()
            currentAcceleration = avgG

            detectSuddenMovements(avgG)
        }
    }

    private fun detectSuddenMovements(gForce: Double) {
        // Detecção simplificada baseada em picos de G-force acima/abaixo da média
        // Em um cenário real, precisaríamos da orientação do dispositivo (z-axis vs y-axis)
        if (gForce > BRAKE_THRESHOLD) {
            onSuddenEvent("SUDDEN_BRAKE", gForce)
            Log.w("TelemetryManager", "Frenagem brusca detectada: $gForce G")
        } else if (gForce > ACCEL_THRESHOLD) {
            // Em uma aceleração, o valor total de G aumenta dependendo da orientação
            // Note: Simplificação para o protótipo
            // onSuddenEvent("SUDDEN_ACCEL", gForce)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
