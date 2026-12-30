package com.sumer.measure.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

enum class AccuracyClass(val labelAr: String, val labelEn: String) {
    ESTIMATED("تقديري", "Estimated"),
    FIELD_MEASURED("مقاس ميدانياً", "Field Measured"),
    SURVEY_VERIFIED("مدقق مساحياً", "Survey Verified"),
    ENGINEER_APPROVED("معتمد هندسياً", "Engineer Approved")
}

enum class MeasurementMethod(val labelAr: String, val labelEn: String) {
    ARCORE_RAW_DEPTH("كاميرا ARCore + العمق", "ARCore + Raw Depth"),
    ARCORE_VIO("كاميرا ARCore VIO", "ARCore VIO"),
    BLUETOOTH_LASER("ليزر بلوتوث", "Bluetooth Laser"),
    GNSS_RTK_FIX("مساحة RTK FIX", "RTK GNSS FIX"),
    MANUAL_TAPE("شريط قياس يدوي", "Manual Survey Tape")
}

enum class ArMeasureMode(val labelAr: String, val labelEn: String) {
    SIDEWALK_WIDTH("عرض رصيف", "Sidewalk Width"),
    POINT_DISTANCE("مسافة", "Distance"),
    POLYGON_AREA("مساحة مضلع", "Polygon Area"),
    HEIGHT_WALL("ارتفاع جدار", "Height")
}

enum class DisplayUnit(val shortLabel: String, val labelAr: String) {
    METERS("m", "متر"),
    CENTIMETERS("cm", "سم"),
    MILLIMETERS("mm", "مم"),
    IMPERIAL("ft/in", "قدم/إنش")
}

data class Vec3(val x: Float, val y: Float, val z: Float)

data class SidewalkStationModel(
    val id: Long = 0L,
    val stationM: Double,
    val widthM: Double,
    val elevationM: Double = 34.0,
    val crossSlopePct: Double = 2.0,
    val curveRadiusM: Double? = null,
    val method: MeasurementMethod = MeasurementMethod.ARCORE_RAW_DEPTH,
    val note: String = ""
)

data class ExclusionModel(
    val id: Long = 0L,
    val labelAr: String,
    val labelEn: String,
    val areaM2: Double,
    val isAiSuggested: Boolean = false,
    val engineerApproved: Boolean = true
)

data class IntervalSummary(
    val startStationM: Double,
    val endStationM: Double,
    val startLabel: String,
    val endLabel: String,
    val lengthM: Double,
    val w1: Double,
    val w2: Double,
    val areaM2: Double,
    val cumulativeAreaM2: Double
)

data class SidewalkSummary(
    val totalLengthM: Double,
    val grossAreaM2: Double,
    val approvedExclusionM2: Double,
    val pendingAiExclusionM2: Double,
    val netAreaM2: Double,
    val surface3dAreaM2: Double,
    val intervals: List<IntervalSummary>
)

data class BoqModule(
    val code: String,
    val nameAr: String,
    val nameEn: String,
    val unit: String,
    val defaultThicknessM: Double,
    val defaultWastePct: Double
)

object EngineeringCalc {

    val BOQ_CATALOG: List<BoqModule> = listOf(
        BoqModule("INTERLOCK_PAVEMENT", "تبليط المقرنص (الإنترلوك)", "Interlocking Pavement", "m2", 0.06, 3.0),
        BoqModule("SIDEWALKS", "أعمال الأرصفة", "Sidewalks", "m2", 0.10, 2.0),
        BoqModule("CURBSTONES", "أحجار الرصيف (القالب الجانبي)", "Curbstones", "m", 0.0, 2.0),
        BoqModule("ASPHALT", "الإسفلت", "Asphalt Pavement", "m2", 0.05, 2.0),
        BoqModule("ROAD_SUBBASE", "طبقة السبيس (تحت الأساس)", "Road Subbase", "m3", 0.20, 5.0),
        BoqModule("BASE_COURSE", "طبقة الأساس الحصوي", "Base Course", "m3", 0.15, 4.0),
        BoqModule("EARTHWORKS", "الأعمال الترابية", "Earthworks", "m3", 0.30, 0.0),
        BoqModule("EXCAVATION", "أعمال الحفريات", "Excavation", "m3", 1.20, 0.0),
        BoqModule("BACKFILLING", "أعمال الدفن المحدول", "Backfilling", "m3", 1.00, 0.0),
        BoqModule("CONCRETE", "الأعمال الخرسانية", "Concrete", "m3", 0.15, 3.0),
        BoqModule("MANHOLES", "غرف التفتيش (المنهولات)", "Manholes", "no", 1.50, 0.0),
        BoqModule("SEWAGE_NETWORKS", "شبكات الصرف الصحي", "Sewage Networks", "m", 0.0, 2.0),
        BoqModule("STORMWATER_NETWORKS", "شبكات تصريف الأمطار", "Stormwater Networks", "m", 0.0, 2.0),
        BoqModule("WATER_NETWORKS", "شبكات المياه", "Water Networks", "m", 0.0, 2.0),
        BoqModule("BUILDINGS", "المساحة البنائية للمباني", "Buildings", "m2", 0.0, 0.0),
        BoqModule("WALLS", "أعمال الجدران والبناء", "Walls", "m2", 0.20, 4.0),
        BoqModule("FLOORS", "أعمال الأرضيات", "Floors", "m2", 0.07, 3.0),
        BoqModule("PLASTERING", "أعمال اللبخ والبياض", "Plastering", "m2", 0.02, 5.0),
        BoqModule("PAINTING", "أعمال الأصباغ", "Painting", "m2", 0.0, 5.0),
        BoqModule("TILING", "أعمال السيراميك والكاشي", "Tiling", "m2", 0.012, 7.0)
    )

    fun formatStation(stationM: Double): String {
        val safe = max(0.0, stationM)
        val km = (safe / 1000.0).toInt()
        val rem = safe - km * 1000.0
        return if (abs(rem - Math.round(rem)) < 1e-4) {
            String.format("%d+%03d", km, Math.round(rem))
        } else {
            String.format("%d+%06.2f", km, rem)
        }
    }

    fun distance3D(a: Vec3, b: Vec3): Double {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val dz = (b.z - a.z).toDouble()
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun horizontalDistanceXZ(a: Vec3, b: Vec3): Double {
        val dx = (b.x - a.x).toDouble()
        val dz = (b.z - a.z).toDouble()
        return hypot(dx, dz)
    }

    fun verticalHeightY(a: Vec3, b: Vec3): Double = abs((b.y - a.y).toDouble())

    fun polygonAreaXZ(points: List<Vec3>): Double {
        if (points.size < 3) return 0.0
        var sum = 0.0
        for (i in points.indices) {
            val p1 = points[i]
            val p2 = points[(i + 1) % points.size]
            sum += p1.x.toDouble() * p2.z.toDouble() - p2.x.toDouble() * p1.z.toDouble()
        }
        return abs(sum) * 0.5
    }

    fun calculateSidewalk(
        stations: List<SidewalkStationModel>,
        exclusions: List<ExclusionModel> = emptyList()
    ): SidewalkSummary {
        if (stations.size < 2) {
            return SidewalkSummary(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, emptyList())
        }
        val sorted = stations.sortedBy { it.stationM }
        val intervals = mutableListOf<IntervalSummary>()
        var totalLen = 0.0
        var cumArea = 0.0
        var cum3d = 0.0

        for (i in 0 until sorted.size - 1) {
            val s1 = sorted[i]
            val s2 = sorted[i + 1]
            val len = max(0.0, s2.stationM - s1.stationM)
            val dz = s2.elevationM - s1.elevationM
            val slopeLen = hypot(len, dz)
            val crossFactor = sqrt(1.0 + ((s1.crossSlopePct + s2.crossSlopePct) / 200.0).let { it * it })

            val area = if (len == 0.0) {
                0.0
            } else if (s1.curveRadiusM != null && abs(s1.curveRadiusM) >= 0.5) {
                val r = abs(s1.curveRadiusM)
                val sign = if (s1.curveRadiusM > 0) 1.0 else -1.0
                val theta = len / r
                max(
                    0.0,
                    theta * (r * (s1.widthM + s2.widthM) / 2.0 +
                        sign * (s1.widthM * s1.widthM + s1.widthM * s2.widthM + s2.widthM * s2.widthM) / 6.0)
                )
            } else {
                ((s1.widthM + s2.widthM) / 2.0) * len
            }

            val area3d = if (len > 0.0) area * (slopeLen / len) * crossFactor else 0.0
            totalLen += len
            cumArea += area
            cum3d += area3d

            intervals.add(
                IntervalSummary(
                    startStationM = s1.stationM,
                    endStationM = s2.stationM,
                    startLabel = formatStation(s1.stationM),
                    endLabel = formatStation(s2.stationM),
                    lengthM = len,
                    w1 = s1.widthM,
                    w2 = s2.widthM,
                    areaM2 = area,
                    cumulativeAreaM2 = cumArea
                )
            )
        }

        val approvedEx = exclusions.filter { it.engineerApproved }.sumOf { max(0.0, it.areaM2) }
        val pendingAiEx = exclusions.filter { !it.engineerApproved }.sumOf { max(0.0, it.areaM2) }
        val netArea = max(0.0, cumArea - approvedEx)
        val net3d = max(0.0, cum3d - approvedEx)

        return SidewalkSummary(
            totalLengthM = totalLen,
            grossAreaM2 = cumArea,
            approvedExclusionM2 = approvedEx,
            pendingAiExclusionM2 = pendingAiEx,
            netAreaM2 = netArea,
            surface3dAreaM2 = net3d,
            intervals = intervals
        )
    }

    fun calibrationErrorPct(expectedM: Double, measuredM: Double): Double {
        if (expectedM <= 0.0) return 100.0
        return abs(measuredM - expectedM) / expectedM * 100.0
    }

    fun computeBoqNet(module: BoqModule, netAreaM2: Double, totalLengthM: Double, thicknessM: Double, wastePct: Double): Double {
        val base = when (module.unit) {
            "m" -> totalLengthM
            "m3" -> netAreaM2 * max(0.01, thicknessM)
            "no" -> 1.0
            else -> netAreaM2
        }
        return base * (1.0 + max(0.0, wastePct) / 100.0)
    }

    /** Instant unit formatter supporting m, cm, mm, and imperial ft/in (Apple Measure + AR Ruler). */
    fun formatLength(meters: Double, unit: DisplayUnit): String {
        val safe = max(0.0, meters)
        return when (unit) {
            DisplayUnit.METERS -> String.format("%.2f m", safe)
            DisplayUnit.CENTIMETERS -> String.format("%.1f cm", safe * 100.0)
            DisplayUnit.MILLIMETERS -> String.format("%.0f mm", safe * 1000.0)
            DisplayUnit.IMPERIAL -> {
                val totalInches = safe * 39.37007874
                val feet = (totalInches / 12.0).toInt()
                val remInches = totalInches - feet * 12.0
                if (feet > 0) String.format("%d' %.1f\"", feet, remInches) else String.format("%.1f\"", remInches)
            }
        }
    }

    fun formatArea(areaM2: Double, unit: DisplayUnit): String {
        val safe = max(0.0, areaM2)
        return when (unit) {
            DisplayUnit.IMPERIAL -> String.format("%.2f ft²", safe * 10.7639104)
            DisplayUnit.CENTIMETERS -> String.format("%.0f cm²", safe * 10000.0)
            else -> String.format("%.2f m²", safe)
        }
    }

    /**
     * Trigonometric remote horizontal distance from eye-level height and downward pitch angle
     * (baseElevationDeg < 0 when aiming down at ground base).
     */
    fun remoteHorizontalDistance(eyeHeightM: Double, baseElevationDeg: Double): Double? {
        if (eyeHeightM <= 0.1) return null
        val depressionDeg = -baseElevationDeg
        if (depressionDeg < 0.5 || depressionDeg > 89.0) return null
        val dist = eyeHeightM / kotlin.math.tan(Math.toRadians(depressionDeg))
        return if (dist.isFinite() && dist > 0.0) dist else null
    }

    /**
     * Trigonometric remote object height from eye height, locked horizontal distance to base,
     * and elevation angle to the object's top (topElevationDeg may be negative, zero, or positive).
     */
    fun remoteObjectHeight(eyeHeightM: Double, horizontalDistanceM: Double, topElevationDeg: Double): Double? {
        if (eyeHeightM <= 0.1 || horizontalDistanceM <= 0.0) return null
        if (topElevationDeg < -89.0 || topElevationDeg > 89.0) return null
        val h = eyeHeightM + horizontalDistanceM * kotlin.math.tan(Math.toRadians(topElevationDeg))
        return if (h.isFinite() && h >= 0.0) h else null
    }
}
