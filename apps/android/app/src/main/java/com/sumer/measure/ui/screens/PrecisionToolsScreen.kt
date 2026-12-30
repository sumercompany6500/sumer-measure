package com.sumer.measure.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sumer.measure.engine.DisplayUnit
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.sensors.ImuLevelState
import com.sumer.measure.sensors.ImuSensorController
import com.sumer.measure.ui.theme.LaserRed
import com.sumer.measure.ui.theme.LaserRedBright
import com.sumer.measure.ui.theme.SumerTheme
import com.sumer.measure.ui.theme.VerifiedEmerald
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PrecisionToolTab(val labelAr: String, val labelEn: String) {
    HEIGHT_DISTANCE("الارتفاع والمسافة", "Height & Dist"),
    SPIRIT_LEVEL("ميزان الماء", "Level"),
    PHYSICAL_RULER("المسطرة 1:1", "1:1 Ruler")
}

@Composable
fun PrecisionToolsScreen(
    isArabic: Boolean,
    displayUnit: DisplayUnit,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    onSaveDistanceToSurvey: (Double) -> Unit
) {
    val pal = SumerTheme.palette
    val context = LocalContext.current
    var activeTool by remember { mutableStateOf(PrecisionToolTab.HEIGHT_DISTANCE) }
    var imuState by remember { mutableStateOf(ImuLevelState()) }

    val imuController = remember {
        ImuSensorController(context) { next ->
            imuState = next
        }
    }

    DisposableEffect(Unit) {
        imuController.start()
        onDispose { imuController.stop() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pal.bgCanvas)
    ) {
        // Clean Swiss Segmented Tool Selector (Height & Distance | Spirit Level | 1:1 Physical Ruler)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(pal.bgSurface)
                .border(1.dp, pal.borderMain, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PrecisionToolTab.entries.forEach { tab ->
                val selected = activeTool == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) pal.accentLaser else Color.Transparent)
                        .clickable { activeTool = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isArabic) tab.labelAr else tab.labelEn,
                        color = if (selected) Color.White else pal.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTool) {
                PrecisionToolTab.HEIGHT_DISTANCE -> SightingHeightDistanceTool(
                    isArabic = isArabic,
                    displayUnit = displayUnit,
                    imuState = imuState,
                    hasCameraPermission = hasCameraPermission,
                    onRequestCameraPermission = onRequestCameraPermission,
                    onSaveDistanceToSurvey = onSaveDistanceToSurvey
                )

                PrecisionToolTab.SPIRIT_LEVEL -> SpiritLevelTool(
                    isArabic = isArabic,
                    imuState = imuState,
                    onCalibrateZero = { imuController.calibrateZeroHere() },
                    onResetZero = { imuController.resetZeroCalibration() }
                )

                PrecisionToolTab.PHYSICAL_RULER -> PhysicalCaliperRulerTool(isArabic = isArabic)
            }
        }
    }
}

/**
 * Mode 1: AR Measure Ruler-style Trigonometric Camera Height & Distance Sighting Tool.
 * Measures distant objects (buildings, trees, poles, curbs) beyond ARCore's 5 m depth range
 * using live Galaxy S24 Ultra Camera2 viewfinder + hardware IMU pitch trigonometry.
 */
@Composable
private fun SightingHeightDistanceTool(
    isArabic: Boolean,
    displayUnit: DisplayUnit,
    imuState: ImuLevelState,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    onSaveDistanceToSurvey: (Double) -> Unit
) {
    val pal = SumerTheme.palette
    val haptic = LocalHapticFeedback.current
    var eyeHeightM by remember { mutableFloatStateOf(1.60f) }
    var lockedDistanceM by remember { mutableStateOf<Double?>(null) }
    var lockedHeightM by remember { mutableStateOf<Double?>(null) }

    val liveDistanceM = EngineeringCalc.remoteHorizontalDistance(eyeHeightM.toDouble(), imuState.cameraElevationDeg)
    val liveHeightM = lockedDistanceM?.let { d ->
        EngineeringCalc.remoteObjectHeight(eyeHeightM.toDouble(), d, imuState.cameraElevationDeg)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live Camera2 Sighting Viewport + Precision Optical Crosshair
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0E1015))
                .border(1.dp, pal.borderMain, RoundedCornerShape(18.dp))
        ) {
            if (hasCameraPermission) {
                LiveCamera2Preview(modifier = Modifier.fillMaxSize())
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Height, contentDescription = null, tint = LaserRedBright, modifier = Modifier.size(38.dp))
                    Text(
                        text = if (isArabic) "فعّل الكاميرا للتصويب على قاعدة وقمة الهدف" else "Enable camera to aim at object base & top",
                        color = Color.White,
                        fontSize = 12.sp
                    )
                    Button(
                        onClick = onRequestCameraPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = LaserRed, contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(if (isArabic) "تفعيل الكاميرا" else "Enable Camera", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Optical Sighting Crosshair Overlay
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val color = if (lockedDistanceM == null) LaserRedBright else VerifiedEmerald
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)

                drawLine(color.copy(alpha = 0.65f), Offset(28f, cy), Offset(size.width - 28f, cy), 2f, pathEffect = dash)
                drawLine(color.copy(alpha = 0.65f), Offset(cx, 28f), Offset(cx, size.height - 28f), 2f, pathEffect = dash)
                drawCircle(color, radius = 34f, center = Offset(cx, cy), style = Stroke(width = 3f))
                drawCircle(Color.White, radius = 5f, center = Offset(cx, cy))
            }

            // Top Angle & Step Instruction HUD
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xD6090A0D))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = when {
                            lockedDistanceM == null -> if (isArabic) "1. وجّه للقاعدة على الأرض" else "1. Aim at ground base"
                            lockedHeightM == null -> if (isArabic) "2. ارفع الهاتف لقمة الهدف" else "2. Tilt up to object top"
                            else -> if (isArabic) "تم القياس بنجاح" else "Measurement locked"
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xD6090A0D))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = String.format("%+.1f°", imuState.cameraElevationDeg),
                        color = if (imuState.cameraElevationDeg < -0.5) LaserRedBright else VerifiedEmerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Bottom Live Readout Pills (Distance D & Height H)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val distDisplay = lockedDistanceM ?: liveDistanceM
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xDE090A0D))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Column {
                        Text(if (isArabic) "المسافة الأفقية (D)" else "Distance (D)", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                        Text(
                            text = distDisplay?.let { EngineeringCalc.formatLength(it, displayUnit) } ?: "—",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                val heightDisplay = lockedHeightM ?: liveHeightM
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xDE090A0D))
                        .border(1.dp, VerifiedEmerald.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Column {
                        Text(if (isArabic) "الارتفاع الكلي (H)" else "Height (H)", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                        Text(
                            text = heightDisplay?.let { EngineeringCalc.formatLength(it, displayUnit) } ?: "—",
                            color = VerifiedEmerald,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Eye-Level Height Calibration Slider + Action Controls
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isArabic) "ارتفاع الكاميرا عن الأرض (مستوى العين)" else "Camera Eye-Level Height",
                        color = pal.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = String.format("%.2f m", eyeHeightM),
                        color = pal.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = eyeHeightM,
                    onValueChange = { eyeHeightM = (it * 20f).roundToInt() / 20f },
                    valueRange = 0.80f..2.20f,
                    colors = SliderDefaults.colors(thumbColor = pal.accentLaser, activeTrackColor = pal.accentLaser)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (lockedDistanceM == null) {
                        Button(
                            onClick = {
                                if (liveDistanceM != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    lockedDistanceM = liveDistanceM
                                }
                            },
                            enabled = liveDistanceM != null,
                            colors = ButtonDefaults.buttonColors(containerColor = pal.accentLaser, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text(
                                text = if (isArabic) "1. تثبيت القاعدة (حساب المسافة)" else "1. Lock Base (Distance)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    } else if (lockedHeightM == null) {
                        Button(
                            onClick = {
                                if (liveHeightM != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    lockedHeightM = liveHeightM
                                }
                            },
                            enabled = liveHeightM != null,
                            colors = ButtonDefaults.buttonColors(containerColor = pal.verifiedEmerald, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isArabic) "2. تثبيت القمة (حساب الارتفاع)" else "2. Lock Top (Height)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        Button(
                            onClick = {
                                lockedDistanceM?.let { onSaveDistanceToSurvey(it) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = pal.verifiedEmerald, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Text(
                                text = if (isArabic) "حفظ المسافة في الذرعة" else "Save Distance to Survey",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            lockedDistanceM = null
                            lockedHeightM = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(46.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reset", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * Mode 2: Apple Measure-style Digital Spirit Level + 2D Bubble Protractor
 * Auto-switches between 2D Flat Surface Bubble and 1D Wall/Pipe Horizon Bar,
 * turning vibrant Emerald Green on 0.0 deg / 90.0 deg lock with haptic feedback.
 */
@Composable
private fun SpiritLevelTool(
    isArabic: Boolean,
    imuState: ImuLevelState,
    onCalibrateZero: () -> Unit,
    onResetZero: () -> Unit
) {
    val pal = SumerTheme.palette
    val haptic = LocalHapticFeedback.current
    var wasLocked by remember { mutableStateOf(false) }

    LaunchedEffect(imuState.isLevelLocked) {
        if (imuState.isLevelLocked && !wasLocked) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        wasLocked = imuState.isLevelLocked
    }

    val activeBg = if (imuState.isLevelLocked) pal.verifiedEmerald else pal.bgSurface
    val activeFg = if (imuState.isLevelLocked) Color.White else pal.inkPrimary
    val activeSub = if (imuState.isLevelLocked) Color.White.copy(alpha = 0.85f) else pal.inkSecondary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = activeBg,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(1.dp, if (imuState.isLevelLocked) pal.verifiedEmerald else pal.borderMain, RoundedCornerShape(22.dp))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = (minOf(size.width, size.height) * 0.36f).coerceAtLeast(80f)

                    if (imuState.isFlatMode) {
                        // 2D Surface Bubble Level (like Apple Measure when phone lies flat)
                        drawCircle(
                            color = activeFg.copy(alpha = 0.14f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 3f)
                        )
                        drawCircle(
                            color = activeFg.copy(alpha = 0.28f),
                            radius = radius * 0.42f,
                            center = center,
                            style = Stroke(width = 2.5f)
                        )
                        // Crosshair axes
                        drawLine(activeFg.copy(alpha = 0.2f), Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), 2f)
                        drawLine(activeFg.copy(alpha = 0.2f), Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), 2f)

                        // Moving Dual-Circle Bubble (clamped within ring)
                        val maxDeg = 25.0
                        val bx = (imuState.tiltXDeg / maxDeg).coerceIn(-1.0, 1.0).toFloat() * (radius * 0.72f)
                        val by = (-imuState.tiltYDeg / maxDeg).coerceIn(-1.0, 1.0).toFloat() * (radius * 0.72f)
                        val bubbleCenter = Offset(center.x + bx, center.y + by)

                        drawCircle(
                            color = if (imuState.isLevelLocked) Color.White.copy(alpha = 0.32f) else pal.accentLaser.copy(alpha = 0.24f),
                            radius = radius * 0.38f,
                            center = bubbleCenter
                        )
                        drawCircle(
                            color = if (imuState.isLevelLocked) Color.White else pal.accentLaser,
                            radius = radius * 0.38f,
                            center = bubbleCenter,
                            style = Stroke(width = 4f)
                        )
                    } else {
                        // 1D Horizon / Wall Inclinometer Bar (Apple Measure upright level)
                        val rollF = (-imuState.horizonRollDeg).toFloat()
                        rotate(degrees = rollF, pivot = center) {
                            drawLine(
                                color = if (imuState.isLevelLocked) Color.White else pal.accentLaser,
                                start = Offset(center.x - radius * 1.2f, center.y),
                                end = Offset(center.x + radius * 1.2f, center.y),
                                strokeWidth = 6f
                            )
                            drawCircle(
                                color = if (imuState.isLevelLocked) Color.White else pal.accentLaser,
                                radius = 12f,
                                center = Offset(center.x - radius * 1.2f, center.y)
                            )
                            drawCircle(
                                color = if (imuState.isLevelLocked) Color.White else pal.accentLaser,
                                radius = 12f,
                                center = Offset(center.x + radius * 1.2f, center.y)
                            )
                        }
                        // Fixed reference horizon ticks
                        drawLine(activeFg.copy(alpha = 0.35f), Offset(24f, center.y), Offset(56f, center.y), 4f)
                        drawLine(activeFg.copy(alpha = 0.35f), Offset(size.width - 56f, center.y), Offset(size.width - 24f, center.y), 4f)
                    }
                }

                // Mode Badge (Top)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Explore, contentDescription = null, tint = activeFg, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (imuState.isFlatMode) {
                                if (isArabic) "ميزان سطحي ثنائي الأبعاد (2D)" else "2D Flat Surface Level"
                            } else {
                                if (isArabic) "ميزان خط الأفق والجدران (1D)" else "1D Horizon & Wall Level"
                            },
                            color = activeFg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (imuState.hasZeroCalibration) {
                        Text(
                            text = if (isArabic) "مُعاير" else "ZEROED",
                            color = activeFg,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Hero Degree Readout (Center)
                val primaryDeg = if (imuState.isFlatMode) {
                    kotlin.math.hypot(imuState.tiltXDeg, imuState.tiltYDeg)
                } else {
                    abs(imuState.horizonRollDeg)
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = String.format("%.1f°", primaryDeg),
                        color = activeFg,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (imuState.isLevelLocked) {
                            if (isArabic) "مستوٍ تماماً (0.0°)" else "PERFECTLY LEVEL"
                        } else if (imuState.isFlatMode) {
                            String.format("X: %+.1f°   ·   Y: %+.1f°", imuState.tiltXDeg, imuState.tiltYDeg)
                        } else {
                            if (isArabic) "ضع حافة الهاتف على الجدار أو القالب" else "Place phone edge against wall or curb"
                        },
                        color = activeSub,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Camera-Bump Zero-Offset Calibration Controls (Fixes Galaxy S24 Ultra camera bump tilt!)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Button(
                onClick = onCalibrateZero,
                colors = ButtonDefaults.buttonColors(containerColor = pal.inkPrimary, contentColor = pal.bgSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Text(
                    text = if (isArabic) "تصفير المعايرة (لتعويض بروز الكاميرا)" else "Zero-Calibrate Surface",
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
            OutlinedButton(
                onClick = onResetZero,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(46.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Reset Calibration", modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Mode 3: True 1:1 Physical Caliper Ruler using Galaxy S24 Ultra's real DisplayMetrics.ydpi (~505 ppi).
 * Displays millimeter/centimeter ticks on one edge and 1/16 inch ticks on the opposite edge,
 * with two thumb-draggable Leica-red caliper lines for exact small-object measurement.
 */
@Composable
private fun PhysicalCaliperRulerTool(isArabic: Boolean) {
    val pal = SumerTheme.palette
    val context = LocalContext.current
    val ydpi = remember { context.resources.displayMetrics.ydpi.coerceIn(160f, 800f) }
    val pxPerMm = ydpi / 25.4f
    val pxPerInch = ydpi

    // Two draggable horizontal caliper positions in pixels
    var cursorTopPx by remember { mutableFloatStateOf(pxPerMm * 15f) }
    var cursorBottomPx by remember { mutableFloatStateOf(pxPerMm * 65f) }
    var activeHandle by remember { mutableStateOf<Int?>(null) }

    val deltaPx = abs(cursorBottomPx - cursorTopPx)
    val deltaMm = deltaPx / pxPerMm
    val deltaCm = deltaMm / 10.0
    val deltaIn = deltaPx / pxPerInch

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Live Triple-Unit Caliper Readout Banner (mm | cm | inch)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = pal.bgSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, pal.borderMain, RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Straighten, contentDescription = null, tint = pal.accentLaser, modifier = Modifier.size(18.dp))
                    Text(
                        text = String.format("%.1f mm", deltaMm),
                        color = pal.inkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = String.format("%.2f cm  ·  %.2f in", deltaCm, deltaIn),
                    color = pal.inkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 1:1 Physical Ruler Canvas with Draggable Caliper Cursors
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.bgSurface,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { pos ->
                                val dTop = abs(pos.y - cursorTopPx)
                                val dBot = abs(pos.y - cursorBottomPx)
                                activeHandle = if (dTop <= dBot) 0 else 1
                            },
                            onDragEnd = { activeHandle = null },
                            onDragCancel = { activeHandle = null },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val maxY = size.height.toFloat() - 16f
                                if (activeHandle == 0) {
                                    cursorTopPx = (cursorTopPx + dragAmount).coerceIn(16f, maxY)
                                } else {
                                    cursorBottomPx = (cursorBottomPx + dragAmount).coerceIn(16f, maxY)
                                }
                            }
                        )
                    }
            ) {
                val topY = minOf(cursorTopPx, cursorBottomPx)
                val botY = maxOf(cursorTopPx, cursorBottomPx)

                // Shaded measurement zone between the two calipers
                drawRect(
                    color = pal.accentLaser.copy(alpha = 0.11f),
                    topLeft = Offset(0f, topY),
                    size = androidx.compose.ui.geometry.Size(size.width, (botY - topY).coerceAtLeast(1f))
                )

                val labelPaint = Paint().apply {
                    isAntiAlias = true
                    color = pal.inkPrimary.toArgb()
                    textSize = 26f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }

                // RIGHT EDGE: Metric Millimeters & Centimeters (1:1 physical scale)
                var mm = 0
                while (mm * pxPerMm <= size.height) {
                    val y = mm * pxPerMm
                    val isCm = mm % 10 == 0
                    val isHalfCm = mm % 5 == 0
                    val tickLen = when {
                        isCm -> 58f
                        isHalfCm -> 38f
                        else -> 22f
                    }
                    drawLine(
                        color = if (isCm) pal.inkPrimary else pal.inkMuted,
                        start = Offset(size.width - tickLen, y),
                        end = Offset(size.width, y),
                        strokeWidth = if (isCm) 3f else 1.5f
                    )
                    if (isCm && mm > 0) {
                        labelPaint.textAlign = Paint.Align.RIGHT
                        drawIntoCanvas { c ->
                            c.nativeCanvas.drawText("${mm / 10} cm", size.width - 66f, y + 9f, labelPaint)
                        }
                    }
                    mm++
                }

                // LEFT EDGE: Imperial Inches (1/8 inch subdivisions, 1:1 physical scale)
                var eighth = 0
                val pxPerEighth = pxPerInch / 8f
                while (eighth * pxPerEighth <= size.height) {
                    val y = eighth * pxPerEighth
                    val isInch = eighth % 8 == 0
                    val isHalf = eighth % 4 == 0
                    val tickLen = when {
                        isInch -> 54f
                        isHalf -> 36f
                        else -> 20f
                    }
                    drawLine(
                        color = if (isInch) pal.inkPrimary else pal.inkMuted,
                        start = Offset(0f, y),
                        end = Offset(tickLen, y),
                        strokeWidth = if (isInch) 3f else 1.5f
                    )
                    if (isInch && eighth > 0) {
                        labelPaint.textAlign = Paint.Align.LEFT
                        drawIntoCanvas { c ->
                            c.nativeCanvas.drawText("${eighth / 8} in", 62f, y + 9f, labelPaint)
                        }
                    }
                    eighth++
                }

                // Two Leica-Red Draggable Caliper Lines & Thumb Grips
                listOf(cursorTopPx, cursorBottomPx).forEach { y ->
                    drawLine(pal.accentLaser, Offset(0f, y), Offset(size.width, y), strokeWidth = 4f)
                    drawCircle(pal.accentLaser, radius = 16f, center = Offset(size.width / 2f, y))
                    drawCircle(Color.White, radius = 6f, center = Offset(size.width / 2f, y))
                }
            }
        }

        Text(
            text = if (isArabic) {
                "اسحب الخطين الأحمرين لقياس الأجسام الصغيرة مباشرة على شاشة Galaxy S24 Ultra (معاير على ${ydpi.roundToInt()} DPI)"
            } else {
                "Drag the two red caliper lines to measure small objects directly on screen (${ydpi.roundToInt()} DPI true scale)"
            },
            color = pal.inkMuted,
            fontSize = 10.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )
    }
}

/**
 * Lightweight native Android Camera2 TextureView preview (zero external dependencies)
 * powering the live optical crosshair in the Trigonometric Height & Distance Sighting Tool.
 */
@SuppressLint("MissingPermission")
@Composable
private fun LiveCamera2Preview(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var cameraDevice by remember { mutableStateOf<CameraDevice?>(null) }
    var captureSession by remember { mutableStateOf<CameraCaptureSession?>(null) }
    val bgThread = remember { HandlerThread("SumerCamera2Sighting").apply { start() } }
    val bgHandler = remember { Handler(bgThread.looper) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { captureSession?.close() }
            runCatching { cameraDevice?.close() }
            runCatching { bgThread.quitSafely() }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        runCatching {
                            val mgr = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                            val backId = mgr.cameraIdList.firstOrNull { id ->
                                mgr.getCameraCharacteristics(id)
                                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                            } ?: return@runCatching

                            mgr.openCamera(
                                backId,
                                object : CameraDevice.StateCallback() {
                                    override fun onOpened(cam: CameraDevice) {
                                        cameraDevice = cam
                                        runCatching {
                                            val surface = Surface(st)
                                            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                                addTarget(surface)
                                            }
                                            @Suppress("DEPRECATION")
                                            cam.createCaptureSession(
                                                listOf(surface),
                                                object : CameraCaptureSession.StateCallback() {
                                                    override fun onConfigured(sess: CameraCaptureSession) {
                                                        captureSession = sess
                                                        runCatching { sess.setRepeatingRequest(req.build(), null, bgHandler) }
                                                    }

                                                    override fun onConfigureFailed(sess: CameraCaptureSession) = Unit
                                                },
                                                bgHandler
                                            )
                                        }
                                    }

                                    override fun onDisconnected(cam: CameraDevice) {
                                        runCatching { cam.close() }
                                    }

                                    override fun onError(cam: CameraDevice, error: Int) {
                                        runCatching { cam.close() }
                                    }
                                },
                                bgHandler
                            )
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        }
    )
}
