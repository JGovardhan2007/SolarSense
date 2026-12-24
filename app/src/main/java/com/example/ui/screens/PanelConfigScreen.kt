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
import com.example.physics.PanelConfig
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.abs

@Composable
fun PanelConfigScreen(
    viewModel: MainViewModel,
    uiState: SolarUiState,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current

    var customWattsInput by remember(uiState.customPanel.ratedWatts) {
        mutableStateOf(uiState.customPanel.ratedWatts.toInt().toString())
    }

    var isCustomSelected by remember(uiState.selectedPanel.id) {
        mutableStateOf(uiState.selectedPanel.id == "custom")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SolarWhite)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Screen Header
        PanelSetupHeader()

        // 1. Solar Panel Selection (Clean Single-Row Cards, No Subtitle Clutter)
        PanelSelectionCard(
            selectedPanel = uiState.selectedPanel,
            onSelectPreset = { preset ->
                isCustomSelected = false
                viewModel.selectPanelPreset(preset)
            },
            onSelectCustom = {
                isCustomSelected = true
                val w = customWattsInput.toDoubleOrNull() ?: 350.0
                viewModel.updateCustomWatts(w)
            }
        )

        // 2. "Just Enter Watts" (Shown when Custom is selected)
        if (isCustomSelected || uiState.selectedPanel.id == "custom") {
            JustEnterWattsCard(
                wattsInput = customWattsInput,
                onWattsChange = { newWatts ->
                    customWattsInput = newWatts
                    val parsed = newWatts.toDoubleOrNull()
                    if (parsed != null && parsed >= 10.0) {
                        viewModel.updateCustomWatts(parsed)
                    }
                },
                onQuickSelectWatts = { quickWatts ->
                    customWattsInput = quickWatts.toString()
                    viewModel.updateCustomWatts(quickWatts.toDouble())
                    focusManager.clearFocus()
                }
            )
        }

        // 3. One-Tap "Screen Protector Compensation" (Clean Single-Row Options)
        ScreenProtectorCompensationCard(
            currentGain = uiState.calibrationGain,
            onSelectCompensation = { gain ->
                viewModel.setCalibrationGain(gain)
            }
        )

        // 3b. Reference Meter Calibration (gain = reference / app reading)
        ReferenceMeterCalibrationCard(
            currentAppWm2 = uiState.poaIrradiance,
            calibrationGain = uiState.calibrationGain,
            lastReferenceWm2 = uiState.lastReferenceWm2,
            lastErrorPercent = uiState.lastCalibrationErrorPercent,
            onCalibrate = { refWm2 -> viewModel.calibrateWithReference(refWm2) },
            onResetGain = { viewModel.setCalibrationGain(1.0f) }
        )

        // 4. DSP Smoothing Filter (Clean Single-Row Toggle with ? inline info)
        DspSmoothingCard(
            isEnabled = uiState.isDspSmoothingEnabled,
            onToggle = { enabled ->
                viewModel.setDspSmoothingEnabled(enabled)
            }
        )

        // Reset Session Button
        OutlinedButton(
            onClick = { viewModel.resetDailyStats() },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .border(1.dp, SolarCardBorder, RoundedCornerShape(14.dp)),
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
                text = "Select Solar Panel & Screen Calibration",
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

/**
 * Clean Single-Row Panel Preset Cards (No unwanted subtitles or clutter)
 */
@Composable
private fun PanelSelectionCard(
    selectedPanel: PanelConfig,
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
                            .size(20.dp)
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
                            text = "Your phone sensor measures sunlight intensity (W/m²), but electricity generated depends on your panel size. Selecting your panel calculates your real live power (Watts), operating current (Amps), and expected daily yield (kWh).",
                            fontSize = 11.sp,
                            color = SolarOnyx,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // Preset 1: Industrial Commercial (550W)
            PanelOptionRow(
                name = "Industrial Commercial",
                wattageLabel = "550W",
                icon = Icons.Default.Factory,
                isSelected = selectedPanel.id == PanelConfig.PRESET_INDUSTRIAL_550W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_INDUSTRIAL_550W) }
            )

            // Preset 2: Home Rooftop (400W)
            PanelOptionRow(
                name = "Home Rooftop",
                wattageLabel = "400W",
                icon = Icons.Default.Home,
                isSelected = selectedPanel.id == PanelConfig.PRESET_ROOFTOP_400W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_ROOFTOP_400W) }
            )

            // Preset 3: Balcony Station (300W)
            PanelOptionRow(
                name = "Balcony Station",
                wattageLabel = "300W",
                icon = Icons.Default.Apartment,
                isSelected = selectedPanel.id == PanelConfig.PRESET_BALCONY_300W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_BALCONY_300W) }
            )

            // Preset 4: RV & Camping Kit (100W)
            PanelOptionRow(
                name = "RV & Camping Kit",
                wattageLabel = "100W",
                icon = Icons.Default.DirectionsCar,
                isSelected = selectedPanel.id == PanelConfig.PRESET_CAMPING_100W.id,
                onClick = { onSelectPreset(PanelConfig.PRESET_CAMPING_100W) }
            )

            // Preset 5: Custom Panel
            PanelOptionRow(
                name = "Custom Panel",
                wattageLabel = if (selectedPanel.id == "custom") "${selectedPanel.ratedWatts.toInt()}W" else "Custom",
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

/**
 * Clean "Just Enter Watts" Smart Custom Mode
 */
@Composable
private fun JustEnterWattsCard(
    wattsInput: String,
    onWattsChange: (String) -> Unit,
    onQuickSelectWatts: (Int) -> Unit
) {
    val parsedWatts = wattsInput.toDoubleOrNull() ?: 350.0
    val autoVmp = if (parsedWatts <= 50.0) 12.0 else if (parsedWatts <= 180.0) 18.0 else 34.0
    val autoImp = parsedWatts / autoVmp

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, SolarAmber, RoundedCornerShape(18.dp))
            .testTag("just_enter_watts_card"),
        shape = RoundedCornerShape(18.dp),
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
                    text = "CUSTOM PANEL WATTS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarOnyx,
                    letterSpacing = 0.5.sp
                )

                Text(
                    text = String.format(Locale.US, "Auto: %.0fV • %.1fA", autoVmp, autoImp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarSuccessAmber,
                    modifier = Modifier
                        .background(SolarWarmCream, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            OutlinedTextField(
                value = wattsInput,
                onValueChange = { input ->
                    if (input.all { it.isDigit() } && input.length <= 4) {
                        onWattsChange(input)
                    }
                },
                trailingIcon = {
                    Text(
                        text = "Watts",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarAmber,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            // Quick Watt Selection Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(50, 100, 200, 300, 400).forEach { watts ->
                    val isCurrent = wattsInput == watts.toString()
                    AssistChip(
                        onClick = { onQuickSelectWatts(watts) },
                        label = {
                            Text(
                                text = "${watts}W",
                                fontSize = 11.sp,
                                fontWeight = if (isCurrent) FontWeight.Black else FontWeight.Medium
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (isCurrent) SolarAmber else SolarSlate,
                            labelColor = if (isCurrent) SolarOnyx else SolarCharcoal
                        ),
                        border = BorderStroke(1.dp, if (isCurrent) SolarAmber else SolarCardBorder),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(30.dp)
                    )
                }
            }
        }
    }
}

/**
 * Clean Single-Row Screen Protector Compensation (No paragraphs or clutter)
 */
@Composable
private fun ScreenProtectorCompensationCard(
    currentGain: Float,
    onSelectCompensation: (Float) -> Unit
) {
    var showProtectorInfo by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(20.dp))
            .testTag("screen_protector_compensation_card"),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "SCREEN PROTECTOR COMPENSATION",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = SolarCharcoal,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(if (showProtectorInfo) SolarAmber else SolarSlate)
                            .border(1.dp, SolarCardBorder, CircleShape)
                            .clickable { showProtectorInfo = !showProtectorInfo }
                            .testTag("help_protector_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "?",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = if (showProtectorInfo) SolarOnyx else SolarCharcoal
                        )
                    }
                }

                Text(
                    text = String.format(Locale.US, "%.2fx Gain", currentGain),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarAmber
                )
            }

            AnimatedVisibility(visible = showProtectorInfo) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .border(1.dp, SolarAmber.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .testTag("protector_info_box"),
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
                            text = "Tempered glass and privacy screen protectors absorb 6% to 14% of sunlight before reaching your phone's front light sensor. Selecting your screen protector applies an optical gain boost so readings reflect true outdoor brightness.",
                            fontSize = 11.sp,
                            color = SolarOnyx,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            // Option 1: Bare Glass (1.00x)
            ScreenProtectorRow(
                label = "Bare Screen",
                badgeText = "1.00x (Standard)",
                icon = Icons.Default.PhoneAndroid,
                isSelected = abs(currentGain - 1.00f) < 0.02f,
                onClick = { onSelectCompensation(1.00f) }
            )

            // Option 2: Clear Tempered Glass (+8%)
            ScreenProtectorRow(
                label = "Clear Tempered Glass",
                badgeText = "+8% (1.08x)",
                icon = Icons.Default.Shield,
                isSelected = abs(currentGain - 1.08f) < 0.02f,
                onClick = { onSelectCompensation(1.08f) }
            )

            // Option 3: Matte or Privacy Glass (+14%)
            ScreenProtectorRow(
                label = "Matte or Privacy Film",
                badgeText = "+14% (1.14x)",
                icon = Icons.Default.Filter,
                isSelected = abs(currentGain - 1.14f) < 0.02f,
                onClick = { onSelectCompensation(1.14f) }
            )
        }
    }
}

@Composable
private fun ScreenProtectorRow(
    label: String,
    badgeText: String,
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
            .testTag("protector_row_${label.lowercase().replace(" ", "_")}"),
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
            RadioButton(
                selected = isSelected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = SolarAmber),
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) SolarAmber else SolarCharcoal,
                modifier = Modifier.size(18.dp)
            )

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = SolarOnyx,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = badgeText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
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
private fun ReferenceMeterCalibrationCard(
    currentAppWm2: Double,
    calibrationGain: Float,
    lastReferenceWm2: Double?,
    lastErrorPercent: Double?,
    onCalibrate: (Double) -> Boolean,
    onResetGain: () -> Unit
) {
    var refInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current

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

            Text(
                text = "Enter a reference pyranometer/solar meter reading (W/m²) under steady light to compute and save gain = reference ÷ app.",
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
                        if (refVal == null || refVal <= 0.0) {
                            statusMessage = "Enter a valid positive reference reading in W/m²."
                        } else if (onCalibrate(refVal)) {
                            focusManager.clearFocus()
                            statusMessage = "Calibrated & saved against ${refVal.toInt()} W/m²."
                        } else {
                            statusMessage = "Sensor reading too low (< 1 W/m²). Point at light first."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SolarAmber,
                        contentColor = SolarOnyx
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("calibrate_save_button")
                ) {
                    Text("Calibrate & Save", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        onResetGain()
                        statusMessage = "Calibration gain reset to 1.00x."
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SolarCardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SolarCharcoal),
                    modifier = Modifier.height(42.dp)
                ) {
                    Text("Reset 1.00x", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (lastReferenceWm2 != null && lastErrorPercent != null) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Saved Gain: %.2fx • Last Ref: %.0f W/m² (Pre-cal error: %.1f%%)",
                        calibrationGain,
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
                    color = SolarOnyx
                )
            }
        }
    }
}

@Composable
private fun DspSmoothingCard(
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    var showDspInfo by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isEnabled) 1.5.dp else 1.dp,
                color = if (isEnabled) SolarAmber else SolarCardBorder,
                shape = RoundedCornerShape(20.dp)
            )
            .testTag("dsp_smoothing_card"),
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
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(if (isEnabled) SolarAmber else SolarSlate, CircleShape)
                            .border(1.dp, SolarCardBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = if (isEnabled) SolarOnyx else SolarCharcoal,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "DSP Smoothing Filter",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarOnyx
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(if (showDspInfo) SolarAmber else SolarSlate)
                            .border(1.dp, SolarCardBorder, CircleShape)
                            .clickable { showDspInfo = !showDspInfo }
                            .testTag("help_dsp_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "?",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = if (showDspInfo) SolarOnyx else SolarCharcoal
                        )
                    }
                }

                Switch(
                    checked = isEnabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SolarWhite,
                        checkedTrackColor = SolarAmber,
                        uncheckedThumbColor = SolarCharcoal,
                        uncheckedTrackColor = SolarSlate
                    ),
                    modifier = Modifier.testTag("dsp_smoothing_switch")
                )
            }

            AnimatedVisibility(visible = showDspInfo) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, SolarAmber.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .testTag("dsp_info_box"),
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
                            text = "Applies a 3-tap median spike rejector and adaptive low-pass EMA filter to remove sudden light flicker and compass jitter while still reacting quickly to real sunlight changes.",
                            fontSize = 11.sp,
                            color = SolarOnyx,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}
