package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(MainViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun `read string from context`() {
        assertEquals("SolarSense", app.getString(R.string.app_name))
    }

    @Test
    fun `diffuser always starts off after restart and gains stay isolated`() {
        val prefs = app.getSharedPreferences(MainViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("is_diffuser_mode", true) // legacy key should be ignored
            .putFloat("bare_calibration_gain", 1.15f)
            .putFloat("bare_last_ref_wm2", 600f)
            .putFloat("bare_last_cal_error_pct", 12.5f)
            .putFloat("diffuser_calibration_gain", 0.92f)
            .putFloat("diffuser_last_ref_wm2", 850f)
            .putFloat("diffuser_last_cal_error_pct", 8.0f)
            .commit()

        val vm = MainViewModel(app)
        // Diffuser must always start OFF
        assertFalse(vm.uiState.value.isDiffuserMode)
        assertEquals(1.15f, vm.uiState.value.calibrationGain, 0.001f)
        assertEquals(600.0, vm.uiState.value.lastReferenceWm2!!, 0.1)

        // Switching to diffuser selects diffuser's own saved gain/reference
        vm.setDiffuserMode(true)
        assertEquals(0.92f, vm.uiState.value.calibrationGain, 0.001f)
        assertEquals(850.0, vm.uiState.value.lastReferenceWm2!!, 0.1)

        // Resetting active mode clears ONLY diffuser gain & metadata
        vm.resetActiveCalibration()
        assertEquals(1.0f, vm.uiState.value.diffuserCalibrationGain, 0.001f)
        assertNull(vm.uiState.value.diffuserLastReferenceWm2)
        assertNull(vm.uiState.value.diffuserLastCalibrationErrorPercent)

        // Bare calibration remains intact
        vm.setDiffuserMode(false)
        assertEquals(1.15f, vm.uiState.value.bareCalibrationGain, 0.001f)
        assertEquals(600.0, vm.uiState.value.bareLastReferenceWm2!!, 0.1)
    }

    @Test
    fun `manual latitude, custom panel specs, and panel lock persist across restart`() {
        val vm1 = MainViewModel(app)
        vm1.setLatitude(-33.87)
        assertTrue(vm1.updateCustomPanel(watts = 430.0, vmp = 32.5, imp = 13.23, tempCoeffPercent = -0.30, noctC = 43.0))
        vm1.lockPanelPosition()

        val vm2 = MainViewModel(app)
        val state = vm2.uiState.value
        assertTrue(state.isManualLatitude)
        assertEquals(-33.87, state.latitudeDeg, 0.01)
        assertEquals("custom", state.selectedPanel.id)
        assertEquals(430.0, state.selectedPanel.ratedWatts, 0.1)
        assertEquals(32.5, state.selectedPanel.vmp, 0.1)
        assertEquals(13.23, state.selectedPanel.imp, 0.05)
        assertEquals(-0.30, state.selectedPanel.tempCoeffPercent, 0.01)
        assertEquals(43.0, state.selectedPanel.noctC, 0.1)
        assertTrue(state.isPanelPositionLocked)
    }

    @Test
    fun `start stop and delete recording updates saved history and bottom sheet state`() {
        val recordingsDir = java.io.File(app.filesDir, "recordings")
        recordingsDir.deleteRecursively()

        val vm = MainViewModel(app)
        vm.startRecording()
        assertTrue(vm.uiState.value.isRecording)
        assertEquals(1, vm.uiState.value.recordingSampleCount)

        // Verify CSV is already written & flushed to disk before Stop is pressed (crash-safe)
        val inProgressFiles = recordingsDir.listFiles { f -> f.isFile && f.name.endsWith(".csv") }
        assertEquals(1, inProgressFiles?.size ?: 0)
        val inProgressLines = inProgressFiles!![0].readLines()
        assertEquals(2, inProgressLines.size)
        assertEquals(
            "date,time,lux,irradiance,tilt,direction,current,voltage,power,diffuser on/off,calibration gain,panel,latitude,longitude",
            inProgressLines[0]
        )

        val saved = vm.stopRecording()
        assertFalse(vm.uiState.value.isRecording)
        assertEquals(saved?.fileName, vm.uiState.value.recentlySavedRecording?.fileName)
        assertEquals(1, vm.uiState.value.savedRecordings.size)
        assertEquals(1, saved!!.rowCount)

        // Delete removes file, clears history and dismisses bottom sheet
        vm.deleteRecording(saved.fileName)
        assertNull(vm.uiState.value.recentlySavedRecording)
        assertTrue(vm.uiState.value.savedRecordings.isEmpty())
    }
}
