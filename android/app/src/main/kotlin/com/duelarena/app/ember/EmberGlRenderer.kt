package com.duelarena.app.ember

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import com.duelarena.app.BuildConfig
import com.duelarena.app.R
import com.duelarena.core.EmberBodyKit
import com.duelarena.core.EmberBodyShape
import com.duelarena.core.EmberCameraFraming
import com.duelarena.core.EmberCameraMode
import com.duelarena.core.EmberColorBlindMode
import com.duelarena.core.EmberDecalStyle
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberFeatureKind
import com.duelarena.core.EmberLocalLight
import com.duelarena.core.EmberRoadFeature
import com.duelarena.core.EmberTimeOfDay
import com.duelarena.core.EmberTrack
import com.duelarena.core.EmberTrafficKind
import com.duelarena.core.EmberWeather
import com.duelarena.core.EmberWheelStyle
import com.duelarena.core.EmberWorldCatalog
import com.duelarena.core.RoadNode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/**
 * Immutable lightweight render frame snapshot copied once per step/frame to avoid locking the physics loop.
 */
data class EmberRenderCarPose(
    val index: Int,
    val specId: String = "gt_ember",
    val s: Double,
    val x: Double,
    val jumpY: Double = 0.0,
    val jumpVz: Double = 0.0,
    val landingComp: Double = 0.0,
    val v: Double,
    val yaw: Double,
    val roll: Double,
    val steer: Double,
    val brake: Boolean,
    val boost: Boolean,
    val surge: Double,
    val slide: Double,
    val effect: Double = 0.0,
    val impactSeverity: Double = 0.0,
    val lastHitLocalX: Double = 0.0,
    val lastHitLocalS: Double = 0.0,
    val lastHitTick: Int = -999,
    val exitBoostFlare: Double = 0.0,
    val inTunnel: Boolean = false,
    val abilityActiveKind: String = "",
    val abilityActiveSec: Double = 0.0,
    val empSlowSec: Double = 0.0,
    val wheelAngleRad: Float,
    val isGhost: Boolean = false,
    val isPolice: Boolean = false,
    val eliminated: Boolean = false,
    val paintIndex: Int = 0,
    val decalId: String = "none",
    val bodyKitId: String = "stock",
    val wheelId: String = "stock",
    val wheelWetL: Double = 0.0,
    val wheelWetR: Double = 0.0,
    val wheelWaterDepth: Double = 0.0,
    val surfaceMat: com.duelarena.core.EmberSurfaceMaterial = com.duelarena.core.EmberSurfaceMaterial.DRY_ASPHALT,
    val scratchPct: Int = 0,
    val displayName: String = "",
    val isRemotePlayer: Boolean = false,
    val rivalHeat: Int = 0,
    val health: Double = 1.0,
    val tyrePunctured: Boolean = false,
    val engineOverheated: Boolean = false,
    val isBoss: Boolean = false,
    val trafficKind: EmberTrafficKind? = null,
    val isAccident: Boolean = false,
)

data class EmberRenderFrame(
    val trackId: Int,
    val track: EmberTrack = EmberEngine.tracks[0],
    val road: List<RoadNode>,
    val features: List<EmberRoadFeature> = emptyList(),
    val dynamicFeatures: List<EmberRoadFeature> = emptyList(),
    val trackLen: Int,
    val laps: Int = 1,
    val totalDistance: Int = trackLen,
    val lapSpanX: Double = 0.0,
    val lapSpanZ: Double = 0.0,
    val timeSec: Double,
    val cars: List<EmberRenderCarPose>,
    val focusCarIndex: Int = 0,
    val ghostCar: EmberRenderCarPose?,
    val isMenuPreview: Boolean,
    val isPortrait: Boolean,
    val isFinishReplay: Boolean = false,
    val isReplaySession: Boolean = false,
    val replayCamMode: com.duelarena.core.EmberReplayCamMode = com.duelarena.core.EmberReplayCamMode.BROADCAST,
    val farCamera: Boolean,
    val cameraMode: EmberCameraMode = EmberCameraMode.CLOSE,
    val lookBack: Boolean = false,
    val lookYawOffsetDeg: Float = 0f,
    val mirrorEnabled: Boolean = true,
    val cameraFovBiasDeg: Float = 0f,
    val cameraHeightBiasM: Float = 0f,
    val cameraDistBiasM: Float = 0f,
    val weather: EmberWeather = EmberWeather.CLEAR,
    val sabotageRainActive: Boolean = false,
    val timeOfDay: EmberTimeOfDay = EmberTimeOfDay.SUNSET,
    val colorBlindMode: EmberColorBlindMode = EmberColorBlindMode.OFF,
    val isSplitScreen: Boolean = false,
    val isPhotoMode: Boolean = false,
    val photoOrbitDeg: Float = 0f,
    val photoZoom: Float = 1f,
    val photoHeightOffsetM: Float = 0f,
    val photoTiltDeg: Float = 0f,
    val photoFovDeg: Float = 42f,
    val photoExposureEv: Float = 0f,
    val isStudioInspect: Boolean = false,
    val effectsDisabled: Boolean = false,
    val reducedMotion: Boolean,
    val reducedFlashes: Boolean = false,
    val lowDetail: Boolean,
    val qualityTier: com.duelarena.core.EmberQualityTier = com.duelarena.core.EmberQualityTier.MEDIUM,
    val introSweepFrac: Float = 0f,
    val hazardsEnabled: Boolean = false,
    val reversed: Boolean = false,
    val mirrored: Boolean = false,
    val classicHandling: Boolean = false,
    val trafficCars: List<EmberRenderCarPose> = emptyList(),
    val roadblock: com.duelarena.core.EmberRoadblock? = null,
    val spikeStrip: com.duelarena.core.EmberSpikeStrip? = null,
    val helicopter: com.duelarena.core.EmberHeliState? = null,
    val fallingRocks: List<com.duelarena.core.EmberFallingRock> = emptyList(),
    val brokenBarrierKeys: Set<Double> = emptySet(),
    val forkOffer: com.duelarena.core.EmberForkOffer? = null,
)

data class EmberPerfSnapshot(
    val fps: Float = 60f,
    val p95FrameMs: Float = 16.6f,
    val adaptiveLowDetail: Boolean = false,
    val glError: String? = null,
)

data class EmberProjectedTag(
    val id: Int,
    val label: String,
    val xNorm: Float,
    val yNorm: Float,
    val distanceM: Int,
    val isFriend: Boolean,
    val behind: Boolean = false,
)

/**
 * Native OpenGL ES 3.0 Linear-to-ACES Filmic PBR Renderer for Ember Pass.
 * Features:
 * - Linear sRGB albedo decoding + GGX clearcoat/metal/rubber/glass PBR + single ACES Filmic tone-mapping
 * - World-space environment reflection bands (steel-blue sky, pine-cedar horizon, galvanized guardrail)
 * - Smooth-normal ruby GT coupe with recessed wheel wells, interior cabin depth behind glass,
 *   black rear wing on twin metal brackets, 3 inset tail lights/side, 4 hollow exhausts & multi-spoke wheels
 * - Sun-projected directional road shadow + 4 dense tyre contact shadows pinned to ground
 * - Procedural mipmapped asphalt grain/detail + local gutter water mask + 3D cedars/maples + stone wall + Lake Asahi & summit
 */
class EmberGlRenderer(
    private val context: Context,
    private val onPerfSample: (EmberPerfSnapshot) -> Unit = {},
) : GLSurfaceView.Renderer {

    @Volatile
    var onBeforeFrameDraw: ((dtRawSec: Double) -> Unit)? = null

    @Volatile
    var onNameTagsUpdated: ((List<EmberProjectedTag>) -> Unit)? = null
    private var lastTagEmitMs = 0L
    private var lastEmittedTags: List<EmberProjectedTag> = emptyList()
    private val tagWorldVec = FloatArray(4)
    private val tagClipVec = FloatArray(4)

    private val frameRef = AtomicReference<EmberRenderFrame?>(null)
    private val desiredTrackId = AtomicInteger(-1)
    private var uploadedTrackId = -1

    private var viewportW = 1280
    private var viewportH = 720

    // Shaders & Programs
    private var worldProgram = 0
    private var texProgram = 0
    private var skyProgram = 0

    // World Program Uniforms
    private var wMvpLoc = 0
    private var wModelLoc = 0
    private var wFogColorLoc = 0
    private var wFogStartLoc = 0
    private var wFogEndLoc = 0
    private var wLightDirLoc = 0
    private var wSunColorLoc = 0
    private var wSkyFillLoc = 0
    private var wEyePosLoc = 0
    private var wTimeSecLoc = 0
    private var wAlphaLoc = 0
    private var wTintLoc = 0
    private var wWetRoadLoc = 0
    private var wIsNightLoc = 0
    private var wStudioModeLoc = 0
    private var wCedarDappleLoc = 0
    private var wAsphaltTexLoc = 0
    private var wAsphaltDetailTexLoc = 0
    private var wAtlasTexLoc = 0
    private var wLocalPosLoc = 0
    private var wLocalColLoc = 0
    private var wNumLocalLightsLoc = 0

    // Textured Foliage & Signage Program Uniforms
    private var tMvpLoc = 0
    private var tTexLoc = 0
    private var tFogColorLoc = 0
    private var tFogStartLoc = 0
    private var tFogEndLoc = 0
    private var tLightDirLoc = 0
    private var tSunColorLoc = 0
    private var tSkyFillLoc = 0
    private var tCedarDappleLoc = 0
    private var tAlphaLoc = 0

    // Procedural + Far Horizon Sky Program Uniforms
    private var sTexLoc = 0
    private var sPanLoc = 0
    private var sSpanLoc = 0
    private var sTopYLoc = 0
    private var sBottomYLoc = 0
    private var sSkyTintLoc = 0
    private var sSunDirLoc = 0
    private var sCamYawLoc = 0
    private var sStudioLoc = 0
    private var sNightLoc = 0

    // Mipmapped PBR Textures
    private var pbrTexSet: EmberPbrTextureSet? = null

    // Reusable Night / Local Lighting Arrays (zero per-frame GL allocations)
    private val localLightPosArr = FloatArray(16)
    private val localLightColArr = FloatArray(16)
    private val carLightPosArr = FloatArray(16)
    private val carLightColArr = FloatArray(16)
    private var cachedLightsTrackId = -999
    private var cachedLightsMirrored = false
    private var cachedTrackLights: List<EmberLocalLight> = emptyList()

    // Cached Track VBOs
    private var uploadedTrackKey = ""
    private var roadVboId = 0
    private var roadStartByNode = IntArray(0)
    private var roadCountByNode = IntArray(0)
    private var propVboId = 0
    private var propStartByNode = IntArray(0)
    private var propCountByNode = IntArray(0)
    private var trackNodeOffset = 80
    private var trackNodeCount = 0

    // Cached Car (Opaque + Glass Layer), Wheel, Shadows & FX VBOs
    private data class CachedCarVbos(val bodyVbo: Int, val bodyVerts: Int, val glassVbo: Int, val glassVerts: Int)
    private val carBodyMeshCache = HashMap<String, CachedCarVbos>()
    private val wheelMeshCache = HashMap<String, Pair<Int, Int>>()
    // High-detail & Lite glTF 2.0 car families with per-car LOD hysteresis
    private data class GlbCarPair(val full: EmberGlbCarAsset?, val lite: EmberGlbCarAsset?)
    private val glbCarFamilies = HashMap<String, GlbCarPair>()
    private val carLodUsingLite = HashMap<Int, Boolean>()
    private var carGhostVboId = 0
    private var carGhostVerts = 0
    private var brakeLightVboId = 0
    private var brakeLightCount = 0
    private var tailIdleVboId = 0
    private var tailIdleCount = 0
    private var policeBarRedVboId = 0
    private var policeBarBlueVboId = 0
    private var headlightVboId = 0
    private var headlightVertexCount = 0
    private var wheelVboId = 0
    private var wheelVertexCount = 0
    private var tyreShadowVboId = 0
    private var tyreShadowVertexCount = 0
    private var chassisShadowVboId = 0
    private var chassisShadowVertexCount = 0
    private var flameVboId = 0
    private var flameVertexCount = 0
    private var skyQuadVboId = 0
    private var scratchVboId = 0
    private var scratchVertexCount = 0
    private var rivalMarkerVboId = 0
    private var rivalMarkerVertexCount = 0
    private var heliBodyVboId = 0
    private var heliBodyVerts = 0
    private var heliRotorVboId = 0
    private var heliRotorVerts = 0
    private var rockVboId = 0
    private var rockVerts = 0
    private var spikeStripVboId = 0
    private var spikeStripVerts = 0
    private var truckBoxVboId = 0
    private var truckBoxVerts = 0
    private var busBoxVboId = 0
    private var busBoxVerts = 0
    private var ambBoxVboId = 0
    private var ambBoxVerts = 0
    private var dynBarrierVboId = 0
    private var dynBarrierVertexCount = 0
    private var dynSlickVboId = 0
    private var dynSlickVertexCount = 0
    private var cockpitDashVboId = 0
    private var cockpitDashVertexCount = 0
    private var cockpitWheelVboId = 0
    private var cockpitWheelVertexCount = 0
    private var cockpitWiperVboId = 0
    private var cockpitWiperVertexCount = 0
    private var waterDropMax = 42
    private val rainDropX = FloatArray(42)
    private val rainDropY = FloatArray(42)
    private val rainDropSpeed = FloatArray(42)
    private var rainDropsInit = false

    // Last eye position reference used for screen-distance LOD switching with hysteresis
    private var eyeXRef = 0f
    private var eyeZRef = 0f
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val shadowMatrix = FloatArray(16)
    private val shadowMvp = FloatArray(16)
    private val wheelMatrix = FloatArray(16)
    private val wheelMvp = FloatArray(16)

    // Smooth damped chase camera state + FX ring buffers
    private var lastRenderDtSec = 1.0 / 60.0
    private var camInitialized = false
    private var camLastS = -1.0
    private var camYawSmooth = 0.0
    private var camSideSmooth = 0.0
    private var camGradeSmooth = 0.0
    private var camFovSurgeDeg = 0f
    private var camSlidePullback = 0f
    private var camBoostPullback = 0f
    private var camFinishAnchorS = -1.0
    private var camShakeAmp = 0f
    private var camShakeTimer = 0f
    private var lastPlayerHitTickSeen = -999
    private val lastCarHitTickSeen = mutableMapOf<Int, Int>()

    // Pooled dynamic FX VBO (14 floats per vertex matching PbrMeshBuilder)
    private var fxVboId = 0
    // Compact offscreen FBO for rear-view mirror (rendered at 256x96 every 2nd frame for smooth mobile pacing)
    private var mirrorFboId = 0
    private var mirrorTexId = 0
    private var mirrorDepthRboId = 0
    private val mirrorFboW = 256
    private val mirrorFboH = 96
    private var mirrorFrameCounter = 0
    private var mirrorHasValidFrame = false
    private var mirrorLastTrackKey = ""
    private val fxBuilder = PbrMeshBuilder(initialFloats = 24000, negateZ = false)
    private val fxDirectBuf: FloatBuffer = ByteBuffer.allocateDirect(24000 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val skidMax = 64
    private val skidWx = FloatArray(skidMax * 2)
    private val skidWy = FloatArray(skidMax * 2)
    private val skidWz = FloatArray(skidMax * 2)
    private val skidSin = FloatArray(skidMax)
    private val skidCos = FloatArray(skidMax)
    private val skidActive = BooleanArray(skidMax)
    private var skidCursor = 0
    private var lastSkidS = -99.0

    private val sparkMax = 64
    private val spkX = FloatArray(sparkMax)
    private val spkY = FloatArray(sparkMax)
    private val spkZ = FloatArray(sparkMax)
    private val spkVx = FloatArray(sparkMax)
    private val spkVy = FloatArray(sparkMax)
    private val spkVz = FloatArray(sparkMax)
    private val spkLife = FloatArray(sparkMax)
    private val spkIsDebris = BooleanArray(sparkMax)
    private var spkCursor = 0

    private val smokeMax = 20
    private val smkX = FloatArray(smokeMax)
    private val smkY = FloatArray(smokeMax)
    private val smkZ = FloatArray(smokeMax)
    private val smkLife = FloatArray(smokeMax)
    private var smkCursor = 0
    private var smkTimer = 0f

    // Rolling frame pacing telemetry
    private val frameTimesMs = FloatArray(120)
    private var frameTimeCursor = 0
    private var frameTimeFilled = 0
    private var lastFrameNs = 0L
    private var lastTelemetryEmitNs = 0L
    private var slowFrameStreak = 0
    private var adaptiveLowDetail = false

    fun submitFrame(frame: EmberRenderFrame) {
        frameRef.set(frame)
        desiredTrackId.set(frame.trackId)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.14f, 0.17f, 0.21f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        worldProgram = buildProgram(WORLD_VS, WORLD_FS)
        texProgram = buildProgram(TEX_VS, TEX_FS)
        skyProgram = buildProgram(SKY_VS, SKY_FS)

        if (worldProgram == 0 || texProgram == 0 || skyProgram == 0) {
            onPerfSample(EmberPerfSnapshot(glError = "OpenGL ES 3 PBR shader compile failed"))
            return
        }

        wMvpLoc = GLES30.glGetUniformLocation(worldProgram, "uMvp")
        wModelLoc = GLES30.glGetUniformLocation(worldProgram, "uModel")
        wFogColorLoc = GLES30.glGetUniformLocation(worldProgram, "uFogColor")
        wFogStartLoc = GLES30.glGetUniformLocation(worldProgram, "uFogStart")
        wFogEndLoc = GLES30.glGetUniformLocation(worldProgram, "uFogEnd")
        wLightDirLoc = GLES30.glGetUniformLocation(worldProgram, "uLightDir")
        wSunColorLoc = GLES30.glGetUniformLocation(worldProgram, "uSunColor")
        wSkyFillLoc = GLES30.glGetUniformLocation(worldProgram, "uSkyFill")
        wEyePosLoc = GLES30.glGetUniformLocation(worldProgram, "uEyePos")
        wTimeSecLoc = GLES30.glGetUniformLocation(worldProgram, "uTimeSec")
        wAlphaLoc = GLES30.glGetUniformLocation(worldProgram, "uAlpha")
        wTintLoc = GLES30.glGetUniformLocation(worldProgram, "uTint")
        wWetRoadLoc = GLES30.glGetUniformLocation(worldProgram, "uWetRoad")
        wIsNightLoc = GLES30.glGetUniformLocation(worldProgram, "uIsNight")
        wStudioModeLoc = GLES30.glGetUniformLocation(worldProgram, "uStudioMode")
        wCedarDappleLoc = GLES30.glGetUniformLocation(worldProgram, "uCedarDapple")
        wAsphaltTexLoc = GLES30.glGetUniformLocation(worldProgram, "uAsphaltTex")
        wAsphaltDetailTexLoc = GLES30.glGetUniformLocation(worldProgram, "uAsphaltDetailTex")
        wAtlasTexLoc = GLES30.glGetUniformLocation(worldProgram, "uAtlasTex")
        wLocalPosLoc = GLES30.glGetUniformLocation(worldProgram, "uLocalPos")
            .let { if (it >= 0) it else GLES30.glGetUniformLocation(worldProgram, "uLocalPos[0]") }
        wLocalColLoc = GLES30.glGetUniformLocation(worldProgram, "uLocalCol")
            .let { if (it >= 0) it else GLES30.glGetUniformLocation(worldProgram, "uLocalCol[0]") }
        wNumLocalLightsLoc = GLES30.glGetUniformLocation(worldProgram, "uNumLocalLights")

        tMvpLoc = GLES30.glGetUniformLocation(texProgram, "uMvp")
        tTexLoc = GLES30.glGetUniformLocation(texProgram, "uTex")
        tFogColorLoc = GLES30.glGetUniformLocation(texProgram, "uFogColor")
        tFogStartLoc = GLES30.glGetUniformLocation(texProgram, "uFogStart")
        tFogEndLoc = GLES30.glGetUniformLocation(texProgram, "uFogEnd")
        tLightDirLoc = GLES30.glGetUniformLocation(texProgram, "uLightDir")
        tSunColorLoc = GLES30.glGetUniformLocation(texProgram, "uSunColor")
        tSkyFillLoc = GLES30.glGetUniformLocation(texProgram, "uSkyFill")
        tCedarDappleLoc = GLES30.glGetUniformLocation(texProgram, "uCedarDapple")
        tAlphaLoc = GLES30.glGetUniformLocation(texProgram, "uAlpha")

        sTexLoc = GLES30.glGetUniformLocation(skyProgram, "uTex")
        sPanLoc = GLES30.glGetUniformLocation(skyProgram, "uPan")
        sSpanLoc = GLES30.glGetUniformLocation(skyProgram, "uSpan")
        sTopYLoc = GLES30.glGetUniformLocation(skyProgram, "uTopY")
        sBottomYLoc = GLES30.glGetUniformLocation(skyProgram, "uBottomY")
        sSkyTintLoc = GLES30.glGetUniformLocation(skyProgram, "uSkyTint")
        sSunDirLoc = GLES30.glGetUniformLocation(skyProgram, "uSunDir")
        sCamYawLoc = GLES30.glGetUniformLocation(skyProgram, "uCamYaw")
        sStudioLoc = GLES30.glGetUniformLocation(skyProgram, "uStudio")
        sNightLoc = GLES30.glGetUniformLocation(skyProgram, "uNight")

        pbrTexSet?.release()
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val hBmp = BitmapFactory.decodeResource(context.resources, R.drawable.ember_horizon, opts)
        pbrTexSet = EmberPbrTextures.buildAll(hBmp)
        hBmp?.recycle()

        carBodyMeshCache.clear()
        wheelMeshCache.clear()
        carLodUsingLite.clear()
        for (pair in glbCarFamilies.values) {
            pair.full?.release()
            pair.lite?.release()
        }
        glbCarFamilies.clear()
        glbCarFamilies["ember_gt"] = GlbCarPair(
            full = EmberGlbLoader.loadCarFromAssets(context, "ember/Ember_GT.glb"),
            lite = EmberGlbLoader.loadCarFromAssets(context, "ember/Ember_GT_Lite.glb"),
        )
        for (fam in arrayOf("shoreline_s", "ridge_rx", "apex_club")) {
            glbCarFamilies[fam] = GlbCarPair(
                full = EmberGlbLoader.loadCarFromAssets(context, "ember/cars/$fam.glb"),
                lite = EmberGlbLoader.loadCarFromAssets(context, "ember/cars/${fam}_lite.glb"),
            )
        }
        buildStaticCarAndSkyBuffers()

        val fxIds = IntArray(1)
        GLES30.glGenBuffers(1, fxIds, 0)
        fxVboId = fxIds[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fxVboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 24000 * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        camInitialized = false
        uploadedTrackKey = ""
        uploadedTrackId = -1
        mirrorHasValidFrame = false
        initMirrorFbo()
    }

    private fun initMirrorFbo() {
        if (mirrorFboId != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(mirrorFboId), 0)
            mirrorFboId = 0
        }
        if (mirrorTexId != 0) {
            GLES30.glDeleteTextures(1, intArrayOf(mirrorTexId), 0)
            mirrorTexId = 0
        }
        if (mirrorDepthRboId != 0) {
            GLES30.glDeleteRenderbuffers(1, intArrayOf(mirrorDepthRboId), 0)
            mirrorDepthRboId = 0
        }
        val fbos = IntArray(1)
        val texs = IntArray(1)
        val rbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        GLES30.glGenTextures(1, texs, 0)
        GLES30.glGenRenderbuffers(1, rbos, 0)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texs[0])
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, mirrorFboW, mirrorFboH, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, rbos[0])
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, mirrorFboW, mirrorFboH)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbos[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texs[0], 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, rbos[0])
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)
        if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) {
            mirrorFboId = fbos[0]
            mirrorTexId = texs[0]
            mirrorDepthRboId = rbos[0]
        } else {
            GLES30.glDeleteFramebuffers(1, fbos, 0)
            GLES30.glDeleteTextures(1, texs, 0)
            GLES30.glDeleteRenderbuffers(1, rbos, 0)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = max(1, width)
        viewportH = max(1, height)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNs = System.nanoTime()
        val dtRawSec = if (lastFrameNs == 0L) 1.0 / 60.0 else (nowNs - lastFrameNs) / 1_000_000_000.0
        if (lastFrameNs != 0L) {
            val ms = (nowNs - lastFrameNs) / 1_000_000f
            frameTimesMs[frameTimeCursor] = ms
            frameTimeCursor = (frameTimeCursor + 1) % frameTimesMs.size
            frameTimeFilled = min(frameTimesMs.size, frameTimeFilled + 1)
            val intentionalLow = frameRef.get()?.let { it.lowDetail || it.reducedMotion || it.qualityTier == com.duelarena.core.EmberQualityTier.LOW } == true
            if (!intentionalLow && ms > 33.5f) {
                slowFrameStreak++
                if (slowFrameStreak > 25) adaptiveLowDetail = true
            } else {
                slowFrameStreak = max(0, slowFrameStreak - 1)
                if (slowFrameStreak == 0) adaptiveLowDetail = false
            }
            if (nowNs - lastTelemetryEmitNs > 1_000_000_000L && frameTimeFilled > 10) {
                lastTelemetryEmitNs = nowNs
                emitPerfSnapshot()
            }
        }
        lastFrameNs = nowNs
        lastRenderDtSec = dtRawSec.coerceIn(0.001, 0.05)

        onBeforeFrameDraw?.invoke(dtRawSec)

        val frame = frameRef.get() ?: return
        if (worldProgram == 0) return

        val isNightVbo = frame.timeOfDay == EmberTimeOfDay.NIGHT && !frame.isStudioInspect
        // Keep track VBO key independent of transient adaptiveLowDetail so the GL thread never stalls rebuilding track meshes mid-race
        val isLowVbo = frame.reducedMotion || frame.lowDetail || frame.qualityTier == com.duelarena.core.EmberQualityTier.LOW
        val desiredKey = "${frame.trackId}_${frame.track.name}_${frame.track.len}_${frame.track.a}_${frame.hazardsEnabled}_${frame.features.size}_${frame.reversed}_${frame.mirrored}_${frame.classicHandling}_${isNightVbo}_${isLowVbo}"
        if (uploadedTrackKey != desiredKey) {
            uploadTrackVbos(frame.track, frame.road, frame.features, isNight = isNightVbo, lowTier = isLowVbo)
            uploadedTrackKey = desiredKey
            skidActive.fill(false)
            lastSkidS = -99.0
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val focusCar = frame.cars.getOrNull(frame.focusCarIndex) ?: frame.cars.firstOrNull() ?: return
        if (frame.isSplitScreen && frame.cars.size >= 2) {
            val player1 = frame.cars[0]
            val player2 = frame.cars[1]
            val landscapeSplit = viewportW > viewportH
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            if (landscapeSplit) {
                val halfW = max(1, viewportW / 2)
                renderViewport(frame, player1, 0, 0, halfW, viewportH, forceHideFocusCar = false)
                GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
                renderViewport(frame, player2, halfW, 0, viewportW - halfW, viewportH, forceHideFocusCar = false)
            } else {
                val halfH = max(1, viewportH / 2)
                renderViewport(frame, player1, 0, halfH, viewportW, viewportH - halfH, forceHideFocusCar = false)
                GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
                renderViewport(frame, player2, 0, 0, viewportW, halfH, forceHideFocusCar = false)
            }
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glViewport(0, 0, viewportW, viewportH)
        } else {
            renderViewport(frame, focusCar, 0, 0, viewportW, viewportH, forceHideFocusCar = false)
        }
    }

    private fun renderViewport(
        frame: EmberRenderFrame,
        focusCar: EmberRenderCarPose,
        vpX: Int,
        vpY: Int,
        vpW: Int,
        vpH: Int,
        forceHideFocusCar: Boolean,
        isMirrorPass: Boolean = false,
    ) {
        GLES30.glViewport(vpX, vpY, vpW, vpH)
        if (frame.isSplitScreen || isMirrorPass) GLES30.glScissor(vpX, vpY, vpW, vpH)

        val ratio = vpW.toFloat() / max(1, vpH).toFloat()
        val portrait = ratio < 1.02f
        val s = focusCar.s
        val track = frame.track
        val ref = EmberEngine.at(frame.road, s)
        val low = isMirrorPass || frame.reducedMotion || frame.lowDetail || frame.qualityTier == com.duelarena.core.EmberQualityTier.LOW || adaptiveLowDetail
        val highTier = !low && frame.qualityTier == com.duelarena.core.EmberQualityTier.HIGH
        val dt = lastRenderDtSec
        val secInfo = EmberEngine.sectorAt(track, s)

        val camMode = if (frame.isReplaySession && !isMirrorPass) {
            when (frame.replayCamMode) {
                com.duelarena.core.EmberReplayCamMode.COCKPIT -> EmberCameraMode.COCKPIT
                else -> EmberCameraMode.CLOSE
            }
        } else if (frame.farCamera && frame.cameraMode == EmberCameraMode.CLOSE) {
            EmberCameraMode.FAR
        } else {
            frame.cameraMode
        }
        if (!camInitialized || abs(s - camLastS) > 35.0) {
            camInitialized = true
            camYawSmooth = ref.a * 0.72 + EmberEngine.heading(track, s + 22.0) * 0.28 + focusCar.yaw * 0.08
            camSideSmooth = focusCar.x
            camGradeSmooth = (EmberEngine.height(track, s + 8.0) - EmberEngine.height(track, s - 12.0)) / 20.0
            camFovSurgeDeg = 0f
            camSlidePullback = 0f
            camBoostPullback = 0f
            camShakeAmp = 0f
            camShakeTimer = 0f
            lastPlayerHitTickSeen = focusCar.lastHitTick
            camFinishAnchorS = -1.0
        }
        if (!isMirrorPass && focusCar.lastHitTick > lastPlayerHitTickSeen && !frame.isMenuPreview && !frame.isPhotoMode) {
            lastPlayerHitTickSeen = focusCar.lastHitTick
            val sev = focusCar.impactSeverity.toFloat().coerceIn(0.28f, 1.0f)
            if (!frame.reducedMotion) {
                camShakeAmp = max(camShakeAmp, 0.14f + sev * 0.28f)
                camShakeTimer = max(camShakeTimer, 0.22f + sev * 0.20f)
            }
        }
        if (!isMirrorPass && camShakeTimer > 0f) {
            camShakeTimer = max(0f, camShakeTimer - dt.toFloat())
            camShakeAmp *= kotlin.math.exp(-dt * 11.0).toFloat()
        } else if (!isMirrorPass) {
            camShakeAmp = 0f
        }
        camLastS = s

        val driftExitLookBias = if (!low && abs(focusCar.slide) > 0.25) {
            (EmberEngine.heading(track, s + 32.0) - ref.a) * 0.22 * focusCar.slide.coerceIn(0.0, 1.0)
        } else 0.0
        val rawYawTarget = ref.a * 0.72 + EmberEngine.heading(track, s + 22.0) * 0.28 + driftExitLookBias + focusCar.yaw * 0.08
        val rawGradeTarget = (EmberEngine.height(track, s + 8.0) - EmberEngine.height(track, s - 12.0)) / 20.0
        val dampYaw = 1.0 - kotlin.math.exp(-dt * 10.5)
        val dampSide = 1.0 - kotlin.math.exp(-dt * 11.5)
        val dampFov = (1.0 - kotlin.math.exp(-dt / 0.10)).toFloat()

        camYawSmooth += (rawYawTarget - camYawSmooth) * dampYaw
        camSideSmooth += (focusCar.x - camSideSmooth) * dampSide
        camGradeSmooth += (rawGradeTarget - camGradeSmooth) * dampYaw

        // At normal cruising speed keep FOV steady; add modest +3 deg boost surge only when boosting
        val activeSurge = if (low || frame.effectsDisabled || frame.isPhotoMode || frame.isFinishReplay || !focusCar.boost) 0f else focusCar.surge.toFloat()
        camFovSurgeDeg += (activeSurge - camFovSurgeDeg) * dampFov
        camBoostPullback += (activeSurge * 0.35f - camBoostPullback) * dampFov
        val targetSlidePull = if (low || frame.effectsDisabled || frame.isPhotoMode || frame.isFinishReplay) 0f else (focusCar.slide.toFloat().coerceIn(0f, 1f) * 0.55f)
        camSlidePullback += (targetSlidePull - camSlidePullback) * dampFov

        val chaseFraming = EmberCameraFraming.closeChase(
            aspect = ratio,
            widePreset = camMode == EmberCameraMode.FAR,
            boostSurge = camFovSurgeDeg,
            fovBiasDeg = frame.cameraFovBiasDeg,
            heightBiasM = frame.cameraHeightBiasM,
            distBiasM = frame.cameraDistBiasM,
        )

        val deep: Double
        val camYaw: Double
        val eyeX: Float
        val eyeY: Float
        val eyeZ: Float
        val lookEngineX: Double
        val lookEngineZ: Double
        val lookY: Float
        val grade = camGradeSmooth

        val carAnchorX = ref.x + cos(ref.a) * focusCar.x
        val carAnchorZ = ref.z - sin(ref.a) * focusCar.x
        val isCockpit = !isMirrorPass && camMode == EmberCameraMode.COCKPIT && !frame.isMenuPreview && !frame.isPhotoMode && !frame.isFinishReplay

        val vfovUsed: Float
        var upVecX = 0f
        var upVecY = 1f
        var upVecZ = 0f

        if (isMirrorPass) {
            camYaw = ref.a + PI + focusCar.yaw * 0.25
            val sa = sin(camYaw); val ca = cos(camYaw)
            val mx = carAnchorX
            val mz = carAnchorZ
            eyeX = mx.toFloat()
            eyeZ = -mz.toFloat()
            eyeY = (ref.y + focusCar.jumpY + 1.24).toFloat()
            lookEngineX = mx + sa * 36.0
            lookEngineZ = mz + ca * 36.0
            lookY = (ref.y + focusCar.jumpY + 1.05 - grade * 24.0).toFloat()
            vfovUsed = 28f
        } else if (frame.isPhotoMode) {
            val orbitRad = camYawSmooth + (frame.photoOrbitDeg * PI / 180.0)
            camYaw = orbitRad
            val sa = sin(orbitRad); val ca = cos(orbitRad)
            val radius = (5.4f / frame.photoZoom.coerceIn(0.55f, 2.2f)).coerceIn(2.4f, 11.5f).toDouble()
            eyeX = (carAnchorX - sa * radius).toFloat()
            eyeZ = -(carAnchorZ - ca * radius).toFloat()
            eyeY = (ref.y + focusCar.jumpY + 1.35 + frame.photoHeightOffsetM.coerceIn(-0.6f, 4.0f)).toFloat()
            lookEngineX = carAnchorX
            lookEngineZ = carAnchorZ
            lookY = (ref.y + focusCar.jumpY + 0.68).toFloat()
            vfovUsed = frame.photoFovDeg.coerceIn(22f, 75f)
            if (abs(frame.photoTiltDeg) > 0.2f) {
                val fx = (lookEngineX - eyeX).toFloat()
                val fy = (lookY - eyeY)
                val fz = (-lookEngineZ - eyeZ).toFloat()
                val fLen = max(1e-3f, kotlin.math.sqrt(fx * fx + fy * fy + fz * fz))
                val rx = -(fz / fLen); val rz = (fx / fLen)
                val rLen = max(1e-3f, kotlin.math.sqrt(rx * rx + rz * rz))
                val tiltRad = frame.photoTiltDeg * (PI / 180.0).toFloat()
                upVecX = (rx / rLen) * sin(tiltRad)
                upVecY = cos(tiltRad)
                upVecZ = (rz / rLen) * sin(tiltRad)
            }
        } else if (frame.isFinishReplay) {
            if (camFinishAnchorS < 0.0) camFinishAnchorS = min(frame.totalDistance.toDouble() - 10.0, s + 24.0)
            val camTrackNode = EmberEngine.at(frame.road, camFinishAnchorS)
            val sideOffset = 7.4
            eyeX = (camTrackNode.x + cos(camTrackNode.a) * sideOffset).toFloat()
            eyeZ = -(camTrackNode.z - sin(camTrackNode.a) * sideOffset).toFloat()
            eyeY = (camTrackNode.y + 2.15).toFloat()
            lookEngineX = carAnchorX
            lookEngineZ = carAnchorZ
            lookY = (ref.y + focusCar.jumpY + 0.72).toFloat()
            camYaw = atan2(lookEngineX - eyeX, -eyeZ - lookEngineZ)
            vfovUsed = if (portrait) 52f else 40f
        } else if (frame.isReplaySession && frame.replayCamMode == com.duelarena.core.EmberReplayCamMode.WHEEL) {
            camYaw = ref.a + focusCar.yaw
            val sa = sin(camYaw); val ca = cos(camYaw)
            val wheelAnchorX = ref.x + cos(ref.a) * (focusCar.x - 1.38) - sa * 1.95
            val wheelAnchorZ = ref.z - sin(ref.a) * (focusCar.x - 1.38) - ca * 1.95
            eyeX = wheelAnchorX.toFloat()
            eyeZ = -wheelAnchorZ.toFloat()
            eyeY = (ref.y + focusCar.jumpY + 0.56).toFloat()
            lookEngineX = carAnchorX + sa * 5.0
            lookEngineZ = carAnchorZ + ca * 5.0
            lookY = (ref.y + focusCar.jumpY + 0.52).toFloat()
            vfovUsed = 54f
        } else if (frame.isReplaySession && (frame.replayCamMode == com.duelarena.core.EmberReplayCamMode.TRACKSIDE || frame.replayCamMode == com.duelarena.core.EmberReplayCamMode.BROADCAST)) {
            val isBroad = frame.replayCamMode == com.duelarena.core.EmberReplayCamMode.BROADCAST
            val shotSpan = if (isBroad) 72.0 else 88.0
            val blockIdx = floor(s / shotSpan).toInt()
            val anchorS = (blockIdx * shotSpan + if (isBroad) 46.0 else 56.0).coerceIn(12.0, max(20.0, frame.totalDistance.toDouble() - 12.0))
            val camNode = EmberEngine.at(frame.road, anchorS)
            val camVariant = blockIdx and 3
            val sideOffset = if (isBroad && camVariant == 2) -5.4 else if (blockIdx % 2 == 0) 6.6 else -6.4
            val camElev = when {
                isBroad && camVariant == 1 -> 4.8
                isBroad && camVariant == 3 -> 1.15
                else -> 2.9
            }
            eyeX = (camNode.x + cos(camNode.a) * sideOffset).toFloat()
            eyeZ = -(camNode.z - sin(camNode.a) * sideOffset).toFloat()
            eyeY = (camNode.y + camElev).toFloat()
            lookEngineX = carAnchorX
            lookEngineZ = carAnchorZ
            lookY = (ref.y + focusCar.jumpY + 0.72).toFloat()
            camYaw = atan2(lookEngineX - eyeX, -eyeZ - lookEngineZ)
            vfovUsed = if (isBroad && camVariant == 3) 48f else 38f
        } else if (isCockpit) {
            camYaw = camYawSmooth + (if (frame.lookBack) PI else (frame.lookYawOffsetDeg * PI / 180.0))
            val sa = sin(camYaw); val ca = cos(camYaw)
            val driverLat = focusCar.x - 0.30
            val eyeEngineX = ref.x + cos(ref.a) * driverLat - sa * 0.14
            val eyeEngineZ = ref.z - sin(ref.a) * driverLat - ca * 0.14
            eyeX = eyeEngineX.toFloat()
            eyeZ = -eyeEngineZ.toFloat()
            eyeY = (ref.y + focusCar.jumpY + 1.07).toFloat()
            lookEngineX = eyeEngineX + sa * 28.0
            lookEngineZ = eyeEngineZ + ca * 28.0
            lookY = (ref.y + focusCar.jumpY + 0.96 + (if (frame.lookBack) -grade else grade) * 22.0).toFloat()
            vfovUsed = if (portrait) 56f else 46f
        } else {
            // Calibrated Close Chase (28-32% width, rear tyre ~78% Y, horizon ~40% Y on 16:9), Look-Back, Hood & Bumper
            val baseDeep = when (camMode) {
                EmberCameraMode.HOOD -> 0.55
                EmberCameraMode.BUMPER -> -1.4
                else -> chaseFraming.distanceBehindM.toDouble()
            }
            deep = baseDeep + camSlidePullback + camBoostPullback
            val sweepYaw = if (!frame.reducedMotion && frame.introSweepFrac > 0.001f) {
                sin(frame.introSweepFrac * PI).toFloat() * 0.42
            } else 0.0
            val lookYawExtra = if (frame.lookBack) PI else (frame.lookYawOffsetDeg * PI / 180.0)
            camYaw = camYawSmooth + sweepYaw + lookYawExtra
            val sa = sin(camYaw); val ca = cos(camYaw)
            val smoothAnchorX = ref.x + cos(ref.a) * (camSideSmooth - (if (low) 0.0 else focusCar.slide * 0.025))
            val smoothAnchorZ = ref.z - sin(ref.a) * (camSideSmooth - (if (low) 0.0 else focusCar.slide * 0.025))
            val eyeEngineX = smoothAnchorX - sa * deep
            val eyeEngineZ = smoothAnchorZ - ca * deep
            val camH = when (camMode) {
                EmberCameraMode.HOOD -> 1.48
                EmberCameraMode.BUMPER -> 0.74
                else -> chaseFraming.heightAboveRoadM.toDouble()
            }
            eyeY = (ref.y + focusCar.jumpY + camH - (if (frame.lookBack) -grade else grade) * deep).toFloat()
            eyeX = eyeEngineX.toFloat()
            eyeZ = -eyeEngineZ.toFloat()

            val lookDist = 28.0
            val centerOffsetX = if (frame.isMenuPreview && !portrait) -1.8f else 0f
            lookEngineX = eyeEngineX + sa * lookDist + ca * centerOffsetX
            lookEngineZ = eyeEngineZ + ca * lookDist - sa * centerOffsetX
            lookY = when (camMode) {
                EmberCameraMode.HOOD -> (ref.y + 1.12 + grade * lookDist).toFloat()
                EmberCameraMode.BUMPER -> (ref.y + 0.65 + grade * lookDist).toFloat()
                else -> {
                    val pitchTan = kotlin.math.tan(chaseFraming.pitchDownDeg * PI / 180.0)
                    (eyeY + ((if (frame.lookBack) -grade else grade) * (deep + lookDist)) - lookDist * pitchTan).toFloat()
                }
            }
            vfovUsed = chaseFraming.verticalFovDeg
        }

        // Extended far clip (680m) keeps distant 3D ridges, Lake Asahi opposite shore & snow volcanic summit cleanly visible!
        Matrix.perspectiveM(projMatrix, 0, vfovUsed, ratio, 0.42f, 680f)
        if (isMirrorPass) {
            // Horizontal mirror flip so right mirror side maps cleanly like a physical automotive mirror
            Matrix.scaleM(projMatrix, 0, -1f, 1f, 1f)
        }
        var shakeX = 0f
        var shakeY = 0f
        var shakeRoll = 0f
        if (!isMirrorPass && !frame.reducedMotion && !frame.isPhotoMode && camShakeAmp > 0.004f) {
            val tSh = frame.timeSec.toFloat() * 58f
            shakeX = sin(tSh * 1.13f) * camShakeAmp * 0.65f
            shakeY = cos(tSh * 1.57f) * camShakeAmp * 0.45f
            shakeRoll = sin(tSh * 0.91f) * camShakeAmp * 0.06f
            upVecX += shakeRoll
        }
        Matrix.setLookAtM(
            viewMatrix, 0,
            eyeX + shakeX, eyeY + shakeY, eyeZ,
            lookEngineX.toFloat() + shakeX * 0.35f, lookY + shakeY * 0.35f, (-lookEngineZ).toFloat(),
            upVecX, upVecY, upVecZ,
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        eyeXRef = eyeX
        eyeZRef = eyeZ

        val isSnow = !frame.isStudioInspect && frame.weather == EmberWeather.SNOW
        val isThunderStorm = !frame.isStudioInspect && frame.weather == EmberWeather.STORM
        val isStormRain = !frame.isStudioInspect && (frame.sabotageRainActive || frame.weather == EmberWeather.RAIN || isThunderStorm || (frame.weather == EmberWeather.DYNAMIC && ((s / 550.0).toInt() % 2 == 1)))
        val isSummitBlueHour = !frame.isStudioInspect && track.id == 2 && frame.timeOfDay == EmberTimeOfDay.SUNSET
        val isFog = !frame.isStudioInspect && (frame.weather == EmberWeather.FOG || isStormRain || isSnow || (track.id == 2 && secInfo.lakeDir != 0))
        val isNightScene = !frame.isStudioInspect && frame.timeOfDay == EmberTimeOfDay.NIGHT
        val photoExposureScale = if (frame.isPhotoMode && abs(frame.photoExposureEv) > 0.01f) {
            Math.pow(2.0, frame.photoExposureEv.toDouble().coerceIn(-0.8, 0.9)).toFloat()
        } else 1.0f
        val lightningFlashBoost = if ((isStormRain || isThunderStorm) && !frame.reducedFlashes && !frame.reducedMotion && !frame.isStudioInspect) {
            val period = if (isThunderStorm) 5.2 else 11.3
            val cyc = frame.timeSec % period
            if (cyc in 0.0..0.15) (if (isThunderStorm) 0.95f else 0.45f) else 0f
        } else 0f

        // Calibrated Sun Direction from Camera Right (warm low afternoon sun at +Right/+Ahead casting left/rear-left shadows)
        val sunX: Float
        val sunY: Float
        val sunZ: Float
        val sunR: Float; val sunG: Float; val sunB: Float
        val fillR: Float; val fillG: Float; val fillB: Float
        val fogR: Float; val fogG: Float; val fogB: Float
        val skyTintR: Float; val skyTintG: Float; val skyTintB: Float
        var worldR = 1f; var worldG = 1f; var worldB = 1f

        when {
            frame.isStudioInspect -> {
                // Calibrated Neutral White Studio Lighting (for inspecting curved ruby reflections during slow orbit)
                sunX = 0.45f; sunY = 0.78f; sunZ = 0.42f
                sunR = 2.45f; sunG = 2.45f; sunB = 2.45f
                fillR = 0.75f; fillG = 0.77f; fillB = 0.80f
                fogR = 0.28f; fogG = 0.30f; fogB = 0.34f
                skyTintR = 0.85f; skyTintG = 0.85f; skyTintB = 0.85f
            }
            isNightScene -> {
                sunX = 0.55f; sunY = 0.38f; sunZ = 0.65f
                sunR = 0.22f; sunG = 0.27f; sunB = 0.42f
                fillR = 0.09f; fillG = 0.13f; fillB = 0.22f
                fogR = 0.08f; fogG = 0.11f; fogB = 0.19f
                skyTintR = 0.22f; skyTintG = 0.28f; skyTintB = 0.46f
            }
            frame.timeOfDay == EmberTimeOfDay.DUSK || isSummitBlueHour -> {
                sunX = 0.74f; sunY = 0.28f; sunZ = 0.60f
                sunR = if (isSummitBlueHour) 1.55f else 1.85f
                sunG = if (isSummitBlueHour) 1.48f else 1.55f
                sunB = if (isSummitBlueHour) 1.75f else 1.38f
                fillR = 0.34f; fillG = 0.48f; fillB = 0.78f
                fogR = if (isSummitBlueHour) 0.30f else 0.44f
                fogG = if (isSummitBlueHour) 0.39f else 0.42f
                fogB = if (isSummitBlueHour) 0.58f else 0.54f
                skyTintR = if (isSummitBlueHour) 0.55f else 0.72f
                skyTintG = if (isSummitBlueHour) 0.62f else 0.66f
                skyTintB = if (isSummitBlueHour) 0.86f else 0.78f
            }
            secInfo.inTunnel -> {
                sunX = 0.25f; sunY = 0.90f; sunZ = 0.35f
                sunR = 0.55f; sunG = 0.52f; sunB = 0.48f
                fillR = 0.16f; fillG = 0.16f; fillB = 0.18f
                fogR = 0.16f; fogG = 0.15f; fogB = 0.14f
                skyTintR = 0.40f; skyTintG = 0.40f; skyTintB = 0.45f
            }
            else -> {
                // Warm low sun from camera right + soft blue sky shadow fill (high sunlit contrast, grounded dark tarmac)
                sunX = 0.78f; sunY = 0.36f; sunZ = 0.44f
                sunR = if (isSnow) 2.25f else if (isThunderStorm) 1.05f else if (isStormRain) 1.55f else 3.45f
                sunG = if (isSnow) 2.38f else if (isThunderStorm) 1.15f else if (isStormRain) 1.60f else 2.85f
                sunB = if (isSnow) 2.65f else if (isThunderStorm) 1.38f else if (isStormRain) 1.75f else 2.10f
                fillR = if (isSnow) 0.46f else if (isStormRain) 0.24f else 0.19f
                fillG = if (isSnow) 0.52f else if (isStormRain) 0.29f else 0.29f
                fillB = if (isSnow) 0.64f else if (isStormRain) 0.38f else 0.48f
                fogR = if (isSnow) 0.74f else if (isThunderStorm) 0.38f else if (isStormRain) 0.50f else 0.66f
                fogG = if (isSnow) 0.79f else if (isThunderStorm) 0.42f else if (isStormRain) 0.56f else 0.72f
                fogB = if (isSnow) 0.87f else if (isThunderStorm) 0.50f else if (isStormRain) 0.64f else 0.80f
                skyTintR = if (isSnow) 0.88f else if (isStormRain) 0.72f else 1.0f
                skyTintG = if (isSnow) 0.92f else if (isStormRain) 0.76f else 1.0f
                skyTintB = if (isSnow) 1.00f else if (isStormRain) 0.84f else 1.0f
            }
        }
        val sunLen = kotlin.math.sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ)
        val nSunX = sunX / sunLen; val nSunY = sunY / sunLen; val nSunZ = sunZ / sunLen
        val flashMult = 1.0f + lightningFlashBoost
        val effSunR = sunR * photoExposureScale * flashMult
        val effSunG = sunG * photoExposureScale * flashMult
        val effSunB = sunB * photoExposureScale * flashMult
        val effFillR = fillR * photoExposureScale * (1.0f + lightningFlashBoost * 0.6f)
        val effFillG = fillG * photoExposureScale * (1.0f + lightningFlashBoost * 0.6f)
        val effFillB = fillB * photoExposureScale * (1.0f + lightningFlashBoost * 0.6f)

        when (frame.colorBlindMode) {
            EmberColorBlindMode.DEUTERANOPIA -> { worldR *= 1.04f; worldG *= 0.95f; worldB *= 1.08f }
            EmberColorBlindMode.PROTANOPIA -> { worldR *= 0.94f; worldG *= 1.04f; worldB *= 1.10f }
            EmberColorBlindMode.TRITANOPIA -> { worldR *= 1.08f; worldG *= 1.02f; worldB *= 0.92f }
            EmberColorBlindMode.OFF -> Unit
        }

        // 1. Procedural Sky, Clouds & Far Horizon Rim
        drawSkyBackdrop(
            grade = grade.toFloat(),
            camYaw = camYaw.toFloat(),
            portrait = portrait,
            menu = frame.isMenuPreview,
            tintR = skyTintR, tintG = skyTintG, tintB = skyTintB,
            sunX = nSunX, sunY = nSunY, sunZ = nSunZ,
            isStudio = frame.isStudioInspect,
            isNight = isNightScene,
        )

        val fogEnd = when {
            frame.isStudioInspect -> 340f
            secInfo.inTunnel -> 145f
            isFog -> 210f
            low -> 410f
            highTier -> 600f
            else -> 540f
        }
        val fogStart = if (isFog || secInfo.inTunnel) 55f else 165f
        val wetShaderStrength = when {
            frame.isStudioInspect -> 0f
            !isStormRain -> 0f
            low -> if (isNightScene) 0.30f else 0f
            highTier -> 1.0f
            else -> 0.78f
        }
        val visAtten = when {
            secInfo.inTunnel -> 0.85f
            isFog && isStormRain -> 0.76f
            isFog -> 0.82f
            else -> 1.0f
        }
        val cedarDappleVal = if (!frame.isStudioInspect && !isNightScene && (track.id == EmberEngine.BREAKWATER_TRACK_ID || track.id == 1 || (track.id == 0 && s < 320.0))) {
            if (isStormRain) 0.25f else 1.0f
        } else 0.0f

        if (cachedLightsTrackId != track.id || cachedLightsMirrored != track.mirrored) {
            cachedTrackLights = EmberEngine.localLightsForTrack(track)
            cachedLightsTrackId = track.id
            cachedLightsMirrored = track.mirrored
        }
        val roadLightCount = if ((isNightScene || secInfo.inTunnel) && !frame.isStudioInspect) {
            populateSceneLights(frame, cachedTrackLights, s, low, highTier, isStormRain, visAtten, forRoadPass = true)
        } else 0

        val lapLen = max(1, frame.trackLen)
        val curLap = if (frame.classicHandling || s < 0.0) 0 else floor(s / lapLen).toInt()
        val remS = if (frame.classicHandling) s else (s - curLap * lapLen)
        val lookAheadSpan = if (isMirrorPass) 135 else if (low) 250 else 360

        val tex = pbrTexSet
        fun bindPbrWorldProgram(wetVal: Float, numLights: Int, useCarLights: Boolean) {
            GLES30.glUseProgram(worldProgram)
            GLES30.glUniform3f(wFogColorLoc, fogR, fogG, fogB)
            GLES30.glUniform1f(wFogStartLoc, fogStart)
            GLES30.glUniform1f(wFogEndLoc, fogEnd)
            GLES30.glUniform3f(wLightDirLoc, nSunX, nSunY, nSunZ)
            GLES30.glUniform3f(wSunColorLoc, effSunR, effSunG, effSunB)
            GLES30.glUniform3f(wSkyFillLoc, effFillR, effFillG, effFillB)
            GLES30.glUniform3f(wEyePosLoc, eyeX, eyeY, eyeZ)
            GLES30.glUniform1f(wTimeSecLoc, (frame.timeSec % 600.0).toFloat())
            GLES30.glUniform1f(wAlphaLoc, 1.0f)
            GLES30.glUniform4f(wTintLoc, worldR, worldG, worldB, 1f)
            GLES30.glUniform1f(wWetRoadLoc, wetVal)
            GLES30.glUniform1f(wIsNightLoc, if (isNightScene) 1.0f else 0.0f)
            GLES30.glUniform1f(wStudioModeLoc, if (frame.isStudioInspect) 1.0f else 0.0f)
            GLES30.glUniform1f(wCedarDappleLoc, cedarDappleVal)
            if (tex != null) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.asphaltAlbedoTexId)
                GLES30.glUniform1i(wAsphaltTexLoc, 0)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.asphaltDetailTexId)
                GLES30.glUniform1i(wAsphaltDetailTexLoc, 1)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.foliageStoneAtlasTexId)
                GLES30.glUniform1i(wAtlasTexLoc, 2)
            }
            GLES30.glUniform1i(wNumLocalLightsLoc, numLights)
            if (numLights > 0) {
                val lp = if (useCarLights) carLightPosArr else localLightPosArr
                val lc = if (useCarLights) carLightColArr else localLightColArr
                if (wLocalPosLoc >= 0) GLES30.glUniform4fv(wLocalPosLoc, 4, lp, 0)
                if (wLocalColLoc >= 0) GLES30.glUniform4fv(wLocalColLoc, 4, lc, 0)
            }
        }

        fun drawTrackLapSlice(nodeStart: Int, nodeEnd: Int, lapIndex: Int) {
            if (nodeStart >= nodeEnd || frame.isStudioInspect) return
            Matrix.setIdentityM(modelMatrix, 0)
            if (lapIndex != 0 && !frame.classicHandling) {
                Matrix.translateM(modelMatrix, 0, (lapIndex * frame.lapSpanX).toFloat(), 0f, -(lapIndex * frame.lapSpanZ).toFloat())
            }
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

            if (roadVboId != 0) {
                val firstV = roadStartByNode[nodeStart]
                val count = (roadStartByNode[nodeEnd] + roadCountByNode[nodeEnd]) - firstV
                if (count > 0) {
                    bindPbrWorldProgram(wetShaderStrength, roadLightCount, useCarLights = false)
                    GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
                    GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
                    bindWorldBuffer(roadVboId)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, firstV, count)
                }
            }
            if (propVboId != 0 && tex != null) {
                val firstP = propStartByNode[nodeStart]
                val count = (propStartByNode[nodeEnd] + propCountByNode[nodeEnd]) - firstP
                if (count > 0) {
                    GLES30.glDisableVertexAttribArray(2)
                    GLES30.glDisableVertexAttribArray(3)
                    GLES30.glUseProgram(texProgram)
                    GLES30.glUniformMatrix4fv(tMvpLoc, 1, false, mvpMatrix, 0)
                    GLES30.glUniform3f(tFogColorLoc, fogR, fogG, fogB)
                    GLES30.glUniform1f(tFogStartLoc, fogStart)
                    GLES30.glUniform1f(tFogEndLoc, fogEnd)
                    GLES30.glUniform3f(tLightDirLoc, nSunX, nSunY, nSunZ)
                    GLES30.glUniform3f(tSunColorLoc, effSunR, effSunG, effSunB)
                    GLES30.glUniform3f(tSkyFillLoc, effFillR, effFillG, effFillB)
                    GLES30.glUniform1f(tCedarDappleLoc, cedarDappleVal)
                    GLES30.glUniform1f(tAlphaLoc, 1.0f)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.foliageStoneAtlasTexId)
                    GLES30.glUniform1i(tTexLoc, 0)
                    bindTexBuffer(propVboId)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, firstP, count)
                }
            }
        }

        val maxNodeAvail = roadStartByNode.size - 2
        if (maxNodeAvail > 2) {
            val minSeg = (floor(remS).toInt() - 24 + trackNodeOffset).coerceIn(0, maxNodeAvail)
            val maxSeg = (floor(remS).toInt() + lookAheadSpan + trackNodeOffset).coerceIn(minSeg + 1, maxNodeAvail)
            drawTrackLapSlice(minSeg, maxSeg, curLap)
            if (!frame.classicHandling && remS + lookAheadSpan > lapLen && (curLap + 1 < frame.laps || frame.isMenuPreview)) {
                val overflowEnd = (floor(remS + lookAheadSpan - lapLen).toInt() + trackNodeOffset).coerceIn(trackNodeOffset + 1, maxNodeAvail)
                drawTrackLapSlice(trackNodeOffset, overflowEnd, curLap + 1)
            }
        }

        // Studio pedestal floor under vehicle when inspecting under neutral white lighting
        if (frame.isStudioInspect && chassisShadowVboId != 0) {
            bindPbrWorldProgram(0f, 0, useCarLights = false)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, carAnchorX.toFloat(), ref.y.toFloat(), -carAnchorZ.toFloat())
            Matrix.scaleM(modelMatrix, 0, 2.2f, 1f, 2.2f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            bindWorldBuffer(chassisShadowVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, chassisShadowVertexCount)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // Dynamic Obstacles, Skidmarks, Real Water-Only Spray & Vehicles
        val hideFocusMesh = forceHideFocusCar || camMode == EmberCameraMode.HOOD || camMode == EmberCameraMode.BUMPER || isCockpit || (frame.isReplaySession && frame.replayCamMode == com.duelarena.core.EmberReplayCamMode.WHEEL)
        val lightsNeeded = !frame.isStudioInspect && (isNightScene || frame.timeOfDay == EmberTimeOfDay.DUSK || isSummitBlueHour)
        bindPbrWorldProgram(0f, roadLightCount, useCarLights = false)

        if (!frame.isStudioInspect) {
            for (dyn in frame.dynamicFeatures) {
                if (dyn.s - s in -6.0..240.0) drawDynamicFeature3D(dyn, frame.road)
            }
            drawDynamicSpeedFx(frame, focusCar, low, highTier, dt, isCockpit, isStormRain, isNightScene, isFog, visAtten)
        }

        for (car in frame.cars) {
            val skipSelfMesh = car.index == focusCar.index && hideFocusMesh && !frame.isPhotoMode && !frame.isFinishReplay && !(frame.isReplaySession && frame.replayCamMode == com.duelarena.core.EmberReplayCamMode.WHEEL)
            if (skipSelfMesh) continue
            if (frame.isStudioInspect && car.index != focusCar.index) continue
            val dsCar = car.s - s
            val visibleRange = if (isMirrorPass) (dsCar in -95.0..12.0) else (dsCar in -14.0..220.0)
            if (visibleRange) {
                val carAlpha = if (car.eliminated) 0.45f else 1.0f
                val carLights = !isMirrorPass && !frame.isStudioInspect && (lightsNeeded || EmberEngine.sectorAt(track, car.s).inTunnel)
                drawCar3D(
                    car, track, frame, low, highTier, frame.timeSec,
                    alpha = carAlpha, headlightsOn = carLights,
                    isNightScene = isNightScene, isStormRain = isStormRain,
                    visAtten = visAtten, sunX = nSunX, sunY = nSunY, sunZ = nSunZ,
                    isMirrorPass = isMirrorPass,
                )
            }
        }

        // Lightweight 3D-projected car nameplates (~15 Hz, equality-guarded to prevent unnecessary Compose recomposition)
        val tagCb = onNameTagsUpdated
        if (tagCb != null && !isMirrorPass) {
            val nowMs = SystemClock.uptimeMillis()
            if (nowMs - lastTagEmitMs >= 65L) {
                lastTagEmitMs = nowMs
                if (frame.isStudioInspect || frame.isPhotoMode || frame.isMenuPreview || frame.isSplitScreen) {
                    if (lastEmittedTags.isNotEmpty()) {
                        lastEmittedTags = emptyList()
                        tagCb(emptyList())
                    }
                } else {
                    val out = ArrayList<EmberProjectedTag>(4)
                    val aiCandidates = ArrayList<EmberProjectedTag>(6)
                    for (car in frame.cars) {
                        if (car.index == focusCar.index || car.displayName.isBlank() || car.eliminated) continue
                        val ds = car.s - focusCar.s
                        val isFriend = car.isRemotePlayer
                        val maxAhead = if (isFriend) 260.0 else 65.0
                        val shortLabel = if (isFriend) {
                            car.displayName.trim().take(14)
                        } else {
                            car.displayName.trim().substringBefore(' ').substringBefore('"').take(8)
                        }
                        if (shortLabel.isBlank()) continue
                        if (isFriend && ds < -2.0 && ds >= -260.0) {
                            out += EmberProjectedTag(
                                id = car.index,
                                label = shortLabel,
                                xNorm = 0.5f,
                                yNorm = 0.23f,
                                distanceM = (-ds).toInt().coerceAtLeast(1),
                                isFriend = true,
                                behind = true,
                            )
                            continue
                        }
                        if (ds !in -6.0..maxAhead) continue
                        val sample = EmberEngine.at(frame.road, car.s)
                        tagWorldVec[0] = (sample.x + car.x * cos(sample.a)).toFloat()
                        tagWorldVec[1] = (sample.y + car.jumpY + 2.35).toFloat()
                        tagWorldVec[2] = -(sample.z - car.x * sin(sample.a)).toFloat()
                        tagWorldVec[3] = 1f
                        Matrix.multiplyMV(tagClipVec, 0, vpMatrix, 0, tagWorldVec, 0)
                        val w = tagClipVec[3]
                        if (w <= 0.25f) continue
                        val nx = (tagClipVec[0] / w) * 0.5f + 0.5f
                        val ny = 1f - ((tagClipVec[1] / w) * 0.5f + 0.5f)
                        if (nx in 0.05f..0.95f && ny in 0.08f..0.82f) {
                            val tag = EmberProjectedTag(
                                id = car.index,
                                label = shortLabel,
                                xNorm = nx,
                                yNorm = ny,
                                distanceM = abs(ds).toInt().coerceAtLeast(1),
                                isFriend = isFriend,
                                behind = false,
                            )
                            if (isFriend) out += tag else aiCandidates += tag
                        }
                    }
                    // Keep closest 2 non-overlapping AI tags so packs stay readable
                    aiCandidates.sortBy { it.distanceM }
                    var aiAdded = 0
                    for (cand in aiCandidates) {
                        if (aiAdded >= 2) break
                        val overlaps = out.any { prev ->
                            !prev.behind && abs(prev.xNorm - cand.xNorm) < 0.22f && abs(prev.yNorm - cand.yNorm) < 0.055f
                        }
                        if (!overlaps) {
                            out += cand
                            aiAdded++
                        }
                    }
                    if (out != lastEmittedTags) {
                        lastEmittedTags = out
                        tagCb(out)
                    }
                }
            }
        }

        // Traffic Vehicles (Endurance & Free Drive traffic density setting)
        if (!frame.isStudioInspect) {
            for (tc in frame.trafficCars) {
                val tcLights = lightsNeeded || EmberEngine.sectorAt(track, tc.s).inTunnel
                val ds = tc.s - s
                if (ds in -16.0..250.0 || (abs(tc.s - s) > frame.trackLen - 250.0)) {
                    drawCar3D(
                        tc, track, frame, low = low, highTier = highTier, timeSec = frame.timeSec,
                        alpha = 1.0f, headlightsOn = tcLights,
                        isNightScene = isNightScene, isStormRain = isStormRain,
                        visAtten = visAtten, sunX = nSunX, sunY = nSunY, sunZ = nSunZ,
                    )
                }
            }
            // Active Police Roadblock Units & Barricade Beam
            val rb = frame.roadblock
            if (rb != null && (rb.s - s) in -10.0..260.0) {
                for ((idx, bx) in listOf(rb.leftUnitX, rb.rightUnitX).withIndex()) {
                    val copPose = EmberRenderCarPose(
                        index = 90 + idx,
                        specId = "defender_v8",
                        s = rb.s,
                        x = bx,
                        v = 0.0,
                        yaw = if (idx == 0) 0.62 else -0.62,
                        roll = 0.0,
                        steer = 0.0,
                        brake = true,
                        boost = false,
                        surge = 0.0,
                        slide = 0.0,
                        wheelAngleRad = 0f,
                        isPolice = true,
                    )
                    drawCar3D(
                        copPose, track, frame, low = low, highTier = highTier, timeSec = frame.timeSec,
                        alpha = 1.0f, headlightsOn = true,
                        isNightScene = isNightScene, isStormRain = isStormRain,
                        visAtten = visAtten, sunX = nSunX, sunY = nSunY, sunZ = nSunZ,
                    )
                }
                if (abs(rb.s - s) < 250.0) {
                    val barMidX = (rb.leftUnitX + rb.rightUnitX) * 0.5
                    drawDynamicFeature3D(EmberRoadFeature(rb.s - 2.4, barMidX, 1.3, 4.0, EmberFeatureKind.CHICANE_BARRIER), frame.road)
                }
            }
            // Active Spike Strip Hazard
            val spk = frame.spikeStrip
            if (spk != null && !spk.triggered && spikeStripVboId != 0 && (spk.s - s) in -8.0..200.0) {
                val sNode = EmberEngine.at(frame.road, spk.s)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, (sNode.x + spk.laneX * cos(sNode.a)).toFloat(), sNode.y.toFloat() + 0.04f, -(sNode.z - spk.laneX * sin(sNode.a)).toFloat())
                Matrix.rotateM(modelMatrix, 0, -(sNode.a * 180.0 / PI).toFloat(), 0f, 1f, 0f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
                GLES30.glUniform1f(wAlphaLoc, 1.0f)
                bindWorldBuffer(spikeStripVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, spikeStripVerts)
            }
            // Active Mountain Falling Rocks
            if (rockVboId != 0 && frame.fallingRocks.isNotEmpty()) {
                for (rk in frame.fallingRocks) {
                    if (!rk.active || (rk.s - s) !in -12.0..180.0) continue
                    val rNode = EmberEngine.at(frame.road, rk.s)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, (rNode.x + rk.x * cos(rNode.a)).toFloat(), rNode.y.toFloat() + rk.y.toFloat() + 0.72f, -(rNode.z - rk.x * sin(rNode.a)).toFloat())
                    Matrix.rotateM(modelMatrix, 0, (frame.timeSec * 90.0 * rk.id).toFloat() % 360f, 1f, 0.7f, 0.4f)
                    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                    GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
                    GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
                    GLES30.glUniform1f(wAlphaLoc, 1.0f)
                    bindWorldBuffer(rockVboId)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, rockVerts)
                }
            }
            // Active Pursuit Helicopter (spinning main rotor + flashing police strobe)
            val heli = frame.helicopter
            if (heli != null && heli.active && heliBodyVboId != 0 && (heli.s - s) in -50.0..200.0) {
                val hNode = EmberEngine.at(frame.road, heli.s)
                val hx = (hNode.x + heli.x * cos(hNode.a)).toFloat()
                val hy = hNode.y.toFloat() + heli.altM.toFloat()
                val hz = -(hNode.z - heli.x * sin(hNode.a)).toFloat()
                val hYaw = -(hNode.a * 180.0 / PI).toFloat()
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, hx, hy, hz)
                Matrix.rotateM(modelMatrix, 0, hYaw, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, -10f, 1f, 0f, 0f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
                GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
                GLES30.glUniform1f(wAlphaLoc, 1.0f)
                bindWorldBuffer(heliBodyVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, heliBodyVerts)
                if (heliRotorVboId != 0) {
                    Matrix.translateM(wheelMatrix, 0, modelMatrix, 0, 0f, 1.15f, 0f)
                    Matrix.rotateM(wheelMatrix, 0, (frame.timeSec * 1440.0).toFloat() % 360f, 0f, 1f, 0f)
                    Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMatrix, 0)
                    GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, wheelMvp, 0)
                    GLES30.glUniformMatrix4fv(wModelLoc, 1, false, wheelMatrix, 0)
                    bindWorldBuffer(heliRotorVboId)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, heliRotorVerts)
                }
            }
        }

        val ghost = frame.ghostCar
        if (!frame.isStudioInspect && ghost != null && ghost.s - s in -12.0..260.0) {
            val ds = abs(ghost.s - focusCar.s).toFloat()
            val dx = abs(ghost.x - focusCar.x).toFloat()
            val overlap = if (ds < 5.8f && dx < 2.3f) max(0f, 1f - max(ds / 5.8f, dx / 2.3f)) else 0f
            val ghostAlpha = (0.42f - 0.32f * overlap).coerceIn(0.10f, 0.42f)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            drawCar3D(
                ghost, track, frame, low = true, highTier = false, timeSec = frame.timeSec,
                alpha = ghostAlpha, headlightsOn = false,
                isNightScene = false, isStormRain = false, visAtten = visAtten,
                sunX = nSunX, sunY = nSunY, sunZ = nSunZ,
            )
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        if (isCockpit && cockpitDashVboId != 0 && !frame.isStudioInspect) {
            drawCockpitShell3D(focusCar, track, frame.road, frame.timeSec, isStormRain, secInfo.dappledForest || secInfo.inTunnel)
        }

        // Live Rear-View Mirror (rendered into 256x96 offscreen FBO every 2nd frame and hardware-blitted for smooth 60 fps pacing)
        if (!isMirrorPass && frame.mirrorEnabled && !low && !frame.isPhotoMode && !frame.isFinishReplay && !frame.isSplitScreen &&
            (isCockpit || (!frame.isMenuPreview && (camMode == EmberCameraMode.CLOSE || camMode == EmberCameraMode.FAR)))
        ) {
            val mW = (vpW * (if (portrait) 0.42f else 0.21f)).toInt().coerceAtLeast(160)
            val mH = (mW / (mirrorFboW.toFloat() / mirrorFboH.toFloat())).toInt().coerceAtLeast(48)
            val mX = vpX + (vpW - mW) / 2
            val mY = vpY + vpH - mH - (vpH * (if (portrait) 0.165f else 0.128f)).toInt()
            if (mirrorFboId != 0) {
                val needMirrorRender = !mirrorHasValidFrame || mirrorLastTrackKey != uploadedTrackKey || ((mirrorFrameCounter++ % 4) == 0)
                if (needMirrorRender) {
                    mirrorLastTrackKey = uploadedTrackKey
                    mirrorHasValidFrame = true
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, mirrorFboId)
                    GLES30.glClearColor(0.08f, 0.09f, 0.11f, 1.0f)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
                    renderViewport(frame, focusCar, 0, 0, mirrorFboW, mirrorFboH, forceHideFocusCar = true, isMirrorPass = true)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                }
                GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
                GLES30.glScissor(mX - 3, mY - 3, mW + 6, mH + 6)
                GLES30.glClearColor(0.07f, 0.08f, 0.10f, 1.0f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, mirrorFboId)
                GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0)
                GLES30.glBlitFramebuffer(
                    0, 0, mirrorFboW, mirrorFboH,
                    mX, mY, mX + mW, mY + mH,
                    GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_LINEAR,
                )
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                GLES30.glViewport(vpX, vpY, vpW, vpH)
            } else {
                GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
                GLES30.glScissor(mX - 3, mY - 3, mW + 6, mH + 6)
                GLES30.glClearColor(0.08f, 0.09f, 0.11f, 1.0f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
                GLES30.glScissor(mX, mY, mW, mH)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
                renderViewport(frame, focusCar, mX, mY, mW, mH, forceHideFocusCar = true, isMirrorPass = true)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glViewport(vpX, vpY, vpW, vpH)
            }
        }
    }

    private fun drawCockpitShell3D(
        car: EmberRenderCarPose,
        track: EmberTrack,
        road: List<RoadNode>,
        timeSec: Double,
        isRain: Boolean,
        shadedCanopy: Boolean,
    ) {
        val sample = EmberEngine.at(road, car.s)
        val yCockFront = EmberEngine.at(road, car.s + 1.34).y.toFloat()
        val yCockRear = EmberEngine.at(road, car.s - 1.34).y.toFloat()
        val slope = (yCockFront - yCockRear) / 2.68f
        val aTotal = (sample.a + car.yaw).toFloat()
        val wx = (sample.x + car.x * cos(sample.a)).toFloat()
        val wz = -(sample.z - car.x * sin(sample.a)).toFloat()
        val wy = sample.y.toFloat() + car.jumpY.toFloat()
        val yawDeg = -aTotal * (180f / PI.toFloat())
        // Right-handed +X rotation: +pitch lifts -Z (front) UP on uphill slopes (slope > 0)
        val pitchDeg = atan2(slope, 1f) * (180f / PI.toFloat())
        val rollDeg = (car.roll.toFloat() * 14f).coerceIn(-4.5f, 4.5f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wx, wy, wz)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, rollDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        val cabShade = if (shadedCanopy) 0.74f else 1.0f
        GLES30.glUniform4f(wTintLoc, cabShade, cabShade, cabShade, 1f)
        GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform1f(wAlphaLoc, 1.0f)
        bindWorldBuffer(cockpitDashVboId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cockpitDashVertexCount)

        if (cockpitWheelVboId != 0) {
            Matrix.translateM(wheelMatrix, 0, modelMatrix, 0, -0.30f, 0.87f, -0.17f)
            Matrix.rotateM(wheelMatrix, 0, (-car.steer.toFloat() * 78f).coerceIn(-88f, 88f), 0f, 0f, 1f)
            Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMatrix, 0)
            GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, wheelMvp, 0)
            GLES30.glUniformMatrix4fv(wModelLoc, 1, false, wheelMatrix, 0)
            bindWorldBuffer(cockpitWheelVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cockpitWheelVertexCount)
        }

        if (isRain && cockpitWiperVboId != 0) {
            val sweep = sin(timeSec * 5.2).toFloat() * 44f
            Matrix.translateM(wheelMatrix, 0, modelMatrix, 0, -0.10f, 0.89f, -0.56f)
            Matrix.rotateM(wheelMatrix, 0, sweep, 0f, 0f, 1f)
            Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMatrix, 0)
            GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, wheelMvp, 0)
            GLES30.glUniformMatrix4fv(wModelLoc, 1, false, wheelMatrix, 0)
            bindWorldBuffer(cockpitWiperVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cockpitWiperVertexCount)
        }
    }

    private fun drawSkyBackdrop(
        grade: Float, camYaw: Float, portrait: Boolean, menu: Boolean,
        tintR: Float, tintG: Float, tintB: Float,
        sunX: Float, sunY: Float, sunZ: Float,
        isStudio: Boolean, isNight: Boolean,
    ) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)
        GLES30.glUseProgram(skyProgram)

        val tex = pbrTexSet
        val hAspect = tex?.horizonAspect ?: 1.85f
        val horizonNdc = (grade * 1.45f - (if (portrait && menu) 0.36f else 0.02f)).coerceIn(-0.45f, 0.55f)
        val skyH = if (portrait) 1.48f else 1.35f
        val topNdc = max(1.02f, horizonNdc + skyH * 0.82f)
        val botNdc = horizonNdc - skyH * 0.24f

        val spanU = (viewportW.toFloat() / max(1f, viewportH * skyH * 0.52f * hAspect)).coerceIn(0.32f, 0.92f)
        val panU = ((0.5f - camYaw * 0.14f) - spanU * 0.5f).coerceIn(0f, max(0f, 1f - spanU))

        if (tex != null) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.horizonTexId)
            GLES30.glUniform1i(sTexLoc, 0)
        }
        GLES30.glUniform1f(sPanLoc, panU)
        GLES30.glUniform1f(sSpanLoc, spanU)
        GLES30.glUniform1f(sTopYLoc, topNdc)
        GLES30.glUniform1f(sBottomYLoc, botNdc)
        GLES30.glUniform3f(sSkyTintLoc, tintR, tintG, tintB)
        GLES30.glUniform3f(sSunDirLoc, sunX, sunY, sunZ)
        GLES30.glUniform1f(sCamYawLoc, camYaw)
        GLES30.glUniform1f(sStudioLoc, if (isStudio) 1.0f else 0.0f)
        GLES30.glUniform1f(sNightLoc, if (isNight) 1.0f else 0.0f)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyQuadVboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)

        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawCar3D(
        car: EmberRenderCarPose,
        track: EmberTrack,
        frame: EmberRenderFrame,
        low: Boolean,
        highTier: Boolean,
        timeSec: Double,
        alpha: Float,
        headlightsOn: Boolean,
        isNightScene: Boolean,
        isStormRain: Boolean,
        visAtten: Float,
        sunX: Float,
        sunY: Float,
        sunZ: Float,
        isMirrorPass: Boolean = false,
    ) {
        val road = frame.road
        val sample = EmberEngine.at(road, car.s)
        // Sample exact road mesh heights under both axles & bumpers (always agrees with rendered track on hills/reversed/mirrored!)
        val yFrontAxle = EmberEngine.at(road, car.s + 1.34).y.toFloat()
        val yRearAxle = EmberEngine.at(road, car.s - 1.34).y.toFloat()
        val yFrontBumper = EmberEngine.at(road, car.s + 2.32).y.toFloat()
        val yRearBumper = EmberEngine.at(road, car.s - 2.32).y.toFloat()
        val slope = (yFrontAxle - yRearAxle) / 2.68f
        val aTotal = (sample.a + car.yaw).toFloat()
        val wx = (sample.x + car.x * cos(sample.a)).toFloat()
        val wz = -(sample.z - car.x * sin(sample.a)).toFloat()
        val groundY = sample.y.toFloat()
        val wy = groundY + car.jumpY.toFloat()

        // Suspension spring heave & compression bounce kept safely above the 0.075m GLB diffuser clearance
        val compDip = if (!low && car.landingComp > 0.0 && car.jumpY <= 0.05) {
            (-sin((car.landingComp / 0.34) * PI) * 0.036).toFloat()
        } else 0f
        val bodyHeave = (if (low) 0f else (if (car.brake) -0.012f else if (car.boost) 0.008f else 0f)) + compDip
        val dynamicPitch = when {
            low -> 0f
            car.brake -> -0.015f
            else -> car.surge.toFloat() * 0.012f
        }
        val effectivePitch = if (car.jumpY > 0.08) {
            (car.jumpVz / max(22.0, car.v)).toFloat().coerceIn(-0.18f, 0.18f)
        } else {
            slope + dynamicPitch
        }
        // Right-handed +X rotation: +pitchDeg lifts front (-Z) UP on uphill (slope > 0) and keeps rear (+Z) parallel to asphalt
        val pitchRad = atan2(effectivePitch, 1f)
        val pitchDeg = pitchRad * (180f / PI.toFloat())
        val yawDeg = -aTotal * (180f / PI.toFloat())
        val rollDeg = (car.roll.toFloat() * 14f).coerceIn(-3.5f, 3.5f)

        // Exact bumper & side-skirt clearance floor when grounded: makes rear/front clipping through the road impossible
        val bodyY = if (car.jumpY <= 0.05) {
            val cosP = cos(pitchRad)
            val sinP = sin(pitchRad)
            val rollDip = abs(sin(rollDeg * (PI / 180.0).toFloat())) * 0.90f
            val floorBase = 0.075f * cosP - rollDip
            val reqRearCenterY = yRearBumper + 0.022f - (floorBase - 2.32f * sinP)
            val reqFrontCenterY = yFrontBumper + 0.022f - (floorBase + 2.32f * sinP)
            val reqMidCenterY = max(groundY, 0.5f * (yFrontAxle + yRearAxle))
            max(wy + bodyHeave, max(reqMidCenterY, max(reqRearCenterY, reqFrontCenterY)))
        } else {
            wy + bodyHeave
        }

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wx, bodyY, wz)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, rollDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform1f(wAlphaLoc, alpha)

        val carLightCount = if (isNightScene && !car.isGhost && !frame.isStudioInspect) {
            populateSceneLights(frame, cachedTrackLights, car.s, low, highTier, isStormRain, visAtten, forRoadPass = false)
        } else 0
        GLES30.glUniform1i(wNumLocalLightsLoc, 0)

        // Headlight beams projecting forward onto dark/tunnel asphalt (single beam flickers/breaks when damaged)
        if ((headlightsOn || car.isPolice) && !car.isGhost && headlightVboId != 0 && car.jumpY < 0.3 && (car.health >= 0.42 || ((timeSec * 8.0).toInt() and 1) == 0)) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glDepthMask(false)
            bindWorldBuffer(headlightVboId)
            val drawCount = if (car.health < 0.65) headlightVertexCount / 2 else headlightVertexCount
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, drawCount)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        val specObj = EmberEngine.carSpecById(car.specId)
        val familyKey = when (car.specId) {
            "skyline_r34", "supra_mk5", "bugatti_w16" -> "shoreline_s"
            "mustang_gt", "lambo_toro" -> "ridge_rx"
            "porsche_gt3", "mclaren_apex" -> "apex_club"
            else -> "ember_gt"
        }
        val glbPair = glbCarFamilies[familyKey] ?: glbCarFamilies["ember_gt"]
        val useGtGlb = !car.isGhost && !car.isPolice && (car.trafficKind == null || car.trafficKind == EmberTrafficKind.SEDAN) && specObj.shape != EmberBodyShape.BOXY_4X4_SUV &&
            glbPair != null && (glbPair.full != null || glbPair.lite != null)
        val distToEye = kotlin.math.sqrt((wx - eyeXRef) * (wx - eyeXRef) + (wz - eyeZRef) * (wz - eyeZRef))
        val prevLite = carLodUsingLite[car.index] ?: (car.index != frame.focusCarIndex && distToEye > 32f)
        val wantLite = when {
            frame.isStudioInspect || frame.isPhotoMode || car.index == frame.focusCarIndex -> false
            low || (!frame.isMenuPreview && glbPair?.lite != null) -> true
            prevLite -> distToEye > 18f
            else -> distToEye > 24f
        }
        carLodUsingLite[car.index] = wantLite
        val glbAsset = if (useGtGlb) {
            if (wantLite) (glbPair.lite ?: glbPair.full) else (glbPair.full ?: glbPair.lite)
        } else null

        // Grounded Shadows Pinned on Road (skip in mirror pass and cull secondary AO quads at distance for smooth 60 fps):
        // 1) Sun-projected directional shadow along -sunDir.xz
        // 2) Soft under-body occlusion (within 38m)
        // 3) Four dense tyre contact AO pads (within 28m)
        if (!isMirrorPass && !car.isGhost && chassisShadowVboId != 0 && !frame.isStudioInspect) {
            val invSunY = 1.0f / max(0.24f, abs(sunY))
            val shadowHeightLift = 0.52f + car.jumpY.toFloat() * 0.65f
            val projShiftX = -sunX * invSunY * shadowHeightLift
            val projShiftZ = -sunZ * invSunY * shadowHeightLift
            val jumpShadowFade = (1.0f - car.jumpY.toFloat() * 0.32f).coerceIn(0.35f, 1.0f)

            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)

            // Directional Sun-Projected Shadow
            Matrix.setIdentityM(shadowMatrix, 0)
            Matrix.translateM(shadowMatrix, 0, wx + projShiftX, groundY + 0.017f, wz + projShiftZ)
            Matrix.rotateM(shadowMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(shadowMatrix, 0, if (glbAsset != null) 0.90f else if (highTier) 1.08f else 1.03f, 1f, if (glbAsset != null) 0.96f else 1.05f)
            Matrix.multiplyMM(shadowMvp, 0, vpMatrix, 0, shadowMatrix, 0)
            GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, shadowMvp, 0)
            GLES30.glUniformMatrix4fv(wModelLoc, 1, false, shadowMatrix, 0)
            GLES30.glUniform1f(wAlphaLoc, alpha * 0.78f * jumpShadowFade)
            bindWorldBuffer(chassisShadowVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, chassisShadowVertexCount)

            // Under-chassis soft ambient occlusion shadow (within 38m so distant cars avoid redundant blended overdraw)
            if (distToEye < 38f) {
                Matrix.setIdentityM(shadowMatrix, 0)
                Matrix.translateM(shadowMatrix, 0, wx, groundY + 0.019f, wz)
                Matrix.rotateM(shadowMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.scaleM(shadowMatrix, 0, if (glbAsset != null) 0.88f else 1.03f, 1f, if (glbAsset != null) 0.95f else 1.02f)
                Matrix.multiplyMM(shadowMvp, 0, vpMatrix, 0, shadowMatrix, 0)
                GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, shadowMvp, 0)
                GLES30.glUniformMatrix4fv(wModelLoc, 1, false, shadowMatrix, 0)
                GLES30.glUniform1f(wAlphaLoc, alpha * 0.78f * jumpShadowFade)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, chassisShadowVertexCount)
            }

            // 4 Dense Per-Tyre Contact AO Pads aligned to exact wheel contact points (within 28m)
            if (distToEye < 28f && tyreShadowVboId != 0 && car.jumpY < 0.25) {
                val tyreFade = (1.0f - car.jumpY.toFloat() * 4.0f).coerceIn(0f, 1f)
                val sinY = sin(aTotal)
                val cosY = cos(aTotal)
                val axX = if (glbAsset != null) 0.802f else 0.98f
                val axF = if (glbAsset != null) -1.340f else -1.39f
                val axR = if (glbAsset != null) 1.340f else 1.42f
                bindWorldBuffer(tyreShadowVboId)
                val offsets = arrayOf(
                    floatArrayOf(-axX, axF),
                    floatArrayOf(axX, axF),
                    floatArrayOf(-axX, axR),
                    floatArrayOf(axX, axR),
                )
                for (o in offsets) {
                    val tx = wx + cosY * o[0] - sinY * o[1]
                    val tz = wz + sinY * o[0] + cosY * o[1]
                    Matrix.setIdentityM(shadowMatrix, 0)
                    Matrix.translateM(shadowMatrix, 0, tx, groundY + 0.022f, tz)
                    Matrix.rotateM(shadowMatrix, 0, yawDeg, 0f, 1f, 0f)
                    Matrix.multiplyMM(shadowMvp, 0, vpMatrix, 0, shadowMatrix, 0)
                    GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, shadowMvp, 0)
                    GLES30.glUniformMatrix4fv(wModelLoc, 1, false, shadowMatrix, 0)
                    GLES30.glUniform1f(wAlphaLoc, alpha * tyreFade)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, tyreShadowVertexCount)
                }
            }

            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glUniform1f(wAlphaLoc, alpha)
            GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
            GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
        }

        // Bind local night lights onto moving vehicle
        GLES30.glUniform1i(wNumLocalLightsLoc, carLightCount)
        if (carLightCount > 0) {
            if (wLocalPosLoc >= 0) GLES30.glUniform4fv(wLocalPosLoc, 4, carLightPosArr, 0)
            if (wLocalColLoc >= 0) GLES30.glUniform4fv(wLocalColLoc, 4, carLightColArr, 0)
        }

        // Car Body Rendering: real glTF 2.0 Ember_GT / Ember_GT_Lite, commercial traffic hulls, or procedural SUV/Police/Ghost
        val trafficHullVbo = when (car.trafficKind) {
            EmberTrafficKind.TRUCK -> truckBoxVboId to truckBoxVerts
            EmberTrafficKind.BUS -> busBoxVboId to busBoxVerts
            EmberTrafficKind.AMBULANCE -> ambBoxVboId to ambBoxVerts
            else -> 0 to 0
        }
        if (trafficHullVbo.first != 0) {
            GLES30.glUniform4f(wTintLoc, 1f, 1f, 1f, 1f)
            bindWorldBuffer(trafficHullVbo.first)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, trafficHullVbo.second)
            if (car.trafficKind == EmberTrafficKind.AMBULANCE) {
                val flashRed = ((timeSec * 7.0).toInt() % 2) == 0
                bindWorldBuffer(if (flashRed) policeBarRedVboId else policeBarBlueVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 12)
            }
        } else if (car.isGhost) {
            bindWorldBuffer(carGhostVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, carGhostVerts)
        } else if (glbAsset != null) {
            // All 4 GLB cars are verified 100% CCW outward-wound: cull backfaces to cut hidden shading ~50%!
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glCullFace(GLES30.GL_BACK)
            val pIdx = car.paintIndex.coerceIn(0, EmberWorldCatalog.paintSwatches.lastIndex)
            val paintArgb = if (car.specId == "gt_ember" && pIdx == 0) {
                0xFFB5261A.toInt() // Rich Ember Mica Red matching authored 01_Mica_Red factor
            } else if (pIdx > 0) {
                EmberWorldCatalog.paintSwatches[pIdx].second[0]
            } else {
                specObj.skinColors[0]
            }
            val pr = ((paintArgb shr 16) and 0xFF) / 255f
            val pg = ((paintArgb shr 8) and 0xFF) / 255f
            val pb = (paintArgb and 0xFF) / 255f
            if (glbAsset.staticBodyMesh.indexCount > 0) {
                GLES30.glUniform4f(wTintLoc, 1f, 1f, 1f, 1f)
                bindWorldBuffer(glbAsset.staticBodyMesh.vbo)
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, glbAsset.staticBodyMesh.ibo)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, glbAsset.staticBodyMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            }
            if (glbAsset.paintMesh.indexCount > 0) {
                GLES30.glUniform4f(wTintLoc, pr, pg, pb, 1f)
                bindWorldBuffer(glbAsset.paintMesh.vbo)
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, glbAsset.paintMesh.ibo)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, glbAsset.paintMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            }
            // Isolated per-car 08_Brake emissive material: dim running light vs bright brake light
            if (glbAsset.brakeMesh.indexCount > 0) {
                if (car.brake) {
                    GLES30.glUniform4f(wTintLoc, 1.0f, 0.14f, 0.10f, 1f)
                } else {
                    GLES30.glUniform4f(wTintLoc, 0.42f, 0.04f, 0.03f, 1f)
                }
                bindWorldBuffer(glbAsset.brakeMesh.vbo)
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, glbAsset.brakeMesh.ibo)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, glbAsset.brakeMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            }
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glUniform4f(wTintLoc, 1f, 1f, 1f, 1f)
        } else {
            val cached = getOrCreateCarBodyVbos(car.specId, car.paintIndex, car.decalId, car.bodyKitId, car.isPolice)
            bindWorldBuffer(cached.bodyVbo)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cached.bodyVerts)

            if (cached.glassVerts > 0) {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                GLES30.glDepthMask(false)
                bindWorldBuffer(cached.glassVbo)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cached.glassVerts)
                GLES30.glDepthMask(true)
                GLES30.glDisable(GLES30.GL_BLEND)
            }
        }

        // Optional Scratch / Heated Rival / Police Bar overlays
        if (car.scratchPct >= 15 && !car.isGhost && scratchVboId != 0) {
            bindWorldBuffer(scratchVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, scratchVertexCount)
        }
        if ((car.rivalHeat >= 50 || car.isBoss) && !car.isGhost && !car.isPolice && !frame.isMenuPreview && track.id != EmberEngine.BREAKWATER_TRACK_ID && track.id != 0 && rivalMarkerVboId != 0) {
            bindWorldBuffer(rivalMarkerVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, rivalMarkerVertexCount)
        }
        if (car.isPolice && !car.isGhost) {
            val flashRed = if (frame.reducedFlashes) false else ((timeSec * 6.0).toInt() % 2) == 0
            bindWorldBuffer(if (flashRed) policeBarRedVboId else policeBarBlueVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 12)
        }

        // Functional Inset Taillights & Center Brake Bar (procedural vehicles only; GLB uses 08_Brake)
        if (!car.isGhost && glbAsset == null) {
            if (car.brake) {
                bindWorldBuffer(brakeLightVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, brakeLightCount)
            } else {
                bindWorldBuffer(tailIdleVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, tailIdleCount)
            }
        }

        // 4 Wheels Glued to Exact Ground Contact Points (front steering applied BEFORE local spin around +X)
        val steerVisualDeg = (-car.steer.toFloat() * 19f).coerceIn(-22f, 22f)
        val sinY = sin(aTotal)
        val cosY = cos(aTotal)
        if (glbAsset != null && glbAsset.wheels.size == 4) {
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glCullFace(GLES30.GL_BACK)
            val spinDegGlb = -(car.wheelAngleRad * (0.365f / EmberGlbLoader.ROLLING_RADIUS_M) * (180f / PI.toFloat()))
            GLES30.glUniform4f(wTintLoc, 1f, 1f, 1f, 1f)
            for (gw in glbAsset.wheels) {
                val rx = wx + cosY * gw.offsetX - sinY * gw.offsetZ
                val rz = wz + sinY * gw.offsetX + cosY * gw.offsetZ
                val wyWheel = (if (gw.isFront) yFrontAxle else yRearAxle) + car.jumpY.toFloat() + gw.offsetY
                Matrix.setIdentityM(wheelMatrix, 0)
                Matrix.translateM(wheelMatrix, 0, rx, wyWheel, rz)
                Matrix.rotateM(wheelMatrix, 0, yawDeg + (if (gw.isFront) steerVisualDeg else 0f), 0f, 1f, 0f)
                Matrix.rotateM(wheelMatrix, 0, spinDegGlb, 1f, 0f, 0f)
                Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMatrix, 0)
                GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, wheelMvp, 0)
                GLES30.glUniformMatrix4fv(wModelLoc, 1, false, wheelMatrix, 0)
                bindWorldBuffer(gw.mesh.vbo)
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, gw.mesh.ibo)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, gw.mesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
            }
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
        } else {
            val (wVbo, wCount) = getOrCreateWheelVbo(car.wheelId)
            val spinDeg = -(car.wheelAngleRad * (180f / PI.toFloat()))
            val wheelOffsets = arrayOf(
                floatArrayOf(-0.98f, -1.39f, steerVisualDeg, yFrontAxle),
                floatArrayOf(0.98f, -1.39f, steerVisualDeg, yFrontAxle),
                floatArrayOf(-0.98f, 1.42f, 0f, yRearAxle),
                floatArrayOf(0.98f, 1.42f, 0f, yRearAxle),
            )
            bindWorldBuffer(wVbo)
            for (wo in wheelOffsets) {
                val rx = wx + cosY * wo[0] - sinY * wo[1]
                val rz = wz + sinY * wo[0] + cosY * wo[1]
                Matrix.setIdentityM(wheelMatrix, 0)
                Matrix.translateM(wheelMatrix, 0, rx, wo[3] + car.jumpY.toFloat() + 0.365f, rz)
                Matrix.rotateM(wheelMatrix, 0, yawDeg + wo[2], 0f, 1f, 0f)
                Matrix.rotateM(wheelMatrix, 0, spinDeg, 1f, 0f, 0f)
                Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMatrix, 0)
                GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, wheelMvp, 0)
                GLES30.glUniformMatrix4fv(wModelLoc, 1, false, wheelMatrix, 0)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, wCount)
            }
        }

        // Restrained Boost Flames ONLY when Boost actively triggers (off during normal driving / effectsDisabled!)
        val flameOn = !frame.effectsDisabled && (car.boost || (!low && car.exitBoostFlare > 0.38)) && !car.isGhost
        if (flameOn && flameVboId != 0) {
            val flicker = 0.85f + 0.35f * abs(sin(timeSec * 42.0)).toFloat()
            val exBaseX = if (glbAsset != null) 0.49f else 0.53f
            val exStepX = if (glbAsset != null) 0.14f else 0.175f
            val exY = if (glbAsset != null) 0.21f else 0.195f
            val exZ = if (glbAsset != null) 2.24f else 2.30f
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glDepthMask(false)
            for (d in floatArrayOf(-1f, 1f)) {
                for (i in 0..1) {
                    val exX = d * (exBaseX + i * exStepX)
                    Matrix.translateM(wheelMatrix, 0, modelMatrix, 0, exX, exY, exZ)
                    Matrix.scaleM(wheelMatrix, 0, 1f, 1f, flicker * (if (car.boost) 1f else 0.70f))
                    Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMatrix, 0)
                    GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, wheelMvp, 0)
                    GLES30.glUniformMatrix4fv(wModelLoc, 1, false, wheelMatrix, 0)
                    bindWorldBuffer(flameVboId)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, flameVertexCount)
                }
            }
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    private fun populateSceneLights(
        frame: EmberRenderFrame,
        lights: List<EmberLocalLight>,
        centerS: Double,
        low: Boolean,
        highTier: Boolean,
        isStormRain: Boolean,
        visAtten: Float,
        forRoadPass: Boolean,
    ): Int {
        if (lights.isEmpty()) return 0
        val outPos = if (forRoadPass) localLightPosArr else carLightPosArr
        val outCol = if (forRoadPass) localLightColArr else carLightColArr
        val trackLen = max(1, frame.trackLen)
        val lap = if (frame.classicHandling || centerS < 0.0) 0 else floor(centerS / trackLen).toInt()
        val remCenter = if (frame.classicHandling) centerS else (centerS - lap * trackLen)
        if (forRoadPass && low) return 0

        var count = 0
        val trackBudget = if (low) 1 else 2
        var bestIdx0 = -1; var bestIdx1 = -1
        var bestD0 = Double.MAX_VALUE; var bestD1 = Double.MAX_VALUE
        for (i in lights.indices) {
            val l = lights[i]
            val ds = abs(remCenter - l.s)
            if (ds > l.radius + 26.0) continue
            if (ds < bestD0) {
                bestD1 = bestD0; bestIdx1 = bestIdx0
                bestD0 = ds; bestIdx0 = i
            } else if (ds < bestD1) {
                bestD1 = ds; bestIdx1 = i
            }
        }
        fun writeTrackLight(slot: Int, ltIdx: Int) {
            val lt = lights[ltIdx]
            val node = EmberEngine.at(frame.road, lt.s)
            val wx = (node.x + cos(node.a) * lt.x + (if (frame.classicHandling) 0.0 else lap * frame.lapSpanX.toDouble())).toFloat()
            val wy = (node.y + lt.y).toFloat()
            val wz = -(node.z - sin(node.a) * lt.x + (if (frame.classicHandling) 0.0 else lap * frame.lapSpanZ.toDouble())).toFloat()
            val pBase = slot * 4
            outPos[pBase] = wx; outPos[pBase + 1] = wy; outPos[pBase + 2] = wz; outPos[pBase + 3] = lt.radius.toFloat()
            val gain = visAtten * (if (forRoadPass) 1.0f else 1.25f)
            outCol[pBase] = lt.r * gain; outCol[pBase + 1] = lt.g * gain; outCol[pBase + 2] = lt.b * gain; outCol[pBase + 3] = 0.0f
        }
        if (bestIdx0 >= 0 && count < trackBudget) writeTrackLight(count++, bestIdx0)
        if (bestIdx1 >= 0 && count < trackBudget) writeTrackLight(count++, bestIdx1)

        if (!low && count < 4) {
            var brakeCar: EmberRenderCarPose? = null; var bestBrakeDist = 55.0
            var rivalCar: EmberRenderCarPose? = null; var bestRivalDist = 68.0
            for (c in frame.cars) {
                if (c.eliminated || c.jumpY > 0.4) continue
                val d = abs(c.s - centerS)
                if (c.brake && d < bestBrakeDist) { bestBrakeDist = d; brakeCar = c }
                if (c.index != frame.focusCarIndex && d < bestRivalDist) { bestRivalDist = d; rivalCar = c }
            }
            if (brakeCar != null && (isStormRain || frame.timeOfDay == EmberTimeOfDay.NIGHT) && count < (if (highTier) 4 else 3)) {
                val bS = brakeCar.s - 3.6
                val bLap = if (frame.classicHandling || bS < 0.0) 0 else floor(bS / trackLen).toInt()
                val bRem = if (frame.classicHandling) bS else (bS - bLap * trackLen)
                val bNode = EmberEngine.at(frame.road, bRem)
                val pBase = count * 4
                outPos[pBase] = (bNode.x + cos(bNode.a) * brakeCar.x + (if (frame.classicHandling) 0.0 else bLap * frame.lapSpanX.toDouble())).toFloat()
                outPos[pBase + 1] = (bNode.y + 0.25).toFloat()
                outPos[pBase + 2] = -(bNode.z - sin(bNode.a) * brakeCar.x + (if (frame.classicHandling) 0.0 else bLap * frame.lapSpanZ.toDouble())).toFloat()
                outPos[pBase + 3] = 15.0f
                outCol[pBase] = 1.10f * visAtten; outCol[pBase + 1] = 0.14f * visAtten; outCol[pBase + 2] = 0.08f * visAtten; outCol[pBase + 3] = 1.0f
                count++
            }
            if (rivalCar != null && count < (if (highTier) 4 else 3)) {
                val rS = rivalCar.s + 11.5
                val rLap = if (frame.classicHandling || rS < 0.0) 0 else floor(rS / trackLen).toInt()
                val rRem = if (frame.classicHandling) rS else (rS - rLap * trackLen)
                val rNode = EmberEngine.at(frame.road, rRem)
                val pBase = count * 4
                outPos[pBase] = (rNode.x + cos(rNode.a) * rivalCar.x + (if (frame.classicHandling) 0.0 else rLap * frame.lapSpanX.toDouble())).toFloat()
                outPos[pBase + 1] = (rNode.y + 0.65).toFloat()
                outPos[pBase + 2] = -(rNode.z - sin(rNode.a) * rivalCar.x + (if (frame.classicHandling) 0.0 else rLap * frame.lapSpanZ.toDouble())).toFloat()
                outPos[pBase + 3] = 20.0f
                outCol[pBase] = 0.92f * visAtten; outCol[pBase + 1] = 0.95f * visAtten; outCol[pBase + 2] = 1.04f * visAtten; outCol[pBase + 3] = 2.0f
                count++
            }
        }
        return count
    }

    /**
     * Emits physical tyre skidmarks, true high-slip drift tyre smoke (never fake constant smoke),
     * wall-hit sparks, and water-only tyre spray droplets when crossing local moisture/puddles.
     */
    private fun drawDynamicSpeedFx(
        frame: EmberRenderFrame,
        focusCar: EmberRenderCarPose,
        low: Boolean,
        highTier: Boolean,
        dt: Double,
        isCockpit: Boolean,
        isStormRain: Boolean,
        isNightScene: Boolean,
        isFog: Boolean,
        visAtten: Float,
    ) {
        if (fxVboId == 0 || frame.isMenuPreview || frame.effectsDisabled) return
        val dtF = dt.toFloat()

        if (!low) {
            for (car in frame.cars) {
                if (car.jumpY > 0.12 || car.eliminated) continue
                val sliding = car.slide > 0.46 || (car.brake && car.v > 25.0)
                if (sliding && abs(car.s - lastSkidS) > 0.80) {
                    val rNode = EmberEngine.at(frame.road, car.s - 1.42)
                    val idx = skidCursor; skidCursor = (skidCursor + 1) % skidMax
                    skidActive[idx] = true
                    val totAng = (rNode.a + car.yaw).toFloat()
                    skidSin[idx] = sin(totAng)
                    skidCos[idx] = cos(totAng)
                    for (sideIdx in 0..1) {
                        val sideOff = car.x + (if (sideIdx == 0) -0.96 else 0.96)
                        val slot = idx * 2 + sideIdx
                        skidWx[slot] = (rNode.x + cos(rNode.a) * sideOff).toFloat()
                        skidWy[slot] = (rNode.y + 0.022).toFloat()
                        skidWz[slot] = -(rNode.z - sin(rNode.a) * sideOff).toFloat()
                    }
                    if (car.index == focusCar.index) lastSkidS = car.s
                }
                // Tyre smoke strictly on genuine heavy drift slip (never fake smoke during normal bends!)
                if (car.slide > 0.68 && car.v > 20.0 && smkTimer <= 0f) {
                    val rNode = EmberEngine.at(frame.road, car.s - 1.42)
                    for (wSide in floatArrayOf(-0.96f, 0.96f)) {
                        val si = smkCursor; smkCursor = (smkCursor + 1) % smokeMax
                        smkX[si] = (rNode.x + cos(rNode.a) * (car.x + wSide)).toFloat()
                        smkY[si] = (rNode.y + 0.22).toFloat()
                        smkZ[si] = -(rNode.z - sin(rNode.a) * (car.x + wSide)).toFloat()
                        smkLife[si] = 0.45f + (car.slide.toFloat().coerceIn(0f, 1f) * 0.35f)
                    }
                }
                val prevCarHit = lastCarHitTickSeen[car.index] ?: -999
                val freshHit = car.lastHitTick > prevCarHit && car.lastHitTick >= 0
                if (freshHit || (car.effect > 0.16 && car.index == focusCar.index)) {
                    if (freshHit) lastCarHitTickSeen[car.index] = car.lastHitTick
                    val hitS = car.s + car.lastHitLocalS
                    val rNode = EmberEngine.at(frame.road, hitS)
                    val hitLat = if (abs(car.lastHitLocalX) > 0.05) car.lastHitLocalX else sign(car.x) * 0.95
                    val sev = car.impactSeverity.toFloat().coerceIn(0.35f, 1.0f)
                    val burstCount = if (freshHit) (if (low) 6 else (12 + (sev * 10).toInt())) else 4
                    val hx = (rNode.x + cos(rNode.a) * (car.x + hitLat)).toFloat()
                    val hy = (rNode.y + 0.55 + car.jumpY).toFloat()
                    val hz = -(rNode.z - sin(rNode.a) * (car.x + hitLat)).toFloat()
                    val pushSign = -sign(hitLat.toFloat()).let { if (it == 0f) 1f else it }
                    for (k in 0 until burstCount) {
                        val ki = spkCursor; spkCursor = (spkCursor + 1) % sparkMax
                        val h1 = detHash(ki * 37 + k * 13 + (frame.timeSec * 120).toInt()) - 0.5f
                        val h2 = detHash(ki * 91 + k * 29 + (frame.timeSec * 120).toInt())
                        val h3 = detHash(ki * 53 + k * 19 + (frame.timeSec * 120).toInt()) - 0.5f
                        spkX[ki] = hx + h1 * 0.28f
                        spkY[ki] = hy + h2 * 0.22f
                        spkZ[ki] = hz + h3 * 0.28f
                        spkVx[ki] = (pushSign * (3.5f + h2 * 8.5f) + h1 * 6f) * (0.7f + 0.5f * sev)
                        spkVy[ki] = (2.8f + h2 * 6.5f) * (0.7f + 0.5f * sev)
                        spkVz[ki] = h3 * 10f
                        spkIsDebris[ki] = freshHit && (k % 4 == 0)
                        spkLife[ki] = (if (spkIsDebris[ki]) 0.42f else 0.34f) + h2 * 0.22f
                    }
                    if (freshHit) {
                        val si = smkCursor; smkCursor = (smkCursor + 1) % smokeMax
                        smkX[si] = hx; smkY[si] = hy + 0.08f; smkZ[si] = hz
                        smkLife[si] = 0.52f + sev * 0.25f
                    }
                }
            }
            if (smkTimer <= 0f) smkTimer = 0.05f else smkTimer -= dtF
        }

        fxBuilder.clear()

        // 1. Road-Aligned Tyre Skidmarks along actual car yaw/curve tangent
        for (i in 0 until skidMax) {
            if (!skidActive[i]) continue
            val sa = skidSin[i]
            val ca = skidCos[i]
            val hw = 0.13f; val hl = 0.44f
            for (sIdx in 0..1) {
                val p = i * 2 + sIdx
                val x = skidWx[p]; val y = skidWy[p]; val z = skidWz[p]
                val rx = ca * hw; val rz = -sa * hw
                val fx = sa * hl; val fz = ca * hl
                fxBuilder.quad(
                    floatArrayOf(x - rx - fx, y, z + rz + fz),
                    floatArrayOf(x + rx - fx, y, z - rz + fz),
                    floatArrayOf(x + rx + fx, y, z - rz - fz),
                    floatArrayOf(x - rx + fx, y, z + rz - fz),
                    0x5C111318, PbrMeshBuilder.MAT_MATTE, 0.85f,
                )
            }
        }

        // 2. Subtle genuine heavy-drift tyre smoke & contact sparks
        if (!low) {
            for (i in 0 until smokeMax) {
                if (smkLife[i] <= 0f) continue
                smkLife[i] -= dtF * 1.6f; smkY[i] += dtF * 0.9f
                val r = (0.30f - smkLife[i] * 0.15f).coerceIn(0.10f, 0.34f)
                val x = smkX[i]; val y = smkY[i]; val z = smkZ[i]
                fxBuilder.quad(floatArrayOf(x - r, y, z), floatArrayOf(x + r, y, z), floatArrayOf(x + r, y + r * 1.1f, z), floatArrayOf(x - r, y + r * 1.1f, z), 0x2ADAD4CC, PbrMeshBuilder.MAT_MATTE, 0.90f)
            }
            for (i in 0 until sparkMax) {
                if (spkLife[i] <= 0f) continue
                spkLife[i] -= dtF * 1.9f; spkX[i] += spkVx[i] * dtF; spkY[i] += spkVy[i] * dtF; spkZ[i] += spkVz[i] * dtF; spkVy[i] -= 15.5f * dtF
                val x = spkX[i]; val y = max(0.05f, spkY[i]); val z = spkZ[i]
                if (spkIsDebris[i]) {
                    val s = 0.085f
                    fxBuilder.quad(floatArrayOf(x - s, y, z), floatArrayOf(x + s, y, z), floatArrayOf(x + s * 0.8f, y + s * 1.2f, z - s), floatArrayOf(x - s * 0.6f, y + s * 1.1f, z - s), 0xFF282B31.toInt(), PbrMeshBuilder.MAT_MATTE, 0.82f)
                } else {
                    val col = if (spkLife[i] > 0.25f) 0xFFFFF0A8.toInt() else 0xFFFF9828.toInt()
                    fxBuilder.quad(floatArrayOf(x - 0.07f, y, z), floatArrayOf(x + 0.07f, y, z), floatArrayOf(x + 0.13f, y + 0.18f, z - 0.14f), floatArrayOf(x - 0.04f, y + 0.14f, z - 0.14f), col, PbrMeshBuilder.MAT_EMISSIVE, 0.15f)
                }
            }
        }

        // 3. Water-Only Spray on Rain/Moisture + Gravel/Mud/Snow Plumes on Loose Rally Surfaces
        val sprayBudget = if (low) 6 else 12
        for (car in frame.cars) {
            if (car.jumpY > 0.15 || car.eliminated || car.v < 12.0) continue
            if (abs(car.s - focusCar.s) > 95.0) continue
            val isLooseSurf = car.surfaceMat == com.duelarena.core.EmberSurfaceMaterial.GRAVEL ||
                car.surfaceMat == com.duelarena.core.EmberSurfaceMaterial.MUD ||
                car.surfaceMat == com.duelarena.core.EmberSurfaceMaterial.GRASS ||
                car.surfaceMat == com.duelarena.core.EmberSurfaceMaterial.SNOW ||
                car.surfaceMat == com.duelarena.core.EmberSurfaceMaterial.SHOULDER
            val onEdgeDrainL = (car.x - 0.96) in -5.55..-4.48
            val onEdgeDrainR = (car.x + 0.96) in 4.48..5.55
            val wetL = max(car.wheelWetL, if (onEdgeDrainL) 0.38 else 0.0)
            val wetR = max(car.wheelWetR, if (onEdgeDrainR) 0.38 else 0.0)
            if (!isLooseSurf && wetL < 0.25 && wetR < 0.25 && (!isStormRain || car.wheelWaterDepth < 0.2)) continue

            val rNode = EmberEngine.at(frame.road, car.s - 1.45)
            val spdFactor = ((car.v - 12.0) / 48.0).coerceIn(0.2, 1.0).toFloat()
            val plCount = if (car.index == focusCar.index) sprayBudget else 4
            for (wIdx in 0 until plCount) {
                val isRight = (wIdx and 1) == 1
                val trackWet = (if (isLooseSurf) 0.72 else if (isRight) wetR else wetL).toFloat().coerceIn(0f, 1f)
                if (trackWet < 0.25f) continue
                val phase = detHash(wIdx * 59 + car.index * 17 + (frame.timeSec * 90).toInt())
                val spreadX = (if (isRight) 0.96f else -0.96f) + (phase - 0.5f) * 0.24f
                val backM = (wIdx / 2) * (0.42f + car.wheelWaterDepth.toFloat() * 0.55f)
                val sx = (rNode.x + cos(rNode.a) * (car.x + spreadX) - sin(rNode.a) * backM).toFloat()
                val sz = -(rNode.z - sin(rNode.a) * (car.x + spreadX) - cos(rNode.a) * backM).toFloat()
                val sy = (rNode.y + 0.14 + phase * (0.36 + trackWet * 0.45) * spdFactor).toFloat()
                val szQ = 0.14f + trackWet * 0.13f * spdFactor
                var sprayCol = when (car.surfaceMat) {
                    com.duelarena.core.EmberSurfaceMaterial.SNOW -> 0x8CEAF4FA.toInt()
                    com.duelarena.core.EmberSurfaceMaterial.MUD, com.duelarena.core.EmberSurfaceMaterial.GRAVEL,
                    com.duelarena.core.EmberSurfaceMaterial.GRASS, com.duelarena.core.EmberSurfaceMaterial.SHOULDER -> 0x6A7E644A
                    else -> 0x5EE6EEF5
                }
                if (isNightScene && !low) {
                    val remSprayS = if (frame.classicHandling) car.s else (car.s % max(1, frame.trackLen))
                    val localRgb = EmberEngine.sampleLocalLightRgb(cachedTrackLights, remSprayS, car.x, 0.4, visAtten.toDouble())
                    var beamBoost = 0f
                    for (other in frame.cars) {
                        if (other.index == car.index || other.eliminated) continue
                        val behindGap = car.s - other.s
                        if (behindGap in 2.5..28.0 && abs(other.x - car.x) < 4.2) {
                            beamBoost = max(beamBoost, (1.0f - (behindGap / 28.0).toFloat()).coerceIn(0.25f, 1.0f))
                        }
                    }
                    val sr = ((0.52f + localRgb[0] * 0.48f + beamBoost * 0.45f) * 255f).toInt().coerceIn(70, 255)
                    val sg = ((0.58f + localRgb[1] * 0.42f + beamBoost * 0.42f) * 255f).toInt().coerceIn(80, 255)
                    val sb = ((0.68f + localRgb[2] * 0.45f + beamBoost * 0.36f) * 255f).toInt().coerceIn(95, 255)
                    val sa = (108 + (beamBoost * 84f).toInt()).coerceIn(90, 210)
                    sprayCol = (sa shl 24) or (sr shl 16) or (sg shl 8) or sb
                }
                fxBuilder.quad(floatArrayOf(sx - szQ, sy, sz), floatArrayOf(sx + szQ, sy, sz), floatArrayOf(sx + szQ * 0.6f, sy + szQ * 1.2f, sz), floatArrayOf(sx - szQ * 0.6f, sy + szQ * 1.2f, sz), sprayCol, PbrMeshBuilder.MAT_MATTE, 0.5f)
            }
        }

        // 3B. Cold-Air Idle / Low-Speed Exhaust Vapour Wisps (Summit Run, Khardung, Fog, or Night)
        if (!low && com.duelarena.core.EmberM3Systems.isColdAirCondition(frame.trackId, frame.timeOfDay, frame.weather)) {
            for (car in frame.cars) {
                if (car.eliminated || car.v > 20.0 || abs(car.s - focusCar.s) > 60.0) continue
                val idleStrength = ((20.0 - car.v) / 20.0).coerceIn(0.25, 1.0).toFloat()
                val rNode = EmberEngine.at(frame.road, car.s - 2.35)
                val wispCount = if (car.index == focusCar.index) 6 else 2
                for (w in 0 until wispCount) {
                    val sidePipe = if ((w and 1) == 0) -0.58f else 0.58f
                    val tickDrift = ((frame.timeSec * 5.0 + w * 0.37) % 1.0).toFloat()
                    val driftUp = 0.20f + tickDrift * 0.55f * idleStrength
                    val driftBack = tickDrift * (0.45f + (car.v.toFloat() * 0.04f))
                    val px = (rNode.x + cos(rNode.a) * (car.x + sidePipe) - sin(rNode.a) * driftBack).toFloat()
                    val pz = -(rNode.z - sin(rNode.a) * (car.x + sidePipe) - cos(rNode.a) * driftBack).toFloat()
                    val py = (rNode.y + driftUp).toFloat()
                    val qR = (0.09f + tickDrift * 0.12f)
                    val al = ((1f - tickDrift) * 72f * idleStrength).toInt().coerceIn(8, 84)
                    val col = (al shl 24) or 0xE6EDF5
                    fxBuilder.quad(floatArrayOf(px - qR, py, pz), floatArrayOf(px + qR, py, pz), floatArrayOf(px + qR * 1.15f, py + qR * 1.4f, pz), floatArrayOf(px - qR * 1.15f, py + qR * 1.4f, pz), col, PbrMeshBuilder.MAT_MATTE, 0.85f)
                }
            }
        }

        // 3C. Long Drive Ahead Fork Overhead Signage Banner
        frame.forkOffer?.let { offer ->
            val signS = offer.triggerS - 18.0
            if ((signS - focusCar.s) in -6.0..240.0) {
                val fNode = EmberEngine.at(frame.road, signS)
                val saF = sin(fNode.a).toFloat(); val caF = cos(fNode.a).toFloat()
                val wx = fNode.x.toFloat(); val wy = fNode.y.toFloat(); val wz = -fNode.z.toFloat()
                // Left amber branch board (-3.4..-0.2m), Right teal branch board (+0.2..+3.4m)
                val l0x = wx - caF * 4.4f; val l0z = wz + saF * 4.4f
                val m0x = wx - caF * 0.25f; val m0z = wz + saF * 0.25f
                val m1x = wx + caF * 0.25f; val m1z = wz - saF * 0.25f
                val r0x = wx + caF * 4.4f; val r0z = wz - saF * 4.4f
                fxBuilder.quad(floatArrayOf(l0x, wy + 4.2f, l0z), floatArrayOf(m0x, wy + 4.2f, m0z), floatArrayOf(m0x, wy + 5.7f, m0z), floatArrayOf(l0x, wy + 5.7f, l0z), 0xE6C53119.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
                fxBuilder.quad(floatArrayOf(m1x, wy + 4.2f, m1z), floatArrayOf(r0x, wy + 4.2f, r0z), floatArrayOf(r0x, wy + 5.7f, r0z), floatArrayOf(m1x, wy + 5.7f, m1z), 0xE61F6E7A.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            }
        }

        // 3D. Active Driver Special Ability Auras & EMP Shockwave Ring
        for (car in frame.cars) {
            if (car.eliminated || (car.abilityActiveSec <= 0.0 && car.empSlowSec <= 0.0)) continue
            val aNode = EmberEngine.at(frame.road, car.s)
            val ax = (aNode.x + cos(aNode.a) * car.x).toFloat()
            val az = -(aNode.z - sin(aNode.a) * car.x).toFloat()
            val ay = (aNode.y + car.jumpY + 0.16).toFloat()
            val isEmpSlowed = car.empSlowSec > 0.0 && car.abilityActiveSec <= 0.0
            val auraCol = when {
                isEmpSlowed -> 0x55A478FF
                car.abilityActiveKind == "shield_pulse" -> 0x5556C8FF
                car.abilityActiveKind == "emp_shock" -> 0x66A478FF
                car.abilityActiveKind == "repair_nanos" -> 0x555EE89A
                car.abilityActiveKind == "grip_lock" -> 0x55FFD447
                car.abilityActiveKind == "turbo_draft" -> 0x5558E4F2
                else -> 0x55FFB238
            }
            val rAura = if (car.abilityActiveKind == "emp_shock") (2.2f + ((3.5 - car.abilityActiveSec).toFloat().coerceIn(0f, 3.5f) * 3.8f)) else 2.25f
            fxBuilder.quad(
                floatArrayOf(ax - rAura, ay, az - rAura), floatArrayOf(ax + rAura, ay, az - rAura),
                floatArrayOf(ax + rAura, ay, az + rAura), floatArrayOf(ax - rAura, ay, az + rAura),
                auraCol, PbrMeshBuilder.MAT_EMISSIVE, 0.1f,
            )
        }

        // 3E. Damage Engine Smoke, Overheat Steam, Accident Wrecks, Tyre-Puncture Sparks & Helicopter Spotlight
        for (car in frame.cars) {
            if (car.eliminated || (car.health >= 0.55 && !car.engineOverheated && !car.tyrePunctured)) continue
            if (abs(car.s - focusCar.s) > 120.0) continue
            val hoodNode = EmberEngine.at(frame.road, car.s + 1.55)
            if (car.health < 0.55 || car.engineOverheated) {
                val wispCount = if (low) 2 else 4
                for (w in 0 until wispCount) {
                    val drift = ((frame.timeSec * 3.8 + w * 0.29) % 1.0).toFloat()
                    val sx = (hoodNode.x + cos(hoodNode.a) * (car.x + (w - 1.5f) * 0.22)).toFloat()
                    val sz = -(hoodNode.z - sin(hoodNode.a) * (car.x + (w - 1.5f) * 0.22)).toFloat()
                    val sy = (hoodNode.y + 0.85 + car.jumpY + drift * 1.45).toFloat()
                    val rS = 0.22f + drift * 0.34f
                    val col = if (car.engineOverheated) 0x80E8F2FF.toInt() else 0x8838383C.toInt()
                    fxBuilder.quad(floatArrayOf(sx - rS, sy, sz), floatArrayOf(sx + rS, sy, sz), floatArrayOf(sx + rS, sy + rS * 1.2f, sz), floatArrayOf(sx - rS, sy + rS * 1.2f, sz), col, PbrMeshBuilder.MAT_MATTE, 0.9f)
                }
            }
            if (car.tyrePunctured && car.v > 8.0) {
                val rimNode = EmberEngine.at(frame.road, car.s - 1.32)
                val sx = (rimNode.x + cos(rimNode.a) * (car.x + 0.92)).toFloat()
                val sz = -(rimNode.z - sin(rimNode.a) * (car.x + 0.92)).toFloat()
                val sy = (rimNode.y + 0.14).toFloat()
                val sp = 0.14f
                fxBuilder.quad(floatArrayOf(sx - sp, sy, sz), floatArrayOf(sx + sp, sy, sz), floatArrayOf(sx + sp * 0.4f, sy + 0.28f, sz - 0.35f), floatArrayOf(sx - sp * 0.4f, sy + 0.22f, sz - 0.35f), 0xFFFFC840.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.15f)
            }
        }
        for (tc in frame.trafficCars) {
            if (!tc.isAccident || abs(tc.s - focusCar.s) > 130.0) continue
            val tNode = EmberEngine.at(frame.road, tc.s)
            for (w in 0..2) {
                val drift = ((frame.timeSec * 2.6 + w * 0.33) % 1.0).toFloat()
                val sx = (tNode.x + cos(tNode.a) * tc.x).toFloat()
                val sz = -(tNode.z - sin(tNode.a) * tc.x).toFloat()
                val sy = (tNode.y + 1.0 + drift * 2.2).toFloat()
                val rS = 0.32f + drift * 0.45f
                fxBuilder.quad(floatArrayOf(sx - rS, sy, sz), floatArrayOf(sx + rS, sy, sz), floatArrayOf(sx + rS, sy + rS, sz), floatArrayOf(sx - rS, sy + rS, sz), 0x9928282C.toInt(), PbrMeshBuilder.MAT_MATTE, 0.9f)
            }
        }
        frame.helicopter?.takeIf { it.active && abs(it.s - focusCar.s) < 160.0 }?.let { heli ->
            val hNode = EmberEngine.at(frame.road, heli.s)
            val gx = (hNode.x + cos(hNode.a) * (heli.x * 0.4)).toFloat()
            val gz = -(hNode.z - sin(hNode.a) * (heli.x * 0.4)).toFloat()
            val gy = hNode.y.toFloat() + 0.08f
            val rSpot = if (heli.spotlightOnPlayer) 4.4f else 3.2f
            fxBuilder.quad(
                floatArrayOf(gx - rSpot, gy, gz - rSpot), floatArrayOf(gx + rSpot, gy, gz - rSpot),
                floatArrayOf(gx + rSpot, gy, gz + rSpot), floatArrayOf(gx - rSpot, gy, gz + rSpot),
                if (heli.spotlightOnPlayer) 0x55FFF6CC else 0x33D8EEFF, PbrMeshBuilder.MAT_EMISSIVE, 0.1f,
            )
        }
        // 3F. Falling Snowflakes & Heavy Thunderstorm Rain Streaks (world-anchored ahead of camera)
        if (frame.weather == EmberWeather.SNOW || isStormRain) {
            val isSnowP = frame.weather == EmberWeather.SNOW
            val streakCount = if (low) 16 else if (frame.weather == EmberWeather.STORM) 46 else 30
            val pCol = if (isSnowP) 0xCCFFFFFF.toInt() else 0x70C8DCF5
            val pW = if (isSnowP) 0.08f else 0.018f
            val pH = if (isSnowP) 0.08f else 0.65f
            for (k in 0 until streakCount) {
                val depth = 5.0 + detHash(k * 23 + 11) * 32.0
                val lat = (detHash(k * 47 + 7) - 0.5) * 18.0
                val pNode = EmberEngine.at(frame.road, focusCar.s + depth)
                val fallCycle = ((frame.timeSec * (if (isSnowP) 0.45 else 2.8) + detHash(k * 13)) % 1.0).toFloat()
                val sx = (pNode.x + cos(pNode.a) * lat).toFloat()
                val sz = -(pNode.z - sin(pNode.a) * lat).toFloat()
                val sy = pNode.y.toFloat() + 6.5f * (1f - fallCycle)
                fxBuilder.quad(floatArrayOf(sx - pW, sy, sz), floatArrayOf(sx + pW, sy, sz), floatArrayOf(sx + pW, sy + pH, sz), floatArrayOf(sx - pW, sy + pH, sz), pCol, PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            }
        }

        // 4. Night mist wisps & Cockpit windscreen droplets when raining
        if (isStormRain) {
            if (isNightScene && highTier && isFog) {
                val lap = if (frame.classicHandling || focusCar.s < 0.0) 0 else floor(focusCar.s / max(1, frame.trackLen)).toInt()
                val remS = if (frame.classicHandling) focusCar.s else (focusCar.s - lap * frame.trackLen)
                for (lt in cachedTrackLights) {
                    if (lt.s - remS !in -14.0..92.0) continue
                    val lNode = EmberEngine.at(frame.road, lt.s)
                    val mx = (lNode.x + cos(lNode.a) * (lt.x * 0.45) + (if (frame.classicHandling) 0.0 else lap * frame.lapSpanX.toDouble())).toFloat()
                    val mz = -(lNode.z - sin(lNode.a) * (lt.x * 0.45) + (if (frame.classicHandling) 0.0 else lap * frame.lapSpanZ.toDouble())).toFloat()
                    val my = (lNode.y + 0.55).toFloat()
                    val mr = ((0.35f + lt.r * 0.65f) * 255f).toInt().coerceIn(0, 255)
                    val mg = ((0.38f + lt.g * 0.62f) * 255f).toInt().coerceIn(0, 255)
                    val mb = ((0.42f + lt.b * 0.58f) * 255f).toInt().coerceIn(0, 255)
                    val mistCol = (0x24 shl 24) or (mr shl 16) or (mg shl 8) or mb
                    fxBuilder.quad(floatArrayOf(mx - 3.2f, my, mz), floatArrayOf(mx + 3.2f, my, mz), floatArrayOf(mx + 2.7f, my + 1.65f, mz), floatArrayOf(mx - 2.7f, my + 1.65f, mz), mistCol, PbrMeshBuilder.MAT_MATTE, 0.8f)
                }
            }
            if (isCockpit && !low) {
                if (!rainDropsInit) {
                    rainDropsInit = true
                    for (k in 0 until waterDropMax) {
                        rainDropX[k] = (detHash(k * 31) - 0.5f) * 1.15f; rainDropY[k] = detHash(k * 73) * 0.52f + 0.92f; rainDropSpeed[k] = 0.24f + detHash(k * 101) * 0.30f
                    }
                }
                val rFocus = EmberEngine.at(frame.road, focusCar.s)
                val wiperAng = sin(frame.timeSec * 5.2).toFloat() * 0.76f
                val sa = sin(rFocus.a).toFloat(); val ca = cos(rFocus.a).toFloat()
                for (k in 0 until waterDropMax) {
                    rainDropY[k] -= dtF * rainDropSpeed[k]
                    if (rainDropY[k] < 0.90f) { rainDropY[k] = 1.42f; rainDropX[k] = (detHash(k * 31 + (frame.timeSec * 30).toInt()) - 0.5f) * 1.15f }
                    val dxW = rainDropX[k] - (-0.10f); val dyW = rainDropY[k] - 0.89f
                    if (abs(atan2(dxW, max(0.05f, dyW)) - wiperAng) < 0.26f && (dxW * dxW + dyW * dyW) < 0.32f) continue
                    val cabRelX = (focusCar.x - 0.30f + rainDropX[k]); val forwardZ = 0.58f
                    val px = (rFocus.x + ca * cabRelX + sa * forwardZ).toFloat()
                    val pz = -(rFocus.z - sa * cabRelX + ca * forwardZ).toFloat()
                    val py = rFocus.y.toFloat() + focusCar.jumpY.toFloat() + rainDropY[k]
                    fxBuilder.quad(floatArrayOf(px - 0.012f, py, pz), floatArrayOf(px + 0.012f, py, pz), floatArrayOf(px + 0.008f, py + 0.036f, pz), floatArrayOf(px - 0.008f, py + 0.036f, pz), 0x99DFEEFA.toInt(), PbrMeshBuilder.MAT_GLASS, 0.1f)
                }
            }
        }

        val verts = fxBuilder.vertexCount
        if (verts <= 0) return
        Matrix.setIdentityM(modelMatrix, 0)
        GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, vpMatrix, 0)
        GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform1f(wAlphaLoc, 1.0f)
        val writtenFloats = fxBuilder.fillDirectBuffer(fxDirectBuf)
        if (writtenFloats <= 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fxVboId)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, writtenFloats * 4, fxDirectBuf)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        bindWorldBuffer(fxVboId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, writtenFloats / 14)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawDynamicFeature3D(feat: EmberRoadFeature, road: List<RoadNode>) {
        val sample = EmberEngine.at(road, feat.s)
        val wx = (sample.x + feat.x * cos(sample.a)).toFloat()
        val wz = -(sample.z - feat.x * sin(sample.a)).toFloat()
        val wy = sample.y.toFloat()
        val yawDeg = -(sample.a * 180.0 / PI).toFloat()
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wx, wy, wz)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform1f(wAlphaLoc, 1.0f)
        when (feat.kind) {
            EmberFeatureKind.CHICANE_BARRIER -> if (dynBarrierVboId != 0) {
                bindWorldBuffer(dynBarrierVboId); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, dynBarrierVertexCount)
            }
            EmberFeatureKind.WET_SLICK -> if (dynSlickVboId != 0) {
                bindWorldBuffer(dynSlickVboId); GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, dynSlickVertexCount)
            }
            else -> Unit
        }
    }

    private fun uploadTrackVbos(
        track: EmberTrack,
        road: List<RoadNode>,
        trackFeatures: List<EmberRoadFeature>,
        isNight: Boolean,
        lowTier: Boolean,
    ) {
        if (roadVboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(roadVboId), 0)
        if (propVboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(propVboId), 0)

        val built = EmberSceneryBuilder.buildTrackGeometry(track, road, trackFeatures, isNight, lowTier)
        roadStartByNode = built.roadStartByNode
        roadCountByNode = built.roadCountByNode
        propStartByNode = built.foliageStartByNode
        propCountByNode = built.foliageCountByNode
        trackNodeOffset = built.trackNodeOffset
        trackNodeCount = built.trackNodeCount

        val bufIds = IntArray(2)
        GLES30.glGenBuffers(2, bufIds, 0)
        roadVboId = bufIds[0]
        propVboId = bufIds[1]
        uploadFloatBuffer(roadVboId, built.roadBuilder.toFloatBuffer())
        uploadFloatBuffer(propVboId, built.foliageBuilder.toFloatBuffer())
    }

    private fun getOrCreateCarBodyVbos(
        specId: String,
        paintIdx: Int,
        decalId: String,
        bodyKitId: String,
        isPolice: Boolean,
    ): CachedCarVbos {
        val spec = EmberEngine.carSpecById(specId)
        val pIdx = paintIdx.coerceIn(0, EmberWorldCatalog.paintSwatches.lastIndex)
        val key = "${spec.id}_${pIdx}_${decalId}_${bodyKitId}_${if (isPolice) 1 else 0}"
        carBodyMeshCache[key]?.let { return it }
        val skin = when {
            isPolice -> intArrayOf(0xFF141821.toInt(), 0xFF283042.toInt(), 0xFF0A0D12.toInt(), 0xFF05070A.toInt(), 0xFFFFFFFF.toInt())
            pIdx > 0 -> EmberWorldCatalog.paintSwatches[pIdx].second
            else -> spec.skinColors
        }
        val kit = EmberBodyKit.entries.firstOrNull { it.id == bodyKitId } ?: EmberBodyKit.STOCK
        val decal = if (isPolice) EmberDecalStyle.CHECKERED else (EmberDecalStyle.entries.firstOrNull { it.id == decalId } ?: EmberDecalStyle.NONE)
        val meshes = EmberCarMeshBuilder.buildCarBody(spec.id, skin, spec.shape, isGhost = false, kit = kit, decal = decal, isPolice = isPolice, defaultPaintIdx = pIdx)
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        uploadFloatBuffer(ids[0], meshes.bodyOpaque.toFloatBuffer())
        uploadFloatBuffer(ids[1], meshes.glassLayer.toFloatBuffer())
        val entry = CachedCarVbos(ids[0], meshes.bodyOpaque.vertexCount, ids[1], meshes.glassLayer.vertexCount)
        carBodyMeshCache[key] = entry
        return entry
    }

    private fun getOrCreateWheelVbo(wheelId: String): Pair<Int, Int> {
        wheelMeshCache[wheelId]?.let { return it }
        val style = EmberWheelStyle.entries.firstOrNull { it.id == wheelId } ?: EmberWheelStyle.STOCK_ALLOY
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        val metalCol = if (style == EmberWheelStyle.STOCK_ALLOY) 0xFF3E444E.toInt() else style.rimColorHex
        val mesh = EmberCarMeshBuilder.buildWheel(metalCol)
        uploadFloatBuffer(ids[0], mesh.toFloatBuffer())
        val entry = ids[0] to mesh.vertexCount
        wheelMeshCache[wheelId] = entry
        return entry
    }

    private fun buildStaticCarAndSkyBuffers() {
        getOrCreateCarBodyVbos("gt_ember", 0, "none", "stock", false)
        getOrCreateWheelVbo("stock")

        val extraIds = IntArray(11)
        GLES30.glGenBuffers(11, extraIds, 0)

        carGhostVboId = extraIds[0]
        val ghostMeshes = EmberCarMeshBuilder.buildCarBody(
            "gt_ember",
            intArrayOf(0xFFA8D8EA.toInt(), 0xFFEAF7FA.toInt(), 0xFF619BB3.toInt(), 0xFF3E6C80.toInt(), 0xFFFFFFFF.toInt()),
            shape = EmberBodyShape.TRACK_COUPE,
            isGhost = true,
        )
        carGhostVerts = ghostMeshes.bodyOpaque.vertexCount
        uploadFloatBuffer(carGhostVboId, ghostMeshes.bodyOpaque.toFloatBuffer())

        tailIdleVboId = extraIds[1]
        val idleMesh = EmberCarMeshBuilder.buildTaillights(braking = false)
        tailIdleCount = idleMesh.vertexCount
        uploadFloatBuffer(tailIdleVboId, idleMesh.toFloatBuffer())

        brakeLightVboId = extraIds[2]
        val brakeMesh = EmberCarMeshBuilder.buildTaillights(braking = true)
        brakeLightCount = brakeMesh.vertexCount
        uploadFloatBuffer(brakeLightVboId, brakeMesh.toFloatBuffer())

        wheelVboId = extraIds[3]
        val wheelMesh = EmberCarMeshBuilder.buildWheel(0xFF3E444E.toInt())
        wheelVertexCount = wheelMesh.vertexCount
        uploadFloatBuffer(wheelVboId, wheelMesh.toFloatBuffer())

        // Chassis Directional/Under-Body Soft Occlusion Shadow
        chassisShadowVboId = extraIds[4]
        val chassisMesh = PbrMeshBuilder(initialFloats = 512, negateZ = true).apply {
            val core = 0xB007090E.toInt()
            val edge = 0x0007090E
            quad(floatArrayOf(-0.98f, 0.02f, -2.02f), floatArrayOf(0.98f, 0.02f, -2.02f), floatArrayOf(0.98f, 0.02f, 1.98f), floatArrayOf(-0.98f, 0.02f, 1.98f), core, PbrMeshBuilder.MAT_MATTE, 0.9f)
            quad(floatArrayOf(-1.35f, 0.019f, -2.38f), floatArrayOf(1.35f, 0.019f, -2.38f), floatArrayOf(0.98f, 0.02f, -2.02f), floatArrayOf(-0.98f, 0.02f, -2.02f), edge, PbrMeshBuilder.MAT_MATTE, 0.9f)
            quad(floatArrayOf(-0.98f, 0.02f, 1.98f), floatArrayOf(0.98f, 0.02f, 1.98f), floatArrayOf(1.35f, 0.019f, 2.35f), floatArrayOf(-1.35f, 0.019f, 2.35f), edge, PbrMeshBuilder.MAT_MATTE, 0.9f)
            quad(floatArrayOf(-1.35f, 0.019f, -2.38f), floatArrayOf(-0.98f, 0.02f, -2.02f), floatArrayOf(-0.98f, 0.02f, 1.98f), floatArrayOf(-1.35f, 0.019f, 2.35f), edge, PbrMeshBuilder.MAT_MATTE, 0.9f)
            quad(floatArrayOf(0.98f, 0.02f, -2.02f), floatArrayOf(1.35f, 0.019f, -2.38f), floatArrayOf(1.35f, 0.019f, 2.35f), floatArrayOf(0.98f, 0.02f, 1.98f), edge, PbrMeshBuilder.MAT_MATTE, 0.9f)
        }
        chassisShadowVertexCount = chassisMesh.vertexCount
        uploadFloatBuffer(chassisShadowVboId, chassisMesh.toFloatBuffer())

        // Dense Radial Tyre Contact AO Shadow under each wheel contact patch
        tyreShadowVboId = extraIds[10]
        val tyreShadowMesh = PbrMeshBuilder(initialFloats = 512, negateZ = false).apply {
            val segs = 12
            val core = 0xE6050609.toInt()
            val edge = 0x00050609
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val rx0 = cos(a0) * 0.24f; val rz0 = sin(a0) * 0.38f
                val rx1 = cos(a1) * 0.24f; val rz1 = sin(a1) * 0.38f
                tri(floatArrayOf(0f, 0.022f, 0f), floatArrayOf(rx0, 0.022f, rz0), floatArrayOf(rx1, 0.022f, rz1), core, PbrMeshBuilder.MAT_MATTE, 0.9f)
                val ox0 = cos(a0) * 0.42f; val oz0 = sin(a0) * 0.56f
                val ox1 = cos(a1) * 0.42f; val oz1 = sin(a1) * 0.56f
                quad(floatArrayOf(rx0, 0.022f, rz0), floatArrayOf(ox0, 0.021f, oz0), floatArrayOf(ox1, 0.021f, oz1), floatArrayOf(rx1, 0.022f, rz1), edge, PbrMeshBuilder.MAT_MATTE, 0.9f)
            }
        }
        tyreShadowVertexCount = tyreShadowMesh.vertexCount
        uploadFloatBuffer(tyreShadowVboId, tyreShadowMesh.toFloatBuffer())

        flameVboId = extraIds[5]
        val flameMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            quad(floatArrayOf(-0.07f, 0.03f, 0f), floatArrayOf(0.07f, 0.03f, 0f), floatArrayOf(0.01f, 0f, -1.35f), floatArrayOf(-0.01f, 0f, -1.35f), 0xBBFF7528.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(-0.04f, 0.01f, 0f), floatArrayOf(0.04f, 0.01f, 0f), floatArrayOf(0.005f, 0f, -0.78f), floatArrayOf(-0.005f, 0f, -0.78f), 0xFFFFF8C1.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
        }
        flameVertexCount = flameMesh.vertexCount
        uploadFloatBuffer(flameVboId, flameMesh.toFloatBuffer())

        skyQuadVboId = extraIds[6]
        val skyData = floatArrayOf(
            -1f, 1f, 0f, 0f,
            1f, 1f, 1f, 0f,
            1f, -1f, 1f, 1f,
            -1f, 1f, 0f, 0f,
            1f, -1f, 1f, 1f,
            -1f, -1f, 0f, 1f,
        )
        uploadFloatBuffer(skyQuadVboId, floatArrayToBuffer(skyData))

        policeBarRedVboId = extraIds[7]
        val pRed = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            addBox(-0.52f, -0.02f, 1.32f, 1.46f, -0.25f, 0.05f, 0xFFFF1A1A.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            addBox(0.02f, 0.52f, 1.32f, 1.46f, -0.25f, 0.05f, 0xFF1F3868.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
        }
        uploadFloatBuffer(policeBarRedVboId, pRed.toFloatBuffer())

        policeBarBlueVboId = extraIds[8]
        val pBlue = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            addBox(-0.52f, -0.02f, 1.32f, 1.46f, -0.25f, 0.05f, 0xFF551118.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            addBox(0.02f, 0.52f, 1.32f, 1.46f, -0.25f, 0.05f, 0xFF288CFF.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
        }
        uploadFloatBuffer(policeBarBlueVboId, pBlue.toFloatBuffer())

        headlightVboId = extraIds[9]
        val hl = PbrMeshBuilder(initialFloats = 512, negateZ = true).apply {
            val nearGlow = 0x2AFFEFBE.toInt()
            val midGlow = 0x16FFE7A6.toInt()
            val farGlow = 0x03FFE090.toInt()
            quad(floatArrayOf(-0.80f, 0.04f, 2.2f), floatArrayOf(-0.44f, 0.04f, 2.2f), floatArrayOf(-0.30f, 0.04f, 8.5f), floatArrayOf(-1.45f, 0.04f, 8.5f), nearGlow, PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(0.44f, 0.04f, 2.2f), floatArrayOf(0.80f, 0.04f, 2.2f), floatArrayOf(1.45f, 0.04f, 8.5f), floatArrayOf(0.30f, 0.04f, 8.5f), nearGlow, PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(-1.45f, 0.04f, 8.5f), floatArrayOf(-0.30f, 0.04f, 8.5f), floatArrayOf(-0.18f, 0.04f, 14.5f), floatArrayOf(-2.05f, 0.04f, 14.5f), midGlow, PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(0.30f, 0.04f, 8.5f), floatArrayOf(1.45f, 0.04f, 8.5f), floatArrayOf(2.05f, 0.04f, 14.5f), floatArrayOf(0.18f, 0.04f, 14.5f), midGlow, PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(-2.05f, 0.04f, 14.5f), floatArrayOf(-0.18f, 0.04f, 14.5f), floatArrayOf(-0.10f, 0.04f, 20.0f), floatArrayOf(-2.55f, 0.04f, 20.0f), farGlow, PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(0.18f, 0.04f, 14.5f), floatArrayOf(2.05f, 0.04f, 14.5f), floatArrayOf(2.55f, 0.04f, 20.0f), floatArrayOf(0.10f, 0.04f, 20.0f), farGlow, PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
        }
        headlightVertexCount = hl.vertexCount
        uploadFloatBuffer(headlightVboId, hl.toFloatBuffer())

        val wearIds = IntArray(12)
        GLES30.glGenBuffers(12, wearIds, 0)
        heliBodyVboId = wearIds[5]
        val heliMesh = PbrMeshBuilder(initialFloats = 1024, negateZ = true).apply {
            addBox(-0.95f, 0.95f, -0.55f, 0.85f, -1.85f, 1.85f, 0xFF151C28.toInt(), PbrMeshBuilder.MAT_METAL, 0.45f)
            addBox(-0.82f, 0.82f, 0.0f, 0.65f, 1.25f, 2.15f, 0xFF28486B.toInt(), PbrMeshBuilder.MAT_GLASS, 0.12f)
            addBox(-0.26f, 0.26f, 0.0f, 0.45f, -5.2f, -1.85f, 0xFF151C28.toInt(), PbrMeshBuilder.MAT_METAL, 0.45f)
            addBox(-0.8f, 0.8f, 0.1f, 0.95f, -5.5f, -4.9f, 0xFFED421F.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.3f)
        }
        heliBodyVerts = heliMesh.vertexCount
        uploadFloatBuffer(heliBodyVboId, heliMesh.toFloatBuffer())

        heliRotorVboId = wearIds[6]
        val rotorMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            addBox(-4.8f, 4.8f, -0.06f, 0.06f, -0.18f, 0.18f, 0xFF252A32.toInt(), PbrMeshBuilder.MAT_METAL, 0.35f)
            addBox(-0.18f, 0.18f, -0.06f, 0.06f, -4.8f, 4.8f, 0xFF252A32.toInt(), PbrMeshBuilder.MAT_METAL, 0.35f)
        }
        heliRotorVerts = rotorMesh.vertexCount
        uploadFloatBuffer(heliRotorVboId, rotorMesh.toFloatBuffer())

        rockVboId = wearIds[7]
        val rockMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            addBox(-0.92f, 0.92f, -0.75f, 0.78f, -0.82f, 0.88f, 0xFF6B6258.toInt(), PbrMeshBuilder.MAT_MATTE, 0.94f)
            addBox(-0.62f, 0.74f, 0.55f, 1.05f, -0.58f, 0.62f, 0xFF827668.toInt(), PbrMeshBuilder.MAT_MATTE, 0.94f)
        }
        rockVerts = rockMesh.vertexCount
        uploadFloatBuffer(rockVboId, rockMesh.toFloatBuffer())

        spikeStripVboId = wearIds[8]
        val spikeMesh = PbrMeshBuilder(initialFloats = 512, negateZ = true).apply {
            addBox(-1.95f, 1.95f, 0.0f, 0.14f, -0.22f, 0.22f, 0xFFFFC836.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.25f)
            for (sx in -7..7) {
                val px = sx * 0.24f
                addBox(px - 0.04f, px + 0.04f, 0.14f, 0.36f, -0.06f, 0.06f, 0xFFDDE4EC.toInt(), PbrMeshBuilder.MAT_METAL, 0.25f)
            }
        }
        spikeStripVerts = spikeMesh.vertexCount
        uploadFloatBuffer(spikeStripVboId, spikeMesh.toFloatBuffer())

        truckBoxVboId = wearIds[9]
        val truckMesh = PbrMeshBuilder(initialFloats = 512, negateZ = true).apply {
            addBox(-1.18f, 1.18f, 0.35f, 2.85f, -3.8f, 1.6f, 0xFFDCD8CE.toInt(), PbrMeshBuilder.MAT_MATTE, 0.72f)
            addBox(-1.12f, 1.12f, 0.35f, 2.15f, 1.6f, 3.65f, 0xFF284D7A.toInt(), PbrMeshBuilder.MAT_METAL, 0.42f)
            addBox(-1.05f, 1.05f, 1.35f, 2.02f, 2.75f, 3.68f, 0xFF334C66.toInt(), PbrMeshBuilder.MAT_GLASS, 0.1f)
        }
        truckBoxVerts = truckMesh.vertexCount
        uploadFloatBuffer(truckBoxVboId, truckMesh.toFloatBuffer())

        busBoxVboId = wearIds[10]
        val busMesh = PbrMeshBuilder(initialFloats = 512, negateZ = true).apply {
            addBox(-1.22f, 1.22f, 0.32f, 3.12f, -4.7f, 4.7f, 0xFFE6A82E.toInt(), PbrMeshBuilder.MAT_METAL, 0.45f)
            addBox(-1.24f, 1.24f, 1.55f, 2.55f, -4.2f, 4.2f, 0xFF1E2D3D.toInt(), PbrMeshBuilder.MAT_GLASS, 0.10f)
        }
        busBoxVerts = busMesh.vertexCount
        uploadFloatBuffer(busBoxVboId, busMesh.toFloatBuffer())

        ambBoxVboId = wearIds[11]
        val ambMesh = PbrMeshBuilder(initialFloats = 512, negateZ = true).apply {
            addBox(-1.08f, 1.08f, 0.32f, 2.35f, -2.6f, 2.6f, 0xFFF2F4F7.toInt(), PbrMeshBuilder.MAT_METAL, 0.38f)
            addBox(-1.10f, 1.10f, 0.95f, 1.28f, -2.55f, 2.55f, 0xFFE02424.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.3f)
            addBox(-0.98f, 0.98f, 1.38f, 2.02f, 1.8f, 2.62f, 0xFF284664.toInt(), PbrMeshBuilder.MAT_GLASS, 0.1f)
        }
        ambBoxVerts = ambMesh.vertexCount
        uploadFloatBuffer(ambBoxVboId, ambMesh.toFloatBuffer())
        scratchVboId = wearIds[0]
        val scratchMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            val scCol = 0xFFD0C9BD.toInt()
            quad(floatArrayOf(-0.62f, 0.90f, 0.52f), floatArrayOf(-0.34f, 0.90f, 0.52f), floatArrayOf(-0.42f, 0.85f, 1.55f), floatArrayOf(-0.56f, 0.85f, 1.55f), scCol, PbrMeshBuilder.MAT_MATTE, 0.8f)
            quad(floatArrayOf(0.99f, 0.55f, -0.8f), floatArrayOf(1.01f, 0.63f, -0.8f), floatArrayOf(1.01f, 0.72f, 1.1f), floatArrayOf(0.99f, 0.62f, 1.1f), scCol, PbrMeshBuilder.MAT_MATTE, 0.8f)
            quad(floatArrayOf(-1.01f, 0.63f, -0.9f), floatArrayOf(-0.99f, 0.55f, -0.9f), floatArrayOf(-0.99f, 0.61f, 0.9f), floatArrayOf(-1.01f, 0.71f, 0.9f), scCol, PbrMeshBuilder.MAT_MATTE, 0.8f)
        }
        scratchVertexCount = scratchMesh.vertexCount
        uploadFloatBuffer(scratchVboId, scratchMesh.toFloatBuffer())

        rivalMarkerVboId = wearIds[1]
        val rivalMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            addBox(-0.22f, 0.22f, 1.98f, 2.35f, -0.18f, 0.18f, 0xFFED421F.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            addBox(-0.12f, 0.12f, 2.35f, 2.52f, -0.12f, 0.12f, 0xFFFFD06F.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
        }
        rivalMarkerVertexCount = rivalMesh.vertexCount
        uploadFloatBuffer(rivalMarkerVboId, rivalMesh.toFloatBuffer())

        dynBarrierVboId = wearIds[2]
        val dynBarMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            addBox(-1.05f, 1.05f, 0.0f, 0.92f, -0.9f, 0.9f, 0xFFC02D18.toInt(), PbrMeshBuilder.MAT_MATTE, 0.70f)
            addBox(-0.78f, 0.78f, 0.35f, 0.68f, -0.93f, 0.93f, 0xFFE5DFCE.toInt(), PbrMeshBuilder.MAT_MATTE, 0.70f)
        }
        dynBarrierVertexCount = dynBarMesh.vertexCount
        uploadFloatBuffer(dynBarrierVboId, dynBarMesh.toFloatBuffer())

        dynSlickVboId = wearIds[3]
        val dynSlickMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            quad(floatArrayOf(-2.15f, 0.032f, -7.0f), floatArrayOf(2.15f, 0.032f, -7.0f), floatArrayOf(2.15f, 0.032f, 7.0f), floatArrayOf(-2.15f, 0.032f, 7.0f), 0xDD1A3E59.toInt(), PbrMeshBuilder.MAT_WATER, 0.08f)
        }
        dynSlickVertexCount = dynSlickMesh.vertexCount
        uploadFloatBuffer(dynSlickVboId, dynSlickMesh.toFloatBuffer())

        val cabIds = IntArray(3)
        GLES30.glGenBuffers(3, cabIds, 0)
        cockpitDashVboId = cabIds[0]
        val dashMesh = PbrMeshBuilder(initialFloats = 1024, negateZ = true).apply {
            val trimDark = 0xFF13181F.toInt()
            val trimMid = 0xFF222A35.toInt()
            quad(floatArrayOf(-0.98f, 0.72f, 0.12f), floatArrayOf(0.98f, 0.72f, 0.12f), floatArrayOf(0.92f, 0.85f, 0.68f), floatArrayOf(-0.92f, 0.85f, 0.68f), trimDark, PbrMeshBuilder.MAT_MATTE, 0.82f)
            quad(floatArrayOf(-0.56f, 0.84f, 0.16f), floatArrayOf(-0.04f, 0.84f, 0.16f), floatArrayOf(-0.06f, 0.96f, 0.25f), floatArrayOf(-0.54f, 0.96f, 0.25f), trimMid, PbrMeshBuilder.MAT_MATTE, 0.75f)
            quad(floatArrayOf(-0.46f, 0.88f, 0.155f), floatArrayOf(-0.20f, 0.88f, 0.155f), floatArrayOf(-0.20f, 0.91f, 0.175f), floatArrayOf(-0.46f, 0.91f, 0.175f), 0xFFFFB43B.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(-0.20f, 0.88f, 0.155f), floatArrayOf(-0.12f, 0.88f, 0.155f), floatArrayOf(-0.12f, 0.91f, 0.175f), floatArrayOf(-0.20f, 0.91f, 0.175f), 0xFFED421F.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
            quad(floatArrayOf(-0.92f, 0.82f, 0.56f), floatArrayOf(-0.82f, 0.82f, 0.56f), floatArrayOf(-0.62f, 1.32f, 0.08f), floatArrayOf(-0.72f, 1.32f, 0.08f), trimDark, PbrMeshBuilder.MAT_MATTE, 0.84f)
            quad(floatArrayOf(0.82f, 0.82f, 0.56f), floatArrayOf(0.92f, 0.82f, 0.56f), floatArrayOf(0.72f, 1.32f, 0.08f), floatArrayOf(0.62f, 1.32f, 0.08f), trimDark, PbrMeshBuilder.MAT_MATTE, 0.84f)
            quad(floatArrayOf(-0.74f, 1.31f, 0.08f), floatArrayOf(0.74f, 1.31f, 0.08f), floatArrayOf(0.74f, 1.40f, 0.08f), floatArrayOf(-0.74f, 1.40f, 0.08f), trimDark, PbrMeshBuilder.MAT_MATTE, 0.84f)
            addBox(-0.18f, 0.18f, 1.21f, 1.29f, 0.18f, 0.24f, trimMid, PbrMeshBuilder.MAT_MATTE, 0.78f)
            quad(floatArrayOf(-0.16f, 1.22f, 0.175f), floatArrayOf(0.16f, 1.22f, 0.175f), floatArrayOf(0.16f, 1.28f, 0.175f), floatArrayOf(-0.16f, 1.28f, 0.175f), 0xFF53708A.toInt(), PbrMeshBuilder.MAT_GLASS, 0.05f)
        }
        cockpitDashVertexCount = dashMesh.vertexCount
        uploadFloatBuffer(cockpitDashVboId, dashMesh.toFloatBuffer())

        cockpitWheelVboId = cabIds[1]
        val steerMesh = PbrMeshBuilder(initialFloats = 1024, negateZ = true).apply {
            val segs = 18
            for (i in 0 until segs) {
                val a0 = (2.0 * PI * i / segs).toFloat()
                val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                val col = if (i == 4) 0xFFC22B18.toInt() else 0xFF181D24.toInt()
                quad(floatArrayOf(cos(a0) * 0.125f, sin(a0) * 0.125f, 0f), floatArrayOf(cos(a0) * 0.162f, sin(a0) * 0.162f, 0f), floatArrayOf(cos(a1) * 0.162f, sin(a1) * 0.162f, 0f), floatArrayOf(cos(a1) * 0.125f, sin(a1) * 0.125f, 0f), col, PbrMeshBuilder.MAT_MATTE, 0.78f)
            }
            quad(floatArrayOf(-0.13f, -0.02f, -0.005f), floatArrayOf(0.13f, -0.02f, -0.005f), floatArrayOf(0.13f, 0.02f, -0.005f), floatArrayOf(-0.13f, 0.02f, -0.005f), 0xFF8C949E.toInt(), PbrMeshBuilder.MAT_METAL, 0.36f)
            quad(floatArrayOf(-0.02f, -0.13f, -0.005f), floatArrayOf(0.02f, -0.13f, -0.005f), floatArrayOf(0.02f, 0.02f, -0.005f), floatArrayOf(-0.02f, 0.02f, -0.005f), 0xFF8C949E.toInt(), PbrMeshBuilder.MAT_METAL, 0.36f)
        }
        cockpitWheelVertexCount = steerMesh.vertexCount
        uploadFloatBuffer(cockpitWheelVboId, steerMesh.toFloatBuffer())

        cockpitWiperVboId = cabIds[2]
        val wiperMesh = PbrMeshBuilder(initialFloats = 256, negateZ = true).apply {
            quad(floatArrayOf(-0.014f, 0f, 0f), floatArrayOf(0.014f, 0f, 0f), floatArrayOf(0.009f, 0.56f, 0f), floatArrayOf(-0.009f, 0.56f, 0f), 0xFF0E1218.toInt(), PbrMeshBuilder.MAT_MATTE, 0.80f)
        }
        cockpitWiperVertexCount = wiperMesh.vertexCount
        uploadFloatBuffer(cockpitWiperVboId, wiperMesh.toFloatBuffer())
    }

    private fun bindWorldBuffer(vboId: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 56, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 56, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, 56, 24)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 56, 40)
    }

    private fun bindTexBuffer(vboId: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 20, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 20, 12)
    }

    private fun uploadFloatBuffer(vboId: Int, fb: FloatBuffer) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, fb.capacity() * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun floatArrayToBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(data)
            position(0)
        }

    private fun emitPerfSnapshot() {
        val count = frameTimeFilled
        if (count == 0) return
        val copy = FloatArray(count)
        System.arraycopy(frameTimesMs, 0, copy, 0, count)
        copy.sort()
        val p95 = copy[((count - 1) * 0.95f).toInt()]
        var sum = 0f
        for (i in 0 until count) sum += copy[i]
        val avgMs = sum / count
        val fps = if (avgMs > 0f) (1000f / avgMs).coerceIn(1f, 120f) else 60f
        if (BuildConfig.DEBUG) {
            Log.d("EmberPerf", String.format(java.util.Locale.US, "fps=%.1f avgMs=%.2f p95Ms=%.2f lowDetail=%s", fps, avgMs, p95, adaptiveLowDetail))
        }
        onPerfSample(EmberPerfSnapshot(fps = fps, p95FrameMs = p95, adaptiveLowDetail = adaptiveLowDetail))
    }

    private fun detHash(n: Int): Float {
        var a = n * 0x5bd1e995
        a = a xor (a ushr 17)
        val u = (a * 0x27d4eb2d).toLong() and 0xFFFFFFFFL
        return u / 4294967296f
    }

    private fun buildProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSource)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSource)
        if (vs == 0 || fs == 0) return 0
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("EmberGL", "Link error: ${GLES30.glGetProgramInfoLog(prog)}")
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            Log.e("EmberGL", "Compile error: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    companion object {
        private const val WORLD_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNorm;
layout(location = 2) in vec4 aColor;
layout(location = 3) in vec4 aPbr;
uniform mat4 uMvp;
uniform mat4 uModel;
out vec4 vColor;
out vec3 vNormal;
out vec3 vWorldPos;
out vec4 vPbr;
out float vDepth;
void main() {
    vec4 world = uModel * vec4(aPos, 1.0);
    vec4 clip = uMvp * vec4(aPos, 1.0);
    gl_Position = clip;
    vDepth = clip.w;
    vWorldPos = world.xyz;
    vNormal = normalize(mat3(uModel) * aNorm);
    vColor = aColor;
    vPbr = aPbr;
}"""

        private const val WORLD_FS = """#version 300 es
precision mediump float;
in vec4 vColor;
in vec3 vNormal;
in vec3 vWorldPos;
in vec4 vPbr;
in float vDepth;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform vec3 uLightDir;
uniform vec3 uSunColor;
uniform vec3 uSkyFill;
uniform vec3 uEyePos;
uniform float uTimeSec;
uniform float uAlpha;
uniform vec4 uTint;
uniform float uWetRoad;
uniform float uIsNight;
uniform float uStudioMode;
uniform float uCedarDapple;
uniform sampler2D uAsphaltTex;
uniform sampler2D uAsphaltDetailTex;
uniform sampler2D uAtlasTex;
uniform vec4 uLocalPos[4];
uniform vec4 uLocalCol[4];
uniform int uNumLocalLights;
out vec4 fragColor;

// Analytic PBR environment bands reflecting sky dome, cedar horizon silhouette, steel-blue lake & galvanized rail
vec3 sampleEnvBand(vec3 rDir, vec3 sunDir) {
    if (uStudioMode > 0.5) {
        float overhead = smoothstep(0.38, 0.88, rDir.y);
        float softbox = smoothstep(-0.04, 0.14, rDir.y) * (1.0 - smoothstep(0.14, 0.30, rDir.y));
        float keyLobe = pow(max(dot(rDir, sunDir), 0.0), 26.0);
        return vec3(0.06, 0.065, 0.07) + vec3(0.42) * softbox + vec3(0.55) * overhead * 0.65 + vec3(0.95) * keyLobe;
    }
    // Warm golden-hour horizon blending smoothly into slate-blue sky dome + dark pine silhouette + steel guardrail band
    vec3 skyHor = vec3(0.68, 0.56, 0.48);
    vec3 skyMid = vec3(0.32, 0.46, 0.66);
    vec3 skyZen = vec3(0.11, 0.25, 0.54);
    vec3 skyCol = mix(skyHor, mix(skyMid, skyZen, smoothstep(0.18, 0.85, rDir.y)), smoothstep(0.0, 0.36, rDir.y));
    float cloudBand = smoothstep(0.22, 0.54, sin(rDir.x * 3.1 + rDir.z * 2.2) * 0.5 + 0.5) * smoothstep(0.10, 0.44, rDir.y);
    skyCol = mix(skyCol, vec3(0.92, 0.84, 0.75), cloudBand * 0.28);
    float sunGlow = pow(max(dot(rDir, sunDir), 0.0), 42.0);
    skyCol += uSunColor * sunGlow * 0.82;

    float treeMask = smoothstep(-0.08, 0.03, rDir.y) * (1.0 - smoothstep(0.08, 0.20, rDir.y));
    vec3 bandCol = mix(vec3(0.025, 0.045, 0.022), vec3(0.12, 0.21, 0.31), smoothstep(-0.15, 0.35, rDir.x));
    vec3 col = mix(skyCol, bandCol, treeMask);

    float railBand = smoothstep(-0.14, -0.07, rDir.y) * (1.0 - smoothstep(-0.05, 0.01, rDir.y)) * smoothstep(0.28, 0.75, abs(rDir.x));
    col = mix(col, vec3(0.42, 0.46, 0.50), railBand * 0.72);

    // Dark ground asphalt bounce below horizon
    vec3 groundCol = mix(vec3(0.03, 0.035, 0.040), bandCol, smoothstep(-0.28, -0.06, rDir.y));
    col = mix(groundCol, col, smoothstep(-0.09, 0.03, rDir.y));
    return mix(col, col * 0.16, uIsNight);
}

float ggxD(float ndh, float rough) {
    float a = max(0.04, rough * rough);
    float a2 = a * a;
    float d = ndh * ndh * (a2 - 1.0) + 1.0;
    return a2 / max(0.001, 3.14159 * d * d);
}

void main() {
    vec3 n = normalize(vNormal);
    vec3 viewDir = normalize(uEyePos - vWorldPos);
    vec3 lDir = normalize(uLightDir);
    float matId = vPbr.z;
    float rough = clamp(vPbr.w, 0.04, 0.94);

    // Fast linear sRGB decode (x*x avoids expensive pow() per pixel on mobile GPUs!)
    vec3 rgbRaw = max(vColor.rgb * uTint.rgb, vec3(0.001));
    vec3 albedo = rgbRaw * rgbRaw;
    float waterMask = 0.0;

    if (matId >= 4.5 && matId < 5.5) {
        // Mipmapped matte asphalt + micro bump + local gutter drainage water mask
        vec3 rtRaw = max(texture(uAsphaltTex, vPbr.xy).rgb, vec3(0.01));
        vec3 roadTex = rtRaw * rtRaw;
        vec4 det = texture(uAsphaltDetailTex, vPbr.xy);
        vec2 microN = det.xy * 2.0 - 1.0;
        n = normalize(n + vec3(microN.x * 0.24, 0.0, microN.y * 0.24));
        albedo = albedo * roadTex * 1.95;

        float edgeMoist = clamp((vColor.b - vColor.r) * 18.0, 0.0, 1.0);
        float macroWet = smoothstep(0.42, 0.78, det.a);
        waterMask = max(uWetRoad * (0.28 + 0.72 * macroWet), edgeMoist * (0.45 + 0.55 * macroWet));
        rough = mix(rough, 0.09, waterMask);
        albedo *= (1.0 - 0.34 * waterMask);
    } else if (matId >= 6.5) {
        // Atlas-mapped mossy stone retaining wall masonry
        vec3 stRaw = max(texture(uAtlasTex, vPbr.xy).rgb, vec3(0.01));
        albedo = albedo * (stRaw * stRaw) * 1.55;
    } else if (matId >= 5.5 && matId < 6.5) {
        // Steel-blue Lake Asahi water with capillary wave ripples
        vec2 rp = mod(vWorldPos.xz, 32.0);
        float wx = sin(rp.x * 1.3 + uTimeSec * 1.6) * 0.035 + cos(rp.y * 2.1 - uTimeSec * 1.1) * 0.025;
        float wz = cos(rp.y * 1.7 + uTimeSec * 1.4) * 0.035 + sin(rp.x * 2.6 + uTimeSec * 0.9) * 0.025;
        n = normalize(vec3(wx, 1.0, wz));
        rough = 0.07;
        waterMask = 1.0;
    }

    if (matId >= 3.5 && matId < 4.5) {
        // Emissive tail lights, reflectors, or LEDs without exaggerated bloom wash
        vec3 hdrEm = albedo * 1.95;
        vec3 mappedEm = (hdrEm * (2.51 * hdrEm + 0.03)) / (hdrEm * (2.43 * hdrEm + 0.59) + 0.14);
        fragColor = vec4(sqrt(clamp(mappedEm, 0.0, 1.0)), vColor.a * uTint.a * uAlpha);
        return;
    }

    // Overhanging cedar canopy sunlight breakup across left shoulder, road & moving car
    float dappleSun = 1.0;
    if (uCedarDapple > 0.01 && uIsNight < 0.5 && uStudioMode < 0.5) {
        vec2 dp = mod(vWorldPos.xz, 32.0);
        float canopyWave = sin(dp.y * 0.56 + dp.x * 0.24) + 0.5 * cos(dp.y * 1.25 - dp.x * 0.45);
        float branchShade = smoothstep(-0.35, 0.45, canopyWave);
        float reachWeight = smoothstep(5.5, -5.8, vWorldPos.x * 0.35) * 0.55 + 0.28;
        dappleSun = mix(1.0, mix(0.46, 1.0, branchShade), uCedarDapple * reachWeight);
    }

    float ndl = max(dot(n, lDir), 0.0);
    float ndv = max(dot(n, viewDir), 0.001);
    vec3 halfV = normalize(lDir + viewDir);
    float ndh = max(dot(n, halfV), 0.0);
    float hdv = max(dot(halfV, viewDir), 0.0);

    vec3 sunIrradiance = uSunColor * ndl * dappleSun;
    vec3 groundBounce = vec3(0.09, 0.095, 0.09);
    vec3 skyAmbient = mix(groundBounce, uSkyFill, clamp(n.y * 0.5 + 0.5, 0.0, 1.0));

    vec3 R = reflect(-viewDir, n);
    vec3 envCol = sampleEnvBand(R, lDir);

    vec3 litLinear = vec3(0.0);
    if (matId < 0.5) {
        // Ruby-Red / Gloss Paint with Rich Base, Crisp Clearcoat Bands & Subtle Grazing Rim
        vec3 baseDiff = albedo * (sunIrradiance + skyAmbient * 0.94);
        float rimPower = pow(1.0 - ndv, 3.6);
        float fresnelCoat = 0.05 + 0.48 * pow(1.0 - ndv, 4.4);
        float specD = ggxD(ndh, rough);
        vec3 sunCoatSpec = uSunColor * (specD * (0.045 + 0.88 * pow(1.0 - hdv, 5.0)) * ndl * dappleSun * 0.38);
        vec3 envCoat = envCol * (fresnelCoat * mix(0.96, 0.34, rough));
        vec3 sunRim = mix(uSkyFill, uSunColor * 0.45, 0.45) * (rimPower * 0.16 * (1.0 - rough * 0.5));
        litLinear = baseDiff * 0.95 + sunCoatSpec + envCoat + sunRim;
    } else if (matId >= 0.5 && matId < 1.5) {
        // Dark Tinted Automotive Glass (kept darker than sky reflection over recessed cabin)
        float glassFres = 0.04 + 0.96 * pow(1.0 - ndv, 4.5);
        float specGlass = ggxD(ndh, 0.06) * ndl * dappleSun * 0.35;
        litLinear = albedo * skyAmbient * 0.45 + envCol * clamp(glassFres + 0.14, 0.14, 0.94) + uSunColor * specGlass;
    } else if (matId >= 1.5 && matId < 2.5) {
        // Brushed Metal (wing brackets, exhausts, rims, W-beam rail: linear rough 0.30..0.48)
        vec3 f0 = mix(vec3(0.04), max(albedo, vec3(0.28)), 0.92);
        vec3 fres = f0 + (1.0 - f0) * pow(1.0 - ndv, 4.0);
        float specD = ggxD(ndh, rough);
        litLinear = albedo * skyAmbient * 0.25 + uSunColor * f0 * (specD * ndl * dappleSun * 0.42) + envCol * fres * 0.72;
    } else if (matId >= 5.5 && matId < 6.5) {
        // Steel-Blue Lake Water
        float waterFres = 0.02 + 0.98 * pow(1.0 - ndv, 4.6);
        float sunSparkle = pow(max(dot(R, lDir), 0.0), 96.0) * dappleSun;
        litLinear = albedo * (skyAmbient * 1.15 + sunIrradiance * 0.35) + envCol * waterFres + uSunColor * sunSparkle * 1.1;
    } else {
        // Matte Rubber / Carbon / Asphalt / Stone (linear roughness 0.72..0.90; lower only where wet!)
        vec3 diff = albedo * (sunIrradiance + skyAmbient * 0.82);
        float f0 = mix(0.030, 0.055, waterMask);
        float fres = f0 + (1.0 - f0) * pow(1.0 - ndv, 4.4);
        float specD = ggxD(ndh, rough);
        vec3 envRefl = (waterMask > 0.02) ? (envCol * fres * waterMask * 1.15) : (envCol * 0.014);
        litLinear = diff + uSunColor * (specD * fres * ndl * dappleSun * mix(0.16, 0.45, waterMask)) + envRefl;
    }

    // Dynamic Local Night Streetlamps, Workshop Bay, Wet Crimson Brake Reflections & Rival Headlights
    if (uNumLocalLights > 0 && uStudioMode < 0.5) {
        vec3 accumLocal = vec3(0.0);
        bool isFlatRoad = (abs(n.y) > 0.84 && matId >= 4.5 && matId < 5.5);
        for (int i = 0; i < 4; i++) {
            if (i >= uNumLocalLights) break;
            vec4 lp = uLocalPos[i];
            vec4 lc = uLocalCol[i];
            float rad = max(lp.w, 0.5);
            vec3 toL = lp.xyz - vWorldPos;
            float dist = length(toL);
            if (dist < rad) {
                float t = clamp(1.0 - dist / rad, 0.0, 1.0);
                float att = t * t * (3.0 - 2.0 * t);
                vec3 lVec = toL / max(dist, 0.001);
                float mode = lc.w;
                if (mode > 0.5 && mode < 1.5) {
                    if (isFlatRoad && (uWetRoad > 0.04 || waterMask > 0.1)) {
                        vec2 rP = mod(vWorldPos.xz, 32.0);
                        float ripple = 0.42 + 0.58 * smoothstep(0.15, 0.85, sin(rP.y * 0.92 + rP.x * 2.7 + 0.45 * sin(rP.y * 3.1)) * 0.5 + 0.5);
                        accumLocal += pow(lc.rgb, vec3(2.0)) * (att * att * 0.95 * ripple * max(uWetRoad, waterMask));
                    }
                } else {
                    float lDiff = max(dot(n, lVec) * 0.75 + 0.25, 0.08);
                    vec3 hLoc = normalize(lVec + viewDir);
                    float locSpec = pow(max(dot(n, hLoc), 0.0), mix(36.0, 8.0, rough)) * (1.0 - rough * 0.75);
                    accumLocal += pow(lc.rgb, vec3(1.8)) * att * (albedo * lDiff * 1.45 + locSpec * 0.75);
                }
            }
        }
        litLinear += accumLocal * mix(0.55, 1.0, uIsNight);
    }

    // Aerial Perspective Fog + Single ACES Filmic Tone Mapping + Single sRGB Encode (smooth full lake mist fade)
    vec3 linFog = uFogColor * uFogColor;
    float maxFog = (matId >= 5.5 && matId < 6.5) ? 0.995 : 0.91;
    float fog = clamp((vDepth - uFogStart) / max(1.0, uFogEnd - uFogStart), 0.0, maxFog);
    fog = fog * fog * (3.0 - 2.0 * fog);
    vec3 hdr = mix(litLinear, linFog, fog);
    vec3 mapped = (hdr * (2.51 * hdr + 0.03)) / (hdr * (2.43 * hdr + 0.59) + 0.14);
    vec3 srgbOut = sqrt(clamp(mapped, 0.0, 1.0));
    fragColor = vec4(srgbOut, vColor.a * uTint.a * uAlpha);
}"""

        private const val TEX_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uMvp;
out vec2 vUv;
out vec3 vWorldPos;
out float vDepth;
void main() {
    vec4 clip = uMvp * vec4(aPos, 1.0);
    gl_Position = clip;
    vUv = aUv;
    vWorldPos = aPos;
    vDepth = clip.w;
}"""

        private const val TEX_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
in vec3 vWorldPos;
in float vDepth;
uniform sampler2D uTex;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform vec3 uLightDir;
uniform vec3 uSunColor;
uniform vec3 uSkyFill;
uniform float uCedarDapple;
uniform float uAlpha;
out vec4 fragColor;
void main() {
    vec4 tex = texture(uTex, vUv);
    if (tex.a < 0.42) discard;
    vec3 albedo = pow(max(tex.rgb, vec3(0.001)), vec3(2.2));
    float facing = mix(0.45, 1.0, clamp(uLightDir.y * 0.9 + 0.35, 0.0, 1.0));
    vec3 litLin = albedo * (uSunColor * 0.54 * facing + uSkyFill * 0.72);
    vec3 linFog = pow(max(uFogColor, vec3(0.001)), vec3(2.2));
    float fog = clamp((vDepth - uFogStart) / max(1.0, uFogEnd - uFogStart), 0.0, 0.88);
    vec3 hdr = mix(litLin, linFog, fog);
    vec3 mapped = (hdr * (2.51 * hdr + 0.03)) / (hdr * (2.43 * hdr + 0.59) + 0.14);
    fragColor = vec4(pow(clamp(mapped, 0.0, 1.0), vec3(1.0 / 2.2)), uAlpha);
}"""

        private const val SKY_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
out vec2 vScreenPos;
out vec2 vUv;
void main() {
    gl_Position = vec4(aPos, 0.999, 1.0);
    vScreenPos = aPos;
    vUv = aUv;
}"""

        private const val SKY_FS = """#version 300 es
precision mediump float;
in vec2 vScreenPos;
in vec2 vUv;
uniform sampler2D uTex;
uniform float uPan;
uniform float uSpan;
uniform float uTopY;
uniform float uBottomY;
uniform vec3 uSkyTint;
uniform vec3 uSunDir;
uniform float uCamYaw;
uniform float uStudio;
uniform float uNight;
out vec4 fragColor;
void main() {
    if (uStudio > 0.5) {
        float g = mix(0.18, 0.34, clamp((vScreenPos.y + 1.0) * 0.5, 0.0, 1.0));
        fragColor = vec4(vec3(g), 1.0);
        return;
    }
    if (uNight > 0.5) {
        float upN = clamp((vScreenPos.y - uBottomY) / max(0.2, uTopY - uBottomY), 0.0, 1.0);
        vec3 nCol = mix(vec3(0.09, 0.13, 0.22), vec3(0.025, 0.04, 0.095), smoothstep(0.0, 0.9, upN));
        float sg = fract(sin(dot(floor(vec2(vUv.x * 160.0 - uCamYaw * 24.0, upN * 90.0)), vec2(12.9898, 78.233))) * 43758.5453);
        float star = step(0.9965, sg) * smoothstep(0.22, 0.65, upN);
        fragColor = vec4(nCol + vec3(0.75, 0.82, 0.95) * star * 0.55, 1.0);
        return;
    }
    // Atmospheric sunset sky (pre-squared linear constants — zero pow() per pixel!)
    float upFrac = clamp((vScreenPos.y - uBottomY) / max(0.25, uTopY - uBottomY), 0.0, 1.0);
    vec3 horizonLin = vec3(0.7056, 0.5184, 0.3844);
    vec3 midSkyLin = vec3(0.1764, 0.3136, 0.5476);
    vec3 zenithLin = vec3(0.0256, 0.1156, 0.4096);
    vec3 skyLin = mix(horizonLin, mix(midSkyLin, zenithLin, smoothstep(0.22, 0.92, upFrac)), smoothstep(0.0, 0.52, upFrac));

    // Blend a whisper of far-horizon sky texture tightly along bottom horizon band
    float texU = clamp(uPan + vUv.x * uSpan, 0.0, 1.0);
    vec3 hsRaw = texture(uTex, vec2(texU, mix(0.32, 0.48, upFrac))).rgb;
    vec3 horizonSample = hsRaw * hsRaw;
    float horBand = (1.0 - smoothstep(0.0, 0.24, upFrac));
    skyLin = mix(skyLin, horizonSample * 0.85, horBand * 0.16);

    // Dual-octave cumulus cloud wisps with warm sun-lit undersides
    float cx = vUv.x * 3.4 - uCamYaw * 0.42;
    float cy = upFrac * 2.5;
    float cl1 = sin(cx * 2.1 + cy * 1.4) * cos(cx * 3.7 - cy * 2.1) * 0.5 + 0.5;
    float cl2 = sin(cx * 5.2 - cy * 2.8) * cos(cx * 4.4 + cy * 3.2) * 0.5 + 0.5;
    float cl = smoothstep(0.32, 0.82, cl1 * 0.68 + cl2 * 0.32);
    float clBand = smoothstep(0.09, 0.28, upFrac) * (1.0 - smoothstep(0.56, 0.92, upFrac));
    vec3 cloudCol = mix(vec3(0.95, 0.90, 0.84), vec3(1.05, 0.80, 0.60), clamp(vScreenPos.x * 0.5 + 0.3, 0.0, 1.0) * (1.0 - upFrac));
    skyLin = mix(skyLin, cloudCol, cl * clBand * 0.36);

    float rightGlow = clamp(vScreenPos.x * 0.55 + 0.20, 0.0, 1.0) * (1.0 - smoothstep(0.0, 0.40, upFrac));
    skyLin += vec3(0.56, 0.34, 0.16) * (rightGlow * rightGlow * 0.46);

    vec3 stTint = max(uSkyTint, vec3(0.05));
    skyLin *= (stTint * stTint);
    vec3 mapped = (skyLin * (2.51 * skyLin + 0.03)) / (skyLin * (2.43 * skyLin + 0.59) + 0.14);
    fragColor = vec4(sqrt(clamp(mapped, 0.0, 1.0)), 1.0);
}"""
    }
}
