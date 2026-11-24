package com.example

import com.example.physics.PanelConfig
import com.example.physics.SolarPhysicsEngine
import com.example.physics.SunPosition
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun testLuxToIrradianceConversion() {
        // 116.0 lux per W/m² under standard AM1.5
        val lux = 116000.0
        val irradiance = SolarPhysicsEngine.luxToRawIrradiance(lux)
        assertEquals(1000.0, irradiance, 0.01)

        val zeroLux = 0.0
        assertEquals(0.0, SolarPhysicsEngine.luxToRawIrradiance(zeroLux), 0.001)
    }

    @Test
    fun testAoiCorrection() {
        // Direct normal sun (Sun at zenith 0°, panel tilt 0°, panel azimuth = sun azimuth)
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

        // 60-degree incidence angle -> cos(60°) = 0.5 -> 500 W/m²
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

        // At STC standard test conditions: 1000 W/m², 25°C
        val metricsStc = SolarPhysicsEngine.calculateElectricalMetrics(
            poaIrradiance = 1000.0,
            panel = panel400W,
            cellTempC = 25.0
        )

        // Imp should match rated STC Imp
        assertEquals(panel400W.imp, metricsStc.impA, 0.05)
        // Vmp should match rated STC Vmp
        assertEquals(panel400W.vmp, metricsStc.vmpV, 0.05)
        // Power should match rated ~400W
        assertEquals(panel400W.ratedWatts, metricsStc.livePowerW, 2.0)

        // At half irradiance: 500 W/m²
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
        val sun = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172, // Summer solstice
            hourOfDayDecimal = 12.0 // Solar noon
        )
        // At summer solstice noon at 35°N, sun elevation should be approximately 90 - (35 - 23.45) = 78.45°
        assertTrue(sun.elevationDeg > 75.0)
        assertTrue(sun.zenithDeg < 15.0)
    }

    @Test
    fun testSolarLogEntryData() {
        val entry = com.example.data.SolarLogEntry(
            id = 1,
            timestamp = 1700000000000L,
            irradiance = 850.0,
            powerW = 340.0,
            voltageV = 32.5,
            currentA = 10.46,
            panelName = "400W Monocrystalline"
        )
        assertEquals(850.0, entry.irradiance, 0.001)
        assertEquals(340.0, entry.powerW, 0.001)
        assertEquals(32.5, entry.voltageV, 0.001)
        assertEquals(10.46, entry.currentA, 0.001)
    }

    @Test
    fun testDspLuxSpikeRejectionAndAdaptiveSmoothing() {
        val dsp = com.example.dsp.SolarDspFilter()

        // Initialize steady baseline at ~1000 lux
        val s1 = dsp.filterLux(1000f)
        val s2 = dsp.filterLux(1000f)
        assertEquals(1000f, s1, 0.1f)
        assertEquals(1000f, s2, 0.1f)

        // Inject an isolated single-frame hardware spike (e.g., 25,000 lux glitch)
        val afterSpike = dsp.filterLux(25000f)
        // Median of (1000, 1000, 25000) is 1000 -> spike completely rejected!
        assertEquals(1000f, afterSpike, 1f)

        // Next real steady reading stays locked on 1000
        val afterRecover = dsp.filterLux(1005f)
        assertTrue(afterRecover < 1020f)

        // Real sustained step change to 5000 lux converges smoothly and quickly
        dsp.reset()
        dsp.filterLux(1000f)
        dsp.filterLux(1000f)
        var stepOutput = 1000f
        repeat(6) {
            stepOutput = dsp.filterLux(5000f)
        }
        assertTrue(stepOutput > 4500f)
    }

    @Test
    fun testDspCircularAzimuthWrapAround() {
        val dsp = com.example.dsp.SolarDspFilter()

        // Start near North on the left side (358°)
        val a1 = dsp.filterAzimuth(358f)
        assertEquals(358f, a1, 0.5f)

        // Cross North to 2° -> circular filter must move through 0° (NOT jump to 180°!)
        val a2 = dsp.filterAzimuth(2f)
        assertTrue("Expected wrap-safe azimuth near North, got $a2", a2 >= 357f || a2 <= 3f)
    }
}
