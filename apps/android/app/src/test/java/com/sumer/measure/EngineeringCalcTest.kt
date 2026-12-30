package com.sumer.measure

import com.sumer.measure.engine.DisplayUnit
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.ExclusionModel
import com.sumer.measure.engine.SidewalkStationModel
import com.sumer.measure.engine.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineeringCalcTest {

    @Test
    fun benchmarkIrregular90mSidewalkMatchesPythonEngine() {
        val stations = listOf(
            SidewalkStationModel(stationM = 0.0, widthM = 1.00),
            SidewalkStationModel(stationM = 5.0, widthM = 1.20),
            SidewalkStationModel(stationM = 10.0, widthM = 2.00),
            SidewalkStationModel(stationM = 15.0, widthM = 1.50),
            SidewalkStationModel(stationM = 20.0, widthM = 1.80),
            SidewalkStationModel(stationM = 32.5, widthM = 1.80),
            SidewalkStationModel(stationM = 48.0, widthM = 2.40),
            SidewalkStationModel(stationM = 70.0, widthM = 1.60),
            SidewalkStationModel(stationM = 90.0, widthM = 1.40)
        )
        val res = EngineeringCalc.calculateSidewalk(
            stations = stations,
            exclusions = listOf(
                ExclusionModel(labelAr = "منهول", labelEn = "Manhole", areaM2 = 1.0, engineerApproved = true),
                ExclusionModel(labelAr = "مقترح AI", labelEn = "AI Draft", areaM2 = 2.0, isAiSuggested = true, engineerApproved = false)
            )
        )
        assertEquals(90.0, res.totalLengthM, 1e-4)
        assertEquals(159.55, res.grossAreaM2, 1e-4)
        assertEquals(1.0, res.approvedExclusionM2, 1e-4)
        assertEquals(2.0, res.pendingAiExclusionM2, 1e-4)
        assertEquals(158.55, res.netAreaM2, 1e-4)
    }

    @Test
    fun ar3dDistanceAndPolygonAreaExact() {
        assertEquals(5.0, EngineeringCalc.horizontalDistanceXZ(Vec3(0f, 0f, 0f), Vec3(3f, 2f, 4f)), 1e-4)
        assertEquals(2.0, EngineeringCalc.verticalHeightY(Vec3(0f, 0f, 0f), Vec3(3f, 2f, 4f)), 1e-4)
        val rect = listOf(Vec3(0f, 0f, 0f), Vec3(4f, 0f, 0f), Vec3(4f, 0f, 3f), Vec3(0f, 0f, 3f))
        assertEquals(12.0, EngineeringCalc.polygonAreaXZ(rect), 1e-4)
        assertEquals(20, EngineeringCalc.BOQ_CATALOG.size)
    }

    @Test
    fun trigonometricRemoteDistanceAndHeightExact() {
        // Eye height = 1.60 m, base aimed at -45 deg => distance D = 1.60 m
        val dist = EngineeringCalc.remoteHorizontalDistance(1.60, -45.0)
        assertNotNull(dist)
        assertEquals(1.60, dist!!, 1e-4)

        // Top aimed at +45 deg => height H = 1.60 + 1.60 * tan(45) = 3.20 m
        val tallH = EngineeringCalc.remoteObjectHeight(1.60, dist, 45.0)
        assertNotNull(tallH)
        assertEquals(3.20, tallH!!, 1e-4)

        // Top aimed at 0 deg (eye level) => height H = 1.60 m
        val eyeH = EngineeringCalc.remoteObjectHeight(1.60, dist, 0.0)
        assertEquals(1.60, eyeH!!, 1e-4)

        // Aiming above horizon for ground base must return null
        assertNull(EngineeringCalc.remoteHorizontalDistance(1.60, 5.0))
    }

    @Test
    fun displayUnitFormattingAllUnits() {
        assertEquals("1.85 m", EngineeringCalc.formatLength(1.85, DisplayUnit.METERS))
        assertEquals("185.0 cm", EngineeringCalc.formatLength(1.85, DisplayUnit.CENTIMETERS))
        assertEquals("1850 mm", EngineeringCalc.formatLength(1.85, DisplayUnit.MILLIMETERS))
        assertTrue(EngineeringCalc.formatLength(1.85, DisplayUnit.IMPERIAL).startsWith("6'"))
    }
}
