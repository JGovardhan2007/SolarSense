package com.example.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import com.example.dsp.SolarDspFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class SensorReadings(
    val rawLux: Float = 0f,
    val unfilteredLux: Float = 0f,
    val maxSensorRange: Float = 40000f,
    val isNearSaturation: Boolean = false,
    val tiltDegrees: Float = 0f,      // 0° = flat horizontal, 90° = vertical
    val azimuthDegrees: Float = 0f,   // Direction screen (+Z) faces: 0° = N, 90° = E, 180° = S, 270° = W
    val rollDegrees: Float = 0f,
    val hasLightSensor: Boolean = true,
    val hasOrientationSensor: Boolean = true,
    val isDspSmoothingEnabled: Boolean = true,
    val compassAccuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
)

class SolarSensorManager(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    private val dspFilter = SolarDspFilter()

    @Volatile
    private var dspEnabled: Boolean = true

    private var lastRawLux: Float = 0f
    private var lastRawTilt: Float = 0f
    private var lastRawAzimuth: Float = 0f
    private var lastRawRoll: Float = 0f

    private val _readings = MutableStateFlow(
        SensorReadings(
            hasLightSensor = lightSensor != null,
            hasOrientationSensor = rotationSensor != null,
            maxSensorRange = lightSensor?.maximumRange ?: 50000f,
            isDspSmoothingEnabled = true
        )
    )
    val readings: StateFlow<SensorReadings> = _readings.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private var isListening = false
    private var lastOrientationEmitTime = 0L

    @Synchronized
    fun setDspSmoothingEnabled(enabled: Boolean) {
        if (dspEnabled == enabled) return
        dspEnabled = enabled
        dspFilter.reset()

        val current = _readings.value
        if (enabled) {
            val smoothedLux = dspFilter.filterLux(lastRawLux)
            val smoothedTilt = dspFilter.filterTilt(lastRawTilt)
            val smoothedAzimuth = dspFilter.filterAzimuth(lastRawAzimuth)
            val smoothedRoll = dspFilter.filterRoll(lastRawRoll)
            val maxRange = current.maxSensorRange
            _readings.value = current.copy(
                rawLux = smoothedLux,
                tiltDegrees = smoothedTilt,
                azimuthDegrees = smoothedAzimuth,
                rollDegrees = smoothedRoll,
                isNearSaturation = smoothedLux >= (maxRange * 0.92f),
                isDspSmoothingEnabled = true
            )
        } else {
            val maxRange = current.maxSensorRange
            _readings.value = current.copy(
                rawLux = lastRawLux,
                tiltDegrees = lastRawTilt,
                azimuthDegrees = lastRawAzimuth,
                rollDegrees = lastRawRoll,
                isNearSaturation = lastRawLux >= (maxRange * 0.92f),
                isDspSmoothingEnabled = false
            )
        }
    }

    @Synchronized
    fun startListening() {
        if (isListening) return
        isListening = true
        dspFilter.reset()

        lightSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        rotationSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    @Synchronized
    fun stopListening() {
        if (!isListening) return
        isListening = false
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_LIGHT -> {
                val unfilteredLux = event.values[0].coerceAtLeast(0f)
                lastRawLux = unfilteredLux

                val outputLux = if (dspEnabled) dspFilter.filterLux(unfilteredLux) else unfilteredLux
                val maxRange = lightSensor?.maximumRange ?: 40000f
                val nearSaturation = unfilteredLux >= (maxRange * 0.92f) || outputLux >= (maxRange * 0.92f)

                _readings.value = _readings.value.copy(
                    rawLux = outputLux,
                    unfilteredLux = unfilteredLux,
                    maxSensorRange = maxRange,
                    isNearSaturation = nearSaturation,
                    isDspSmoothingEnabled = dspEnabled
                )
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                val now = SystemClock.elapsedRealtime()
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)

                // Direction the screen (+Z normal) faces in world horizontal plane (East = R[2], North = R[5]).
                // Falls back to top-edge azimuth when the phone is nearly flat (< ~1.7° tilt).
                val eastZ = rotationMatrix[2].toDouble()
                val northZ = rotationMatrix[5].toDouble()
                var rawAzimuth = if (hypot(eastZ, northZ) > 0.03) {
                    Math.toDegrees(atan2(eastZ, northZ)).toFloat()
                } else {
                    Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
                }
                if (rawAzimuth < 0f) {
                    rawAzimuth += 360f
                }

                // Tilt angle from flat ground (0° = flat screen facing up, 90° = vertical)
                val cosZ = min(1.0, max(-1.0, rotationMatrix[8].toDouble()))
                val rawTilt = Math.toDegrees(acos(cosZ)).toFloat()

                val rawRoll = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()

                lastRawTilt = rawTilt
                lastRawAzimuth = rawAzimuth
                lastRawRoll = rawRoll

                // Throttle StateFlow updates to ~20 Hz (50 ms) unless orientation change is significant (> 1°)
                val current = _readings.value
                val isSignificantChange = abs(rawTilt - current.tiltDegrees) > 1.0f ||
                        abs(rawAzimuth - current.azimuthDegrees) > 1.0f
                if (now - lastOrientationEmitTime < 50L && !isSignificantChange) {
                    return
                }
                lastOrientationEmitTime = now

                val outputTilt = if (dspEnabled) dspFilter.filterTilt(rawTilt) else rawTilt
                val outputAzimuth = if (dspEnabled) dspFilter.filterAzimuth(rawAzimuth) else rawAzimuth
                val outputRoll = if (dspEnabled) dspFilter.filterRoll(rawRoll) else rawRoll

                _readings.value = _readings.value.copy(
                    tiltDegrees = outputTilt,
                    azimuthDegrees = outputAzimuth,
                    rollDegrees = outputRoll,
                    isDspSmoothingEnabled = dspEnabled
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_ROTATION_VECTOR || sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
            _readings.value = _readings.value.copy(compassAccuracy = accuracy)
        }
    }
}
