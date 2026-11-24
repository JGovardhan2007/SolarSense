package com.example.dsp

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Non-linear Median Filter for impulse noise rejection (e.g., sudden hand shadows
 * or single-sample photodiode glitches) without blurring genuine step transitions.
 *
 * Equation: m[n] = median(x[n], x[n-1], ..., x[n - N + 1])
 */
class MedianFilter(val windowSize: Int = 5) {
    init {
        require(windowSize >= 1 && windowSize % 2 == 1) {
            "Median filter windowSize must be a positive odd integer."
        }
    }

    private val buffer = ArrayDeque<Double>(windowSize)

    fun filter(sample: Double): Double {
        if (buffer.size == windowSize) {
            buffer.removeFirst()
        }
        buffer.addLast(sample)

        val sorted = buffer.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2.0
        }
    }

    fun reset() {
        buffer.clear()
    }
}

/**
 * Causal, BIBO-stable 1st-Order IIR Low-Pass Filter (Exponential Moving Average).
 *
 * Difference equation:
 *   y[n] = alpha * x[n] + (1 - alpha) * y[n - 1]
 *
 * Z-domain transfer function:
 *   H(z) = alpha / (1 - (1 - alpha) * z^-1)
 *   Pole at z = 1 - alpha (strictly inside unit circle for 0 < alpha <= 1).
 */
class IirLowPassFilter(val alpha: Double = 0.25) {
    init {
        require(alpha > 0.0 && alpha <= 1.0) {
            "IIR filter alpha must be in (0.0, 1.0]."
        }
    }

    private var initialized = false
    private var previousOutput = 0.0

    fun filter(sample: Double): Double {
        if (!initialized) {
            previousOutput = sample
            initialized = true
            return sample
        }
        val output = alpha * sample + (1.0 - alpha) * previousOutput
        previousOutput = output
        return output
    }

    fun currentValue(): Double = previousOutput

    fun reset() {
        initialized = false
        previousOutput = 0.0
    }
}

/**
 * Circular 1st-Order IIR Low-Pass Filter for angular signals (0 to 360 degrees).
 *
 * Filters sin(theta) and cos(theta) independently and reconstructs the angle via
 * atan2(y_sin, y_cos) to avoid 359° <-> 0° wrap-around discontinuities.
 */
class CircularAngleIirFilter(val alpha: Double = 0.25) {
    private val sinFilter = IirLowPassFilter(alpha)
    private val cosFilter = IirLowPassFilter(alpha)

    fun filter(angleDegrees: Double): Double {
        val rad = Math.toRadians(angleDegrees)
        val filteredSin = sinFilter.filter(sin(rad))
        val filteredCos = cosFilter.filter(cos(rad))
        var result = Math.toDegrees(atan2(filteredSin, filteredCos))
        if (result < 0.0) {
            result += 360.0
        }
        return result
    }

    fun reset() {
        sinFilter.reset()
        cosFilter.reset()
    }
}

/**
 * Causal, Linear-Phase M-Point FIR Moving Average Low-Pass Filter.
 *
 * Difference equation:
 *   y[n] = (1 / M) * sum_{k=0}^{M-1} x[n - k]
 *
 * Z-domain transfer function:
 *   H(z) = (1 / M) * (1 - z^-M) / (1 - z^-1)
 */
class FirMovingAverageFilter(val windowSize: Int = 15) {
    init {
        require(windowSize >= 1) { "FIR moving average windowSize must be >= 1." }
    }

    private val buffer = ArrayDeque<Double>(windowSize)
    private var runningSum = 0.0

    fun filter(sample: Double): Double {
        if (buffer.size == windowSize) {
            runningSum -= buffer.removeFirst()
        }
        buffer.addLast(sample)
        runningSum += sample
        return runningSum / buffer.size
    }

    fun reset() {
        buffer.clear()
        runningSum = 0.0
    }
}

/**
 * Digital Hysteresis Comparator (Schmitt Trigger) to eliminate threshold chattering.
 *
 * - When activeBelow = false (e.g., Saturation Warning):
 *     Turns ON when value >= activateThreshold, turns OFF only when value < deactivateThreshold.
 * - When activeBelow = true (e.g., Alignment Lock):
 *     Turns ON when value <= activateThreshold, turns OFF only when value > deactivateThreshold.
 */
class HysteresisTrigger(
    val activateThreshold: Double,
    val deactivateThreshold: Double,
    val activeBelow: Boolean = false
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

    fun update(value: Double): Boolean {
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

    fun reset() {
        isActive = false
    }
}

data class FilteredLuxOutput(
    val rawLux: Double,
    val medianLux: Double,
    val filteredLux: Double,
    val smoothedYieldLux: Double,
    val isNearSaturation: Boolean
)

/**
 * Complete discrete-time DSP cascade for SolarSense ambient light readings,
 * designed for uniform sampling at fs = 10 Hz (Ts = 100 ms):
 *
 *   rawLux[n] -> 5-Point Median Filter (impulse/shadow rejection)
 *             -> 1st-Order IIR Low-Pass (alpha = 0.25, fc ≈ 0.46 Hz @ 10 Hz) -> Live metrics
 *             -> 15-Point FIR Moving Average (1.5 s window) -> Stable Projected Daily Yield
 *   saturationRatio = medianLux / maxRange -> Hysteresis Schmitt Trigger (92% ON / 85% OFF)
 */
class SolarLuxDspPipeline(
    medianWindow: Int = 5,
    iirAlpha: Double = 0.25,
    firWindow: Int = 15,
    saturationOnRatio: Double = 0.92,
    saturationOffRatio: Double = 0.85
) {
    private val medianFilter = MedianFilter(medianWindow)
    private val iirLowPassFilter = IirLowPassFilter(iirAlpha)
    private val yieldFirFilter = FirMovingAverageFilter(firWindow)
    private val saturationTrigger = HysteresisTrigger(
        activateThreshold = saturationOnRatio,
        deactivateThreshold = saturationOffRatio,
        activeBelow = false
    )

    fun process(rawLux: Double, maxSensorRange: Double): FilteredLuxOutput {
        val safeRaw = rawLux.coerceAtLeast(0.0)
        val medianLux = medianFilter.filter(safeRaw)
        val filteredLux = iirLowPassFilter.filter(medianLux)
        val smoothedYieldLux = yieldFirFilter.filter(filteredLux)

        val normalizedRange = if (maxSensorRange > 0.0) medianLux / maxSensorRange else 0.0
        val nearSaturation = saturationTrigger.update(normalizedRange)

        return FilteredLuxOutput(
            rawLux = safeRaw,
            medianLux = medianLux,
            filteredLux = filteredLux,
            smoothedYieldLux = smoothedYieldLux,
            isNearSaturation = nearSaturation
        )
    }

    fun reset() {
        medianFilter.reset()
        iirLowPassFilter.reset()
        yieldFirFilter.reset()
        saturationTrigger.reset()
    }
}
