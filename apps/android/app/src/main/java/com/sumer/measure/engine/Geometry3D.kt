package com.sumer.measure.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class SurfaceBasis3D(
    val origin: Vec3,
    val tangent: Vec3,
    val normal: Vec3,
    val bitangent: Vec3
)

data class ClippedLabel2D(
    val xPx: Float,
    val yPx: Float,
    val visible: Boolean
)

/**
 * Pure deterministic 3D geometry utilities (no Android GL dependencies so 100% JVM unit-testable):
 * - Orthonormal surface tangent/bitangent basis from any 3D surface normal (floor, wall, slope)
 * - Exact 3D polygon area on arbitrary oriented planes (floors, vertical walls, inclined roofs)
 * - Ray-plane intersection for surface plane locking (prevents jumping from table to floor)
 * - 3D near-plane + 2D screen frustum clipping so line labels NEVER disappear when Point A goes off-screen
 */
object Geometry3D {

    fun sub(a: Vec3, b: Vec3): Vec3 = Vec3(a.x - b.x, a.y - b.y, a.z - b.z)

    fun add(a: Vec3, b: Vec3): Vec3 = Vec3(a.x + b.x, a.y + b.y, a.z + b.z)

    fun scale(v: Vec3, s: Float): Vec3 = Vec3(v.x * s, v.y * s, v.z * s)

    fun dot(a: Vec3, b: Vec3): Float = a.x * b.x + a.y * b.y + a.z * b.z

    fun cross(a: Vec3, b: Vec3): Vec3 = Vec3(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x
    )

    fun length(v: Vec3): Float = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)

    fun normalize(v: Vec3): Vec3 {
        val len = length(v)
        return if (len > 1e-6f) Vec3(v.x / len, v.y / len, v.z / len) else Vec3(0f, 1f, 0f)
    }

    fun lerp(a: Vec3, b: Vec3, t: Float): Vec3 = Vec3(
        a.x + (b.x - a.x) * t,
        a.y + (b.y - a.y) * t,
        a.z + (b.z - a.z) * t
    )

    /** Builds a clean right-handed orthonormal frame lying flush on a surface with given normal. */
    fun buildSurfaceBasis(origin: Vec3, rawNormal: Vec3): SurfaceBasis3D {
        val n = normalize(rawNormal)
        val helper = if (abs(n.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
        val tangent = normalize(cross(helper, n))
        val bitangent = normalize(cross(n, tangent))
        return SurfaceBasis3D(origin = origin, tangent = tangent, normal = n, bitangent = bitangent)
    }

    /** Signed perpendicular distance from point p to a plane defined by (planePoint, planeNormal). */
    fun signedDistanceToPlane(p: Vec3, planePoint: Vec3, planeNormal: Vec3): Float {
        val n = normalize(planeNormal)
        return dot(sub(p, planePoint), n)
    }

    /** Intersects ray (rayOrigin + t * rayDir) with plane (planePoint, planeNormal) for t > 0. */
    fun rayPlaneIntersection(
        rayOrigin: Vec3,
        rayDir: Vec3,
        planePoint: Vec3,
        planeNormal: Vec3,
        maxDistanceM: Float = 15f
    ): Vec3? {
        val d = normalize(rayDir)
        val n = normalize(planeNormal)
        val denom = dot(n, d)
        if (abs(denom) < 1e-4f) return null
        val t = dot(sub(planePoint, rayOrigin), n) / denom
        if (t <= 0.05f || t > maxDistanceM) return null
        return add(rayOrigin, scale(d, t))
    }

    /**
     * Exact 3D area of a polygon lying on ANY plane (horizontal floor, vertical wall, or sloped roof)
     * via Newell's vector cross-product sum: Area = 0.5 * || sum( (p_i - p_0) x (p_{i+1} - p_0) ) ||.
     */
    fun polygonArea3D(points: List<Vec3>): Double {
        if (points.size < 3) return 0.0
        val p0 = points[0]
        var sx = 0.0
        var sy = 0.0
        var sz = 0.0
        for (i in 1 until points.size - 1) {
            val v1 = sub(points[i], p0)
            val v2 = sub(points[i + 1], p0)
            val c = cross(v1, v2)
            sx += c.x.toDouble()
            sy += c.y.toDouble()
            sz += c.z.toDouble()
        }
        return 0.5 * sqrt(sx * sx + sy * sy + sz * sz)
    }

    /**
     * Computes the exact screen-space midpoint of a 3D world segment AFTER clipping it against:
     * 1. The camera near plane (z_view <= -nearM) so behind-camera anchors never invert or disappear!
     * 2. The visible 2D screen NDC bounds (Liang-Barsky) so off-screen endpoints place the label cleanly
     *    at the center of the visible portion of the line.
     */
    fun clipSegment3DToScreenMidpoint(
        worldA: Vec3,
        worldB: Vec3,
        viewMatrix: FloatArray,
        projMatrix: FloatArray,
        viewportWidth: Int,
        viewportHeight: Int,
        nearM: Float = 0.12f
    ): ClippedLabel2D {
        var aV = transformPointMat4(viewMatrix, worldA)
        var bV = transformPointMat4(viewMatrix, worldB)

        // In OpenGL right-handed view space, points in front of the camera have z <= -nearM
        val aInFront = aV.z <= -nearM
        val bInFront = bV.z <= -nearM
        if (!aInFront && !bInFront) {
            return ClippedLabel2D(0f, 0f, false)
        }
        if (!aInFront && bInFront) {
            val t = (-nearM - aV.z) / (bV.z - aV.z)
            aV = lerp(aV, bV, t)
        } else if (aInFront && !bInFront) {
            val t = (-nearM - bV.z) / (aV.z - bV.z)
            bV = lerp(bV, aV, t)
        }

        val aNdc = projectViewPointToNdc(projMatrix, aV) ?: return ClippedLabel2D(0f, 0f, false)
        val bNdc = projectViewPointToNdc(projMatrix, bV) ?: return ClippedLabel2D(0f, 0f, false)

        // Liang-Barsky 2D clip against visible safe screen box [-0.88, 0.88] x [-0.78, 0.78]
        val clipped = liangBarskyClip(
            aNdc.first, aNdc.second,
            bNdc.first, bNdc.second,
            -0.88f, 0.88f, -0.78f, 0.78f
        ) ?: return ClippedLabel2D(0f, 0f, false)

        val midNdcX = (clipped[0] + clipped[2]) * 0.5f
        val midNdcY = (clipped[1] + clipped[3]) * 0.5f
        val xPx = (midNdcX + 1f) * 0.5f * viewportWidth
        val yPx = (1f - midNdcY) * 0.5f * viewportHeight
        return ClippedLabel2D(xPx, yPx, true)
    }

    /** Column-major OpenGL 4x4 matrix * point (x, y, z, 1). */
    fun transformPointMat4(m: FloatArray, p: Vec3): Vec3 {
        val x = m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12]
        val y = m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13]
        val z = m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14]
        return Vec3(x, y, z)
    }

    private fun projectViewPointToNdc(proj: FloatArray, v: Vec3): Pair<Float, Float>? {
        val cx = proj[0] * v.x + proj[4] * v.y + proj[8] * v.z + proj[12]
        val cy = proj[1] * v.x + proj[5] * v.y + proj[9] * v.z + proj[13]
        val cw = proj[3] * v.x + proj[7] * v.y + proj[11] * v.z + proj[15]
        if (cw <= 1e-5f) return null
        return Pair(cx / cw, cy / cw)
    }

    private fun liangBarskyClip(
        x0: Float, y0: Float, x1: Float, y1: Float,
        xMin: Float, xMax: Float, yMin: Float, yMax: Float
    ): FloatArray? {
        val dx = x1 - x0
        val dy = y1 - y0
        val p = floatArrayOf(-dx, dx, -dy, dy)
        val q = floatArrayOf(x0 - xMin, xMax - x0, y0 - yMin, yMax - y0)
        var u1 = 0f
        var u2 = 1f
        for (i in 0..3) {
            if (abs(p[i]) < 1e-6f) {
                if (q[i] < 0f) return null
            } else {
                val t = q[i] / p[i]
                if (p[i] < 0f) {
                    u1 = max(u1, t)
                } else {
                    u2 = min(u2, t)
                }
            }
        }
        if (u1 > u2) return null
        return floatArrayOf(
            x0 + u1 * dx, y0 + u1 * dy,
            x0 + u2 * dx, y0 + u2 * dy
        )
    }
}
