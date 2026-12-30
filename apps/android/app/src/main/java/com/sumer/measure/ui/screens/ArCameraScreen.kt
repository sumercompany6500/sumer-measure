package com.sumer.measure.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLSurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sumer.measure.R
import com.sumer.measure.ar.ArCoreMeasurementController
import com.sumer.measure.ar.ArLiveSnapshot
import com.sumer.measure.engine.ArMeasureMode
import com.sumer.measure.engine.DisplayUnit
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.MeasurementMethod
import com.sumer.measure.ui.theme.AlertCrimson
import com.sumer.measure.ui.theme.LaserRed
import com.sumer.measure.ui.theme.LaserRedBright
import com.sumer.measure.ui.theme.SumerTheme
import com.sumer.measure.ui.theme.VerifiedEmerald
import com.sumer.measure.ui.theme.WarningAmber
import kotlin.math.cos
import kotlin.math.sin

private data class CapturedRectRecord(
    val id: String,
    val lengthM: Double,
    val widthM: Double,
    val areaM2: Double
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArCameraScreen(
    isArabic: Boolean,
    displayUnit: DisplayUnit,
    hasCameraPermission: Boolean,
    suggestedNextStationM: Double,
    onRequestCameraPermission: () -> Unit,
    onSaveWidthStation: (stationM: Double, widthM: Double, method: MeasurementMethod) -> Unit
) {
    val pal = SumerTheme.palette
    val context = LocalContext.current
    val activity = context as Activity
    val haptic = LocalHapticFeedback.current
    var snapshot by remember { mutableStateOf(ArLiveSnapshot()) }
    var selectedMode by remember { mutableStateOf(ArMeasureMode.SIDEWALK_WIDTH) }
    var stationInput by remember(suggestedNextStationM) {
        mutableStateOf(String.format("%.2f", suggestedNextStationM))
    }

    // Apple Measure-style captured auto-rectangles & One UI Bottom Sheet
    var capturedRects by remember { mutableStateOf(listOf<CapturedRectRecord>()) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var laserSlopeInput by remember { mutableStateOf("2.150") }
    var laserTiltInput by remember { mutableStateOf("3.5") }

    // Tactile haptic snap feedback whenever line aligns horizontally (0°) or vertically (90°)
    var prevOrtho by remember { mutableStateOf(false) }
    LaunchedEffect(snapshot.isOrthogonallyAligned) {
        if (snapshot.isOrthogonallyAligned && !prevOrtho) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        prevOrtho = snapshot.isOrthogonallyAligned
    }

    if (!hasCameraPermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(pal.bgCanvas)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = pal.bgSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, pal.borderMain, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.sumer_logo),
                        contentDescription = "Sumer Measure",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
                    )
                    Text(
                        text = if (isArabic) "تفعيل كاميرا الواقع المعزز (ARCore)" else "Enable ARCore Camera",
                        color = pal.inkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) {
                            "يستخدم سومر ميجر كاميرا Galaxy S24 Ultra مع ARCore Depth للكشف التلقائي عن الأسطح والمستطيلات وتثبيت المراسي المكانية بدقة."
                        } else {
                            "Sumer Measure uses your Galaxy S24 Ultra camera with ARCore Depth API for automatic rectangle & plane snapping and persistent 3D anchors."
                        },
                        color = pal.inkSecondary,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = onRequestCameraPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = pal.accentLaser, contentColor = Color.White),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text(
                            text = if (isArabic) "السماح بالوصول للكاميرا" else "Grant Camera Permission",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        return
    }

    val controller = remember {
        ArCoreMeasurementController(activity) { snap ->
            activity.runOnUiThread { snapshot = snap }
        }
    }

    DisposableEffect(Unit) {
        controller.resumeSession()
        onDispose {
            controller.pauseSession()
            controller.destroySession()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // 1. Live Real ARCore OpenGL ES Camera View
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    preserveEGLContextOnPause = true
                    setEGLContextClientVersion(2)
                    setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                    setRenderer(controller)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // 2. Apple Measure + Leica Vector Overlay (Auto-Rect + Inline Midpoint Labels + Persistent Anchors + Optical Guides)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f)
            val guideDash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)

            // 2a. Apple Measure Auto-Detected Rectangular Surface Highlight
            val rectPts = snapshot.detectedRectCorners2D
            if (rectPts.size == 4 && snapshot.anchorCount == 0 && snapshot.suggestedPlaneExtentM != null) {
                val poly = Path().apply {
                    moveTo(rectPts[0].xPx, rectPts[0].yPx)
                    lineTo(rectPts[1].xPx, rectPts[1].yPx)
                    lineTo(rectPts[2].xPx, rectPts[2].yPx)
                    lineTo(rectPts[3].xPx, rectPts[3].yPx)
                    close()
                }
                drawPath(poly, color = Color(0x2838BDF8))
                drawPath(poly, color = Color(0xCC38BDF8), style = Stroke(width = 3.5f, pathEffect = dashEffect))
                val (rx, rz) = snapshot.suggestedPlaneExtentM!!
                val midX = rectPts.map { it.xPx }.average().toFloat()
                val midY = rectPts.map { it.yPx }.average().toFloat()
                drawInlineDimensionPill(
                    text = "${EngineeringCalc.formatLength(rx, displayUnit)} × ${EngineeringCalc.formatLength(rz, displayUnit)}",
                    cx = midX,
                    cy = midY,
                    bgArgb = 0xD80A2540.toInt(),
                    strokeArgb = 0xFF38BDF8.toInt()
                )
            }

            // 2b. Render all PERSISTENT 3D anchored measurements WITH inline midpoint dimension pills
            snapshot.persistentMeasurements.forEach { pm ->
                val pPts = pm.projectedPoints
                val lineColor = if (pm.reliable) Color.White.copy(alpha = 0.92f) else WarningAmber
                for (i in 0 until pPts.size - 1) {
                    val a = pPts[i]
                    val b = pPts[i + 1]
                    if (a.visible && b.visible) {
                        drawLine(
                            color = lineColor,
                            start = Offset(a.xPx, a.yPx),
                            end = Offset(b.xPx, b.yPx),
                            strokeWidth = 5f
                        )
                    }
                }
                if (pPts.size >= 2 && pPts.first().visible && pPts.last().visible) {
                    val midX = (pPts.first().xPx + pPts.last().xPx) * 0.5f
                    val midY = (pPts.first().yPx + pPts.last().yPx) * 0.5f
                    val formatted = if (pm.areaM2 != null) {
                        EngineeringCalc.formatArea(pm.areaM2, displayUnit)
                    } else {
                        EngineeringCalc.formatLength(pm.numericMeters, displayUnit)
                    }
                    drawInlineDimensionPill(
                        text = formatted,
                        cx = midX,
                        cy = midY - 22f,
                        bgArgb = 0xE0090A0D.toInt(),
                        strokeArgb = if (pm.locked) 0xFF10B981.toInt() else 0xFFFFFFFF.toInt()
                    )
                }
                pPts.forEach { pt ->
                    if (pt.visible) {
                        drawCircle(color = Color.White, radius = 11f, center = Offset(pt.xPx, pt.yPx))
                        drawCircle(color = if (pm.locked) VerifiedEmerald else LaserRedBright, radius = 5.5f, center = Offset(pt.xPx, pt.yPx))
                    }
                }
            }

            // 2c. Render active measurement segments WITH Apple Measure inline midpoint labels
            val pts = snapshot.projectedAnchors
            val segs = snapshot.segmentDistancesM
            for (i in 0 until pts.size - 1) {
                val p1 = pts[i]
                val p2 = pts[i + 1]
                if (p1.visible && p2.visible) {
                    drawLine(
                        color = Color.White,
                        start = Offset(p1.xPx, p1.yPx),
                        end = Offset(p2.xPx, p2.yPx),
                        strokeWidth = 6.5f
                    )
                    if (i < segs.size) {
                        drawInlineDimensionPill(
                            text = EngineeringCalc.formatLength(segs[i], displayUnit),
                            cx = (p1.xPx + p2.xPx) * 0.5f,
                            cy = (p1.yPx + p2.yPx) * 0.5f - 24f,
                            bgArgb = 0xEBFFFFFF.toInt(),
                            strokeArgb = 0xFFD92D20.toInt(),
                            textArgb = 0xFF111318.toInt()
                        )
                    }
                }
            }

            // 2d. Live dashed rubber-band line + Apple Measure Orthogonal H/V Alignment Guide Lines
            if (pts.isNotEmpty() && pts.last().visible && snapshot.surfaceLocked) {
                val last = pts.last()
                val rubberColor = if (snapshot.isOrthogonallyAligned) VerifiedEmerald else LaserRedBright
                drawLine(
                    color = rubberColor,
                    start = Offset(last.xPx, last.yPx),
                    end = center,
                    strokeWidth = 5.5f,
                    pathEffect = dashEffect
                )
                if (snapshot.isOrthogonallyAligned) {
                    // Subtle magnetic alignment cross-guides across reticle
                    drawLine(VerifiedEmerald.copy(alpha = 0.55f), Offset(0f, center.y), Offset(size.width, center.y), 2f, pathEffect = guideDash)
                    drawLine(VerifiedEmerald.copy(alpha = 0.55f), Offset(center.x, 0f), Offset(center.x, size.height), 2f, pathEffect = guideDash)
                }
                snapshot.previewDistanceM?.let { liveM ->
                    drawInlineDimensionPill(
                        text = EngineeringCalc.formatLength(liveM, displayUnit) +
                            if (snapshot.isOrthogonallyAligned) " · ${snapshot.orthogonalLabel}" else "",
                        cx = (last.xPx + center.x) * 0.5f,
                        cy = (last.yPx + center.y) * 0.5f - 26f,
                        bgArgb = 0xEC090A0D.toInt(),
                        strokeArgb = if (snapshot.isOrthogonallyAligned) 0xFF10B981.toInt() else 0xFFEF4444.toInt()
                    )
                }
            }

            // Active anchor endpoint dots
            for (p in pts) {
                if (p.visible) {
                    drawCircle(color = Color.White, radius = 14f, center = Offset(p.xPx, p.yPx))
                    drawCircle(color = LaserRedBright, radius = 7f, center = Offset(p.xPx, p.yPx))
                }
            }

            // 2e. Leica / Apple Measure Center Optical Reticle
            val ringColor = when {
                !snapshot.isTracking -> AlertCrimson.copy(alpha = 0.75f)
                snapshot.isOrthogonallyAligned -> VerifiedEmerald
                snapshot.surfaceLocked -> LaserRedBright
                else -> Color.White.copy(alpha = 0.55f)
            }
            val reticleRadius = if (snapshot.surfaceLocked) 36f else 50f
            drawCircle(
                color = ringColor,
                radius = reticleRadius,
                center = center,
                style = Stroke(width = 3.2f)
            )
            val tickLen = 14f
            drawLine(ringColor, Offset(center.x - reticleRadius - tickLen, center.y), Offset(center.x - reticleRadius + 4f, center.y), 2.5f)
            drawLine(ringColor, Offset(center.x + reticleRadius - 4f, center.y), Offset(center.x + reticleRadius + tickLen, center.y), 2.5f)
            drawLine(ringColor, Offset(center.x, center.y - reticleRadius - tickLen), Offset(center.x, center.y - reticleRadius + 4f), 2.5f)
            drawLine(ringColor, Offset(center.x, center.y + reticleRadius - 4f), Offset(center.x, center.y + reticleRadius + tickLen), 2.5f)
            drawCircle(color = Color.White, radius = 5f, center = center)
        }

        // 3. Top Translucent Leica HUD: Single Mode Bar + Automatic Surface & Auto-Rect Telemetry
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xC9090A0D))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ArMeasureMode.entries.forEach { mode ->
                    val selected = selectedMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) LaserRed else Color.Transparent)
                            .clickable {
                                selectedMode = mode
                                controller.currentMode = mode
                                controller.requestClear()
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isArabic) mode.labelAr else mode.labelEn,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xD4090A0D))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (snapshot.isTracking) Icons.Rounded.GpsFixed else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (snapshot.isTracking && snapshot.surfaceLocked) VerifiedEmerald else AlertCrimson,
                        modifier = Modifier.size(15.dp)
                    )
                    val surfText = if (isArabic) snapshot.detectedSurface.labelAr else snapshot.detectedSurface.labelEn
                    Text(
                        text = when {
                            snapshot.errorMessage != null -> snapshot.errorMessage!!
                            !snapshot.isTracking -> if (isArabic) "فقدان التتبع — تم قفل الالتقاط" else "Tracking Lost — Locked"
                            snapshot.surfaceLocked -> "$surfText (${String.format("%.0f°", snapshot.surfaceTiltDeg)}) · ${if (snapshot.rawDepthSupported) "Raw Depth" else "ARCore"}"
                            else -> if (isArabic) "حرّك الكاميرا لمسح السطح..." else "Move slowly to detect plane..."
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (snapshot.livePolygonAreaM2 != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(VerifiedEmerald)
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = EngineeringCalc.formatArea(snapshot.livePolygonAreaM2!!, displayUnit),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (snapshot.persistentMeasurements.isNotEmpty() || capturedRects.isNotEmpty()) {
                    val totalSaved = snapshot.persistentMeasurements.size + capturedRects.size
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xD4090A0D))
                            .border(1.dp, LaserRedBright.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                            .clickable { showToolsSheet = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isArabic) "$totalSaved قياس" else "$totalSaved Saved",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Walking Drift Warning Banner OR Apple Measure 1-Tap Auto-Rectangle Capture Pill
            if (snapshot.driftWarningActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xE078350F))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (isArabic) {
                            String.format("مسافة المشي %.1f م — يُنصح بالتحقق بنقطة مرجعية لتفادي انحراف VIO", snapshot.walkedOdometryM)
                        } else {
                            String.format("Walked %.1f m — verify with tape/RTK to limit VIO drift", snapshot.walkedOdometryM)
                        },
                        color = Color.White,
                        fontSize = 11.sp
                    )
                }
            } else if (snapshot.suggestedPlaneExtentM != null && snapshot.surfaceLocked && snapshot.anchorCount == 0) {
                val (exW, exL) = snapshot.suggestedPlaneExtentM!!
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xD80A2540))
                        .border(1.dp, Color(0x9938BDF8), RoundedCornerShape(14.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            capturedRects = listOf(
                                CapturedRectRecord(
                                    id = "R-${capturedRects.size + 1}",
                                    lengthM = maxOf(exW, exL),
                                    widthM = minOf(exW, exL),
                                    areaM2 = exW * exL
                                )
                            ) + capturedRects
                            showToolsSheet = true
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.CropFree, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(15.dp))
                    Text(
                        text = if (isArabic) {
                            "قياس المستطيل تلقائياً: ${EngineeringCalc.formatLength(exW, displayUnit)} × ${EngineeringCalc.formatLength(exL, displayUnit)}"
                        } else {
                            "Auto-Measure Rect: ${EngineeringCalc.formatLength(exW, displayUnit)} × ${EngineeringCalc.formatLength(exL, displayUnit)}"
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // 4. Floating Leica / Apple Measure Live Metric Readout Pill
        val displayMetric = snapshot.previewDistanceM ?: snapshot.lastCompletedDistanceM
        if (displayMetric != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 148.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xEB090A0D))
                    .border(
                        width = 1.5.dp,
                        color = if (snapshot.isOrthogonallyAligned) VerifiedEmerald else LaserRedBright.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = EngineeringCalc.formatLength(displayMetric, displayUnit),
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 5. Bottom Control Deck (Save Station Bar + Pin + Leica Red '+' Capture + Bottom Sheet Trigger)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xDE090A0D))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val capturedWidth = snapshot.lastCompletedDistanceM
            if (selectedMode == ArMeasureMode.SIDEWALK_WIDTH && capturedWidth != null && capturedWidth > 0.05) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF14171E))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = stationInput,
                        onValueChange = { stationInput = it },
                        label = { Text(if (isArabic) "المحطة (م)" else "Station (m)", fontSize = 10.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val sta = stationInput.toDoubleOrNull() ?: suggestedNextStationM
                            val method = if (snapshot.rawDepthSupported) {
                                MeasurementMethod.ARCORE_RAW_DEPTH
                            } else {
                                MeasurementMethod.ARCORE_VIO
                            }
                            onSaveWidthStation(sta, capturedWidth, method)
                            controller.requestClear()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VerifiedEmerald, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isArabic) "حفظ ${EngineeringCalc.formatLength(capturedWidth, displayUnit)}" else "Save ${EngineeringCalc.formatLength(capturedWidth, displayUnit)}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { controller.requestUndo() },
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C2029))
                ) {
                    Icon(Icons.Rounded.Undo, contentDescription = "Undo", tint = Color.White, modifier = Modifier.size(20.dp))
                }

                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        controller.requestPersistActiveMeasurement()
                    },
                    enabled = snapshot.anchorCount >= 2,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (snapshot.anchorCount >= 2) VerifiedEmerald.copy(alpha = 0.25f) else Color(0xFF1C2029))
                ) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = "Pin Persistent 3D Measurement",
                        tint = if (snapshot.anchorCount >= 2) VerifiedEmerald else Color(0xFF6B7280),
                        modifier = Modifier.size(20.dp)
                    )
                }

                val canCapture = snapshot.isTracking && snapshot.surfaceLocked
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(3.dp, if (canCapture) Color.White else Color.White.copy(alpha = 0.3f), CircleShape)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(if (canCapture) LaserRed else Color(0xFF272B36))
                        .clickable(enabled = canCapture) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.requestPlacePoint()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (canCapture) Icons.Rounded.Add else Icons.Rounded.Lock,
                        contentDescription = "Add Spatial Anchor",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                IconButton(
                    onClick = { showToolsSheet = true },
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C2029))
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Measurements & Tools", tint = Color.White, modifier = Modifier.size(20.dp))
                }

                IconButton(
                    onClick = { controller.requestClear() },
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C2029))
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }

    // =========================================================================
    // ONE UI / APPLE MEASURE SLIDE-UP BOTTOM SHEET (History + Share + Laser)
    // =========================================================================
    if (showToolsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showToolsSheet = false },
            containerColor = pal.bgSurface,
            contentColor = pal.inkPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isArabic) "سجل القياسات والأدوات" else "Session Log & Instruments",
                        color = pal.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = {
                            val lines = buildString {
                                appendLine("Sumer Measure — AR Session Report")
                                snapshot.persistentMeasurements.forEach { pm ->
                                    appendLine("- ${pm.label}: ${EngineeringCalc.formatLength(pm.numericMeters, displayUnit)}")
                                }
                                capturedRects.forEach { r ->
                                    appendLine(
                                        "- ${r.id}: ${EngineeringCalc.formatLength(r.lengthM, displayUnit)} × " +
                                            "${EngineeringCalc.formatLength(r.widthM, displayUnit)} = ${EngineeringCalc.formatArea(r.areaM2, displayUnit)}"
                                    )
                                }
                                if (snapshot.persistentMeasurements.isEmpty() && capturedRects.isEmpty()) {
                                    appendLine("- Walked VIO Odometry: ${String.format("%.2f m", snapshot.walkedOdometryM)}")
                                }
                            }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Sumer Measure Report")
                                putExtra(Intent.EXTRA_TEXT, lines)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, if (isArabic) "مشاركة القياسات" else "Share Measurements"))
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isArabic) "مشاركة" else "Share", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Auto-Detected Rectangles History (Apple Measure style)
                if (capturedRects.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isArabic) "المستطيلات المقاسة تلقائياً (${capturedRects.size})" else "Auto-Measured Rectangles (${capturedRects.size})",
                            color = pal.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        capturedRects.forEach { r ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(pal.bgSubtle)
                                    .border(1.dp, pal.borderMain, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "${r.id} · ${EngineeringCalc.formatLength(r.lengthM, displayUnit)} × ${EngineeringCalc.formatLength(r.widthM, displayUnit)}",
                                        color = pal.inkPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = "${if (isArabic) "المساحة التقديرية:" else "Est. Area:"} ${EngineeringCalc.formatArea(r.areaM2, displayUnit)}",
                                        color = pal.verifiedEmerald,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                IconButton(onClick = { capturedRects = capturedRects.filterNot { it.id == r.id } }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = pal.inkMuted)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = pal.borderMain)
                }

                // Persistent 3D Spatial Anchors
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isArabic) "القياسات المثبتة مكانياً (${snapshot.persistentMeasurements.size})" else "Persistent 3D Anchors (${snapshot.persistentMeasurements.size})",
                        color = pal.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (snapshot.persistentMeasurements.isEmpty()) {
                        Text(
                            text = if (isArabic) {
                                "اضغط على زر الدبوس بعد قياس أي خط لإبقائه ثابتاً في الفضاء الثلاثي الأبعاد."
                            } else {
                                "Tap the Pin button after measuring a segment to keep it anchored in 3D space."
                            },
                            color = pal.inkMuted,
                            fontSize = 12.sp
                        )
                    } else {
                        snapshot.persistentMeasurements.forEach { pm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(pal.bgSubtle)
                                    .border(1.dp, pal.borderMain, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "${pm.label} · ${EngineeringCalc.formatLength(pm.numericMeters, displayUnit)}",
                                        color = pal.inkPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = if (pm.reliable) {
                                            if (isArabic) "مرساة مستقرة" else "Anchor stable"
                                        } else {
                                            if (isArabic) "تنبيه: المرساة غير موثوقة" else "Warning: anchor unstable"
                                        },
                                        color = if (pm.reliable) pal.verifiedEmerald else pal.warningAmber,
                                        fontSize = 11.sp
                                    )
                                }
                                Row {
                                    IconButton(onClick = { controller.toggleLockPersistent(pm.id) }) {
                                        Icon(
                                            imageVector = if (pm.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                            contentDescription = "Lock",
                                            tint = if (pm.locked) pal.verifiedEmerald else pal.inkSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { controller.deletePersistent(pm.id) },
                                        enabled = !pm.locked
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = pal.inkMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = pal.borderMain)

                // Bluetooth Laser Rangefinder Horizontal Projection (Leica DISTO / Bosch GLM)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isArabic) "إسقاط مقياس الليزر البلوتوث (Leica DISTO / Bosch GLM)" else "Bluetooth Laser Tilt-to-Horizontal Projection",
                        color = pal.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = laserSlopeInput,
                            onValueChange = { laserSlopeInput = it },
                            label = { Text(if (isArabic) "المائل (م)" else "Slope (m)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = laserTiltInput,
                            onValueChange = { laserTiltInput = it },
                            label = { Text(if (isArabic) "الميل (°)" else "Tilt (°)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val slopeVal = laserSlopeInput.toDoubleOrNull() ?: 0.0
                    val tiltRad = Math.toRadians(laserTiltInput.toDoubleOrNull() ?: 0.0)
                    val horizM = slopeVal * cos(tiltRad)
                    val deltaZ = slopeVal * sin(tiltRad)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(pal.bgSubtle)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "H = ${EngineeringCalc.formatLength(horizM, displayUnit)}",
                                color = pal.inkPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = String.format("ΔZ = %.3f m (±1.5 mm)", deltaZ),
                                color = pal.inkSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Button(
                            onClick = {
                                if (horizM > 0.05) {
                                    val sta = stationInput.toDoubleOrNull() ?: suggestedNextStationM
                                    onSaveWidthStation(sta, horizM, MeasurementMethod.BLUETOOTH_LASER)
                                    showToolsSheet = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = pal.accentLaser, contentColor = Color.White),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (isArabic) "حفظ كمحطة" else "Save Width", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Draws an Apple Measure-style floating rounded pill label directly on the 3D measurement line midpoint. */
private fun DrawScope.drawInlineDimensionPill(
    text: String,
    cx: Float,
    cy: Float,
    bgArgb: Int,
    strokeArgb: Int,
    textArgb: Int = 0xFFFFFFFF.toInt()
) {
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val textPaint = Paint().apply {
            isAntiAlias = true
            color = textArgb
            textSize = 30f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textWidth = textPaint.measureText(text)
        val padX = 22f
        val halfW = textWidth * 0.5f + padX
        val halfH = 22f
        val rect = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

        val bgPaint = Paint().apply {
            isAntiAlias = true
            color = bgArgb
            style = Paint.Style.FILL
        }
        val borderPaint = Paint().apply {
            isAntiAlias = true
            color = strokeArgb
            style = Paint.Style.STROKE
            strokeWidth = 2.6f
        }
        nc.drawRoundRect(rect, halfH, halfH, bgPaint)
        nc.drawRoundRect(rect, halfH, halfH, borderPaint)
        nc.drawText(text, cx, cy + 10f, textPaint)
    }
}
