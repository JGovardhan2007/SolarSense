package com.example.physics

import java.util.Locale
import kotlin.math.abs

sealed class CalibrationResult {
    data class Success(
        val isDiffuserMode: Boolean,
        val gain: Float,
        val referenceWm2: Double,
        val preCalibrationErrorPercent: Double
    ) : CalibrationResult()

    data class Error(val message: String) : CalibrationResult()
}

object CalibrationLogic {
    const val MIN_GAIN = 0.20
    const val MAX_GAIN = 5.00
    const val MIN_UNCALIBRATED_WM2 = 1.0

    /**
     * Evaluates a reference pyranometer / solar meter reading against the current sensor state.
     * Rejects non-positive/NaN inputs, saturated sensor readings, very low light (< 1 W/m²),
     * and out-of-range gains (< 0.20x or > 5.00x) instead of silently clamping them.
     */
    fun evaluate(
        referenceWm2: Double,
        rawSensorLux: Float,
        isDiffuserMode: Boolean,
        diffuserMultiplier: Float,
        currentModeGain: Float,
        isNearSaturation: Boolean
    ): CalibrationResult {
        if (referenceWm2.isNaN() || referenceWm2.isInfinite() || referenceWm2 <= 0.0) {
            return CalibrationResult.Error("Enter a valid positive reference reading in W/m².")
        }

        if (isNearSaturation) {
            return CalibrationResult.Error(
                if (isDiffuserMode) {
                    "Sensor is saturated even with the diffuser on. Wait for lower glare or shade the sensor before calibrating."
                } else {
                    "Sensor is saturated. Attach the white paper diffuser and turn on Diffuser Mode before calibrating."
                }
            )
        }

        val diffuserFactor = if (isDiffuserMode) diffuserMultiplier else 1.0f
        val uncalibratedWm2 = SolarPhysicsEngine.luxToRawIrradiance(
            (rawSensorLux.coerceAtLeast(0f) * diffuserFactor).toDouble()
        )
        if (uncalibratedWm2 < MIN_UNCALIBRATED_WM2) {
            return CalibrationResult.Error(
                "Sensor reading too low (< 1 W/m²). Point at steady light first."
            )
        }

        val rawGain = referenceWm2 / uncalibratedWm2
        if (rawGain < MIN_GAIN || rawGain > MAX_GAIN) {
            return CalibrationResult.Error(
                String.format(
                    Locale.US,
                    "Computed gain (%.2fx) is outside the valid range (%.2fx–%.2fx). Check the reference reading, diffuser state, and sensor alignment.",
                    rawGain,
                    MIN_GAIN,
                    MAX_GAIN
                )
            )
        }

        val displayedWm2 = uncalibratedWm2 * currentModeGain
        val preCalibrationErrorPct = abs(displayedWm2 - referenceWm2) / referenceWm2 * 100.0

        return CalibrationResult.Success(
            isDiffuserMode = isDiffuserMode,
            gain = rawGain.toFloat(),
            referenceWm2 = referenceWm2,
            preCalibrationErrorPercent = preCalibrationErrorPct
        )
    }
}
