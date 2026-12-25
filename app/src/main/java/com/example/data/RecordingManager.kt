package com.example.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SolarRecordingSample(
    val timestampMs: Long,
    val lux: Double,
    val irradianceWm2: Double,
    val tiltDeg: Float,
    val directionDeg: Float,
    val currentA: Double,
    val voltageV: Double,
    val powerW: Double,
    val isDiffuserOn: Boolean,
    val calibrationGain: Float,
    val panelName: String,
    val latitudeDeg: Double? = null,
    val longitudeDeg: Double? = null
)

data class SavedRecording(
    val fileName: String,
    val displayName: String,
    val filePath: String,
    val rowCount: Int,
    val timestampMs: Long
)

class RecordingSession internal constructor(
    val file: File,
    val startTimestampMs: Long,
    private val writer: BufferedWriter
) {
    var rowCount: Int = 0
        internal set
    var isClosed: Boolean = false
        internal set

    @Synchronized
    fun appendRow(csvRow: String): Boolean {
        if (isClosed) return false
        return try {
            writer.write(csvRow)
            writer.newLine()
            writer.flush()
            rowCount += 1
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun close() {
        if (isClosed) return
        isClosed = true
        try {
            writer.flush()
        } catch (_: Exception) {}
        try {
            writer.close()
        } catch (_: Exception) {}
    }
}

object RecordingCsvFormatter {
    const val CSV_HEADER =
        "date,time,lux,irradiance,tilt,direction,current,voltage,power,diffuser on/off,calibration gain,panel,latitude,longitude"

    private val dateFormat = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }

    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss", Locale.US)
    }

    fun formatCsvRow(sample: SolarRecordingSample): String {
        val sampleDate = Date(sample.timestampMs)
        val date = dateFormat.get()!!.format(sampleDate)
        val time = timeFormat.get()!!.format(sampleDate)
        val diffuserStr = if (sample.isDiffuserOn) "ON" else "OFF"
        val escapedPanel = escapeCsv(sample.panelName)
        val latStr = sample.latitudeDeg?.let { String.format(Locale.US, "%.5f", it) } ?: ""
        val lonStr = sample.longitudeDeg?.let { String.format(Locale.US, "%.5f", it) } ?: ""

        return listOf(
            date,
            time,
            String.format(Locale.US, "%.1f", sample.lux),
            String.format(Locale.US, "%.1f", sample.irradianceWm2),
            String.format(Locale.US, "%.1f", sample.tiltDeg),
            String.format(Locale.US, "%.1f", sample.directionDeg),
            String.format(Locale.US, "%.2f", sample.currentA),
            String.format(Locale.US, "%.2f", sample.voltageV),
            String.format(Locale.US, "%.1f", sample.powerW),
            diffuserStr,
            String.format(Locale.US, "%.2f", sample.calibrationGain),
            escapedPanel,
            latStr,
            lonStr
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

    /**
     * Opens a new CSV file on disk immediately and writes/flushes the header.
     * Samples written via [appendSample] are flushed right away so data survives process kills.
     */
    fun beginRecording(timestampMs: Long = System.currentTimeMillis()): RecordingSession? {
        val baseName = "SolarSense_${fileNameFormat.format(Date(timestampMs))}.csv"
        val candidate = resolveSafeFile(baseName) ?: return null
        val targetFile = if (candidate.exists()) {
            val suffix = (timestampMs % 1000).toString().padStart(3, '0')
            resolveSafeFile("SolarSense_${fileNameFormat.format(Date(timestampMs))}_$suffix.csv") ?: candidate
        } else {
            candidate
        }

        return try {
            val writer = BufferedWriter(
                OutputStreamWriter(FileOutputStream(targetFile, false), Charsets.UTF_8)
            )
            writer.write(RecordingCsvFormatter.CSV_HEADER)
            writer.newLine()
            writer.flush()
            RecordingSession(
                file = targetFile,
                startTimestampMs = timestampMs,
                writer = writer
            )
        } catch (_: Exception) {
            null
        }
    }

    fun appendSample(session: RecordingSession, sample: SolarRecordingSample): Boolean {
        val row = RecordingCsvFormatter.formatCsvRow(sample)
        return session.appendRow(row)
    }

    /**
     * Flushes and closes the recording session. Deletes the file if zero rows were written.
     */
    fun finishRecording(session: RecordingSession): SavedRecording? {
        session.close()
        if (session.rowCount <= 0 || !session.file.exists()) {
            session.file.delete()
            return null
        }
        return SavedRecording(
            fileName = session.file.name,
            displayName = formatDisplayName(session.file, session.startTimestampMs),
            filePath = session.file.absolutePath,
            rowCount = session.rowCount,
            timestampMs = session.startTimestampMs
        )
    }

    fun saveRecording(
        samples: List<SolarRecordingSample>,
        timestampMs: Long = System.currentTimeMillis()
    ): SavedRecording? {
        if (samples.isEmpty()) return null
        val session = beginRecording(timestampMs) ?: return null
        samples.forEach { appendSample(session, it) }
        return finishRecording(session)
    }

    fun listRecordings(): List<SavedRecording> {
        val dir = recordingsDir
        val files = dir.listFiles { file ->
            file.isFile && file.name.endsWith(".csv", ignoreCase = true)
        } ?: return emptyList()

        return files
            .sortedByDescending { it.lastModified() }
            .mapNotNull { file -> parseMetadata(file) }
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

    private fun parseMetadata(file: File): SavedRecording? {
        val lines = try {
            file.readLines(Charsets.UTF_8)
        } catch (_: Exception) {
            return null
        }
        val dataLines = if (lines.size > 1) lines.drop(1).filter { it.isNotBlank() } else emptyList()
        if (dataLines.isEmpty()) return null

        return SavedRecording(
            fileName = file.name,
            displayName = formatDisplayName(file, file.lastModified()),
            filePath = file.absolutePath,
            rowCount = dataLines.size,
            timestampMs = file.lastModified()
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
