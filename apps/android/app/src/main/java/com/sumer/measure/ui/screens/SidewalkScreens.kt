package com.sumer.measure.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.ExclusionModel
import com.sumer.measure.engine.MeasurementMethod
import com.sumer.measure.engine.SidewalkStationModel
import com.sumer.measure.engine.SidewalkSummary
import com.sumer.measure.ui.theme.AlertCrimson
import com.sumer.measure.ui.theme.BorderSubtle
import com.sumer.measure.ui.theme.InkPrimary
import com.sumer.measure.ui.theme.InkSecondary
import com.sumer.measure.ui.theme.ObsidianBg
import com.sumer.measure.ui.theme.PrecisionAmber
import com.sumer.measure.ui.theme.SurfaceCard
import com.sumer.measure.ui.theme.SurfaceElevated
import com.sumer.measure.ui.theme.SurveyBlue
import com.sumer.measure.ui.theme.VerifiedEmerald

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
    var manualSta by remember(stations) {
        mutableStateOf(String.format("%.2f", (stations.maxOfOrNull { it.stationM } ?: 0.0) + 5.0))
    }
    var manualWidth by remember { mutableStateOf("1.65") }
    var manualNote by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // KPI Summary Strip (clean 2x2 S24 Ultra cards)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricCard(
                        title = if (isArabic) "الطول الكلي" else "Total Length",
                        value = String.format("%.2f m", summary.totalLengthM),
                        accent = SurveyBlue,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = if (isArabic) "المساحة الصافية" else "Net Billable Area",
                        value = String.format("%.2f m²", summary.netAreaM2),
                        accent = VerifiedEmerald,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricCard(
                        title = if (isArabic) "المساحة الإجمالية" else "Gross Area",
                        value = String.format("%.2f m²", summary.grossAreaM2),
                        accent = InkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    MetricCard(
                        title = if (isArabic) "الاستقطاعات المعتمدة" else "Exclusions",
                        value = String.format("-%.2f m²", summary.approvedExclusionM2),
                        accent = AlertCrimson,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Primary CTA: Measure next width with ARCore Camera
        item {
            Button(
                onClick = onOpenArCapture,
                colors = ButtonDefaults.buttonColors(containerColor = PrecisionAmber, contentColor = ObsidianBg),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(54.dp)
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isArabic) "قياس عرض المحطة القادمة بالكاميرا (ARCore)" else "Capture Next Width with ARCore Camera",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }

        // Quick manual station entry
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isArabic) "إدراج محطة يدوية (تباعد متغير)" else "Add Manual Station (Variable Spacing)",
                        color = InkPrimary,
                        fontWeight = FontWeight.SemiBold,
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
                            colors = ButtonDefaults.buttonColors(containerColor = SurveyBlue, contentColor = ObsidianBg),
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
                color = InkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        items(stations, key = { it.id }) { st ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceCard,
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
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
                                color = SurveyBlue,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = String.format("%.2f m", st.widthM),
                                color = InkPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        Text(
                            text = "${if (isArabic) st.method.labelAr else st.method.labelEn}${if (st.note.isNotBlank()) " • ${st.note}" else ""}",
                            color = InkSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = { onDeleteStation(st.id) }, enabled = stations.size > 2) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = InkSecondary)
                    }
                }
            }
        }

        // Exclusions Section
        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isArabic) "الاستقطاعات المعتمدة" else "Exclusions & Deductions",
                color = InkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        items(exclusions, key = { it.id }) { ex ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceCard,
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (isArabic) ex.labelAr else ex.labelEn,
                            color = InkPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = String.format("-%.3f m²", ex.areaM2),
                            color = AlertCrimson,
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
                            color = if (ex.engineerApproved) VerifiedEmerald else PrecisionAmber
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
    Column(
        modifier = Modifier.fillMaxSize().background(ObsidianBg).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = if (isArabic) "المخطط الهندسي الذكي ثنائي الأبعاد" else "Smart 2D Engineering Plan",
            color = InkPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceCard,
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                val sorted = stations.sortedBy { it.stationM }
                if (sorted.size < 2) return@Canvas
                val minS = sorted.first().stationM
                val maxS = sorted.last().stationM
                val spanS = (maxS - minS).coerceAtLeast(1.0)
                val maxW = (sorted.maxOfOrNull { it.widthM } ?: 2.0).coerceAtLeast(1.0) + 0.5

                val baseY = size.height - 28f
                val drawH = size.height - 64f
                fun sx(s: Double) = ((s - minS) / spanS).toFloat() * size.width
                fun sy(w: Double) = baseY - (w / maxW).toFloat() * drawH

                // Sidewalk filled polygon
                val poly = Path().apply {
                    moveTo(sx(sorted.first().stationM), baseY)
                    sorted.forEach { lineTo(sx(it.stationM), baseY) }
                    sorted.reversed().forEach { lineTo(sx(it.stationM), sy(it.widthM)) }
                    close()
                }
                drawPath(poly, color = SurveyBlue.copy(alpha = 0.22f))
                drawPath(poly, color = SurveyBlue, style = Stroke(width = 4f))

                // Curbstone baseline
                drawLine(
                    color = InkPrimary,
                    start = Offset(0f, baseY),
                    end = Offset(size.width, baseY),
                    strokeWidth = 5f
                )

                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                sorted.forEach { st ->
                    val x = sx(st.stationM)
                    val y = sy(st.widthM)
                    drawLine(
                        color = PrecisionAmber.copy(alpha = 0.7f),
                        start = Offset(x, baseY),
                        end = Offset(x, y),
                        strokeWidth = 2.5f,
                        pathEffect = dash
                    )
                    drawCircle(color = PrecisionAmber, radius = 8f, center = Offset(x, y))
                    drawCircle(color = InkPrimary, radius = 5f, center = Offset(x, baseY))
                }
            }
        }

        // Interval breakdown cards
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(summary.intervals) { iv ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceCard,
                    modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "${iv.startLabel} → ${iv.endLabel}  (L=${String.format("%.2f", iv.lengthM)} m)",
                                color = InkPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = String.format("((%.2f + %.2f) / 2) × %.2f", iv.w1, iv.w2, iv.lengthM),
                                color = InkSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = String.format("%.2f m²", iv.areaM2),
                            color = VerifiedEmerald,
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
    var calExpected by remember { mutableStateOf("2.000") }
    var calMeasured by remember { mutableStateOf("2.008") }
    var calResultText by remember { mutableStateOf<String?>(null) }
    var calPassed by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pre-session Reference Calibration Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Verified, contentDescription = null, tint = VerifiedEmerald)
                        Text(
                            text = if (isArabic) "فحص معايرة المسافة المرجعية (QC)" else "Reference Calibration Check (QC)",
                            color = InkPrimary,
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
                        colors = ButtonDefaults.buttonColors(containerColor = SurveyBlue, contentColor = ObsidianBg),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isArabic) "تحقق من الدقة" else "Verify Calibration", fontWeight = FontWeight.Bold)
                    }
                    calResultText?.let { txt ->
                        Text(
                            text = txt,
                            color = if (calPassed) VerifiedEmerald else AlertCrimson,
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
                Icon(Icons.Rounded.Engineering, contentDescription = null, tint = PrecisionAmber)
                Text(
                    text = if (isArabic) "كتالوج الكميات الهندسية (20 بنداً)" else "Construction Quantity Modules (20)",
                    color = InkPrimary,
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
                color = SurfaceCard,
                modifier = Modifier.fillMaxWidth().border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) mod.nameAr else mod.nameEn,
                            color = InkPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = "${mod.code} • +${mod.defaultWastePct}% waste",
                            color = InkSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = String.format("%.2f %s", netQty, mod.unit),
                        color = PrecisionAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        modifier = modifier.border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, color = InkSecondary, fontSize = 11.sp)
            Text(text = value, color = accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}
