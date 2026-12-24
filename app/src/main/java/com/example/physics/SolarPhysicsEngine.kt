package com.example.physics

import java.util.Calendar
import kotlin.math.*

data class PanelConfig(
    val id: String,
    val name: String,
    val description: String,
    val ratedWatts: Double,
    val vmp: Double,
    val imp: Double,
    val tempCoeffPercent: Double = -0.35, // -0.35% / °C
    val noctC: Double = 45.0,
    val areaM2: Double = 1.8,
    val scenario: String = "Solar System",
    val powerCapabilities: String = "Supplies clean solar power."
) {
    companion object {
        val PRESET_INDUSTRIAL_550W = PanelConfig(
            id = "ind_550w",
            name = "Industrial Commercial",
            scenario = "Commercial & Utility Farm",
            description = "550W High-output commercial bifacial module",
            ratedWatts = 550.0,
            vmp = 41.8,
            imp = 13.16,
            tempCoeffPercent = -0.34,
            areaM2 = 2.6,
            powerCapabilities = "Powers heavy commercial and industrial facility loads or grid-scale solar farm arrays."
        )

        val PRESET_ROOFTOP_400W = PanelConfig(
            id = "roof_400w",
            name = "Home Rooftop Panel",
            scenario = "Residential Grid-Tie",
            description = "Standard 400W residential rooftop module",
            ratedWatts = 400.0,
            vmp = 31.2,
            imp = 12.82,
            tempCoeffPercent = -0.35,
            areaM2 = 2.0,
            powerCapabilities = "Runs household refrigerator, desktop PC, home Wi-Fi router, and LED lighting."
        )

        val PRESET_BALCONY_300W = PanelConfig(
            id = "balcony_300w",
            name = "Balcony Station",
            scenario = "Apartment Micro-Inverter",
            description = "Plug-in 300W balcony solar kit",
            ratedWatts = 300.0,
            vmp = 34.0,
            imp = 8.82,
            tempCoeffPercent = -0.35,
            areaM2 = 1.5,
            powerCapabilities = "Powers home office workstations, TV, fans, and offsets daily apartment base electricity load."
        )

        val PRESET_CAMPING_100W = PanelConfig(
            id = "camp_100w",
            name = "RV & Camping Kit",
            scenario = "Portable 12V Battery",
            description = "100W portable folding panel",
            ratedWatts = 100.0,
            vmp = 18.0,
            imp = 5.55,
            tempCoeffPercent = -0.38,
            areaM2 = 0.65,
            powerCapabilities = "Charges portable power station, 12V camping cooler/fridge, drone batteries, and 3 phones."
        )

        val PRESET_RESIDENTIAL_400W = PRESET_ROOFTOP_400W

        val ALL_PRESETS = listOf(
            PRESET_INDUSTRIAL_550W,
            PRESET_ROOFTOP_400W,
            PRESET_BALCONY_300W,
            PRESET_CAMPING_100W
        )
    }
}

data class SunPosition(
    val zenithDeg: Double,
    val elevationDeg: Double,
    val azimuthDeg: Double,
    val isDaylight: Boolean = elevationDeg > 0.0
)

data class ElectricalMetrics(
    val poaIrradiance: Double, // W/m²
    val livePowerW: Double,    // W
    val impA: Double,          // Operating Current (A)
    val vmpV: Double,          // Operating Voltage (V)
    val aoiDeg: Double,
    val efficiencyPercent: Double
)

data class DailyYieldEstimate(
    val estimatedKwh: Double,
    val clearSkyKwh: Double,
    val cloudFactor: Double,
    val isLiveScaled: Boolean
)

object SolarPhysicsEngine {

    const val LUX_TO_IRRADIANCE_FACTOR = 116.0 // Standard AM1.5 solar spectrum: 116 lux per W/m²
    const val DEFAULT_DIFFUSER_FACTOR = 5.2f

    /**
     * Converts calibrated Lux to raw global irradiance (W/m²).
     */
    fun luxToRawIrradiance(lux: Double): Double {
        if (lux <= 0.0) return 0.0
        return lux / LUX_TO_IRRADIANCE_FACTOR
    }

    /**
     * Computes the Sun's position (Zenith, Elevation, Azimuth) for a given latitude,
     * day of year, and hour of day.
     */
    fun calculateSunPosition(
        latitudeDeg: Double = 35.0,
        longitudeDeg: Double = 0.0,
        useLongitudeCorrection: Boolean = false,
        dayOfYear: Int = Calendar.getInstance().get(Calendar.DAY_OF_YEAR),
        hourOfDayDecimal: Double = getCurrentHourOfDayDecimal()
    ): SunPosition {
        val latRad = Math.toRadians(latitudeDeg)

        // Solar Declination delta (Spencer / Cooper model)
        val deltaRad = Math.toRadians(23.45 * sin(Math.toRadians(360.0 / 365.0 * (284 + dayOfYear))))

        // Calculate Solar Time if GPS longitude is available.
        // tz.getOffset(...) includes DST when active, matching Calendar.HOUR_OF_DAY so DST cancels out.
        val effectiveHourDecimal = if (useLongitudeCorrection) {
            val tz = Calendar.getInstance().timeZone
            val tzOffsetHours = tz.getOffset(System.currentTimeMillis()) / 3600000.0
            val standardMeridianDeg = tzOffsetHours * 15.0
            val bRad = Math.toRadians((360.0 / 365.0) * (dayOfYear - 81))
            val eotMinutes = 9.87 * sin(2 * bRad) - 7.53 * cos(bRad) - 1.5 * sin(bRad)
            val timeCorrectionHours = ((longitudeDeg - standardMeridianDeg) * 4.0 + eotMinutes) / 60.0
            (hourOfDayDecimal + timeCorrectionHours + 24.0) % 24.0
        } else {
            hourOfDayDecimal
        }

        // Hour angle omega: 15° per hour from solar noon (12:00)
        val omegaRad = Math.toRadians(15.0 * (effectiveHourDecimal - 12.0))

        // Solar altitude angle alpha
        val sinElevation = sin(latRad) * sin(deltaRad) + cos(latRad) * cos(deltaRad) * cos(omegaRad)
        val elevationRad = asin(max(-1.0, min(1.0, sinElevation)))
        val elevationDeg = Math.toDegrees(elevationRad)
        val zenithDeg = max(0.0, 90.0 - elevationDeg)

        // Standard Compass Navigation Azimuth (0° = North, 90° = East, 180° = South, 270° = West)
        // Works universally across both Northern and Southern hemispheres
        val sinOmega = sin(omegaRad)
        val cosOmega = cos(omegaRad)
        val x = -cos(deltaRad) * sinOmega
        val y = cos(latRad) * sin(deltaRad) - sin(latRad) * cos(deltaRad) * cosOmega
        var azimuthDeg = Math.toDegrees(atan2(x, y))
        if (azimuthDeg < 0.0) {
            azimuthDeg += 360.0
        }

        return SunPosition(
            zenithDeg = zenithDeg,
            elevationDeg = max(0.0, elevationDeg),
            azimuthDeg = azimuthDeg,
            isDaylight = elevationDeg > 0.0
        )
    }

    /**
     * Estimates PV cell temperature using the standard NOCT thermal model:
     * T_cell = T_ambient + ((NOCT - 20) / 800) * G_POA
     */
    fun estimateCellTempC(
        poaIrradiance: Double,
        ambientTempC: Double = 25.0,
        noctC: Double = 45.0
    ): Double {
        return ambientTempC + ((noctC - 20.0) / 800.0) * poaIrradiance.coerceAtLeast(0.0)
    }

    /**
     * Angle of Incidence (AOI) Correction:
     * cos(theta) = cos(theta_z)*cos(beta) + sin(theta_z)*sin(beta)*cos(gamma_s - gamma)
     * G_POA = G_raw * max(0, cos(theta))
     */
    fun calculatePoaIrradiance(
        gRaw: Double,
        tiltBetaDeg: Double,
        panelAzimuthGammaDeg: Double,
        sun: SunPosition,
        isDirectPoaMode: Boolean = false
    ): Pair<Double, Double> {
        if (gRaw <= 0.0) return Pair(0.0, 90.0)

        val thetaZRad = Math.toRadians(sun.zenithDeg)
        val betaRad = Math.toRadians(tiltBetaDeg)
        val gammaDiffRad = Math.toRadians(sun.azimuthDeg - panelAzimuthGammaDeg)

        val cosTheta = cos(thetaZRad) * cos(betaRad) + sin(thetaZRad) * sin(betaRad) * cos(gammaDiffRad)
        val clampedCos = max(0.0, min(1.0, cosTheta))
        val aoiDeg = Math.toDegrees(acos(clampedCos))

        val gPoa = if (isDirectPoaMode) gRaw else (gRaw * clampedCos)
        return Pair(gPoa, aoiDeg)
    }

    /**
     * Computes empirical irradiance- and temperature-derated PV electrical metrics:
     * Imp = Imp,STC * (G_POA / 1000)
     * Vmp = Vmp,STC * [1 - tempCoeff * (Tcell - 25)] + voltageLogShift
     * P = Imp * Vmp
     */
    fun calculateElectricalMetrics(
        poaIrradiance: Double,
        panel: PanelConfig,
        cellTempC: Double = 35.0,
        aoiDeg: Double = 0.0
    ): ElectricalMetrics {
        if (poaIrradiance <= 0.01) {
            return ElectricalMetrics(
                poaIrradiance = 0.0,
                livePowerW = 0.0,
                impA = 0.0,
                vmpV = 0.0,
                aoiDeg = aoiDeg,
                efficiencyPercent = 0.0
            )
        }

        val effectiveSunRatio = poaIrradiance / 1000.0
        val imp = panel.imp * effectiveSunRatio

        val tempCoeff = abs(panel.tempCoeffPercent) / 100.0
        val tempDerate = 1.0 - tempCoeff * (cellTempC - 25.0)

        // Physically realistic silicon module logarithmic voltage shift scaled with operating voltage
        val voltageLogFactor = (panel.vmp / 30.0) * 0.85
        val voltageLogShift = voltageLogFactor * ln(max(0.01, effectiveSunRatio))
        val vmp = max(0.0, panel.vmp * tempDerate + voltageLogShift)

        val powerW = max(0.0, imp * vmp)

        // Efficiency: Power / (G_POA * Area)
        val inputSolarPower = poaIrradiance * panel.areaM2
        val efficiency = if (inputSolarPower > 0.0) {
            min(25.0, (powerW / inputSolarPower) * 100.0)
        } else 0.0

        return ElectricalMetrics(
            poaIrradiance = poaIrradiance,
            livePowerW = powerW,
            impA = imp,
            vmpV = vmp,
            aoiDeg = aoiDeg,
            efficiencyPercent = efficiency
        )
    }

    /**
     * Computes clear-sky Plane-of-Array (POA) irradiance (W/m²) on a surface with given tilt/azimuth
     * using Kasten-Young air mass, Meinel clear-sky DNI, and isotropic sky diffuse irradiance.
     */
    fun calculateClearSkyPoaIrradiance(
        sun: SunPosition,
        tiltBetaDeg: Double,
        panelAzimuthGammaDeg: Double
    ): Double {
        if (!sun.isDaylight || sun.elevationDeg <= 0.5) return 0.0
        val betaRad = Math.toRadians(tiltBetaDeg.coerceIn(0.0, 90.0))
        val skyViewFactor = (1.0 + cos(betaRad)) / 2.0
        val elDeg = sun.elevationDeg
        val sinEl = sin(Math.toRadians(elDeg))
        val dni = calculateClearSkyDirectNormalIrradiance(elDeg)
        val ghi = dni * sinEl
        val dhi = 0.10 * ghi

        val thetaZRad = Math.toRadians(sun.zenithDeg)
        val gammaDiffRad = Math.toRadians(sun.azimuthDeg - panelAzimuthGammaDeg)
        val cosTheta = (cos(thetaZRad) * cos(betaRad) + sin(thetaZRad) * sin(betaRad) * cos(gammaDiffRad))
            .coerceIn(0.0, 1.0)
        return dni * cosTheta + dhi * skyViewFactor
    }

    /**
     * Integrates clear-sky solar irradiance and PV power output from sunrise to sunset
     * for a given latitude, day of year, and panel tilt/azimuth orientation.
     * Uses Kasten-Young air mass, Meinel clear-sky DNI, isotropic sky diffuse,
     * and NOCT cell temperature modeling.
     */
    fun calculateClearSkyDailyYieldKwh(
        panel: PanelConfig,
        latitudeDeg: Double,
        tiltBetaDeg: Double,
        panelAzimuthGammaDeg: Double,
        dayOfYear: Int = Calendar.getInstance().get(Calendar.DAY_OF_YEAR),
        ambientTempC: Double = 25.0,
        systemDerate: Double = 0.86
    ): Double {
        val dtHours = 0.25 // 15-minute integration steps
        val steps = 96
        val betaRad = Math.toRadians(tiltBetaDeg.coerceIn(0.0, 90.0))
        var totalKwh = 0.0

        for (i in 0 until steps) {
            val hour = (i + 0.5) * dtHours
            val sun = calculateSunPosition(
                latitudeDeg = latitudeDeg,
                longitudeDeg = 0.0,
                useLongitudeCorrection = false,
                dayOfYear = dayOfYear,
                hourOfDayDecimal = hour
            )
            if (!sun.isDaylight || sun.elevationDeg <= 0.5) continue

            val thetaZRad = Math.toRadians(sun.zenithDeg)
            val gammaDiffRad = Math.toRadians(sun.azimuthDeg - panelAzimuthGammaDeg)
            val cosTheta = (cos(thetaZRad) * cos(betaRad) + sin(thetaZRad) * sin(betaRad) * cos(gammaDiffRad))
                .coerceIn(0.0, 1.0)
            val aoiDeg = Math.toDegrees(acos(cosTheta))

            val poaTotal = calculateClearSkyPoaIrradiance(sun, tiltBetaDeg, panelAzimuthGammaDeg)
            val cellTemp = estimateCellTempC(poaTotal, ambientTempC, noctC = panel.noctC)
            val metrics = calculateElectricalMetrics(
                poaIrradiance = poaTotal,
                panel = panel,
                cellTempC = cellTemp,
                aoiDeg = aoiDeg
            )
            totalKwh += (metrics.livePowerW * dtHours * systemDerate) / 1000.0
        }

        return max(0.0, totalKwh)
    }

    /**
     * Scales the integrated clear-sky daily yield for the panel's tilt/azimuth by the
     * live sky transmission ratio: measuredPoaWm2 / clearSkyPoaNowOnSensorPlane.
     * Falls back to the clear-sky baseline at night or when the sun is too low (< 50 W/m²).
     */
    fun calculateScaledDailyYieldKwh(
        clearSkyPanelDailyKwh: Double,
        measuredPoaWm2: Double,
        currentSun: SunPosition,
        sensorTiltDeg: Double,
        sensorAzimuthDeg: Double
    ): DailyYieldEstimate {
        val clearSkyNow = calculateClearSkyPoaIrradiance(currentSun, sensorTiltDeg, sensorAzimuthDeg)
        return if (currentSun.isDaylight && clearSkyNow > 50.0) {
            val cloudFactor = (measuredPoaWm2 / clearSkyNow).coerceIn(0.0, 1.20)
            DailyYieldEstimate(
                estimatedKwh = max(0.0, clearSkyPanelDailyKwh * cloudFactor),
                clearSkyKwh = max(0.0, clearSkyPanelDailyKwh),
                cloudFactor = cloudFactor,
                isLiveScaled = true
            )
        } else {
            DailyYieldEstimate(
                estimatedKwh = max(0.0, clearSkyPanelDailyKwh),
                clearSkyKwh = max(0.0, clearSkyPanelDailyKwh),
                cloudFactor = 1.0,
                isLiveScaled = false
            )
        }
    }

    /**
     * Kasten-Young air mass + Meinel clear-sky Direct Normal Irradiance (W/m²).
     */
    fun calculateClearSkyDirectNormalIrradiance(elevationDeg: Double): Double {
        if (elevationDeg <= 0.5) return 0.0
        val sinEl = sin(Math.toRadians(elevationDeg))
        val airMass = 1.0 / (sinEl + 0.50572 * (elevationDeg + 6.07995).pow(-1.6364))
        return 1367.0 * 0.7.pow(airMass.pow(0.678))
    }

    private fun getCurrentHourOfDayDecimal(): Double {
        val cal = Calendar.getInstance()
        val hours = cal.get(Calendar.HOUR_OF_DAY)
        val minutes = cal.get(Calendar.MINUTE)
        return hours + (minutes / 60.0)
    }
}
