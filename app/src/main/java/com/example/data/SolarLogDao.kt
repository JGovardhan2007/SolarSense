package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SolarLogDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(entry: SolarLogEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLogs(entries: List<SolarLogEntry>)

    @Query("SELECT * FROM solar_logs ORDER BY timestamp DESC")
    fun getAllLogs(): Flow<List<SolarLogEntry>>

    @Query("SELECT * FROM solar_logs WHERE timestamp >= :sinceTimestamp ORDER BY timestamp ASC")
    fun getLogsSince(sinceTimestamp: Long): Flow<List<SolarLogEntry>>

    @Query("SELECT * FROM solar_logs WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp ASC")
    fun getLogsBetween(startTime: Long, endTime: Long): Flow<List<SolarLogEntry>>

    @Query("SELECT COUNT(*) FROM solar_logs")
    suspend fun getCount(): Int

    @Query("DELETE FROM solar_logs")
    suspend fun clearAll()

    @Query("DELETE FROM solar_logs WHERE timestamp < :cutoffTimestamp")
    suspend fun deleteOlderThan(cutoffTimestamp: Long)
}
