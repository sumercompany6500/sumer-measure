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
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.sqrt

enum class DetectedSurfaceKind(val labelAr: String, val labelEn: String) {
    FLOOR_HORIZONTAL("أرضية أفقية", "Floor / Horizontal"),
    CEILING_HORIZONTAL("سقف أفقي", "Ceiling"),
    WALL_VERTICAL("جدار عمودي", "Vertical Wall"),
    INCLINED_SURFACE("سطح مائل", "Inclined Surface"),
    SCANNING("جاري المسح", "Scanning")
}

data class ProjectedAnchor2D(
    val xPx: Float,
    val yPx: Float,
    val visible: Boolean,
    val world: Vec3,
    val reliable: Boolean
)

/**
 * A persistent spatially-anchored measurement that stays fixed in 3D physical space
 * even when the camera rotates, moves away, and returns.
 */
data class PersistentMeasurementOverlay(
    val id: String,
    val label: String,
    val mode: ArMeasureMode,
    val valueText: String,
    val numericMeters: Double,
    val areaM2: Double?,
    val locked: Boolean,
    val reliable: Boolean,
    val projectedPoints: List<ProjectedAnchor2D>
)

private data class StoredAnchorGroup(
    val id: String,
    val label: String,
    val mode: ArMeasureMode,
    val anchors: List<Anchor>,
    var locked: Boolean = false
)

data class ArLiveSnapshot(
    val arCoreAvailable: Boolean = false,
    val depthApiSupported: Boolean = false,
    val rawDepthSupported: Boolean = false,
    val isTracking: Boolean = false,
    val surfaceLocked: Boolean = false,
    val detectedSurface: DetectedSurfaceKind = DetectedSurfaceKind.SCANNING,
    val surfaceTiltDeg: Double = 0.0,
    val suggestedPlaneExtentM: Pair<Double, Double>? = null,
    val detectedRectCorners2D: List<ProjectedAnchor2D> = emptyList(),
    val isOrthogonallyAligned: Boolean = false,
    val orthogonalLabel: String = "",
    val hitSourceLabel: String = "Scanning",
    val anchorCount: Int = 0,
    val projectedAnchors: List<ProjectedAnchor2D> = emptyList(),
    val persistentMeasurements: List<PersistentMeasurementOverlay> = emptyList(),
    val allAnchorsReliable: Boolean = true,
    val walkedOdometryM: Double = 0.0,
    val driftWarningActive: Boolean = false,
    val segmentDistancesM: List<Double> = emptyList(),
    val previewDistanceM: Double? = null,
    val lastCompletedDistanceM: Double? = null,
    val livePolygonAreaM2: Double? = null,
    val trackingLossEvents: Int = 0,
    val errorMessage: String? = null
)

/**
 * Upgraded Google ARCore + OpenGL ES 2.0 Spatial Measurement Controller for Samsung Galaxy S24 Ultra.
 *
 * Capabilities:
 * - Automatic surface detection (floor, ceiling, vertical walls, inclined planes + tilt angle).
 * - Persistent 3D ARCore Anchor groups that remain stationary as the camera pans/walks away & returns.
 * - Real-time anchor reliability monitoring & strict capture lock when tracking is lost.
 * - Walking odometry & 15 m drift warning guard for long-distance sidewalk surveying.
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
    private val transformedTexCoords: FloatBuffer = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer()

    // Active measurement anchors + Persistent locked measurement groups
    private val activeAnchors = CopyOnWriteArrayList<Anchor>()
    private val persistentGroups = CopyOnWriteArrayList<StoredAnchorGroup>()

    private val captureRequested = AtomicBoolean(false)
    private val undoRequested = AtomicBoolean(false)
    private val clearRequested = AtomicBoolean(false)
    private val commitGroupRequested = AtomicBoolean(false)

    @Volatile var currentMode: ArMeasureMode = ArMeasureMode.SIDEWALK_WIDTH
    private var trackingLossCounter = 0
    private var wasTracking = false
    private var lastCameraPos: Vec3? = null
    private var cumulativeWalkM = 0.0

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
                        errorMessage = "ARCore غير مدعوم على هذا الجهاز؛ استخدم الليزر أو القياس اليدوي."
                    )
                )
                return
            }
            val installStatus = ArCoreApk.getInstance().requestInstall(activity, true)
            if (installStatus == ArCoreApk.InstallStatus.INSTALL_REQUESTED) return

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
                    errorMessage = e.localizedMessage ?: "تعذر تشغيل ARCore"
                )
            )
        }
    }

    fun pauseSession() = runCatching { session?.pause() }.let {}

    fun destroySession() {
        activeAnchors.forEach { runCatching { it.detach() } }
        activeAnchors.clear()
        persistentGroups.forEach { g -> g.anchors.forEach { runCatching { it.detach() } } }
        persistentGroups.clear()
        runCatching { session?.close() }
        session = null
    }

    fun requestPlacePoint() { captureRequested.set(true) }
    fun requestUndo() { undoRequested.set(true) }
    fun requestClear() { clearRequested.set(true) }
    fun requestPersistActiveMeasurement() { commitGroupRequested.set(true) }

    fun toggleLockPersistent(id: String) {
        persistentGroups.firstOrNull { it.id == id }?.let { it.locked = !it.locked }
    }

    fun deletePersistent(id: String) {
        val target = persistentGroups.firstOrNull { it.id == id } ?: return
        if (target.locked) return
        target.anchors.forEach { runCatching { it.detach() } }
        persistentGroups.remove(target)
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
            void main() { gl_Position = a_Position; v_TexCoord = a_TexCoord; }
            """.trimIndent()
        )
        val fShader = compileShader(
            GLES20.GL_FRAGMENT_SHADER,
            """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 v_TexCoord;
            uniform samplerExternalOES u_Texture;
            void main() { gl_FragColor = texture2D(u_Texture, v_TexCoord); }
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
                activeAnchors.forEach { runCatching { it.detach() } }
                activeAnchors.clear()
            }
            if (undoRequested.getAndSet(false) && activeAnchors.isNotEmpty()) {
                val removed = activeAnchors.removeAt(activeAnchors.lastIndex)
                runCatching { removed.detach() }
            }
            if (commitGroupRequested.getAndSet(false) && activeAnchors.size >= 2) {
                persistentGroups.add(
                    StoredAnchorGroup(
                        id = UUID.randomUUID().toString().take(8),
                        label = "M-${persistentGroups.size + 1}",
                        mode = currentMode,
                        anchors = activeAnchors.toList(),
                        locked = false
                    )
                )
                activeAnchors.clear()
            }

            val camera = frame.camera
            val isTracking = camera.trackingState == TrackingState.TRACKING
            if (wasTracking && !isTracking) trackingLossCounter += 1
            wasTracking = isTracking

            // Real camera VIO walking odometry for long-distance drift awareness
            if (isTracking) {
                val cp = camera.pose
                val curCam = Vec3(cp.tx(), cp.ty(), cp.tz())
                lastCameraPos?.let { prev ->
                    val step = hypot((curCam.x - prev.x).toDouble(), (curCam.z - prev.z).toDouble())
                    if (step in 0.01..1.5) cumulativeWalkM += step
                }
                lastCameraPos = curCam
            }

            camera.getViewMatrix(viewMatrix, 0)
            camera.getProjectionMatrix(projMatrix, 0, 0.1f, 100.0f)
            Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

            var surfaceLocked = false
            var surfaceKind = DetectedSurfaceKind.SCANNING
            var tiltDeg = 0.0
            var planeExtent: Pair<Double, Double>? = null
            var rectCorners2D: List<ProjectedAnchor2D> = emptyList()
            var hitSource = "Scanning"
            var reticleWorld: Vec3? = null

            if (isTracking) {
                val hits = frame.hitTest(viewportWidth / 2f, viewportHeight / 2f)
                val bestHit = hits.firstOrNull { hit ->
                    val tr = hit.trackable
                    (tr is Plane && tr.isPoseInPolygon(hit.hitPose) && tr.trackingState == TrackingState.TRACKING) ||
                        (tr is DepthPoint && tr.trackingState == TrackingState.TRACKING)
                } ?: hits.firstOrNull { it.trackable.trackingState == TrackingState.TRACKING }

                if (bestHit != null) {
                    surfaceLocked = true
                    val hp = bestHit.hitPose
                    reticleWorld = Vec3(hp.tx(), hp.ty(), hp.tz())

                    // Classify horizontal floor/ceiling, vertical wall, or inclined surface from surface normal
                    val yAxis = hp.yAxis
                    val normMag = sqrt((yAxis[0] * yAxis[0] + yAxis[1] * yAxis[1] + yAxis[2] * yAxis[2]).toDouble()).coerceAtLeast(1e-6)
                    val ny = yAxis[1] / normMag
                    tiltDeg = Math.toDegrees(acos(abs(ny).coerceIn(0.0, 1.0)))

                    val tr = bestHit.trackable
                    if (tr is Plane) {
                        hitSource = "AR Plane"
                        val exX = tr.extentX
                        val exZ = tr.extentZ
                        planeExtent = Pair(exX.toDouble(), exZ.toDouble())
                        if (exX >= 0.12f && exZ >= 0.12f) {
                            val hx = exX * 0.5f
                            val hz = exZ * 0.5f
                            val centerPose = tr.centerPose
                            val localCorners = listOf(
                                floatArrayOf(-hx, 0f, -hz),
                                floatArrayOf(hx, 0f, -hz),
                                floatArrayOf(hx, 0f, hz),
                                floatArrayOf(-hx, 0f, hz)
                            )
                            val projected = localCorners.map { lc ->
                                val wc = centerPose.transformPoint(lc)
                                projectWorldPoint(Vec3(wc[0], wc[1], wc[2]), true)
                            }
                            if (projected.all { it.visible }) {
                                rectCorners2D = projected
                            }
                        }
                        surfaceKind = when (tr.type) {
                            Plane.Type.HORIZONTAL_UPWARD_FACING -> DetectedSurfaceKind.FLOOR_HORIZONTAL
                            Plane.Type.HORIZONTAL_DOWNWARD_FACING -> DetectedSurfaceKind.CEILING_HORIZONTAL
                            Plane.Type.VERTICAL -> DetectedSurfaceKind.WALL_VERTICAL
                        }
                    } else {
                        hitSource = if (tr is DepthPoint) "Raw Depth" else "Feature Point"
                        surfaceKind = when {
                            tiltDeg <= 8.0 -> if (ny >= 0) DetectedSurfaceKind.FLOOR_HORIZONTAL else DetectedSurfaceKind.CEILING_HORIZONTAL
                            abs(90.0 - tiltDeg) <= 8.0 -> DetectedSurfaceKind.WALL_VERTICAL
                            else -> DetectedSurfaceKind.INCLINED_SURFACE
                        }
                    }

                    if (captureRequested.getAndSet(false)) {
                        if (currentMode == ArMeasureMode.SIDEWALK_WIDTH && activeAnchors.size >= 2) {
                            persistentGroups.add(
                                StoredAnchorGroup(
                                    id = UUID.randomUUID().toString().take(8),
                                    label = "W-${persistentGroups.size + 1}",
                                    mode = currentMode,
                                    anchors = activeAnchors.toList()
                                )
                            )
                            activeAnchors.clear()
                        }
                        activeAnchors.add(bestHit.createAnchor())
                    }
                } else {
                    captureRequested.set(false)
                }
            } else {
                captureRequested.set(false)
            }

            val projectedActive = activeAnchors.map { projectAnchor(it) }
            val activeWorlds = projectedActive.filter { it.reliable }.map { it.world }
            val segDists = mutableListOf<Double>()
            for (i in 0 until activeWorlds.size - 1) {
                segDists.add(computeModeDistance(currentMode, activeWorlds[i], activeWorlds[i + 1]))
            }
            val previewDist = if (activeWorlds.isNotEmpty() && reticleWorld != null) {
                computeModeDistance(currentMode, activeWorlds.last(), reticleWorld)
            } else null

            // Orthogonal H/V alignment guide detection (Apple Measure magnetic guide feel)
            var orthoAligned = false
            var orthoLabel = ""
            if (activeWorlds.isNotEmpty() && reticleWorld != null) {
                val lastW = activeWorlds.last()
                val horizSpan = EngineeringCalc.horizontalDistanceXZ(lastW, reticleWorld)
                val vertSpan = EngineeringCalc.verticalHeightY(lastW, reticleWorld)
                if (horizSpan + vertSpan > 0.08) {
                    val elevDeg = Math.toDegrees(kotlin.math.atan2(vertSpan, horizSpan.coerceAtLeast(1e-5)))
                    if (elevDeg <= 2.5) {
                        orthoAligned = true
                        orthoLabel = "0°"
                    } else if (abs(90.0 - elevDeg) <= 2.5) {
                        orthoAligned = true
                        orthoLabel = "90°"
                    }
                }
            }

            val polygonArea = if (currentMode == ArMeasureMode.POLYGON_AREA && activeWorlds.size >= 3) {
                EngineeringCalc.polygonAreaXZ(activeWorlds)
            } else null

            var allReliable = isTracking
            val persistentOverlays = persistentGroups.map { grp ->
                val projPts = grp.anchors.map { projectAnchor(it) }
                val grpReliable = isTracking && projPts.all { it.reliable }
                if (!grpReliable) allReliable = false
                val wPts = projPts.map { it.world }
                val dist = if (wPts.size >= 2) computeModeDistance(grp.mode, wPts.first(), wPts.last()) else 0.0
                val area = if (grp.mode == ArMeasureMode.POLYGON_AREA && wPts.size >= 3) EngineeringCalc.polygonAreaXZ(wPts) else null
                PersistentMeasurementOverlay(
                    id = grp.id,
                    label = grp.label,
                    mode = grp.mode,
                    valueText = if (area != null) String.format("%.2f m²", area) else String.format("%.2f m", dist),
                    numericMeters = dist,
                    areaM2 = area,
                    locked = grp.locked,
                    reliable = grpReliable,
                    projectedPoints = projPts
                )
            }

            onSnapshot(
                ArLiveSnapshot(
                    arCoreAvailable = true,
                    depthApiSupported = depthSupported,
                    rawDepthSupported = rawDepthSupported,
                    isTracking = isTracking,
                    surfaceLocked = surfaceLocked,
                    detectedSurface = surfaceKind,
                    surfaceTiltDeg = tiltDeg,
                    suggestedPlaneExtentM = planeExtent,
                    detectedRectCorners2D = rectCorners2D,
                    isOrthogonallyAligned = orthoAligned,
                    orthogonalLabel = orthoLabel,
                    hitSourceLabel = hitSource,
                    anchorCount = activeWorlds.size,
                    projectedAnchors = projectedActive,
                    persistentMeasurements = persistentOverlays,
                    allAnchorsReliable = allReliable,
                    walkedOdometryM = cumulativeWalkM,
                    driftWarningActive = cumulativeWalkM > 15.0,
                    segmentDistancesM = segDists,
                    previewDistanceM = previewDist,
                    lastCompletedDistanceM = segDists.lastOrNull(),
                    livePolygonAreaM2 = polygonArea,
                    trackingLossEvents = trackingLossCounter
                )
            )
        } catch (_: Exception) {
            // Resilient GL frame loop
        }
    }

    private fun computeModeDistance(mode: ArMeasureMode, a: Vec3, b: Vec3): Double = when (mode) {
        ArMeasureMode.HEIGHT_WALL -> EngineeringCalc.verticalHeightY(a, b)
        ArMeasureMode.SIDEWALK_WIDTH -> EngineeringCalc.horizontalDistanceXZ(a, b)
        else -> EngineeringCalc.distance3D(a, b)
    }

    private fun projectAnchor(anchor: Anchor): ProjectedAnchor2D {
        val reliable = anchor.trackingState == TrackingState.TRACKING
        val p = anchor.pose
        return projectWorldPoint(Vec3(p.tx(), p.ty(), p.tz()), reliable)
    }

    private fun projectWorldPoint(world: Vec3, reliable: Boolean): ProjectedAnchor2D {
        val worldVec = floatArrayOf(world.x, world.y, world.z, 1f)
        val clip = FloatArray(4)
        Matrix.multiplyMV(clip, 0, vpMatrix, 0, worldVec, 0)
        if (clip[3] <= 0.001f) {
            return ProjectedAnchor2D(0f, 0f, false, world, reliable)
        }
        val ndcX = clip[0] / clip[3]
        val ndcY = clip[1] / clip[3]
        val xPx = (ndcX + 1f) * 0.5f * viewportWidth
        val yPx = (1f - ndcY) * 0.5f * viewportHeight
        val visible = ndcX in -1.2f..1.2f && ndcY in -1.2f..1.2f
        return ProjectedAnchor2D(xPx, yPx, visible, world, reliable)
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
