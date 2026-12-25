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
import com.example.data.RecordingManager
import com.example.data.RecordingSession
import com.example.data.SavedRecording
import com.example.data.SolarRecordingSample
import com.example.dsp.HysteresisTrigger
import com.example.physics.CalibrationLogic
import com.example.physics.CalibrationResult
import com.example.physics.DailyYieldEstimate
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
    // Real Sensor & Calibration (separate bare vs diffuser gains)
    val rawSensorLux: Float = 0f,
    val maxSensorRange: Float = 40000f,
    val isNearSaturation: Boolean = false,
    val isDiffuserMode: Boolean = false,
    val diffuserMultiplier: Float = SolarPhysicsEngine.DEFAULT_DIFFUSER_FACTOR,
    val bareCalibrationGain: Float = 1.0f,
    val diffuserCalibrationGain: Float = 1.0f,
    val bareLastReferenceWm2: Double? = null,
    val bareLastCalibrationErrorPercent: Double? = null,
    val diffuserLastReferenceWm2: Double? = null,
    val diffuserLastCalibrationErrorPercent: Double? = null,
    val hasHardwareLightSensor: Boolean = true,
    val hasHardwareOrientationSensor: Boolean = true,
    val compassAccuracy: Int = SensorManager.SENSOR_STATUS_ACCURACY_HIGH,
    val isCompassLowAccuracy: Boolean = false,
    val cellTempC: Double = 25.0,

    // Active PV Panel
    val selectedPanel: PanelConfig = PanelConfig.PRESET_RESIDENTIAL_400W,
    val customPanel: PanelConfig = PanelConfig(
        id = "custom",
        name = "Custom PV Panel",
        scenario = "Custom Setup",
        description = "User configured module from nameplate label",
        ratedWatts = 350.0,
        vmp = 34.0,
        imp = 10.29,
        tempCoeffPercent = -0.35,
        noctC = 45.0,
        areaM2 = 1.75
    ),

    // Calculated Solar Metrics (Strictly Real Sensor Data)
    val effectiveLux: Double = 0.0,
    val gRaw: Double = 0.0,
    val poaIrradiance: Double = 0.0,
    val aoiDeg: Double = 0.0,

    // Electrical Metrics & Daily Yield Estimate
    val electricalMetrics: ElectricalMetrics = ElectricalMetrics(
        poaIrradiance = 0.0,
        livePowerW = 0.0,
        impA = 0.0,
        vmpV = 0.0,
        aoiDeg = 0.0,
        efficiencyPercent = 0.0
    ),
    val dailyYieldEstimate: DailyYieldEstimate = DailyYieldEstimate(
        estimatedKwh = 0.0,
        clearSkyKwh = 0.0,
        cloudFactor = 1.0,
        isLiveScaled = false
    ),

    // Recording & CSV History
    val isRecording: Boolean = false,
    val recordingSampleCount: Int = 0,
    val recordingElapsedSeconds: Int = 0,
    val savedRecordings: List<SavedRecording> = emptyList(),
    val recentlySavedRecording: SavedRecording? = null,

    // Locked Panel Position for Stable Daily Yield
    val isPanelPositionLocked: Boolean = false,
    val lockedPanelTiltDeg: Float = 30f,
    val lockedPanelAzimuthDeg: Float = 180f,

    // Orientation & Sun Alignment
    val currentTiltDeg: Float = 0f,
    val currentAzimuthDeg: Float = 0f,
    val sunPosition: SunPosition = SunPosition(zenithDeg = 38.0, elevationDeg = 52.0, azimuthDeg = 180.0),
    val optimalTiltDeg: Float = 35.0f,
    val optimalAzimuthDeg: Float = 180.0f,
    val alignmentErrorDeg: Float = 50.0f,
    val isOptimalAlignment: Boolean = false,
    val currentCaptureRatio: Double = 1.0,
    val orientationCurrentA: Double = 0.0,
    val maxPossibleCurrentA: Double = 0.0,
    val latitudeDeg: Double = 20.0,
    val longitudeDeg: Double = 0.0,
    val isLocationAcquired: Boolean = false,
    val isManualLatitude: Boolean = false,
    val locationProvider: String = "Auto GPS"
) {
    val calibrationGain: Float
        get() = if (isDiffuserMode) diffuserCalibrationGain else bareCalibrationGain

    val lastReferenceWm2: Double?
        get() = if (isDiffuserMode) diffuserLastReferenceWm2 else bareLastReferenceWm2

    val lastCalibrationErrorPercent: Double?
        get() = if (isDiffuserMode) diffuserLastCalibrationErrorPercent else bareLastCalibrationErrorPercent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val recordingManager = RecordingManager(application)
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
    private var currentStatsDate = currentDateString()
    private var midnightCheckJob: Job? = null
    private var recordingJob: Job? = null
    private var activeRecordingSession: RecordingSession? = null
    private var recordingStartTimeMs: Long = 0L

    // Rolling window (up to ~30s of 1 Hz samples) to smooth sky transmission ratio for daily yield
    private val cloudWindowLock = Any()
    private val cloudFactorWindow = ArrayDeque<Double>()
    private var lastCloudSampleMs: Long = 0L

    init {
        loadPersistedState()
        refreshRecordings()

        viewModelScope.launch {
            sensorManager.readings.collect { readings ->
                handleRealSensorReadings(readings)
            }
        }

        startSensors()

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
        val legacyGain = prefs.getFloat(KEY_LEGACY_CAL_GAIN, 1.0f).coerceIn(0.20f, 5.00f)
        val bareGain = if (prefs.contains(KEY_BARE_CAL_GAIN)) {
            prefs.getFloat(KEY_BARE_CAL_GAIN, 1.0f).coerceIn(0.20f, 5.00f)
        } else {
            legacyGain
        }
        val diffuserGain = prefs.getFloat(KEY_DIFFUSER_CAL_GAIN, 1.0f).coerceIn(0.20f, 5.00f)
        val diffuserMult = prefs.getFloat(KEY_DIFFUSER_MULT, SolarPhysicsEngine.DEFAULT_DIFFUSER_FACTOR)
            .coerceIn(1.0f, 20.0f)

        val bareRef = if (prefs.contains(KEY_BARE_LAST_REF)) prefs.getFloat(KEY_BARE_LAST_REF, 0f).toDouble() else null
        val bareErr = if (prefs.contains(KEY_BARE_LAST_ERR)) prefs.getFloat(KEY_BARE_LAST_ERR, 0f).toDouble() else null
        val diffRef = if (prefs.contains(KEY_DIFFUSER_LAST_REF)) prefs.getFloat(KEY_DIFFUSER_LAST_REF, 0f).toDouble() else null
        val diffErr = if (prefs.contains(KEY_DIFFUSER_LAST_ERR)) prefs.getFloat(KEY_DIFFUSER_LAST_ERR, 0f).toDouble() else null

        val savedCustomPanel = PanelConfig(
            id = "custom",
            name = "${prefs.getFloat(KEY_CUSTOM_WATTS, 350f).toInt()}W Custom Panel",
            scenario = "Custom Setup",
            description = "User configured module from nameplate label",
            ratedWatts = prefs.getFloat(KEY_CUSTOM_WATTS, 350f).toDouble().coerceIn(1.0, 10000.0),
            vmp = prefs.getFloat(KEY_CUSTOM_VMP, 34.0f).toDouble().coerceIn(1.0, 1500.0),
            imp = prefs.getFloat(KEY_CUSTOM_IMP, 10.29f).toDouble().coerceIn(0.05, 100.0),
            tempCoeffPercent = prefs.getFloat(KEY_CUSTOM_TEMP_COEFF, -0.35f).toDouble().coerceIn(-1.5, 0.0),
            noctC = prefs.getFloat(KEY_CUSTOM_NOCT, 45.0f).toDouble().coerceIn(20.0, 75.0),
            areaM2 = prefs.getFloat(KEY_CUSTOM_AREA, 1.75f).toDouble().coerceAtLeast(0.05)
        )

        val savedPanelId = prefs.getString(KEY_SELECTED_PANEL_ID, PanelConfig.PRESET_RESIDENTIAL_400W.id)
        val savedPanel = if (savedPanelId == "custom") {
            savedCustomPanel
        } else {
            PanelConfig.ALL_PRESETS.firstOrNull { it.id == savedPanelId } ?: PanelConfig.PRESET_RESIDENTIAL_400W
        }

        val isPosLocked = prefs.getBoolean(KEY_PANEL_POS_LOCKED, false)
        val lockedTilt = prefs.getFloat(KEY_LOCKED_TILT, 30f).coerceIn(0f, 90f)
        val lockedAzimuth = ((prefs.getFloat(KEY_LOCKED_AZIMUTH, 180f) % 360f) + 360f) % 360f

        val isManualLat = prefs.getBoolean(KEY_IS_MANUAL_LAT, false)
        val savedLat = if (isManualLat) {
            prefs.getFloat(KEY_MANUAL_LAT, 20.0f).toDouble().coerceIn(-85.0, 85.0)
        } else {
            20.0
        }

        // Diffuser mode intentionally always starts OFF after restart to avoid 5.2x errors if paper was removed.
        _uiState.update {
            it.copy(
                isDiffuserMode = false,
                bareCalibrationGain = bareGain,
                diffuserCalibrationGain = diffuserGain,
                diffuserMultiplier = diffuserMult,
                bareLastReferenceWm2 = bareRef,
                bareLastCalibrationErrorPercent = bareErr,
                diffuserLastReferenceWm2 = diffRef,
                diffuserLastCalibrationErrorPercent = diffErr,
                customPanel = savedCustomPanel,
                selectedPanel = savedPanel,
                isPanelPositionLocked = isPosLocked,
                lockedPanelTiltDeg = lockedTilt,
                lockedPanelAzimuthDeg = lockedAzimuth,
                isManualLatitude = isManualLat,
                latitudeDeg = savedLat,
                locationProvider = if (isManualLat) "Manual Lat" else "Auto GPS"
            )
        }
    }

    private fun persistSettings(state: SolarUiState) {
        val editor = prefs.edit()
            .putFloat(KEY_BARE_CAL_GAIN, state.bareCalibrationGain)
            .putFloat(KEY_DIFFUSER_CAL_GAIN, state.diffuserCalibrationGain)
            .putFloat(KEY_DIFFUSER_MULT, state.diffuserMultiplier)
            .putString(KEY_SELECTED_PANEL_ID, state.selectedPanel.id)
            .putFloat(KEY_CUSTOM_WATTS, state.customPanel.ratedWatts.toFloat())
            .putFloat(KEY_CUSTOM_VMP, state.customPanel.vmp.toFloat())
            .putFloat(KEY_CUSTOM_IMP, state.customPanel.imp.toFloat())
            .putFloat(KEY_CUSTOM_TEMP_COEFF, state.customPanel.tempCoeffPercent.toFloat())
            .putFloat(KEY_CUSTOM_NOCT, state.customPanel.noctC.toFloat())
            .putFloat(KEY_CUSTOM_AREA, state.customPanel.areaM2.toFloat())
            .putBoolean(KEY_PANEL_POS_LOCKED, state.isPanelPositionLocked)
            .putFloat(KEY_LOCKED_TILT, state.lockedPanelTiltDeg)
            .putFloat(KEY_LOCKED_AZIMUTH, state.lockedPanelAzimuthDeg)
            .putBoolean(KEY_IS_MANUAL_LAT, state.isManualLatitude)
            .putFloat(KEY_MANUAL_LAT, state.latitudeDeg.toFloat())

        if (state.bareLastReferenceWm2 != null) {
            editor.putFloat(KEY_BARE_LAST_REF, state.bareLastReferenceWm2.toFloat())
        } else {
            editor.remove(KEY_BARE_LAST_REF)
        }
        if (state.bareLastCalibrationErrorPercent != null) {
            editor.putFloat(KEY_BARE_LAST_ERR, state.bareLastCalibrationErrorPercent.toFloat())
        } else {
            editor.remove(KEY_BARE_LAST_ERR)
        }
        if (state.diffuserLastReferenceWm2 != null) {
            editor.putFloat(KEY_DIFFUSER_LAST_REF, state.diffuserLastReferenceWm2.toFloat())
        } else {
            editor.remove(KEY_DIFFUSER_LAST_REF)
        }
        if (state.diffuserLastCalibrationErrorPercent != null) {
            editor.putFloat(KEY_DIFFUSER_LAST_ERR, state.diffuserLastCalibrationErrorPercent.toFloat())
        } else {
            editor.remove(KEY_DIFFUSER_LAST_ERR)
        }

        editor.apply()
    }

    fun startSensors() {
        sensorManager.startListening()
        startLocationUpdates()
        startMidnightCheck()
    }

    fun stopSensors() {
        sensorManager.stopListening()
        stopLocationUpdates()
        stopMidnightCheck()
    }

    override fun onCleared() {
        super.onCleared()
        stopRecording()
        stopSensors()
    }

    private fun startMidnightCheck() {
        if (midnightCheckJob?.isActive != true) {
            midnightCheckJob = viewModelScope.launch {
                while (isActive) {
                    delay(10_000)
                    checkMidnightReset()
                }
            }
        }
    }

    private fun stopMidnightCheck() {
        midnightCheckJob?.cancel()
        midnightCheckJob = null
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
        // 1. Effective Lux = Raw Lux * active mode gain * Diffuser Factor (if paper diffuser is on)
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

        // 4. Plane of Array (POA) Irradiance (direct measurement on sensor plane)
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

        // 6. Dynamic Cell Temperature (NOCT from active panel) & Empirical PV Output
        val cellTempC = SolarPhysicsEngine.estimateCellTempC(
            poaIrradiance = poaIrradiance,
            noctC = state.selectedPanel.noctC
        )
        val electrical = SolarPhysicsEngine.calculateElectricalMetrics(
            poaIrradiance = poaIrradiance,
            panel = state.selectedPanel,
            cellTempC = cellTempC,
            aoiDeg = aoiAngleDeg
        )

        // 7. Integrated Clear-Sky Daily Yield anchored to locked panel position (or live angle if unlocked),
        // scaled by measuredPoa / clearSkyNowOnSensorPlane.
        val yieldTiltDeg = if (state.isPanelPositionLocked) state.lockedPanelTiltDeg else tilt
        val yieldAzimuthDeg = if (state.isPanelPositionLocked) state.lockedPanelAzimuthDeg else azimuth
        val yieldKey = "${state.selectedPanel.id}_${state.selectedPanel.ratedWatts.toInt()}_" +
            "${state.selectedPanel.noctC.toInt()}_${(state.selectedPanel.tempCoeffPercent * 100).toInt()}_" +
            "${(state.latitudeDeg * 10).toInt()}_${yieldTiltDeg.toInt()}_${yieldAzimuthDeg.toInt()}_$currentStatsDate"
        val clearSkyDailyKwh = if (yieldKey == cachedYieldKey) {
            cachedClearSkyYieldKwh
        } else {
            val computed = SolarPhysicsEngine.calculateClearSkyDailyYieldKwh(
                panel = state.selectedPanel,
                latitudeDeg = state.latitudeDeg,
                tiltBetaDeg = yieldTiltDeg.toDouble(),
                panelAzimuthGammaDeg = yieldAzimuthDeg.toDouble()
            )
            cachedYieldKey = yieldKey
            cachedClearSkyYieldKwh = computed
            computed
        }
        val rawYieldEstimate = SolarPhysicsEngine.calculateScaledDailyYieldKwh(
            clearSkyPanelDailyKwh = clearSkyDailyKwh,
            measuredPoaWm2 = poaIrradiance,
            currentSun = sun,
            sensorTiltDeg = tilt.toDouble(),
            sensorAzimuthDeg = azimuth.toDouble()
        )
        val dailyYieldEstimate = if (rawYieldEstimate.isLiveScaled) {
            val smoothedFactor = smoothCloudFactor(rawYieldEstimate.cloudFactor)
            rawYieldEstimate.copy(
                estimatedKwh = max(0.0, clearSkyDailyKwh * smoothedFactor),
                cloudFactor = smoothedFactor
            )
        } else {
            rawYieldEstimate
        }

        // Live current on tilted plane matches Dashboard 1:1
        val orientationCurrentA = electrical.impA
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

        return state.copy(
            effectiveLux = effectiveLux.toDouble(),
            gRaw = gRaw,
            poaIrradiance = poaIrradiance,
            aoiDeg = aoiAngleDeg,
            cellTempC = cellTempC,
            electricalMetrics = electrical,
            dailyYieldEstimate = dailyYieldEstimate,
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

    private fun smoothCloudFactor(currentFactor: Double): Double {
        val now = System.currentTimeMillis()
        synchronized(cloudWindowLock) {
            if (cloudFactorWindow.isEmpty() || now - lastCloudSampleMs >= 1000L) {
                if (cloudFactorWindow.size >= CLOUD_FACTOR_WINDOW_SIZE) {
                    cloudFactorWindow.removeFirst()
                }
                cloudFactorWindow.addLast(currentFactor)
                lastCloudSampleMs = now
            }
            return cloudFactorWindow.average()
        }
    }

    private fun resetCloudFactorWindow() {
        synchronized(cloudWindowLock) {
            cloudFactorWindow.clear()
            lastCloudSampleMs = 0L
        }
    }

    private fun checkMidnightReset() {
        val today = currentDateString()
        if (today != currentStatsDate) {
            currentStatsDate = today
            cachedYieldKey = null
            resetCloudFactorWindow()
        }
    }

    // --- Recording & CSV Export ---

    fun startRecording() {
        if (_uiState.value.isRecording) return
        val startMs = System.currentTimeMillis()
        val session = recordingManager.beginRecording(startMs) ?: return
        activeRecordingSession = session
        recordingStartTimeMs = startMs
        captureRecordingSample()
        _uiState.update {
            it.copy(
                isRecording = true,
                recordingSampleCount = session.rowCount,
                recordingElapsedSeconds = 0,
                recentlySavedRecording = null
            )
        }
        recordingJob?.cancel()
        recordingJob = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                val currentSession = activeRecordingSession ?: break
                captureRecordingSample()
                val elapsedSec = ((System.currentTimeMillis() - recordingStartTimeMs) / 1000L).toInt()
                _uiState.update {
                    it.copy(
                        recordingSampleCount = currentSession.rowCount,
                        recordingElapsedSeconds = elapsedSec
                    )
                }
            }
        }
    }

    fun stopRecording(): SavedRecording? {
        val session = activeRecordingSession
        if (!_uiState.value.isRecording && session == null) return null
        recordingJob?.cancel()
        recordingJob = null
        activeRecordingSession = null
        val saved = session?.let { recordingManager.finishRecording(it) }
        refreshRecordings()
        _uiState.update {
            it.copy(
                isRecording = false,
                recordingSampleCount = 0,
                recordingElapsedSeconds = 0,
                recentlySavedRecording = saved ?: it.recentlySavedRecording
            )
        }
        return saved
    }

    fun dismissSavedRecordingSheet() {
        _uiState.update { it.copy(recentlySavedRecording = null) }
    }

    fun deleteRecording(fileName: String) {
        recordingManager.deleteRecording(fileName)
        refreshRecordings()
        _uiState.update { state ->
            if (state.recentlySavedRecording?.fileName == fileName) {
                state.copy(recentlySavedRecording = null)
            } else {
                state
            }
        }
    }

    fun shareRecording(context: Context, fileName: String): Boolean {
        return recordingManager.shareRecording(context, fileName)
    }

    private fun refreshRecordings() {
        val list = recordingManager.listRecordings()
        _uiState.update { it.copy(savedRecordings = list) }
    }

    private fun captureRecordingSample() {
        val session = activeRecordingSession ?: return
        val state = _uiState.value
        val recordedLat = if (state.isLocationAcquired || state.isManualLatitude) state.latitudeDeg else null
        val recordedLon = if (state.isLocationAcquired) state.longitudeDeg else null
        recordingManager.appendSample(
            session = session,
            sample = SolarRecordingSample(
                timestampMs = System.currentTimeMillis(),
                lux = state.effectiveLux,
                irradianceWm2 = state.poaIrradiance,
                tiltDeg = state.currentTiltDeg,
                directionDeg = state.currentAzimuthDeg,
                currentA = state.electricalMetrics.impA,
                voltageV = state.electricalMetrics.vmpV,
                powerW = state.electricalMetrics.livePowerW,
                isDiffuserOn = state.isDiffuserMode,
                calibrationGain = state.calibrationGain,
                panelName = state.selectedPanel.name,
                latitudeDeg = recordedLat,
                longitudeDeg = recordedLon
            )
        )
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

    fun setDiffuserMode(enabled: Boolean) {
        _uiState.update { current ->
            if (current.isDiffuserMode == enabled) return@update current
            resetCloudFactorWindow()
            val stateWithToggle = current.copy(isDiffuserMode = enabled)
            recalculateMetrics(
                state = stateWithToggle,
                rawLux = stateWithToggle.rawSensorLux,
                tilt = stateWithToggle.currentTiltDeg,
                azimuth = stateWithToggle.currentAzimuthDeg
            )
        }
    }

    /**
     * Calibrates the active mode (bare sensor OR diffuser) against a reference solar meter (W/m²).
     * Rejects saturated readings, very low light (< 1 W/m²), and out-of-range gains (< 0.20x or > 5.00x).
     */
    fun calibrateWithReference(referenceWm2: Double): CalibrationResult {
        val current = _uiState.value
        val result = CalibrationLogic.evaluate(
            referenceWm2 = referenceWm2,
            rawSensorLux = current.rawSensorLux,
            isDiffuserMode = current.isDiffuserMode,
            diffuserMultiplier = current.diffuserMultiplier,
            currentModeGain = current.calibrationGain,
            isNearSaturation = current.isNearSaturation
        )

        if (result is CalibrationResult.Success) {
            _uiState.update { state ->
                val withGain = if (result.isDiffuserMode) {
                    state.copy(
                        diffuserCalibrationGain = result.gain,
                        diffuserLastReferenceWm2 = result.referenceWm2,
                        diffuserLastCalibrationErrorPercent = result.preCalibrationErrorPercent
                    )
                } else {
                    state.copy(
                        bareCalibrationGain = result.gain,
                        bareLastReferenceWm2 = result.referenceWm2,
                        bareLastCalibrationErrorPercent = result.preCalibrationErrorPercent
                    )
                }
                resetCloudFactorWindow()
                val updated = recalculateMetrics(
                    withGain,
                    withGain.rawSensorLux,
                    withGain.currentTiltDeg,
                    withGain.currentAzimuthDeg
                )
                persistSettings(updated)
                updated
            }
        }

        return result
    }

    /**
     * Resets ONLY the active mode's (bare or diffuser) calibration gain to 1.00x
     * and clears its saved reference meter reading and error percentage.
     */
    fun resetActiveCalibration() {
        _uiState.update { current ->
            val resetState = if (current.isDiffuserMode) {
                current.copy(
                    diffuserCalibrationGain = 1.0f,
                    diffuserLastReferenceWm2 = null,
                    diffuserLastCalibrationErrorPercent = null
                )
            } else {
                current.copy(
                    bareCalibrationGain = 1.0f,
                    bareLastReferenceWm2 = null,
                    bareLastCalibrationErrorPercent = null
                )
            }
            resetCloudFactorWindow()
            val updated = recalculateMetrics(
                resetState,
                resetState.rawSensorLux,
                resetState.currentTiltDeg,
                resetState.currentAzimuthDeg
            )
            persistSettings(updated)
            updated
        }
    }

    fun lockPanelPosition() {
        _uiState.update { current ->
            val locked = current.copy(
                isPanelPositionLocked = true,
                lockedPanelTiltDeg = current.currentTiltDeg.coerceIn(0f, 90f),
                lockedPanelAzimuthDeg = ((current.currentAzimuthDeg % 360f) + 360f) % 360f
            )
            cachedYieldKey = null
            val updated = recalculateMetrics(locked, locked.rawSensorLux, locked.currentTiltDeg, locked.currentAzimuthDeg)
            persistSettings(updated)
            updated
        }
    }

    fun unlockPanelPosition() {
        _uiState.update { current ->
            val unlocked = current.copy(isPanelPositionLocked = false)
            cachedYieldKey = null
            val updated = recalculateMetrics(unlocked, unlocked.rawSensorLux, unlocked.currentTiltDeg, unlocked.currentAzimuthDeg)
            persistSettings(updated)
            updated
        }
    }

    fun selectPanelPreset(panel: PanelConfig) {
        _uiState.update { current ->
            val state = current.copy(selectedPanel = panel)
            cachedYieldKey = null
            val updated = recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
            persistSettings(updated)
            updated
        }
    }

    fun updateCustomPanel(
        watts: Double,
        vmp: Double,
        imp: Double,
        tempCoeffPercent: Double = -0.35,
        noctC: Double = 45.0
    ): Boolean {
        if (watts <= 0.0 || vmp <= 0.0 || imp <= 0.0 || noctC !in 20.0..75.0 || tempCoeffPercent !in -1.5..0.0) {
            return false
        }
        val clampedWatts = watts.coerceIn(1.0, 10000.0)
        val clampedVmp = vmp.coerceIn(1.0, 1500.0)
        val clampedImp = imp.coerceIn(0.05, 100.0)
        val estimatedArea = (clampedWatts / 200.0).coerceAtLeast(0.05)

        val custom = PanelConfig(
            id = "custom",
            name = "${clampedWatts.toInt()}W Custom Panel",
            scenario = "Custom Setup",
            description = "User configured module from nameplate label",
            ratedWatts = clampedWatts,
            vmp = clampedVmp,
            imp = clampedImp,
            tempCoeffPercent = tempCoeffPercent,
            noctC = noctC,
            areaM2 = estimatedArea
        )

        _uiState.update { current ->
            val state = current.copy(
                customPanel = custom,
                selectedPanel = custom
            )
            cachedYieldKey = null
            val next = recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
            persistSettings(next)
            next
        }
        return true
    }

    fun setLatitude(latitude: Double) {
        val clamped = latitude.coerceIn(-85.0, 85.0)
        _uiState.update { current ->
            val state = current.copy(
                latitudeDeg = clamped,
                isManualLatitude = true,
                locationProvider = "Manual Lat"
            )
            cachedYieldKey = null
            val updated = recalculateMetrics(state, state.rawSensorLux, state.currentTiltDeg, state.currentAzimuthDeg)
            persistSettings(updated)
            updated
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
                isManualLatitude = false,
                locationProvider = provider
            )
            cachedYieldKey = null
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

    companion object {
        const val PREFS_NAME = "solarsense_prefs"
        private const val KEY_LEGACY_CAL_GAIN = "calibration_gain"
        private const val KEY_BARE_CAL_GAIN = "bare_calibration_gain"
        private const val KEY_BARE_LAST_REF = "bare_last_ref_wm2"
        private const val KEY_BARE_LAST_ERR = "bare_last_cal_error_pct"
        private const val KEY_DIFFUSER_CAL_GAIN = "diffuser_calibration_gain"
        private const val KEY_DIFFUSER_LAST_REF = "diffuser_last_ref_wm2"
        private const val KEY_DIFFUSER_LAST_ERR = "diffuser_last_cal_error_pct"
        private const val KEY_DIFFUSER_MULT = "diffuser_multiplier"
        private const val KEY_SELECTED_PANEL_ID = "selected_panel_id"
        private const val KEY_CUSTOM_WATTS = "custom_watts"
        private const val KEY_CUSTOM_VMP = "custom_vmp"
        private const val KEY_CUSTOM_IMP = "custom_imp"
        private const val KEY_CUSTOM_TEMP_COEFF = "custom_temp_coeff"
        private const val KEY_CUSTOM_NOCT = "custom_noct"
        private const val KEY_CUSTOM_AREA = "custom_area_m2"
        private const val KEY_PANEL_POS_LOCKED = "is_panel_position_locked"
        private const val KEY_LOCKED_TILT = "locked_panel_tilt"
        private const val KEY_LOCKED_AZIMUTH = "locked_panel_azimuth"
        private const val KEY_IS_MANUAL_LAT = "is_manual_latitude"
        private const val KEY_MANUAL_LAT = "manual_latitude_deg"
        private const val CLOUD_FACTOR_WINDOW_SIZE = 30
    }
}
