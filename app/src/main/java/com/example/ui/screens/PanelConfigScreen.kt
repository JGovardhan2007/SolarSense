package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MainViewModel
import com.example.SolarUiState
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SolarWhite)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        PanelSetupHeader()

        // 1. Solar Panel Selection
        PanelSelectionCard(
            selectedPanel = uiState.selectedPanel,
            customPanel = uiState.customPanel,
            onSelectPreset = { preset ->
                viewModel.selectPanelPreset(preset)
            },
            onSelectCustom = {
                viewModel.selectPanelPreset(uiState.customPanel)
            }
        )

        // 2. Custom Panel Nameplate Specs (from real module datasheet/label)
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

        // 3. Reference Meter Calibration (separate saved gain for Bare vs Diffuser)
        ReferenceMeterCalibrationCard(
            isDiffuserMode = uiState.isDiffuserMode,
            isNearSaturation = uiState.isNearSaturation,
            currentAppWm2 = uiState.poaIrradiance,
            activeGain = uiState.calibrationGain,
            bareGain = uiState.bareCalibrationGain,
            diffuserGain = uiState.diffuserCalibrationGain,
            lastReferenceWm2 = uiState.lastReferenceWm2,
            lastErrorPercent = uiState.lastCalibrationErrorPercent,
            onCalibrate = { refWm2 -> viewModel.calibrateWithReference(refWm2) },
            onResetActiveMode = { viewModel.resetActiveCalibration() }
        )

        // Reset Session Button
        OutlinedButton(
            onClick = { viewModel.resetDailyStats() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .border(1.dp, SolarCardBorder, RoundedCornerShape(14.dp))
                .testTag("reset_session_stats_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = SolarCharcoal)
        ) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Reset Session Stats (Peak & Wh)",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun PanelSetupHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "PANEL SETUP",
                color = SolarOnyx,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
            Text(
                text = "Panel Specs & Reference Meter Calibration",
                color = SolarCharcoal,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(SolarSlate, CircleShape)
                .border(1.dp, SolarCardBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Tune,
                contentDescription = null,
                tint = SolarAmber,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun PanelSelectionCard(
    selectedPanel: PanelConfig,
    customPanel: PanelConfig,
    onSelectPreset: (PanelConfig) -> Unit,
    onSelectCustom: () -> Unit
) {
    var showPanelInfo by remember { mutableStateOf(false) }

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "CHOOSE SOLAR PANEL",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = SolarCharcoal,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (showPanelInfo) SolarAmber else SolarSlate)
                            .border(1.dp, SolarCardBorder, CircleShape)
                            .clickable { showPanelInfo = !showPanelInfo }
                            .testTag("help_panel_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "?",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = if (showPanelInfo) SolarOnyx else SolarCharcoal
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showPanelInfo) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .border(1.dp, SolarAmber.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .testTag("panel_info_box"),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = SolarWarmCream)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = SolarAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Your phone measures sunlight intensity (W/m²), while electrical output depends on your panel's rated specs. Pick a preset or enter values directly from your module's back label.",
                            fontSize = 11.sp,
                            color = SolarOnyx,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            PanelOptionRow(
                name = "Industrial Commercial",
                wattageLabel = "550W",
                icon = Icons.Default.Factory,
                isSelected = selectedPanel.id == PanelConfig.PRESET_INDUSTRIAL_550W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_INDUSTRIAL_550W) }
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
                name = "RV & Camping Kit",
                wattageLabel = "100W",
                icon = Icons.Default.DirectionsCar,
                isSelected = selectedPanel.id == PanelConfig.PRESET_CAMPING_100W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_CAMPING_100W) }
            )

            PanelOptionRow(
                name = "Custom Panel",
                wattageLabel = "${customPanel.ratedWatts.toInt()}W Label",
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
                .padding(horizontal = 14.dp, vertical = 12.dp),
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

            Text(
                text = "Enter rated nameplate values directly from your solar panel's datasheet or rear label.",
                fontSize = 11.sp,
                color = SolarCharcoal,
                lineHeight = 15.sp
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
                        statusMessage = "Fill in valid numbers for all five nameplate fields."
                    } else if (onSaveSpecs(w, v, i, tc, noct)) {
                        focusManager.clearFocus()
                        isError = false
                        statusMessage = "Custom panel specs saved."
                    } else {
                        isError = true
                        statusMessage = "Check ranges: Pmax/Vmp/Imp > 0, Temp Coeff -1.5..0.0, NOCT 20..75°C."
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
    bareGain: Float,
    diffuserGain: Float,
    lastReferenceWm2: Double?,
    lastErrorPercent: Double?,
    onCalibrate: (Double) -> CalibrationResult,
    onResetActiveMode: () -> Unit
) {
    var refInput by remember { mutableStateOf("") }
    var statusMessage by remember(isDiffuserMode) { mutableStateOf<String?>(null) }
    var isError by remember(isDiffuserMode) { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val modeName = if (isDiffuserMode) "Paper Diffuser (5.2x)" else "Bare Sensor"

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
                    text = "REFERENCE METER CALIBRATION",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarCharcoal,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = String.format(Locale.US, "App: %.1f W/m²", currentAppWm2),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarOnyx,
                    modifier = Modifier
                        .background(SolarSlate, RoundedCornerShape(6.dp))
                        .border(1.dp, SolarCardBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }

            // Active mode pill showing separate calibration slots
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SolarWarmCream, RoundedCornerShape(10.dp))
                    .border(1.dp, SolarAmber.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Editing: $modeName",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarOnyx
                )
                Text(
                    text = String.format(Locale.US, "Bare: %.2fx • Diff: %.2fx", bareGain, diffuserGain),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarSuccessAmber
                )
            }

            if (isNearSaturation) {
                Text(
                    text = "Sensor is saturated right now — calibration is paused until readings drop below clipping.",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SolarWarningOrange
                )
            }

            Text(
                text = "Bare sensor and diffuser store separate gains (0.20x–5.00x). Screen protector loss is included automatically when you calibrate against a solar meter.",
                fontSize = 11.sp,
                color = SolarCharcoal,
                lineHeight = 15.sp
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
                            statusMessage = "Enter a valid positive reference reading in W/m²."
                        } else {
                            when (val result = onCalibrate(refVal)) {
                                is CalibrationResult.Success -> {
                                    focusManager.clearFocus()
                                    isError = false
                                    statusMessage = String.format(
                                        Locale.US,
                                        "Saved %.2fx for %s (ref %.0f W/m²).",
                                        result.gain,
                                        modeName,
                                        result.referenceWm2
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
                        statusMessage = "$modeName calibration reset to 1.00x."
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SolarCardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SolarCharcoal),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("reset_calibration_button")
                ) {
                    Text("Reset Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (lastReferenceWm2 != null && lastErrorPercent != null) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Active Gain: %.2fx • Last Ref: %.0f W/m² (Pre-cal error: %.1f%%)",
                        activeGain,
                        lastReferenceWm2,
                        lastErrorPercent
                    ),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SolarSuccessAmber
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
