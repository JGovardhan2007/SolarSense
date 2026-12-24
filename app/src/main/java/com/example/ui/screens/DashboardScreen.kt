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
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MainViewModel
import com.example.SolarUiState
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    uiState: SolarUiState,
    onNavigateToAlignment: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SolarWhite)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top App Header
        DashboardHeader(
            uiState = uiState,
            onOpenDiffuserDialog = { showDiffuserDialog = true }
        )

        // Hardware Sensor Missing Banner (if running on hardware without light sensor)
        if (!uiState.hasHardwareLightSensor) {
            HardwareSensorMissingCard()
        }

        // Diffuser / Saturation Warning Banner
        SaturationWarningBanner(
            uiState = uiState,
            onOpenDiffuserDialog = { showDiffuserDialog = true }
        )

        // Live Circular Solar Gauge (0 - 1200 W/m²)
        SolarGaugeCard(
            irradiance = uiState.poaIrradiance,
            peakIrradiance = uiState.peakIrradianceObserved,
            effectiveLux = uiState.effectiveLux,
            isDiffuser = uiState.isDiffuserMode,
            onOpenDiffuserDialog = { showDiffuserDialog = true }
        )

        // 4-Grid PV Electrical Metrics (Power, Current, Voltage, Projected Yield)
        PvElectricalMetricsGrid(uiState = uiState)

        // Alignment Quick Glance & Navigation Banner
        AlignmentQuickCard(
            uiState = uiState,
            onNavigate = onNavigateToAlignment
        )

        // Selected Panel Summary Chip
        PanelSummaryBar(uiState = uiState)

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
        Column {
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
            Text(
                text = "Real Hardware Solar Meter & PV Predictor",
                color = SolarCharcoal,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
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
                .height(36.dp)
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
                text = if (uiState.isDiffuserMode) "Paper Diffuser: 5.2x ON" else "Paper Diffuser",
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
                    text = "This device does not have a physical ambient light sensor. Install on a physical Android phone to measure live sunlight.",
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
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(SolarWarningOrange.copy(alpha = 0.15f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = "Saturation Warning",
                        tint = SolarWarningOrange,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sensor Approaching Saturation",
                        color = SolarWarningOrange,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Light exceeds ~${uiState.maxSensorRange.toInt()} lx. Cover sensor with white paper and tap Diffuser 5.2x.",
                        color = SolarCharcoal,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onOpenDiffuserDialog,
                    colors = ButtonDefaults.buttonColors(containerColor = SolarWarningOrange),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("Enable 5.2x", color = SolarWhite, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SolarGaugeCard(
    irradiance: Double,
    peakIrradiance: Double,
    effectiveLux: Double,
    isDiffuser: Boolean,
    onOpenDiffuserDialog: () -> Unit = {}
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
                .padding(top = 18.dp, bottom = 16.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Mode Header Badge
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
                    text = "PLANE OF ARRAY (POA) IRRADIANCE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarOnyx,
                    letterSpacing = 0.5.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Canvas Gauge Dial
            Box(
                modifier = Modifier
                    .size(240.dp)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 24.dp.toPx()
                    val diameter = size.minDimension - strokeWidth
                    val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                    val arcSize = Size(diameter, diameter)

                    val startAngle = 135f
                    val sweepMax = 270f

                    // Background Track
                    drawArc(
                        color = Color(0xFFF3F4F6),
                        startAngle = startAngle,
                        sweepAngle = sweepMax,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )

                    // Progress Fill (0 - 1200 W/m²)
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

                    // Tick Marks (0, 300, 600, 900, 1200)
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

                // Center Numerical Callout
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

            // Bottom Sub-metrics (Peak, Calibrated Lux, Diffuser Status)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                MetricMiniItem(
                    label = "Peak Today",
                    value = String.format(Locale.US, "%.0f W/m²", peakIrradiance),
                    icon = Icons.Default.NorthEast
                )
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .width(1.dp)
                        .background(Color(0xFFE5E7EB))
                )
                MetricMiniItem(
                    label = "Calibrated Lux",
                    value = String.format(Locale.US, "%,.0f lx", effectiveLux),
                    icon = Icons.Default.Lightbulb
                )
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .width(1.dp)
                        .background(Color(0xFFE5E7EB))
                )
                MetricMiniItem(
                    label = "Diffuser",
                    value = if (isDiffuser) "5.2x Active" else "Standard 1x",
                    icon = Icons.Default.Shield,
                    onClick = onOpenDiffuserDialog
                )
            }
        }
    }
}

@Composable
private fun MetricMiniItem(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: (() -> Unit)? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) {
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { onClick() }
                .padding(horizontal = 6.dp, vertical = 2.dp)
        } else {
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SolarCharcoal,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = SolarCharcoal
            )
        }
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = SolarOnyx
        )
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

        // 2x2 Grid of High-Impact Cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Live Power (W)
            ElectricalCard(
                title = "Live Power",
                value = String.format(Locale.US, "%.1f", metrics.livePowerW),
                unit = "Watts (W)",
                subtext = String.format(Locale.US, "Rated: %.0fW", uiState.selectedPanel.ratedWatts),
                icon = Icons.Default.Bolt,
                accentColor = SolarAmber,
                modifier = Modifier.weight(1f)
            )

            // Operating Current (A)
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
            // Operating Voltage (V)
            ElectricalCard(
                title = "Operating Voltage",
                value = String.format(Locale.US, "%.2f", metrics.vmpV),
                unit = "Vmp (Volts)",
                subtext = String.format(Locale.US, "STC: %.1fV", uiState.selectedPanel.vmp),
                icon = Icons.Default.Speed,
                accentColor = SolarOnyx,
                modifier = Modifier.weight(1f)
            )

            // Live-Scaled Daily Yield Estimate (kWh)
            val yieldEst = uiState.dailyYieldEstimate
            val yieldSubtext = if (yieldEst.isLiveScaled) {
                String.format(
                    Locale.US,
                    "Clear: %.2f • %.0f%% sky%s",
                    yieldEst.clearSkyKwh,
                    yieldEst.cloudFactor * 100.0,
                    if (uiState.isPanelPositionLocked) " 🔒" else ""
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
        modifier = modifier
            .border(1.dp, SolarCardBorder, RoundedCornerShape(18.dp)),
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
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onNavigate() }
            .border(1.dp, if (uiState.isOptimalAlignment) SolarAmber else SolarCardBorder, RoundedCornerShape(18.dp))
            .testTag("alignment_shortcut_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (uiState.isOptimalAlignment) SolarWarmCream else SolarWhite
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(if (uiState.isOptimalAlignment) SolarAmber else SolarSlate, CircleShape)
                    .border(1.dp, SolarCardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Explore,
                    contentDescription = null,
                    tint = if (uiState.isOptimalAlignment) SolarWhite else SolarOnyx,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Panel Alignment Tool",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarOnyx
                    )
                    if (uiState.isOptimalAlignment) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "OPTIMAL LOCK",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = SolarSuccessAmber,
                            modifier = Modifier
                                .background(SolarWhite, RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
                val latDir = if (uiState.latitudeDeg >= 0) "N" else "S"
                Text(
                    text = when {
                        uiState.isLocationAcquired -> String.format(
                            Locale.US,
                            "Tilt: %.0f° (Opt: %.0f°) • Azimuth: %.0f° (Sun: %.0f°)",
                            uiState.currentTiltDeg,
                            uiState.optimalTiltDeg,
                            uiState.currentAzimuthDeg,
                            uiState.optimalAzimuthDeg
                        )
                        uiState.isManualLatitude -> String.format(
                            Locale.US,
                            "Tilt: %.0f° (Opt: %.0f°) • Manual Lat: %.1f° %s",
                            uiState.currentTiltDeg,
                            uiState.optimalTiltDeg,
                            abs(uiState.latitudeDeg),
                            latDir
                        )
                        else -> String.format(
                            Locale.US,
                            "Tilt: %.0f° (Opt: %.0f°) • Default Lat: %.0f° %s (No GPS)",
                            uiState.currentTiltDeg,
                            uiState.optimalTiltDeg,
                            abs(uiState.latitudeDeg),
                            latDir
                        )
                    },
                    fontSize = 11.sp,
                    color = SolarCharcoal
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
private fun PanelSummaryBar(uiState: SolarUiState) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = SolarSlate)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "ACTIVE PV ARRAY",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarCharcoal,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = "${uiState.selectedPanel.name} (${uiState.selectedPanel.ratedWatts.toInt()}W)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarOnyx
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "Session: %.1f Wh", uiState.accumulatedWattHours),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarCharcoal,
                    modifier = Modifier
                        .background(SolarWhite, RoundedCornerShape(6.dp))
                        .border(1.dp, SolarCardBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
                Text(
                    text = String.format(Locale.US, "Eff: %.1f%%", uiState.electricalMetrics.efficiencyPercent),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarAmber,
                    modifier = Modifier
                        .background(SolarWarmCream, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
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
            .fillMaxWidth(0.94f)
            .padding(vertical = 16.dp)
            .border(1.dp, SolarCardBorder, RoundedCornerShape(24.dp))
            .testTag("paper_diffuser_dialog"),
        shape = RoundedCornerShape(24.dp),
        containerColor = SolarWhite,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(SolarWarmCream, CircleShape)
                        .border(1.dp, SolarAmber.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterFrames,
                        contentDescription = null,
                        tint = SolarAmber,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Paper Diffuser Mode",
                        color = SolarOnyx,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = if (isCurrentlyActive) "5.2x Active • Tap to disable" else "5.2x Optical Range Extender",
                        color = SolarCharcoal,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        text = {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Point 1: What is this paper diffuser?
                DiffuserPointCard(
                    pointNumber = "1",
                    title = "What is a Paper Diffuser?",
                    body = "Smartphone ambient light sensors are engineered for indoor lighting (0 to 10,000 lux) and physically max out or 'clip' around 30,000 to 40,000 lux. Direct sunlight easily reaches 100,000+ lux (over 1,000 W/m²).\n\nWithout a diffuser, direct sunlight completely blinds the bare sensor, causing the app to freeze at a false low reading. Placing paper over the sensor works like 'sunglasses' to attenuate the light into the sensor's safe measurement zone.",
                    badge = "Concept"
                )

                // Point 2: What to do and how?
                DiffuserPointCard(
                    pointNumber = "2",
                    title = "What to Do & How?",
                    body = "1. Get a single sheet of standard white copy/printer paper (standard 80 gsm).\n2. Locate your phone's ambient light sensor on the top front screen bezel (usually beside the front camera or speaker).\n3. Lay the single layer of paper flat over the sensor.\n4. Point your phone screen directly at the sun or at the exact tilt angle of your solar panels.",
                    badge = "Action"
                )

                // Point 3: How the app calculates (multiply with 5.2 & why)
                DiffuserPointCard(
                    pointNumber = "3",
                    title = "How the App Calculates (5.2x Multiplier & Why)",
                    body = "• Optical Reduction: Standard 80 gsm white paper reflects and scatters ~80.8% of incoming sunlight, allowing only ~19.2% (1 / 5.2) of light through to the photodiode.\n\n• Safe Measurement: When 100,000 lux sunlight hits the paper, the sensor under it reads ~19,200 lux (100,000 ÷ 5.2). This comfortably fits below the sensor's 30,000-40,000 lux limit with zero clipping!\n\n• True Sunlight Math: The app multiplies the sensor reading by 5.2x to reverse the reduction (19,200 lux × 5.2 = 100,000 lux), then divides by 116.0 to calculate true Plane of Array Irradiance (~862 W/m²).",
                    badge = "Math & Physics"
                )
            }
        },
        confirmButton = {
            if (isCurrentlyActive) {
                Button(
                    onClick = onTurnOff,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SolarSlate,
                        contentColor = SolarOnyx
                    ),
                    border = BorderStroke(1.dp, SolarCardBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .testTag("diffuser_turn_off_button")
                        .height(44.dp)
                ) {
                    Text(
                        text = "Turn Off",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            } else {
                Button(
                    onClick = onTurnOn,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SolarAmber,
                        contentColor = SolarOnyx
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .testTag("diffuser_turn_on_button")
                        .height(44.dp)
                ) {
                    Text(
                        text = "Turn On",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SolarCardBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = SolarCharcoal
                ),
                modifier = Modifier
                    .testTag("diffuser_cancel_button")
                    .height(44.dp)
            ) {
                Text(
                    text = "Cancel",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    )
}

@Composable
private fun DiffuserPointCard(
    pointNumber: String,
    title: String,
    body: String,
    badge: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SolarSlate)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .background(SolarAmber, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = pointNumber,
                            color = SolarOnyx,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarOnyx
                    )
                }
                Text(
                    text = badge,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarCharcoal,
                    modifier = Modifier
                        .background(SolarWhite, RoundedCornerShape(6.dp))
                        .border(1.dp, SolarCardBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = body,
                fontSize = 12.sp,
                color = SolarCharcoal,
                lineHeight = 17.sp
            )
        }
    }
}

