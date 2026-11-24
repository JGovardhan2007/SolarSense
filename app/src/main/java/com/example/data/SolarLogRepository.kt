package com.example.data

import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import kotlin.math.max
import kotlin.math.sin

class SolarLogRepository(private val dao: SolarLogDao) {

    val allLogs: Flow<List<SolarLogEntry>> = dao.getAllLogs()

    fun getLogsSince(sinceTimestamp: Long): Flow<List<SolarLogEntry>> {
        return dao.getLogsSince(sinceTimestamp)
    }

    suspend fun logReading(entry: SolarLogEntry): Long {
        return dao.insertLog(entry)
    }

    suspend fun logReadings(entries: List<SolarLogEntry>) {
        dao.insertLogs(entries)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }

    suspend fun ensureInitialHistoricalData(panel: com.example.physics.PanelConfig) {
        if (dao.getCount() > 0) return

        // Seed 30 days of realistic solar data
        val entries = mutableListOf<SolarLogEntry>()
        val cal = Calendar.getInstance()
        val now = cal.timeInMillis

        // Generate past 30 days
        for (dayOffset in 29 downTo 0) {
            val dayCal = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.DAY_OF_YEAR, -dayOffset)
            }

            // Weather variability factor for this day (0.75 to 1.05)
            val dayWeatherFactor = 0.80 + ((dayOffset * 7) % 25) / 100.0

            // Sample hourly between 6 AM and 7 PM (13 points per day)
            for (hour in 6..19) {
                dayCal.set(Calendar.HOUR_OF_DAY, hour)
                dayCal.set(Calendar.MINUTE, 0)
                dayCal.set(Calendar.SECOND, 0)
                val timestamp = dayCal.timeInMillis
                if (timestamp > now) continue

                // Solar bell curve: hour angle normalized (6 to 19, peak at 12.5)
                val fractionOfDay = (hour - 6.0) / 13.0 // 0.0 at 6am to 1.0 at 7pm
                val solarSin = max(0.0, sin(fractionOfDay * Math.PI))
                val peakIrradianceDay = 1020.0 * dayWeatherFactor
                val poaIrradiance = peakIrradianceDay * solarSin

                val metrics = com.example.physics.SolarPhysicsEngine.calculateElectricalMetrics(
                    poaIrradiance = poaIrradiance,
                    panel = panel,
                    cellTempC = 25.0 + (poaIrradiance / 35.0)
                )

                entries.add(
                    SolarLogEntry(
                        timestamp = timestamp,
                        irradiance = poaIrradiance,
                        powerW = metrics.livePowerW,
                        voltageV = metrics.vmpV,
                        currentA = metrics.impA,
                        panelName = panel.name
                    )
                )
            }
        }

        if (entries.isNotEmpty()) {
            dao.insertLogs(entries)
        }
    }
}
