package com.sumer.measure.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Live calibrated IMU telemetry from Galaxy S24 Ultra hardware Gravity / Accelerometer sensors.
 * Powers:
 *  - Apple Measure-style 2D Surface Bubble Level & 1D Wall/Horizon Level (with camera-bump zeroing)
 *  - AR Measure Ruler-style Trigonometric Camera Height & Distance Sighting (gimbal-lock free)
 */
data class ImuLevelState(
    val sensorAvailable: Boolean = true,
    val isFlatMode: Boolean = false,
    val tiltXDeg: Double = 0.0,
    val tiltYDeg: Double = 0.0,
    val horizonRollDeg: Double = 0.0,
    val cameraElevationDeg: Double = 0.0,
    val isLevelLocked: Boolean = false,
    val hasZeroCalibration: Boolean = false
)

class ImuSensorController(
    context: Context,
    private val onUpdate: (ImuLevelState) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravitySensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    // Smooth low-pass filtered gravity vector (m/s^2)
    private var gx = 0.0
    private var gy = 9.81
    private var gz = 0.0
    private var initialized = false

    // User zero-offset calibration (compensates for Galaxy S24 Ultra camera bump or protective case)
    private var offsetXDeg = 0.0
    private var offsetYDeg = 0.0
    private var offsetRollDeg = 0.0
    private var calibrated = false

    private var rawTiltX = 0.0
    private var rawTiltY = 0.0
    private var rawRoll = 0.0

    fun start() {
        val sensor = gravitySensor
        if (sensor == null) {
            onUpdate(ImuLevelState(sensorAvailable = false))
            return
        }
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    fun calibrateZeroHere() {
        offsetXDeg = rawTiltX
        offsetYDeg = rawTiltY
        offsetRollDeg = rawRoll
        calibrated = true
    }

    fun resetZeroCalibration() {
        offsetXDeg = 0.0
        offsetYDeg = 0.0
        offsetRollDeg = 0.0
        calibrated = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val alpha = 0.18
        if (!initialized) {
            gx = event.values[0].toDouble()
            gy = event.values[1].toDouble()
            gz = event.values[2].toDouble()
            initialized = true
        } else {
            gx += alpha * (event.values[0] - gx)
            gy += alpha * (event.values[1] - gy)
            gz += alpha * (event.values[2] - gz)
        }

        val norm = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(1e-5)
        val nx = gx / norm
        val ny = gy / norm
        val nz = gz / norm

        // Flat surface mode when |nz| > 0.72 (~44 deg from horizontal table)
        val isFlat = abs(nz) > 0.72

        // 2D Bubble tilt angles relative to table plane
        rawTiltX = Math.toDegrees(atan2(nx, abs(nz).coerceAtLeast(1e-4)))
        rawTiltY = Math.toDegrees(atan2(ny, abs(nz).coerceAtLeast(1e-4)))

        // 1D Horizon roll angle when holding phone upright against wall/pipe/curb
        rawRoll = Math.toDegrees(atan2(nx, ny))

        // Optical axis elevation angle: -90 deg looking straight down, 0 deg horizontal, +90 deg straight up
        val camElev = Math.toDegrees(asin(nz.coerceIn(-1.0, 1.0)))

        val adjX = rawTiltX - offsetXDeg
        val adjY = rawTiltY - offsetYDeg
        val adjRoll = normalizeAngle180(rawRoll - offsetRollDeg)

        val levelLocked = if (isFlat) {
            abs(adjX) <= 0.6 && abs(adjY) <= 0.6
        } else {
            val distFrom0 = abs(adjRoll)
            val distFrom90 = abs(abs(adjRoll) - 90.0)
            val distFrom180 = abs(abs(adjRoll) - 180.0)
            distFrom0 <= 0.6 || distFrom90 <= 0.6 || distFrom180 <= 0.6
        }

        onUpdate(
            ImuLevelState(
                sensorAvailable = true,
                isFlatMode = isFlat,
                tiltXDeg = adjX,
                tiltYDeg = adjY,
                horizonRollDeg = adjRoll,
                cameraElevationDeg = camElev,
                isLevelLocked = levelLocked,
                hasZeroCalibration = calibrated
            )
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun normalizeAngle180(deg: Double): Double {
        var a = deg
        while (a > 180.0) a -= 360.0
        while (a < -180.0) a += 360.0
        return a
    }
}
