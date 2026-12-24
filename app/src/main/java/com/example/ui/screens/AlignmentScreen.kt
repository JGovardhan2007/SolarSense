package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header (no redundant subtitle)
        AlignmentHeader(uiState = uiState)

        // Missing Orientation Sensor Warning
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
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Rotation Vector sensor not detected. Run on a physical phone.",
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
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Compass accuracy is low. Move your phone in a figure-8 away from metal or magnets.",
                        fontSize = 12.sp,
                        color = SolarOnyx
                    )
                }
            }
        }

        // Interactive Crosshair Bubble Level Card
        BubbleLevelCard(uiState = uiState)

        // Real-Time Tilt & Turn Guidance (hidden once locked)
        AlignmentGuidanceCard(uiState = uiState)

        // Lock Panel Position Card (anchors Daily Yield to mounted panel angle)
        PanelPositionLockCard(
            uiState = uiState,
            onLock = { viewModel.lockPanelPosition() },
            onUnlock = { viewModel.unlockPanelPosition() }
        )

        // One-line Location Status (manual latitude shown only without GPS)
        CompactLocationCard(
            uiState = uiState,
            onSetLatitude = { viewModel.setLatitude(it) }
        )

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
        Text(
            text = "SOLAR ALIGNMENT",
            color = SolarOnyx,
            fontSize = 20.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp
        )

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
                    uiState.isOptimalAlignment -> "ALIGNED"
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
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .testTag("bubble_canvas_container"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerRadius = (size.minDimension / 2f) - 16.dp.toPx()

                    drawCircle(
                        color = Color(0xFFF9FAFB),
                        radius = outerRadius,
                        center = center
                    )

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

                        if (isAligned) {
                            drawCircle(
                                color = SolarElectricGlow.copy(alpha = 0.5f),
                                radius = 24.dp.toPx(),
                                center = bubbleCenter
                            )
                        }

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

                        drawCircle(
                            color = SolarWhite.copy(alpha = 0.8f),
                            radius = 5.dp.toPx(),
                            center = Offset(bubbleCenter.x - 3.dp.toPx(), bubbleCenter.y - 3.dp.toPx())
                        )
                    }
                }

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
                        !isDaylight -> "SUN BELOW HORIZON — NO SOLAR BEAM"
                        isAligned -> String.format(Locale.US, "ALIGNED (AOI %.1f°)", uiState.alignmentErrorDeg)
                        else -> String.format(Locale.US, "AOI ERROR: %.1f°", uiState.alignmentErrorDeg)
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isAligned) SolarOnyx else SolarCharcoal,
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
        !isDaylight -> "Sun below horizon"
        isLocked -> "Aligned — Hold Steady ✓"
        abs(deltaTilt) <= 2.5f -> "Tilt: Exact ✓"
        deltaTilt > 0 -> String.format(Locale.US, "Tilt UP %.0f°", deltaTilt)
        else -> String.format(Locale.US, "Tilt DOWN %.0f°", abs(deltaTilt))
    }

    val azimuthDirection = when {
        !isDaylight -> "Wait for sunrise"
        isLocked -> "Locked on Sun ✓"
        abs(deltaAzimuth) <= 2.5f -> "Facing Sun ✓"
        deltaAzimuth > 0 -> String.format(Locale.US, "Turn RIGHT %.0f°", deltaAzimuth)
        else -> String.format(Locale.US, "Turn LEFT %.0f°", abs(deltaAzimuth))
    }

    val tiltAccurate = isDaylight && (isLocked || abs(deltaTilt) <= 2.5f)
    val azimuthAccurate = isDaylight && (isLocked || abs(deltaAzimuth) <= 2.5f)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GuidanceItem(
            instruction = tiltDirection,
            current = String.format(Locale.US, "Tilt %.0f°", uiState.currentTiltDeg),
            target = String.format(Locale.US, "Target %.0f°", uiState.optimalTiltDeg),
            icon = Icons.Default.ScreenRotation,
            isAccurate = tiltAccurate,
            modifier = Modifier.weight(1f)
        )

        GuidanceItem(
            instruction = azimuthDirection,
            current = String.format(Locale.US, "Heading %.0f°", uiState.currentAzimuthDeg),
            target = String.format(Locale.US, "Sun %.0f°", uiState.optimalAzimuthDeg),
            icon = Icons.Default.Explore,
            isAccurate = azimuthAccurate,
            modifier = Modifier.weight(1f)
        )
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
            containerColor = if (isAccurate) SolarWarmCream else SolarSlate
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
            Icon(
                imageVector = if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                contentDescription = null,
                tint = if (locked) SolarSuccessAmber else SolarCharcoal,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = if (locked) {
                    String.format(
                        Locale.US,
                        "Locked: %.0f° tilt, %.0f°",
                        uiState.lockedPanelTiltDeg,
                        uiState.lockedPanelAzimuthDeg
                    )
                } else {
                    "Lock panel angle for daily yield"
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = SolarOnyx,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { if (locked) onUnlock() else onLock() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (locked) SolarWhite else SolarAmber,
                    contentColor = SolarOnyx
                ),
                border = if (locked) BorderStroke(1.dp, SolarCardBorder) else null,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("lock_panel_position_button")
            ) {
                Text(
                    text = if (locked) "Unlock" else "Lock Position",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun CompactLocationCard(
    uiState: SolarUiState,
    onSetLatitude: (Double) -> Unit
) {
    var manualLatInput by remember(uiState.latitudeDeg) {
        mutableStateOf(String.format(Locale.US, "%.2f", uiState.latitudeDeg))
    }
    val latDir = if (uiState.latitudeDeg >= 0) "N" else "S"
    val lonDir = if (uiState.longitudeDeg >= 0) "E" else "W"

    val oneLineText = when {
        uiState.isLocationAcquired -> String.format(
            Locale.US,
            "GPS: %.2f° %s, %.2f° %s",
            abs(uiState.latitudeDeg),
            latDir,
            abs(uiState.longitudeDeg),
            lonDir
        )
        uiState.isManualLatitude -> String.format(
            Locale.US,
            "Manual Lat: %.2f° %s",
            abs(uiState.latitudeDeg),
            latDir
        )
        else -> String.format(
            Locale.US,
            "No GPS • Default: %.1f° %s",
            abs(uiState.latitudeDeg),
            latDir
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SolarCardBorder, RoundedCornerShape(16.dp))
            .testTag("auto_location_card"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SolarSlate)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (uiState.isLocationAcquired) Icons.Default.LocationOn else Icons.Default.GpsNotFixed,
                    contentDescription = null,
                    tint = if (uiState.isLocationAcquired || uiState.isManualLatitude) SolarAmber else SolarCharcoal,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = oneLineText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = SolarOnyx
                )
            }

            if (!uiState.isLocationAcquired) {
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
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SolarWhite,
                            unfocusedContainerColor = SolarWhite
                        ),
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
                        Text("Apply", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
