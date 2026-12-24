package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.example.MainViewModel
import com.example.SolarUiState
import com.example.data.SavedRecording
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    uiState: SolarUiState,
    onNavigateToAlignment: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    var showDiffuserDialog by remember { mutableStateOf(false) }

    if (showDiffuserDialog) {
        PaperDiffuserDialog(
            isCurrentlyActive = uiState.isDiffuserMode,
            onDismiss = { showDiffuserDialog = false },
            onTurnOn = {
                viewModel.setDiffuserMode(true)
                showDiffuserDialog = false
            },
            onTurnOff = {
                viewModel.setDiffuserMode(false)
                showDiffuserDialog = false
            }
        )
    }

    // Bottom popup shown right after tapping Stop Record
    val recentlySaved = uiState.recentlySavedRecording
    if (recentlySaved != null) {
        RecordingSavedBottomSheet(
            recording = recentlySaved,
            onShare = {
                viewModel.shareRecording(context, recentlySaved.fileName)
                viewModel.dismissSavedRecordingSheet()
            },
            onDelete = {
                viewModel.deleteRecording(recentlySaved.fileName)
            },
            onDismiss = {
                viewModel.dismissSavedRecordingSheet()
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SolarWhite)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top App Header (no clutter subtitle)
        DashboardHeader(
            uiState = uiState,
            onOpenDiffuserDialog = { showDiffuserDialog = true }
        )

        // Hardware Sensor Missing Banner
        if (!uiState.hasHardwareLightSensor) {
            HardwareSensorMissingCard()
        }

        // Saturation Warning Banner
        SaturationWarningBanner(
            uiState = uiState,
            onOpenDiffuserDialog = { showDiffuserDialog = true }
        )

        // Live Circular Solar Gauge (0 - 1200 W/m²)
        SolarGaugeCard(
            irradiance = uiState.poaIrradiance
        )

        // 4-Grid PV Electrical Metrics (Power, Current, Voltage, Est. Daily Yield)
        PvElectricalMetricsGrid(uiState = uiState)

        // Full-width Record button placed after the 4 PV output boxes
        RecordingControlCard(
            isRecording = uiState.isRecording,
            sampleCount = uiState.recordingSampleCount,
            elapsedSeconds = uiState.recordingElapsedSeconds,
            onStartRecord = { viewModel.startRecording() },
            onStopRecord = { viewModel.stopRecording() }
        )

        // Single-line Alignment Quick Card
        AlignmentQuickCard(
            uiState = uiState,
            onNavigate = onNavigateToAlignment
        )

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun DashboardHeader(
    uiState: SolarUiState,
    onOpenDiffuserDialog: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (uiState.poaIrradiance > 10.0) SolarAmber else SolarMuted)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "SOLARSENSE",
                color = SolarOnyx,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
        }

        // Paper Diffuser Toggle Button
        FilledTonalButton(
            onClick = onOpenDiffuserDialog,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (uiState.isDiffuserMode) SolarAmber else SolarSlate,
                contentColor = if (uiState.isDiffuserMode) SolarOnyx else SolarCharcoal
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .height(48.dp)
                .border(1.dp, SolarCardBorder, RoundedCornerShape(12.dp))
                .testTag("diffuser_mode_button")
        ) {
            Icon(
                imageVector = Icons.Default.FilterFrames,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (uiState.isDiffuserMode) "Diffuser 5.2x ON" else "Paper Diffuser",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun HardwareSensorMissingCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SolarSlate)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = SolarAmber,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = "No Ambient Light Sensor Detected",
                    color = SolarOnyx,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Run on a physical Android phone to measure live sunlight.",
                    color = SolarCharcoal,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun SaturationWarningBanner(
    uiState: SolarUiState,
    onOpenDiffuserDialog: () -> Unit
) {
    val showWarning = uiState.isNearSaturation && !uiState.isDiffuserMode

    AnimatedVisibility(visible = showWarning) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SolarWarningOrange.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .testTag("saturation_warning_card"),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF7ED))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = "Saturation Warning",
                    tint = SolarWarningOrange,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sensor Approaching Saturation",
                        color = SolarWarningOrange,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Exceeds ~${uiState.maxSensorRange.toInt()} lx. Cover with white paper.",
                        color = SolarCharcoal,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onOpenDiffuserDialog,
                    colors = ButtonDefaults.buttonColors(containerColor = SolarWarningOrange),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Enable 5.2x", color = SolarWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SolarGaugeCard(
    irradiance: Double
) {
    val animatedIrradiance by animateFloatAsState(
        targetValue = irradiance.toFloat(),
        animationSpec = tween(durationMillis = 400),
        label = "irradiance_gauge"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x10000000))
            .border(1.dp, SolarCardBorder, RoundedCornerShape(24.dp))
            .testTag("solar_gauge_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = SolarWhite)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 14.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .background(SolarSlate, RoundedCornerShape(12.dp))
                    .border(1.dp, SolarCardBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.SolarPower,
                    contentDescription = null,
                    tint = SolarAmber,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "POA IRRADIANCE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarOnyx,
                    letterSpacing = 0.5.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .size(230.dp)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 22.dp.toPx()
                    val diameter = size.minDimension - strokeWidth
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val arcSize = Size(diameter, diameter)

                    val startAngle = 135f
                    val sweepMax = 270f

                    drawArc(
                        color = Color(0xFFF3F4F6),
                        startAngle = startAngle,
                        sweepAngle = sweepMax,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )

                    val fraction = (animatedIrradiance / 1200f).coerceIn(0f, 1f)
                    val currentSweep = sweepMax * fraction

                    if (currentSweep > 0.5f) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                0.0f to SolarSunLight,
                                0.35f to SolarElectricGlow,
                                0.70f to SolarGold,
                                1.0f to SolarAmber
                            ),
                            startAngle = startAngle,
                            sweepAngle = currentSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }

                    val radius = diameter / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    for (i in 0..4) {
                        val tickAngle = Math.toRadians((startAngle + (sweepMax * (i / 4f))).toDouble())
                        val innerR = radius - (strokeWidth / 2f) - 6.dp.toPx()
                        val outerR = radius - (strokeWidth / 2f) + 4.dp.toPx()
                        val p1 = Offset(
                            x = center.x + (innerR * cos(tickAngle)).toFloat(),
                            y = center.y + (innerR * sin(tickAngle)).toFloat()
                        )
                        val p2 = Offset(
                            x = center.x + (outerR * cos(tickAngle)).toFloat(),
                            y = center.y + (outerR * sin(tickAngle)).toFloat()
                        )
                        drawLine(
                            color = Color(0xFF9CA3AF),
                            start = p1,
                            end = p2,
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = String.format(Locale.US, "%.0f", animatedIrradiance),
                        fontSize = 46.sp,
                        fontWeight = FontWeight.Black,
                        color = SolarOnyx,
                        lineHeight = 48.sp
                    )
                    Text(
                        text = "W/m²",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarAmber,
                        letterSpacing = 0.5.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    val condition = when {
                        animatedIrradiance >= 950 -> "Peak Direct Sun"
                        animatedIrradiance >= 650 -> "Strong Sunlight"
                        animatedIrradiance >= 350 -> "Moderate / Haze"
                        animatedIrradiance >= 100 -> "Overcast / Shaded"
                        else -> "Low Light"
                    }
                    Text(
                        text = condition,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SolarCharcoal
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingControlCard(
    isRecording: Boolean,
    sampleCount: Int,
    elapsedSeconds: Int,
    onStartRecord: () -> Unit,
    onStopRecord: () -> Unit
) {
    val mins = elapsedSeconds / 60
    val secs = elapsedSeconds % 60
    val timerText = String.format(Locale.US, "%02d:%02d", mins, secs)

    Button(
        onClick = { if (isRecording) onStopRecord() else onStartRecord() },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isRecording) SolarWarningOrange else SolarAmber,
            contentColor = if (isRecording) SolarWhite else SolarOnyx
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("record_toggle_button")
    ) {
        Icon(
            imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (isRecording) "Stop Record  •  $timerText ($sampleCount)" else "Start Recording",
            fontSize = 14.sp,
            fontWeight = FontWeight.Black
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordingSavedBottomSheet(
    recording: SavedRecording,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SolarWhite,
        modifier = Modifier.testTag("recording_saved_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Recording Saved",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                color = SolarOnyx
            )
            val errSuffix = recording.avgErrorPercent?.let {
                String.format(Locale.US, " • Avg err: %.1f%%", it)
            } ?: ""
            Text(
                text = "${recording.displayName} • ${recording.rowCount} rows$errSuffix",
                fontSize = 13.sp,
                color = SolarCharcoal
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onShare,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SolarAmber,
                        contentColor = SolarOnyx
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sheet_share_recording_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onDelete,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SolarWarningOrange.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = SolarWarningOrange),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sheet_delete_recording_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PvElectricalMetricsGrid(uiState: SolarUiState) {
    val metrics = uiState.electricalMetrics

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PV ELECTRICAL OUTPUT",
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                color = SolarOnyx,
                letterSpacing = 0.5.sp
            )
            Text(
                text = uiState.selectedPanel.name,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = SolarAmber
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ElectricalCard(
                title = "Live Power",
                value = String.format(Locale.US, "%.1f", metrics.livePowerW),
                unit = "Watts (W)",
                subtext = String.format(Locale.US, "Rated: %.0fW", uiState.selectedPanel.ratedWatts),
                icon = Icons.Default.Bolt,
                accentColor = SolarAmber,
                modifier = Modifier.weight(1f)
            )

            ElectricalCard(
                title = "Operating Current",
                value = String.format(Locale.US, "%.2f", metrics.impA),
                unit = "Imp (Amps)",
                subtext = String.format(Locale.US, "STC: %.2fA", uiState.selectedPanel.imp),
                icon = Icons.Default.ElectricMeter,
                accentColor = SolarGold,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ElectricalCard(
                title = "Operating Voltage",
                value = String.format(Locale.US, "%.2f", metrics.vmpV),
                unit = "Vmp (Volts)",
                subtext = String.format(Locale.US, "STC: %.1fV", uiState.selectedPanel.vmp),
                icon = Icons.Default.Speed,
                accentColor = SolarOnyx,
                modifier = Modifier.weight(1f)
            )

            val yieldEst = uiState.dailyYieldEstimate
            val yieldSubtext = if (yieldEst.isLiveScaled) {
                String.format(
                    Locale.US,
                    "Clear: %.2f • %.0f%% sky%s",
                    yieldEst.clearSkyKwh,
                    yieldEst.cloudFactor * 100.0,
                    if (uiState.isPanelPositionLocked) " • Locked" else ""
                )
            } else {
                String.format(
                    Locale.US,
                    "Clear baseline%s",
                    if (uiState.isPanelPositionLocked) " • Locked" else " (night)"
                )
            }
            ElectricalCard(
                title = "Est. Daily Yield",
                value = String.format(Locale.US, "%.2f", yieldEst.estimatedKwh),
                unit = if (yieldEst.isLiveScaled) "kWh (Est.)" else "kWh (Clear)",
                subtext = yieldSubtext,
                icon = Icons.Default.EnergySavingsLeaf,
                accentColor = SolarSuccessAmber,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ElectricalCard(
    title: String,
    value: String,
    unit: String,
    subtext: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.border(1.dp, SolarCardBorder, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SolarSlate)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SolarCharcoal
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(SolarWhite, CircleShape)
                        .border(1.dp, SolarCardBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarOnyx,
                    lineHeight = 26.sp
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = unit,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarCharcoal,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtext,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = SolarCharcoal.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun AlignmentQuickCard(
    uiState: SolarUiState,
    onNavigate: () -> Unit
) {
    val isAligned = uiState.sunPosition.isDaylight && uiState.isOptimalAlignment
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onNavigate() }
            .border(1.dp, if (isAligned) SolarAmber else SolarCardBorder, RoundedCornerShape(14.dp))
            .testTag("alignment_shortcut_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isAligned) SolarWarmCream else SolarWhite
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isAligned) Icons.Default.CheckCircle else Icons.Default.Explore,
                    contentDescription = null,
                    tint = if (isAligned) SolarSuccessAmber else SolarOnyx,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isAligned) "Aligned" else "Adjust panel →",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarOnyx
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Open Alignment",
                tint = SolarCharcoal
            )
        }
    }
}

@Composable
fun PaperDiffuserDialog(
    isCurrentlyActive: Boolean,
    onDismiss: () -> Unit,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .border(1.dp, SolarCardBorder, RoundedCornerShape(24.dp))
            .testTag("paper_diffuser_dialog"),
        shape = RoundedCornerShape(24.dp),
        containerColor = SolarWhite,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.FilterFrames,
                    contentDescription = null,
                    tint = SolarAmber,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Paper Diffuser (5.2x)",
                    color = SolarOnyx,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DiffuserShortStep("1", "Place one sheet of white copy paper flat over the front light sensor.")
                DiffuserShortStep("2", "Aim the screen at the sun or match your panel's tilt.")
                DiffuserShortStep("3", "Turn this on in bright sun to prevent sensor clipping (multiplies by 5.2×).")
            }
        },
        confirmButton = {
            Button(
                onClick = if (isCurrentlyActive) onTurnOff else onTurnOn,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isCurrentlyActive) SolarSlate else SolarAmber,
                    contentColor = SolarOnyx
                ),
                border = if (isCurrentlyActive) BorderStroke(1.dp, SolarCardBorder) else null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag(if (isCurrentlyActive) "diffuser_turn_off_button" else "diffuser_turn_on_button")
            ) {
                Text(
                    text = if (isCurrentlyActive) "Turn Off" else "Turn On",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SolarCardBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = SolarCharcoal),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("diffuser_cancel_button")
            ) {
                Text("Cancel", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    )
}

@Composable
private fun DiffuserShortStep(number: String, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SolarSlate, RoundedCornerShape(12.dp))
            .border(1.dp, SolarCardBorder, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(SolarAmber, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(text = number, color = SolarOnyx, fontSize = 12.sp, fontWeight = FontWeight.Black)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(text = text, fontSize = 13.sp, color = SolarOnyx, lineHeight = 18.sp)
    }
}
