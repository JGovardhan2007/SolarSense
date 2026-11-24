package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "solar_logs")
data class SolarLogEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val irradiance: Double, // W/m² (Plane of Array)
    val powerW: Double,     // Watts
    val voltageV: Double,   // Volts (Vmp)
    val currentA: Double,   // Amperes (Imp)
    val panelName: String = "400W Monocrystalline"
)
