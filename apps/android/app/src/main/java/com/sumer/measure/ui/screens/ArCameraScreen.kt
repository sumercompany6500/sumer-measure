package com.sumer.measure.ui.screens

import android.app.Activity
import android.opengl.GLSurfaceView
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sumer.measure.ar.ArCoreMeasurementController
import com.sumer.measure.ar.ArLiveSnapshot
import com.sumer.measure.engine.ArMeasureMode
import com.sumer.measure.engine.MeasurementMethod
import com.sumer.measure.ui.theme.AlertCrimson
import com.sumer.measure.ui.theme.BorderSubtle
import com.sumer.measure.ui.theme.InkPrimary
import com.sumer.measure.ui.theme.InkSecondary
import com.sumer.measure.ui.theme.ObsidianBg
import com.sumer.measure.ui.theme.PrecisionAmber
import com.sumer.measure.ui.theme.SurfaceCard
import com.sumer.measure.ui.theme.SurveyBlue
import com.sumer.measure.ui.theme.VerifiedEmerald

@Composable
fun ArCameraScreen(
    isArabic: Boolean,
    hasCameraPermission: Boolean,
    suggestedNextStationM: Double,
    onRequestCameraPermission: () -> Unit,
    onSaveWidthStation: (stationM: Double, widthM: Double, method: MeasurementMethod) -> Unit
) {
    val context = LocalContext.current
    val activity = context as Activity
    var snapshot by remember { mutableStateOf(ArLiveSnapshot()) }
    var selectedMode by remember { mutableStateOf(ArMeasureMode.SIDEWALK_WIDTH) }
    var stationInput by remember(suggestedNextStationM) {
        mutableStateOf(String.format("%.2f", suggestedNextStationM))
    }

    if (!hasCameraPermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = SurfaceCard,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Straighten,
                        contentDescription = null,
                        tint = PrecisionAmber,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = if (isArabic) "تفعيل كاميرا الواقع المعزز (ARCore)" else "Enable ARCore Camera",
                        color = InkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) {
                            "يستخدم سومر ميجر كاميرا هاتف Galaxy S24 Ultra مع مستشعر العمق ARCore Depth لقياس عرض الأرصفة والمسافات بدقة."
                        } else {
                            "Sumer Measure uses your Galaxy S24 Ultra camera with ARCore Depth API to measure sidewalk widths and distances."
                        },
                        color = InkSecondary,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = onRequestCameraPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = PrecisionAmber, contentColor = ObsidianBg),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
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

        // 2. Apple Measure-Style Vector Overlay (Anchor Lines, Dots & Dynamic Reticle)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f), 0f)

            // Draw anchored measurement lines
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
                    color = PrecisionAmber,
                    start = Offset(last.xPx, last.yPx),
                    end = center,
                    strokeWidth = 5f,
                    pathEffect = dashEffect
                )
            }
            // Anchor endpoint dots
            for (p in pts) {
                if (p.visible) {
                    drawCircle(color = Color.White, radius = 14f, center = Offset(p.xPx, p.yPx))
                    drawCircle(color = PrecisionAmber, radius = 7f, center = Offset(p.xPx, p.yPx))
                }
            }

            // Center Precision Reticle (Apple Measure inspired)
            val ringColor = when {
                !snapshot.isTracking -> AlertCrimson.copy(alpha = 0.7f)
                snapshot.surfaceLocked -> PrecisionAmber
                else -> Color.White.copy(alpha = 0.55f)
            }
            drawCircle(
                color = ringColor,
                radius = if (snapshot.surfaceLocked) 38f else 52f,
                center = center,
                style = Stroke(width = 3.5f)
            )
            drawCircle(color = Color.White, radius = 5.5f, center = center)
        }

        // 3. Top Translucent HUD: Mode Switcher + Sensor Telemetry
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Mode pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xB80A0F17))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ArMeasureMode.entries.forEach { mode ->
                    val selected = selectedMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) PrecisionAmber else Color.Transparent)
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
                            color = if (selected) ObsidianBg else InkPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Sensor / Tracking Telemetry Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xCC0A0F17))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (snapshot.isTracking) Icons.Rounded.GpsFixed else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (snapshot.isTracking) VerifiedEmerald else AlertCrimson,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = when {
                            snapshot.errorMessage != null -> snapshot.errorMessage!!
                            !snapshot.isTracking -> if (isArabic) "تم قفل الالتقاط — حرك الهاتف لمسح السطح" else "Tracking Lost — Move slowly to scan"
                            snapshot.surfaceLocked -> "${snapshot.hitSourceLabel} • ${if (snapshot.rawDepthSupported) "Raw Depth" else "ARCore"}"
                            else -> if (isArabic) "جاري مسح السطح..." else "Scanning surface..."
                        },
                        color = InkPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (snapshot.livePolygonAreaM2 != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(VerifiedEmerald)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = String.format("%.2f m²", snapshot.livePolygonAreaM2),
                            color = ObsidianBg,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 4. Floating Apple-Measure Live Metric Readout Pill
        val displayMetric = snapshot.previewDistanceM ?: snapshot.lastCompletedDistanceM
        if (displayMetric != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 148.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xE60A0F17))
                    .border(1.dp, PrecisionAmber.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    text = String.format("%.2f m", displayMetric),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 5. Bottom Control Deck (Save Station Bar + Apple Measure Circular + Shutter)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xD90A0F17))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Save captured width directly to Sidewalk Station Schedule
            val capturedWidth = snapshot.lastCompletedDistanceM
            if (selectedMode == ArMeasureMode.SIDEWALK_WIDTH && capturedWidth != null && capturedWidth > 0.05) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = stationInput,
                        onValueChange = { stationInput = it },
                        label = { Text(if (isArabic) "المحطة (م)" else "Station (m)", fontSize = 11.sp) },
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
                        colors = ButtonDefaults.buttonColors(containerColor = VerifiedEmerald, contentColor = ObsidianBg),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isArabic) {
                                String.format("حفظ %.2f م", capturedWidth)
                            } else {
                                String.format("Save %.2f m", capturedWidth)
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Primary Shutter Deck
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Undo
                IconButton(
                    onClick = { controller.requestUndo() },
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(SurfaceCard)
                ) {
                    Icon(Icons.Rounded.Undo, contentDescription = "Undo", tint = InkPrimary)
                }

                // Large Apple Measure Circular '+' Shutter Button (locked when tracking lost)
                val canCapture = snapshot.isTracking && snapshot.surfaceLocked
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(3.dp, if (canCapture) Color.White else InkSecondary.copy(alpha = 0.4f), CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (canCapture) PrecisionAmber else SurfaceCard)
                        .clickable(enabled = canCapture) { controller.requestPlacePoint() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (canCapture) Icons.Rounded.Add else Icons.Rounded.Lock,
                        contentDescription = "Add Point",
                        tint = if (canCapture) ObsidianBg else InkSecondary,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // Clear
                IconButton(
                    onClick = { controller.requestClear() },
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(SurfaceCard)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear", tint = InkPrimary)
                }
            }
        }
    }
}
