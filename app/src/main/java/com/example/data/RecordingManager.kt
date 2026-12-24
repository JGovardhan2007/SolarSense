package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class SolarRecordingSample(
    val timestampMs: Long,
    val lux: Double,
    val irradianceWm2: Double,
    val meterReadingWm2: Double?,
    val tiltDeg: Float,
    val directionDeg: Float,
    val currentA: Double,
    val voltageV: Double,
    val powerW: Double,
    val isDiffuserOn: Boolean,
    val calibrationGain: Float,
    val panelName: String
) {
    val errorPercent: Double?
        get() = meterReadingWm2?.takeIf { it > 0.0 }?.let { meter ->
            abs(irradianceWm2 - meter) / meter * 100.0
        }
}

data class SavedRecording(
    val fileName: String,
    val displayName: String,
    val filePath: String,
    val rowCount: Int,
    val timestampMs: Long,
    val avgErrorPercent: Double?
)

object RecordingCsvFormatter {
    const val CSV_HEADER =
        "time,lux,irradiance,meter reading,error %,tilt,direction,current,voltage,power,diffuser on/off,calibration gain,panel"

    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    }

    fun formatCsvRow(sample: SolarRecordingSample): String {
        val time = timeFormat.get()!!.format(Date(sample.timestampMs))
        val meterStr = sample.meterReadingWm2?.takeIf { it > 0.0 }?.let {
            String.format(Locale.US, "%.1f", it)
        } ?: ""
        val errStr = sample.errorPercent?.let {
            String.format(Locale.US, "%.1f", it)
        } ?: ""
        val diffuserStr = if (sample.isDiffuserOn) "ON" else "OFF"
        val escapedPanel = escapeCsv(sample.panelName)

        return listOf(
            time,
            String.format(Locale.US, "%.1f", sample.lux),
            String.format(Locale.US, "%.1f", sample.irradianceWm2),
            meterStr,
            errStr,
            String.format(Locale.US, "%.1f", sample.tiltDeg),
            String.format(Locale.US, "%.1f", sample.directionDeg),
            String.format(Locale.US, "%.2f", sample.currentA),
            String.format(Locale.US, "%.2f", sample.voltageV),
            String.format(Locale.US, "%.1f", sample.powerW),
            diffuserStr,
            String.format(Locale.US, "%.2f", sample.calibrationGain),
            escapedPanel
        ).joinToString(",")
    }

    fun buildCsvContent(samples: List<SolarRecordingSample>): String {
        return buildString {
            append(CSV_HEADER)
            append('\n')
            samples.forEach { sample ->
                append(formatCsvRow(sample))
                append('\n')
            }
        }
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}

class RecordingManager(private val context: Context) {

    private val recordingsDir: File
        get() = File(context.filesDir, RECORDINGS_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }

    private val fileNameFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
    private val displayNameFormat = SimpleDateFormat("MMM d, HH:mm:ss", Locale.US)

    fun saveRecording(
        samples: List<SolarRecordingSample>,
        timestampMs: Long = System.currentTimeMillis()
    ): SavedRecording? {
        if (samples.isEmpty()) return null
        val fileName = "SolarSense_${fileNameFormat.format(Date(timestampMs))}.csv"
        val file = resolveSafeFile(fileName) ?: return null
        val uniqueFile = if (file.exists()) {
            val suffix = (timestampMs % 1000).toString().padStart(3, '0')
            resolveSafeFile("SolarSense_${fileNameFormat.format(Date(timestampMs))}_$suffix.csv") ?: file
        } else {
            file
        }

        val csv = RecordingCsvFormatter.buildCsvContent(samples)
        uniqueFile.writeText(csv, Charsets.UTF_8)

        val errors = samples.mapNotNull { it.errorPercent }
        val avgError = if (errors.isNotEmpty()) errors.average() else null

        return SavedRecording(
            fileName = uniqueFile.name,
            displayName = formatDisplayName(uniqueFile, timestampMs),
            filePath = uniqueFile.absolutePath,
            rowCount = samples.size,
            timestampMs = timestampMs,
            avgErrorPercent = avgError
        )
    }

    fun listRecordings(): List<SavedRecording> {
        val dir = recordingsDir
        val files = dir.listFiles { file ->
            file.isFile && file.name.endsWith(".csv", ignoreCase = true)
        } ?: return emptyList()

        return files
            .sortedByDescending { it.lastModified() }
            .map { file -> parseMetadata(file) }
    }

    fun deleteRecording(fileName: String): Boolean {
        val file = resolveSafeFile(fileName) ?: return false
        return file.exists() && file.delete()
    }

    fun shareRecording(context: Context, fileName: String): Boolean {
        val file = resolveSafeFile(fileName) ?: return false
        if (!file.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share SolarSense CSV").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveSafeFile(fileName: String): File? {
        if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
            return null
        }
        return File(recordingsDir, fileName)
    }

    private fun parseMetadata(file: File): SavedRecording {
        val lines = try {
            file.readLines(Charsets.UTF_8)
        } catch (_: Exception) {
            emptyList()
        }
        val dataLines = if (lines.size > 1) lines.drop(1).filter { it.isNotBlank() } else emptyList()
        val parsedErrors = dataLines.mapNotNull { line ->
            val cols = line.split(',')
            cols.getOrNull(4)?.toDoubleOrNull()
        }
        val avgError = if (parsedErrors.isNotEmpty()) parsedErrors.average() else null

        return SavedRecording(
            fileName = file.name,
            displayName = formatDisplayName(file, file.lastModified()),
            filePath = file.absolutePath,
            rowCount = dataLines.size,
            timestampMs = file.lastModified(),
            avgErrorPercent = avgError
        )
    }

    private fun formatDisplayName(file: File, fallbackMs: Long): String {
        val raw = file.name.removePrefix("SolarSense_").removeSuffix(".csv")
        return try {
            val parsed = fileNameFormat.parse(raw.take(19))
            if (parsed != null) displayNameFormat.format(parsed) else displayNameFormat.format(Date(fallbackMs))
        } catch (_: Exception) {
            displayNameFormat.format(Date(fallbackMs))
        }
    }

    companion object {
        const val RECORDINGS_DIR_NAME = "recordings"
    }
}
