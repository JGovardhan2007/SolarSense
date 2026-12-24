package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MainViewModel
import com.example.SolarUiState
import com.example.data.SavedRecording
import com.example.physics.CalibrationResult
import com.example.physics.PanelConfig
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun PanelConfigScreen(
    viewModel: MainViewModel,
    uiState: SolarUiState,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SolarWhite)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header (no clutter subtitle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PANEL SETUP",
                color = SolarOnyx,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
        }

        // 1. Solar Panel Selection (400W, 300W, Custom)
        PanelSelectionCard(
            selectedPanel = uiState.selectedPanel,
            customPanel = uiState.customPanel,
            onSelectPreset = { preset -> viewModel.selectPanelPreset(preset) },
            onSelectCustom = { viewModel.selectPanelPreset(uiState.customPanel) }
        )

        // 2. Custom Panel Nameplate Specs
        if (uiState.selectedPanel.id == "custom") {
            CustomPanelSpecsCard(
                customPanel = uiState.customPanel,
                onSaveSpecs = { watts, vmp, imp, tempCoeff, noct ->
                    viewModel.updateCustomPanel(
                        watts = watts,
                        vmp = vmp,
                        imp = imp,
                        tempCoeffPercent = tempCoeff,
                        noctC = noct
                    )
                }
            )
        }

        // 3. Reference Meter Calibration (current mode's gain only)
        ReferenceMeterCalibrationCard(
            isDiffuserMode = uiState.isDiffuserMode,
            isNearSaturation = uiState.isNearSaturation,
            currentAppWm2 = uiState.poaIrradiance,
            activeGain = uiState.calibrationGain,
            lastReferenceWm2 = uiState.lastReferenceWm2,
            lastErrorPercent = uiState.lastCalibrationErrorPercent,
            onCalibrate = { refWm2 -> viewModel.calibrateWithReference(refWm2) },
            onResetActiveMode = { viewModel.resetActiveCalibration() }
        )

        // 4. Saved Recordings History (list with Share & Delete)
        SavedRecordingsCard(
            recordings = uiState.savedRecordings,
            onShare = { fileName -> viewModel.shareRecording(context, fileName) },
            onDelete = { fileName -> viewModel.deleteRecording(fileName) }
        )

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun PanelSelectionCard(
    selectedPanel: PanelConfig,
    customPanel: PanelConfig,
    onSelectPreset: (PanelConfig) -> Unit,
    onSelectCustom: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(20.dp)),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SolarWhite)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "CHOOSE SOLAR PANEL",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = SolarCharcoal,
                letterSpacing = 0.5.sp
            )

            PanelOptionRow(
                name = "Home Rooftop",
                wattageLabel = "400W",
                icon = Icons.Default.Home,
                isSelected = selectedPanel.id == PanelConfig.PRESET_ROOFTOP_400W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_ROOFTOP_400W) }
            )

            PanelOptionRow(
                name = "Balcony Station",
                wattageLabel = "300W",
                icon = Icons.Default.Apartment,
                isSelected = selectedPanel.id == PanelConfig.PRESET_BALCONY_300W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_BALCONY_300W) }
            )

            PanelOptionRow(
                name = "Custom Panel",
                wattageLabel = "${customPanel.ratedWatts.toInt()}W",
                icon = Icons.Default.Tune,
                isSelected = selectedPanel.id == "custom",
                onClick = onSelectCustom
            )
        }
    }
}

@Composable
private fun PanelOptionRow(
    name: String,
    wattageLabel: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) SolarAmber else SolarCardBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .testTag("panel_row_${name.lowercase().replace(" ", "_")}"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) SolarWarmCream else SolarSlate
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(if (isSelected) SolarAmber else SolarWhite, CircleShape)
                    .border(1.dp, SolarCardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) SolarOnyx else SolarCharcoal,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Text(
                text = name,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = SolarOnyx,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = wattageLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                color = if (isSelected) SolarSuccessAmber else SolarCharcoal,
                modifier = Modifier
                    .background(SolarWhite, RoundedCornerShape(6.dp))
                    .border(1.dp, SolarCardBorder, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun CustomPanelSpecsCard(
    customPanel: PanelConfig,
    onSaveSpecs: (watts: Double, vmp: Double, imp: Double, tempCoeff: Double, noct: Double) -> Boolean
) {
    val focusManager = LocalFocusManager.current
    var wattsInput by remember(customPanel.ratedWatts) {
        mutableStateOf(String.format(Locale.US, "%.0f", customPanel.ratedWatts))
    }
    var vmpInput by remember(customPanel.vmp) {
        mutableStateOf(String.format(Locale.US, "%.1f", customPanel.vmp))
    }
    var impInput by remember(customPanel.imp) {
        mutableStateOf(String.format(Locale.US, "%.2f", customPanel.imp))
    }
    var tempCoeffInput by remember(customPanel.tempCoeffPercent) {
        mutableStateOf(String.format(Locale.US, "%.2f", customPanel.tempCoeffPercent))
    }
    var noctInput by remember(customPanel.noctC) {
        mutableStateOf(String.format(Locale.US, "%.0f", customPanel.noctC))
    }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, SolarAmber, RoundedCornerShape(18.dp))
            .testTag("custom_panel_specs_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SolarWhite)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "CUSTOM PANEL LABEL SPECS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = SolarOnyx,
                letterSpacing = 0.5.sp
            )

            OutlinedTextField(
                value = wattsInput,
                onValueChange = { if (it.all { c -> c.isDigit() || c == '.' } && it.count { c -> c == '.' } <= 1) wattsInput = it },
                label = { Text("Rated Power (Pmax W)", fontSize = 11.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_watts_input"),
                shape = RoundedCornerShape(12.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = vmpInput,
                    onValueChange = { if (it.all { c -> c.isDigit() || c == '.' } && it.count { c -> c == '.' } <= 1) vmpInput = it },
                    label = { Text("Vmp (V)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("custom_vmp_input"),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = impInput,
                    onValueChange = { if (it.all { c -> c.isDigit() || c == '.' } && it.count { c -> c == '.' } <= 1) impInput = it },
                    label = { Text("Imp (A)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("custom_imp_input"),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = tempCoeffInput,
                    onValueChange = { if (it.all { c -> c.isDigit() || c == '.' || c == '-' } && it.count { c -> c == '.' } <= 1) tempCoeffInput = it },
                    label = { Text("Temp Coeff (%/°C)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("custom_temp_coeff_input"),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = noctInput,
                    onValueChange = { if (it.all { c -> c.isDigit() || c == '.' } && it.count { c -> c == '.' } <= 1) noctInput = it },
                    label = { Text("NOCT (°C)", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("custom_noct_input"),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            Button(
                onClick = {
                    val w = wattsInput.toDoubleOrNull()
                    val v = vmpInput.toDoubleOrNull()
                    val i = impInput.toDoubleOrNull()
                    val tc = tempCoeffInput.toDoubleOrNull()
                    val noct = noctInput.toDoubleOrNull()
                    if (w == null || v == null || i == null || tc == null || noct == null) {
                        isError = true
                        statusMessage = "Enter valid numbers for all five fields."
                    } else if (onSaveSpecs(w, v, i, tc, noct)) {
                        focusManager.clearFocus()
                        isError = false
                        statusMessage = "Custom panel specs saved."
                    } else {
                        isError = true
                        statusMessage = "Check ranges: Pmax/Vmp/Imp > 0, Coeff -1.5..0, NOCT 20..75°C."
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SolarAmber,
                    contentColor = SolarOnyx
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_custom_panel_button")
            ) {
                Text("Save Panel Specs", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isError) SolarWarningOrange else SolarSuccessAmber
                )
            }
        }
    }
}

@Composable
private fun ReferenceMeterCalibrationCard(
    isDiffuserMode: Boolean,
    isNearSaturation: Boolean,
    currentAppWm2: Double,
    activeGain: Float,
    lastReferenceWm2: Double?,
    lastErrorPercent: Double?,
    onCalibrate: (Double) -> CalibrationResult,
    onResetActiveMode: () -> Unit
) {
    var refInput by remember { mutableStateOf("") }
    var statusMessage by remember(isDiffuserMode) { mutableStateOf<String?>(null) }
    var isError by remember(isDiffuserMode) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val modeName = if (isDiffuserMode) "Diffuser" else "Bare Sensor"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(20.dp))
            .testTag("reference_meter_calibration_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SolarWhite)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "METER CALIBRATION",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarCharcoal,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = String.format(Locale.US, "$modeName: %.2fx", activeGain),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarSuccessAmber,
                    modifier = Modifier
                        .background(SolarWarmCream, RoundedCornerShape(6.dp))
                        .border(1.dp, SolarAmber.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            if (isNearSaturation) {
                Text(
                    text = "Sensor is saturated — calibration paused.",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SolarWarningOrange
                )
            }

            Text(
                text = String.format(Locale.US, "Enter your meter reading to calibrate (App: %.0f W/m²)", currentAppWm2),
                fontSize = 12.sp,
                color = SolarCharcoal
            )

            OutlinedTextField(
                value = refInput,
                onValueChange = { input ->
                    if (input.all { it.isDigit() || it == '.' } && input.count { it == '.' } <= 1) {
                        refInput = input
                    }
                },
                placeholder = { Text("e.g. 850", fontSize = 13.sp) },
                trailingIcon = {
                    Text(
                        text = "W/m²",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarAmber,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done
                ),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reference_meter_input"),
                shape = RoundedCornerShape(12.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val refVal = refInput.toDoubleOrNull()
                        if (refVal == null) {
                            isError = true
                            statusMessage = "Enter a valid positive reading in W/m²."
                        } else {
                            when (val result = onCalibrate(refVal)) {
                                is CalibrationResult.Success -> {
                                    focusManager.clearFocus()
                                    isError = false
                                    statusMessage = String.format(
                                        Locale.US,
                                        "Saved %.2fx for %s.",
                                        result.gain,
                                        modeName
                                    )
                                }
                                is CalibrationResult.Error -> {
                                    isError = true
                                    statusMessage = result.message
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SolarAmber,
                        contentColor = SolarOnyx
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("calibrate_save_button")
                ) {
                    Text("Calibrate & Save", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        onResetActiveMode()
                        isError = false
                        statusMessage = "$modeName reset to 1.00x."
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SolarCardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SolarCharcoal),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("reset_calibration_button")
                ) {
                    Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (lastReferenceWm2 != null && lastErrorPercent != null) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Last ref: %.0f W/m² • Pre-cal error: %.1f%%",
                        lastReferenceWm2,
                        lastErrorPercent
                    ),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = SolarCharcoal
                )
            }

            statusMessage?.let { msg ->
                Text(
                    text = msg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isError) SolarWarningOrange else SolarOnyx
                )
            }
        }
    }
}

@Composable
private fun SavedRecordingsCard(
    recordings: List<SavedRecording>,
    onShare: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(20.dp))
            .testTag("saved_recordings_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SolarWhite)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "SAVED RECORDINGS (${recordings.size})",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = SolarCharcoal,
                letterSpacing = 0.5.sp
            )

            if (recordings.isEmpty()) {
                Text(
                    text = "No recordings yet. Tap Start Record on the Dashboard.",
                    fontSize = 12.sp,
                    color = SolarCharcoal
                )
            } else {
                recordings.forEach { rec ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SolarSlate, RoundedCornerShape(12.dp))
                            .border(1.dp, SolarCardBorder, RoundedCornerShape(12.dp))
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                            .testTag("recording_item_${rec.fileName}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rec.displayName,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = SolarOnyx
                            )
                            val errText = rec.avgErrorPercent?.let {
                                String.format(Locale.US, " • Err %.1f%%", it)
                            } ?: ""
                            Text(
                                text = "${rec.rowCount} rows$errText",
                                fontSize = 11.sp,
                                color = SolarCharcoal
                            )
                        }

                        IconButton(
                            onClick = { onShare(rec.fileName) },
                            modifier = Modifier.testTag("share_recording_${rec.fileName}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = "Share ${rec.displayName} CSV",
                                tint = SolarOnyx,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { onDelete(rec.fileName) },
                            modifier = Modifier.testTag("delete_recording_${rec.fileName}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete ${rec.displayName}",
                                tint = SolarWarningOrange,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
