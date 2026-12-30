package com.sumer.measure

import com.sumer.measure.engine.DisplayUnit
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.ExclusionModel
import com.sumer.measure.engine.Geometry3D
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
    fun verticalWallAndSlopedPolygonArea3DExact() {
        // 3m x 2m rectangle standing vertically on a wall (Z = 0, XY plane)
        val wallRect = listOf(
            Vec3(0f, 0f, 0f),
            Vec3(3f, 0f, 0f),
            Vec3(3f, 2f, 0f),
            Vec3(0f, 2f, 0f)
        )
        assertEquals(6.0, Geometry3D.polygonArea3D(wallRect), 1e-4)

        // Elevated horizontal table at Y = 0.78m (2m x 1.5m = 3.0 m^2)
        val tableRect = listOf(
            Vec3(0f, 0.78f, 0f),
            Vec3(2f, 0.78f, 0f),
            Vec3(2f, 0.78f, 1.5f),
            Vec3(0f, 0.78f, 1.5f)
        )
        assertEquals(3.0, Geometry3D.polygonArea3D(tableRect), 1e-4)
    }

    @Test
    fun surfaceBasisAndRayPlaneLockAndOffscreenLabelClipping() {
        // Vertical wall normal (0, 0, 1) produces orthonormal basis
        val basis = Geometry3D.buildSurfaceBasis(Vec3(0f, 1f, -2f), Vec3(0f, 0f, 1f))
        assertEquals(0f, Geometry3D.dot(basis.tangent, basis.normal), 1e-4f)
        assertEquals(0f, Geometry3D.dot(basis.bitangent, basis.normal), 1e-4f)
        assertEquals(1f, Geometry3D.length(basis.tangent), 1e-4f)

        // Ray hitting an elevated table at y = 0.80m from camera at y = 1.60m looking 45 deg down
        val hit = Geometry3D.rayPlaneIntersection(
            rayOrigin = Vec3(0f, 1.60f, 0f),
            rayDir = Vec3(0f, -0.7071f, -0.7071f),
            planePoint = Vec3(0f, 0.80f, -1f),
            planeNormal = Vec3(0f, 1f, 0f)
        )
        assertNotNull(hit)
        assertEquals(0.80f, hit!!.y, 1e-3f)
        assertEquals(-0.80f, hit.z, 1e-3f)

        // 3D segment where Point A is BEHIND camera (z = +2) and Point B is IN FRONT (z = -2)
        // must STILL produce a valid visible screen-space label midpoint!
        val identity = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        // Simple perspective projection matrix (fov ~90 deg, aspect 1, near 0.1, far 100)
        val proj = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, -1.002f, -1f,
            0f, 0f, -0.2002f, 0f
        )
        val clipped = Geometry3D.clipSegment3DToScreenMidpoint(
            worldA = Vec3(0f, 0f, 2f),
            worldB = Vec3(0f, 0f, -2f),
            viewMatrix = identity,
            projMatrix = proj,
            viewportWidth = 1000,
            viewportHeight = 2000
        )
        assertTrue(clipped.visible)
        assertEquals(500f, clipped.xPx, 1f)
        assertEquals(1000f, clipped.yPx, 1f)
    }

    @Test
    fun trigonometricRemoteDistanceAndHeightExact() {
        val dist = EngineeringCalc.remoteHorizontalDistance(1.60, -45.0)
        assertNotNull(dist)
        assertEquals(1.60, dist!!, 1e-4)

        val tallH = EngineeringCalc.remoteObjectHeight(1.60, dist, 45.0)
        assertNotNull(tallH)
        assertEquals(3.20, tallH!!, 1e-4)

        val eyeH = EngineeringCalc.remoteObjectHeight(1.60, dist, 0.0)
        assertEquals(1.60, eyeH!!, 1e-4)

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
