package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.hardware.SensorManager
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

data class SolarUiState(
    // Real Sensor & Calibration
    val rawSensorLux: Float = 0f,
    val maxSensorRange: Float = 40000f,
    val isNearSaturation: Boolean = false,
    val isDiffuserMode: Boolean = false,
    val diffuserMultiplier: Float = 5.2f,
    val calibrationGain: Float = 1.0f, // 0.20x to 5.00x (preset or reference-meter calibrated)
    val lastReferenceWm2: Double? = null,
    val lastCalibrationErrorPercent: Double? = null,
    val hasHardwareLightSensor: Boolean = true,
    val hasHardwareOrientationSensor: Boolean = true,
    val isDspSmoothingEnabled: Boolean = true,
    val compassAccuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH,
    val isCompassLowAccuracy: Boolean = false,
    val cellTempC: Double = 25.0,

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

    private val prefs = application.getSharedPreferences("solarsense_prefs", Context.MODE_PRIVATE)
    private val sensorManager = SolarSensorManager(application)
    private val locationManager = application.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var locationListener: LocationListener? = null

    private var cachedYieldKey: String? = null
    private var cachedClearSkyYieldKwh: Double = 0.0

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
    private var currentStatsDate = currentDateString()
    private var energyAccumulationJob: Job? = null

    init {
        loadPersistedState()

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
            recalculateMetrics(
                state = it.copy(
                    hasHardwareLightSensor = initialReadings.hasLightSensor,
                    hasHardwareOrientationSensor = initialReadings.hasOrientationSensor,
                    maxSensorRange = initialReadings.maxSensorRange
                ),
                rawLux = it.rawSensorLux,
                tilt = it.currentTiltDeg,
                azimuth = it.currentAzimuthDeg
            )
        }
    }

    private fun currentDateString(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun loadPersistedState() {
        val savedGain = prefs.getFloat("calibration_gain", 1.0f).coerceIn(0.20f, 5.00f)
        val savedDiffuser = prefs.getBoolean("is_diffuser_mode", false)
        val savedDiffuserMult = prefs.getFloat("diffuser_multiplier", 5.2f).coerceIn(1.0f, 20.0f)
        val savedDsp = prefs.getBoolean("is_dsp_enabled", true)
        val savedPanelId = prefs.getString("selected_panel_id", PanelConfig.PRESET_RESIDENTIAL_400W.id)
        val savedCustomWatts = prefs.getFloat("custom_watts", 350f).toDouble()
        val savedCustomPanel = PanelConfig.createFromWatts(savedCustomWatts)
        val savedPanel = if (savedPanelId == "custom") {
            savedCustomPanel
        } else {
            PanelConfig.ALL_PRESETS.firstOrNull { it.id == savedPanelId } ?: PanelConfig.PRESET_RESIDENTIAL_400W
        }

        val savedDate = prefs.getString("stats_date", currentStatsDate) ?: currentStatsDate
        val isSameDay = savedDate == currentStatsDate
        val savedWh = if (isSameDay) prefs.getFloat("accumulated_wh", 0f).toDouble() else 0.0
        val savedPeak = if (isSameDay) prefs.getFloat("peak_irradiance", 0f).toDouble() else 0.0
        val savedPeakTilt = if (isSameDay) prefs.getFloat("peak_tilt", 0f) else 0f
        val savedPeakAzimuth = if (isSameDay) prefs.getFloat("peak_azimuth", 0f) else 0f
        if (!isSameDay) {
            prefs.edit()
                .putString("stats_date", currentStatsDate)
                .putFloat("accumulated_wh", 0f)
                .putFloat("peak_irradiance", 0f)
                .putFloat("peak_tilt", 0f)
                .putFloat("peak_azimuth", 0f)
                .apply()
        }

        val hasRef = prefs.contains("last_ref_wm2")
        val savedRef = if (hasRef) prefs.getFloat("last_ref_wm2", 0f).toDouble() else null
        val savedErr = if (prefs.contains("last_cal_error_pct")) prefs.getFloat("last_cal_error_pct", 0f).toDouble() else null

        sensorManager.setDspSmoothingEnabled(savedDsp)
        _uiState.update {
            it.copy(
                calibrationGain = savedGain,
                isDiffuserMode = savedDiffuser,
                diffuserMultiplier = savedDiffuserMult,
                isDspSmoothingEnabled = savedDsp,
                customPanel = savedCustomPanel,
                selectedPanel = savedPanel,
                accumulatedWattHours = savedWh,
                peakIrradianceObserved = savedPeak,
                measuredPeakTiltDeg = savedPeakTilt,
                measuredPeakAzimuthDeg = savedPeakAzimuth,
                lastReferenceWm2 = savedRef,
                lastCalibrationErrorPercent = savedErr
            )
        }
    }

    private fun persistSettings(state: SolarUiState) {
        prefs.edit()
            .putFloat("calibration_gain", state.calibrationGain)
            .putBoolean("is_diffuser_mode", state.isDiffuserMode)
            .putFloat("diffuser_multiplier", state.diffuserMultiplier)
            .putBoolean("is_dsp_enabled", state.isDspSmoothingEnabled)
            .putString("selected_panel_id", state.selectedPanel.id)
            .putFloat("custom_watts", state.customPanel.ratedWatts.toFloat())
            .apply()
    }

    private fun persistDailyStats(state: SolarUiState) {
        prefs.edit()
            .putString("stats_date", currentStatsDate)
            .putFloat("accumulated_wh", state.accumulatedWattHours.toFloat())
            .putFloat("peak_irradiance", state.peakIrradianceObserved.toFloat())
            .putFloat("peak_tilt", state.measuredPeakTiltDeg)
            .putFloat("peak_azimuth", state.measuredPeakAzimuthDeg)
            .apply()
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
        persistDailyStats(_uiState.value)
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
        val isLowCompass = readings.compassAccuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
        _uiState.update { current ->
            val trueAzimuth = applyMagneticDeclination(
                magneticAzimuthDeg = readings.azimuthDegrees,
                latitudeDeg = current.latitudeDeg,
                longitudeDeg = current.longitudeDeg
            )
            recalculateMetrics(
                state = current.copy(
                    rawSensorLux = readings.rawLux,
                    maxSensorRange = readings.maxSensorRange,
                    isNearSaturation = readings.isNearSaturation,
                    hasHardwareLightSensor = readings.hasLightSensor,
                    hasHardwareOrientationSensor = readings.hasOrientationSensor,
                    isDspSmoothingEnabled = readings.isDspSmoothingEnabled,
                    currentTiltDeg = readings.tiltDegrees,
                    currentAzimuthDeg = trueAzimuth,
                    compassAccuracy = readings.compassAccuracy,
                    isCompassLowAccuracy = isLowCompass
                ),
                rawLux = readings.rawLux,
                tilt = readings.tiltDegrees,
                azimuth = trueAzimuth
            )
        }
    }

    private fun applyMagneticDeclination(
        magneticAzimuthDeg: Float,
        latitudeDeg: Double,
        longitudeDeg: Double
    ): Float {
        return try {
            val field = GeomagneticField(
                latitudeDeg.toFloat(),
                longitudeDeg.toFloat(),
                0f,
                System.currentTimeMillis()
            )
            ((magneticAzimuthDeg + field.declination) % 360f + 360f) % 360f
        } catch (_: Exception) {
            magneticAzimuthDeg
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

        // 5. Optimal Sun Alignment & Angle of Incidence (AOI)
        val optTilt = if (sun.isDaylight) sun.zenithDeg.toFloat().coerceIn(0f, 90f) else 0f
        val optAzimuth = sun.azimuthDeg.toFloat()

        val thetaZRad = Math.toRadians(sun.zenithDeg)
        val betaRad = Math.toRadians(tilt.toDouble())
        val gammaDiffRad = Math.toRadians(sun.azimuthDeg - azimuth.toDouble())
        val cosTheta = cos(thetaZRad) * cos(betaRad) + sin(thetaZRad) * sin(betaRad) * cos(gammaDiffRad)
        val currentCaptureRatio = if (sun.isDaylight) max(0.0, min(1.0, cosTheta)) else 0.0
        val aoiAngleDeg = if (sun.isDaylight) Math.toDegrees(Math.acos(currentCaptureRatio)) else 90.0

        // 6. Dynamic Cell Temperature (NOCT) & Empirical PV Electrical Output
        val cellTempC = SolarPhysicsEngine.estimateCellTempC(poaIrradiance)
        val baseElectrical = SolarPhysicsEngine.calculateElectricalMetrics(
            poaIrradiance = poaIrradiance,
            panel = state.selectedPanel,
            cellTempC = cellTempC,
            aoiDeg = aoiAngleDeg
        )

        // Integrated Clear-Sky Daily Yield (cached by panel + location + orientation)
        val yieldKey = "${state.selectedPanel.id}_${state.selectedPanel.ratedWatts.toInt()}_" +
            "${(state.latitudeDeg * 10).toInt()}_${tilt.toInt()}_${azimuth.toInt()}_$currentStatsDate"
        val clearSkyDailyKwh = if (yieldKey == cachedYieldKey) {
            cachedClearSkyYieldKwh
        } else {
            val computed = SolarPhysicsEngine.calculateClearSkyDailyYieldKwh(
                panel = state.selectedPanel,
                latitudeDeg = state.latitudeDeg,
                tiltBetaDeg = tilt.toDouble(),
                panelAzimuthGammaDeg = azimuth.toDouble()
            )
            cachedYieldKey = yieldKey
            cachedClearSkyYieldKwh = computed
            computed
        }
        val electrical = baseElectrical.copy(projectedDailyKwh = clearSkyDailyKwh)

        // Live current on tilted plane matches Dashboard 1:1 (no double cosine)
        val orientationCurrentA = electrical.impA
        // True Clear-Sky Peak Current at current sun elevation if aligned perpendicular to the sun beam
        val clearSkyDni = if (sun.isDaylight) {
            SolarPhysicsEngine.calculateClearSkyDirectNormalIrradiance(sun.elevationDeg)
        } else {
            0.0
        }
        val clearSkyPeakNormal = if (clearSkyDni > 0.0) {
            clearSkyDni + 0.10 * clearSkyDni * sin(Math.toRadians(sun.elevationDeg)) *
                ((1.0 + cos(Math.toRadians(optTilt.toDouble()))) / 2.0)
        } else {
            0.0
        }
        val maxPossibleCurrentA = state.selectedPanel.imp * (clearSkyPeakNormal / 1000.0)

        // Alignment lock driven directly by 3D Angle of Incidence (AOI) during daylight
        val totalAlignmentError = if (sun.isDaylight) aoiAngleDeg.toFloat() else 90f
        val isAligned = if (sun.isDaylight) {
            alignmentTrigger.update(totalAlignmentError)
        } else {
            alignmentTrigger.reset()
            false
        }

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
            cellTempC = cellTempC,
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

        val today = currentDateString()
        if (today != currentStatsDate) {
            currentStatsDate = today
            cachedYieldKey = null
            _uiState.update { current ->
                val reset = current.copy(
                    accumulatedWattHours = 0.0,
                    peakIrradianceObserved = current.poaIrradiance,
                    measuredPeakTiltDeg = current.currentTiltDeg,
                    measuredPeakAzimuthDeg = current.currentAzimuthDeg
                )
                persistDailyStats(reset)
                reset
            }
            return
        }

        _uiState.update { current ->
            val powerW = current.electricalMetrics.livePowerW
            val addedWattHours = (powerW * deltaSeconds) / 3600.0
            val updated = current.copy(
                accumulatedWattHours = current.accumulatedWattHours + addedWattHours
            )
            persistDailyStats(updated)
            updated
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
            val updated = recalculateMetrics(
                state = stateWithToggle,
                rawLux = stateWithToggle.rawSensorLux,
                tilt = stateWithToggle.currentTiltDeg,
                azimuth = stateWithToggle.currentAzimuthDeg
            )
            persistSettings(updated)
            updated
        }
    }

    fun setDiffuserMode(enabled: Boolean) {
        _uiState.update { current ->
            if (current.isDiffuserMode == enabled) return@update current
            val stateWithToggle = current.copy(isDiffuserMode = enabled)
            val updated = recalculateMetrics(
                state = stateWithToggle,
                rawLux = stateWithToggle.rawSensorLux,
                tilt = stateWithToggle.currentTiltDeg,
                azimuth = stateWithToggle.currentAzimuthDeg
            )
            persistSettings(updated)
            updated
        }
    }

    fun setCalibrationGain(gain: Float) {
        val clamped = gain.coerceIn(0.20f, 5.00f)
        _uiState.update { current ->
            val state = current.copy(calibrationGain = clamped)
            val updated = recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
            persistSettings(updated)
            updated
        }
    }

    /**
     * Calibrates the app against a reference pyranometer / solar meter reading (W/m²).
     * Computes gain = referenceWm2 / uncalibratedAppWm2, saves it, and records the pre-calibration error %.
     * Returns true if calibration succeeded, false if current sensor reading is too low to calibrate.
     */
    fun calibrateWithReference(referenceWm2: Double): Boolean {
        if (referenceWm2 <= 0.0) return false
        val current = _uiState.value
        val diffuserFactor = if (current.isDiffuserMode) current.diffuserMultiplier else 1.0f
        val uncalibratedWm2 = SolarPhysicsEngine.luxToRawIrradiance(
            (current.rawSensorLux * diffuserFactor).toDouble()
        )
        if (uncalibratedWm2 < 1.0) return false

        val preCalibrationErrorPct = abs(current.poaIrradiance - referenceWm2) / referenceWm2 * 100.0
        val computedGain = (referenceWm2 / uncalibratedWm2).toFloat().coerceIn(0.20f, 5.00f)

        prefs.edit()
            .putFloat("last_ref_wm2", referenceWm2.toFloat())
            .putFloat("last_cal_error_pct", preCalibrationErrorPct.toFloat())
            .apply()

        _uiState.update { state ->
            val withGain = state.copy(
                calibrationGain = computedGain,
                lastReferenceWm2 = referenceWm2,
                lastCalibrationErrorPercent = preCalibrationErrorPct
            )
            val updated = recalculateMetrics(
                withGain,
                withGain.rawSensorLux,
                withGain.currentTiltDeg,
                withGain.currentAzimuthDeg
            )
            persistSettings(updated)
            updated
        }
        return true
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
            val updated = recalculateMetrics(state, latest.rawLux, latest.tiltDegrees, latest.azimuthDegrees)
            persistSettings(updated)
            updated
        }
    }

    fun selectPanelPreset(panel: PanelConfig) {
        _uiState.update { current ->
            val state = current.copy(selectedPanel = panel)
            val updated = recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
            persistSettings(updated)
            updated
        }
    }

    fun updateCustomWatts(watts: Double) {
        val panel = PanelConfig.createFromWatts(watts)
        _uiState.update { current ->
            val state = current.copy(
                customPanel = panel,
                selectedPanel = panel
            )
            val updated = recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
            persistSettings(updated)
            updated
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
        currentStatsDate = currentDateString()
        _uiState.update { current ->
            val reset = current.copy(
                accumulatedWattHours = 0.0,
                peakIrradianceObserved = current.poaIrradiance,
                measuredPeakTiltDeg = current.currentTiltDeg,
                measuredPeakAzimuthDeg = current.currentAzimuthDeg
            )
            persistDailyStats(reset)
            reset
        }
    }
}
