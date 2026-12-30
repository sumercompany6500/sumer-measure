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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import com.sumer.measure.ar.DetectedSurfaceKind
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

/**
 * Sumer Measure v4.0 — Pure Apple Measure Full-Screen 3D Camera Experience.
 *
 * All 3D visuals (3D Oriented Reticle on floors/tables/walls, 3D measurement ribbons, 3D closed
 * polygons, 3D anchor pins, and Apple Measure surface scan dots) are rendered directly in OpenGL ES
 * world space by `ArCoreMeasurementController` + `Gl3dOverlayRenderer`.
 *
 * This Compose layer stays razor-clean: frustum-clipped dimension pills + minimal Apple Measure HUD.
 */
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
    var stationInput by remember(suggestedNextStationM) {
        mutableStateOf(String.format("%.2f", suggestedNextStationM))
    }
    var capturedRects by remember { mutableStateOf(listOf<CapturedRectRecord>()) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var laserSlopeInput by remember { mutableStateOf("2.150") }
    var laserTiltInput by remember { mutableStateOf("3.5") }

    // Tactile haptic snap feedback on orthogonal alignment or magnetic snap-to-close polygon
    var prevSnap by remember { mutableStateOf(false) }
    LaunchedEffect(snapshot.snapToCloseActive, snapshot.isOrthogonallyAligned) {
        val nowSnap = snapshot.snapToCloseActive || snapshot.isOrthogonallyAligned
        if (nowSnap && !prevSnap) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        prevSnap = nowSnap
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
                        text = if (isArabic) "تفعيل كاميرا القياس ثلاثي الأبعاد (ARCore)" else "Enable 3D ARCore Camera",
                        color = pal.inkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) {
                            "يستخدم سومر ميجر v4.0 خريطة العمق ثلاثية الأبعاد على Galaxy S24 Ultra لتوجيه العدسة تلقائياً على الجدران والأرضيات والأسطح المرتفعة."
                        } else {
                            "Sumer Measure v4.0 uses ARCore 3D Depth on Galaxy S24 Ultra to automatically orient the 3D reticle on walls, floors, and elevated surfaces."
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
        // 1. Live Real ARCore Camera + True 3D OpenGL ES Overlay (Reticle, 3D Lines, Polygons, Plane Dots)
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

        // 2. Crisp 3D-Frustum-Clipped Dimension Pills ONLY (lines & reticle are pure 3D OpenGL!)
        Canvas(modifier = Modifier.fillMaxSize()) {
            snapshot.screenLabels.forEach { lbl ->
                val text = when {
                    lbl.areaM2 != null -> EngineeringCalc.formatArea(lbl.areaM2, displayUnit)
                    lbl.isLive && lbl.orthogonalTag.isNotEmpty() ->
                        "${EngineeringCalc.formatLength(lbl.meters, displayUnit)} · ${lbl.orthogonalTag}"
                    else -> EngineeringCalc.formatLength(lbl.meters, displayUnit)
                }
                val bgArgb = when {
                    lbl.isClosedShape -> 0xEA059669.toInt()
                    lbl.isLive -> 0xEC090A0D.toInt()
                    else -> 0xF0FFFFFF.toInt()
                }
                val strokeArgb = when {
                    lbl.isClosedShape -> 0xFF34D399.toInt()
                    lbl.isLive && lbl.isOrthogonal -> 0xFF10B981.toInt()
                    lbl.isLive -> 0xFFEF4444.toInt()
                    lbl.isLocked -> 0xFF059669.toInt()
                    else -> 0xFFD92D20.toInt()
                }
                val textArgb = if (lbl.isLive || lbl.isClosedShape) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()
                drawFrustumDimensionPill(
                    text = text,
                    cx = lbl.xPx,
                    cy = lbl.yPx - 18f,
                    bgArgb = bgArgb,
                    strokeArgb = strokeArgb,
                    textArgb = textArgb
                )
            }
        }

        // 3. Minimal Apple Measure Top Bar: [Undo/Clear] — [Auto Surface Pill] — [Tools/History]
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Undo & Clear compact pills
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = { controller.requestUndo() },
                        enabled = snapshot.anchorCount > 0,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xC9090A0D))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    ) {
                        Icon(
                            Icons.Rounded.Undo,
                            contentDescription = "Undo",
                            tint = if (snapshot.anchorCount > 0) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (snapshot.anchorCount > 0) {
                        IconButton(
                            onClick = { controller.requestClear() },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xC9090A0D))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Auto Surface Detection Pill (Floor / Vertical Wall / Elevated Surface + Height)
                val dotColor = when {
                    !snapshot.isTracking -> AlertCrimson
                    snapshot.snapToCloseActive -> VerifiedEmerald
                    snapshot.detectedSurface == DetectedSurfaceKind.WALL_VERTICAL -> Color(0xFF38BDF8)
                    snapshot.detectedSurface == DetectedSurfaceKind.ELEVATED_SURFACE -> WarningAmber
                    snapshot.surfaceLocked -> VerifiedEmerald
                    else -> Color(0xFF9CA3AF)
                }
                val surfaceTitle = when {
                    snapshot.errorMessage != null -> snapshot.errorMessage!!
                    !snapshot.isTracking -> if (isArabic) "حرّك الهاتف لمسح المكان" else "Move phone to scan"
                    snapshot.snapToCloseActive -> if (isArabic) "اضغط + لإغلاق الشكل وحساب المساحة" else "Tap + to close shape & area"
                    snapshot.detectedSurface == DetectedSurfaceKind.ELEVATED_SURFACE && snapshot.elevatedHeightAboveFloorM != null -> {
                        val hStr = EngineeringCalc.formatLength(snapshot.elevatedHeightAboveFloorM!!, displayUnit)
                        if (isArabic) "سطح مرتفع (+$hStr)" else "Elevated (+$hStr)"
                    }
                    snapshot.detectedSurface == DetectedSurfaceKind.INCLINED_SURFACE -> {
                        if (isArabic) "سطح مائل (${String.format("%.0f°", snapshot.surfaceTiltDeg)})" else "Slope (${String.format("%.0f°", snapshot.surfaceTiltDeg)})"
                    }
                    snapshot.surfaceLocked -> {
                        val base = if (isArabic) snapshot.detectedSurface.labelAr else snapshot.detectedSurface.labelEn
                        if (snapshot.planeLockedActive) "$base · ${if (isArabic) "مقفل" else "Locked"}" else base
                    }
                    else -> if (isArabic) "جاري مسح السطح..." else "Scanning surface..."
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xD6090A0D))
                        .border(1.dp, dotColor.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = surfaceTitle,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                // Session Log / Share / Laser Bottom Sheet Trigger
                val savedCount = snapshot.persistentMeasurements.size + capturedRects.size
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xC9090A0D))
                        .border(
                            width = 1.dp,
                            color = if (savedCount > 0) LaserRedBright.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.14f),
                            shape = CircleShape
                        )
                        .clickable { showToolsSheet = true }
                        .padding(horizontal = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.Tune, contentDescription = "History & Tools", tint = Color.White, modifier = Modifier.size(17.dp))
                        if (savedCount > 0) {
                            Text(text = "$savedCount", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Secondary Contextual Banner: Drift Warning OR Apple Measure 1-Tap Auto-Rectangle Capture
            if (snapshot.driftWarningActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xDC78350F))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (isArabic) {
                            String.format("مسافة المشي %.1f م — يُنصح بالتحقق بمرجع لتفادي انحراف VIO", snapshot.walkedOdometryM)
                        } else {
                            String.format("Walked %.1f m — verify with reference to limit VIO drift", snapshot.walkedOdometryM)
                        },
                        color = Color.White,
                        fontSize = 11.sp
                    )
                }
            } else if (snapshot.suggestedPlaneExtentM != null && snapshot.surfaceLocked && snapshot.anchorCount == 0) {
                val (exW, exL) = snapshot.suggestedPlaneExtentM!!
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xD60A2540))
                            .border(1.dp, Color(0x9938BDF8), RoundedCornerShape(16.dp))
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
                                "مستطيل مكتشف: ${EngineeringCalc.formatLength(exW, displayUnit)} × ${EngineeringCalc.formatLength(exL, displayUnit)}"
                            } else {
                                "Auto Rect: ${EngineeringCalc.formatLength(exW, displayUnit)} × ${EngineeringCalc.formatLength(exL, displayUnit)}"
                            },
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 4. Minimal Floating Bottom Control Deck (Save to Survey Bar + Single Iconic '+' Shutter + Pin 3D)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact Live Summary Chip (Active Total Length & Area when measuring multi-point shape)
            if (snapshot.anchorCount >= 2 || snapshot.previewDistanceM != null) {
                val primaryText = when {
                    snapshot.livePolygonAreaM2 != null ->
                        "${EngineeringCalc.formatArea(snapshot.livePolygonAreaM2!!, displayUnit)}  ·  ${EngineeringCalc.formatLength(snapshot.totalActiveLengthM, displayUnit)}"
                    snapshot.previewDistanceM != null ->
                        EngineeringCalc.formatLength(snapshot.previewDistanceM!!, displayUnit)
                    snapshot.lastCompletedDistanceM != null ->
                        EngineeringCalc.formatLength(snapshot.lastCompletedDistanceM!!, displayUnit)
                    else -> ""
                }
                if (primaryText.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xDE090A0D))
                            .border(
                                width = 1.dp,
                                color = if (snapshot.snapToCloseActive || snapshot.isOrthogonallyAligned) VerifiedEmerald else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(22.dp)
                            )
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = primaryText,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 1-Tap Save Measured Distance Directly to Sidewalk Survey Station Schedule
            val completedM = snapshot.lastCompletedDistanceM
            if (completedM != null && completedM > 0.05) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xE0111318))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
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
                            val method = if (snapshot.depthApiSupported || snapshot.rawDepthSupported) {
                                MeasurementMethod.ARCORE_RAW_DEPTH
                            } else {
                                MeasurementMethod.ARCORE_VIO
                            }
                            onSaveWidthStation(sta, completedM, method)
                            controller.requestClear()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = VerifiedEmerald, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isArabic) "حفظ للذرعة" else "Save",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Iconic Apple Measure Shutter Row: [Spacer] — [Large '+' Capture] — [Pin 3D Shape]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.size(48.dp))

                val canCapture = snapshot.isTracking && snapshot.surfaceLocked
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .border(3.dp, if (canCapture) Color.White else Color.White.copy(alpha = 0.35f), CircleShape)
                        .padding(5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                !canCapture -> Color(0xCC272B36)
                                snapshot.snapToCloseActive -> VerifiedEmerald
                                else -> LaserRed
                            }
                        )
                        .clickable(enabled = canCapture) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.requestPlacePoint()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            !canCapture -> Icons.Rounded.Lock
                            snapshot.snapToCloseActive -> Icons.Rounded.Check
                            else -> Icons.Rounded.Add
                        },
                        contentDescription = "Add Point",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // Pin current completed line in 3D space and start a brand-new separate line!
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        controller.requestPersistActiveMeasurement()
                    },
                    enabled = snapshot.anchorCount >= 2,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (snapshot.anchorCount >= 2) Color(0xE0059669) else Color(0xAA090A0D))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = "Pin 3D Measurement",
                        tint = if (snapshot.anchorCount >= 2) Color.White else Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }

    // =========================================================================
    // ONE UI / APPLE MEASURE SLIDE-UP BOTTOM SHEET (Saved 3D Shapes + Share + Laser)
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
                        text = if (isArabic) "القياسات المثبتة والأدوات" else "Saved 3D Measurements & Tools",
                        color = pal.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = {
                            val lines = buildString {
                                appendLine("Sumer Measure v4.0 — 3D AR Report")
                                snapshot.persistentMeasurements.forEach { pm ->
                                    val detail = if (pm.areaM2 != null) {
                                        "${EngineeringCalc.formatArea(pm.areaM2, displayUnit)} (P=${EngineeringCalc.formatLength(pm.totalLengthM, displayUnit)})"
                                    } else {
                                        EngineeringCalc.formatLength(pm.totalLengthM, displayUnit)
                                    }
                                    appendLine("- ${pm.label}: $detail")
                                }
                                capturedRects.forEach { r ->
                                    appendLine(
                                        "- ${r.id}: ${EngineeringCalc.formatLength(r.lengthM, displayUnit)} × " +
                                            "${EngineeringCalc.formatLength(r.widthM, displayUnit)} = ${EngineeringCalc.formatArea(r.areaM2, displayUnit)}"
                                    )
                                }
                            }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Sumer Measure 3D Report")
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

                // Persistent 3D Lines & Closed Polygons
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isArabic) "الأشكال والخطوط المثبتة 3D (${snapshot.persistentMeasurements.size})" else "Persistent 3D Shapes (${snapshot.persistentMeasurements.size})",
                        color = pal.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (snapshot.persistentMeasurements.isEmpty()) {
                        Text(
                            text = if (isArabic) {
                                "أغلق أي مضلع بالعودة للنقطة الأولى أو اضغط على زر التثبيت (الدبوس) لإبقاء الخط ثابتاً في الفضاء 3D."
                            } else {
                                "Close any shape by returning to Point 1 or tap Pin to keep lines anchored in 3D space."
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
                                        text = if (pm.areaM2 != null) {
                                            "${pm.label} · ${EngineeringCalc.formatArea(pm.areaM2, displayUnit)}"
                                        } else {
                                            "${pm.label} · ${EngineeringCalc.formatLength(pm.totalLengthM, displayUnit)}"
                                        },
                                        color = pal.inkPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = if (pm.isClosedPolygon) {
                                            "${if (isArabic) "المحيط:" else "Perimeter:"} ${EngineeringCalc.formatLength(pm.totalLengthM, displayUnit)}"
                                        } else {
                                            if (pm.reliable) (if (isArabic) "مرساة 3D مستقرة" else "3D anchor stable")
                                            else (if (isArabic) "تنبيه استقرار" else "Relocalizing...")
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
                                    IconButton(onClick = { controller.deletePersistent(pm.id) }, enabled = !pm.locked) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = pal.inkMuted)
                                    }
                                }
                            }
                        }
                    }
                }

                if (capturedRects.isNotEmpty()) {
                    HorizontalDivider(color = pal.borderMain)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isArabic) "المستطيلات المكتشفة تلقائياً (${capturedRects.size})" else "Auto-Detected Rectangles (${capturedRects.size})",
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
                                        text = EngineeringCalc.formatArea(r.areaM2, displayUnit),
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
                }

                HorizontalDivider(color = pal.borderMain)

                // Bluetooth Laser Rangefinder Horizontal Projection (Leica DISTO / Bosch GLM)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isArabic) "إسقاط مقياس الليزر البلوتوث (Leica DISTO / Bosch GLM)" else "Bluetooth Laser Projection",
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

private fun DrawScope.drawFrustumDimensionPill(
    text: String,
    cx: Float,
    cy: Float,
    bgArgb: Int,
    strokeArgb: Int,
    textArgb: Int
) {
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val textPaint = Paint().apply {
            isAntiAlias = true
            color = textArgb
            textSize = 31f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val textWidth = textPaint.measureText(text)
        val halfW = textWidth * 0.5f + 22f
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
        nc.drawText(text, cx, cy + 10.5f, textPaint)
    }
}
