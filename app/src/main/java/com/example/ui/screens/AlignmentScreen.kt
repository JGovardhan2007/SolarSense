package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MainViewModel
import com.example.SolarUiState
import com.example.ui.theme.*
import java.util.Locale
import kotlin.math.*

@Composable
fun AlignmentScreen(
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
        // Header
        AlignmentHeader(uiState = uiState)

        // Missing Orientation Sensor Warning (if tested on desktop or device without rotation vector)
        if (!uiState.hasHardwareOrientationSensor) {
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
                    Text(
                        text = "Rotation Vector sensor not detected. Run on a physical phone to use live hardware orientation leveling.",
                        fontSize = 12.sp,
                        color = SolarCharcoal
                    )
                }
            }
        }

        // Low Compass Accuracy Warning
        if (uiState.hasHardwareOrientationSensor && uiState.isCompassLowAccuracy) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SolarWarningOrange.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .testTag("compass_accuracy_warning"),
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
                        contentDescription = "Low Compass Accuracy",
                        tint = SolarWarningOrange,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Compass accuracy is low. Move your phone in a figure-8 motion away from metal or magnets to calibrate.",
                        fontSize = 12.sp,
                        color = SolarOnyx
                    )
                }
            }
        }

        // Live Maximum Current Capture Indicator Card
        CurrentMaximizerCard(uiState = uiState)

        // Lock Panel Position Card (anchors Daily Yield to mounted panel angle)
        PanelPositionLockCard(
            uiState = uiState,
            onLock = { viewModel.lockPanelPosition() },
            onUnlock = { viewModel.unlockPanelPosition() }
        )

        // Automatic Location Status (GPS or Manual Latitude)
        AutoLocationStatusCard(
            uiState = uiState,
            onSetLatitude = { viewModel.setLatitude(it) }
        )

        // Interactive Crosshair Bubble Level Card (Guides to Sun for Maximum Current)
        BubbleLevelCard(uiState = uiState)

        // Real-Time Directional Guidance (Tilt UP/DOWN, Turn RIGHT/LEFT)
        AlignmentGuidanceCard(uiState = uiState)

        // Dual Coordinate Telemetry (Device vs Solar Coordinates)
        CoordinatesComparisonGrid(uiState = uiState)

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun AlignmentHeader(uiState: SolarUiState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "SOLAR ALIGNMENT",
                color = SolarOnyx,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
            Text(
                text = "Tilt & Orient for Maximum Current Output",
                color = SolarCharcoal,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Box(
            modifier = Modifier
                .background(
                    when {
                        !uiState.sunPosition.isDaylight -> SolarSlate
                        uiState.isOptimalAlignment -> SolarAmber
                        else -> SolarSlate
                    },
                    RoundedCornerShape(12.dp)
                )
                .border(1.dp, SolarCardBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = when {
                    !uiState.sunPosition.isDaylight -> "SUNSET / NIGHT"
                    uiState.isOptimalAlignment -> "MAX CURRENT LOCK"
                    else -> "ADJUSTING"
                },
                fontSize = 10.sp,
                fontWeight = FontWeight.Black,
                color = if (uiState.sunPosition.isDaylight && uiState.isOptimalAlignment) SolarWhite else SolarCharcoal,
                letterSpacing = 0.5.sp
            )
        }
    }
}

@Composable
private fun CurrentMaximizerCard(uiState: SolarUiState) {
    val capturePercent = (uiState.currentCaptureRatio * 100.0).coerceIn(0.0, 100.0)
    val isMaximized = uiState.sunPosition.isDaylight && (uiState.isOptimalAlignment || capturePercent >= 99.0)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isMaximized) SolarAmber else SolarCardBorder, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = if (isMaximized) SolarWarmCream else SolarSlate)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = if (isMaximized) SolarAmber else SolarCharcoal,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "MAXIMUM CURRENT CAPTURE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = SolarOnyx,
                        letterSpacing = 0.5.sp
                    )
                }

                Text(
                    text = String.format(Locale.US, "%.1f%% of Peak", capturePercent),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                    color = if (isMaximized) SolarSuccessAmber else SolarOnyx
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { (capturePercent / 100.0).toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (isMaximized) SolarAmber else SolarGold,
                trackColor = SolarWhite
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = String.format(Locale.US, "Live Current: %.2f A", uiState.orientationCurrentA),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarCharcoal
                )
                Text(
                    text = String.format(Locale.US, "Clear-Sky Peak: %.2f A", uiState.maxPossibleCurrentA),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarAmber
                )
            }
        }
    }
}

@Composable
private fun PanelPositionLockCard(
    uiState: SolarUiState,
    onLock: () -> Unit,
    onUnlock: () -> Unit
) {
    val locked = uiState.isPanelPositionLocked
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (locked) SolarAmber else SolarCardBorder, RoundedCornerShape(16.dp))
            .testTag("panel_position_lock_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = if (locked) SolarWarmCream else SolarWhite)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(if (locked) SolarAmber else SolarSlate, CircleShape)
                    .border(1.dp, SolarCardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = null,
                    tint = if (locked) SolarWhite else SolarCharcoal,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (locked) "PANEL POSITION LOCKED" else "DAILY YIELD ORIENTATION",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarOnyx,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = if (locked) {
                        String.format(
                            Locale.US,
                            "Using Tilt %.0f° • Azimuth %.0f° for Daily Yield",
                            uiState.lockedPanelTiltDeg,
                            uiState.lockedPanelAzimuthDeg
                        )
                    } else {
                        "Hold phone flat on panel and lock so daily yield stays steady."
                    },
                    fontSize = 11.sp,
                    color = SolarCharcoal,
                    lineHeight = 14.sp
                )
            }
            Button(
                onClick = { if (locked) onUnlock() else onLock() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (locked) SolarWhite else SolarAmber,
                    contentColor = SolarOnyx
                ),
                border = if (locked) androidx.compose.foundation.BorderStroke(1.dp, SolarCardBorder) else null,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("lock_panel_position_button")
            ) {
                Text(
                    text = if (locked) "Unlock" else "Lock",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun BubbleLevelCard(uiState: SolarUiState) {
    val isDaylight = uiState.sunPosition.isDaylight
    val isAligned = isDaylight && uiState.isOptimalAlignment

    val animatedTargetColor by animateColorAsState(
        targetValue = if (isAligned) SolarAmber else Color(0xFFF3F4F6),
        animationSpec = tween(durationMillis = 300),
        label = "target_color"
    )

    val animatedBubbleColor by animateColorAsState(
        targetValue = if (isAligned) SolarAmber else SolarOnyx,
        animationSpec = tween(durationMillis = 300),
        label = "bubble_color"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x10000000))
            .border(
                width = if (isAligned) 2.dp else 1.dp,
                color = if (isAligned) SolarAmber else SolarCardBorder,
                shape = RoundedCornerShape(24.dp)
            )
            .testTag("bubble_level_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = SolarWhite)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Interactive 2D Bubble Canvas
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .testTag("bubble_canvas_container"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = (size.minDimension / 2f) - 16.dp.toPx()

                    // Background circular base
                    drawCircle(
                        color = Color(0xFFF9FAFB),
                        radius = outerRadius,
                        center = center
                    )

                    // Target zone ring (Optimal Orientation where Current = 100% Maximum)
                    drawCircle(
                        color = animatedTargetColor.copy(alpha = if (isAligned) 0.35f else 0.5f),
                        radius = 28.dp.toPx(),
                        center = center
                    )
                    drawCircle(
                        color = if (isAligned) SolarAmber else Color(0xFFD1D5DB),
                        radius = 28.dp.toPx(),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Concentric Calibration Rings
                    drawCircle(
                        color = Color(0xFFE5E7EB),
                        radius = outerRadius * 0.40f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(
                        color = Color(0xFFE5E7EB),
                        radius = outerRadius * 0.75f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(
                        color = Color(0xFF9CA3AF),
                        radius = outerRadius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Crosshairs
                    drawLine(
                        color = Color(0xFFD1D5DB),
                        start = Offset(center.x - outerRadius, center.y),
                        end = Offset(center.x + outerRadius, center.y),
                        strokeWidth = 1.5.dp.toPx()
                    )
                    drawLine(
                        color = Color(0xFFD1D5DB),
                        start = Offset(center.x, center.y - outerRadius),
                        end = Offset(center.x, center.y + outerRadius),
                        strokeWidth = 1.5.dp.toPx()
                    )

                    if (isDaylight) {
                        // Direction to the Sun (where current is maximized):
                        var deltaAzimuth = uiState.optimalAzimuthDeg - uiState.currentAzimuthDeg
                        while (deltaAzimuth > 180f) deltaAzimuth -= 360f
                        while (deltaAzimuth < -180f) deltaAzimuth += 360f

                        val deltaTilt = uiState.optimalTiltDeg - uiState.currentTiltDeg

                        val scalePxPerDeg = (outerRadius / 25f)
                        val rawOffsetX = deltaAzimuth * scalePxPerDeg
                        val rawOffsetY = -deltaTilt * scalePxPerDeg

                        val offsetDistance = sqrt(rawOffsetX * rawOffsetX + rawOffsetY * rawOffsetY)
                        val maxTravelRadius = outerRadius - 16.dp.toPx()

                        val clampedOffsetX: Float
                        val clampedOffsetY: Float
                        if (offsetDistance > maxTravelRadius) {
                            val factor = maxTravelRadius / offsetDistance
                            clampedOffsetX = rawOffsetX * factor
                            clampedOffsetY = rawOffsetY * factor
                        } else {
                            clampedOffsetX = rawOffsetX
                            clampedOffsetY = rawOffsetY
                        }

                        val bubbleCenter = Offset(center.x + clampedOffsetX, center.y + clampedOffsetY)

                        // Glow behind bubble when locked
                        if (isAligned) {
                            drawCircle(
                                color = SolarElectricGlow.copy(alpha = 0.5f),
                                radius = 24.dp.toPx(),
                                center = bubbleCenter
                            )
                        }

                        // Floating Indicator pointing to Sun
                        drawCircle(
                            color = animatedBubbleColor,
                            radius = 16.dp.toPx(),
                            center = bubbleCenter
                        )
                        drawCircle(
                            color = SolarWhite,
                            radius = 16.dp.toPx(),
                            center = bubbleCenter,
                            style = Stroke(width = 2.dp.toPx())
                        )

                        // Inner highlight dot
                        drawCircle(
                            color = SolarWhite.copy(alpha = 0.8f),
                            radius = 5.dp.toPx(),
                            center = Offset(bubbleCenter.x - 3.dp.toPx(), bubbleCenter.y - 3.dp.toPx())
                        )
                    }
                }

                // Center target dot or night icon
                if (isDaylight) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isAligned) SolarWhite else SolarAmber)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.NightsStay,
                        contentDescription = "Sun below horizon",
                        tint = SolarMuted,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Tolerance readout & Lock Indicator
            Row(
                modifier = Modifier
                    .background(if (isAligned) SolarWarmCream else SolarSlate, RoundedCornerShape(12.dp))
                    .border(1.dp, if (isAligned) SolarAmber else SolarCardBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isAligned) Icons.Default.CheckCircle else Icons.Default.GpsFixed,
                    contentDescription = null,
                    tint = if (isAligned) SolarSuccessAmber else SolarCharcoal,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        !uiState.sunPosition.isDaylight -> "SUN BELOW HORIZON — NO SOLAR BEAM"
                        isAligned -> String.format(Locale.US, "MAX CURRENT LOCKED (AOI = %.1f°, 100%% CAPTURE)", uiState.alignmentErrorDeg)
                        else -> String.format(Locale.US, "AOI ERROR: %.1f° FROM SOLAR BEAM", uiState.alignmentErrorDeg)
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isAligned && uiState.sunPosition.isDaylight) SolarOnyx else SolarCharcoal,
                    letterSpacing = 0.5.sp
                )
            }
        }
    }
}

@Composable
private fun AlignmentGuidanceCard(uiState: SolarUiState) {
    val isDaylight = uiState.sunPosition.isDaylight
    val isLocked = isDaylight && uiState.isOptimalAlignment
    var deltaAzimuth = uiState.optimalAzimuthDeg - uiState.currentAzimuthDeg
    while (deltaAzimuth > 180f) deltaAzimuth -= 360f
    while (deltaAzimuth < -180f) deltaAzimuth += 360f

    val deltaTilt = uiState.optimalTiltDeg - uiState.currentTiltDeg

    val tiltDirection = when {
        !isDaylight -> "Sun below horizon (nighttime)"
        isLocked -> "Aligned — Hold Steady ✓"
        abs(deltaTilt) <= 2.5f -> "Tilt: Exact ✓"
        deltaTilt > 0 -> String.format(Locale.US, "Tilt UP by %.0f°", deltaTilt)
        else -> String.format(Locale.US, "Tilt DOWN by %.0f°", abs(deltaTilt))
    }

    val azimuthDirection = when {
        !isDaylight -> "Wait for sunrise to align"
        isLocked -> "Locked on Sun ✓"
        abs(deltaAzimuth) <= 2.5f -> "Heading: Facing Sun ✓"
        deltaAzimuth > 0 -> String.format(Locale.US, "Turn RIGHT by %.0f°", deltaAzimuth)
        else -> String.format(Locale.US, "Turn LEFT by %.0f°", abs(deltaAzimuth))
    }

    val tiltAccurate = isDaylight && (isLocked || abs(deltaTilt) <= 2.5f)
    val azimuthAccurate = isDaylight && (isLocked || abs(deltaAzimuth) <= 2.5f)

    Card(
        modifier = Modifier
            .fillMaxWidth()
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
                    text = if (isLocked) "ALIGNMENT LOCKED" else "CORRECTIVE STEPS FOR MAX CURRENT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarCharcoal,
                    letterSpacing = 0.5.sp
                )

                val cosPercent = (uiState.currentCaptureRatio * 100.0)
                Text(
                    text = String.format(Locale.US, "Capture: %.1f%%", cosPercent),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDaylight && cosPercent >= 98.0) SolarSuccessAmber else SolarOnyx
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GuidanceItem(
                    instruction = tiltDirection,
                    current = String.format(Locale.US, "Tilt: %.0f°", uiState.currentTiltDeg),
                    target = String.format(Locale.US, "Target: %.0f°", uiState.optimalTiltDeg),
                    icon = Icons.Default.ScreenRotation,
                    isAccurate = tiltAccurate,
                    modifier = Modifier.weight(1f)
                )

                GuidanceItem(
                    instruction = azimuthDirection,
                    current = String.format(Locale.US, "Heading: %.0f°", uiState.currentAzimuthDeg),
                    target = String.format(Locale.US, "Sun: %.0f°", uiState.optimalAzimuthDeg),
                    icon = Icons.Default.Explore,
                    isAccurate = azimuthAccurate,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun GuidanceItem(
    instruction: String,
    current: String,
    target: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isAccurate: Boolean,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .border(1.dp, if (isAccurate) SolarAmber else SolarCardBorder, RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isAccurate) SolarWarmCream else SolarWhite
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isAccurate) SolarAmber else SolarCharcoal,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = current,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    color = SolarOnyx
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = instruction,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (isAccurate) SolarSuccessAmber else SolarOnyx
            )

            Text(
                text = target,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = SolarCharcoal
            )
        }
    }
}

@Composable
private fun CoordinatesComparisonGrid(uiState: SolarUiState) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SolarWhite)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                text = "REAL-TIME HARDWARE SENSOR & SUN POSITION",
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                color = SolarCharcoal,
                letterSpacing = 0.5.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Phone Physical Tilt",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarOnyx
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = String.format(Locale.US, "Tilt from flat: %.1f°", uiState.currentTiltDeg),
                        fontSize = 11.sp,
                        color = SolarCharcoal
                    )
                    Text(
                        text = String.format(Locale.US, "Compass azimuth: %.1f°", uiState.currentAzimuthDeg),
                        fontSize = 11.sp,
                        color = SolarCharcoal
                    )
                }

                Box(
                    modifier = Modifier
                        .height(50.dp)
                        .width(1.dp)
                        .background(Color(0xFFE5E7EB))
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sun in Sky (Max Current)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarAmber
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = String.format(Locale.US, "Optimal tilt: %.1f°", uiState.optimalTiltDeg),
                        fontSize = 11.sp,
                        color = SolarCharcoal
                    )
                    Text(
                        text = String.format(Locale.US, "Sun azimuth: %.1f°", uiState.optimalAzimuthDeg),
                        fontSize = 11.sp,
                        color = SolarCharcoal
                    )
                }
            }

            if (uiState.peakIrradianceObserved > 50.0) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SolarWarmCream, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Default.Stars, contentDescription = null, tint = SolarAmber, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = String.format(Locale.US, "Brightest Spot Detected: %.0f W/m² @ Tilt %.0f°, Azimuth %.0f°", uiState.peakIrradianceObserved, uiState.measuredPeakTiltDeg, uiState.measuredPeakAzimuthDeg),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = SolarOnyx
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoLocationStatusCard(
    uiState: SolarUiState,
    onSetLatitude: (Double) -> Unit
) {
    var manualLatInput by remember(uiState.latitudeDeg) {
        mutableStateOf(String.format(Locale.US, "%.2f", uiState.latitudeDeg))
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (uiState.isLocationAcquired) SolarAmber.copy(alpha = 0.5f) else SolarCardBorder,
                RoundedCornerShape(16.dp)
            )
            .testTag("auto_location_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (uiState.isLocationAcquired) SolarWarmCream else SolarWhite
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
                    .size(40.dp)
                    .background(if (uiState.isLocationAcquired) SolarAmber else SolarSlate, CircleShape)
                    .border(1.dp, SolarCardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (uiState.isLocationAcquired) Icons.Default.LocationOn else Icons.Default.GpsNotFixed,
                    contentDescription = null,
                    tint = if (uiState.isLocationAcquired) SolarWhite else SolarCharcoal,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "AUTOMATIC LOCATION",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = SolarOnyx,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = when {
                            uiState.isLocationAcquired -> "GPS LOCKED"
                            uiState.isManualLatitude -> "MANUAL LAT"
                            else -> "LOCATING..."
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        color = if (uiState.isLocationAcquired || uiState.isManualLatitude) SolarSuccessAmber else SolarCharcoal,
                        modifier = Modifier
                            .background(SolarWhite, RoundedCornerShape(4.dp))
                            .border(1.dp, SolarCardBorder, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                val latDir = if (uiState.latitudeDeg >= 0) "N" else "S"
                val lonDir = if (uiState.longitudeDeg >= 0) "E" else "W"
                val locText = when {
                    uiState.isLocationAcquired -> String.format(
                        Locale.US,
                        "Lat: %.4f° %s • Lon: %.4f° %s",
                        abs(uiState.latitudeDeg),
                        latDir,
                        abs(uiState.longitudeDeg),
                        lonDir
                    )
                    uiState.isManualLatitude -> String.format(
                        Locale.US,
                        "Manual Lat: %.2f° %s (Saved)",
                        abs(uiState.latitudeDeg),
                        latDir
                    )
                    else -> String.format(
                        Locale.US,
                        "Acquiring GPS fix (Default Lat: %.1f° %s)",
                        abs(uiState.latitudeDeg),
                        latDir
                    )
                }
                Text(
                    text = locText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarOnyx
                )
                Text(
                    text = "Optimal sun elevation and azimuth are calculated using your GPS or saved manual latitude.",
                    fontSize = 11.sp,
                    color = SolarCharcoal,
                    lineHeight = 14.sp
                )

                if (!uiState.isLocationAcquired) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualLatInput,
                            onValueChange = { input ->
                                if (input.all { it.isDigit() || it == '.' || it == '-' } && input.length <= 7) {
                                    manualLatInput = input
                                }
                            },
                            label = { Text("Manual Lat (°)", fontSize = 10.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_latitude_input"),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Button(
                            onClick = {
                                manualLatInput.toDoubleOrNull()?.let { onSetLatitude(it) }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SolarAmber,
                                contentColor = SolarOnyx
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("apply_manual_latitude_button")
                        ) {
                            Text("Apply", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
