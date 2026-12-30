package com.sumer.measure.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Engineering
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.ExclusionModel
import com.sumer.measure.engine.SidewalkStationModel
import com.sumer.measure.engine.SidewalkSummary
import com.sumer.measure.ui.theme.SumerTheme

@Composable
fun SidewalkStationsScreen(
    isArabic: Boolean,
    stations: List<SidewalkStationModel>,
    exclusions: List<ExclusionModel>,
    summary: SidewalkSummary,
    onOpenArCapture: () -> Unit,
    onAddManualStation: (Double, Double, String) -> Unit,
    onDeleteStation: (Long) -> Unit,
    onToggleExclusion: (Long, Boolean) -> Unit
) {
    val pal = SumerTheme.palette
    var manualSta by remember(stations) {
        mutableStateOf(String.format("%.2f", (stations.maxOfOrNull { it.stationM } ?: 0.0) + 5.0))
    }
    var manualWidth by remember { mutableStateOf("1.65") }
    var manualNote by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(pal.bgCanvas),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Simplified 2-Card Swiss Industrial Hero KPI Strip (Zero Clutter!)
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = pal.bgSurface,
                    modifier = Modifier.weight(1f).border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isArabic) "الطول الكلي" else "Total Length",
                                color = pal.inkSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isArabic) "${stations.size} محطة" else "${stations.size} STA",
                                color = pal.inkMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(pal.bgSubtle)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = String.format("%.2f m", summary.totalLengthM),
                            color = pal.inkPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isArabic) "مسار متغير التباعد" else "Variable spacing",
                            color = pal.inkMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = pal.bgSurface,
                    modifier = Modifier.weight(1f).border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isArabic) "المساحة الصافية" else "Net Area",
                                color = pal.inkSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(pal.accentLaser)
                            )
                        }
                        Text(
                            text = String.format("%.2f m²", summary.netAreaM2),
                            color = pal.inkPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = String.format("%.2f - %.2f m²", summary.grossAreaM2, summary.approvedExclusionM2),
                            color = pal.accentLaser,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Primary CTA: Leica Laser-Red ARCore Capture
        item {
            Button(
                onClick = onOpenArCapture,
                colors = ButtonDefaults.buttonColors(containerColor = pal.accentLaser, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "قياس عرض المحطة القادمة بالكاميرا (ARCore)" else "Capture Next Width with ARCore",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }

        // Quick manual station entry
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = pal.bgSurface,
                modifier = Modifier.fillMaxWidth().border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isArabic) "إدراج محطة يدوية (تباعد متغير)" else "Add Manual Station (Variable Spacing)",
                        color = pal.inkPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = manualSta,
                            onValueChange = { manualSta = it },
                            label = { Text(if (isArabic) "المحطة (م)" else "Station (m)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = manualWidth,
                            onValueChange = { manualWidth = it },
                            label = { Text(if (isArabic) "العرض (م)" else "Width (m)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = manualNote,
                            onValueChange = { manualNote = it },
                            label = { Text(if (isArabic) "ملاحظة التغير" else "Boundary note", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val s = manualSta.toDoubleOrNull() ?: return@Button
                                val w = manualWidth.toDoubleOrNull() ?: return@Button
                                onAddManualStation(s, w, manualNote)
                                manualNote = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = pal.inkPrimary, contentColor = pal.bgSurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        }
                    }
                }
            }
        }

        // Station list
        item {
            Text(
                text = if (isArabic) "جدول المحطات (${stations.size})" else "Station Schedule (${stations.size})",
                color = pal.inkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        items(stations, key = { it.id }) { st ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = pal.bgSurface,
                modifier = Modifier.fillMaxWidth().border(1.dp, pal.borderMain, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = EngineeringCalc.formatStation(st.stationM),
                                color = pal.accentLaser,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = String.format("%.2f m", st.widthM),
                                color = pal.inkPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        Text(
                            text = "${if (isArabic) st.method.labelAr else st.method.labelEn}${if (st.note.isNotBlank()) " · ${st.note}" else ""}",
                            color = pal.inkSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = { onDeleteStation(st.id) }, enabled = stations.size > 2) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = pal.inkMuted)
                    }
                }
            }
        }

        // Exclusions Section
        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isArabic) "الاستقطاعات والفتحات" else "Exclusions & Deductions",
                color = pal.inkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
        items(exclusions, key = { it.id }) { ex ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = pal.bgSurface,
                modifier = Modifier.fillMaxWidth().border(1.dp, pal.borderMain, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (isArabic) ex.labelAr else ex.labelEn,
                            color = pal.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = String.format("-%.3f m²", ex.areaM2),
                            color = pal.accentLaser,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = { onToggleExclusion(ex.id, !ex.engineerApproved) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (ex.engineerApproved) {
                                if (isArabic) "معتمد" else "Approved"
                            } else {
                                if (isArabic) "اعتماد" else "Approve"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (ex.engineerApproved) pal.verifiedEmerald else pal.warningAmber
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SmartPlanScreen(
    isArabic: Boolean,
    stations: List<SidewalkStationModel>,
    summary: SidewalkSummary
) {
    val pal = SumerTheme.palette
    Column(
        modifier = Modifier.fillMaxSize().background(pal.bgCanvas).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isArabic) "المخطط الهندسي الذكي (CAD 2D)" else "Architectural 2D CAD Plan",
                color = pal.inkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = String.format("L = %.2f m", summary.totalLengthM),
                color = pal.accentLaser,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(pal.accentLaserSoft)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Upgraded Swiss CAD 2D Blueprint Canvas with Architectural Grid, Arrowheads & Dimension Labels
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = pal.cadBg,
            modifier = Modifier
                .fillMaxWidth()
                .height(315.dp)
                .border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                val sorted = stations.sortedBy { it.stationM }
                if (sorted.size < 2) return@Canvas

                // 1. Minor/Major CAD Drafting Grid
                val step = 28f
                var gx = 0f
                var idx = 0
                while (gx <= size.width) {
                    drawLine(
                        color = if (idx % 4 == 0) pal.cadGridMajor else pal.cadGridMinor,
                        start = Offset(gx, 0f),
                        end = Offset(gx, size.height),
                        strokeWidth = if (idx % 4 == 0) 1.3f else 0.7f
                    )
                    gx += step
                    idx++
                }
                var gy = 0f
                idx = 0
                while (gy <= size.height) {
                    drawLine(
                        color = if (idx % 4 == 0) pal.cadGridMajor else pal.cadGridMinor,
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = if (idx % 4 == 0) 1.3f else 0.7f
                    )
                    gy += step
                    idx++
                }

                val padL = 22f
                val padR = 22f
                val drawW = (size.width - padL - padR).coerceAtLeast(10f)
                val minS = sorted.first().stationM
                val maxS = sorted.last().stationM
                val spanS = (maxS - minS).coerceAtLeast(1.0)
                val maxW = (sorted.maxOfOrNull { it.widthM } ?: 2.0).coerceAtLeast(1.0) + 0.65

                val baseY = size.height - 62f
                val drawH = size.height - 108f
                fun sx(s: Double) = padL + ((s - minS) / spanS).toFloat() * drawW
                fun sy(w: Double) = baseY - (w / maxW).toFloat() * drawH

                // 2. Sidewalk Filled Polygon + Architectural Outline
                val poly = Path().apply {
                    moveTo(sx(sorted.first().stationM), baseY)
                    sorted.forEach { lineTo(sx(it.stationM), baseY) }
                    sorted.reversed().forEach { lineTo(sx(it.stationM), sy(it.widthM)) }
                    close()
                }
                drawPath(poly, color = pal.cadStroke.copy(alpha = 0.08f))
                drawPath(poly, color = pal.cadStroke, style = Stroke(width = 4f))

                // 3. Curbstone Baseline
                drawLine(
                    color = pal.cadStroke,
                    start = Offset(sx(minS), baseY),
                    end = Offset(sx(maxS), baseY),
                    strokeWidth = 6f
                )

                val textPaint = Paint().apply {
                    isAntiAlias = true
                    color = pal.inkPrimary.toArgb()
                    textSize = 23f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val subPaint = Paint().apply {
                    isAntiAlias = true
                    color = pal.inkSecondary.toArgb()
                    textSize = 20f
                    typeface = Typeface.MONOSPACE
                    textAlign = Paint.Align.CENTER
                }

                // 4. Vertical CAD Width Dimension Lines with Arrowheads & Target Handles
                sorted.forEachIndexed { sIdx, st ->
                    val x = sx(st.stationM)
                    val y = sy(st.widthM)
                    // Leica-red vertical dimension line
                    drawLine(
                        color = pal.cadDim.copy(alpha = 0.78f),
                        start = Offset(x, baseY - 4f),
                        end = Offset(x, y + 10f),
                        strokeWidth = 2.4f
                    )
                    // Top arrowhead pointing up
                    val arrowTop = Path().apply {
                        moveTo(x, y + 8f)
                        lineTo(x - 6f, y + 19f)
                        lineTo(x + 6f, y + 19f)
                        close()
                    }
                    drawPath(arrowTop, color = pal.cadDim)

                    // Swiss precision target handle
                    drawCircle(color = pal.cadBg, radius = 9f, center = Offset(x, y))
                    drawCircle(color = pal.cadDim, radius = 9f, center = Offset(x, y), style = Stroke(width = 3f))
                    drawCircle(color = pal.cadDim, radius = 3f, center = Offset(x, y))

                    // Baseline tick mark
                    drawLine(pal.cadStroke, Offset(x, baseY - 6f), Offset(x, baseY + 10f), 2.5f)

                    // Render width & station labels cleanly (avoid overlapping adjacent stations)
                    val showLabel = sorted.size <= 7 || sIdx == 0 || sIdx == sorted.lastIndex || sIdx % 2 == 0
                    if (showLabel) {
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText(String.format("%.2f", st.widthM), x, y - 16f, textPaint)
                            canvas.nativeCanvas.drawText(EngineeringCalc.formatStation(st.stationM), x, baseY + 28f, subPaint)
                        }
                    }
                }

                // 5. Overall Bottom CAD Corridor Length Dimension Arrow Bar (L = 90.00 m)
                val dimY = size.height - 14f
                val xStart = sx(minS)
                val xEnd = sx(maxS)
                drawLine(pal.inkSecondary, Offset(xStart, baseY + 34f), Offset(xStart, dimY + 4f), 1.8f)
                drawLine(pal.inkSecondary, Offset(xEnd, baseY + 34f), Offset(xEnd, dimY + 4f), 1.8f)
                drawLine(pal.inkSecondary, Offset(xStart + 6f, dimY), Offset(xEnd - 6f, dimY), 2.4f)

                // Left & Right arrowheads
                val arrowL = Path().apply {
                    moveTo(xStart, dimY)
                    lineTo(xStart + 12f, dimY - 5f)
                    lineTo(xStart + 12f, dimY + 5f)
                    close()
                }
                val arrowR = Path().apply {
                    moveTo(xEnd, dimY)
                    lineTo(xEnd - 12f, dimY - 5f)
                    lineTo(xEnd - 12f, dimY + 5f)
                    close()
                }
                drawPath(arrowL, color = pal.inkSecondary)
                drawPath(arrowR, color = pal.inkSecondary)

                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawText(
                        String.format("TOTAL L = %.2f m  |  NET = %.2f m²", summary.totalLengthM, summary.netAreaM2),
                        (xStart + xEnd) / 2f,
                        dimY - 8f,
                        textPaint
                    )
                }
            }
        }

        // Interval Breakdown Cards
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(summary.intervals) { iv ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = pal.bgSurface,
                    modifier = Modifier.fillMaxWidth().border(1.dp, pal.borderMain, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${iv.startLabel} → ${iv.endLabel}  (L=${String.format("%.2f", iv.lengthM)} m)",
                                color = pal.inkPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = String.format("((%.2f + %.2f) / 2) × %.2f", iv.w1, iv.w2, iv.lengthM),
                                color = pal.inkSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = String.format("%.2f m²", iv.areaM2),
                            color = pal.verifiedEmerald,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BoqAndQcScreen(
    isArabic: Boolean,
    summary: SidewalkSummary
) {
    val pal = SumerTheme.palette
    var calExpected by remember { mutableStateOf("2.000") }
    var calMeasured by remember { mutableStateOf("2.006") }
    var calResultText by remember { mutableStateOf<String?>(null) }
    var calPassed by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(pal.bgCanvas),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pre-session Reference Calibration Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = pal.bgSurface,
                modifier = Modifier.fillMaxWidth().border(1.dp, pal.borderMain, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Verified, contentDescription = null, tint = pal.verifiedEmerald)
                        Text(
                            text = if (isArabic) "فحص معايرة المسافة المرجعية (QC)" else "Reference Calibration Check (QC)",
                            color = pal.inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = calExpected,
                            onValueChange = { calExpected = it },
                            label = { Text(if (isArabic) "المرجعي (م)" else "Expected (m)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = calMeasured,
                            onValueChange = { calMeasured = it },
                            label = { Text(if (isArabic) "المقاس (م)" else "Measured (m)", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            val exp = calExpected.toDoubleOrNull() ?: 2.0
                            val meas = calMeasured.toDoubleOrNull() ?: 2.0
                            val err = EngineeringCalc.calibrationErrorPct(exp, meas)
                            calPassed = err <= 1.5
                            calResultText = if (calPassed) {
                                String.format("PASS — %.2f%% <= 1.50%%", err)
                            } else {
                                String.format("FAIL — %.2f%% > 1.50%%", err)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = pal.inkPrimary, contentColor = pal.bgSurface),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isArabic) "تحقق من الدقة" else "Verify Calibration", fontWeight = FontWeight.Bold)
                    }
                    calResultText?.let { txt ->
                        Text(
                            text = txt,
                            color = if (calPassed) pal.verifiedEmerald else pal.accentLaser,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // All 20 Construction BOQ Modules automatically derived from measured quantities
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Engineering, contentDescription = null, tint = pal.accentLaser)
                Text(
                    text = if (isArabic) "كتالوج الكميات الهندسية (20 بنداً)" else "Construction Quantity Modules (20)",
                    color = pal.inkPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }

        items(EngineeringCalc.BOQ_CATALOG) { mod ->
            val netQty = EngineeringCalc.computeBoqNet(
                module = mod,
                netAreaM2 = summary.netAreaM2,
                totalLengthM = summary.totalLengthM,
                thicknessM = if (mod.defaultThicknessM > 0) mod.defaultThicknessM else 0.15,
                wastePct = mod.defaultWastePct
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = pal.bgSurface,
                modifier = Modifier.fillMaxWidth().border(1.dp, pal.borderMain, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) mod.nameAr else mod.nameEn,
                            color = pal.inkPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "${mod.code} · +${mod.defaultWastePct}% waste",
                            color = pal.inkSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = String.format("%.2f %s", netQty, mod.unit),
                        color = pal.accentLaser,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}
