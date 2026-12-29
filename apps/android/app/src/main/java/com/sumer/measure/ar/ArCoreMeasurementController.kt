package com.sumer.measure.ar

import android.app.Activity
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.Surface
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.sumer.measure.engine.ArMeasureMode
import com.sumer.measure.engine.EngineeringCalc
import com.sumer.measure.engine.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

data class ProjectedAnchor2D(
    val xPx: Float,
    val yPx: Float,
    val visible: Boolean,
    val world: Vec3
)

data class ArLiveSnapshot(
    val arCoreAvailable: Boolean = false,
    val depthApiSupported: Boolean = false,
    val rawDepthSupported: Boolean = false,
    val isTracking: Boolean = false,
    val surfaceLocked: Boolean = false,
    val hitSourceLabel: String = "Scanning",
    val anchorCount: Int = 0,
    val projectedAnchors: List<ProjectedAnchor2D> = emptyList(),
    val segmentDistancesM: List<Double> = emptyList(),
    val previewDistanceM: Double? = null,
    val lastCompletedDistanceM: Double? = null,
    val livePolygonAreaM2: Double? = null,
    val trackingLossEvents: Int = 0,
    val errorMessage: String? = null
)

/**
 * Real Google ARCore + OpenGL ES 2.0 Measurement Controller tailored for Samsung Galaxy S24 Ultra.
 *
 * - Renders live camera feed via GL_TEXTURE_EXTERNAL_OES.
 * - Enables ARCore Depth API / Raw Depth API whenever supported by hardware.
 * - Strictly gates capture on Camera TrackingState.TRACKING.
 * - Projects 3D world Anchor coordinates into 2D screen coordinates for crisp Apple Measure-style overlays.
 */
class ArCoreMeasurementController(
    private val activity: Activity,
    private val onSnapshot: (ArLiveSnapshot) -> Unit
) : GLSurfaceView.Renderer {

    private var session: Session? = null
    private var depthSupported = false
    private var rawDepthSupported = false
    private var viewportWidth = 1
    private var viewportHeight = 1
    private var viewportChanged = false

    private var cameraTextureId = -1
    private var programId = 0
    private var posAttr = 0
    private var texAttr = 0
    private val quadCoords: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }
    private val texCoords: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f))
            position(0)
        }
    private val transformedTexCoords: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    private val anchors = CopyOnWriteArrayList<Anchor>()
    private val captureRequested = AtomicBoolean(false)
    private val undoRequested = AtomicBoolean(false)
    private val clearRequested = AtomicBoolean(false)
    @Volatile var currentMode: ArMeasureMode = ArMeasureMode.SIDEWALK_WIDTH
    private var trackingLossCounter = 0
    private var wasTracking = false

    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)

    fun resumeSession() {
        if (session != null) {
            runCatching { session?.resume() }
            return
        }
        try {
            val availability = ArCoreApk.getInstance().checkAvailability(activity)
            if (availability.isUnsupported) {
                onSnapshot(
                    ArLiveSnapshot(
                        arCoreAvailable = false,
                        errorMessage = "ARCore غير مدعوم على هذا الجهاز؛ يمكنك استخدام القياس اليدوي أو الليزر."
                    )
                )
                return
            }
            val installStatus = ArCoreApk.getInstance().requestInstall(activity, true)
            if (installStatus == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                return
            }
            val newSession = Session(activity)
            val config = Config(newSession).apply {
                focusMode = Config.FocusMode.AUTO
                planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                rawDepthSupported = newSession.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY)
                depthSupported = newSession.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                depthMode = when {
                    depthSupported -> Config.DepthMode.AUTOMATIC
                    rawDepthSupported -> Config.DepthMode.RAW_DEPTH_ONLY
                    else -> Config.DepthMode.DISABLED
                }
            }
            newSession.configure(config)
            newSession.resume()
            session = newSession
        } catch (e: Exception) {
            onSnapshot(
                ArLiveSnapshot(
                    arCoreAvailable = false,
                    errorMessage = e.localizedMessage ?: "تعذر تهيئة جلسة ARCore"
                )
            )
        }
    }

    fun pauseSession() {
        runCatching { session?.pause() }
    }

    fun destroySession() {
        anchors.forEach { runCatching { it.detach() } }
        anchors.clear()
        runCatching { session?.close() }
        session = null
    }

    fun requestPlacePoint() {
        captureRequested.set(true)
    }

    fun requestUndo() {
        undoRequested.set(true)
    }

    fun requestClear() {
        clearRequested.set(true)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.04f, 0.06f, 0.09f, 1.0f)
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        cameraTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

        val vShader = compileShader(
            GLES20.GL_VERTEX_SHADER,
            """
            attribute vec4 a_Position;
            attribute vec2 a_TexCoord;
            varying vec2 v_TexCoord;
            void main() {
                gl_Position = a_Position;
                v_TexCoord = a_TexCoord;
            }
            """.trimIndent()
        )
        val fShader = compileShader(
            GLES20.GL_FRAGMENT_SHADER,
            """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_TexCoord;
            uniform samplerExternalOES u_Texture;
            void main() {
                gl_FragColor = texture2D(u_Texture, v_TexCoord);
            }
            """.trimIndent()
        )
        programId = GLES20.glCreateProgram()
        GLES20.glAttachShader(programId, vShader)
        GLES20.glAttachShader(programId, fShader)
        GLES20.glLinkProgram(programId)
        posAttr = GLES20.glGetAttribLocation(programId, "a_Position")
        texAttr = GLES20.glGetAttribLocation(programId, "a_TexCoord")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        viewportChanged = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return

        try {
            s.setCameraTextureName(cameraTextureId)
            if (viewportChanged) {
                @Suppress("DEPRECATION")
                val rot = activity.windowManager.defaultDisplay?.rotation ?: Surface.ROTATION_0
                s.setDisplayGeometry(rot, viewportWidth, viewportHeight)
                viewportChanged = false
            }

            val frame = s.update()
            drawCameraBackground(frame)

            if (clearRequested.getAndSet(false)) {
                anchors.forEach { runCatching { it.detach() } }
                anchors.clear()
            }
            if (undoRequested.getAndSet(false) && anchors.isNotEmpty()) {
                val removed = anchors.removeAt(anchors.lastIndex)
                runCatching { removed.detach() }
            }

            val camera = frame.camera
            val isTracking = camera.trackingState == TrackingState.TRACKING
            if (wasTracking && !isTracking) {
                trackingLossCounter += 1
            }
            wasTracking = isTracking

            camera.getViewMatrix(viewMatrix, 0)
            camera.getProjectionMatrix(projMatrix, 0, 0.1f, 100.0f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

            var surfaceLocked = false
            var hitSource = "Scanning"
            var reticleWorld: Vec3? = null

            if (isTracking) {
                val cx = viewportWidth / 2f
                val cy = viewportHeight / 2f
                val hits = frame.hitTest(cx, cy)
                val bestHit = hits.firstOrNull { hit ->
                    val tr = hit.trackable
                    (tr is Plane && tr.isPoseInPolygon(hit.hitPose) && tr.trackingState == TrackingState.TRACKING) ||
                        (tr is DepthPoint && tr.trackingState == TrackingState.TRACKING)
                } ?: hits.firstOrNull { it.trackable.trackingState == TrackingState.TRACKING }

                if (bestHit != null) {
                    surfaceLocked = true
                    hitSource = when (bestHit.trackable) {
                        is DepthPoint -> "Raw Depth"
                        is Plane -> "AR Plane"
                        else -> "Feature Point"
                    }
                    val hp = bestHit.hitPose
                    reticleWorld = Vec3(hp.tx(), hp.ty(), hp.tz())

                    if (captureRequested.getAndSet(false)) {
                        // In Sidewalk Width mode, keep 2 endpoints per width pair cleanly
                        if (currentMode == ArMeasureMode.SIDEWALK_WIDTH && anchors.size >= 2) {
                            anchors.forEach { runCatching { it.detach() } }
                            anchors.clear()
                        }
                        anchors.add(bestHit.createAnchor())
                    }
                } else {
                    captureRequested.set(false)
                }
            } else {
                // Strictly block invalid capture while tracking is lost
                captureRequested.set(false)
            }

            val projected = anchors.mapNotNull { anchor ->
                if (anchor.trackingState != TrackingState.TRACKING) return@mapNotNull null
                val p = anchor.pose
                val world = Vec3(p.tx(), p.ty(), p.tz())
                projectToScreen(world)
            }

            val worlds = projected.map { it.world }
            val segDists = mutableListOf<Double>()
            for (i in 0 until worlds.size - 1) {
                segDists.add(computeModeDistance(worlds[i], worlds[i + 1]))
            }

            val previewDist = if (worlds.isNotEmpty() && reticleWorld != null) {
                computeModeDistance(worlds.last(), reticleWorld)
            } else null

            val polygonArea = if (currentMode == ArMeasureMode.POLYGON_AREA && worlds.size >= 3) {
                EngineeringCalc.polygonAreaXZ(worlds)
            } else null

            onSnapshot(
                ArLiveSnapshot(
                    arCoreAvailable = true,
                    depthApiSupported = depthSupported,
                    rawDepthSupported = rawDepthSupported,
                    isTracking = isTracking,
                    surfaceLocked = surfaceLocked,
                    hitSourceLabel = hitSource,
                    anchorCount = worlds.size,
                    projectedAnchors = projected,
                    segmentDistancesM = segDists,
                    previewDistanceM = previewDist,
                    lastCompletedDistanceM = segDists.lastOrNull(),
                    livePolygonAreaM2 = polygonArea,
                    trackingLossEvents = trackingLossCounter
                )
            )
        } catch (_: Exception) {
            // Keep GL loop resilient on lifecycle transitions
        }
    }

    private fun computeModeDistance(a: Vec3, b: Vec3): Double = when (currentMode) {
        ArMeasureMode.HEIGHT_WALL -> EngineeringCalc.verticalHeightY(a, b)
        ArMeasureMode.SIDEWALK_WIDTH -> EngineeringCalc.horizontalDistanceXZ(a, b)
        else -> EngineeringCalc.distance3D(a, b)
    }

    private fun projectToScreen(world: Vec3): ProjectedAnchor2D {
        val worldVec = floatArrayOf(world.x, world.y, world.z, 1f)
        val clip = FloatArray(4)
        Matrix.multiplyMV(clip, 0, vpMatrix, 0, worldVec, 0)
        if (clip[3] <= 0.001f) {
            return ProjectedAnchor2D(0f, 0f, false, world)
        }
        val ndcX = clip[0] / clip[3]
        val ndcY = clip[1] / clip[3]
        val xPx = (ndcX + 1f) * 0.5f * viewportWidth
        val yPx = (1f - ndcY) * 0.5f * viewportHeight
        val visible = ndcX in -1.2f..1.2f && ndcY in -1.2f..1.2f
        return ProjectedAnchor2D(xPx, yPx, visible, world)
    }

    private fun drawCameraBackground(frame: Frame) {
        if (frame.hasDisplayGeometryChanged()) {
            frame.transformCoordinates2d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,
                quadCoords,
                Coordinates2d.TEXTURE_NORMALIZED,
                transformedTexCoords
            )
        }
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glUseProgram(programId)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId)

        quadCoords.position(0)
        GLES20.glVertexAttribPointer(posAttr, 2, GLES20.GL_FLOAT, false, 0, quadCoords)
        GLES20.glEnableVertexAttribArray(posAttr)

        transformedTexCoords.position(0)
        GLES20.glVertexAttribPointer(texAttr, 2, GLES20.GL_FLOAT, false, 0, transformedTexCoords)
        GLES20.glEnableVertexAttribArray(texAttr)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(posAttr)
        GLES20.glDisableVertexAttribArray(texAttr)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }
}
