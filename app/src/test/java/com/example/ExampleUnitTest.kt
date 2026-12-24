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
        // 1. Summer solstice noon at 35°N: elevation ~78.45°, zenith ~11.55°
        val sunNoon = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 12.0
        )
        assertTrue("Sun elevation at solar noon should be > 75°", sunNoon.elevationDeg > 75.0)
        assertTrue("Sun zenith at solar noon should be < 15°", sunNoon.zenithDeg < 15.0)
        // Midday sun in Northern Hemisphere MUST be due South (azimuth = 180°)
        assertEquals(180.0, sunNoon.azimuthDeg, 1.5)

        // 2. Morning sun at 9:00 AM at 35°N must be in the East (< 180°)
        val sunMorning = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 9.0
        )
        assertTrue("Morning sun azimuth should be in Eastern sky (< 180°), was ${sunMorning.azimuthDeg}", sunMorning.azimuthDeg < 180.0)
        assertTrue("Morning sun azimuth should be > 60°", sunMorning.azimuthDeg > 60.0)

        // 3. Afternoon sun at 3:00 PM (15:00) at 35°N must be in the West (> 180°)
        val sunAfternoon = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 15.0
        )
        assertTrue("Afternoon sun azimuth should be in Western sky (> 180°), was ${sunAfternoon.azimuthDeg}", sunAfternoon.azimuthDeg > 180.0)
        assertTrue("Afternoon sun azimuth should be < 300°", sunAfternoon.azimuthDeg < 300.0)

        // 4. Southern Hemisphere noon at 35°S: Sun must be due North (azimuth = 0° or 360°)
        val sunSouthNoon = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = -35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 12.0
        )
        assertTrue("Midday sun in Southern Hemisphere must be due North, was ${sunSouthNoon.azimuthDeg}",
            sunSouthNoon.azimuthDeg <= 2.0 || sunSouthNoon.azimuthDeg >= 358.0)
    }

    @Test
    fun testAlignmentHysteresisTrigger() {
        val trigger = com.example.dsp.HysteresisTrigger(
            activateThreshold = 3.2f,
            deactivateThreshold = 4.2f,
            activeBelow = true
        )

        assertFalse("Initial state should be inactive", trigger.isActive)

        // Error above deactivate threshold -> remains false
        assertFalse(trigger.update(5.0f))

        // Error drops into hysteresis band (3.5°) from above -> still not active
        assertFalse(trigger.update(3.5f))

        // Error drops below activateThreshold (3.0° <= 3.2°) -> turns TRUE (lock acquired)
        assertTrue(trigger.update(3.0f))

        // Jitter within band (3.8° <= 4.2°) -> remains TRUE (avoids chattering!)
        assertTrue(trigger.update(3.8f))
        assertTrue(trigger.update(4.0f))

        // Large tremor exits band (4.5° > 4.2°) -> turns FALSE (lock released)
        assertFalse(trigger.update(4.5f))

        // Drops back to 3.8° -> still FALSE until crossing 3.2° again
        assertFalse(trigger.update(3.8f))
        assertTrue(trigger.update(2.5f))
    }

    @Test
    fun testClearSkyDailyYieldIntegration() {
        val panel = PanelConfig.PRESET_ROOFTOP_400W
        // Summer solstice at 35°N facing South (180°) at 25° tilt
        val summerYield = SolarPhysicsEngine.calculateClearSkyDailyYieldKwh(
            panel = panel,
            latitudeDeg = 35.0,
            tiltBetaDeg = 25.0,
            panelAzimuthGammaDeg = 180.0,
            dayOfYear = 172
        )
        // A 400W panel on a clear summer day should yield roughly 1.5 - 3.0 kWh
        assertTrue("Expected realistic summer clear-sky yield (1.2..3.5 kWh), got $summerYield",
            summerYield in 1.2..3.5)

        // Winter solstice at 35°N should yield less than summer solstice at 25° tilt
        val winterYield = SolarPhysicsEngine.calculateClearSkyDailyYieldKwh(
            panel = panel,
            latitudeDeg = 35.0,
            tiltBetaDeg = 25.0,
            panelAzimuthGammaDeg = 180.0,
            dayOfYear = 355
        )
        assertTrue("Winter yield ($winterYield) should be positive and less than summer yield ($summerYield)",
            winterYield > 0.3 && winterYield < summerYield)
    }

    @Test
    fun testNoctCellTemperatureAndNighttimeSun() {
        // NOCT model: 25°C ambient + ((45-20)/800)*800 = 50°C at 800 W/m²
        val cellTemp = SolarPhysicsEngine.estimateCellTempC(800.0, ambientTempC = 25.0, noctC = 45.0)
        assertEquals(50.0, cellTemp, 0.01)

        // Nighttime check: midnight at 35°N -> isDaylight should be false
        val nightSun = SolarPhysicsEngine.calculateSunPosition(
            latitudeDeg = 35.0,
            dayOfYear = 172,
            hourOfDayDecimal = 0.0
        )
        assertFalse("Midnight sun should have isDaylight = false", nightSun.isDaylight)
    }

    @Test
    fun testClearSkyDirectNormalAndHighSunAoi() {
        // Clear-sky DNI at 60° elevation should be strong (~850-1000 W/m²) and 0 at night
        val dniHigh = SolarPhysicsEngine.calculateClearSkyDirectNormalIrradiance(60.0)
        assertTrue("Expected clear-sky DNI in 800..1050 W/m², got $dniHigh", dniHigh in 800.0..1050.0)
        assertEquals(0.0, SolarPhysicsEngine.calculateClearSkyDirectNormalIrradiance(-5.0), 0.001)

        // High-sun / near-flat test (H2): Sun 1.4° from overhead, phone flat (tilt=0°), 30° compass error
        // True AOI must still be ~1.4° (within 3.2° lock), NOT 30°!
        val highSun = SunPosition(zenithDeg = 1.4, elevationDeg = 88.6, azimuthDeg = 180.0)
        val (_, aoi) = SolarPhysicsEngine.calculatePoaIrradiance(
            gRaw = 950.0,
            tiltBetaDeg = 0.0,
            panelAzimuthGammaDeg = 150.0, // 30° compass difference
            sun = highSun,
            isDirectPoaMode = true
        )
        assertEquals(1.4, aoi, 0.05)

        // Screen-normal (+Z) azimuth test (H1):
        // Phone tilted 35° facing South -> screen normal in world (East, North, Up) = (0, -sin(35°), cos(35°))
        val eastZ = 0.0
        val northZ = -kotlin.math.sin(Math.toRadians(35.0))
        var screenAzimuth = Math.toDegrees(kotlin.math.atan2(eastZ, northZ))
        if (screenAzimuth < 0.0) screenAzimuth += 360.0
        assertEquals(180.0, screenAzimuth, 0.01)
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
