package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dsp.HysteresisTrigger
import com.example.physics.ElectricalMetrics
import com.example.physics.PanelConfig
import com.example.physics.SolarPhysicsEngine
import com.example.physics.SunPosition
import com.example.sensor.SensorReadings
import com.example.sensor.SolarSensorManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.*

data class SolarUiState(
    // Real Sensor & Calibration
    val rawSensorLux: Float = 0f,
    val maxSensorRange: Float = 40000f,
    val isNearSaturation: Boolean = false,
    val isDiffuserMode: Boolean = false,
    val diffuserMultiplier: Float = 5.2f,
    val calibrationGain: Float = 1.0f, // 0.80x to 1.20x
    val hasHardwareLightSensor: Boolean = true,
    val hasHardwareOrientationSensor: Boolean = true,
    val isDspSmoothingEnabled: Boolean = true,

    // Active PV Panel
    val selectedPanel: PanelConfig = PanelConfig.PRESET_RESIDENTIAL_400W,
    val customPanel: PanelConfig = PanelConfig(
        id = "custom",
        name = "Custom PV Panel",
        description = "User Configured Panel",
        ratedWatts = 350.0,
        vmp = 34.0,
        imp = 10.3,
        tempCoeffPercent = -0.35,
        areaM2 = 1.7
    ),

    // Calculated Solar Metrics (Strictly Real Sensor Data)
    val effectiveLux: Double = 0.0,
    val gRaw: Double = 0.0,
    val poaIrradiance: Double = 0.0,
    val aoiDeg: Double = 0.0,
    val peakIrradianceObserved: Double = 0.0,

    // Electrical Metrics
    val electricalMetrics: ElectricalMetrics = ElectricalMetrics(
        poaIrradiance = 0.0,
        livePowerW = 0.0,
        impA = 0.0,
        vmpV = 0.0,
        projectedDailyKwh = 0.0,
        aoiDeg = 0.0,
        efficiencyPercent = 0.0
    ),
    val accumulatedWattHours: Double = 0.0,

    // Orientation & Sun Alignment
    val currentTiltDeg: Float = 0f,
    val currentAzimuthDeg: Float = 0f,
    val sunPosition: SunPosition = SunPosition(zenithDeg = 38.0, elevationDeg = 52.0, azimuthDeg = 180.0),
    val optimalTiltDeg: Float = 35.0f,
    val optimalAzimuthDeg: Float = 180.0f,
    val alignmentErrorDeg: Float = 50.0f,
    val isOptimalAlignment: Boolean = false,
    val currentCaptureRatio: Double = 1.0, // cos(theta), 0.0 to 1.0
    val orientationCurrentA: Double = 0.0, // Live current at current tilt
    val maxPossibleCurrentA: Double = 0.0, // Maximum current if aligned 100% to sun
    val latitudeDeg: Double = 20.0,        // Real GPS latitude for astronomical calculations
    val longitudeDeg: Double = 0.0,       // Real GPS longitude for solar time calculations
    val isLocationAcquired: Boolean = false,
    val locationProvider: String = "Auto GPS",
    val measuredPeakTiltDeg: Float = 0f,   // Real physical tilt angle where highest W/m² was measured
    val measuredPeakAzimuthDeg: Float = 0f // Real physical azimuth where highest W/m² was measured
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val sensorManager = SolarSensorManager(application)
    private val locationManager = application.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var locationListener: LocationListener? = null

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vibratorManager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val _uiState = MutableStateFlow(SolarUiState())
    val uiState: StateFlow<SolarUiState> = _uiState.asStateFlow()

    private val alignmentTrigger = HysteresisTrigger(
        activateThreshold = 3.2f,
        deactivateThreshold = 4.2f,
        activeBelow = true
    )
    private var previousWasAligned = false
    private var lastCalculationTimeMs = System.currentTimeMillis()
    private var energyAccumulationJob: Job? = null

    init {
        // Collect real hardware sensor readings exclusively (no simulator)
        viewModelScope.launch {
            sensorManager.readings.collect { readings ->
                handleRealSensorReadings(readings)
            }
        }

        startSensors()

        // Detect real hardware sensor capabilities
        val initialReadings = sensorManager.readings.value
        _uiState.update {
            it.copy(
                hasHardwareLightSensor = initialReadings.hasLightSensor,
                hasHardwareOrientationSensor = initialReadings.hasOrientationSensor,
                maxSensorRange = initialReadings.maxSensorRange
            )
        }
    }

    fun startSensors() {
        sensorManager.startListening()
        startLocationUpdates()
        startEnergyAccumulation()
    }

    fun stopSensors() {
        sensorManager.stopListening()
        stopLocationUpdates()
        stopEnergyAccumulation()
    }

    override fun onCleared() {
        super.onCleared()
        stopSensors()
    }

    private fun startEnergyAccumulation() {
        lastCalculationTimeMs = System.currentTimeMillis()
        if (energyAccumulationJob?.isActive != true) {
            energyAccumulationJob = viewModelScope.launch {
                while (isActive) {
                    delay(1000)
                    updateAccumulatedEnergy()
                }
            }
        }
    }

    private fun stopEnergyAccumulation() {
        energyAccumulationJob?.cancel()
        energyAccumulationJob = null
    }

    private fun handleRealSensorReadings(readings: SensorReadings) {
        _uiState.update { current ->
            recalculateMetrics(
                state = current.copy(
                    rawSensorLux = readings.rawLux,
                    maxSensorRange = readings.maxSensorRange,
                    isNearSaturation = readings.isNearSaturation,
                    hasHardwareLightSensor = readings.hasLightSensor,
                    hasHardwareOrientationSensor = readings.hasOrientationSensor,
                    isDspSmoothingEnabled = readings.isDspSmoothingEnabled,
                    currentTiltDeg = readings.tiltDegrees,
                    currentAzimuthDeg = readings.azimuthDegrees
                ),
                rawLux = readings.rawLux,
                tilt = readings.tiltDegrees,
                azimuth = readings.azimuthDegrees
            )
        }
    }

    private fun recalculateMetrics(
        state: SolarUiState,
        rawLux: Float,
        tilt: Float,
        azimuth: Float
    ): SolarUiState {
        // 1. Effective Lux = Raw Lux * Calibration Gain * Diffuser Factor (if paper diffuser is on)
        val diffuserFactor = if (state.isDiffuserMode) state.diffuserMultiplier else 1.0f
        val effectiveLux = rawLux * state.calibrationGain * diffuserFactor

        // 2. AM1.5 Conversion: 116.0 lux per W/m²
        val gRaw = SolarPhysicsEngine.luxToRawIrradiance(effectiveLux.toDouble())

        // 3. Astronomical Solar Position
        val sun = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = state.latitudeDeg,
            longitudeDeg = state.longitudeDeg,
            useLongitudeCorrection = state.isLocationAcquired
        )

        // 4. Plane of Array (POA) Irradiance (direct measurement on panel plane)
        val (poaIrradiance, _) = SolarPhysicsEngine.calculatePoaIrradiance(
            gRaw = gRaw,
            tiltBetaDeg = tilt.toDouble(),
            panelAzimuthGammaDeg = azimuth.toDouble(),
            sun = sun,
            isDirectPoaMode = true
        )

        // 5. Optimal Sun Alignment & Current Maximization calculations
        val optTilt = sun.zenithDeg.toFloat()
        val optAzimuth = sun.azimuthDeg.toFloat()

        // Angle of Incidence (AOI) cos(theta) determining current capture
        val thetaZRad = Math.toRadians(sun.zenithDeg)
        val betaRad = Math.toRadians(tilt.toDouble())
        val gammaDiffRad = Math.toRadians(sun.azimuthDeg - azimuth.toDouble())
        val cosTheta = cos(thetaZRad) * cos(betaRad) + sin(thetaZRad) * sin(betaRad) * cos(gammaDiffRad)
        val currentCaptureRatio = max(0.0, min(1.0, cosTheta))
        val aoiAngleDeg = Math.toDegrees(Math.acos(currentCaptureRatio))

        // 6. Electrical Single-Diode Approximations with real AOI
        val electrical = SolarPhysicsEngine.calculateElectricalMetrics(
            poaIrradiance = poaIrradiance,
            panel = state.selectedPanel,
            cellTempC = 35.0,
            aoiDeg = aoiAngleDeg
        )

        val maxPossibleCurrentA = state.selectedPanel.imp * (gRaw / 1000.0)
        val orientationCurrentA = maxPossibleCurrentA * currentCaptureRatio

        val tiltDiff = abs(tilt - optTilt)
        val azimuthDiff = min(abs(azimuth - optAzimuth), 360f - abs(azimuth - optAzimuth))
        val totalAlignmentError = sqrt((tiltDiff * tiltDiff) + (azimuthDiff * azimuthDiff))
        val isAligned = alignmentTrigger.update(totalAlignmentError)

        if (isAligned && !previousWasAligned) {
            triggerHapticClick()
        }
        previousWasAligned = isAligned

        // Track real physical peak sunlight angle
        val isNewPeak = poaIrradiance > state.peakIrradianceObserved && poaIrradiance > 0.0
        val newPeak = if (isNewPeak) poaIrradiance else state.peakIrradianceObserved
        val peakTilt = if (isNewPeak) tilt else state.measuredPeakTiltDeg
        val peakAzimuth = if (isNewPeak) azimuth else state.measuredPeakAzimuthDeg

        return state.copy(
            effectiveLux = effectiveLux.toDouble(),
            gRaw = gRaw,
            poaIrradiance = poaIrradiance,
            aoiDeg = aoiAngleDeg,
            peakIrradianceObserved = newPeak,
            measuredPeakTiltDeg = peakTilt,
            measuredPeakAzimuthDeg = peakAzimuth,
            electricalMetrics = electrical,
            sunPosition = sun,
            optimalTiltDeg = optTilt,
            optimalAzimuthDeg = optAzimuth,
            alignmentErrorDeg = totalAlignmentError,
            isOptimalAlignment = isAligned,
            currentCaptureRatio = currentCaptureRatio,
            orientationCurrentA = orientationCurrentA,
            maxPossibleCurrentA = maxPossibleCurrentA
        )
    }

    private fun updateAccumulatedEnergy() {
        val now = System.currentTimeMillis()
        val deltaSeconds = (now - lastCalculationTimeMs) / 1000.0
        lastCalculationTimeMs = now

        _uiState.update { current ->
            val powerW = current.electricalMetrics.livePowerW
            val addedWattHours = (powerW * deltaSeconds) / 3600.0
            current.copy(
                accumulatedWattHours = current.accumulatedWattHours + addedWattHours
            )
        }
    }

    fun triggerHapticClick() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(35)
            }
        } catch (_: Exception) {}
    }

    fun toggleDiffuserMode() {
        _uiState.update { current ->
            val nextDiffuser = !current.isDiffuserMode
            val stateWithToggle = current.copy(isDiffuserMode = nextDiffuser)
            recalculateMetrics(
                state = stateWithToggle,
                rawLux = stateWithToggle.rawSensorLux,
                tilt = stateWithToggle.currentTiltDeg,
                azimuth = stateWithToggle.currentAzimuthDeg
            )
        }
    }

    fun setDiffuserMode(enabled: Boolean) {
        _uiState.update { current ->
            if (current.isDiffuserMode == enabled) return@update current
            val stateWithToggle = current.copy(isDiffuserMode = enabled)
            recalculateMetrics(
                state = stateWithToggle,
                rawLux = stateWithToggle.rawSensorLux,
                tilt = stateWithToggle.currentTiltDeg,
                azimuth = stateWithToggle.currentAzimuthDeg
            )
        }
    }

    fun setCalibrationGain(gain: Float) {
        val clamped = gain.coerceIn(0.80f, 1.20f)
        _uiState.update { current ->
            val state = current.copy(calibrationGain = clamped)
            recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
        }
    }

    fun setDspSmoothingEnabled(enabled: Boolean) {
        sensorManager.setDspSmoothingEnabled(enabled)
        val latest = sensorManager.readings.value
        _uiState.update { current ->
            val state = current.copy(
                isDspSmoothingEnabled = enabled,
                rawSensorLux = latest.rawLux,
                isNearSaturation = latest.isNearSaturation,
                currentTiltDeg = latest.tiltDegrees,
                currentAzimuthDeg = latest.azimuthDegrees
            )
            recalculateMetrics(state, latest.rawLux, latest.tiltDegrees, latest.azimuthDegrees)
        }
    }

    fun selectPanelPreset(panel: PanelConfig) {
        _uiState.update { current ->
            val state = current.copy(selectedPanel = panel)
            recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
        }
    }

    fun updateCustomWatts(watts: Double) {
        val panel = PanelConfig.createFromWatts(watts)
        _uiState.update { current ->
            val state = current.copy(
                customPanel = panel,
                selectedPanel = panel
            )
            recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
        }
    }

    fun updateCustomPanel(
        watts: Double,
        vmp: Double,
        imp: Double
    ) {
        val updated = _uiState.value.customPanel.copy(
            ratedWatts = watts,
            vmp = vmp,
            imp = imp
        )
        _uiState.update { current ->
            val state = current.copy(
                customPanel = updated,
                selectedPanel = updated
            )
            recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
        }
    }

    fun setLatitude(latitude: Double) {
        val clamped = latitude.coerceIn(-80.0, 80.0)
        _uiState.update { current ->
            val state = current.copy(latitudeDeg = clamped)
            recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
        }
    }

    fun updateUserLocation(latitude: Double, longitude: Double, provider: String = "GPS") {
        val clampedLat = latitude.coerceIn(-85.0, 85.0)
        val clampedLon = longitude.coerceIn(-180.0, 180.0)
        _uiState.update { current ->
            val state = current.copy(
                latitudeDeg = clampedLat,
                longitudeDeg = clampedLon,
                isLocationAcquired = true,
                locationProvider = provider
            )
            recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
        }
    }

    @SuppressLint("MissingPermission")
    fun startLocationUpdates() {
        try {
            val hasFine = ContextCompat.checkSelfPermission(
                getApplication(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(
                getApplication(),
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasFine && !hasCoarse) return

            // 1. Immediately read last known location for zero lag
            val lastGps = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val lastNet = locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val best = when {
                lastGps != null && lastNet != null -> if (lastGps.time > lastNet.time) lastGps else lastNet
                lastGps != null -> lastGps
                else -> lastNet
            }
            best?.let {
                updateUserLocation(it.latitude, it.longitude, it.provider ?: "GPS")
            }

            // 2. Register live location updates
            if (locationListener == null) {
                locationListener = object : LocationListener {
                    override fun onLocationChanged(loc: Location) {
                        updateUserLocation(loc.latitude, loc.longitude, loc.provider ?: "GPS")
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
            }

            locationListener?.let { listener ->
                if (locationManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) {
                    locationManager.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        15000L,
                        10f,
                        listener
                    )
                }
                if (locationManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true) {
                    locationManager.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        15000L,
                        10f,
                        listener
                    )
                }
            }
        } catch (_: Exception) {}
    }

    fun stopLocationUpdates() {
        locationListener?.let { listener ->
            try {
                locationManager?.removeUpdates(listener)
            } catch (_: Exception) {}
        }
    }

    fun resetDailyStats() {
        _uiState.update { current ->
            current.copy(
                accumulatedWattHours = 0.0,
                peakIrradianceObserved = current.poaIrradiance,
                measuredPeakTiltDeg = current.currentTiltDeg,
                measuredPeakAzimuthDeg = current.currentAzimuthDeg
            )
        }
    }
}
