package com.duelarena.app.ember

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.duelarena.app.R
import com.duelarena.core.EmberCar
import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberRun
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
import kotlin.math.sqrt

/**
 * Immutable lightweight render frame snapshot copied once per step/frame to avoid locking the physics loop.
 */
data class EmberRenderCarPose(
    val index: Int,
    val s: Double,
    val x: Double,
    val v: Double,
    val yaw: Double,
    val roll: Double,
    val steer: Double,
    val brake: Boolean,
    val boost: Boolean,
    val surge: Double,
    val slide: Double,
    val wheelAngleRad: Float,
    val isGhost: Boolean = false,
)

data class EmberRenderFrame(
    val trackId: Int,
    val road: List<RoadNode>,
    val trackLen: Int,
    val timeSec: Double,
    val cars: List<EmberRenderCarPose>,
    val ghostCar: EmberRenderCarPose?,
    val isMenuPreview: Boolean,
    val isPortrait: Boolean,
    val farCamera: Boolean,
    val reducedMotion: Boolean,
    val lowDetail: Boolean,
)

data class EmberPerfSnapshot(
    val fps: Float = 60f,
    val p95FrameMs: Float = 16.6f,
    val adaptiveLowDetail: Boolean = false,
    val glError: String? = null,
)

/**
 * Native OpenGL ES 3.0 3D mountain arcade renderer for Ember Pass.
 * Features:
 * - True 3D depth-buffered trackbed, kerbs, steel guardrails, bridges, lake banks & mountain walls
 * - Cached GPU VBOs built once per course (zero per-frame Kotlin allocations during gameplay)
 * - Stylized procedural cedar/maple tree atlas & crisp racing banners with alpha-cutout depth testing
 * - True 3D two-door red GT mesh + 3 distinct AI liveries + translucent Time Trial ghost + spinning wheels
 * - Sunset horizon panorama mapped cleanly from `R.drawable.ember_horizon`
 */
class EmberGlRenderer(
    private val context: Context,
    private val onPerfSample: (EmberPerfSnapshot) -> Unit = {},
) : GLSurfaceView.Renderer {

    @Volatile
    var onBeforeFrameDraw: ((dtRawSec: Double) -> Unit)? = null

    private val frameRef = AtomicReference<EmberRenderFrame?>(null)
    private val desiredTrackId = AtomicInteger(-1)
    private var uploadedTrackId = -1

    private var viewportW = 1280
    private var viewportH = 720

    // Shaders & Programs
    private var worldProgram = 0
    private var texProgram = 0
    private var skyProgram = 0

    // World Program Locations
    private var wMvpLoc = 0
    private var wModelLoc = 0
    private var wFogColorLoc = 0
    private var wFogStartLoc = 0
    private var wFogEndLoc = 0
    private var wLightDirLoc = 0
    private var wAlphaLoc = 0
    private var wTintLoc = 0

    // Textured Billboard / Sign Program Locations
    private var tMvpLoc = 0
    private var tTexLoc = 0
    private var tFogColorLoc = 0
    private var tFogStartLoc = 0
    private var tFogEndLoc = 0
    private var tAlphaLoc = 0

    // Sky Panorama Program Locations
    private var sTexLoc = 0
    private var sPanLoc = 0
    private var sSpanLoc = 0
    private var sTopYLoc = 0
    private var sBottomYLoc = 0

    // Textures
    private var horizonTexId = 0
    private var horizonAspect = 1.85f
    private var atlasTexId = 0

    // Cached Track VBOs
    private var roadVboId = 0
    private var roadStartByNode = IntArray(0)
    private var roadCountByNode = IntArray(0)
    private var propVboId = 0
    private var propStartByNode = IntArray(0)
    private var propCountByNode = IntArray(0)
    private var trackNodeOffset = 80
    private var trackNodeCount = 0

    // Cached Car & Sky VBOs
    private val carBodyVboIds = IntArray(6)
    private val carBodyVertexCounts = IntArray(6)
    private var carGhostVboId = 0
    private var carGhostVertexCount = 0
    private var brakeLightVboId = 0
    private var brakeLightCount = 0
    private var tailIdleVboId = 0
    private var tailIdleCount = 0
    private var wheelVboId = 0
    private var wheelVertexCount = 0
    private var shadowVboId = 0
    private var shadowVertexCount = 0
    private var flameVboId = 0
    private var flameVertexCount = 0
    private var skyQuadVboId = 0

    // Reusable zero-GC matrices & buffers
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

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
        GLES30.glClearColor(0.16f, 0.20f, 0.24f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        worldProgram = buildProgram(WORLD_VS, WORLD_FS)
        texProgram = buildProgram(TEX_VS, TEX_FS)
        skyProgram = buildProgram(SKY_VS, SKY_FS)

        if (worldProgram == 0 || texProgram == 0 || skyProgram == 0) {
            onPerfSample(EmberPerfSnapshot(glError = "OpenGL ES 3 shader compile failed"))
            return
        }

        wMvpLoc = GLES30.glGetUniformLocation(worldProgram, "uMvp")
        wModelLoc = GLES30.glGetUniformLocation(worldProgram, "uModel")
        wFogColorLoc = GLES30.glGetUniformLocation(worldProgram, "uFogColor")
        wFogStartLoc = GLES30.glGetUniformLocation(worldProgram, "uFogStart")
        wFogEndLoc = GLES30.glGetUniformLocation(worldProgram, "uFogEnd")
        wLightDirLoc = GLES30.glGetUniformLocation(worldProgram, "uLightDir")
        wAlphaLoc = GLES30.glGetUniformLocation(worldProgram, "uAlpha")
        wTintLoc = GLES30.glGetUniformLocation(worldProgram, "uTint")

        tMvpLoc = GLES30.glGetUniformLocation(texProgram, "uMvp")
        tTexLoc = GLES30.glGetUniformLocation(texProgram, "uTex")
        tFogColorLoc = GLES30.glGetUniformLocation(texProgram, "uFogColor")
        tFogStartLoc = GLES30.glGetUniformLocation(texProgram, "uFogStart")
        tFogEndLoc = GLES30.glGetUniformLocation(texProgram, "uFogEnd")
        tAlphaLoc = GLES30.glGetUniformLocation(texProgram, "uAlpha")

        sTexLoc = GLES30.glGetUniformLocation(skyProgram, "uTex")
        sPanLoc = GLES30.glGetUniformLocation(skyProgram, "uPan")
        sSpanLoc = GLES30.glGetUniformLocation(skyProgram, "uSpan")
        sTopYLoc = GLES30.glGetUniformLocation(skyProgram, "uTopY")
        sBottomYLoc = GLES30.glGetUniformLocation(skyProgram, "uBottomY")

        horizonTexId = loadHorizonTexture()
        atlasTexId = buildPropAtlasTexture()
        buildStaticCarAndSkyBuffers()
        uploadedTrackId = -1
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
            if (ms > 33.5f) {
                slowFrameStreak++
                if (slowFrameStreak > 25) adaptiveLowDetail = true
            } else {
                slowFrameStreak = max(0, slowFrameStreak - 1)
            }
            if (nowNs - lastTelemetryEmitNs > 450_000_000L && frameTimeFilled > 10) {
                lastTelemetryEmitNs = nowNs
                emitPerfSnapshot()
            }
        }
        lastFrameNs = nowNs

        // Step physics cleanly inside GL thread sync hook so pose never stutters against vsync
        onBeforeFrameDraw?.invoke(dtRawSec)

        val frame = frameRef.get() ?: return
        if (worldProgram == 0) return

        if (uploadedTrackId != frame.trackId) {
            uploadTrackVbos(frame.trackId, frame.trackLen, frame.road)
            uploadedTrackId = frame.trackId
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val ratio = viewportW.toFloat() / viewportH.toFloat()
        val portrait = ratio < 1.02f
        val player = frame.cars.firstOrNull() ?: return
        val s = player.s
        val track = EmberEngine.tracks[frame.trackId]
        val ref = EmberEngine.at(frame.road, s)
        val low = frame.reducedMotion || frame.lowDetail || adaptiveLowDetail

        val far = frame.farCamera
        val deep = if (far) 10.8f else if (portrait) 8.95f else 8.15f
        val camYaw = ref.a * 0.72 + EmberEngine.heading(track, s + 21.0) * 0.28 + player.yaw * 0.1
        val sa = sin(camYaw)
        val ca = cos(camYaw)
        val side = player.x - (if (low) 0.0 else player.slide * 0.04)

        val eyeEngineX = ref.x + cos(ref.a) * side - sa * deep
        val eyeEngineZ = ref.z - sin(ref.a) * side - ca * deep
        val grade = (EmberEngine.height(track, s + 8.0) - EmberEngine.height(track, s - 12.0)) / 20.0
        val camH = (if (far) 3.22 else 2.15) * (if (portrait) 1.38 else 1.0)
        val eyeY = (ref.y + camH - grade * deep).toFloat()
        val eyeX = eyeEngineX.toFloat()
        val eyeZ = -eyeEngineZ.toFloat()

        // Slight menu offset mirrors `ember_menu.jpg` placing cars toward the right side in landscape
        val centerOffsetX = if (frame.isMenuPreview && !portrait) -1.9f else 0f
        val lookEngineX = eyeEngineX + sa * 28.0 + ca * centerOffsetX
        val lookEngineZ = eyeEngineZ + ca * 28.0 - sa * centerOffsetX
        val lookHeight = if (far) 1.65 else if (portrait) 0.68 else 1.25
        val lookY = (ref.y + lookHeight + grade * 22.0).toFloat()

        val fovBoost = if (low) 0f else (player.v.toFloat() * 0.09f + player.surge.toFloat() * 7.5f)
        val baseFov = if (portrait) 56f else 48f
        Matrix.perspectiveM(projMatrix, 0, (baseFov + fovBoost).coerceIn(44f, 68f), ratio, 0.35f, 380f)
        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, lookEngineX.toFloat(), lookY, (-lookEngineZ).toFloat(), 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // 1. Sunset Mountain Sky Panorama Backdrop (depth writes off)
        drawSkyBackdrop(grade.toFloat(), camYaw.toFloat(), portrait, frame.isMenuPreview)

        // 2. Road Ribbon, Cliff / Lake Banks & Steel Guardrails (cached static VBO slice)
        val fogEnd = if (low) 210f else 265f
        val fogStart = 64f

        GLES30.glUseProgram(worldProgram)
        Matrix.setIdentityM(modelMatrix, 0)
        GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, vpMatrix, 0)
        GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform3f(wFogColorLoc, 0.953f, 0.780f, 0.608f)
        GLES30.glUniform1f(wFogStartLoc, fogStart)
        GLES30.glUniform1f(wFogEndLoc, fogEnd)
        GLES30.glUniform3f(wLightDirLoc, -0.45f, 0.62f, 0.64f)
        GLES30.glUniform1f(wAlphaLoc, 1.0f)
        GLES30.glUniform4f(wTintLoc, 1f, 1f, 1f, 1f)

        val minSeg = (floor(s).toInt() - 16 + trackNodeOffset).coerceIn(0, trackNodeCount - 2)
        val maxSeg = (floor(s).toInt() + (if (low) 210 else 305) + trackNodeOffset).coerceIn(minSeg + 1, trackNodeCount - 2)

        if (roadVboId != 0 && minSeg < maxSeg) {
            val firstVertex = roadStartByNode[minSeg]
            val lastVertex = roadStartByNode[maxSeg] + roadCountByNode[maxSeg]
            val count = lastVertex - firstVertex
            if (count > 0) {
                bindWorldBuffer(roadVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, firstVertex, count)
            }
        }

        // 3. Textured Course Trees, Sponsor Banners, Corner Chevrons & Overhead Gantries
        if (propVboId != 0 && atlasTexId != 0 && minSeg < maxSeg) {
            val firstProp = propStartByNode[minSeg]
            val lastProp = propStartByNode[maxSeg] + propCountByNode[maxSeg]
            val count = lastProp - firstProp
            if (count > 0) {
                GLES30.glUseProgram(texProgram)
                GLES30.glUniformMatrix4fv(tMvpLoc, 1, false, vpMatrix, 0)
                GLES30.glUniform3f(tFogColorLoc, 0.953f, 0.780f, 0.608f)
                GLES30.glUniform1f(tFogStartLoc, fogStart)
                GLES30.glUniform1f(tFogEndLoc, fogEnd)
                GLES30.glUniform1f(tAlphaLoc, 1.0f)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, atlasTexId)
                GLES30.glUniform1i(tTexLoc, 0)
                bindTexBuffer(propVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, firstProp, count)
            }
        }

        // 4. Cars (3 AI Rivals + Player GT) & Non-Colliding Personal Ghost
        GLES30.glUseProgram(worldProgram)
        for (car in frame.cars) {
            if (car.s - s in -6.0..260.0) {
                drawCar3D(car, track, frame.road, low, frame.timeSec, alpha = 1.0f)
            }
        }
        val ghost = frame.ghostCar
        if (ghost != null && ghost.s - s in -6.0..260.0) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            drawCar3D(ghost, track, frame.road, low = true, timeSec = frame.timeSec, alpha = 0.42f)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }
    }

    private fun drawSkyBackdrop(grade: Float, camYaw: Float, portrait: Boolean, menu: Boolean) {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProgram)

        val horizonNdc = (grade * 1.45f - (if (portrait && menu) 0.36f else 0.02f)).coerceIn(-0.45f, 0.55f)
        val skyH = if (portrait) 1.48f else 1.35f
        val topNdc = max(1.02f, horizonNdc + skyH * 0.82f)
        val botNdc = horizonNdc - skyH * 0.24f

        val spanU = (viewportW.toFloat() / max(1f, viewportH * skyH * 0.52f * horizonAspect)).coerceIn(0.32f, 0.92f)
        val panU = ((0.5f - camYaw * 0.14f) - spanU * 0.5f).coerceIn(0f, max(0f, 1f - spanU))

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, horizonTexId)
        GLES30.glUniform1i(sTexLoc, 0)
        GLES30.glUniform1f(sPanLoc, panU)
        GLES30.glUniform1f(sSpanLoc, spanU)
        GLES30.glUniform1f(sTopYLoc, topNdc)
        GLES30.glUniform1f(sBottomYLoc, botNdc)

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
        track: com.duelarena.core.EmberTrack,
        road: List<RoadNode>,
        low: Boolean,
        timeSec: Double,
        alpha: Float,
    ) {
        val sample = EmberEngine.at(road, car.s)
        val slope = ((EmberEngine.height(track, car.s + 2.0) - EmberEngine.height(track, car.s - 2.0)) * 0.25).toFloat()
        val aTotal = (sample.a + car.yaw).toFloat()
        val wx = (sample.x + car.x * cos(sample.a)).toFloat()
        val wz = -(sample.z - car.x * sin(sample.a)).toFloat()
        val wy = sample.y.toFloat()

        // Suspension pitch: nose dips smoothly on braking, lifts cleanly under boost acceleration
        val pitchOffset = if (low) 0f else (if (car.brake) -0.028f else (car.surge.toFloat() * 0.022f))
        val pitchDeg = -atan2(slope + pitchOffset, 1f) * (180f / PI.toFloat())
        val yawDeg = -aTotal * (180f / PI.toFloat())
        val rollDeg = (car.roll.toFloat() * 22f).coerceIn(-6f, 6f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, wx, wy, wz)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, rollDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(wModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform1f(wAlphaLoc, alpha)

        // Contact shadow ellipse directly underneath chassis
        if (!car.isGhost && shadowVboId != 0) {
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            GLES30.glDepthMask(false)
            bindWorldBuffer(shadowVboId)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, shadowVertexCount)
            GLES30.glDepthMask(true)
            GLES30.glDisable(GLES30.GL_BLEND)
        }

        // Car body mesh
        val skinIdx = car.index.coerceIn(0, 5)
        val bodyVbo = if (car.isGhost) carGhostVboId else carBodyVboIds[skinIdx]
        val bodyCount = if (car.isGhost) carGhostVertexCount else carBodyVertexCounts[skinIdx]
        bindWorldBuffer(bodyVbo)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, bodyCount)

        // Brake / Taillights (glow bright gold-white on active braking)
        if (!car.isGhost) {
            if (car.brake) {
                bindWorldBuffer(brakeLightVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, brakeLightCount)
            } else {
                bindWorldBuffer(tailIdleVboId)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, tailIdleCount)
            }
        }

        // 4 Individual 3D Wheels spinning forward (-Z) & front wheels visibly steering
        val steerVisualDeg = (-car.steer.toFloat() * 19f).coerceIn(-22f, 22f)
        val spinDeg = -(car.wheelAngleRad * (180f / PI.toFloat()))
        val wheelOffsets = arrayOf(
            floatArrayOf(-0.98f, 0.365f, -1.39f, steerVisualDeg),
            floatArrayOf(0.98f, 0.365f, -1.39f, steerVisualDeg),
            floatArrayOf(-0.98f, 0.365f, 1.42f, 0f),
            floatArrayOf(0.98f, 0.365f, 1.42f, 0f),
        )
        val wheelMatrix = FloatArray(16)
        val wheelMvp = FloatArray(16)
        bindWorldBuffer(wheelVboId)
        for (wo in wheelOffsets) {
            Matrix.translateM(wheelMatrix, 0, modelMatrix, 0, wo[0], wo[1], wo[2])
            if (wo[3] != 0f) Matrix.rotateM(wheelMatrix, 0, wo[3], 0f, 1f, 0f)
            Matrix.rotateM(wheelMatrix, 0, spinDeg, 1f, 0f, 0f)
            Matrix.multiplyMM(wheelMvp, 0, vpMatrix, 0, wheelMatrix, 0)
            GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, wheelMvp, 0)
            GLES30.glUniformMatrix4fv(wModelLoc, 1, false, wheelMatrix, 0)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, wheelVertexCount)
        }

        // Twin Boost Jet Plumes extending aft (+Z)
        if (car.boost && !car.isGhost && flameVboId != 0) {
            val flicker = 0.85f + 0.35f * abs(sin(timeSec * 42.0)).toFloat()
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            GLES30.glDepthMask(false)
            for (d in floatArrayOf(-1f, 1f)) {
                for (i in 0..1) {
                    val exX = d * (0.54f + i * 0.172f)
                    Matrix.translateM(wheelMatrix, 0, modelMatrix, 0, exX, 0.19f, 2.31f)
                    Matrix.scaleM(wheelMatrix, 0, 1f, 1f, flicker)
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

    private fun uploadTrackVbos(trackId: Int, trackLen: Int, road: List<RoadNode>) {
        if (roadVboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(roadVboId), 0)
        if (propVboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(propVboId), 0)

        trackNodeOffset = 80
        trackNodeCount = road.size
        roadStartByNode = IntArray(trackNodeCount)
        roadCountByNode = IntArray(trackNodeCount)
        propStartByNode = IntArray(trackNodeCount)
        propCountByNode = IntArray(trackNodeCount)

        val roadVerts = WorldMeshBuilder(initialFloats = 450_000)
        val propVerts = TexMeshBuilder(initialFloats = 160_000)

        // Generate cached course ribbons step 2 meters along s = -80 .. trackLen + 520
        val maxS = min(trackLen + 520, trackNodeCount - trackNodeOffset - 3)
        var sVal = -80
        while (sVal <= maxS) {
            val idx0 = sVal + trackNodeOffset
            val idx1 = idx0 + 2
            if (idx1 >= road.size) break
            val q = road[idx0]
            val p = road[idx1]
            val even = ((sVal shr 1) and 1) == 0
            val sid = ((sVal % 12) + 12) % 12
            val bridge = sVal > 120 && (sVal / 180) % 5 == 2
            val lakeDir = when (trackId) {
                0 -> if (((sVal + 155) / 270) % 3 == 0) -1 else 1
                1 -> 0
                else -> if ((sVal / 160) % 2 != 0) 1 else -1
            }

            val vStartRoad = roadVerts.vertexCount
            val vStartProp = propVerts.vertexCount

            // Helper converting road-relative (side, height) at q / p into OpenGL world coords
            fun pQ(side: Float, h: Float) = floatArrayOf(
                (q.x + side * cos(q.a)).toFloat(),
                (q.y + h).toFloat(),
                -(q.z - side * sin(q.a)).toFloat(),
            )

            fun pP(side: Float, h: Float) = floatArrayOf(
                (p.x + side * cos(p.a)).toFloat(),
                (p.y + h).toFloat(),
                -(p.z - side * sin(p.a)).toFloat(),
            )

            fun strip(a: Float, b: Float, hA: Float, hB: Float, rgba: Int, yBump: Float = 0f) {
                roadVerts.quad(pQ(a, hA + yBump), pQ(b, hB + yBump), pP(b, hB + yBump), pP(a, hA + yBump), rgba)
            }

            // Road shoulders & mountain hills / bridge decks / sunset lake surface
            for (dir in intArrayOf(-1, 1)) {
                val df = dir.toFloat()
                if (!bridge && lakeDir != dir) {
                    val b0 = (2.8 + 1.2 * sin(sVal / 16.0) + 0.5 * cos(sVal / 11.0)).toFloat()
                    val b1 = (2.8 + 1.2 * sin((sVal + 2) / 16.0) + 0.5 * cos((sVal + 2) / 11.0)).toFloat()
                    val bankCol = if (even) 0xFF835838.toInt() else 0xFF7A5135.toInt()
                    roadVerts.quad(pQ(df * 6.7f, 0f), pQ(df * 14.5f, b0), pP(df * 14.5f, b1), pP(df * 6.7f, 0f), bankCol)
                    roadVerts.quad(pQ(df * 14.5f, b0), pQ(df * 28f, -2.5f), pP(df * 28f, -2.5f), pP(df * 14.5f, b1), 0xFF453931.toInt())
                } else if (bridge) {
                    roadVerts.quad(pQ(df * 6.6f, 0f), pQ(df * 8.1f, -0.7f), pP(df * 8.1f, -0.7f), pP(df * 6.6f, 0f), 0xFF5B5148.toInt())
                } else {
                    // Sunset shimmering lake right below low seawall
                    val waterCol = if (even) 0xFFC56C43.toInt() else 0xFFB85F3B.toInt()
                    roadVerts.quad(pQ(df * 6.65f, 0f), pQ(df * 8.2f, -1.6f), pP(df * 8.2f, -1.6f), pP(df * 6.65f, 0f), 0xFF695040.toInt())
                    roadVerts.quad(pQ(df * 8.2f, -1.6f), pQ(df * 46f, -1.6f), pP(df * 46f, -1.6f), pP(df * 8.2f, -1.6f), waterCol)
                }

                // Red & Cream Kerbs, White Edge Lines, Lane Markers
                strip(df * 5.60f, df * 5.98f, 0.012f, 0.012f, if (even) 0xFFD64324.toInt() else 0xFFF4DEB3.toInt())
                strip(df * 5.34f, df * 5.49f, 0.016f, 0.016f, 0xFFFFF1CD.toInt())
                if (sid < 5) {
                    strip(df * 2.74f, df * 2.83f, 0.014f, 0.014f, 0xFFF0DEC1.toInt())
                }

                // Continuous Metallic / Bridge Guardrail Ribbon
                val xR = df * 6.14f
                strip(xR, xR, 0.35f, 0.67f, 0xFF353842.toInt())
                val railCol = when {
                    bridge -> 0xFFB52C1C.toInt()
                    dir == 1 -> 0xFFC0B39D.toInt()
                    else -> 0xFFA59C8E.toInt()
                }
                strip(xR, xR, 0.48f, 0.74f, railCol)
                strip(xR, xR, 0.73f, 0.81f, 0xFFFFE4AC.toInt())

                // Guardrail Posts
                if (sVal % 4 == 0) {
                    val c = pQ(df * 6.24f, 0f)
                    addBox(roadVerts, c[0] - 0.08f, c[0] + 0.08f, c[1] - 0.1f, c[1] + 0.88f, c[2] - 0.08f, c[2] + 0.08f, 0xFF343741.toInt())
                    addBox(roadVerts, c[0] - 0.07f, c[0] + 0.07f, c[1] + 0.88f, c[1] + 0.99f, c[2] - 0.07f, c[2] + 0.07f, 0xFFFFBD4E.toInt())
                }

                // Course Roadside Trees & Banners & Sharp Bend Chevrons (Textured Alpha Cutout VBO)
                val treeSide = !bridge && lakeDir != dir
                if (sVal < trackLen + 120) {
                    if (treeSide && sVal % 4 == 0) {
                        val u = detHash(sVal * 151 + dir * 77)
                        val v = detHash(1837 * sVal + dir * 22)
                        val kind = ((u * 8f).toInt() % (if (trackId == 1 && v > 0.35f) 2 else 4)) // 0..1 pine, 2..3 maple
                        val offSide = df * (8.9f + u * 4.2f)
                        val bankH = ((1.96f + u * 4.1f) / 6.3f * (2.8 + 1.2 * sin(sVal / 16.0) + 0.5 * cos(sVal / 11.0))).toFloat() - 0.3f
                        val ht = 4.2f + v * 7.8f
                        val basePt = pQ(offSide, bankH)
                        addOrientedQuad(
                            propVerts,
                            cx = basePt[0], cy = basePt[1], cz = basePt[2],
                            yaw = q.a.toFloat(),
                            halfWidth = ht * 0.36f, height = ht,
                            atlasCol = kind, atlasRow = 0,
                        )
                    }

                    // Corner Chevrons & Red/Cream Bollards every 12m
                    if (sVal % 12 == 0 && sVal >= 0 && sVal <= trackLen) {
                        val bPos = pQ(df * 6.31f, 0f)
                        addBox(roadVerts, bPos[0] - 0.05f, bPos[0] + 0.05f, bPos[1], bPos[1] + 0.72f, bPos[2] - 0.05f, bPos[2] + 0.05f, 0xFFFFF1D4.toInt())
                        addBox(roadVerts, bPos[0] - 0.07f, bPos[0] + 0.07f, bPos[1] + 0.72f, bPos[1] + 1.00f, bPos[2] - 0.07f, bPos[2] + 0.07f, 0xFFED421F.toInt())

                        if (abs(q.k) > 0.004 && sign(q.k).toInt() == -dir) {
                            val signPt = pQ(df * 6.35f, 1.32f)
                            val turnRight = q.k > 0
                            addOrientedQuad(
                                propVerts,
                                cx = signPt[0], cy = signPt[1], cz = signPt[2],
                                yaw = q.a.toFloat(),
                                halfWidth = 0.56f, height = 1.12f,
                                atlasCol = if (turnRight) 0 else 1, atlasRow = 1,
                            )
                        }
                    }

                    // Tall Vertical Track Flags (`DUELARENA`, `EMBER / GT`, `RAVEN MOTOR`)
                    if (sVal > 8 && ((sVal + dir * 8) % 68 in 0..1)) {
                        val fPos = pQ(df * 6.95f, 0f)
                        addBox(roadVerts, fPos[0] - 0.04f, fPos[0] + 0.04f, fPos[1], fPos[1] + 4.7f, fPos[2] - 0.04f, fPos[2] + 0.04f, 0xFF141E25.toInt())
                        val bannerCol = 2 + (abs(sVal / 68 + (if (dir > 0) 1 else 2)) % 2)
                        addOrientedQuad(
                            propVerts,
                            cx = fPos[0], cy = fPos[1] + 1.9f, cz = fPos[2],
                            yaw = q.a.toFloat(),
                            halfWidth = 0.42f, height = 2.7f,
                            atlasCol = bannerCol, atlasRow = 1,
                        )
                    }
                }
            }

            // Main Dark Asphalt Base & Tyre Grooves & Double Yellow Centerlines
            val asphaltCol = if (even) 0xFF34363C.toInt() else 0xFF303238.toInt()
            strip(-5.95f, 5.95f, 0.004f, 0.004f, asphaltCol)
            strip(-6.80f, -5.95f, -0.02f, 0f, 0xFF5A4E43.toInt())
            strip(5.95f, 6.80f, 0f, -0.02f, 0xFF5A4E43.toInt())
            for (lane in floatArrayOf(-3.6f, -1.55f, 1.55f, 3.6f)) {
                strip(lane - 0.24f, lane + 0.24f, 0.009f, 0.009f, 0xFF282A31.toInt())
            }
            strip(-0.17f, -0.045f, 0.015f, 0.015f, 0xFFFFBA4B.toInt())
            strip(0.045f, 0.17f, 0.015f, 0.015f, 0xFFFFBA4B.toInt())

            // Start & Finish Checkered Line
            if (sVal == 0 || sVal == trackLen) {
                for (a in -11..10) {
                    val x0 = a * 0.48f
                    strip(x0, x0 + 0.48f, 0.022f, 0.022f, if ((a and 1) == 0) 0xFFFFF1D4.toInt() else 0xFF141E25.toInt())
                }
            }

            // Overhead Start / Sector / Finish Archway
            if (sVal >= 0 && sVal <= trackLen && (sVal % 540 == 0 || sVal == trackLen)) {
                val archCol = 0xFF141E25.toInt()
                val trimCol = 0xFFED421F.toInt()
                val lPost = pQ(-6.45f, 0f)
                val rPost = pQ(6.45f, 0f)
                addBox(roadVerts, lPost[0] - 0.22f, lPost[0] + 0.22f, lPost[1], lPost[1] + 6.4f, lPost[2] - 0.22f, lPost[2] + 0.22f, archCol)
                addBox(roadVerts, rPost[0] - 0.22f, rPost[0] + 0.22f, rPost[1], rPost[1] + 6.4f, rPost[2] - 0.22f, rPost[2] + 0.22f, archCol)
                roadVerts.quad(pQ(-6.6f, 5.15f), pQ(6.6f, 5.15f), pQ(6.6f, 6.42f), pQ(-6.6f, 6.42f), archCol)
                roadVerts.quad(pQ(-6.6f, 6.26f), pQ(6.6f, 6.26f), pQ(6.6f, 6.45f), pQ(-6.6f, 6.45f), trimCol)
            }

            roadStartByNode[idx0] = vStartRoad
            roadCountByNode[idx0] = roadVerts.vertexCount - vStartRoad
            propStartByNode[idx0] = vStartProp
            propCountByNode[idx0] = propVerts.vertexCount - vStartProp

            // Mirror range onto idx0+1 so odd start indices cover full chunk safely
            roadStartByNode[idx0 + 1] = roadStartByNode[idx0]
            roadCountByNode[idx0 + 1] = roadCountByNode[idx0]
            propStartByNode[idx0 + 1] = propStartByNode[idx0]
            propCountByNode[idx0 + 1] = propCountByNode[idx0]

            sVal += 2
        }

        val bufIds = IntArray(2)
        GLES30.glGenBuffers(2, bufIds, 0)
        roadVboId = bufIds[0]
        propVboId = bufIds[1]
        uploadFloatBuffer(roadVboId, roadVerts.toFloatBuffer())
        uploadFloatBuffer(propVboId, propVerts.toFloatBuffer())
    }

    private fun buildStaticCarAndSkyBuffers() {
        val skins = arrayOf(
            intArrayOf(0xFFF33E1E.toInt(), 0xFFFF7650.toInt(), 0xFFA7150B.toInt(), 0xFF690F15.toInt(), 0xFFFFAB67.toInt()),
            intArrayOf(0xFFFAF0D8.toInt(), 0xFFFFFCDF.toInt(), 0xFFA8A795.toInt(), 0xFF646A67.toInt(), 0xFFFFFFFF.toInt()),
            intArrayOf(0xFF117078.toInt(), 0xFF57B0AB.toInt(), 0xFF175059.toInt(), 0xFF11303B.toInt(), 0xFFA4D7C6.toInt()),
            intArrayOf(0xFFEAA02B.toInt(), 0xFFFFCD63.toInt(), 0xFFA4521B.toInt(), 0xFF782807.toInt(), 0xFFFFF1A6.toInt()),
            intArrayOf(0xFF3A4958.toInt(), 0xFF687B8E.toInt(), 0xFF212B36.toInt(), 0xFF141B23.toInt(), 0xFFC8D5E0.toInt()),
            intArrayOf(0xFFC95B24.toInt(), 0xFFF38B4D.toInt(), 0xFF8C3311.toInt(), 0xFF571C08.toInt(), 0xFFFFCBA4.toInt()),
        )

        val vboList = IntArray(6)
        GLES30.glGenBuffers(6, vboList, 0)
        for (i in 0..5) {
            carBodyVboIds[i] = vboList[i]
            val mb = buildCarBodyMesh(skins[i], isGhost = false)
            carBodyVertexCounts[i] = mb.vertexCount
            uploadFloatBuffer(carBodyVboIds[i], mb.toFloatBuffer())
        }

        val extraIds = IntArray(7)
        GLES30.glGenBuffers(7, extraIds, 0)

        // Ghost mesh (cyan-cream translucent silhouette)
        carGhostVboId = extraIds[0]
        val ghostMesh = buildCarBodyMesh(
            intArrayOf(0xFFA8D8EA.toInt(), 0xFFEAF7FA.toInt(), 0xFF619BB3.toInt(), 0xFF3E6C80.toInt(), 0xFFFFFFFF.toInt()),
            isGhost = true,
        )
        carGhostVertexCount = ghostMesh.vertexCount
        uploadFloatBuffer(carGhostVboId, ghostMesh.toFloatBuffer())

        // Taillights idle vs braking
        tailIdleVboId = extraIds[1]
        val idleMesh = buildTaillightsMesh(braking = false)
        tailIdleCount = idleMesh.vertexCount
        uploadFloatBuffer(tailIdleVboId, idleMesh.toFloatBuffer())

        brakeLightVboId = extraIds[2]
        val brakeMesh = buildTaillightsMesh(braking = true)
        brakeLightCount = brakeMesh.vertexCount
        uploadFloatBuffer(brakeLightVboId, brakeMesh.toFloatBuffer())

        // 3D Wheel & Alloy Spoke Mesh
        wheelVboId = extraIds[3]
        val wheelMesh = buildWheelMesh()
        wheelVertexCount = wheelMesh.vertexCount
        uploadFloatBuffer(wheelVboId, wheelMesh.toFloatBuffer())

        // Ground Contact Shadow Quad
        shadowVboId = extraIds[4]
        val shadowMesh = WorldMeshBuilder(initialFloats = 128, negateZ = true)
        shadowMesh.quad(
            floatArrayOf(-1.14f, 0.03f, -2.26f),
            floatArrayOf(1.18f, 0.03f, -2.26f),
            floatArrayOf(1.22f, 0.03f, 2.15f),
            floatArrayOf(-1.12f, 0.03f, 2.15f),
            0xB00F0D18.toInt(),
        )
        shadowVertexCount = shadowMesh.vertexCount
        uploadFloatBuffer(shadowVboId, shadowMesh.toFloatBuffer())

        // Twin Boost Flame Cone Mesh
        flameVboId = extraIds[5]
        val flameMesh = WorldMeshBuilder(initialFloats = 256, negateZ = true)
        flameMesh.quad(floatArrayOf(-0.08f, 0.03f, 0f), floatArrayOf(0.08f, 0.03f, 0f), floatArrayOf(0.01f, 0f, -1.65f), floatArrayOf(-0.01f, 0f, -1.65f), 0xCCFF7528.toInt())
        flameMesh.quad(floatArrayOf(-0.045f, 0.01f, 0f), floatArrayOf(0.045f, 0.01f, 0f), floatArrayOf(0.005f, 0f, -0.92f), floatArrayOf(-0.005f, 0f, -0.92f), 0xFFFFF8C1.toInt())
        flameVertexCount = flameMesh.vertexCount
        uploadFloatBuffer(flameVboId, flameMesh.toFloatBuffer())

        // Sky Fullscreen Triangle Pair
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
    }

    private fun buildCarBodyMesh(skin: IntArray, isGhost: Boolean): WorldMeshBuilder {
        val (coat, hi, lo, shade, edge) = skin
        val glass = if (isGhost) coat else 0xFF122431.toInt()
        val carbon = if (isGhost) shade else 0xFF11171E.toInt()
        val creamPlate = if (isGhost) edge else 0xFFFFF1D4.toInt()
        val m = WorldMeshBuilder(initialFloats = 4800, negateZ = true)

        fun symQuad(col: Int, a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray) {
            m.quad(a, b, c, d, col)
            m.quad(
                floatArrayOf(-b[0], b[1], b[2]),
                floatArrayOf(-a[0], a[1], a[2]),
                floatArrayOf(-d[0], d[1], d[2]),
                floatArrayOf(-c[0], c[1], c[2]),
                col,
            )
        }

        // Front hood, nose splitter, lower flanks & upper fenders
        m.quad(floatArrayOf(-0.96f, 0.72f, 0.60f), floatArrayOf(0.96f, 0.72f, 0.60f), floatArrayOf(0.88f, 0.56f, 2.08f), floatArrayOf(-0.88f, 0.56f, 2.08f), hi)
        m.quad(floatArrayOf(-0.92f, 0.17f, 2.12f), floatArrayOf(0.92f, 0.17f, 2.12f), floatArrayOf(0.88f, 0.56f, 2.08f), floatArrayOf(-0.88f, 0.56f, 2.08f), lo)
        // Roof, windshield, cabin sides & louvered fastback rear glass
        m.quad(floatArrayOf(-0.63f, 1.30f, -0.36f), floatArrayOf(0.63f, 1.30f, -0.36f), floatArrayOf(0.62f, 1.305f, 0.57f), floatArrayOf(-0.62f, 1.305f, 0.57f), coat)
        m.quad(floatArrayOf(-0.62f, 1.29f, 0.57f), floatArrayOf(0.62f, 1.29f, 0.57f), floatArrayOf(0.75f, 0.80f, 1.48f), floatArrayOf(-0.75f, 0.80f, 1.48f), glass)
        m.quad(floatArrayOf(-0.75f, 0.85f, -1.57f), floatArrayOf(0.75f, 0.85f, -1.57f), floatArrayOf(0.61f, 1.26f, -0.38f), floatArrayOf(-0.61f, 1.26f, -0.38f), glass)
        // Windshield sheen reflection stripe
        m.quad(floatArrayOf(-0.58f, 1.24f, -0.43f), floatArrayOf(0.58f, 1.24f, -0.43f), floatArrayOf(0.63f, 1.12f, -0.74f), floatArrayOf(-0.62f, 1.05f, -0.94f), 0xFF385566.toInt())

        // Sides & C-pillars & wing mirrors
        symQuad(
            shade,
            floatArrayOf(0.99f, 0.19f, -2.15f),
            floatArrayOf(1.02f, 0.56f, -2.14f),
            floatArrayOf(0.96f, 0.65f, 1.81f),
            floatArrayOf(0.93f, 0.16f, 2.12f),
        )
        symQuad(
            hi,
            floatArrayOf(0.94f, 0.75f, -2.06f),
            floatArrayOf(1.04f, 0.56f, -1.96f),
            floatArrayOf(1.00f, 0.61f, 1.42f),
            floatArrayOf(0.79f, 0.84f, 0.64f),
        )
        symQuad(
            glass,
            floatArrayOf(0.80f, 0.82f, -1.20f),
            floatArrayOf(0.63f, 1.27f, -0.28f),
            floatArrayOf(0.65f, 1.21f, 0.67f),
            floatArrayOf(0.86f, 0.79f, 1.33f),
        )
        symQuad(
            hi,
            floatArrayOf(0.60f, 1.27f, -0.38f),
            floatArrayOf(0.66f, 1.28f, -0.38f),
            floatArrayOf(0.90f, 0.82f, -1.62f),
            floatArrayOf(0.75f, 0.835f, -1.62f),
        )
        // Side Mirrors
        symQuad(
            coat,
            floatArrayOf(0.95f, 0.91f, 0.37f),
            floatArrayOf(1.18f, 0.91f, 0.34f),
            floatArrayOf(1.16f, 0.98f, 0.49f),
            floatArrayOf(1.00f, 0.98f, 0.50f),
        )

        // Rear deck & muscular rear fascia
        m.quad(floatArrayOf(-0.95f, 0.85f, -2.10f), floatArrayOf(0.95f, 0.85f, -2.10f), floatArrayOf(0.91f, 0.86f, -1.57f), floatArrayOf(-0.91f, 0.86f, -1.57f), hi)
        m.quad(floatArrayOf(-1.02f, 0.19f, -2.18f), floatArrayOf(1.02f, 0.19f, -2.18f), floatArrayOf(0.97f, 0.865f, -2.13f), floatArrayOf(-0.97f, 0.865f, -2.13f), coat)
        m.quad(floatArrayOf(-0.94f, 0.836f, -2.145f), floatArrayOf(0.94f, 0.836f, -2.145f), floatArrayOf(0.94f, 0.865f, -2.145f), floatArrayOf(-0.94f, 0.865f, -2.145f), edge)
        // Recessed rear lamp carbon panel & diffuser & license plate
        m.quad(floatArrayOf(-0.97f, 0.474f, -2.20f), floatArrayOf(0.97f, 0.474f, -2.20f), floatArrayOf(0.97f, 0.781f, -2.20f), floatArrayOf(-0.97f, 0.781f, -2.20f), carbon)
        m.quad(floatArrayOf(-1.05f, 0.115f, -2.28f), floatArrayOf(1.05f, 0.115f, -2.28f), floatArrayOf(1.03f, 0.25f, -2.24f), floatArrayOf(-1.03f, 0.25f, -2.24f), carbon)
        m.quad(floatArrayOf(-0.29f, 0.25f, -2.26f), floatArrayOf(0.29f, 0.25f, -2.26f), floatArrayOf(0.29f, 0.43f, -2.26f), floatArrayOf(-0.29f, 0.43f, -2.26f), creamPlate)
        for (r in floatArrayOf(-0.42f, -0.27f, -0.12f, 0.12f, 0.27f, 0.42f)) {
            m.quad(floatArrayOf(r - 0.016f, 0.115f, -2.282f), floatArrayOf(r + 0.016f, 0.115f, -2.282f), floatArrayOf(r + 0.016f, 0.22f, -2.282f), floatArrayOf(r - 0.016f, 0.22f, -2.282f), 0xFF353846.toInt())
        }

        // Tall Rear GT Spoiler Wing & Endplates & Pylons
        m.quad(floatArrayOf(-1.06f, 1.072f, -1.988f), floatArrayOf(1.06f, 1.072f, -1.988f), floatArrayOf(1.02f, 1.086f, -1.67f), floatArrayOf(-1.02f, 1.086f, -1.67f), carbon)
        m.quad(floatArrayOf(-1.04f, 1.03f, -1.99f), floatArrayOf(1.04f, 1.03f, -1.99f), floatArrayOf(1.04f, 1.09f, -1.98f), floatArrayOf(-1.04f, 1.09f, -1.98f), hi)
        symQuad(
            carbon,
            floatArrayOf(1.04f, 1.00f, -2.02f),
            floatArrayOf(1.08f, 1.00f, -2.02f),
            floatArrayOf(1.08f, 1.14f, -1.63f),
            floatArrayOf(1.03f, 1.14f, -1.63f),
        )
        symQuad(
            carbon,
            floatArrayOf(0.65f, 0.86f, -1.94f),
            floatArrayOf(0.52f, 0.86f, -1.94f),
            floatArrayOf(0.60f, 1.08f, -1.80f),
            floatArrayOf(0.686f, 1.08f, -1.80f),
        )

        // Exhaust chrome outer rings
        if (!isGhost) {
            for (d in floatArrayOf(-1f, 1f)) {
                for (i in 0..1) {
                    val cx = d * (0.54f + i * 0.172f)
                    addDisc(m, cx, 0.185f, -2.302f, 0.082f, 0xFF999994.toInt(), 12)
                    addDisc(m, cx, 0.185f, -2.306f, 0.060f, 0xFF100E14.toInt(), 12)
                }
            }
        }
        return m
    }

    private fun buildTaillightsMesh(braking: Boolean): WorldMeshBuilder {
        val m = WorldMeshBuilder(initialFloats = 1024, negateZ = true)
        val mainCol = if (braking) 0xFFFFFAAC.toInt() else 0xFFFF3017.toInt()
        val browCol = if (braking) 0xFFFFF6D4.toInt() else 0xFFFFBE75.toInt()
        for (d in floatArrayOf(-1f, 1f)) {
            for (l in 0..2) {
                val x = 0.449f + l * 0.169f
                m.quad(
                    floatArrayOf(d * (x - 0.053f), 0.599f, -2.214f),
                    floatArrayOf(d * (x + 0.077f), 0.599f, -2.214f),
                    floatArrayOf(d * (x + 0.104f), 0.721f, -2.214f),
                    floatArrayOf(d * (x - 0.025f), 0.721f, -2.214f),
                    mainCol,
                )
                m.quad(
                    floatArrayOf(d * (x - 0.023f), 0.690f, -2.216f),
                    floatArrayOf(d * (x + 0.099f), 0.690f, -2.216f),
                    floatArrayOf(d * (x + 0.106f), 0.715f, -2.216f),
                    floatArrayOf(d * (x - 0.022f), 0.715f, -2.216f),
                    browCol,
                )
            }
        }
        if (braking) {
            m.quad(
                floatArrayOf(-0.258f, 0.857f, -1.555f),
                floatArrayOf(0.258f, 0.857f, -1.555f),
                floatArrayOf(0.258f, 0.884f, -1.555f),
                floatArrayOf(-0.258f, 0.884f, -1.555f),
                0xFFFF361C.toInt(),
            )
        }
        return m
    }

    private fun buildWheelMesh(): WorldMeshBuilder {
        val m = WorldMeshBuilder(initialFloats = 1600)
        val segs = 16
        val rOuter = 0.365f
        val rRim = 0.25f
        val halfW = 0.14f
        val rubber = 0xFF0E121A.toInt()
        val metal = 0xFF838896.toInt()
        val darkRim = 0xFF1A1E26.toInt()

        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            val y0 = sin(a0) * rOuter
            val z0 = cos(a0) * rOuter
            val y1 = sin(a1) * rOuter
            val z1 = cos(a1) * rOuter

            // Tread band
            m.quad(
                floatArrayOf(-halfW, y0, z0),
                floatArrayOf(halfW, y0, z0),
                floatArrayOf(halfW, y1, z1),
                floatArrayOf(-halfW, y1, z1),
                rubber,
            )
            // Outer & inner sidewalls + rim disc + spokes
            for (sx in floatArrayOf(-halfW, halfW)) {
                m.tri(floatArrayOf(sx, 0f, 0f), floatArrayOf(sx, y0, z0), floatArrayOf(sx, y1, z1), rubber)
                val ry0 = sin(a0) * rRim
                val rz0 = cos(a0) * rRim
                val ry1 = sin(a1) * rRim
                val rz1 = cos(a1) * rRim
                val rimCol = if (i % 2 == 0) metal else darkRim
                m.tri(floatArrayOf(sx + (if (sx > 0) 0.005f else -0.005f), 0f, 0f), floatArrayOf(sx + (if (sx > 0) 0.005f else -0.005f), ry0, rz0), floatArrayOf(sx + (if (sx > 0) 0.005f else -0.005f), ry1, rz1), rimCol)
            }
        }
        return m
    }

    private fun loadHorizonTexture(): Int {
        val opts = BitmapFactory.Options().apply { inScaled = false }
        val bmp = BitmapFactory.decodeResource(context.resources, R.drawable.ember_horizon, opts)
            ?: Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.parseColor("#D89B6B")) }
        horizonAspect = bmp.width.toFloat() / max(1, bmp.height).toFloat()
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        bmp.recycle()
        return ids[0]
    }

    /** Builds a 4x2 atlas (1024x512): row 0 = 4 trees (2 cedars, 2 autumn maples); row 1 = chevrons R/L + 2 vertical banners. */
    private fun buildPropAtlasTexture(): Int {
        val cell = 256
        val bmp = Bitmap.createBitmap(cell * 4, cell * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Row 0: 4 stylized foliage silhouettes (0,1 pines; 2,3 autumn maples)
        for (idx in 0..3) {
            val ox = idx * cell.toFloat()
            if (idx < 2) {
                p.color = Color.parseColor("#202334")
                c.drawRect(ox + 120f, 30f, ox + 136f, 256f, p)
                val pal = if (idx == 1) intArrayOf(0xFF111F2C.toInt(), 0xFF1F3640.toInt(), 0xFF324949.toInt()) else intArrayOf(0xFF122531.toInt(), 0xFF223A42.toInt(), 0xFF34504F.toInt())
                for (tier in 0..6) {
                    val topY = 20f + tier * 24f
                    val botY = topY + 52f
                    val halfW = 24f + tier * 12f
                    val path = Path().apply {
                        moveTo(ox + 128f, topY)
                        lineTo(ox + 128f + halfW, botY)
                        lineTo(ox + 128f - halfW, botY)
                        close()
                    }
                    p.color = pal[tier % 3]
                    c.drawPath(path, p)
                }
            } else {
                p.color = Color.parseColor("#281F25")
                c.drawRect(ox + 118f, 110f, ox + 138f, 256f, p)
                val layers = if (idx == 2) intArrayOf(0xFF9E311E.toInt(), 0xFFD24C19.toInt(), 0xFFFF8523.toInt(), 0xFFFFC04A.toInt())
                else intArrayOf(0xFF7E2522.toInt(), 0xFFBA351A.toInt(), 0xFFE44C1E.toInt(), 0xFFFF8932.toInt())
                for (blob in 0..17) {
                    val ang = blob * 2.398
                    val rad = 18f + (blob % 5) * 15f
                    val bx = ox + 128f + (sin(ang) * rad).toFloat()
                    val by = 108f + (cos(ang) * rad * 0.85).toFloat()
                    p.color = layers[blob % layers.size]
                    c.drawCircle(bx, by, 28f + (blob % 3) * 10f, p)
                }
            }
        }

        // Row 1 Col 0 & 1: Corner Chevron Warning Signs
        for (col in 0..1) {
            val ox = col * cell.toFloat()
            val oy = cell.toFloat()
            p.color = Color.parseColor("#141E25")
            c.drawRect(ox + 48f, oy + 48f, ox + 208f, oy + 208f, p)
            p.color = Color.parseColor("#FFBF33")
            c.drawRect(ox + 58f, oy + 58f, ox + 198f, oy + 198f, p)
            p.color = Color.parseColor("#141E25")
            val dir = if (col == 0) 1f else -1f
            val cx = ox + 128f
            val cy = oy + 128f
            val chevron = Path().apply {
                moveTo(cx - dir * 32f, cy - 44f)
                lineTo(cx - dir * 4f, cy - 44f)
                lineTo(cx + dir * 34f, cy)
                lineTo(cx - dir * 4f, cy + 44f)
                lineTo(cx - dir * 32f, cy + 44f)
                lineTo(cx + dir * 6f, cy)
                close()
            }
            c.drawPath(chevron, p)
        }

        // Row 1 Col 2 & 3: Vertical Track Banners (`EMBER / GT`, `RAVEN MOTOR`)
        val labels = arrayOf("EMBER  /  GT", "RAVEN MOTOR")
        val bgs = intArrayOf(Color.parseColor("#FFF1D4"), Color.parseColor("#141E25"))
        val fgs = intArrayOf(Color.parseColor("#141E25"), Color.parseColor("#FFF1D4"))
        for (i in 0..1) {
            val ox = (2 + i) * cell.toFloat()
            val oy = cell.toFloat()
            p.color = bgs[i]
            c.drawRect(ox + 76f, oy + 8f, ox + 180f, oy + 248f, p)
            p.color = fgs[i]
            p.textSize = 26f
            p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.CENTER
            c.save()
            c.translate(ox + 128f, oy + 128f)
            c.rotate(-90f)
            c.drawText(labels[i], 0f, 9f, p)
            c.restore()
        }

        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        bmp.recycle()
        return ids[0]
    }

    private fun addOrientedQuad(
        mb: TexMeshBuilder,
        cx: Float,
        cy: Float,
        cz: Float,
        yaw: Float,
        halfWidth: Float,
        height: Float,
        atlasCol: Int,
        atlasRow: Int,
    ) {
        val rx = cos(yaw) * halfWidth
        val rz = sin(yaw) * halfWidth
        val u0 = atlasCol * 0.25f + 0.005f
        val u1 = (atlasCol + 1) * 0.25f - 0.005f
        val v0 = atlasRow * 0.50f + 0.005f
        val v1 = (atlasRow + 1) * 0.50f - 0.005f
        mb.quad(
            cx - rx, cy + height, cz - rz, u0, v0,
            cx + rx, cy + height, cz + rz, u1, v0,
            cx + rx, cy, cz + rz, u1, v1,
            cx - rx, cy, cz - rz, u0, v1,
        )
    }

    private fun addBox(m: WorldMeshBuilder, x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float, rgba: Int) {
        m.quad(floatArrayOf(x0, y0, z1), floatArrayOf(x1, y0, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x0, y1, z1), rgba)
        m.quad(floatArrayOf(x1, y0, z0), floatArrayOf(x0, y0, z0), floatArrayOf(x0, y1, z0), floatArrayOf(x1, y1, z0), rgba)
        m.quad(floatArrayOf(x0, y0, z0), floatArrayOf(x0, y0, z1), floatArrayOf(x0, y1, z1), floatArrayOf(x0, y1, z0), rgba)
        m.quad(floatArrayOf(x1, y0, z1), floatArrayOf(x1, y0, z0), floatArrayOf(x1, y1, z0), floatArrayOf(x1, y1, z1), rgba)
        m.quad(floatArrayOf(x0, y1, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x1, y1, z0), floatArrayOf(x0, y1, z0), rgba)
    }

    private fun addDisc(m: WorldMeshBuilder, cx: Float, cy: Float, cz: Float, r: Float, rgba: Int, segs: Int) {
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            m.tri(
                floatArrayOf(cx, cy, cz),
                floatArrayOf(cx + cos(a0) * r, cy + sin(a0) * r * 0.85f, cz),
                floatArrayOf(cx + cos(a1) * r, cy + sin(a1) * r * 0.85f, cz),
                rgba,
            )
        }
    }

    private fun bindWorldBuffer(vboId: Int) {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 40, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 40, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, 40, 24)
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
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private class WorldMeshBuilder(initialFloats: Int, private val negateZ: Boolean = false) {
        private var buf = FloatArray(initialFloats)
        private var count = 0
        val vertexCount: Int get() = count / 10

        fun tri(a: FloatArray, b: FloatArray, c: FloatArray, rgba: Int) {
            val az = if (negateZ) -a[2] else a[2]
            val bz = if (negateZ) -b[2] else b[2]
            val cz = if (negateZ) -c[2] else c[2]
            val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = bz - az
            val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = cz - az
            var nx = uy * vz - uz * vy
            var ny = uz * vx - ux * vz
            var nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-5f) {
                nx /= len; ny /= len; nz /= len
            } else {
                nx = 0f; ny = 1f; nz = 0f
            }
            val cr = ((rgba ushr 16) and 0xFF) / 255f
            val cg = ((rgba ushr 8) and 0xFF) / 255f
            val cb = (rgba and 0xFF) / 255f
            val ca = ((rgba ushr 24) and 0xFF) / 255f
            push(a[0], a[1], az, nx, ny, nz, cr, cg, cb, ca)
            push(b[0], b[1], bz, nx, ny, nz, cr, cg, cb, ca)
            push(c[0], c[1], cz, nx, ny, nz, cr, cg, cb, ca)
        }

        fun quad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, rgba: Int) {
            tri(a, b, c, rgba)
            tri(a, c, d, rgba)
        }

        private fun push(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, r: Float, g: Float, b: Float, a: Float) {
            if (count + 10 > buf.size) {
                buf = buf.copyOf(buf.size * 2)
            }
            buf[count++] = x; buf[count++] = y; buf[count++] = z
            buf[count++] = nx; buf[count++] = ny; buf[count++] = nz
            buf[count++] = r; buf[count++] = g; buf[count++] = b; buf[count++] = a
        }

        fun toFloatBuffer(): FloatBuffer =
            ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(buf, 0, count)
                position(0)
            }
    }

    private class TexMeshBuilder(initialFloats: Int) {
        private var buf = FloatArray(initialFloats)
        private var count = 0
        val vertexCount: Int get() = count / 5

        fun quad(
            x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
            x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
            x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
            x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        ) {
            push(x0, y0, z0, u0, v0); push(x1, y1, z1, u1, v1); push(x2, y2, z2, u2, v2)
            push(x0, y0, z0, u0, v0); push(x2, y2, z2, u2, v2); push(x3, y3, z3, u3, v3)
        }

        private fun push(x: Float, y: Float, z: Float, u: Float, v: Float) {
            if (count + 5 > buf.size) {
                buf = buf.copyOf(buf.size * 2)
            }
            buf[count++] = x; buf[count++] = y; buf[count++] = z; buf[count++] = u; buf[count++] = v
        }

        fun toFloatBuffer(): FloatBuffer =
            ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(buf, 0, count)
                position(0)
            }
    }

    companion object {
        private const val WORLD_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNorm;
layout(location = 2) in vec4 aColor;
uniform mat4 uMvp;
uniform mat4 uModel;
out vec4 vColor;
out vec3 vNormal;
out float vDepth;
void main() {
    vec4 clip = uMvp * vec4(aPos, 1.0);
    gl_Position = clip;
    vDepth = clip.w;
    vNormal = mat3(uModel) * aNorm;
    vColor = aColor;
}"""

        private const val WORLD_FS = """#version 300 es
precision mediump float;
in vec4 vColor;
in vec3 vNormal;
in float vDepth;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform vec3 uLightDir;
uniform float uAlpha;
uniform vec4 uTint;
out vec4 fragColor;
void main() {
    vec3 n = normalize(vNormal);
    float diff = max(abs(dot(n, normalize(uLightDir))), 0.62);
    vec3 lit = (vColor.rgb * uTint.rgb) * (0.76 + 0.34 * diff);
    float fog = clamp((vDepth - uFogStart) / (uFogEnd - uFogStart), 0.0, 0.91);
    vec3 finalRgb = mix(lit, uFogColor, fog);
    fragColor = vec4(finalRgb, vColor.a * uTint.a * uAlpha);
}"""

        private const val TEX_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uMvp;
out vec2 vUv;
out float vDepth;
void main() {
    vec4 clip = uMvp * vec4(aPos, 1.0);
    gl_Position = clip;
    vUv = aUv;
    vDepth = clip.w;
}"""

        private const val TEX_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
in float vDepth;
uniform sampler2D uTex;
uniform vec3 uFogColor;
uniform float uFogStart;
uniform float uFogEnd;
uniform float uAlpha;
out vec4 fragColor;
void main() {
    vec4 tex = texture(uTex, vUv);
    if (tex.a < 0.45) discard;
    float fog = clamp((vDepth - uFogStart) / (uFogEnd - uFogStart), 0.0, 0.91);
    fragColor = vec4(mix(tex.rgb, uFogColor, fog), uAlpha);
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
out vec4 fragColor;
void main() {
    if (vScreenPos.y > uTopY) {
        fragColor = vec4(0.72, 0.62, 0.54, 1.0);
        return;
    }
    if (vScreenPos.y < uBottomY) {
        float t = clamp((uBottomY - vScreenPos.y) / 1.1, 0.0, 1.0);
        vec3 col = mix(vec3(0.45, 0.35, 0.33), vec3(0.16, 0.20, 0.24), t);
        fragColor = vec4(col, 1.0);
        return;
    }
    float v = clamp((uTopY - vScreenPos.y) / max(0.001, uTopY - uBottomY), 0.0, 1.0);
    float u = clamp(uPan + vUv.x * uSpan, 0.0, 1.0);
    fragColor = texture(uTex, vec2(u, v));
}"""
    }
}
