package com.example

import com.example.physics.CalibrationLogic
import com.example.physics.CalibrationResult
import com.example.physics.PanelConfig
import com.example.physics.SolarPhysicsEngine
import com.example.physics.SunPosition
import com.example.sensor.SolarSensorManager
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun testLuxToIrradianceConversion() {
        val irradiance = SolarPhysicsEngine.luxToRawIrradiance(116000.0)
        assertEquals(1000.0, irradiance, 0.01)
        assertEquals(0.0, SolarPhysicsEngine.luxToRawIrradiance(0.0), 0.001)
    }

    @Test
    fun testAoiCorrection() {
        val sunNormal = SunPosition(zenithDeg = 0.0, elevationDeg = 90.0, azimuthDeg = 180.0)
        val (poaNormal, aoiNormal) = SolarPhysicsEngine.calculatePoaIrradiance(
            gRaw = 1000.0,
            tiltBetaDeg = 0.0,
            panelAzimuthGammaDeg = 180.0,
            sun = sunNormal,
            isDirectPoaMode = false
        )
        assertEquals(1000.0, poaNormal, 1.0)
        assertEquals(0.0, aoiNormal, 0.5)

        val sun60Deg = SunPosition(zenithDeg = 60.0, elevationDeg = 30.0, azimuthDeg = 180.0)
        val (poa60, aoi60) = SolarPhysicsEngine.calculatePoaIrradiance(
            gRaw = 1000.0,
            tiltBetaDeg = 0.0,
            panelAzimuthGammaDeg = 180.0,
            sun = sun60Deg,
            isDirectPoaMode = false
        )
        assertEquals(500.0, poa60, 2.0)
        assertEquals(60.0, aoi60, 0.5)
    }

    @Test
    fun testElectricalOutputSingleDiode() {
        val panel400W = PanelConfig.PRESET_RESIDENTIAL_400W
        val metricsStc = SolarPhysicsEngine.calculateElectricalMetrics(
            poaIrradiance = 1000.0,
            panel = panel400W,
            cellTempC = 25.0
        )
        assertEquals(panel400W.imp, metricsStc.impA, 0.05)
        assertEquals(panel400W.vmp, metricsStc.vmpV, 0.05)
        assertEquals(panel400W.ratedWatts, metricsStc.livePowerW, 2.0)

        val metricsHalf = SolarPhysicsEngine.calculateElectricalMetrics(
            poaIrradiance = 500.0,
            panel = panel400W,
            cellTempC = 25.0
        )
        assertEquals(panel400W.imp * 0.5, metricsHalf.impA, 0.05)
        assertTrue(metricsHalf.livePowerW < panel400W.ratedWatts * 0.55)
        assertTrue(metricsHalf.livePowerW > panel400W.ratedWatts * 0.45)
    }

    @Test
    fun testSunPositionCalculations() {
        val sunNoon = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 12.0
        )
        assertTrue("Sun elevation at solar noon should be > 75°", sunNoon.elevationDeg > 75.0)
        assertTrue("Sun zenith at solar noon should be < 15°", sunNoon.zenithDeg < 15.0)
        assertEquals(180.0, sunNoon.azimuthDeg, 1.5)

        val sunMorning = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 9.0
        )
        assertTrue("Morning sun azimuth should be in Eastern sky (< 180°), was ${sunMorning.azimuthDeg}", sunMorning.azimuthDeg < 180.0)
        assertTrue("Morning sun azimuth should be > 60°", sunMorning.azimuthDeg > 60.0)

        val sunAfternoon = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 15.0
        )
        assertTrue("Afternoon sun azimuth should be in Western sky (> 180°), was ${sunAfternoon.azimuthDeg}", sunAfternoon.azimuthDeg > 180.0)
        assertTrue("Afternoon sun azimuth should be < 300°", sunAfternoon.azimuthDeg < 300.0)

        val sunSouthNoon = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = -35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 12.0
        )
        assertTrue(
            "Midday sun in Southern Hemisphere must be due North, was ${sunSouthNoon.azimuthDeg}",
            sunSouthNoon.azimuthDeg <= 2.0 || sunSouthNoon.azimuthDeg >= 358.0
        )
    }

    @Test
    fun testAlignmentHysteresisTrigger() {
        val trigger = com.example.dsp.HysteresisTrigger(
            activateThreshold = 3.2f,
            deactivateThreshold = 4.2f,
            activeBelow = true
        )
        assertFalse(trigger.isActive)
        assertFalse(trigger.update(5.0f))
        assertFalse(trigger.update(3.5f))
        assertTrue(trigger.update(3.0f))
        assertTrue(trigger.update(3.8f))
        assertTrue(trigger.update(4.0f))
        assertFalse(trigger.update(4.5f))
        assertFalse(trigger.update(3.8f))
        assertTrue(trigger.update(2.5f))
    }

    @Test
    fun testClearSkyAndScaledDailyYield() {
        val panel = PanelConfig.PRESET_ROOFTOP_400W
        val summerYield = SolarPhysicsEngine.calculateClearSkyDailyYieldKwh(
            panel = panel,
            latitudeDeg = 35.0,
            tiltBetaDeg = 25.0,
            panelAzimuthGammaDeg = 180.0,
            dayOfYear = 172
        )
        assertTrue("Expected realistic summer clear-sky yield (1.2..3.5 kWh), got $summerYield", summerYield in 1.2..3.5)

        val winterYield = SolarPhysicsEngine.calculateClearSkyDailyYieldKwh(
            panel = panel,
            latitudeDeg = 35.0,
            tiltBetaDeg = 25.0,
            panelAzimuthGammaDeg = 180.0,
            dayOfYear = 355
        )
        assertTrue("Winter yield ($winterYield) should be positive and less than summer yield ($summerYield)", winterYield > 0.3 && winterYield < summerYield)

        // Live scaling under thick cloud (25% of clear-sky now) vs clear sky vs night
        val middaySun = SolarPhysicsEngine.calculateSunPosition(latitudeDeg = 17.4, dayOfYear = 358, hourOfDayDecimal = 12.0)
        val clearNow = SolarPhysicsEngine.calculateClearSkyPoaIrradiance(middaySun, tiltBetaDeg = 30.0, panelAzimuthGammaDeg = 180.0)
        assertTrue("Midday clear-sky POA in Hyderabad should be > 600 W/m², got $clearNow", clearNow > 600.0)

        val cloudyEstimate = SolarPhysicsEngine.calculateScaledDailyYieldKwh(
            clearSkyPanelDailyKwh = 2.0,
            measuredPoaWm2 = clearNow * 0.25,
            currentSun = middaySun,
            sensorTiltDeg = 30.0,
            sensorAzimuthDeg = 180.0
        )
        assertTrue(cloudyEstimate.isLiveScaled)
        assertEquals(0.25, cloudyEstimate.cloudFactor, 0.01)
        assertEquals(0.50, cloudyEstimate.estimatedKwh, 0.02)

        val nightSun = SolarPhysicsEngine.calculateSunPosition(latitudeDeg = 17.4, dayOfYear = 358, hourOfDayDecimal = 0.0)
        val nightEstimate = SolarPhysicsEngine.calculateScaledDailyYieldKwh(
            clearSkyPanelDailyKwh = 2.0,
            measuredPoaWm2 = 0.0,
            currentSun = nightSun,
            sensorTiltDeg = 30.0,
            sensorAzimuthDeg = 180.0
        )
        assertFalse(nightEstimate.isLiveScaled)
        assertEquals(2.0, nightEstimate.estimatedKwh, 0.01)
    }

    @Test
    fun testNoctCellTemperatureAndNighttimeSun() {
        val cellTemp = SolarPhysicsEngine.estimateCellTempC(800.0, ambientTempC = 25.0, noctC = 45.0)
        assertEquals(50.0, cellTemp, 0.01)

        // Custom higher NOCT increases cell temperature
        val hotCellTemp = SolarPhysicsEngine.estimateCellTempC(800.0, ambientTempC = 25.0, noctC = 52.0)
        assertEquals(57.0, hotCellTemp, 0.01)

        val nightSun = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 0.0
        )
        assertFalse("Midnight sun should have isDaylight = false", nightSun.isDaylight)
    }

    @Test
    fun testScreenNormalAzimuthCallsProductionHelper() {
        // Tilted 35° facing South -> (East = 0, North = -sin(35°)) => 180°
        val south = SolarSensorManager.computeScreenNormalAzimuthDeg(
            eastZ = 0.0,
            northZ = -kotlin.math.sin(Math.toRadians(35.0)),
            fallbackAzimuthRad = 0.0
        )
        assertEquals(180f, south, 0.05f)

        // Tilted 35° facing West -> (East = -sin(35°), North = 0) => 270°
        val west = SolarSensorManager.computeScreenNormalAzimuthDeg(
            eastZ = -kotlin.math.sin(Math.toRadians(35.0)),
            northZ = 0.0,
            fallbackAzimuthRad = 0.0
        )
        assertEquals(270f, west, 0.05f)

        // Nearly flat phone falls back to top-edge orientation azimuth (e.g. East = pi/2 => 90°)
        val flatFallback = SolarSensorManager.computeScreenNormalAzimuthDeg(
            eastZ = 0.01,
            northZ = 0.01,
            fallbackAzimuthRad = Math.toRadians(90.0)
        )
        assertEquals(90f, flatFallback, 0.05f)

        // High-sun AOI test
        val highSun = SunPosition(zenithDeg = 1.4, elevationDeg = 88.6, azimuthDeg = 180.0)
        val (_, aoi) = SolarPhysicsEngine.calculatePoaIrradiance(
            gRaw = 950.0,
            tiltBetaDeg = 0.0,
            panelAzimuthGammaDeg = 150.0,
            sun = highSun,
            isDirectPoaMode = true
        )
        assertEquals(1.4, aoi, 0.05)
    }

    @Test
    fun testCalibrationValidationRejectsBadReadingsAndComputesGain() {
        // 1. Saturated sensor rejected
        val sat = CalibrationLogic.evaluate(
            referenceWm2 = 850.0,
            rawSensorLux = 39000f,
            isDiffuserMode = false,
            diffuserMultiplier = 5.2f,
            currentModeGain = 1.0f,
            isNearSaturation = true
        )
        assertTrue("Expected saturated sensor rejection", sat is CalibrationResult.Error)

        // 2. Low light (< 1 W/m²) rejected
        val dark = CalibrationLogic.evaluate(
            referenceWm2 = 500.0,
            rawSensorLux = 50f,
            isDiffuserMode = false,
            diffuserMultiplier = 5.2f,
            currentModeGain = 1.0f,
            isNearSaturation = false
        )
        assertTrue("Expected low-light rejection", dark is CalibrationResult.Error)

        // 3. Out-of-range gain (> 5.00x) rejected rather than clamped
        val tooHigh = CalibrationLogic.evaluate(
            referenceWm2 = 1000.0,
            rawSensorLux = 11600f, // 100 W/m² -> gain = 10x
            isDiffuserMode = false,
            diffuserMultiplier = 5.2f,
            currentModeGain = 1.0f,
            isNearSaturation = false
        )
        assertTrue("Expected out-of-range high gain rejection", tooHigh is CalibrationResult.Error)

        // 4. Out-of-range gain (< 0.20x) rejected rather than clamped
        val tooLow = CalibrationLogic.evaluate(
            referenceWm2 = 50.0,
            rawSensorLux = 58000f, // 500 W/m² -> gain = 0.10x
            isDiffuserMode = false,
            diffuserMultiplier = 5.2f,
            currentModeGain = 1.0f,
            isNearSaturation = false
        )
        assertTrue("Expected out-of-range low gain rejection", tooLow is CalibrationResult.Error)

        // 5. Invalid non-positive / NaN reference rejected
        assertTrue(
            CalibrationLogic.evaluate(0.0, 20000f, false, 5.2f, 1.0f, false) is CalibrationResult.Error
        )
        assertTrue(
            CalibrationLogic.evaluate(Double.NaN, 20000f, false, 5.2f, 1.0f, false) is CalibrationResult.Error
        )

        // 6. Valid bare calibration: 58000 lux / 116 = 500 W/m², ref = 600 W/m² -> gain = 1.20x, pre-cal err = 16.67%
        val bareOk = CalibrationLogic.evaluate(
            referenceWm2 = 600.0,
            rawSensorLux = 58000f,
            isDiffuserMode = false,
            diffuserMultiplier = 5.2f,
            currentModeGain = 1.0f,
            isNearSaturation = false
        )
        assertTrue(bareOk is CalibrationResult.Success)
        val ok = bareOk as CalibrationResult.Success
        assertEquals(1.20f, ok.gain, 0.005f)
        assertEquals(16.67, ok.preCalibrationErrorPercent, 0.2)

        // 7. Valid diffuser calibration: 11153.8 lux * 5.2 / 116 ≈ 500 W/m², ref = 550 -> gain ≈ 1.10x
        val diffOk = CalibrationLogic.evaluate(
            referenceWm2 = 550.0,
            rawSensorLux = 11153.8f,
            isDiffuserMode = true,
            diffuserMultiplier = 5.2f,
            currentModeGain = 1.0f,
            isNearSaturation = false
        )
        assertTrue(diffOk is CalibrationResult.Success)
        assertEquals(1.10f, (diffOk as CalibrationResult.Success).gain, 0.01f)
    }

    @Test
    fun testDspLuxSpikeRejectionAndAdaptiveSmoothing() {
        val dsp = com.example.dsp.SolarDspFilter()
        val s1 = dsp.filterLux(1000f)
        val s2 = dsp.filterLux(1000f)
        assertEquals(1000f, s1, 0.1f)
        assertEquals(1000f, s2, 0.1f)

        val afterSpike = dsp.filterLux(25000f)
        assertEquals(1000f, afterSpike, 1f)

        val afterRecover = dsp.filterLux(1005f)
        assertTrue(afterRecover < 1020f)

        dsp.reset()
        dsp.filterLux(1000f)
        dsp.filterLux(1000f)
        var stepOutput = 1000f
        repeat(6) { stepOutput = dsp.filterLux(5000f) }
        assertTrue(stepOutput > 4500f)
    }

    @Test
    fun testDspCircularAzimuthWrapAround() {
        val dsp = com.example.dsp.SolarDspFilter()
        val a1 = dsp.filterAzimuth(358f)
        assertEquals(358f, a1, 0.5f)
        val a2 = dsp.filterAzimuth(2f)
        assertTrue("Expected wrap-safe azimuth near North, got $a2", a2 >= 357f || a2 <= 3f)
    }

    @Test
    fun testRecordingCsvColumnsAndFormatting() {
        val sample = com.example.data.SolarRecordingSample(
            timestampMs = 1766563200000L,
            lux = 85000.0,
            irradianceWm2 = 800.0,
            tiltDeg = 28.5f,
            directionDeg = 181.2f,
            currentA = 10.25,
            voltageV = 31.10,
            powerW = 318.8,
            isDiffuserOn = true,
            calibrationGain = 1.05f,
            panelName = "Home, Rooftop",
            latitudeDeg = 17.38504,
            longitudeDeg = 78.48667
        )
        val csv = com.example.data.RecordingCsvFormatter.buildCsvContent(listOf(sample))
        val lines = csv.trim().lines()
        assertEquals(2, lines.size)
        assertEquals(
            "date,time,lux,irradiance,tilt,direction,current,voltage,power,diffuser on/off,calibration gain,panel,latitude,longitude",
            lines[0]
        )
        assertTrue(
            "Expected escaped panel name and coordinates in CSV row: ${lines[1]}",
            lines[1].endsWith(",\"Home, Rooftop\",17.38504,78.48667")
        )
        assertTrue("Expected diffuser ON in CSV row", lines[1].contains(",ON,1.05,"))
        assertTrue("Expected irradiance and tilt directly adjacent: ${lines[1]}", lines[1].contains(",800.0,28.5,"))
        assertTrue("Expected separate date and time columns with colon in time: ${lines[1]}", lines[1].matches(Regex("^\\d{4}-\\d{2}-\\d{2},\\d{2}:\\d{2}:\\d{2},.*")))
        assertFalse("error % column must be removed", lines[0].contains("error"))
        assertFalse("meter reading column must be removed", lines[0].contains("meter"))

        val sampleNoCoords = sample.copy(latitudeDeg = null, longitudeDeg = null)
        val rowNoCoords = com.example.data.RecordingCsvFormatter.formatCsvRow(sampleNoCoords)
        assertTrue("Expected empty lat/lon when unavailable: $rowNoCoords", rowNoCoords.endsWith(",\"Home, Rooftop\",,"))
    }
}
