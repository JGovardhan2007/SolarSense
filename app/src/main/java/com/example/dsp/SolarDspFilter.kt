package com.example.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Digital Signal Processing (DSP) smoothing pipeline for smartphone solar & orientation sensors.
 *
 * 1. Light Sensor (Lux):
 *    - Stage 1: 3-tap median spike rejector (suppresses single-sample ADC glitches / flicker).
 *    - Stage 2: Adaptive Exponential Moving Average (EMA) low-pass filter
 *      (smooths steady-state jitter at alpha=0.18 while accelerating up to alpha=0.60 on real light steps).
 *
 * 2. Orientation Sensor (Tilt, Roll, Azimuth):
 *    - Tilt & Roll: Low-pass EMA (alpha=0.22) to steady hand micro-tremors.
 *    - Compass Azimuth: Circular vector (sin, cos) low-pass filter so crossing 0°/360° North
 *      never produces wrap-around jumps.
 */
class SolarDspFilter(
    private val luxMinAlpha: Float = 0.18f,
    private val luxMaxAlpha: Float = 0.60f,
    private val orientationAlpha: Float = 0.22f
) {
    // Lux filter state
    private val luxWindow = ArrayDeque<Float>(3)
    private var smoothedLux: Float? = null

    // Tilt & Roll state
    private var smoothedTilt: Float? = null
    private var smoothedRoll: Float? = null

    // Circular Azimuth state (unit circle components)
    private var smoothedSinAzimuth: Double? = null
    private var smoothedCosAzimuth: Double? = null

    /**
     * Filters raw ambient light sensor lux through a 3-tap median de-glitcher
     * followed by an adaptive low-pass EMA filter.
     */
    @Synchronized
    fun filterLux(rawLux: Float): Float {
        val clampedLux = rawLux.coerceAtLeast(0f)

        // Stage 1: 3-tap sliding median filter for single-sample spike rejection
        if (luxWindow.size >= 3) {
            luxWindow.removeFirst()
        }
        luxWindow.addLast(clampedLux)

        val medianLux = when (luxWindow.size) {
            1 -> luxWindow[0]
            2 -> (luxWindow[0] + luxWindow[1]) * 0.5f
            else -> medianOfThree(luxWindow[0], luxWindow[1], luxWindow[2])
        }

        // Stage 2: Adaptive EMA low-pass filter
        val previous = smoothedLux
        if (previous == null) {
            smoothedLux = medianLux
            return medianLux
        }

        val delta = abs(medianLux - previous)
        val relativeChange = if (previous > 10f) delta / previous else if (delta > 10f) 1f else 0f

        // Smoothly interpolate alpha between minAlpha (steady state) and maxAlpha (rapid step change)
        val stepFactor = ((relativeChange - 0.10f) / 0.40f).coerceIn(0f, 1f)
        val adaptiveAlpha = if (delta > 150f || relativeChange > 0.15f) {
            luxMinAlpha + (luxMaxAlpha - luxMinAlpha) * stepFactor
        } else {
            luxMinAlpha
        }

        val filtered = previous + adaptiveAlpha * (medianLux - previous)
        smoothedLux = filtered
        return filtered
    }

    /**
     * Filters device tilt angle (degrees from flat ground, 0° to 180°).
     */
    @Synchronized
    fun filterTilt(rawTiltDeg: Float): Float {
        val previous = smoothedTilt
        if (previous == null) {
            smoothedTilt = rawTiltDeg
            return rawTiltDeg
        }
        val filtered = previous + orientationAlpha * (rawTiltDeg - previous)
        smoothedTilt = filtered
        return filtered
    }

    /**
     * Filters device roll angle (degrees).
     */
    @Synchronized
    fun filterRoll(rawRollDeg: Float): Float {
        val previous = smoothedRoll
        if (previous == null) {
            smoothedRoll = rawRollDeg
            return rawRollDeg
        }
        val filtered = previous + orientationAlpha * (rawRollDeg - previous)
        smoothedRoll = filtered
        return filtered
    }

    /**
     * Circular vector low-pass filter for compass azimuth [0, 360).
     * Filters sin(theta) and cos(theta) independently to avoid 359° <-> 1° wrap-around errors.
     */
    @Synchronized
    fun filterAzimuth(rawAzimuthDeg: Float): Float {
        val normalized = ((rawAzimuthDeg % 360f) + 360f) % 360f
        val rad = normalized * (PI / 180.0)
        val sinVal = sin(rad)
        val cosVal = cos(rad)

        val prevSin = smoothedSinAzimuth
        val prevCos = smoothedCosAzimuth
        if (prevSin == null || prevCos == null) {
            smoothedSinAzimuth = sinVal
            smoothedCosAzimuth = cosVal
            return normalized
        }

        val alpha = orientationAlpha.toDouble()
        val nextSin = prevSin + alpha * (sinVal - prevSin)
        val nextCos = prevCos + alpha * (cosVal - prevCos)

        smoothedSinAzimuth = nextSin
        smoothedCosAzimuth = nextCos

        var filteredDeg = Math.toDegrees(atan2(nextSin, nextCos)).toFloat()
        if (filteredDeg < 0f) {
            filteredDeg += 360f
        }
        return filteredDeg
    }

    /**
     * Resets all filter buffers and history states.
     */
    @Synchronized
    fun reset() {
        luxWindow.clear()
        smoothedLux = null
        smoothedTilt = null
        smoothedRoll = null
        smoothedSinAzimuth = null
        smoothedCosAzimuth = null
    }

    private fun medianOfThree(a: Float, b: Float, c: Float): Float {
        return maxOf(minOf(a, b), minOf(maxOf(a, b), c))
    }
}

/**
 * Digital Hysteresis Comparator (Schmitt Trigger) to eliminate threshold chattering.
 *
 * - When activeBelow = true (e.g. Alignment Lock):
 *     Turns ON when value <= activateThreshold, turns OFF only when value > deactivateThreshold.
 */
class HysteresisTrigger(
    val activateThreshold: Float,
    val deactivateThreshold: Float,
    val activeBelow: Boolean = true
) {
    init {
        if (activeBelow) {
            require(activateThreshold <= deactivateThreshold) {
                "For activeBelow=true, activateThreshold must be <= deactivateThreshold."
            }
        } else {
            require(activateThreshold >= deactivateThreshold) {
                "For activeBelow=false, activateThreshold must be >= deactivateThreshold."
            }
        }
    }

    var isActive: Boolean = false
        private set

    @Synchronized
    fun update(value: Float): Boolean {
        isActive = if (activeBelow) {
            when {
                !isActive && value <= activateThreshold -> true
                isActive && value > deactivateThreshold -> false
                else -> isActive
            }
        } else {
            when {
                !isActive && value >= activateThreshold -> true
                isActive && value < deactivateThreshold -> false
                else -> isActive
            }
        }
        return isActive
    }

    @Synchronized
    fun reset() {
        isActive = false
    }
}
