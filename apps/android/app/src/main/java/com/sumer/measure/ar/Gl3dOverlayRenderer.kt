package com.sumer.measure.ar

import android.opengl.GLES20
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import com.sumer.measure.engine.Geometry3D
import com.sumer.measure.engine.SurfaceBasis3D
import com.sumer.measure.engine.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure OpenGL ES 2.0 True-3D World-Space AR Renderer for Galaxy S24 Ultra (60 FPS).
 *
 * Renders all AR geometry directly in 3D ARCore world space so:
 *  1. Measurement lines & polygons are REAL 3D meshes clipped by the GPU near plane — they NEVER
 *     disappear when the user rotates or walks away from the first point!
 *  2. The OrientedReticle is a REAL 3D disc lying flush on floors, elevated tables, or vertical walls
 *     using the true 3D surface normal basis.
 *  3. Detected floors, walls & elevated surfaces display a subtle Apple Measure surface dot grid.
 */
class Gl3dOverlayRenderer {

    private var solidProgram = 0
    private var solidPosAttr = 0
    private var solidVpUniform = 0
    private var solidColorUniform = 0

    private var dotProgram = 0
    private var dotPosAttr = 0
    private var dotVpUniform = 0
    private var dotColorUniform = 0
    private var dotSizeUniform = 0

    // Reusable direct float buffer (up to 4096 3D vertices per draw call — zero per-frame GC churn)
    private val maxFloats = 4096 * 3
    private val vertexData = FloatArray(maxFloats)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(maxFloats * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    fun createOnGlThread() {
        solidProgram = linkProgram(
            """
            uniform mat4 u_VpMatrix;
            attribute vec3 a_Position;
            void main() {
                gl_Position = u_VpMatrix * vec4(a_Position, 1.0);
            }
            """.trimIndent(),
            """
            precision mediump float;
            uniform vec4 u_Color;
            void main() {
                gl_FragColor = u_Color;
            }
            """.trimIndent()
        )
        solidPosAttr = GLES20.glGetAttribLocation(solidProgram, "a_Position")
        solidVpUniform = GLES20.glGetUniformLocation(solidProgram, "u_VpMatrix")
        solidColorUniform = GLES20.glGetUniformLocation(solidProgram, "u_Color")

        dotProgram = linkProgram(
            """
            uniform mat4 u_VpMatrix;
            uniform float u_PointSize;
            attribute vec3 a_Position;
            void main() {
                gl_Position = u_VpMatrix * vec4(a_Position, 1.0);
                gl_PointSize = u_PointSize;
            }
            """.trimIndent(),
            """
            precision mediump float;
            uniform vec4 u_Color;
            void main() {
                vec2 d = gl_PointCoord - vec2(0.5, 0.5);
                float r2 = dot(d, d);
                if (r2 > 0.25) discard;
                float alpha = u_Color.a * smoothstep(0.25, 0.14, r2);
                gl_FragColor = vec4(u_Color.rgb, alpha);
            }
            """.trimIndent()
        )
        dotPosAttr = GLES20.glGetAttribLocation(dotProgram, "a_Position")
        dotVpUniform = GLES20.glGetUniformLocation(dotProgram, "u_VpMatrix")
        dotColorUniform = GLES20.glGetUniformLocation(dotProgram, "u_Color")
        dotSizeUniform = GLES20.glGetUniformLocation(dotProgram, "u_PointSize")
    }

    fun beginOverlayPass() {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
    }

    fun endOverlayPass() {
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glDepthMask(true)
    }

    /**
     * Renders subtle Apple Measure-style circular surface dots over detected horizontal floors,
     * elevated surfaces, and vertical walls so the user immediately sees mapped surfaces.
     */
    fun drawDetectedPlaneDots(vpMatrix: FloatArray, planes: Collection<Plane>) {
        if (dotProgram == 0) return
        var count = 0
        val maxDots = 700

        for (plane in planes) {
            if (plane.trackingState != TrackingState.TRACKING || plane.subsumedBy != null) continue
            val exX = plane.extentX.coerceIn(0.15f, 4.0f)
            val exZ = plane.extentZ.coerceIn(0.15f, 4.0f)
            val spacing = if (exX * exZ > 4.0f) 0.22f else 0.14f
            val pose = plane.centerPose

            var lx = -exX * 0.48f
            while (lx <= exX * 0.48f && count < maxDots) {
                var lz = -exZ * 0.48f
                while (lz <= exZ * 0.48f && count < maxDots) {
                    val world = pose.transformPoint(floatArrayOf(lx, 0.002f, lz))
                    val idx = count * 3
                    vertexData[idx] = world[0]
                    vertexData[idx + 1] = world[1]
                    vertexData[idx + 2] = world[2]
                    count++
                    lz += spacing
                }
                lx += spacing
            }
        }

        if (count == 0) return
        vertexBuffer.clear()
        vertexBuffer.put(vertexData, 0, count * 3)
        vertexBuffer.position(0)

        GLES20.glUseProgram(dotProgram)
        GLES20.glUniformMatrix4fv(dotVpUniform, 1, false, vpMatrix, 0)
        GLES20.glUniform4f(dotColorUniform, 1f, 1f, 1f, 0.36f)
        GLES20.glUniform1f(dotSizeUniform, 8.5f)
        GLES20.glEnableVertexAttribArray(dotPosAttr)
        GLES20.glVertexAttribPointer(dotPosAttr, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, count)
        GLES20.glDisableVertexAttribArray(dotPosAttr)
    }

    /** Draws a translucent 3D polygon fill (triangle fan) directly on any floor, table, or wall. */
    fun draw3DPolygonFill(vpMatrix: FloatArray, points: List<Vec3>, r: Float, g: Float, b: Float, a: Float) {
        if (solidProgram == 0 || points.size < 3) return
        val triCount = points.size - 2
        if (triCount * 9 > maxFloats) return
        val p0 = points[0]
        var cursor = 0
        for (i in 1 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            vertexData[cursor++] = p0.x; vertexData[cursor++] = p0.y; vertexData[cursor++] = p0.z
            vertexData[cursor++] = p1.x; vertexData[cursor++] = p1.y; vertexData[cursor++] = p1.z
            vertexData[cursor++] = p2.x; vertexData[cursor++] = p2.y; vertexData[cursor++] = p2.z
        }
        drawSolidArray(vpMatrix, GLES20.GL_TRIANGLES, cursor / 3, r, g, b, a)
    }

    /**
     * Draws a crisp, thick 3D camera-facing ribbon segment in world space (solid or dashed).
     * Because this is real 3D geometry clipped by OpenGL's hardware frustum, the line NEVER
     * disappears when one endpoint moves behind the camera or off-screen!
     */
    fun draw3DLineRibbon(
        vpMatrix: FloatArray,
        start: Vec3,
        end: Vec3,
        cameraPos: Vec3,
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        dashed: Boolean = false,
        thicknessScale: Float = 1.0f
    ) {
        if (solidProgram == 0) return
        val delta = Geometry3D.sub(end, start)
        val totalLen = Geometry3D.length(delta)
        if (totalLen < 0.004f) return
        val dir = Geometry3D.scale(delta, 1f / totalLen)

        val mid = Geometry3D.lerp(start, end, 0.5f)
        val camDist = Geometry3D.length(Geometry3D.sub(cameraPos, mid)).coerceIn(0.35f, 12f)
        val halfW = (camDist * 0.0042f * thicknessScale).coerceIn(0.003f, 0.022f)

        val toCam = Geometry3D.normalize(Geometry3D.sub(cameraPos, mid))
        var side = Geometry3D.cross(dir, toCam)
        if (Geometry3D.length(side) < 1e-4f) {
            side = Geometry3D.cross(dir, Vec3(0f, 1f, 0f))
        }
        side = Geometry3D.scale(Geometry3D.normalize(side), halfW)

        var cursor = 0
        if (!dashed) {
            cursor = appendRibbonQuad(cursor, start, end, side)
        } else {
            val dashLen = (camDist * 0.028f).coerceIn(0.02f, 0.09f)
            val gapLen = dashLen * 0.72f
            val stride = dashLen + gapLen
            var d = 0f
            while (d < totalLen && cursor + 18 <= maxFloats) {
                val segEnd = min(totalLen, d + dashLen)
                val pA = Geometry3D.add(start, Geometry3D.scale(dir, d))
                val pB = Geometry3D.add(start, Geometry3D.scale(dir, segEnd))
                cursor = appendRibbonQuad(cursor, pA, pB, side)
                d += stride
            }
        }
        if (cursor > 0) {
            drawSolidArray(vpMatrix, GLES20.GL_TRIANGLES, cursor / 3, r, g, b, a)
        }
    }

    /**
     * Draws a 3D surface-anchored endpoint pin (white outer disc + laser-red/emerald inner core)
     * facing cleanly along the camera or surface normal so anchors remain sharp from any angle.
     */
    fun draw3DAnchorPin(
        vpMatrix: FloatArray,
        worldPos: Vec3,
        cameraPos: Vec3,
        innerR: Float,
        innerG: Float,
        innerB: Float
    ) {
        val toCam = Geometry3D.normalize(Geometry3D.sub(cameraPos, worldPos))
        val dist = Geometry3D.length(Geometry3D.sub(cameraPos, worldPos)).coerceIn(0.3f, 10f)
        val outerRad = (dist * 0.0115f).coerceIn(0.008f, 0.042f)
        val innerRad = outerRad * 0.56f
        val basis = Geometry3D.buildSurfaceBasis(worldPos, toCam)
        draw3DDisc(vpMatrix, basis, outerRad, 1f, 1f, 1f, 0.96f, 20)
        draw3DDisc(vpMatrix, basis, innerRad, innerR, innerG, innerB, 1f, 20)
    }

    /**
     * Draws the Apple Measure / Google Depth Lab 3D Oriented Reticle Ring directly lying flush
     * on ANY floor, elevated table/box, vertical wall, or inclined ramp using `basis`.
     */
    fun draw3DOrientedReticle(
        vpMatrix: FloatArray,
        basis: SurfaceBasis3D,
        cameraPos: Vec3,
        ringR: Float,
        ringG: Float,
        ringB: Float,
        snapToClose: Boolean
    ) {
        val dist = Geometry3D.length(Geometry3D.sub(cameraPos, basis.origin)).coerceIn(0.35f, 8.0f)
        val radius = (dist * 0.044f).coerceIn(0.024f, 0.14f)
        val ringThick = radius * (if (snapToClose) 0.19f else 0.13f)

        // Slight lift along surface normal (+4 mm) prevents z-fighting with walls/tables
        val liftedOrigin = Geometry3D.add(basis.origin, Geometry3D.scale(basis.normal, 0.004f))
        val lifted = basis.copy(origin = liftedOrigin)

        // Subtle translucent disc fill so user unmistakably sees the 3D plane tilt on walls & tables!
        draw3DDisc(vpMatrix, lifted, radius - ringThick * 0.5f, ringR, ringG, ringB, if (snapToClose) 0.24f else 0.12f, 32)

        // Crisp 3D outer ring lying flat on the detected surface
        draw3DRing(vpMatrix, lifted, radius - ringThick, radius, ringR, ringG, ringB, 0.96f, 36)

        // 4 surface-aligned cardinal crosshair ticks on the 3D plane
        val tickInner = radius * 0.62f
        val tickOuter = radius * 1.24f
        val tickHalfW = ringThick * 0.34f
        draw3DSurfaceBar(vpMatrix, lifted, tickInner, tickOuter, 0f, tickHalfW, true, ringR, ringG, ringB, 0.92f)
        draw3DSurfaceBar(vpMatrix, lifted, -tickOuter, -tickInner, 0f, tickHalfW, true, ringR, ringG, ringB, 0.92f)
        draw3DSurfaceBar(vpMatrix, lifted, tickInner, tickOuter, 0f, tickHalfW, false, ringR, ringG, ringB, 0.92f)
        draw3DSurfaceBar(vpMatrix, lifted, -tickOuter, -tickInner, 0f, tickHalfW, false, ringR, ringG, ringB, 0.92f)

        // Center white bullseye dot lying directly on the surface
        draw3DDisc(vpMatrix, lifted, radius * 0.16f, 1f, 1f, 1f, 1f, 18)
    }

    private fun draw3DDisc(
        vpMatrix: FloatArray,
        basis: SurfaceBasis3D,
        radius: Float,
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        segments: Int
    ) {
        var cursor = 0
        vertexData[cursor++] = basis.origin.x
        vertexData[cursor++] = basis.origin.y
        vertexData[cursor++] = basis.origin.z
        for (i in 0..segments) {
            val angle = (2.0 * PI * i / segments).toFloat()
            val c = cos(angle) * radius
            val s = sin(angle) * radius
            vertexData[cursor++] = basis.origin.x + basis.tangent.x * c + basis.bitangent.x * s
            vertexData[cursor++] = basis.origin.y + basis.tangent.y * c + basis.bitangent.y * s
            vertexData[cursor++] = basis.origin.z + basis.tangent.z * c + basis.bitangent.z * s
        }
        drawSolidArray(vpMatrix, GLES20.GL_TRIANGLE_FAN, cursor / 3, r, g, b, a)
    }

    private fun draw3DRing(
        vpMatrix: FloatArray,
        basis: SurfaceBasis3D,
        innerR: Float,
        outerR: Float,
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        segments: Int
    ) {
        var cursor = 0
        for (i in 0..segments) {
            val angle = (2.0 * PI * i / segments).toFloat()
            val ca = cos(angle)
            val sa = sin(angle)
            val dx = basis.tangent.x * ca + basis.bitangent.x * sa
            val dy = basis.tangent.y * ca + basis.bitangent.y * sa
            val dz = basis.tangent.z * ca + basis.bitangent.z * sa

            vertexData[cursor++] = basis.origin.x + dx * outerR
            vertexData[cursor++] = basis.origin.y + dy * outerR
            vertexData[cursor++] = basis.origin.z + dz * outerR

            vertexData[cursor++] = basis.origin.x + dx * innerR
            vertexData[cursor++] = basis.origin.y + dy * innerR
            vertexData[cursor++] = basis.origin.z + dz * innerR
        }
        drawSolidArray(vpMatrix, GLES20.GL_TRIANGLE_STRIP, cursor / 3, r, g, b, a)
    }

    private fun draw3DSurfaceBar(
        vpMatrix: FloatArray,
        basis: SurfaceBasis3D,
        startAlong: Float,
        endAlong: Float,
        offsetPerp: Float,
        halfThick: Float,
        alongTangent: Boolean,
        r: Float,
        g: Float,
        b: Float,
        a: Float
    ) {
        val uAxis = if (alongTangent) basis.tangent else basis.bitangent
        val vAxis = if (alongTangent) basis.bitangent else basis.tangent
        fun pt(u: Float, v: Float) = Vec3(
            basis.origin.x + uAxis.x * u + vAxis.x * v,
            basis.origin.y + uAxis.y * u + vAxis.y * v,
            basis.origin.z + uAxis.z * u + vAxis.z * v
        )
        val p1 = pt(startAlong, offsetPerp - halfThick)
        val p2 = pt(endAlong, offsetPerp - halfThick)
        val p3 = pt(endAlong, offsetPerp + halfThick)
        val p4 = pt(startAlong, offsetPerp + halfThick)

        var cursor = 0
        vertexData[cursor++] = p1.x; vertexData[cursor++] = p1.y; vertexData[cursor++] = p1.z
        vertexData[cursor++] = p2.x; vertexData[cursor++] = p2.y; vertexData[cursor++] = p2.z
        vertexData[cursor++] = p3.x; vertexData[cursor++] = p3.y; vertexData[cursor++] = p3.z
        vertexData[cursor++] = p1.x; vertexData[cursor++] = p1.y; vertexData[cursor++] = p1.z
        vertexData[cursor++] = p3.x; vertexData[cursor++] = p3.y; vertexData[cursor++] = p3.z
        vertexData[cursor++] = p4.x; vertexData[cursor++] = p4.y; vertexData[cursor++] = p4.z
        drawSolidArray(vpMatrix, GLES20.GL_TRIANGLES, 6, r, g, b, a)
    }

    private fun appendRibbonQuad(startIdx: Int, a: Vec3, b: Vec3, side: Vec3): Int {
        var idx = startIdx
        val a1 = Geometry3D.add(a, side)
        val a2 = Geometry3D.sub(a, side)
        val b1 = Geometry3D.add(b, side)
        val b2 = Geometry3D.sub(b, side)

        vertexData[idx++] = a1.x; vertexData[idx++] = a1.y; vertexData[idx++] = a1.z
        vertexData[idx++] = a2.x; vertexData[idx++] = a2.y; vertexData[idx++] = a2.z
        vertexData[idx++] = b1.x; vertexData[idx++] = b1.y; vertexData[idx++] = b1.z

        vertexData[idx++] = a2.x; vertexData[idx++] = a2.y; vertexData[idx++] = a2.z
        vertexData[idx++] = b2.x; vertexData[idx++] = b2.y; vertexData[idx++] = b2.z
        vertexData[idx++] = b1.x; vertexData[idx++] = b1.y; vertexData[idx++] = b1.z
        return idx
    }

    private fun drawSolidArray(
        vpMatrix: FloatArray,
        glMode: Int,
        vertexCount: Int,
        r: Float,
        g: Float,
        b: Float,
        a: Float
    ) {
        if (vertexCount <= 0) return
        vertexBuffer.clear()
        vertexBuffer.put(vertexData, 0, vertexCount * 3)
        vertexBuffer.position(0)

        GLES20.glUseProgram(solidProgram)
        GLES20.glUniformMatrix4fv(solidVpUniform, 1, false, vpMatrix, 0)
        GLES20.glUniform4f(solidColorUniform, r, g, b, a)
        GLES20.glEnableVertexAttribArray(solidPosAttr)
        GLES20.glVertexAttribPointer(solidPosAttr, 3, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glDrawArrays(glMode, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(solidPosAttr)
    }

    private fun linkProgram(vSrc: String, fSrc: String): Int {
        val v = compileShader(GLES20.GL_VERTEX_SHADER, vSrc)
        val f = compileShader(GLES20.GL_FRAGMENT_SHADER, fSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, v)
        GLES20.glAttachShader(prog, f)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }
}
