package com.sumer.measure.ui.screens

import android.app.Activity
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PushPin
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sumer.measure.R
import com.sumer.measure.ar.ArCoreMeasurementController
import com.sumer.measure.ar.ArLiveSnapshot
import com.sumer.measure.engine.ArMeasureMode
import com.sumer.measure.engine.MeasurementMethod
import com.sumer.measure.ui.theme.AlertCrimson
import com.sumer.measure.ui.theme.LaserRed
import com.sumer.measure.ui.theme.LaserRedBright
import com.sumer.measure.ui.theme.SumerTheme
import com.sumer.measure.ui.theme.VerifiedEmerald
import com.sumer.measure.ui.theme.WarningAmber
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArCameraScreen(
    isArabic: Boolean,
    hasCameraPermission: Boolean,
    suggestedNextStationM: Double,
    onRequestCameraPermission: () -> Unit,
    onSaveWidthStation: (stationM: Double, widthM: Double, method: MeasurementMethod) -> Unit
) {
    val pal = SumerTheme.palette
    val context = LocalContext.current
    val activity = context as Activity
    var snapshot by remember { mutableStateOf(ArLiveSnapshot()) }
    var selectedMode by remember { mutableStateOf(ArMeasureMode.SIDEWALK_WIDTH) }
    var stationInput by remember(suggestedNextStationM) {
        mutableStateOf(String.format("%.2f", suggestedNextStationM))
    }

    // One UI / Apple Measure Slide-Up Bottom Sheet for Persistent Anchors & Laser Instruments
    var showToolsSheet by remember { mutableStateOf(false) }
    var laserSlopeInput by remember { mutableStateOf("2.150") }
    var laserTiltInput by remember { mutableStateOf("3.5") }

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
                            "يستخدم سومر ميجر كاميرا Galaxy S24 Ultra مع مستشعر العمق ARCore Depth للكشف التلقائي عن الأسطح وتثبيت المراسي المكانية بدقة."
                        } else {
                            "Sumer Measure uses your Galaxy S24 Ultra camera with ARCore Depth API for automatic plane snapping and persistent 3D spatial anchors."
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

        // 2. Leica / Apple Measure Vector Overlay (Persistent Anchors + Active Lines + Optical Reticle)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), 0f)

            // 2a. Render all PERSISTENT 3D anchored measurements (stay fixed in physical space!)
            snapshot.persistentMeasurements.forEach { pm ->
                val pPts = pm.projectedPoints
                val lineColor = if (pm.reliable) Color.White.copy(alpha = 0.9f) else WarningAmber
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
                pPts.forEach { pt ->
                    if (pt.visible) {
                        drawCircle(color = Color.White, radius = 11f, center = Offset(pt.xPx, pt.yPx))
                        drawCircle(color = if (pm.locked) VerifiedEmerald else LaserRedBright, radius = 5.5f, center = Offset(pt.xPx, pt.yPx))
                    }
                }
            }

            // 2b. Render active measurement lines
            val pts = snapshot.projectedAnchors
            for (i in 0 until pts.size - 1) {
                val p1 = pts[i]
                val p2 = pts[i + 1]
                if (p1.visible && p2.visible) {
                    drawLine(
                        color = Color.White,
                        start = Offset(p1.xPx, p1.yPx),
                        end = Offset(p2.xPx, p2.yPx),
                        strokeWidth = 6f
                    )
                }
            }
            // Live dashed rubber-band line from last anchor to center reticle
            if (pts.isNotEmpty() && pts.last().visible && snapshot.surfaceLocked) {
                val last = pts.last()
                drawLine(
                    color = LaserRedBright,
                    start = Offset(last.xPx, last.yPx),
                    end = center,
                    strokeWidth = 5f,
                    pathEffect = dashEffect
                )
            }
            // Active anchor endpoint dots
            for (p in pts) {
                if (p.visible) {
                    drawCircle(color = Color.White, radius = 14f, center = Offset(p.xPx, p.yPx))
                    drawCircle(color = LaserRedBright, radius = 7f, center = Offset(p.xPx, p.yPx))
                }
            }

            // 2c. Leica / Apple Measure Center Optical Reticle
            val ringColor = when {
                !snapshot.isTracking -> AlertCrimson.copy(alpha = 0.75f)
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
            // Precision crosshair ticks
            val tickLen = 14f
            drawLine(ringColor, Offset(center.x - reticleRadius - tickLen, center.y), Offset(center.x - reticleRadius + 4f, center.y), 2.5f)
            drawLine(ringColor, Offset(center.x + reticleRadius - 4f, center.y), Offset(center.x + reticleRadius + tickLen, center.y), 2.5f)
            drawLine(ringColor, Offset(center.x, center.y - reticleRadius - tickLen), Offset(center.x, center.y - reticleRadius + 4f), 2.5f)
            drawLine(ringColor, Offset(center.x, center.y + reticleRadius - 4f), Offset(center.x, center.y + reticleRadius + tickLen), 2.5f)
            drawCircle(color = Color.White, radius = 5f, center = center)
        }

        // 3. Top Translucent Leica HUD: Single Mode Bar + Automatic Surface & Drift Telemetry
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

            // Auto Surface Classification & Tracking Telemetry Strip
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
                        .padding(horizontal = 12.dp, vertical = 6.dp),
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
                            !snapshot.isTracking -> if (isArabic) "فقدان التتبع — تم قفل الالتقاط" else "Tracking Lost — Capture Locked"
                            snapshot.surfaceLocked -> "$surfText (${String.format("%.0f°", snapshot.surfaceTiltDeg)}) · ${if (snapshot.rawDepthSupported) "Raw Depth" else "ARCore"}"
                            else -> if (isArabic) "حرّك الكاميرا ببطء لمسح السطح..." else "Move slowly to detect plane..."
                        },
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Live Polygon Area or Persistent Anchor Count pill
                if (snapshot.livePolygonAreaM2 != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(VerifiedEmerald)
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = String.format("%.2f m²", snapshot.livePolygonAreaM2),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (snapshot.persistentMeasurements.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xD4090A0D))
                            .border(1.dp, LaserRedBright.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                            .clickable { showToolsSheet = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (isArabic) "${snapshot.persistentMeasurements.size} مثبت" else "${snapshot.persistentMeasurements.size} Pinned",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Walking Drift Warning Banner (> 15 m continuous AR walk) or Auto-Estimated Plane Extent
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
                            String.format("مسافة المشي %.1f م — يُنصح بالتحقق بنقطة مرجعية أو ليزر لتفادي انحراف VIO", snapshot.walkedOdometryM)
                        } else {
                            String.format("Walked %.1f m — verify with reference tape/RTK to limit VIO drift", snapshot.walkedOdometryM)
                        },
                        color = Color.White,
                        fontSize = 11.sp
                    )
                }
            } else if (snapshot.suggestedPlaneExtentM != null && snapshot.surfaceLocked) {
                val (exW, exL) = snapshot.suggestedPlaneExtentM!!
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xB8090A0D))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isArabic) {
                            String.format("تقدير السطح المكتشف: %.2f × %.2f م (≈ %.2f م²)", exW, exL, exW * exL)
                        } else {
                            String.format("Auto Plane Extent: %.2f × %.2f m (≈ %.2f m²)", exW, exL, exW * exL)
                        },
                        color = Color(0xFFD1D5DB),
                        fontSize = 10.sp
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
                    .border(1.5.dp, LaserRedBright.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = String.format("%.2f m", displayMetric),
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
                            text = if (isArabic) String.format("حفظ %.2f م", capturedWidth) else String.format("Save %.2f m", capturedWidth),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Primary 5-Action Optical Shutter Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Undo
                IconButton(
                    onClick = { controller.requestUndo() },
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C2029))
                ) {
                    Icon(Icons.Rounded.Undo, contentDescription = "Undo", tint = Color.White, modifier = Modifier.size(20.dp))
                }

                // Persist / Pin active measurement in 3D physical space
                IconButton(
                    onClick = { controller.requestPersistActiveMeasurement() },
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

                // Large Leica Laser-Red Circular '+' Capture Shutter (strictly locked when tracking lost)
                val canCapture = snapshot.isTracking && snapshot.surfaceLocked
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(3.dp, if (canCapture) Color.White else Color.White.copy(alpha = 0.3f), CircleShape)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(if (canCapture) LaserRed else Color(0xFF272B36))
                        .clickable(enabled = canCapture) { controller.requestPlacePoint() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (canCapture) Icons.Rounded.Add else Icons.Rounded.Lock,
                        contentDescription = "Add Spatial Anchor",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                // Open Slide-Up Bottom Sheet (Persistent Anchors + BLE Laser + Drift)
                IconButton(
                    onClick = { showToolsSheet = true },
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF1C2029))
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Tools & Anchors", tint = Color.White, modifier = Modifier.size(20.dp))
                }

                // Clear active anchors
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
    // ONE UI / APPLE MEASURE SLIDE-UP BOTTOM SHEET (Anchors + BLE Laser + Drift)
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
                Text(
                    text = if (isArabic) "أدوات القياس المكاني والليزر (Bottom Sheet)" else "Spatial Anchors & Survey Instruments",
                    color = pal.inkPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )

                // Section 1: Persistent 3D Spatial Anchors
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
                                "اضغط على زر التثبيت (الدبوس) بعد قياس أي خط لإبقائه ثابتاً في الفضاء الثلاثي الأبعاد."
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
                                        text = "${pm.label} · ${pm.valueText}",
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

                // Section 2: Bluetooth Laser Rangefinder Horizontal Projection (Leica DISTO / Bosch GLM)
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
                                text = String.format("H = %.3f m", horizM),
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

                HorizontalDivider(color = pal.borderMain)

                // Section 3: Long-Distance VIO Walking Telemetry
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isArabic) "مسافة التتبع المقطوعة (VIO Odometry)" else "Walked VIO Odometry",
                        color = pal.inkSecondary,
                        fontSize = 12.sp
                    )
                    Text(
                        text = String.format("%.2f m", snapshot.walkedOdometryM),
                        color = if (snapshot.driftWarningActive) pal.warningAmber else pal.inkPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}
